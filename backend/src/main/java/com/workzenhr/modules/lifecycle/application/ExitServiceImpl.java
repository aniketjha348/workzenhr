package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.ExitFlowConfig;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.infrastructure.ExitFlowConfigRepository;
import com.workzenhr.modules.lifecycle.infrastructure.ExitRecordRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.platform.tenant.AssetCustodyPort;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeeExitPort;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import com.workzenhr.platform.tenant.ExitPayrollPort;
import com.workzenhr.platform.tenant.ExpenseSettlementPort;
import com.workzenhr.platform.tenant.LeaveEncashmentPort;
import com.workzenhr.platform.tenant.LoanAdvancePort;
import com.workzenhr.platform.tenant.SettlementPayslipExistencePort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Exits (initiate / cancel / settle / preview) — port of the TS exit services
 * plus {@code exit-calculations.server.ts}.
 *
 * <p><b>Rules kept:</b> LWD cannot precede the notice date (422); employee must
 * be live (404) and not EXITED (422); second in-flight exit conflicts (409);
 * initiate flips to NOTICE_PERIOD and seeds the EXIT checklist (flow steps,
 * else active templates; {@code due = LWD + offsetDays}); cancel restores the
 * pre-exit status and soft-deletes the checklist; settle applies the PAY-N04
 * guard (409) plus its converse (Wave T2: a bulk FINAL_SETTLEMENT payslip
 * for the LWD month, via {@code SettlementPayslipExistencePort} when wired),
 * flips to EXITED, notifies and audits.
 *
 * <p><b>Refactor (no behaviour/contract change):</b> this facade keeps the
 * {@code @Transactional} orchestration and guards; plain helpers do the rest —
 * {@link ExitFlowSeeder} (step parsing + seeding), {@link SettlementCalculator}
 * (F&amp;F math + settlement JSON), {@link ExitFlowResolver} (flowId validation +
 * auto-resolve). Helper saves join this transaction; no cross-proxy semantics.</p>
 */
@Service
public class ExitServiceImpl implements ExitService {

    static final String PREVIEW_UNAVAILABLE_MESSAGE =
            "Settlement preview is unavailable: no salary base is known for this employee "
                    + "(add a payroll salary structure or an employee salary), or the exit has no "
                    + "valid last-working date.";

    // V14 unavailable-line reasons; canonical definitions in SettlementCalculator.
    static final String REASON_NOTICE_PAY = SettlementCalculator.REASON_NOTICE_PAY;
    static final String REASON_GRATUITY = SettlementCalculator.REASON_GRATUITY;
    static final String REASON_LOP = SettlementCalculator.REASON_LOP;
    static final String REASON_REIMBURSEMENT = SettlementCalculator.REASON_REIMBURSEMENT;
    static final String REASON_ADVANCES = SettlementCalculator.REASON_ADVANCES;

    private final ExitRecordRepository exitRecordRepository;
    private final HrTaskRepository taskRepository;
    // Foundation ports (null in the legacy/testing constructor = documented fallbacks).
    private final EmployeeExitPort employeeExitPort;
    private final ExitPayrollPort exitPayrollPort;
    private final LeaveEncashmentPort leaveEncashmentPort;
    private final AssetCustodyPort assetCustodyPort;
    private final EmployeeNotificationPort employeeNotificationPort;
    private final TenantAuditPort tenantAuditPort;
    private final AttendanceLopPort lopPort;
    // Converse PAY-N04 guard (Wave T2): null in legacy wiring = skip (legacy behaviour).
    private final SettlementPayslipExistencePort settlementPayslipExistencePort;
    // F&F auto-lines (optional setters): when wired, preview and settle fall
    // back to the employee's real approved-expense / active-loan balances.
    private ExpenseSettlementPort expenseSettlementPort;
    private LoanAdvancePort loanAdvancePort;
    // Extracted non-transactional helpers (instantiated here so legacy
    // constructors keep working; no cross-proxy transaction semantics).
    private final ExitFlowSeeder flowSeeder;
    private final ExitFlowResolver flowResolver;

    // Package-private (not private) so same-package tests can wire flow/LOP collaborators.
    ExitServiceImpl(ExitRecordRepository exitRecordRepository, HrTaskRepository taskRepository,
                    HrTaskTemplateRepository templateRepository, EmployeeExitPort employeeExitPort,
                    ExitPayrollPort exitPayrollPort, LeaveEncashmentPort leaveEncashmentPort,
                    AssetCustodyPort assetCustodyPort, EmployeeNotificationPort employeeNotificationPort,
                    TenantAuditPort tenantAuditPort, ExitFlowConfigRepository exitFlowRepository,
                    AttendanceLopPort lopPort) {
        this(exitRecordRepository, taskRepository, templateRepository,
                employeeExitPort, exitPayrollPort, leaveEncashmentPort, assetCustodyPort,
                employeeNotificationPort, tenantAuditPort, exitFlowRepository,
                lopPort, null);
    }

    /** Primary wiring (Wave T2 adds the converse-guard port; null = guard skipped). */
    ExitServiceImpl(ExitRecordRepository exitRecordRepository, HrTaskRepository taskRepository,
                    HrTaskTemplateRepository templateRepository, EmployeeExitPort employeeExitPort,
                    ExitPayrollPort exitPayrollPort, LeaveEncashmentPort leaveEncashmentPort,
                    AssetCustodyPort assetCustodyPort, EmployeeNotificationPort employeeNotificationPort,
                    TenantAuditPort tenantAuditPort, ExitFlowConfigRepository exitFlowRepository,
                    AttendanceLopPort lopPort,
                    SettlementPayslipExistencePort settlementPayslipExistencePort) {
        this.exitRecordRepository = exitRecordRepository;
        this.taskRepository = taskRepository;
        this.employeeExitPort = employeeExitPort;
        this.exitPayrollPort = exitPayrollPort;
        this.leaveEncashmentPort = leaveEncashmentPort;
        this.assetCustodyPort = assetCustodyPort;
        this.employeeNotificationPort = employeeNotificationPort;
        this.tenantAuditPort = tenantAuditPort;
        this.lopPort = lopPort;
        this.settlementPayslipExistencePort = settlementPayslipExistencePort;
        this.flowSeeder = new ExitFlowSeeder(taskRepository, templateRepository);
        this.flowResolver = new ExitFlowResolver(exitFlowRepository);
    }

    @Autowired
    public ExitServiceImpl(ExitRecordRepository exitRecordRepository, HrTaskRepository taskRepository,
                           HrTaskTemplateRepository templateRepository, EmployeeExitPort employeeExitPort,
                           ExitPayrollPort exitPayrollPort, LeaveEncashmentPort leaveEncashmentPort,
                           AssetCustodyPort assetCustodyPort, EmployeeNotificationPort employeeNotificationPort,
                           TenantAuditPort tenantAuditPort, ExitFlowConfigRepository exitFlowRepository,
                           ObjectProvider<AttendanceLopPort> lopPortProvider,
                           ObjectProvider<SettlementPayslipExistencePort> settlementPayslipExistencePortProvider) {
        this(exitRecordRepository, taskRepository, templateRepository,
                employeeExitPort, exitPayrollPort, leaveEncashmentPort, assetCustodyPort,
                employeeNotificationPort, tenantAuditPort, exitFlowRepository,
                lopPortProvider == null ? null : lopPortProvider.getIfAvailable(),
                settlementPayslipExistencePortProvider == null ? null
                        : settlementPayslipExistencePortProvider.getIfAvailable());
    }

    /** Optional F&F auto-line sources (absent = line stays manual/unavailable). */
    @Autowired(required = false)
    public void setExpenseSettlementPort(ExpenseSettlementPort expenseSettlementPort) {
        this.expenseSettlementPort = expenseSettlementPort;
    }

    @Autowired(required = false)
    public void setLoanAdvancePort(LoanAdvancePort loanAdvancePort) {
        this.loanAdvancePort = loanAdvancePort;
    }

    /** Pre-V14 wiring (tests): no exit flows, no LOP port — behaviour unchanged. */
    public ExitServiceImpl(ExitRecordRepository exitRecordRepository, HrTaskRepository taskRepository,
                           HrTaskTemplateRepository templateRepository, EmployeeExitPort employeeExitPort,
                           ExitPayrollPort exitPayrollPort, LeaveEncashmentPort leaveEncashmentPort,
                           AssetCustodyPort assetCustodyPort, EmployeeNotificationPort employeeNotificationPort,
                           TenantAuditPort tenantAuditPort) {
        this(exitRecordRepository, taskRepository, templateRepository,
                employeeExitPort, exitPayrollPort, leaveEncashmentPort, assetCustodyPort,
                employeeNotificationPort, tenantAuditPort, null, (AttendanceLopPort) null);
    }

    /** Legacy/testing constructor: employee/payroll/leave/assets side effects disabled. */
    public ExitServiceImpl(ExitRecordRepository exitRecordRepository,
                           HrTaskRepository taskRepository,
                           HrTaskTemplateRepository templateRepository) {
        this(exitRecordRepository, taskRepository, templateRepository,
                null, null, null, null, null, null);
    }

    // --- Queries ---

    @Override
    @Transactional(readOnly = true)
    public ExitListResponseDto listExits(LifecycleActorContext ctx) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        List<ExitRecord> records = exitRecordRepository.findByTenantIdOrderByInitiatedAtDesc(tenantId, Pageable.ofSize(100));
        List<ExitRecordDto> rows = new ArrayList<>();
        if (records != null && !records.isEmpty()) {
            Map<String, int[]> counts = flowSeeder.countTasksForRecords(tenantId, records);
            for (ExitRecord record : records) {
                if (record != null) {
                    rows.add(toDTO(record, facts(tenantId, record.getEmployeeId()), counts.get(record.getId())));
                }
            }
        }
        return new ExitListResponseDto(rows);
    }

    @Override
    @Transactional(readOnly = true)
    public ExitDetailResponseDto getExitDetail(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        ExitRecord record = findById(id, tenantId);
        List<HrTask> tasks = taskRepository
                .findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, record.getId());
        List<HrTaskDto> taskDtos = new ArrayList<>();
        int done = 0;
        if (tasks != null) {
            for (HrTask task : tasks) {
                if (task != null) {
                    taskDtos.add(TaskServiceImpl.toDTO(task));
                    if ("DONE".equals(task.getStatus())) {
                        done++;
                    }
                }
            }
        }
        ExitEmployeeFacts facts = facts(tenantId, record.getEmployeeId());
        ExitPreviewDto preview;
        try {
            preview = previewFor(tenantId, record, facts);
        } catch (BusinessException unavailable) {
            preview = null;
        }
        int total = taskDtos.size();
        return new ExitDetailResponseDto(toDTO(record, facts, new int[] {total, done}), taskDtos, preview);
    }

    // --- Initiate / cancel / settle ---

    @Override
    @Transactional
    public ExitResponseDto initiateExit(LifecycleActorContext ctx, ExitInitiateRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        if (body == null || body.employeeId() == null || body.employeeId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Employee is required.");
        }
        if (body.lastWorkingDate() != null && body.noticeDate() != null
                && body.lastWorkingDate().compareTo(body.noticeDate()) < 0) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Last working date cannot be before the notice date.");
        }
        ExitEmployeeFacts facts = requireEmployee(tenantId, body.employeeId());
        if ("EXITED".equals(facts.employmentStatus())) {
            throw new BusinessException("EMPLOYEE_EXITED", 422, "This employee has already exited.");
        }
        Optional<ExitRecord> active = exitRecordRepository.findFirstByTenantIdAndEmployeeIdAndStatusIn(
                tenantId, body.employeeId(), List.of("INITIATED", "IN_PROGRESS"));
        if (active.isPresent()) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "An exit is already in progress for this employee.");
        }

        String exitType = body.type() != null ? body.type() : "RESIGNATION";
        ExitFlowConfig flow = flowResolver.resolve(tenantId, exitType, body.flowId());

        ExitRecord record = new ExitRecord();
        record.setTenantId(tenantId);
        record.setEmployeeId(body.employeeId());
        record.setType(exitType);
        record.setReason(body.reason());
        record.setNoticeDate(body.noticeDate());
        record.setLastWorkingDate(body.lastWorkingDate());
        record.setStatus("INITIATED");
        record.setInitiatedBy(ctx.actorEmail());
        record.setNotes(body.notes());
        record.setFlowId(flow != null ? flow.getId() : null);
        ExitRecord saved = exitRecordRepository.save(record);
        if (saved != null) {
            record = saved;
        }

        int taskCount = flow != null
                ? flowSeeder.seedFlowTasks(tenantId, record, flow, body.lastWorkingDate())
                : flowSeeder.seedTemplateTasks(tenantId, record, body.lastWorkingDate());

        if (employeeExitPort != null) {
            employeeExitPort.markNoticePeriod(tenantId, body.employeeId(), body.lastWorkingDate());
            employeeExitPort.appendEvent(tenantId, body.employeeId(), "EXIT",
                    "Exit initiated — " + exitTypeLabel(record.getType())
                            + " — last working day " + body.lastWorkingDate(),
                    ctx.actorEmail());
        }
        notifyEmployee(tenantId, body.employeeId(), "Exit process initiated",
                "An exit has been initiated for you. Your last working day is " + body.lastWorkingDate() + ".");
        writeAudit(ctx, tenantId, record.getId(), "lifecycle.exit.initiated",
                "Initiated exit (" + exitTypeLabel(record.getType()) + ") for "
                        + facts.employeeName() + " (" + facts.employeeCode() + "), last working day "
                        + body.lastWorkingDate() + ".",
                "{\"type\":" + jsonString(record.getType()) + ",\"noticeDate\":" + jsonString(body.noticeDate())
                        + ",\"lastWorkingDate\":" + jsonString(body.lastWorkingDate())
                        + ",\"tasksCreated\":" + taskCount + "}");
        return new ExitResponseDto(toDTO(record, facts, new int[] {taskCount, 0}));
    }

    @Override
    @Transactional
    public ExitResponseDto cancelExit(LifecycleActorContext ctx, String id, ExitCancelRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        ExitRecord record = findById(id, tenantId);
        if (!isActiveStatus(record.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only exits in INITIATED or IN_PROGRESS can be cancelled (current status: "
                            + record.getStatus() + ").");
        }
        ExitEmployeeFacts facts = facts(tenantId, record.getEmployeeId());
        record.setStatus("CANCELLED");
        if (body != null && body.notes() != null) {
            record.setNotes(body.notes());
        }
        ExitRecord saved = exitRecordRepository.save(record);
        if (saved != null) {
            record = saved;
        }
        // Soft-delete the cancelled exit's checklist (rows stay for audit).
        flowSeeder.softDeleteChecklist(tenantId, record.getId());
        String restoreStatus = facts == null ? "ACTIVE" : facts.restoreStatus();
        if (employeeExitPort != null) {
            employeeExitPort.restoreAfterCancel(tenantId, record.getEmployeeId(), restoreStatus);
            employeeExitPort.appendEvent(tenantId, record.getEmployeeId(), "STATUS_CHANGE",
                    "Exit cancelled — employment status restored to " + restoreStatus + ".",
                    ctx.actorEmail());
        }
        writeAudit(ctx, tenantId, record.getId(), "lifecycle.exit.cancelled",
                "Cancelled exit for " + SettlementCalculator.displayName(facts) + ".",
                "{\"restoredStatus\":" + jsonString(restoreStatus) + "}");
        return new ExitResponseDto(toDTO(record, facts, null));
    }

    @Override
    @Transactional
    public ExitResponseDto settleExit(LifecycleActorContext ctx, String id, ExitSettleRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        ExitRecord record = findById(id, tenantId);
        if (!isActiveStatus(record.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only exits in INITIATED or IN_PROGRESS can be settled (current status: "
                            + record.getStatus() + ").");
        }
        // PAY-N04 double-pay guard: never pay the LWD month twice.
        Integer[] period = ExitFlowSeeder.yearMonth(record.getLastWorkingDate());
        if (period != null && exitPayrollPort != null
                && exitPayrollPort.hasPayslipForMonth(tenantId, record.getEmployeeId(), period[0], period[1])) {
            throw new BusinessException("PAYSLIP_EXISTS_FOR_LWD_MONTH", 409,
                    "A payslip for the last working month already exists (an APPROVED/PAID payroll run); "
                            + "adjust payroll or reverse it before settling F&F.");
        }
        // Converse PAY-N04 guard (Wave T2): a bulk FINAL_SETTLEMENT payslip
        // for the LWD month already paid this employee; settling here would
        // pay the same F&F twice. Absent port (legacy wiring) = skipped.
        if (period != null && settlementPayslipExistencePort != null
                && settlementPayslipExistencePort.hasSettlementPayslip(
                        tenantId, record.getEmployeeId(), period[0], period[1])) {
            throw new BusinessException("SETTLEMENT_PAYSLIP_EXISTS_FOR_LWD_MONTH", 409,
                    "A FINAL_SETTLEMENT payslip for the last working month already exists "
                            + "(a bulk settlement run already paid this employee for that month); "
                            + "cancel or reverse that settlement run before settling F&F here.");
        }

        BigDecimal otherCredits = body != null && body.otherCredits() != null ? body.otherCredits() : BigDecimal.ZERO;
        BigDecimal recoveries = body != null && body.recoveries() != null ? body.recoveries() : BigDecimal.ZERO;
        BigDecimal statutoryDeductions = body != null && body.statutoryDeductions() != null
                ? body.statutoryDeductions() : BigDecimal.ZERO;
        // V14 manual lines: supplied values are real HR inputs; nulls become
        // explicit ZERO plus an unavailableReasons entry (never fabricated).
        BigDecimal noticePay = body != null && body.noticePayAmount() != null ? body.noticePayAmount() : BigDecimal.ZERO;
        BigDecimal gratuity = body != null && body.gratuityAmount() != null ? body.gratuityAmount() : BigDecimal.ZERO;
        BigDecimal autoReimbursement = autoReimbursement(tenantId, record.getEmployeeId());
        BigDecimal autoAdvances = autoAdvances(tenantId, record.getEmployeeId());
        BigDecimal reimbursement = body != null && body.reimbursementTotal() != null
                ? body.reimbursementTotal() : zeroIfNull(autoReimbursement);
        BigDecimal advances = body != null && body.advancesRecovered() != null
                ? body.advancesRecovered() : zeroIfNull(autoAdvances);
        boolean reimbursementKnown = (body != null && body.reimbursementTotal() != null)
                || autoReimbursement != null;
        boolean advancesKnown = (body != null && body.advancesRecovered() != null)
                || autoAdvances != null;

        ExitEmployeeFacts facts = facts(tenantId, record.getEmployeeId());
        SettlementCalculator.ExitNumbers numbers = computeNumbers(tenantId, record, facts);
        ExitSettlementDto settlement = SettlementCalculator.settlement(numbers, body,
                otherCredits, recoveries, statutoryDeductions,
                noticePay, gratuity, reimbursement, advances,
                reimbursementKnown, advancesKnown);

        record.setStatus("SETTLED");
        record.setSettlement(toSettlementJson(settlement));
        record.setSettledAt(Instant.now());
        record.setSettledBy(ctx.actorEmail());
        if (body != null && body.notes() != null) {
            record.setNotes(body.notes());
        }
        ExitRecord saved = exitRecordRepository.save(record);
        if (saved != null) {
            record = saved;
        }
        boolean exited = false;
        if (employeeExitPort != null) {
            exited = employeeExitPort.markExited(tenantId, record.getEmployeeId(), record.getLastWorkingDate());
            employeeExitPort.appendEvent(tenantId, record.getEmployeeId(), "EXIT",
                    "Full & final settled — net payable ₹"
                            + (settlement.netPayable() == null ? "0" : settlement.netPayable().toPlainString()),
                    ctx.actorEmail());
        }
        if (exited) {
            notifyEmployee(tenantId, record.getEmployeeId(), "Full & final settlement processed",
                    "Your full & final settlement has been processed.");
        }
        writeAudit(ctx, tenantId, record.getId(), "lifecycle.exit.settled",
                "Settled full & final for " + SettlementCalculator.displayName(facts) + " — net payable ₹"
                        + (settlement.netPayable() == null ? "0" : settlement.netPayable().toPlainString()) + ".",
                toSettlementJson(settlement));
        return new ExitResponseDto(toDTO(record, facts, flowSeeder.countForExit(tenantId, record.getId())));
    }

    // --- Settlement preview ---

    @Override
    @Transactional(readOnly = true)
    public ExitPreviewDto previewSettlement(LifecycleActorContext ctx, String exitId) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        ExitRecord record = findById(exitId, tenantId);
        ExitPreviewDto preview = previewFor(tenantId, record, facts(tenantId, record.getEmployeeId()));
        if (preview == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, PREVIEW_UNAVAILABLE_MESSAGE);
        }
        return preview;
    }

    /** SETTLED records serve the stored breakdown; live records compute via {@link SettlementCalculator}. */
    private ExitPreviewDto previewFor(String tenantId, ExitRecord record, ExitEmployeeFacts facts) {
        if ("SETTLED".equals(record.getStatus()) && record.getSettlement() != null) {
            ExitSettlementDto settlement = SettlementCalculator.parseSettlement(record.getSettlement());
            if (settlement != null) {
                return SettlementCalculator.previewFromSettlement(settlement);
            }
        }
        SettlementCalculator.ExitNumbers numbers = computeNumbers(tenantId, record, facts);
        if (numbers == null) {
            return null;
        }
        return SettlementCalculator.previewFromNumbers(numbers,
                autoReimbursement(tenantId, record.getEmployeeId()),
                autoAdvances(tenantId, record.getEmployeeId()));
    }

    /** Approved-but-unpaid expense claims (null = port absent/failing → unavailable line). */
    private BigDecimal autoReimbursement(String tenantId, String employeeId) {
        if (expenseSettlementPort == null) {
            return null;
        }
        try {
            return expenseSettlementPort.outstandingReimbursement(tenantId, employeeId);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Outstanding principal on active loans (null = port absent/failing → unavailable line). */
    private BigDecimal autoAdvances(String tenantId, String employeeId) {
        if (loanAdvancePort == null) {
            return null;
        }
        try {
            return loanAdvancePort.outstandingAdvances(tenantId, employeeId);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** Gathers port results in the original call order; math in {@link SettlementCalculator}. */
    private SettlementCalculator.ExitNumbers computeNumbers(String tenantId, ExitRecord record,
                                                            ExitEmployeeFacts facts) {
        if (record == null || (facts == null && exitPayrollPort == null)) {
            return null;
        }
        String employeeId = record.getEmployeeId();
        String lastWorkingDate = record.getLastWorkingDate();
        BigDecimal salaryBase = exitPayrollPort == null
                ? null
                : exitPayrollPort.salaryBase(tenantId, employeeId, lastWorkingDate).orElse(null);
        if (salaryBase == null && facts != null) {
            salaryBase = facts.salaryMonthly();
        }
        // A settlement computed on an unknown salary would be fabricated pay. Refuse.
        if (salaryBase == null) {
            return null;
        }
        BigDecimal lopDays = lopDaysFor(tenantId, employeeId, lastWorkingDate);
        BigDecimal encashedDays = leaveEncashmentPort == null
                ? BigDecimal.ZERO
                : leaveEncashmentPort.encashableDays(tenantId, employeeId, lastWorkingDate);
        long unreturned = assetCustodyPort == null ? 0
                : assetCustodyPort.unreturnedAssignmentCount(tenantId, employeeId);
        return SettlementCalculator.compute(salaryBase, SettlementCalculator.parseLastWorkingDate(lastWorkingDate),
                encashedDays, lopDays, unreturned);
    }

    /** LOP days in the final month (1st..LWD); null = unavailable (port absent/failing or no valid LWD). */
    private BigDecimal lopDaysFor(String tenantId, String employeeId, String lastWorkingDate) {
        if (lopPort == null) {
            return null;
        }
        LocalDate lwd = SettlementCalculator.parseLastWorkingDate(lastWorkingDate);
        if (lwd == null) {
            return null;
        }
        try {
            return SettlementCalculator.lopDays(lopPort.lopDaysByEmployee(tenantId, lwd.withDayOfMonth(1), lwd), employeeId);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    // --- Helpers ---

    private ExitEmployeeFacts facts(String tenantId, String employeeId) {
        return employeeExitPort == null ? null : employeeExitPort.findEmployee(tenantId, employeeId).orElse(null);
    }

    private ExitEmployeeFacts requireEmployee(String tenantId, String employeeId) {
        if (employeeExitPort == null) {
            // Legacy/test wiring: no employee source, so only the id is known.
            return new ExitEmployeeFacts(employeeId, null, null, "ACTIVE", null, null, null, null, null, null);
        }
        return employeeExitPort.findEmployee(tenantId, employeeId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Employee not found."));
    }

    private ExitRecord findById(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Exit record not found.");
        }
        return exitRecordRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Exit record not found."));
    }

    private static boolean isActiveStatus(String status) {
        return "INITIATED".equals(status) || "IN_PROGRESS".equals(status);
    }

    private void notifyEmployee(String tenantId, String employeeId, String title, String body) {
        if (employeeNotificationPort == null) {
            return;
        }
        try {
            employeeNotificationPort.notifyEmployee(new EmployeeNotification(tenantId, employeeId, title, body, null, null));
        } catch (RuntimeException ignored) {
            // in-app delivery is best-effort; the exit transaction must not fail because of it
        }
    }

    private void writeAudit(LifecycleActorContext ctx, String tenantId, String recordId, String action,
                            String summary, String metadataJson) {
        if (tenantAuditPort == null) {
            return;
        }
        try {
            tenantAuditPort.write(tenantId, ctx.actorEmail(), ctx.actorRole(), action,
                    "EXIT_RECORD", recordId, summary, metadataJson);
        } catch (RuntimeException ignored) {
            // audit is best-effort, never blocks the business transition
        }
    }

    // --- Delegates preserving pre-refactor entry points (tests, PreboardingServiceImpl.addDays) ---

    static String addDays(String dateStr, int days) { return ExitFlowSeeder.addDays(dateStr, days); }
    static String exitTypeLabel(String type) { return ExitFlowResolver.exitTypeLabel(type); }
    static ExitRecordDto toDTO(ExitRecord r, ExitEmployeeFacts facts, int[] taskCounts) {
        return SettlementCalculator.toRecordDto(r, facts, taskCounts);
    }
    static String toSettlementJson(ExitSettlementDto s) { return SettlementCalculator.toSettlementJson(s); }
    static ExitSettlementDto parseSettlement(String json) { return SettlementCalculator.parseSettlement(json); }
    static List<FlowStep> parseClearanceSteps(String json) { return ExitFlowSeeder.parseClearanceSteps(json); }
    private static String jsonString(String value) { return SettlementCalculator.jsonString(value); }

    /** One clearance step parsed from an {@code ExitFlowConfig.clearanceSteps} object. */
    record FlowStep(String title, String category, String description, Integer offsetDays,
                    String assigneeEmail, Boolean mandatory, Integer remindBeforeDays) {
    }
}
