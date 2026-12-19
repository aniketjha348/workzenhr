package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.PayrollEngine;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollPayGroupRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryStructureRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import com.workzenhr.platform.tenant.ExitSettlementFactPort;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Implementation of {@link PayrollRunService} — the run lifecycle, bank
 * payment recording, bank advice and CSV export.
 *
 * <p>This class is the transactional facade: every {@code @Transactional}
 * boundary is declared here exactly as before the file-size refactor, and
 * the compute loop below (structure iteration, payslip saves, run totals)
 * still runs inside the caller's transaction. Compute-input assembly
 * (template resolution, tax profile/live-proof/YTD inputs, LOP feed and
 * divisor handling, loan-recovery budgeting/application, rule-pack
 * resolution and payslip mapping/snapshot) lives in the non-transactional
 * {@link PayrollRunComputeAssembler}, and bank-advice/CSV formatting lives
 * in {@link PayrollRunExports}; both are invoked from inside the facade's
 * transactions, so nothing about transaction propagation, rollback, or
 * self-invocation changed. See the assembler class notes for the full
 * Zoho-model computation description (vendor FY presets overlaid by the
 * tenant pack, per-employee templates, fractional LOP, loan recovery only
 * within budget).
 *
 * <p>Lifecycle mirrored from TS: {@code DRAFT -> PENDING_APPROVAL ->
 * APPROVED -> PAID}, with {@code CANCELLED} reachable before payment. Bank
 * payment marks each payslip PAID/FAILED and reports paid/failed/skipped
 * counts; export writes the payslip CSV by default and the statutory
 * ECR/ESIC/PT sheets when {@code format} names one (see {@link PayrollRunExports}).
 */
@Service
@Transactional(readOnly = true)
public class PayrollRunServiceImpl implements PayrollRunService {

    private static final String DRAFT = "DRAFT";
    private static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    private static final String APPROVED = "APPROVED";
    private static final String PAID = "PAID";
    private static final String LOCKED = "LOCKED";
    private static final String REVERSED = "REVERSED";
    private static final String CANCELLED = "CANCELLED";
    private static final String PAYMENT_PENDING = "PENDING";
    private static final String PAYMENT_PAID = "PAID";
    private static final String PAYMENT_FAILED = "FAILED";
    /** Payment deliberately deferred (issue #106); not a bank failure. */
    private static final String PAYMENT_HELD = "HELD";
    private static final String COMPUTE_COMPLETED = "COMPLETED";

    private final PayrollRunRepository runRepository;
    private final PayslipRepository payslipRepository;
    private final PayrollRunComputeAssembler assembler;
    /** Wave W4 arrears enrollment/adjustment/persistence (see PayrollArrearsAssembler). */
    private final PayrollArrearsAssembler arrearsAssembler;
    /** Wave R1 pay-group lookup for run-create scoping; null in legacy wiring. */
    private final PayrollPayGroupRepository payGroupRepository;
    private final PayrollRunValidationReportAssembler validationAssembler = new PayrollRunValidationReportAssembler();
    private final PayrollRunVarianceAssembler varianceAssembler = new PayrollRunVarianceAssembler();

    /** Webhook producer (Wave BK): null provider in legacy constructions = no enqueue. */
    private final ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider;
    /** GL journal posting on payment (Wave R3 hook): null provider in legacy constructions = no posting. */
    private final ObjectProvider<PayrollJournalService> journalServiceProvider;
    /** Contractor payslip generation (Wave R4 hook): null provider in legacy constructions = no generation. */
    private final ObjectProvider<ContractorService> contractorServiceProvider;
    /** Workflow producer (Wave R5 hook): null provider in legacy constructions = no fire. */
    private final ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider;

    /** PAY-01: an attendance-feed failure fails the compute loudly (400) instead of fail-open empty. Default true (fail closed). */
    @org.springframework.beans.factory.annotation.Value("${workzenhr.payroll.attendance-feed.fail-closed:true}")
    private boolean attendanceFeedFailClosed = true;

    /**
     * Deployment policy: when true, approving a run whose applicable rule
     * version carries no tenant statutory acknowledgment is refused (409).
     *
     * <p>Off by default on purpose. Engineering's job is to compute exactly
     * what the tenant configured; whether those rates match the law is the
     * tenant's adviser's call. A tenant that wants the sign-off to be a hard
     * gate before salaries are approved turns this on. Compute itself is never
     * blocked in either mode — a draft run is how the tenant's wizard produces
     * the figures they hand to their adviser in the first place.
     *
     * <p>Not profile-pinned: unlike attendance fail-closed (safety), this is a
     * governance preference that legitimately differs per deployment.
     */
    @org.springframework.beans.factory.annotation.Value(
            "${workzenhr.payroll.statutory-acknowledgment-required:false}")
    private boolean statutoryAcknowledgmentRequired;

    @org.springframework.beans.factory.annotation.Autowired
    public PayrollRunServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                 PayrollRunComputeAssembler assembler,
                                 PayrollArrearsAssembler arrearsAssembler,
                                 ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider,
                                 PayrollPayGroupRepository payGroupRepository,
                                 ObjectProvider<PayrollJournalService> journalServiceProvider,
                                 ObjectProvider<ContractorService> contractorServiceProvider,
                                 ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider) {
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.assembler = assembler;
        this.arrearsAssembler = arrearsAssembler;
        this.webhookOutboxPortProvider = webhookOutboxPortProvider;
        this.payGroupRepository = payGroupRepository;
        this.journalServiceProvider = journalServiceProvider;
        this.contractorServiceProvider = contractorServiceProvider;
        this.workflowTriggerPortProvider = workflowTriggerPortProvider;
    }

    /** Legacy/unit-test constructor: no employee payroll profile source (PF flags unavailable). */
    public PayrollRunServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                 PayrollRuleRepository ruleRepository,
                                 SalaryStructureRepository structureRepository,
                                 EmployeeTaxProfileRepository taxProfileRepository,
                                 InvestmentProofRepository investmentProofRepository,
                                 EmployeeLoanRepository loanRepository,
                                 LoanInstallmentRepository installmentRepository,
                                 SalaryTemplateRepository templateRepository,
                                 TemplateComponentRepository templateLineRepository,
                                 SalaryComponentRepository componentRepository,
                                 AttendanceLopPort attendanceLopPort) {
        this(runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort, null);
    }

    public PayrollRunServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                 PayrollRuleRepository ruleRepository,
                                 SalaryStructureRepository structureRepository,
                                 EmployeeTaxProfileRepository taxProfileRepository,
                                 InvestmentProofRepository investmentProofRepository,
                                 EmployeeLoanRepository loanRepository,
                                 LoanInstallmentRepository installmentRepository,
                                 SalaryTemplateRepository templateRepository,
                                 TemplateComponentRepository templateLineRepository,
                                 SalaryComponentRepository componentRepository,
                                 AttendanceLopPort attendanceLopPort,
                                 EmployeePayrollProfilePort payrollProfilePort) {
        // Legacy constructors run with arrears disabled (null repository =>
        // PayrollArrearsAssembler no-ops), preserving their exact behaviour.
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.assembler = new PayrollRunComputeAssembler(runRepository, payslipRepository, ruleRepository,
                structureRepository, taxProfileRepository, investmentProofRepository, loanRepository,
                installmentRepository, templateRepository, templateLineRepository, componentRepository,
                attendanceLopPort, payrollProfilePort);
        this.arrearsAssembler = new PayrollArrearsAssembler(this.assembler, payslipRepository,
                runRepository, ruleRepository, null, attendanceLopPort);
        this.webhookOutboxPortProvider = null;
        this.payGroupRepository = null;
        this.journalServiceProvider = null;
        this.contractorServiceProvider = null;
        this.workflowTriggerPortProvider = null;
    }

    /** Wave W4 arrears-enabled constructor (production-equivalent wiring for tests). */
    public PayrollRunServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                 PayrollRuleRepository ruleRepository,
                                 SalaryStructureRepository structureRepository,
                                 EmployeeTaxProfileRepository taxProfileRepository,
                                 InvestmentProofRepository investmentProofRepository,
                                 EmployeeLoanRepository loanRepository,
                                 LoanInstallmentRepository installmentRepository,
                                 SalaryTemplateRepository templateRepository,
                                 TemplateComponentRepository templateLineRepository,
                                 SalaryComponentRepository componentRepository,
                                 AttendanceLopPort attendanceLopPort,
                                 EmployeePayrollProfilePort payrollProfilePort,
                                 PayrollArrearsLineRepository arrearsLineRepository) {
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.assembler = new PayrollRunComputeAssembler(runRepository, payslipRepository, ruleRepository,
                structureRepository, taxProfileRepository, investmentProofRepository, loanRepository,
                installmentRepository, templateRepository, templateLineRepository, componentRepository,
                attendanceLopPort, payrollProfilePort);
        this.arrearsAssembler = new PayrollArrearsAssembler(this.assembler, payslipRepository,
                runRepository, ruleRepository, arrearsLineRepository, attendanceLopPort);
        this.webhookOutboxPortProvider = null;
        this.payGroupRepository = null;
        this.journalServiceProvider = null;
        this.contractorServiceProvider = null;
        this.workflowTriggerPortProvider = null;
    }

    @Override
    public PageResponse<PayrollRunResponse> listRuns(String tenantId, Integer page, Integer pageSize) {
        String tenant = PayrollMapper.tenant(tenantId);
        int pageNumber = PayrollMapper.page(page);
        Pageable pageable = PageRequest.of(pageNumber - 1, PayrollMapper.pageSize(pageSize));
        Page<PayrollRun> found = runRepository.findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(tenant, pageable);
        return new PageResponse<>(found.getContent().stream().map(PayrollMapper::run).toList(),
                pageNumber, pageable.getPageSize(), found.getTotalElements());
    }

    @Override
    @Transactional
    public PayrollRunResponse createPayrollRun(String tenantId, String actorEmail,
                                               PayrollRunCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        Integer month = request.month();
        Integer year = request.year();
        if (month == null || month < 1 || month > 12 || year == null) {
            throw PayrollMapper.invalid("A valid month (1-12) and year are required.");
        }
        // Wave R1: only REGULAR runs are duplicate-guarded, per period+pay-group
        // (V19 partial unique mirrors this); other types may repeat per period.
        String runType = PayrollMapper.normalizeRunType(request.runType());
        String payGroupId = PayrollMapper.trimToNull(request.payGroupId());
        // Wave T2: manual settlement lines are FINAL_SETTLEMENT-only and are
        // validated syntactically here (type/blank/duplicate/negative)
        // BEFORE any save; the unknown-employee check needs the facts and
        // runs inside computeSettlementRun.
        Map<String, PayrollRunCreateRequest.ManualSettlementLine> manualByEmployee =
                validateManualSettlementLines(request.manualSettlementLines(), runType);
        if (payGroupId != null) {
            requireActivePayGroup(tenant, payGroupId);
        }
        if ("REGULAR".equals(runType)) {
            List<PayrollRun> periodRuns = runRepository
                    .findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(tenant, month, year);
            if (periodRuns != null && periodRuns.stream()
                    .anyMatch(existing -> "REGULAR".equals(PayrollMapper.runTypeOf(existing))
                            && java.util.Objects.equals(payGroupId, existing.getPayGroupId()))) {
                throw PayrollMapper.conflict("A payroll run already exists for this period"
                        + (payGroupId == null ? "." : " and pay group."));
            }
        }
        PayrollRule rule = assembler.resolveRule(tenant, month, year);
        PayrollRuleConfig normalized = assembler.normalizedConfig(tenant, rule, month, year);
        PayrollRun run = new PayrollRun();
        run.setTenantId(tenant);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setRunType(runType);
        run.setPayGroupId(payGroupId);
        run.setStatus(DRAFT);
        run.setWorkingDays(PayrollRunComputeAssembler.resolveWorkingDays(normalized, year, month));
        LocalDateTime now = LocalDateTime.now();
        run.setCreatedAt(now);
        run.setUpdatedAt(now);
        PayrollRun saved = runRepository.save(run);
        computeRun(tenant, saved, rule, request.allowNegativeNet(), request.employeeLopDays(),
                manualByEmployee, true);
        // Workflow producer (Wave V4): first compute + persist completed
        // above, still inside this transaction, so the durable queue row
        // commits/rolls back with the create (a compute failure never
        // fires). Ids/period/type/count only, mirroring
        // payroll.run.approved below; employeeCount is the post-compute
        // count stamped by computeRun.
        String createdPayload = "{\"runId\":" + jsonString(saved.getId())
                + ",\"periodMonth\":" + jsonString(saved.getPeriodMonth() == null ? null : String.valueOf(saved.getPeriodMonth()))
                + ",\"periodYear\":" + jsonString(saved.getPeriodYear() == null ? null : String.valueOf(saved.getPeriodYear()))
                + ",\"runType\":" + jsonString(saved.getRunType())
                + ",\"payGroupId\":" + jsonString(saved.getPayGroupId())
                + ",\"employeeCount\":" + (saved.getEmployeeCount() == null ? "null" : saved.getEmployeeCount()) + "}";
        fireWorkflow(tenant, "payroll.run.created", createdPayload);
        return PayrollMapper.run(saved);
    }

    @Override
    public PayrollRunDetailResponse getPayrollRunDetail(String tenantId, String runId, Integer page,
                                                        Integer pageSize) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = find(tenant, runId);
        int pageNumber = PayrollMapper.page(page);
        int size = PayrollMapper.pageSize(pageSize);
        // Task 15 (audit §9): DB pagination instead of loading the whole run
        // (incl. calculation_snapshot TEXT) and subList-ing in memory. Sort is
        // createdAt DESC with id ASC tiebreak — createdAt is stamped per row
        // in the compute loop, so ties are otherwise unstable across pages.
        // The paged entity fetch (<=100 rows) still carries the snapshot,
        // which the FE consumes, so no projection is applied here.
        Pageable pageable = PageRequest.of(pageNumber - 1, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        Page<Payslip> found = payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId, pageable);
        Set<String> arrearsEmployees = arrearsAssembler.employeeIdsWithArrears(tenant, runId);
        // Task 13 (audit §7b H1): stamp name/code from ONE batch profile
        // lookup (the export funnel) and period/status from the loaded run.
        List<Payslip> pagePayslips = found.getContent();
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                exportProfiles(tenant, pagePayslips);
        List<PayslipResponse> rows = pagePayslips.stream()
                .map(p -> PayrollMapper.payslip(p, arrearsEmployees.contains(p.getEmployeeId()),
                        profiles.get(p.getEmployeeId()), run)).toList();
        return new PayrollRunDetailResponse(PayrollMapper.run(run), rows, pageNumber, size,
                found.getTotalElements());
    }

    @Override
    @Transactional
    public PayrollRunResponse submitPayrollRun(String tenantId, String actorEmail, String runId) {
        PayrollRun run = findForUpdate(tenantId, runId);
        requireStatus(run, DRAFT, "Only a draft run can be submitted.");
        run.setStatus(PENDING_APPROVAL);
        run.setProcessedBy(PayrollMapper.trimToNull(actorEmail));
        run.setProcessedAt(LocalDateTime.now());
        return PayrollMapper.run(runRepository.save(run));
    }

    @Override
    @Transactional
    public PayrollRunResponse approvePayrollRun(String tenantId, String actorEmail, String runId) {
        return approvePayrollRun(tenantId, actorEmail, runId, null);
    }

    /** Wave R1 maker-checker: see {@link PayrollMapper#requireNotSelfApproval} (403 before any mutation). */
    @Override
    @Transactional
    public PayrollRunResponse approvePayrollRun(String tenantId, String actorEmail, String runId,
                                                String actorRole) {
        return approvePayrollRun(tenantId, actorEmail, runId, actorRole, null);
    }

    /** Audit P0 #5 negative-net consent: see {@link PayrollRunService#approvePayrollRun(String, String, String, String, List)}. */
    @Override
    @Transactional
    public PayrollRunResponse approvePayrollRun(String tenantId, String actorEmail, String runId,
                                                String actorRole, List<String> negativeNetConsentEmployeeIds) {
        PayrollRun run = findForUpdate(tenantId, runId);
        requireStatus(run, PENDING_APPROVAL, "Only a submitted run can be approved.");
        PayrollMapper.requireNotSelfApproval(run, actorEmail, actorRole);
        requireStatutoryAcknowledgmentIfPolicyOn(run);
        // PAY-05: blocker validation errors must stop approval server-side.
        // NEGATIVE_NET blockers are waived only for employees named in the
        // approver's explicit consent list; the waived ids are persisted below.
        Set<String> consented = normalizeConsentIds(negativeNetConsentEmployeeIds);
        List<String> waivedNegativeNet = requireValidationPassed(run, PayrollMapper.tenant(tenantId), consented);
        run.setStatus(APPROVED);
        run.setApprovedBy(PayrollMapper.trimToNull(actorEmail));
        run.setApprovedAt(LocalDateTime.now());
        run.setNegativeNetConsent(waivedNegativeNet.isEmpty() ? null : consentIdsJson(waivedNegativeNet));
        PayrollRun savedRun = runRepository.save(run);
        // Workflow producer (Wave U4): approval persisted above, still
        // inside this transaction, so the durable queue row commits/rolls
        // back with the approval. Null-safe string values (null -> JSON
        // null); ids/period/type only, mirroring payroll.run.paid.
        String approvedPayload = "{\"runId\":" + jsonString(savedRun.getId())
                + ",\"periodMonth\":" + jsonString(savedRun.getPeriodMonth() == null ? null : String.valueOf(savedRun.getPeriodMonth()))
                + ",\"periodYear\":" + jsonString(savedRun.getPeriodYear() == null ? null : String.valueOf(savedRun.getPeriodYear()))
                + ",\"runType\":" + jsonString(savedRun.getRunType())
                + ",\"payGroupId\":" + jsonString(savedRun.getPayGroupId()) + "}";
        fireWorkflow(savedRun.getTenantId() == null ? PayrollMapper.tenant(tenantId) : savedRun.getTenantId(),
                "payroll.run.approved", approvedPayload);
        return withStatutoryAcknowledgment(savedRun);
    }

    /**
     * The run summary plus the V43 governance signal, resolved from the rule
     * pack in force for the run's own period. Failure to resolve a pack (no
     * rules published) is a normal state, not an error: the run then computed
     * on FY presets and the tenant counts as acknowledged only if some
     * version was signed off.
     */
    private PayrollRunResponse withStatutoryAcknowledgment(PayrollRun run) {
        String tenant = run.getTenantId() == null ? null : run.getTenantId();
        if (tenant == null || run.getPeriodMonth() == null || run.getPeriodYear() == null) {
            return PayrollMapper.run(run);
        }
        boolean acknowledged;
        try {
            acknowledged = assembler.isStatutorilyAcknowledged(tenant,
                    assembler.resolveRule(tenant, run.getPeriodMonth(), run.getPeriodYear()));
        } catch (RuntimeException ex) {
            // Read-side enrichment must never fail an approval that already
            // committed; report the conservative "not acknowledged".
            acknowledged = false;
        }
        PayrollRunResponse base = PayrollMapper.run(run);
        return new PayrollRunResponse(base.id(), base.periodMonth(), base.periodYear(), base.status(),
                base.workingDays(), base.employeeCount(), base.totalGross(), base.totalDeductions(),
                base.totalTds(), base.totalNet(), base.employerCost(), base.processedBy(),
                base.approvedBy(), base.paidAt(), base.computeStatus(), base.lastComputeError(),
                base.computedAt(), base.lockedAt(), base.reversedAt(), base.reversalReason(),
                base.createdAt(), base.runType(), base.payGroupId(), acknowledged);
    }

    /**
     * Governance gate for approval when the tenant chose to make sign-off
     * mandatory. Resolved against the run's own period, so approving an old
     * run is judged by the rule that was in force when it computed — not by
     * whatever pack was published since.
     */
    private void requireStatutoryAcknowledgmentIfPolicyOn(PayrollRun run) {
        if (!statutoryAcknowledgmentRequired) {
            return;
        }
        PayrollRule ruleForPeriod = run.getPeriodMonth() == null || run.getPeriodYear() == null
                ? assembler.resolveRule(run.getTenantId(),
                        com.workzenhr.platform.tenant.TenantDates.today(run.getTenantId()).getMonthValue(),
                        com.workzenhr.platform.tenant.TenantDates.today(run.getTenantId()).getYear())
                : assembler.resolveRule(run.getTenantId(), run.getPeriodMonth(), run.getPeriodYear());
        if (!assembler.isStatutorilyAcknowledged(run.getTenantId(), ruleForPeriod)) {
            throw PayrollMapper.conflict(
                    "This workspace requires statutory sign-off before payroll approval. "
                            + "A workspace owner must record their adviser's acknowledgment on the "
                            + "payroll rule version in force for this period.");
        }
    }

    @Override
    @Transactional
    public PayrollRunResponse cancelPayrollRun(String tenantId, String actorEmail, String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = findForUpdate(tenant, runId);
        if (PAID.equals(run.getStatus()) || LOCKED.equals(run.getStatus())) {
            throw PayrollMapper.conflict("A paid or locked run cannot be cancelled.");
        }
        requireStatus(run, DRAFT, "Only a draft run can be cancelled.", PENDING_APPROVAL, APPROVED);
        // Task 9 (C2): undo compute-time loan recoveries exactly like recalculate
        // and reverse do — otherwise principal stays deducted (and a loan closed
        // by its final installment stays closed) though nobody was ever paid.
        // Contractor payslips go too, mirroring reverse; arrears lines deliberately
        // survive a cancel (isClaimingRun excludes CANCELLED, so the next run can
        // claim them — deleting them here would drop the arrears).
        assembler.revertLoanRecoveries(tenant, runId);
        deleteContractorPayslipsForRun(tenant, runId);
        run.setStatus(CANCELLED);
        return PayrollMapper.run(runRepository.save(run));
    }

    @Override
    @Transactional
    public PayrollRunResponse recalculatePayrollRun(String tenantId, String actorEmail, String runId,
                                                    PayrollRunRecalculateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = findForUpdate(tenant, runId);
        requireStatus(run, DRAFT, "Only a draft or submitted run can be recalculated.", PENDING_APPROVAL);
        PayrollRule rule = assembler.resolveRule(tenant, run.getPeriodMonth(), run.getPeriodYear());
        // Wave T2: recalculate replays HR manual settlement lines from the
        // previous payslip snapshots (the recalculate request has no lines
        // field, and lines have no persistence table). Captured BEFORE the
        // payslips are deleted below; settlement runs only.
        Map<String, PayrollRunCreateRequest.ManualSettlementLine> replayedManual =
                "FINAL_SETTLEMENT".equals(PayrollMapper.runTypeOf(run))
                        ? manualLinesFromSnapshots(tenant, runId) : Map.of();
        assembler.revertLoanRecoveries(tenant, runId);
        // Wave W4: this run's arrears lines go with its payslips below;
        // enrollment re-derives the deltas exactly once (stable payout_run_id).
        arrearsAssembler.deleteLinesForRun(tenant, runId);
        deleteContractorPayslipsForRun(tenant, runId);
        payslipRepository.deleteAllInBatch(payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId));
        computeRun(tenant, run, rule, request == null ? null : request.allowNegativeNet(),
                request == null ? null : request.employeeLopDays(), replayedManual, false);
        if (PENDING_APPROVAL.equals(run.getStatus())) {
            run.setStatus(DRAFT);
            run.setProcessedBy(null);
            run.setProcessedAt(null);
        }
        run.setUpdatedAt(LocalDateTime.now());
        return PayrollMapper.run(run);
    }

    @Override
    @Transactional
    public PayrollRunResponse markPayrollRunPaid(String tenantId, String actorEmail, String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = findForUpdate(tenant, runId);
        requireStatus(run, APPROVED, "Only an approved run can be marked paid.");
        requireAllPayablesSettled(tenant, runId);
        run.setStatus(PAID);
        run.setPaidAt(LocalDateTime.now());
        PayrollRun savedRun = runRepository.save(run);
        generateJournalForRun(tenant, actorEmail, run.getId());
        String paidPayload = "{\"runId\":\"" + run.getId() + "\",\"periodMonth\":" + run.getPeriodMonth()
                + ",\"periodYear\":" + run.getPeriodYear() + ",\"status\":\"PAID\"}";
        enqueueWebhook(tenant, "payroll.run.paid", paidPayload);
        fireWorkflow(tenant, "payroll.run.paid", paidPayload);
        return PayrollMapper.run(savedRun);
    }

    /** Webhook producer (transactional outbox): absent provider/port = no-op; port validation propagates per its contract. */
    private void enqueueWebhook(String tenantId, String eventType, String payloadJson) {
        if (webhookOutboxPortProvider == null) {
            return;
        }
        WebhookOutboxPort port = webhookOutboxPortProvider.getIfAvailable();
        if (port != null) {
            port.enqueue(tenantId, eventType, payloadJson);
        }
    }

    /** GL posting on payment (Wave R3 hook, fail-hard): absent provider = no-op (legacy tests); generation failures roll back with the payment. Empty runs post nothing (manual endpoint still 409s on empty). */
    private void generateJournalForRun(String tenant, String actorEmail, String runId) {
        if (journalServiceProvider == null) {
            return;
        }
        if (payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId).isEmpty()) {
            return;
        }
        PayrollJournalService journalService = journalServiceProvider.getIfAvailable();
        if (journalService != null) {
            journalService.generateJournalForRun(tenant, actorEmail, runId, false);
        }
    }

    /** Workflow producer (Wave R5 hook): absent provider/port = no-op; the port never throws for rule problems. */
    private void fireWorkflow(String tenantId, String eventType, String payloadJson) {
        if (workflowTriggerPortProvider == null) {
            return;
        }
        WorkflowTriggerPort port = workflowTriggerPortProvider.getIfAvailable();
        if (port != null) {
            port.fire(tenantId, eventType, payloadJson);
        }
    }

    /** Minimal JSON string literal (null → {@code null}), escaping quotes/backslashes/controls (attendance T4 precedent). */
    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
        return out.toString();
    }

    /** Contractor payslips for this run (Wave R4 hook): zero summary when the service is absent (legacy tests). */
    private ContractorGenerationSummaryResponse generateContractorPayslips(String tenant, PayrollRun run) {
        ContractorGenerationSummaryResponse zero = new ContractorGenerationSummaryResponse(
                run.getId(), run.getPeriodYear(), run.getPeriodMonth(), 0, 0, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        if (contractorServiceProvider == null) {
            return zero;
        }
        ContractorService contractorService = contractorServiceProvider.getIfAvailable();
        if (contractorService == null) {
            return zero;
        }
        ContractorGenerationSummaryResponse generated =
                contractorService.generatePayslipsForRun(tenant, run.getProcessedBy(), run.getId());
        return generated == null ? zero : generated;
    }

    /** Deletes this run's contractor payslips before recompute/reverse re-derives them (Wave R4 hook). */
    private void deleteContractorPayslipsForRun(String tenant, String runId) {
        if (contractorServiceProvider == null) {
            return;
        }
        ContractorService contractorService = contractorServiceProvider.getIfAvailable();
        if (contractorService != null) {
            contractorService.deletePayslipsForRun(tenant, runId);
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    @Override
    @Transactional
    public PayrollRunResponse lockPayrollRun(String tenantId, String actorEmail, String runId) {
        PayrollRun run = findForUpdate(tenantId, runId);
        requireStatus(run, PAID, "Only a paid run can be locked.");
        run.setStatus(LOCKED);
        run.setLockedBy(PayrollMapper.trimToNull(actorEmail));
        run.setLockedAt(LocalDateTime.now());
        run.setUpdatedAt(LocalDateTime.now());
        return PayrollMapper.run(runRepository.save(run));
    }

    /**
     * Wave AC reversal: a PAID run becomes REVERSED, its loan recoveries are
     * reverted (same helper as recalculate safety) and its payslips go back to
     * PENDING payment so the corrected run can be paid again. LOCKED runs
     * cannot be reversed (409) - locking is the explicit terminal promise. YTD
     * aggregation only counts PAID runs, so a reversed run drops out of
     * later projections automatically.
     */
    @Override
    @Transactional
    public PayrollRunResponse reversePayrollRun(String tenantId, String actorEmail, String runId,
                                                ReversePayrollRunRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = findForUpdate(tenant, runId);
        if (LOCKED.equals(run.getStatus())) {
            throw PayrollMapper.conflict("A locked run cannot be reversed.");
        }
        requireStatus(run, PAID, "Only a paid run can be reversed.");
        assembler.revertLoanRecoveries(tenant, runId);
        // Wave W4: reversed-run arrears lines are deleted like loan recoveries
        // are reverted, so a corrected re-pay can enroll the sources again.
        arrearsAssembler.deleteLinesForRun(tenant, runId);
        deleteContractorPayslipsForRun(tenant, runId);
        reopenPayslipPayments(tenant, runId);
        run.setStatus(REVERSED);
        run.setReversedBy(PayrollMapper.trimToNull(actorEmail));
        run.setReversedAt(LocalDateTime.now());
        run.setReversalReason(request == null ? null : PayrollMapper.trimToNull(request.reason()));
        run.setUpdatedAt(LocalDateTime.now());
        return PayrollMapper.run(runRepository.save(run));
    }

    @Override
    @Transactional
    public RecordPaymentResponse recordBankPayment(String tenantId, String actorEmail, String runId,
                                                   RecordPaymentRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = findForUpdate(tenant, runId);
        requireStatus(run, APPROVED, "Payments can only be recorded for an approved run.");
        LocalDate date = request.date() == null
                ? com.workzenhr.platform.tenant.TenantDates.today(tenant) : request.date();
        String reference = PayrollMapper.trimToNull(request.reference());

        List<PaymentFailureRequest> failures = request.failures() == null ? List.of() : request.failures();
        List<PaymentHoldRequest> holds = request.holds() == null ? List.of() : request.holds();
        // PAY-UI-01: every unsettled payable employee must have an explicit
        // outcome (reviewed as paid, failed or held). Unseen employees are
        // never marked PAID implicitly.
        java.util.Set<String> reviewedIds = new java.util.HashSet<>();
        if (request.reviewedEmployeeIds() == null) {
            throw PayrollMapper.invalid("reviewedEmployeeIds is required: list every payable employee whose outcome you reviewed.");
        }
        for (String id : request.reviewedEmployeeIds()) {
            if (id != null) {
                reviewedIds.add(id);
            }
        }
        int paid = 0;
        int failed = 0;
        int skipped = 0;
        int held = 0;
        List<PaymentFailureRequest> recordedFailures = new ArrayList<>();
        List<PaymentHoldRequest> recordedHolds = new ArrayList<>();
        for (Payslip payslip : payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId)) {
            // PAY-04: PAID is immutable for this endpoint; a stale/retried
            // request must never turn a settled transfer into FAILED.
            if (PAYMENT_PAID.equals(payslip.getPaymentStatus())) {
                skipped++;
                continue;
            }
            PaymentFailureRequest failure = failures.stream()
                    .filter(item -> item.employeeId() != null
                            && item.employeeId().equals(payslip.getEmployeeId()))
                    .findFirst().orElse(null);
            if (failure != null) {
                payslip.setPaymentStatus(PAYMENT_FAILED);
                payslip.setPaymentDate(date);
                payslip.setPaymentReference(reference);
                payslip.setPaymentFailureReason(PayrollMapper.trimToNull(failure.reason()));
                payslip.setPaymentHoldReason(null);
                payslipRepository.save(payslip);
                recordedFailures.add(failure);
                failed++;
                continue;
            }
            PaymentHoldRequest hold = holds.stream()
                    .filter(item -> item.employeeId() != null
                            && item.employeeId().equals(payslip.getEmployeeId()))
                    .findFirst().orElse(null);
            if (hold != null) {
                payslip.setPaymentStatus(PAYMENT_HELD);
                payslip.setPaymentHoldReason(PayrollMapper.trimToNull(hold.reason()));
                payslipRepository.save(payslip);
                recordedHolds.add(hold);
                held++;
                continue;
            }
            if (payslip.getNet() == null || payslip.getNet().signum() <= 0) {
                skipped++;
                continue;
            }
            if (!reviewedIds.contains(payslip.getEmployeeId())) {
                throw PayrollMapper.conflict("Payment outcome was not reviewed for employee "
                        + payslip.getEmployeeId() + ". Refresh the dialog and review every payable employee before recording payment.");
            }
            payslip.setPaymentStatus(PAYMENT_PAID);
            payslip.setPaymentDate(date);
            payslip.setPaymentReference(reference);
            payslip.setPaymentFailureReason(null);
            payslip.setPaymentHoldReason(null);
            payslipRepository.save(payslip);
            paid++;
        }
        return new RecordPaymentResponse(runId, date, reference, paid, failed, skipped,
                recordedFailures, held, List.copyOf(recordedHolds));
    }

    @Override
    public BankAdviceSummaryResponse generateBankAdvice(String tenantId, String actorEmail, String runId,
                                                        Boolean dryRun) {
        String tenant = PayrollMapper.tenant(tenantId);
        find(tenant, runId);
        return PayrollRunExports.bankAdvice(payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId));
    }

    /**
     * Format branch (Wiring W1), case-insensitive: {@code ecr} → ECR text,
     * {@code esi}/{@code esic} → ESIC sheet, {@code pt} → PT statement; every
     * other value (including null/blank and unknown formats) returns today's
     * payslip CSV byte-for-byte. Statutory rows join the run's payslips with
     * identity from one batch profile fetch through the assembler (the same
     * port funnel as compute); the default payslip CSV never touches the port.
     */
    @Override
    public String exportPayrollRun(String tenantId, String actorEmail, String runId, String format) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = find(tenant, runId);
        List<Payslip> payslips = payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId);
        String normalized = format == null ? "" : format.trim().toLowerCase(java.util.Locale.ROOT);
        switch (normalized) {
            case "ecr" -> {
                return PayrollRunExports.ecr(payslips, exportProfiles(tenant, payslips));
            }
            case "esi", "esic" -> {
                return PayrollRunExports.esic(payslips, exportProfiles(tenant, payslips));
            }
            case "pt" -> {
                return PayrollRunExports.pt(payslips, exportProfiles(tenant, payslips),
                        run.getPeriodMonth(), run.getPeriodYear());
            }
            default -> {
                return PayrollRunExports.payslipCsv(payslips);
            }
        }
    }

    /** Wave R1: read-only validation report; profiles via the same batch funnel as exports. */
    @Override
    public PayrollRunValidationReportResponse getValidationReport(String tenantId, String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = find(tenant, runId);
        List<Payslip> payslips = payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId);
        return validationAssembler.build(run, payslips,
                exportProfiles(tenant, payslips));
    }

    /**
     * Variance report: current run totals vs the latest earlier comparable run
     * (same run type and pay-group scope, not CANCELLED/REVERSED). Read-only;
     * with no previous run the report carries current values only.
     */
    @Override
    public PayrollRunVarianceResponse getVarianceReport(String tenantId, String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = find(tenant, runId);
        List<Payslip> payslips = payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId);
        PayrollRun previous = findPreviousComparableRun(tenant, run);
        List<Payslip> previousPayslips = previous == null ? List.of()
                : payslipRepository.findByTenantIdAndPayrollRunId(tenant, previous.getId());
        return varianceAssembler.build(run, payslips, previous, previousPayslips);
    }

    /**
     * Latest run before {@code run} with the same run type and pay-group scope.
     * The list is newest-first; cancelled and reversed runs are not a baseline
     * (their payslips no longer describe a real payroll cycle).
     */
    private PayrollRun findPreviousComparableRun(String tenant, PayrollRun run) {
        int currentPeriod = periodIndex(run);
        String runType = PayrollMapper.runTypeOf(run);
        for (PayrollRun candidate : runRepository.findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(
                tenant, PageRequest.of(0, 200)).getContent()) {
            if (candidate.getId() != null && candidate.getId().equals(run.getId())) {
                continue;
            }
            if (!Objects.equals(runType, PayrollMapper.runTypeOf(candidate))
                    || !Objects.equals(run.getPayGroupId(), candidate.getPayGroupId())) {
                continue;
            }
            if (CANCELLED.equals(candidate.getStatus()) || REVERSED.equals(candidate.getStatus())) {
                continue;
            }
            if (periodIndex(candidate) < currentPeriod) {
                return candidate;
            }
        }
        return null;
    }

    private static int periodIndex(PayrollRun run) {
        int year = run.getPeriodYear() == null ? 0 : run.getPeriodYear();
        int month = run.getPeriodMonth() == null ? 0 : run.getPeriodMonth();
        return year * 12 + month;
    }

    /** One batch identity fetch for the statutory-export rows of a run. */
    private Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> exportProfiles(
            String tenant, List<Payslip> payslips) {
        List<String> employeeIds = payslips == null ? List.of()
                : payslips.stream().map(Payslip::getEmployeeId).toList();
        return assembler.profilesById(tenant, employeeIds);
    }

    @Override
    public List<PayslipResponse> listRunPayslipsForExport(String tenantId, String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        find(tenant, runId);
        return payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId).stream()
                .map(PayrollMapper::payslip).toList();
    }

    /** Wave R1: a run-create pay group must exist live and be active (checked before any save). */
    private void requireActivePayGroup(String tenant, String payGroupId) {
        if (payGroupRepository == null) {
            throw PayrollMapper.invalid("Pay group lookup is unavailable in this wiring; refusing a pay-group-scoped run for " + payGroupId + ".");
        }
        var group = payGroupRepository.findByTenantIdAndIdAndDeletedAtIsNull(tenant, payGroupId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll pay group"));
        if (!Boolean.TRUE.equals(group.getIsActive())) {
            throw PayrollMapper.invalid("Payroll pay group " + payGroupId + " is inactive.");
        }
    }

    private PayrollRun find(String tenantId, String runId) {
        return runRepository.findByTenantIdAndId(PayrollMapper.tenant(tenantId), runId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll run"));
    }

    /**
     * Lifecycle transitions load the run under a row lock, so two concurrent
     * requests cannot both read DRAFT and both pass their guard.
     */
    private PayrollRun findForUpdate(String tenantId, String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        return runRepository.lockByTenantIdAndId(tenant, runId)
                .or(() -> runRepository.findByTenantIdAndId(tenant, runId))
                .orElseThrow(() -> PayrollMapper.notFound("Payroll run"));
    }

    /**
     * PAY-05: refuse approval while the validation report carries blocker
     * errors (negative net, or missing statutory/bank identity for a paid
     * row). An intentionally zero-pay row (zero gross with zero net) is
     * informational, not a blocker.
     */
    /**
     * Server-side approval gate. Returns the negative-net employee ids waived
     * by explicit per-employee consent (empty when the run waived none).
     */
    private List<String> requireValidationPassed(PayrollRun run, String tenant, Set<String> consentedNegativeNet) {
        List<Payslip> payslips = payslipRepository.findByTenantIdAndPayrollRunId(tenant, run.getId());
        if (payslips == null || payslips.isEmpty()) {
            return List.of();
        }
        PayrollRunValidationReportResponse report = validationAssembler.build(run, payslips,
                exportProfiles(tenant, payslips));
        java.util.Map<String, Payslip> byPayslipId = new java.util.HashMap<>();
        for (Payslip payslip : payslips) {
            if (payslip != null && payslip.getId() != null) {
                byPayslipId.put(payslip.getId(), payslip);
            }
        }
        List<String> blockers = new ArrayList<>();
        Set<String> waived = new LinkedHashSet<>();
        for (PayrollRunValidationReportResponse.ValidationIssue issue : report.errors()) {
            if ("ZERO_GROSS".equals(issue.code())) {
                Payslip payslip = issue.payslipId() == null ? null : byPayslipId.get(issue.payslipId());
                BigDecimal net = payslip == null ? null : payslip.getNet();
                if (net == null || net.signum() <= 0) {
                    continue; // intentionally zero-pay row
                }
            }
            if ("NEGATIVE_NET".equals(issue.code()) && issue.employeeId() != null
                    && consentedNegativeNet.contains(issue.employeeId())) {
                waived.add(issue.employeeId());
                continue; // explicit per-employee consent covers this blocker
            }
            blockers.add(issue.code() + " (" + issue.employeeId() + ")");
        }
        if (!blockers.isEmpty()) {
            throw PayrollMapper.conflict("This run has blocking validation errors: "
                    + String.join(", ", blockers) + ". Resolve them or recalculate before approval.");
        }
        return List.copyOf(waived);
    }

    /** Null-safe consent normalisation (trim, drop blanks, dedupe, keep order). */
    private static Set<String> normalizeConsentIds(List<String> negativeNetConsentEmployeeIds) {
        if (negativeNetConsentEmployeeIds == null || negativeNetConsentEmployeeIds.isEmpty()) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String id : negativeNetConsentEmployeeIds) {
            if (id != null && !id.isBlank()) {
                ids.add(id.trim());
            }
        }
        return ids;
    }

    /** JSON array of waived employee ids persisted in payroll_runs.negative_net_consent. */
    private static String consentIdsJson(List<String> ids) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append(jsonString(ids.get(i)));
        }
        return json.append(']').toString();
    }

    /**
     * A run is only PAID once every payslip that actually owes money carries
     * its own payment stamp; otherwise the run status and the bank advice
     * disagree about who was paid. A HELD payslip (issue #106) counts as
     * settled on purpose: the hold is the deliberate decision to close the run
     * without paying that employee this cycle.
     */
    private void requireAllPayablesSettled(String tenant, String runId) {
        List<String> unsettled = payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId).stream()
                .filter(payslip -> payslip.getNet() != null && payslip.getNet().signum() > 0)
                .filter(payslip -> !PAYMENT_PAID.equals(payslip.getPaymentStatus())
                        && !PAYMENT_HELD.equals(payslip.getPaymentStatus()))
                .map(Payslip::getEmployeeId)
                .toList();
        if (!unsettled.isEmpty()) {
            throw PayrollMapper.conflict("Run still has unpaid payslips: " + String.join(", ", unsettled) + ".");
        }
    }

    /** Reversal unwinds the payment it recorded so the corrected run is payable again. */
    private void reopenPayslipPayments(String tenant, String runId) {
        for (Payslip payslip : payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId)) {
            if (!PAYMENT_PAID.equals(payslip.getPaymentStatus())
                    && !PAYMENT_HELD.equals(payslip.getPaymentStatus())) {
                continue;
            }
            payslip.setPaymentStatus(PAYMENT_PENDING);
            payslip.setPaymentDate(null);
            payslip.setPaymentReference(null);
            payslip.setPaymentHoldReason(null);
            payslipRepository.save(payslip);
        }
    }

    private static void requireStatus(PayrollRun run, String expected, String message, String... alsoAllowed) {
        if (expected.equals(run.getStatus())) {
            return;
        }
        for (String allowed : alsoAllowed) {
            if (allowed.equals(run.getStatus())) {
                return;
            }
        }
        throw PayrollMapper.conflict(message);
    }

    /**
     * Computes (or recomputes) every payslip of {@code run} from the tenant's
     * salary structures effective in the period, using the tenant pack when
     * one is published and the vendor FY preset otherwise (see assembler notes).
     * transaction; any failure rolls back to the pre-compute state, so a run
     * can never be left half-computed. Negative net is refused unless the
     * caller explicitly allowed it (engine math itself is never clamped).
     * One payslip per employee: the newest structure effective on or before
     * the period start wins (the repository returns employee ASC, effective
     * DESC, so the first matching row per employee is that structure).
     *
     * <p>Only called from this facade's {@code @Transactional} create/recalculate
     * methods; the assembler's non-transactional helpers run inside that
     * transaction. The loop, payslip saves, loan-recovery application and run
     * totals therefore stay here rather than moving behind a proxy boundary.
     */
    private void computeRun(String tenant, PayrollRun run, PayrollRule rule, Boolean allowNegativeNet,
                            Map<String, BigDecimal> employeeLopDays,
                            Map<String, PayrollRunCreateRequest.ManualSettlementLine> manualByEmployee,
                            boolean strictManualEmployees) {
        // Wave S1: FINAL_SETTLEMENT runs pay lifecycle-computed F&F facts
        // (no structures, loans, arrears or contractor generation — see
        // computeSettlementRun). Every other run type keeps the loop below.
        // Wave T2: manualByEmployee is non-empty only for settlement runs
        // (create-supplied or recalc-replayed lines; see that method).
        if ("FINAL_SETTLEMENT".equals(PayrollMapper.runTypeOf(run))) {
            computeSettlementRun(tenant, run, rule, allowNegativeNet, manualByEmployee,
                    strictManualEmployees);
            return;
        }
        PayrollRunComputeAssembler.ComputeContext context =
                assembler.prepare(tenant, run, rule, employeeLopDays, attendanceFeedFailClosed);
        int workingDays = context.workingDays();
        run.setWorkingDays(workingDays);
        LocalDate periodStart = context.periodStart();
        List<PayslipComputation> computations = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SalaryStructure structure : context.structures()) {
            if (structure.getEffectiveFrom() == null || structure.getEffectiveFrom().isAfter(periodStart)) {
                continue;
            }
            if (!seen.add(structure.getEmployeeId())) {
                continue;
            }
            String employeeId = structure.getEmployeeId();
            PayrollRunComputeAssembler.PreparedEmployee prepared =
                    assembler.prepareEmployee(tenant, run, context, structure);
            PayrollRunComputeAssembler.LoanAllocation loanAllocation =
                    assembler.allocateLoan(context, employeeId, prepared.input());
            PayslipComputation computed = PayrollEngine.computePayslip(loanAllocation.input());
            // Wave W4 arrears: signed deltas fold into the payout payslip
            // post-computation (gross/statutory/net/employer fields, never
            // through otherDeductions, engine not re-run on arrears). The
            // negative-net gate below evaluates the FINAL net, after arrears.
            var arrears = arrearsAssembler.computeArrears(tenant, run, context, employeeId);
            PayslipComputation computation =
                    arrearsAssembler.applyArrears(computed, arrears.result());
            if (!Boolean.TRUE.equals(allowNegativeNet) && computation.net() != null
                    && computation.net().signum() < 0) {
                throw PayrollMapper.invalid("Net pay would be negative for employee "
                        + employeeId + "; pass allowNegativeNet to override.");
            }
            computations.add(computation);
            payslipRepository.save(PayrollRunComputeAssembler.toPayslip(tenant, run.getId(), employeeId, computation,
                    rule == null ? null : rule.getVersion(),
                    prepared.resolution() == null ? null : prepared.resolution().templateId(),
                    PayrollRunComputeAssembler.snapshotJson(prepared.componentLines())));
            assembler.applyLoanRecoveries(tenant, run.getId(), loanAllocation.recovered(), context.loansById());
            arrearsAssembler.persistArrearsLines(tenant, run.getId(), employeeId, arrears);
        }
        var summary = PayrollEngine.summarizePayslips(computations);
        ContractorGenerationSummaryResponse contractors = generateContractorPayslips(tenant, run);
        run.setTotalGross(summary.totalGross().add(nz(contractors.totalGross())));
        run.setTotalDeductions(summary.totalDeductions().add(nz(contractors.totalDeductions())));
        run.setTotalTds(summary.totalTds().add(nz(contractors.totalTds())));
        run.setTotalNet(summary.totalNet().add(nz(contractors.totalNet())));
        run.setEmployerCost(summary.employerCost().add(nz(contractors.totalEmployerCost())));
        run.setEmployeeCount((int) summary.employeeCount());
        if (run.getWorkingDays() == null) {
            run.setWorkingDays(workingDays);
        }
        run.setComputeStatus(COMPUTE_COMPLETED);
        run.setLastComputeError(null);
        run.setComputedAt(LocalDateTime.now());
        run.setUpdatedAt(LocalDateTime.now());
    }

    /**
     * Wave S1 bulk FINAL_SETTLEMENT compute: payslips come from the
     * lifecycle-owned {@code ExitSettlementFactPort} facts for the run
     * period (amounts computed lifecycle-side; see the port contract for
     * the gross/deductions/net identity). The salary-structure loop, loan
     * recovery, arrears enrollment/adjustment and contractor generation are
     * all skipped for settlement runs — a settlement payslip is the fact
     * verbatim plus this run's negative-net gate (same 400 as regular runs,
     * transaction rolls back so nothing half-computes). No facts (or no
     * port in legacy wiring) completes like an empty regular run: zero
     * payslips and zero totals. Recalculate reaches here through the same
     * branch after the facade deleted the previous payslips.
     *
     * <p>Wave T2 manual lines: {@code manualByEmployee} (create-supplied, or
     * recalc-replayed from the previous snapshots) merges per employee via
     * {@link #mergeManualLine} before the computation/snapshot mapping, so
     * gross/deductions/net and the snapshot breakup all carry the merged
     * amounts. Supplied lines are also recorded verbatim in the snapshot
     * under {@code "manualLines"} — that snapshot section is the ONLY
     * persistence (no table): recalculate replays it through
     * {@link #manualLinesFromSnapshots}. On create
     * ({@code strictManualEmployees}) a line whose employee has no fact in
     * the period fails 400 listing it (transaction rolls back, so the run
     * row saved moments earlier does not persist either); on recalc replay
     * a line for an employee who no longer has a fact is simply dropped
     * with their payslip.</p>
     */
    private void computeSettlementRun(String tenant, PayrollRun run, PayrollRule rule,
                                      Boolean allowNegativeNet,
                                      Map<String, PayrollRunCreateRequest.ManualSettlementLine> manualByEmployee,
                                      boolean strictManualEmployees) {
        int workingDays = run.getWorkingDays() != null && run.getWorkingDays() > 0
                ? run.getWorkingDays()
                : java.time.YearMonth.of(run.getPeriodYear(), run.getPeriodMonth()).lengthOfMonth();
        run.setWorkingDays(workingDays);
        Map<String, PayrollRunCreateRequest.ManualSettlementLine> manual =
                manualByEmployee == null ? Map.of() : manualByEmployee;
        List<ExitSettlementFactPort.ExitSettlementFact> facts = assembler.settlementFacts(tenant, run);
        if (strictManualEmployees && !manual.isEmpty()) {
            Set<String> factEmployeeIds = new LinkedHashSet<>();
            if (facts != null) {
                for (var fact : facts) {
                    if (fact != null && fact.employeeId() != null) {
                        factEmployeeIds.add(fact.employeeId());
                    }
                }
            }
            List<String> unknown = new ArrayList<>();
            for (String employeeId : manual.keySet()) {
                if (!factEmployeeIds.contains(employeeId)) {
                    unknown.add(employeeId);
                }
            }
            if (!unknown.isEmpty()) {
                throw PayrollMapper.invalid("Manual settlement line(s) reference unknown employee(s) "
                        + "for this settlement period: " + String.join(", ", unknown)
                        + "; supply lines only for employees with an exit in the run period.");
            }
        }
        List<PayslipComputation> computations = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (var fact : facts == null ? List.<ExitSettlementFactPort.ExitSettlementFact>of() : facts) {
            if (fact == null || fact.employeeId() == null || !seen.add(fact.employeeId())) {
                continue;
            }
            PayrollRunCreateRequest.ManualSettlementLine line = manual.get(fact.employeeId());
            ExitSettlementFactPort.ExitSettlementFact effective =
                    line == null ? fact : mergeManualLine(fact, line);
            PayslipComputation computation = assembler.settlementComputation(effective, workingDays);
            if (!Boolean.TRUE.equals(allowNegativeNet) && computation.net() != null
                    && computation.net().signum() < 0) {
                throw PayrollMapper.invalid("Net pay would be negative for employee "
                        + fact.employeeId() + "; pass allowNegativeNet to override.");
            }
            computations.add(computation);
            String snapshot = PayrollRunComputeAssembler.settlementSnapshot(effective);
            if (line != null) {
                snapshot = injectManualLines(snapshot, line);
            }
            payslipRepository.save(PayrollRunComputeAssembler.toPayslip(tenant, run.getId(),
                    fact.employeeId(), computation, rule == null ? null : rule.getVersion(), null,
                    snapshot));
        }
        var summary = PayrollEngine.summarizePayslips(computations);
        run.setTotalGross(summary.totalGross());
        run.setTotalDeductions(summary.totalDeductions());
        run.setTotalTds(summary.totalTds());
        run.setTotalNet(summary.totalNet());
        run.setEmployerCost(summary.employerCost());
        run.setEmployeeCount((int) summary.employeeCount());
        run.setComputeStatus(COMPUTE_COMPLETED);
        run.setLastComputeError(null);
        run.setComputedAt(LocalDateTime.now());
        run.setUpdatedAt(LocalDateTime.now());
    }

    // ------------------------------------------------------------------
    // Wave T2 manual settlement lines: validation, fact merge, snapshot
    // recording and recalculate replay. No persistence beyond the payslip
    // calculation snapshot ("manualLines" section): create supplies the
    // lines, recalculate replays them from the previous snapshots.
    // ------------------------------------------------------------------

    /**
     * Syntactic validation of the create-request lines, before any save:
     * FINAL_SETTLEMENT only, non-blank employee, no duplicates, every
     * supplied amount {@code >= 0}. Null/empty reads as no lines. Returns
     * the lines keyed by employee (insertion order preserved).
     */
    private static Map<String, PayrollRunCreateRequest.ManualSettlementLine> validateManualSettlementLines(
            List<PayrollRunCreateRequest.ManualSettlementLine> lines, String runType) {
        if (lines == null || lines.isEmpty()) {
            return Map.of();
        }
        if (!"FINAL_SETTLEMENT".equals(runType)) {
            throw PayrollMapper.invalid("Manual settlement lines are only supported for "
                    + "FINAL_SETTLEMENT runs (this runType is " + runType + ").");
        }
        Map<String, PayrollRunCreateRequest.ManualSettlementLine> byEmployee = new LinkedHashMap<>();
        for (PayrollRunCreateRequest.ManualSettlementLine line : lines) {
            if (line == null) {
                throw PayrollMapper.invalid("Manual settlement line must not be null.");
            }
            String employeeId = PayrollMapper.trimToNull(line.employeeId());
            if (employeeId == null) {
                throw PayrollMapper.invalid("Manual settlement line employeeId is required.");
            }
            requireNonNegative(employeeId, "noticePay", line.noticePay());
            requireNonNegative(employeeId, "gratuity", line.gratuity());
            requireNonNegative(employeeId, "reimbursement", line.reimbursement());
            requireNonNegative(employeeId, "advances", line.advances());
            requireNonNegative(employeeId, "otherCredits", line.otherCredits());
            requireNonNegative(employeeId, "recoveries", line.recoveries());
            requireNonNegative(employeeId, "statutoryDeductions", line.statutoryDeductions());
            if (byEmployee.putIfAbsent(employeeId, line) != null) {
                throw PayrollMapper.invalid("Duplicate manual settlement line for employee "
                        + employeeId + ".");
            }
        }
        return byEmployee;
    }

    private static void requireNonNegative(String employeeId, String field, BigDecimal value) {
        if (value != null && value.signum() < 0) {
            throw PayrollMapper.invalid("Manual settlement line for employee " + employeeId
                    + ": '" + field + "' must be >= 0.");
        }
    }

    /**
     * Merges one HR line into one lifecycle fact. Merge contract:
     * <ul>
     *   <li>{@code noticePay}, {@code gratuity}, {@code otherCredits} and
     *       {@code statutoryDeductions}: a supplied amount OVERRIDES the
     *       fact value (the preview computes these as zero placeholders).</li>
     *   <li>{@code reimbursement}: the fact record has no slot, so it folds
     *       additively into {@code otherCredits} (on top of any supplied
     *       otherCredits override).</li>
     *   <li>{@code recoveries}: ADDS to the fact recoveries — the fact value
     *       already carries the folded LOP deduction amount, and an override
     *       would silently drop that deduction from the net.</li>
     *   <li>{@code advances}: no fact slot either; folds additively into
     *       {@code recoveries}.</li>
     * </ul>
     * Net moves by the exact delta against the fact
     * ({@code net + creditDelta - deductionDelta}), which preserves the
     * port identity {@code gross - deductions == net} for every fact that
     * satisfies it. Supplied fields clear their matching
     * {@code unavailableReasons} entries; unsupplied fields keep theirs.
     * A line with every amount null merges to the fact verbatim.
     */
    private static ExitSettlementFactPort.ExitSettlementFact mergeManualLine(
            ExitSettlementFactPort.ExitSettlementFact fact,
            PayrollRunCreateRequest.ManualSettlementLine line) {
        BigDecimal noticePay = line.noticePay() != null ? line.noticePay() : nz(fact.noticePay());
        BigDecimal gratuity = line.gratuity() != null ? line.gratuity() : nz(fact.gratuity());
        BigDecimal otherCredits = line.otherCredits() != null ? line.otherCredits() : nz(fact.otherCredits());
        if (line.reimbursement() != null) {
            otherCredits = otherCredits.add(line.reimbursement());
        }
        BigDecimal statutory = line.statutoryDeductions() != null
                ? line.statutoryDeductions() : nz(fact.statutoryDeductions());
        BigDecimal recoveries = nz(fact.recoveries());
        if (line.recoveries() != null) {
            recoveries = recoveries.add(line.recoveries());
        }
        if (line.advances() != null) {
            recoveries = recoveries.add(line.advances());
        }
        BigDecimal creditDelta = noticePay.subtract(nz(fact.noticePay()))
                .add(gratuity.subtract(nz(fact.gratuity())))
                .add(otherCredits.subtract(nz(fact.otherCredits())));
        BigDecimal deductionDelta = recoveries.subtract(nz(fact.recoveries()))
                .add(statutory.subtract(nz(fact.statutoryDeductions())));
        BigDecimal net = nz(fact.netPayable()).add(creditDelta).subtract(deductionDelta);
        return new ExitSettlementFactPort.ExitSettlementFact(fact.employeeId(), fact.employeeCode(),
                fact.lwd(), fact.earnedTillLwd(), fact.leaveEncashment(), noticePay, gratuity,
                fact.lopDays(), otherCredits, recoveries, statutory, net,
                clearUnavailableReasons(fact.unavailableReasons(), line));
    }

    /**
     * Drops the {@code "field: reason"} entries a supplied manual amount
     * now covers ({@code noticePayAmount}, {@code gratuityAmount},
     * {@code reimbursementTotal}, {@code advancesRecovered} — the preview
     * reason keys — plus the payroll-side names). Entries are
     * {@code "; "}-joined; fragments of a kept entry re-join byte-identically.
     * Nothing left reads as null (no unavailable lines).
     */
    private static String clearUnavailableReasons(
            String reasons, PayrollRunCreateRequest.ManualSettlementLine line) {
        if (reasons == null || reasons.isBlank()) {
            return reasons;
        }
        Set<String> cleared = new HashSet<>();
        if (line.noticePay() != null) {
            cleared.add("noticepayamount");
            cleared.add("noticepay");
        }
        if (line.gratuity() != null) {
            cleared.add("gratuityamount");
            cleared.add("gratuity");
        }
        if (line.reimbursement() != null) {
            cleared.add("reimbursementtotal");
            cleared.add("reimbursement");
        }
        if (line.advances() != null) {
            cleared.add("advancesrecovered");
            cleared.add("advances");
        }
        if (line.otherCredits() != null) {
            cleared.add("othercredits");
        }
        if (line.recoveries() != null) {
            cleared.add("recoveries");
        }
        if (line.statutoryDeductions() != null) {
            cleared.add("statutorydeductions");
        }
        if (cleared.isEmpty()) {
            return reasons;
        }
        List<String> kept = new ArrayList<>();
        for (String entry : reasons.split("; ", -1)) {
            String trimmed = entry.trim();
            int colon = trimmed.indexOf(':');
            String key = (colon < 0 ? trimmed : trimmed.substring(0, colon)).trim()
                    .toLowerCase(Locale.ROOT);
            if (!cleared.contains(key)) {
                kept.add(entry);
            }
        }
        return kept.isEmpty() ? null : String.join("; ", kept);
    }

    /**
     * Records the supplied (non-null) manual amounts in the snapshot under
     * {@code "manualLines"}, appended as the last object member so the
     * section is unambiguously the tail of the JSON (the replay parser
     * scopes its search to it, never to the merged top-level fields of the
     * same names). No non-null amount = no section (nothing to replay).
     * The assembler's snapshot builder is untouched: this facade injection
     * is the whole of the T2 snapshot change.
     */
    private static String injectManualLines(
            String snapshot, PayrollRunCreateRequest.ManualSettlementLine line) {
        if (snapshot == null || !snapshot.endsWith("}")) {
            return snapshot;
        }
        StringBuilder section = new StringBuilder();
        appendManualAmount(section, "noticePay", line.noticePay());
        appendManualAmount(section, "gratuity", line.gratuity());
        appendManualAmount(section, "reimbursement", line.reimbursement());
        appendManualAmount(section, "advances", line.advances());
        appendManualAmount(section, "otherCredits", line.otherCredits());
        appendManualAmount(section, "recoveries", line.recoveries());
        appendManualAmount(section, "statutoryDeductions", line.statutoryDeductions());
        if (section.length() == 0) {
            return snapshot;
        }
        return snapshot.substring(0, snapshot.length() - 1)
                + ",\"manualLines\":{" + section + "}}";
    }

    private static void appendManualAmount(StringBuilder section, String field, BigDecimal value) {
        if (value == null) {
            return;
        }
        if (section.length() > 0) {
            section.append(',');
        }
        section.append('"').append(field).append("\":").append(value.toPlainString());
    }

    /**
     * Recalculate replay source: the run's current payslips' snapshots,
     * parsed for their {@code "manualLines"} sections. Called before the
     * facade deletes those payslips. Payslips written before T2 (or without
     * supplied lines) contribute nothing; first payslip per employee wins.
     */
    private Map<String, PayrollRunCreateRequest.ManualSettlementLine> manualLinesFromSnapshots(
            String tenant, String runId) {
        List<Payslip> previous = payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId);
        if (previous == null || previous.isEmpty()) {
            return Map.of();
        }
        Map<String, PayrollRunCreateRequest.ManualSettlementLine> byEmployee = new LinkedHashMap<>();
        for (Payslip payslip : previous) {
            if (payslip == null || payslip.getEmployeeId() == null) {
                continue;
            }
            PayrollRunCreateRequest.ManualSettlementLine line =
                    parseManualLines(payslip.getCalculationSnapshot(), payslip.getEmployeeId());
            if (line != null) {
                byEmployee.putIfAbsent(payslip.getEmployeeId(), line);
            }
        }
        return byEmployee;
    }

    /**
     * Parses one snapshot's trailing {@code "manualLines"} object back into
     * a line (absent field = unsupplied, exactly as recorded). The search
     * is scoped to the substring starting at {@code "manualLines"} — that
     * section is always the last member (see {@link #injectManualLines}) —
     * so merged top-level amounts sharing the field names are never read
     * as manual amounts. Null/unparseable/no-section snapshots read as
     * "no manual line" instead of failing the recalculation.
     */
    private static PayrollRunCreateRequest.ManualSettlementLine parseManualLines(
            String snapshot, String employeeId) {
        if (snapshot == null || snapshot.isBlank()) {
            return null;
        }
        int sectionStart = snapshot.indexOf("\"manualLines\"");
        if (sectionStart < 0) {
            return null;
        }
        String section = snapshot.substring(sectionStart);
        BigDecimal noticePay = manualAmount(section, "noticePay");
        BigDecimal gratuity = manualAmount(section, "gratuity");
        BigDecimal reimbursement = manualAmount(section, "reimbursement");
        BigDecimal advances = manualAmount(section, "advances");
        BigDecimal otherCredits = manualAmount(section, "otherCredits");
        BigDecimal recoveries = manualAmount(section, "recoveries");
        BigDecimal statutory = manualAmount(section, "statutoryDeductions");
        if (noticePay == null && gratuity == null && reimbursement == null && advances == null
                && otherCredits == null && recoveries == null && statutory == null) {
            return null;
        }
        return new PayrollRunCreateRequest.ManualSettlementLine(employeeId, noticePay, gratuity,
                reimbursement, advances, otherCredits, recoveries, statutory);
    }

    private static BigDecimal manualAmount(String section, String field) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(field)
                + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)").matcher(section);
        if (!matcher.find()) {
            return null;
        }
        try {
            return new BigDecimal(matcher.group(1));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
