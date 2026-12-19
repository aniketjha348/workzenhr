package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.payroll.calculators.ComputePayslipInput;
import com.workzenhr.modules.payroll.calculators.FbpCalculator;
import com.workzenhr.modules.payroll.calculators.InvestmentProofLike;
import com.workzenhr.modules.payroll.calculators.LoanCalculator;
import com.workzenhr.modules.payroll.calculators.LoanRecoveryAllocation;
import com.workzenhr.modules.payroll.calculators.PayrollComponentLine;
import com.workzenhr.modules.payroll.calculators.PayrollEngine;
import com.workzenhr.modules.payroll.calculators.PayrollEngineConfig;
import com.workzenhr.modules.payroll.calculators.PayrollEngineShared;
import com.workzenhr.modules.payroll.calculators.PayrollProcessingConfig;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryComponents;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
import com.workzenhr.modules.payroll.calculators.StatutoryPresetsFy;
import com.workzenhr.modules.payroll.calculators.TaxDeclarations;
import com.workzenhr.modules.payroll.calculators.TaxProfileInput;
import com.workzenhr.modules.payroll.calculators.TemplateComponentLineLike;
import com.workzenhr.modules.payroll.calculators.YtdContext;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.EmployeeFbpProof;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;
import com.workzenhr.modules.payroll.domain.EmployeeTaxProfile;
import com.workzenhr.modules.payroll.domain.InvestmentProof;
import com.workzenhr.modules.payroll.domain.LoanInstallment;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.domain.SalaryTemplate;
import com.workzenhr.modules.payroll.domain.TemplateComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpProofRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollPayGroupRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryStructureRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.ExitSettlementFactPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Compute-input assembly extracted from {@link PayrollRunServiceImpl}
 * (mechanical file-size refactor; no behaviour change).
 *
 * <p><b>Transaction note:</b> this component carries NO {@code @Transactional}
 * annotation and is never invoked through a transaction boundary of its own.
 * {@code PayrollRunServiceImpl} keeps every {@code @Transactional} boundary
 * exactly as before and calls this assembler from inside those methods, so
 * repository reads/saves performed here (loan recovery apply/revert) join the
 * facade's existing transaction and roll back with it precisely as the
 * previous private methods did. Only assembly/mapping logic that used to be
 * private helpers of the facade lives here.
 *
 * <p>Computation runs on vendor presets overlaid by the tenant pack
 * (the Zoho Payroll model): statutory rates ship as pre-configured per-FY
 * preset DATA ({@code StatutoryPresetsFy} — PF 12%/12%, ESI 0.75%/3.25%,
 * TDS slabs per Finance Act), and a tenant may publish its own versioned
 * {@code payroll_rules.config} JSON (PayrollRuleService) which overlays the
 * preset field-by-field ({@code normalizedConfig}). No rule published simply
 * means "use the preset as-is" — computation never refuses for a missing
 * tenant pack, and no user certifies anything. Rates stay DATA (versioned,
 * effective-dated, editable by the tenant admin), never buried in engine
 * math (master prompt section 3.8H).
 *
 * <p><b>Per-employee computation inputs (Zoho model):</b> the employee's
 * stored tax profile for the FY (regime, rent, prior-employer and other
 * income, house-property loss, JSON declarations) feeds
 * {@link TaxProfileInput}; VERIFIED investment proofs override the declared
 * figures per section via {@link TaxDeclarations}; TDS annualises on an
 * Actual+Projection basis from earlier PAID runs of the same FY
 * ({@link YtdContext}, current month included in the remaining count);
 * with no earlier PAID payslip in the FY, the first-payslip context is
 * zero YTD with remaining months from max(joining, FY-start, current
 * period) through March (Task 10 H2 as amended by ruling R1 — never the
 * engine's ×12 null-YTD annualisation);
 * loss-of-pay days are the explicit request input ({@code employeeLopDays},
 * fractional since Wave AD) with the attendance feed underneath (ABSENT
 * = 1 day, HALF_DAY = 0.5, ON_LEAVE paid; manual input replaces the feed
 * per employee, never adds to it - so no double deduction); templates
 * resolve employee-linked > tenant default > legacy, skipping templates
 * not yet effective in the period (Wave AD); and an approved loan's installment due
 * this period is recovered through {@code otherDeductions} only up to what
 * the payslip can carry after statutory deductions, strictly in due order
 * ({@link LoanCalculator#allocateLoanRecovery}) - an installment the budget
 * cannot cover stays PENDING. When the tenant maintains a default salary
 * template, its component lines (FIXED / PERCENT_OF_BASIC /
 * PERCENT_OF_GROSS over the structure bases, evaluated by
 * {@link SalaryComponents#componentLinesFromTemplate}) become the compute
 * basis instead of the legacy four buckets; a tenant with no default
 * template (or an empty one) keeps the legacy {@link SalaryInput} path,
 * and a template line referencing a missing/deleted component fails the
 * compute loudly (400) rather than silently evaluating to zero.
 *
 * <p><b>Wave S1 FBP:</b> an employee with FY enrollments under active plans
 * (merged across plans; a component shared by two of the employee's plans,
 * an unknown plan, a vanished plan component, or a restrict-override
 * violation fails the compute 400) has each plan head overridden to its
 * {@code FbpCalculator.effectiveMonthly} after template evaluation —
 * REIMBURSEMENT heads re-categorised EARNING (paid inside gross, exempt
 * from TDS via {@code fbpExemptAnnual = proratedExempt × 12}), EARNING
 * heads taxable as normal. The basket is the CTC basis minus non-FBP,
 * non-residual earnings; the residual lands on the BALANCE_OF_CTC /
 * OTHER_ALLOWANCES line (set, not added — see {@link #applyFbp}) or a
 * synthetic OTHER_ALLOWANCES line. No enrollment = input unchanged.
 *
 * <p><b>Wave T1 proof gating + snapshot.</b> When ANY V28 proof row exists
 * for (employee, component, FY), that head's exempt contribution caps at the
 * APPROVED proof amount prorated by paid/working days (PENDING/REJECTED
 * approve nothing, cap 0); with no proof row the legacy exempt =
 * allocated rule applies untouched. Paid amounts are never gated — only
 * {@code fbpExemptAnnual} shrinks. FBP-applied payslips carry the breakup
 * in the calculation snapshot (per-line {@code fbp} metadata + summary;
 * root stays the legacy line array so GL/arrears readers are unaffected).</p>
 *
 * <p><b>Wave S1 settlement:</b> {@code FINAL_SETTLEMENT} runs never enter
 * the structure loop (see the facade); this assembler only maps
 * {@link ExitSettlementFactPort} facts to payslip computations/snapshots.</p>
 */
@Component
public class PayrollRunComputeAssembler {

    private static final String PAID = "PAID";
    private static final String PAYMENT_PENDING = "PENDING";
    private static final String VERIFIED = "VERIFIED";
    private static final String APPROVED_LOAN = "APPROVED";
    private static final String CLOSED_LOAN = "CLOSED";
    private static final String PENDING_INSTALLMENT = "PENDING";
    private static final String RECOVERED_INSTALLMENT = "RECOVERED";

    private static final ObjectMapper RULE_MAPPER = new ObjectMapper();

    private final PayrollRunRepository runRepository;
    private final PayslipRepository payslipRepository;
    private final PayrollRuleRepository ruleRepository;
    private final SalaryStructureRepository structureRepository;
    private final EmployeeTaxProfileRepository taxProfileRepository;
    private final InvestmentProofRepository investmentProofRepository;
    private final EmployeeLoanRepository loanRepository;
    private final LoanInstallmentRepository installmentRepository;
    private final SalaryTemplateRepository templateRepository;
    private final TemplateComponentRepository templateLineRepository;
    private final SalaryComponentRepository componentRepository;
    private final AttendanceLopPort attendanceLopPort;
    private final EmployeePayrollProfilePort payrollProfilePort;
    /** Wave R1 pay-group scoping; null in legacy wiring (runs then carry no pay group). */
    private final PayrollPayGroupRepository payGroupRepository;
    private final PayGroupMembershipResolver membershipResolver;
    /** Wave S1 FBP enrollments; null in legacy wiring (= no FBP, payslips unchanged). */
    private final FbpPlanRepository fbpPlanRepository;
    private final FbpPlanComponentRepository fbpPlanComponentRepository;
    private final EmployeeFbpAllocationRepository fbpAllocationRepository;
    /** Wave T1 FBP proofs; null in legacy wiring (= no proof rows anywhere, legacy exempt applies). */
    private final EmployeeFbpProofRepository fbpProofRepository;
    /** Wave S1 bulk settlement facts; null in legacy wiring (= no facts, settlement runs complete empty). */
    private final ExitSettlementFactPort exitSettlementFactPort;

    public PayrollRunComputeAssembler(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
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
        this(runRepository, payslipRepository, ruleRepository, structureRepository, taxProfileRepository,
                investmentProofRepository, loanRepository, installmentRepository, templateRepository,
                templateLineRepository, componentRepository, attendanceLopPort, payrollProfilePort, null, null);
    }

    /** Legacy fifteen-arg wiring (pay groups, no FBP/settlement sources). */
    public PayrollRunComputeAssembler(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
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
                                      PayrollPayGroupRepository payGroupRepository,
                                      PayGroupMembershipResolver membershipResolver) {
        this(runRepository, payslipRepository, ruleRepository, structureRepository, taxProfileRepository,
                investmentProofRepository, loanRepository, installmentRepository, templateRepository,
                templateLineRepository, componentRepository, attendanceLopPort, payrollProfilePort,
                payGroupRepository, membershipResolver, null, null, null, null);
    }

    /** Legacy nineteen-arg wiring (FBP/settlement sources, no proof source). */
    public PayrollRunComputeAssembler(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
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
                                      PayrollPayGroupRepository payGroupRepository,
                                      PayGroupMembershipResolver membershipResolver,
                                      FbpPlanRepository fbpPlanRepository,
                                      FbpPlanComponentRepository fbpPlanComponentRepository,
                                      EmployeeFbpAllocationRepository fbpAllocationRepository,
                                      ExitSettlementFactPort exitSettlementFactPort) {
        this(runRepository, payslipRepository, ruleRepository, structureRepository, taxProfileRepository,
                investmentProofRepository, loanRepository, installmentRepository, templateRepository,
                templateLineRepository, componentRepository, attendanceLopPort, payrollProfilePort,
                payGroupRepository, membershipResolver, fbpPlanRepository, fbpPlanComponentRepository,
                fbpAllocationRepository, exitSettlementFactPort, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PayrollRunComputeAssembler(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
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
                                      PayrollPayGroupRepository payGroupRepository,
                                      PayGroupMembershipResolver membershipResolver,
                                      FbpPlanRepository fbpPlanRepository,
                                      FbpPlanComponentRepository fbpPlanComponentRepository,
                                      EmployeeFbpAllocationRepository fbpAllocationRepository,
                                      ExitSettlementFactPort exitSettlementFactPort,
                                      EmployeeFbpProofRepository fbpProofRepository) {
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.ruleRepository = ruleRepository;
        this.structureRepository = structureRepository;
        this.taxProfileRepository = taxProfileRepository;
        this.investmentProofRepository = investmentProofRepository;
        this.loanRepository = loanRepository;
        this.installmentRepository = installmentRepository;
        this.templateRepository = templateRepository;
        this.templateLineRepository = templateLineRepository;
        this.componentRepository = componentRepository;
        this.attendanceLopPort = attendanceLopPort;
        this.payrollProfilePort = payrollProfilePort;
        this.payGroupRepository = payGroupRepository;
        this.membershipResolver = membershipResolver;
        this.fbpPlanRepository = fbpPlanRepository;
        this.fbpPlanComponentRepository = fbpPlanComponentRepository;
        this.fbpAllocationRepository = fbpAllocationRepository;
        this.exitSettlementFactPort = exitSettlementFactPort;
        this.fbpProofRepository = fbpProofRepository;
    }

    /** Resolved template for one employee: template id + flattened evaluator lines + effective date (Wave AD). */
    record TemplateResolution(String templateId, List<TemplateComponentLineLike> lines,
                              LocalDate effectiveFrom) {
    }

    /** Everything the compute loop needs before iterating structures, in the original fetch order. */
    record ComputeContext(
            PayrollRuleConfig config,
            int workingDays,
            LocalDate periodStart,
            List<SalaryStructure> structures,
            Map<String, BigDecimal> employeeLopDays,
            Map<String, BigDecimal> attendanceLop,
            Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> payrollProfiles,
            Map<String, EmployeeTaxProfile> profilesByEmployee,
            Map<String, List<InvestmentProofLike>> proofsByEmployee,
            Set<String> paidRunIds,
            Map<String, EmployeeLoan> loansById,
            List<LoanInstallment> dueInstallments,
            Optional<SalaryTemplate> defaultTemplate,
            Map<String, TemplateResolution> templatesById,
            Map<String, FbpPlan> fbpPlansById,
            Map<String, SalaryComponent> fbpComponentsById,
            Map<String, List<FbpCalculator.PlanComponent>> fbpHeadsByPlanId,
            /** Per-employee YTD computed from one batched payslip query; empty when not preloaded. */
            Map<String, YtdContext> ytdByEmployee,
            /** True when the batch query returned data and per-employee YTD can be trusted. */
            boolean ytdPreloaded) {

        /** Legacy 17-arg construction (tests): no preloaded YTD, fallback path stays active. */
        ComputeContext(PayrollRuleConfig config, int workingDays, LocalDate periodStart,
                       List<SalaryStructure> structures, Map<String, BigDecimal> employeeLopDays,
                       Map<String, BigDecimal> attendanceLop,
                       Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> payrollProfiles,
                       Map<String, EmployeeTaxProfile> profilesByEmployee,
                       Map<String, List<InvestmentProofLike>> proofsByEmployee, Set<String> paidRunIds,
                       Map<String, EmployeeLoan> loansById, List<LoanInstallment> dueInstallments,
                       Optional<SalaryTemplate> defaultTemplate, Map<String, TemplateResolution> templatesById,
                       Map<String, FbpPlan> fbpPlansById, Map<String, SalaryComponent> fbpComponentsById,
                       Map<String, List<FbpCalculator.PlanComponent>> fbpHeadsByPlanId) {
            this(config, workingDays, periodStart, structures, employeeLopDays, attendanceLop, payrollProfiles,
                    profilesByEmployee, proofsByEmployee, paidRunIds, loansById, dueInstallments, defaultTemplate,
                    templatesById, fbpPlansById, fbpComponentsById, fbpHeadsByPlanId, Map.of(), false);
        }
    }

    /**
     * Per-employee input before loan recovery has been folded into other
     * deductions. {@code fbp} (Wave T1, additive) carries the FBP breakup
     * for the payslip snapshot; null when FBP did not apply. The legacy
     * three-arg constructor feeds pre-T1 callers/tests.
     */
    record PreparedEmployee(ComputePayslipInput input, TemplateResolution resolution,
                            List<PayrollComponentLine> componentLines, FbpSnapshot fbp) {

        PreparedEmployee(ComputePayslipInput input, TemplateResolution resolution,
                         List<PayrollComponentLine> componentLines) {
            this(input, resolution, componentLines, null);
        }
    }

    /** Input with the recoverable loan installment folded in, plus the installments that were recovered. */
    record LoanAllocation(ComputePayslipInput input, List<LoanInstallment> recovered) {
    }

    /** FBP-applied input plus the final component lines and breakup (Wave S1/T1; snapshot source). */
    record FbpOutcome(ComputePayslipInput input, List<PayrollComponentLine> componentLines, FbpSnapshot fbp) {

        FbpOutcome(ComputePayslipInput input, List<PayrollComponentLine> componentLines) {
            this(input, componentLines, null);
        }
    }

    /** One employee's resolved FBP enrollment for the run financial year (Wave S1). */
    private record FbpEnrollment(List<FbpCalculator.PlanComponent> heads,
                                 List<FbpCalculator.Allocation> allocations,
                                 Map<String, String> planIdByComponent) {
    }

    /**
     * One FBP head's breakup row (Wave T1 snapshot metadata): the employee's
     * choice, the clamped effective amount, what the engine prorates this
     * period, and the PROOF-ADJUSTED prorated exempt contribution actually
     * fed to TDS (0 for taxable heads and for gated heads without an
     * approved proof; the prorated amount itself in the legacy no-proof
     * case).
     */
    record FbpLineMeta(String componentId, String componentKey, String planId, boolean exempt,
                       BigDecimal allocatedMonthly, BigDecimal effectiveMonthly,
                       BigDecimal proratedMonthly, BigDecimal proratedExemptMonthly) {
    }

    /**
     * FBP summary for one payslip snapshot (Wave T1). Amounts on the proof
     * rows are proof-adjusted: {@code totalExemptMonthly} is the adjusted
     * full-month exempt total, {@code totalProratedExemptMonthly} the
     * adjusted prorated total that fed TDS, and
     * {@code totalExemptAnnualized = totalProratedExemptMonthly × 12}
     * (the exact value handed to the tax profile as
     * {@code fbpExemptAnnual}).
     */
    record FbpSnapshot(List<FbpLineMeta> lines, BigDecimal basketMonthly, BigDecimal residualMonthly,
                       BigDecimal proratedResidualMonthly, BigDecimal totalAllocatedMonthly,
                       BigDecimal totalEffectiveMonthly, BigDecimal totalProratedMonthly,
                       BigDecimal totalExemptMonthly, BigDecimal totalProratedExemptMonthly,
                       BigDecimal totalExemptAnnualized) {

        FbpSnapshot {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }
    }

    /**
     * Final component lines carrying their {@link FbpSnapshot} (Wave T1).
     * The run facade is frozen and calls {@code snapshotJson(lines)}; the
     * metadata rides on the list implementation so that existing call site
     * enriches FBP payslips without a facade edit. Any copy
     * ({@code List.copyOf} in the engine input, arrears re-derivation)
     * drops the metadata and degrades safely to the legacy snapshot.
     */
    static final class FbpSnapshotLines extends ArrayList<PayrollComponentLine> {

        private final FbpSnapshot fbp;

        FbpSnapshotLines(List<PayrollComponentLine> lines, FbpSnapshot fbp) {
            super(lines);
            this.fbp = fbp;
        }

        FbpSnapshot fbp() {
            return fbp;
        }
    }

    /**
     * Batch pre-loop assembly, in exactly the order the facade performed it
     * before the loop: FY tax profiles + verified proofs, earlier PAID run
     * ids, approved loans + due installments, rule config + working days,
     * structures, attendance LOP feed, employee payroll profiles, default
     * template.
     */
    ComputeContext prepare(String tenant, PayrollRun run, PayrollRule rule,
                           Map<String, BigDecimal> employeeLopDays, boolean attendanceFeedFailClosed) {
        String fy = financialYear(run.getPeriodYear(), run.getPeriodMonth());
        Map<String, EmployeeTaxProfile> profilesByEmployee = taxProfilesByEmployee(tenant, fy);
        Map<String, List<InvestmentProofLike>> proofsByEmployee = verifiedProofsByEmployee(tenant, fy);
        Set<String> paidRunIds = paidRunIdsInFinancialYear(tenant, run);
        Map<String, EmployeeLoan> loansById = approvedLoansById(tenant);
        List<LoanInstallment> dueInstallments = pendingInstallmentsForPeriod(tenant, run, loansById);
        LocalDate periodStart = LocalDate.of(run.getPeriodYear(), run.getPeriodMonth(), 1);
        PayrollRuleConfig config = normalizedConfig(tenant, rule, run.getPeriodMonth(), run.getPeriodYear());
        int workingDays = resolveWorkingDays(config, run.getPeriodYear(), run.getPeriodMonth());
        List<SalaryStructure> structures =
                structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(tenant);
        Map<String, BigDecimal> attendanceLop = attendanceLopDays(tenant, run, attendanceFeedFailClosed);
        // Statutory flags (pfExempt/epsEligible) live on the employee record;
        // fetch them once for the batch so PF is not deducted from exempt staff.
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> payrollProfiles =
                profilesById(tenant, structures.stream().map(SalaryStructure::getEmployeeId).toList());
        // Wave R1 pay-group scope: only group members keep their structures
        // (create and recalculate alike; the run row carries the group id).
        // A null group id leaves the structure list byte-identical to before.
        if (run.getPayGroupId() != null) {
            if (payGroupRepository == null || membershipResolver == null) {
                throw PayrollMapper.invalid("Pay group scoping is unavailable in this wiring; "
                        + "refusing to compute an unscoped run for pay group " + run.getPayGroupId() + ".");
            }
            var group = payGroupRepository
                    .findByTenantIdAndIdAndDeletedAtIsNull(tenant, run.getPayGroupId())
                    .orElseThrow(() -> PayrollMapper.notFound("Payroll pay group"));
            Set<String> members = membershipResolver.memberEmployeeIds(tenant, group,
                    structures.stream().map(SalaryStructure::getEmployeeId).toList(), payrollProfiles);
            structures = structures.stream()
                    .filter(structure -> members.contains(structure.getEmployeeId())).toList();
        }
        Map<String, TemplateResolution> templatesById = new HashMap<>();
        Optional<SalaryTemplate> defaultTpl = defaultTemplate(tenant);
        // Wave S1 FBP preload (one plans query + one components query per
        // compute, only when the FBP repositories are wired).
        Map<String, FbpPlan> fbpPlansById = fbpPlansById(tenant);
        Map<String, SalaryComponent> fbpComponentsById = fbpComponentsById(tenant);
        // One payslip query for all employees of this run instead of one per
        // employee (old ytdFor N+1). Empty batch result keeps the per-employee
        // fallback so legacy/mocked wirings behave exactly as before.
        Map<String, YtdContext> ytdByEmployee = new HashMap<>();
        boolean ytdPreloaded = preloadYtd(tenant, run, paidRunIds, structures, payrollProfiles,
                ytdByEmployee);
        return new ComputeContext(config, workingDays, periodStart, structures, employeeLopDays, attendanceLop,
                payrollProfiles, profilesByEmployee, proofsByEmployee, paidRunIds, loansById, dueInstallments,
                defaultTpl, templatesById, fbpPlansById, fbpComponentsById, new HashMap<>(),
                ytdByEmployee, ytdPreloaded);
    }

    /**
     * Preloads YTD for every employee with a structure from one query over the
     * earlier PAID runs of the financial year. Returns false when no prior
     * payslip row was loaded, leaving {@link #ytdFor} as the fallback.
     */
    boolean preloadYtd(String tenant, PayrollRun current, Set<String> paidRunIds,
                               List<SalaryStructure> structures,
                               Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles,
                               Map<String, YtdContext> out) {
        if (paidRunIds == null || paidRunIds.isEmpty() || payslipRepository == null) {
            return false;
        }
        List<Payslip> prior = payslipRepository.findByTenantIdAndPayrollRunIdIn(tenant, paidRunIds);
        if (prior == null || prior.isEmpty()) {
            return false;
        }
        Map<String, List<Payslip>> byEmployee = new HashMap<>();
        for (Payslip p : prior) {
            if (p == null || p.getEmployeeId() == null || !paidRunIds.contains(p.getPayrollRunId())) {
                continue;
            }
            byEmployee.computeIfAbsent(p.getEmployeeId(), k -> new ArrayList<>()).add(p);
        }
        if (byEmployee.isEmpty()) {
            return false;
        }
        Set<String> seen = new HashSet<>();
        for (SalaryStructure structure : structures) {
            String employeeId = structure == null ? null : structure.getEmployeeId();
            if (employeeId == null || !seen.add(employeeId)) {
                continue;
            }
            EmployeePayrollProfilePort.EmployeePayrollProfile profile = profiles == null ? null : profiles.get(employeeId);
            String joiningDate = profile == null ? null : profile.joiningDate();
            List<Payslip> rows = byEmployee.get(employeeId);
            if (rows == null || rows.isEmpty()) {
                out.put(employeeId, firstPayslipYtd(current, joiningDate));
                continue;
            }
            rows.sort(Comparator.comparing(Payslip::getCreatedAt,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            BigDecimal gross = BigDecimal.ZERO;
            BigDecimal tds = BigDecimal.ZERO;
            BigDecimal pt = BigDecimal.ZERO;
            BigDecimal basic = BigDecimal.ZERO;
            BigDecimal hra = BigDecimal.ZERO;
            int limit = Math.min(rows.size(), 200);
            for (int i = 0; i < limit; i++) {
                Payslip slip = rows.get(i);
                gross = gross.add(PayrollMapper.zeroIfNull(slip.getGross()));
                tds = tds.add(PayrollMapper.zeroIfNull(slip.getTds()));
                pt = pt.add(PayrollMapper.zeroIfNull(slip.getProfessionalTax()));
                basic = basic.add(PayrollMapper.zeroIfNull(slip.getBasic()));
                hra = hra.add(PayrollMapper.zeroIfNull(slip.getHra()));
            }
            out.put(employeeId, new YtdContext(gross, tds, remainingMonthsInFinancialYear(current),
                    pt, basic, hra));
        }
        return true;
    }

    /**
     * Per-employee input building, in the original order: manual-vs-attendance
     * LOP merge, per-employee divisor override, LOP validation, base input
     * (tax profile + YTD + PF flag), template resolution and component-line
     * evaluation. Pure assembly — no persistence.
     */
    PreparedEmployee prepareEmployee(String tenant, PayrollRun run, ComputeContext context,
                                     SalaryStructure structure) {
        String employeeId = structure.getEmployeeId();
        // Manual request LOP always wins (replaces, never adds to, the
        // attendance feed); the feed only fills employees without a
        // manual entry (Wave AC; fractional HALF_DAY since Wave AD).
        Map<String, BigDecimal> mergedLop = context.employeeLopDays();
        if (mergedLop == null || !mergedLop.containsKey(employeeId)) {
            BigDecimal fromAttendance = context.attendanceLop().get(employeeId);
            if (fromAttendance != null) {
                mergedLop = new HashMap<>(context.employeeLopDays() == null ? Map.of() : context.employeeLopDays());
                mergedLop.put(employeeId, fromAttendance);
            }
        }
        // Wave AD per-employee divisor override (structure column)
        // beats the run divisor from the rule-pack processing mode.
        int employeeWorkingDays = context.workingDays();
        if (structure.getDivisorWorkingDays() != null) {
            int divisor = structure.getDivisorWorkingDays();
            if (divisor < 1 || divisor > 31) {
                throw PayrollMapper.invalid("Divisor working days for employee " + employeeId
                        + " must be between 1 and 31.");
            }
            employeeWorkingDays = divisor;
        }
        BigDecimal lopDays = lopDaysFor(mergedLop, employeeId, employeeWorkingDays);
        BigDecimal paidDays = BigDecimal.valueOf(employeeWorkingDays).subtract(lopDays);
        SalaryInput salaryInput = new SalaryInput(structure.getBasicMonthly(), structure.getHraMonthly(),
                structure.getOtherAllowancesMonthly(), structure.getVariablePayMonthly());
        EmployeePayrollProfilePort.EmployeePayrollProfile profile = context.payrollProfiles().get(employeeId);
        String joiningDate = profile == null ? null : profile.joiningDate();
        YtdContext ytd;
        if (context.ytdPreloaded()) {
            ytd = context.ytdByEmployee().get(employeeId);
            if (ytd == null) {
                ytd = firstPayslipYtd(run, joiningDate);
            }
        } else {
            ytd = ytdFor(tenant, employeeId, context.paidRunIds(), run, joiningDate);
        }
        ComputePayslipInput input = ComputePayslipInput.of(salaryInput, context.config(), employeeWorkingDays, paidDays)
                .withPfExempt(profile == null ? null : profile.pfExempt())
                .withPeriodMonth(run.getPeriodMonth())
                .withTaxProfile(taxProfileFor(employeeId, context.profilesByEmployee(), context.proofsByEmployee()))
                .withYtd(ytd);
        TemplateResolution resolution = resolveTemplate(tenant, structure,
                context.defaultTemplate().orElse(null), context.periodStart(), context.templatesById());
        List<PayrollComponentLine> componentLines = null;
        if (resolution != null && !resolution.lines().isEmpty()) {
            // Component-template mode: the employee template (Wave AC) or
            // tenant default defines the payslip; the legacy buckets
            // supply the BASIC / GROSS bases and ctcMonthly (or the
            // documented legacy-gross fallback) the CTC basis.
            try {
                componentLines = SalaryComponents.componentLinesFromTemplate(
                        resolution.lines(), salaryInput, structure.getCtcMonthly());
            } catch (IllegalArgumentException ex) {
                throw PayrollMapper.invalid("Salary template formula for employee " + employeeId
                        + " is invalid: " + ex.getMessage());
            }
            input = input.withComponents(componentLines);
        }
        // Wave S1 FBP wiring: after template evaluation, before loan
        // allocation (see applyFbp for the basket/residual/TDS semantics).
        // Employees without an enrollment keep the exact pre-S1 input.
        FbpOutcome fbp = applyFbp(tenant, run, context, structure, salaryInput, resolution,
                componentLines, employeeWorkingDays, paidDays, input);
        FbpSnapshot fbpSnapshot = null;
        if (fbp != null) {
            input = fbp.input();
            componentLines = fbp.componentLines();
            fbpSnapshot = fbp.fbp();
        }
        return new PreparedEmployee(input, resolution, componentLines, fbpSnapshot);
    }

    /**
     * Loan-recovery budgeting for one employee (pure computation): an
     * approved loan's installment due this period is recovered only up to
     * what the preliminary payslip can carry after statutory deductions,
     * strictly in due order. Persistence happens in {@link #applyLoanRecoveries}
     * when the facade calls it inside its transaction.
     */
    LoanAllocation allocateLoan(ComputeContext context, String employeeId, ComputePayslipInput input) {
        List<LoanInstallment> due = dueInstallmentsFor(employeeId, context.dueInstallments(), context.loansById());
        List<LoanInstallment> recovered = List.of();
        if (!due.isEmpty()) {
            // Insufficient-balance rule: recover only what the payslip can
            // carry after statutory deductions, strictly in due order.
            PayslipComputation preliminary = PayrollEngine.computePayslip(input);
            BigDecimal budget = preliminary.net() == null ? BigDecimal.ZERO : preliminary.net();
            List<BigDecimal> amounts = due.stream().map(LoanInstallment::getAmount).toList();
            LoanRecoveryAllocation allocation = LoanCalculator.allocateLoanRecovery(amounts, budget);
            recovered = allocation.recoveredIndices().stream().map(due::get).toList();
            BigDecimal loanDeduction = recovered.stream()
                    .map(i -> PayrollMapper.zeroIfNull(i.getAmount()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            input = input.withOtherDeductions(loanDeduction);
        }
        return new LoanAllocation(input, recovered);
    }

    /**
     * Wave S1 Flexible Benefit wiring, applied in {@link #prepareEmployee}
     * after template evaluation and before loan allocation (the exact hook
     * {@code FbpCalculator} documented). Returns null when the employee has
     * no FBP enrollment for the run FY (input then stays byte-identical).
     *
     * <p><b>Basket.</b> The distributable pool is the structure CTC basis
     * (explicit {@code ctcMonthly}, else the legacy four-bucket gross —
     * the same fallback the template evaluator uses) minus the full-month
     * EARNING lines that are neither FBP heads nor the designated residual
     * line. With the residual line excluded from that base, the residual
     * lands the payslip exactly on the CTC basis instead of double-paying
     * the pre-FBP remainder (§ below).</p>
     *
     * <p><b>Head overrides.</b> Each evaluated line whose key is a plan head
     * takes {@code effectiveMonthly} (full-month; the engine prorates).
     * REIMBURSEMENT heads are re-categorised {@code EARNING} so they are
     * paid inside gross (the engine's REIMBURSEMENT no-op is preserved for
     * non-FBP lines); EARNING heads keep their (taxable) category and wage
     * flags. Heads with no matching template line become synthetic lines
     * carrying the salary component's category/wage flags (exempt heads as
     * EARNING). Matching is by upper-cased component key, first line wins.</p>
     *
     * <p><b>Residual (basket − effective).</b> Template mode: the first
     * {@code BALANCE_OF_CTC}-kind line, else the first
     * {@code OTHER_ALLOWANCES}-key line, else a synthetic taxable
     * {@code OTHER_ALLOWANCES} line (only when the residual is positive).
     * The designated line's amount becomes {@code residual} — plus its own
     * effective amount when it is itself an FBP head. It is deliberately
     * not <i>added</i> to the pre-FBP evaluated amount: a BALANCE line was
     * already evaluated against the pre-override placeholders, so adding
     * would pay the CTC remainder twice (setting is adding after zeroing
     * that stale remainder). Legacy mode runs the identical path over
     * {@link SalaryComponents#defaultComponentLinesForSalary} lines, so the
     * residual lands on the OTHER_ALLOWANCES bucket line and gross stays at
     * the legacy gross.</p>
     *
     * <p><b>TDS.</b> {@code fbpExemptAnnual = totalProratedExemptMonthly × 12}
     * on the tax profile (documented approximation: the prorated current
     * month annualised, ignoring remaining-months/YTD shape), subtracted
     * beside the HRA exemption in {@link com.workzenhr.modules.payroll.calculators.PayrollEngineTds}.
     * A profile-less employee gets an empty NEW-regime profile carrying only
     * the FBP exemption.</p>
     *
     * <p><b>Wave T1 proof gating.</b> The calculator result is post-adjusted
     * here (calculator signature frozen): for each exempt head, when a V28
     * proof row exists for (employee, component, FY) the prorated exempt
     * contribution caps at {@code round(approvedAmount × paid/working)}
     * (an APPROVED proof; a PENDING/REJECTED proof caps at 0), and the
     * adjusted total feeds {@code fbpExemptAnnual}. No proof row for the
     * head = legacy behaviour (contribution = prorated amount). Paid
     * amounts (effective overrides, residual) are never gated — only the
     * TDS exemption shrinks. The adjusted breakup rides out on
     * {@link FbpOutcome#fbp} and on the returned lines
     * ({@link FbpSnapshotLines}) for the payslip snapshot.</p>
     */
    FbpOutcome applyFbp(String tenant, PayrollRun run, ComputeContext context, SalaryStructure structure,
                        SalaryInput salaryInput, TemplateResolution resolution,
                        List<PayrollComponentLine> evaluatedLines, int workingDays, BigDecimal paidDays,
                        ComputePayslipInput input) {
        FbpEnrollment enrollment = fbpEnrollment(tenant, run, context, structure.getEmployeeId());
        if (enrollment == null) {
            return null;
        }
        boolean templateMode = evaluatedLines != null;
        List<PayrollComponentLine> lines = templateMode ? new ArrayList<>(evaluatedLines)
                : new ArrayList<>(SalaryComponents.defaultComponentLinesForSalary(salaryInput));
        List<TemplateComponentLineLike> templateLines = resolution == null ? List.of() : resolution.lines();
        if (templateLines == null) {
            templateLines = List.of();
        }
        Set<String> headKeys = new HashSet<>();
        for (FbpCalculator.PlanComponent head : enrollment.heads()) {
            String key = normalizeKey(head.componentKey());
            if (key != null) {
                headKeys.add(key);
            }
        }
        int designated = designatedResidualIndex(lines, templateLines, templateMode);
        BigDecimal nonFbpEarnings = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            if (i == designated || headKeys.contains(normalizeKey(lines.get(i).key()))) {
                continue;
            }
            if ("EARNING".equals(lines.get(i).category())) {
                nonFbpEarnings = nonFbpEarnings.add(PayrollEngineShared.nonNeg(lines.get(i).amount()));
            }
        }
        BigDecimal basketBasis = structure.getCtcMonthly() != null
                ? PayrollEngineShared.nonNeg(structure.getCtcMonthly()) : legacyGrossOf(salaryInput);
        BigDecimal basket = PayrollEngineShared.maxZero(basketBasis.subtract(nonFbpEarnings));
        FbpCalculator.Result result;
        try {
            result = FbpCalculator.compute(enrollment.heads(), enrollment.allocations(),
                    workingDays, paidDays, basket);
        } catch (IllegalArgumentException ex) {
            throw PayrollMapper.invalid(ex.getMessage());
        }
        // Wave T1 proof gating (post-adjustment; the calculator is frozen):
        // per exempt head, cap the prorated exempt contribution at the
        // prorated APPROVED proof amount when a proof row exists for the
        // head/FY (PENDING/REJECTED rows cap at 0); no proof row = legacy
        // behaviour. Only the TDS exemption shrinks — paid amounts below
        // are computed from the unadjusted result exactly as before.
        Map<String, EmployeeFbpProof> proofsByComponent = fbpProofsByComponent(tenant,
                structure.getEmployeeId(), financialYear(run.getPeriodYear(), run.getPeriodMonth()));
        BigDecimal ratio = paidDays == null ? BigDecimal.ZERO
                : paidDays.divide(BigDecimal.valueOf(workingDays), MathContext.DECIMAL128);
        BigDecimal adjustedProratedExempt = BigDecimal.ZERO;
        BigDecimal adjustedExemptMonthly = BigDecimal.ZERO;
        List<FbpLineMeta> lineMetas = new ArrayList<>(result.lines().size());
        for (FbpCalculator.Line headLine : result.lines()) {
            BigDecimal proratedExempt = BigDecimal.ZERO;
            BigDecimal fullMonthExempt = BigDecimal.ZERO;
            if (headLine.exempt()) {
                EmployeeFbpProof proof = proofsByComponent.get(headLine.componentId());
                if (proof == null) {
                    proratedExempt = PayrollMapper.zeroIfNull(headLine.proratedMonthly());
                    fullMonthExempt = PayrollMapper.zeroIfNull(headLine.effectiveMonthly());
                } else if ("APPROVED".equals(proof.getStatus())) {
                    BigDecimal capMonthly = PayrollMapper.zeroIfNull(proof.getApprovedAmount());
                    BigDecimal proratedCap = PayrollEngineShared.round(capMonthly.multiply(ratio));
                    proratedExempt = PayrollMapper.zeroIfNull(headLine.proratedMonthly()).min(proratedCap);
                    fullMonthExempt = PayrollMapper.zeroIfNull(headLine.effectiveMonthly()).min(capMonthly);
                }
            }
            adjustedProratedExempt = adjustedProratedExempt.add(proratedExempt);
            adjustedExemptMonthly = adjustedExemptMonthly.add(fullMonthExempt);
            lineMetas.add(new FbpLineMeta(headLine.componentId(), headLine.componentKey(),
                    enrollment.planIdByComponent().get(headLine.componentId()), headLine.exempt(),
                    headLine.allocatedMonthly(), headLine.effectiveMonthly(),
                    headLine.proratedMonthly(), proratedExempt));
        }
        BigDecimal totalExemptAnnualized = adjustedProratedExempt.multiply(BigDecimal.valueOf(12));
        FbpSnapshot fbpSnapshot = new FbpSnapshot(lineMetas, result.basketMonthly(),
                result.residualMonthly(), result.proratedResidualMonthly(),
                result.totalAllocatedMonthly(), result.totalEffectiveMonthly(),
                result.totalProratedMonthly(), adjustedExemptMonthly, adjustedProratedExempt,
                totalExemptAnnualized);
        int initialSize = lines.size();
        Map<Integer, BigDecimal> overridden = new HashMap<>();
        for (FbpCalculator.Line headLine : result.lines()) {
            String key = normalizeKey(headLine.componentKey());
            int idx = -1;
            if (key != null) {
                for (int i = 0; i < initialSize; i++) {
                    if (!overridden.containsKey(i) && key.equals(normalizeKey(lines.get(i).key()))) {
                        idx = i;
                        break;
                    }
                }
            }
            if (idx >= 0) {
                PayrollComponentLine old = lines.get(idx);
                String category = headLine.exempt() ? "EARNING" : old.category();
                lines.set(idx, new PayrollComponentLine(old.key(), category,
                        headLine.effectiveMonthly(), old.isTaxable(), old.inPfWage(),
                        old.inEsiWage(), old.inBonusWage()));
                overridden.put(idx, headLine.effectiveMonthly());
            } else {
                SalaryComponent component = context.fbpComponentsById() == null ? null
                        : context.fbpComponentsById().get(headLine.componentId());
                String category = headLine.exempt() ? "EARNING"
                        : PayrollMapper.trimToNull(headLine.category());
                if (category == null) {
                    category = "EARNING";
                }
                lines.add(new PayrollComponentLine(headLine.componentKey(), category,
                        headLine.effectiveMonthly(), headLine.taxable(),
                        component != null && Boolean.TRUE.equals(component.getInPfWage()),
                        component != null && Boolean.TRUE.equals(component.getInEsiWage()),
                        component != null && Boolean.TRUE.equals(component.getInBonusWage())));
            }
        }
        if (designated >= 0) {
            PayrollComponentLine old = lines.get(designated);
            BigDecimal amount = overridden.getOrDefault(designated, BigDecimal.ZERO)
                    .add(result.residualMonthly());
            lines.set(designated, new PayrollComponentLine(old.key(), old.category(), amount,
                    old.isTaxable(), old.inPfWage(), old.inEsiWage(), old.inBonusWage()));
        } else if (result.residualMonthly().signum() > 0) {
            lines.add(new PayrollComponentLine("OTHER_ALLOWANCES", "EARNING",
                    result.residualMonthly(), true, false, true, true));
        }
        TaxProfileInput taxProfile = input.taxProfile() == null
                ? TaxProfileInput.empty(null) : input.taxProfile();
        List<PayrollComponentLine> finalLines = new FbpSnapshotLines(lines, fbpSnapshot);
        ComputePayslipInput updated = input.withComponents(finalLines)
                .withTaxProfile(taxProfile.withFbpExemptAnnual(totalExemptAnnualized));
        return new FbpOutcome(updated, finalLines, fbpSnapshot);
    }

    /**
     * Employee FBP enrollment for the run FY. R2 allows an employee to hold
     * allocations under several active plans (the allocation service has no
     * exclusivity guard), so heads merge across plans — except a component
     * shared by two of the employee's plans, which fails loudly (400): two
     * limits for one choice cannot be merged honestly. Allocations naming an
     * unknown/deleted plan fail loudly (400); allocations under a since
     * deactivated plan stop applying (active-plan filter).
     */
    private FbpEnrollment fbpEnrollment(String tenant, PayrollRun run, ComputeContext context,
                                        String employeeId) {
        if (fbpAllocationRepository == null || fbpPlanRepository == null
                || fbpPlanComponentRepository == null) {
            return null;
        }
        String fy = financialYear(run.getPeriodYear(), run.getPeriodMonth());
        if (fy == null) {
            return null;
        }
        List<EmployeeFbpAllocation> rows = fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescPlanIdAscComponentIdAsc(
                        tenant, employeeId);
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        Map<String, List<EmployeeFbpAllocation>> byPlan = new LinkedHashMap<>();
        for (EmployeeFbpAllocation row : rows) {
            if (row == null || !fy.equals(row.getFinancialYear())) {
                continue;
            }
            String planId = PayrollMapper.trimToNull(row.getPlanId());
            if (planId == null) {
                throw PayrollMapper.invalid("FBP allocation for employee " + employeeId
                        + " has no plan; fix the allocation before computing.");
            }
            byPlan.computeIfAbsent(planId, k -> new ArrayList<>()).add(row);
        }
        if (byPlan.isEmpty()) {
            return null;
        }
        List<FbpCalculator.PlanComponent> heads = new ArrayList<>();
        List<FbpCalculator.Allocation> allocations = new ArrayList<>();
        Map<String, String> planByComponent = new LinkedHashMap<>();
        for (Map.Entry<String, List<EmployeeFbpAllocation>> entry : byPlan.entrySet()) {
            String planId = entry.getKey();
            FbpPlan plan = context.fbpPlansById() == null ? null : context.fbpPlansById().get(planId);
            if (plan == null) {
                throw PayrollMapper.invalid("FBP allocation for employee " + employeeId
                        + " references unknown plan (" + planId + "); fix the allocation before computing.");
            }
            if (Boolean.FALSE.equals(plan.getIsActive())) {
                continue;
            }
            for (FbpCalculator.PlanComponent head : fbpHeadsForPlan(tenant, context, planId)) {
                if (planByComponent.putIfAbsent(head.componentId(), planId) != null) {
                    throw PayrollMapper.invalid("Employee " + employeeId
                            + " is enrolled in multiple active FBP plans sharing component "
                            + head.componentKey() + " (" + head.componentId()
                            + "); refusing to merge ambiguous FBP heads.");
                }
                heads.add(head);
            }
            for (EmployeeFbpAllocation row : entry.getValue()) {
                allocations.add(new FbpCalculator.Allocation(row.getComponentId(), row.getMonthlyAmount()));
            }
        }
        if (allocations.isEmpty()) {
            return null;
        }
        return new FbpEnrollment(List.copyOf(heads), List.copyOf(allocations), Map.copyOf(planByComponent));
    }

    /**
     * Wave T1 proofs for one employee/FY keyed by component (V28 unique key
     * guarantees at most one row per component; first row wins defensively).
     * A null repository (legacy wiring) reads as no proofs anywhere = the
     * legacy exempt behaviour for every head.
     */
    private Map<String, EmployeeFbpProof> fbpProofsByComponent(String tenant, String employeeId, String fy) {
        if (fbpProofRepository == null || fy == null || employeeId == null) {
            return Map.of();
        }
        List<EmployeeFbpProof> rows = fbpProofRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        tenant, employeeId, fy);
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        Map<String, EmployeeFbpProof> byComponent = new HashMap<>();
        for (EmployeeFbpProof row : rows) {
            if (row != null && row.getComponentId() != null) {
                byComponent.putIfAbsent(row.getComponentId(), row);
            }
        }
        return byComponent;
    }

    /** Stored plan heads as calculator inputs (cached per compute; a deleted component fails loudly). */
    private List<FbpCalculator.PlanComponent> fbpHeadsForPlan(String tenant, ComputeContext context,
                                                              String planId) {
        Map<String, List<FbpCalculator.PlanComponent>> cache = context.fbpHeadsByPlanId();
        if (cache == null) {
            cache = new HashMap<>();
        }
        return cache.computeIfAbsent(planId, id -> {
            List<FbpCalculator.PlanComponent> heads = new ArrayList<>();
            List<FbpPlanComponent> rows = fbpPlanComponentRepository
                    .findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant, id);
            if (rows != null) {
                for (FbpPlanComponent row : rows) {
                    if (row == null) {
                        continue;
                    }
                    SalaryComponent component = context.fbpComponentsById() == null ? null
                            : context.fbpComponentsById().get(row.getComponentId());
                    if (component == null) {
                        throw PayrollMapper.invalid("FBP plan references a missing or deleted "
                                + "salary component (" + row.getComponentId()
                                + "); fix the plan before computing.");
                    }
                    heads.add(new FbpCalculator.PlanComponent(row.getComponentId(), component.getKey(),
                            component.getCategory(), Boolean.TRUE.equals(component.getIsTaxable()),
                            row.getMonthlyLimit(), Boolean.TRUE.equals(row.getRestrictOverride())));
                }
            }
            return List.copyOf(heads);
        });
    }

    private Map<String, FbpPlan> fbpPlansById(String tenant) {
        if (fbpPlanRepository == null) {
            return Map.of();
        }
        Map<String, FbpPlan> byId = new HashMap<>();
        List<FbpPlan> plans = fbpPlanRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenant);
        if (plans != null) {
            for (FbpPlan plan : plans) {
                if (plan != null && plan.getId() != null) {
                    byId.put(plan.getId(), plan);
                }
            }
        }
        return byId;
    }

    private Map<String, SalaryComponent> fbpComponentsById(String tenant) {
        if (fbpPlanRepository == null || componentRepository == null) {
            return Map.of();
        }
        Map<String, SalaryComponent> byId = new HashMap<>();
        List<SalaryComponent> components = componentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant);
        if (components != null) {
            for (SalaryComponent component : components) {
                if (component != null && component.getId() != null) {
                    byId.put(component.getId(), component);
                }
            }
        }
        return byId;
    }

    /** First BALANCE_OF_CTC-kind line, else first OTHER_ALLOWANCES-key line, else -1 (Wave S1). */
    private static int designatedResidualIndex(List<PayrollComponentLine> lines,
                                               List<TemplateComponentLineLike> templateLines,
                                               boolean templateMode) {
        int balanceIdx = -1;
        int otherIdx = -1;
        for (int i = 0; i < lines.size(); i++) {
            String kind = templateMode && templateLines != null && i < templateLines.size()
                    && templateLines.get(i) != null ? templateLines.get(i).kind() : null;
            if (balanceIdx < 0 && SalaryComponents.KIND_BALANCE_OF_CTC.equals(kind)) {
                balanceIdx = i;
            }
            if (otherIdx < 0 && "OTHER_ALLOWANCES".equals(normalizeKey(lines.get(i).key()))) {
                otherIdx = i;
            }
        }
        return balanceIdx >= 0 ? balanceIdx : otherIdx;
    }

    private static String normalizeKey(String key) {
        String trimmed = PayrollMapper.trimToNull(key);
        return trimmed == null ? null : trimmed.toUpperCase(java.util.Locale.ROOT);
    }

    private static BigDecimal legacyGrossOf(SalaryInput salary) {
        SalaryInput s = salary == null ? SalaryInput.zero() : salary;
        return PayrollEngineShared.orZero(s.basicMonthly())
                .add(PayrollEngineShared.orZero(s.hraMonthly()))
                .add(PayrollEngineShared.orZero(s.otherAllowancesMonthly()))
                .add(PayrollEngineShared.orZero(s.variablePayMonthly()));
    }

    // ------------------------------------------------------------------
    // Wave S1 FINAL_SETTLEMENT facts -> payslip computation/snapshot
    // ------------------------------------------------------------------

    /**
     * Bulk settlement facts for the run period via the foundation port;
     * a null port (legacy wiring) or a null port result reads as no facts.
     */
    List<ExitSettlementFactPort.ExitSettlementFact> settlementFacts(String tenant, PayrollRun run) {
        if (exitSettlementFactPort == null || run == null) {
            return List.of();
        }
        List<ExitSettlementFactPort.ExitSettlementFact> facts =
                exitSettlementFactPort.listFacts(tenant, run.getPeriodYear(), run.getPeriodMonth());
        return facts == null ? List.of() : facts;
    }

    /**
     * One settlement fact as a payslip computation (engine not re-run; the
     * lifecycle net already netted LOP/statutory inputs): gross per the fact
     * identity, recoveries + statutory deductions both in
     * {@code otherDeductions} (the "otherDeductions split": settlement
     * payslips carry no PF/ESI/TDS/PT columns), net from the fact.
     */
    PayslipComputation settlementComputation(ExitSettlementFactPort.ExitSettlementFact fact,
                                             int workingDays) {
        int safeWorkingDays = workingDays > 0 ? workingDays : 1;
        BigDecimal lopDays = PayrollMapper.zeroIfNull(fact.lopDays());
        BigDecimal paidDays = BigDecimal.valueOf(safeWorkingDays).subtract(lopDays).max(BigDecimal.ZERO);
        BigDecimal deductions = fact.deductions();
        BigDecimal zero = BigDecimal.ZERO;
        return new PayslipComputation(
                safeWorkingDays, paidDays, lopDays,
                zero, zero, zero, zero,
                fact.gross(),
                zero, zero, zero, zero, zero, zero,
                deductions, deductions, fact.netPayable(),
                zero, zero, zero, zero, zero, zero, zero, zero, zero);
    }

    /** Settlement breakup snapshot (fact fields + unavailable reasons) for the payslip row. */
    static String settlementSnapshot(ExitSettlementFactPort.ExitSettlementFact fact) {
        StringBuilder json = new StringBuilder();
        json.append("{\"type\":\"FINAL_SETTLEMENT\"");
        appendSnapshotField(json, "employeeCode", fact.employeeCode());
        appendSnapshotField(json, "lwd", fact.lwd());
        appendSnapshotAmount(json, "earnedTillLwd", fact.earnedTillLwd());
        appendSnapshotAmount(json, "leaveEncashment", fact.leaveEncashment());
        appendSnapshotAmount(json, "noticePay", fact.noticePay());
        appendSnapshotAmount(json, "gratuity", fact.gratuity());
        appendSnapshotAmount(json, "lopDays", fact.lopDays());
        appendSnapshotAmount(json, "otherCredits", fact.otherCredits());
        appendSnapshotAmount(json, "recoveries", fact.recoveries());
        appendSnapshotAmount(json, "statutoryDeductions", fact.statutoryDeductions());
        appendSnapshotAmount(json, "netPayable", fact.netPayable());
        appendSnapshotField(json, "unavailableReasons", fact.unavailableReasons());
        json.append('}');
        return json.toString();
    }

    private static void appendSnapshotField(StringBuilder json, String field, String value) {
        json.append(",\"").append(field).append("\":");
        json.append(value == null ? "null" : jsonString(value));
    }

    private static void appendSnapshotAmount(StringBuilder json, String field, BigDecimal value) {
        json.append(",\"").append(field).append("\":")
                .append(PayrollMapper.zeroIfNull(value).toPlainString());
    }

    /** Minimal JSON string literal (quotes/backslashes/control chars). */
    static String jsonString(String value) {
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

    /**
     * Wave AC template resolution for one structure: the employee-linked
     * template (structure.templateId) wins; otherwise the tenant default.
     * Resolutions are cached per template id for the whole compute. An
     * employee-linked template that is missing/deleted fails loudly (400),
     * exactly like a template line whose component is missing. Wave AD:
     * a template whose {@code effective_from} is after the period start is
     * not yet applicable - an employee-linked one falls through to the
     * tenant default, and a not-yet-effective default means legacy mode.
     */
    TemplateResolution resolveTemplate(String tenant, SalaryStructure structure,
                                       SalaryTemplate defaultTemplate, LocalDate periodStart,
                                       Map<String, TemplateResolution> cache) {
        String wanted = PayrollMapper.trimToNull(structure.getTemplateId());
        if (wanted != null) {
            TemplateResolution resolution = cache.computeIfAbsent(wanted,
                    id -> templateLinesFor(tenant, id, true));
            if (isEffectiveIn(resolution, periodStart)) {
                return resolution;
            }
        }
        if (defaultTemplate == null || defaultTemplate.getId() == null) {
            return null;
        }
        TemplateResolution resolution = cache.computeIfAbsent(defaultTemplate.getId(),
                id -> templateLinesFor(tenant, id, false));
        return isEffectiveIn(resolution, periodStart) ? resolution : null;
    }

    private static boolean isEffectiveIn(TemplateResolution resolution, LocalDate periodStart) {
        return resolution.effectiveFrom() == null || !resolution.effectiveFrom().isAfter(periodStart);
    }

    private Optional<SalaryTemplate> defaultTemplate(String tenant) {
        Optional<SalaryTemplate> template = templateRepository
                .findFirstByTenantIdAndIsDefaultTrueAndDeletedAtIsNull(tenant);
        return template == null ? Optional.empty() : template;
    }

    /**
     * One template flattened to evaluator lines (empty lines = legacy
     * four-bucket compute for that employee). A line whose component was
     * deleted or never existed fails loudly (400): silently evaluating it
     * to zero would underpay without anyone noticing.
     */
    private TemplateResolution templateLinesFor(String tenant, String templateId, boolean employeeLinked) {
        Optional<SalaryTemplate> template = templateRepository
                .findByTenantIdAndIdAndDeletedAtIsNull(tenant, templateId);
        if (template == null || template.isEmpty()) {
            if (employeeLinked) {
                throw PayrollMapper.invalid("The salary structure references a missing or deleted "
                        + "template (" + templateId + "); fix the structure before computing.");
            }
            return new TemplateResolution(templateId, List.of(), null);
        }
        List<TemplateComponent> lines = templateLineRepository
                .findByTenantIdAndTemplateIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant, templateId);
        if (lines == null || lines.isEmpty()) {
            return new TemplateResolution(templateId, List.of(), template.get().getEffectiveFrom());
        }
        Map<String, SalaryComponent> componentsById = new HashMap<>();
        List<SalaryComponent> components = componentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant);
        if (components != null) {
            for (SalaryComponent component : components) {
                componentsById.put(component.getId(), component);
            }
        }
        List<TemplateComponentLineLike> flattened = new ArrayList<>(lines.size());
        for (TemplateComponent line : lines) {
            SalaryComponent component = componentsById.get(line.getComponentId());
            if (component == null) {
                throw PayrollMapper.invalid("The salary template references a missing or deleted "
                        + "component (" + line.getComponentId() + "); fix the template before computing.");
            }
            String kind = line.getKind() != null && !line.getKind().isBlank()
                    ? line.getKind() : component.getDefaultKind();
            flattened.add(new TemplateComponentLineLike(component.getKey(), component.getCategory(),
                    Boolean.TRUE.equals(component.getIsTaxable()),
                    Boolean.TRUE.equals(component.getInPfWage()),
                    Boolean.TRUE.equals(component.getInEsiWage()),
                    Boolean.TRUE.equals(component.getInBonusWage()),
                    kind, line.getValue(), line.getFormula()));
        }
        return new TemplateResolution(templateId, flattened, template.get().getEffectiveFrom());
    }

    /**
     * Published pack overlaid on the vendor FY preset (single funnel for create + compute).
     *
     * <p>Period-aware (Wiring W1): the period-aware
     * {@link PayrollEngineConfig#normalizeRuleConfig(PayrollRuleConfig, LocalDate)}
     * overload resolves the PF wage-ceiling default by pay-period start —
     * ₹15,000 for periods starting before 1 Oct 2026 and ₹25,000 from
     * 1 Oct 2026 onwards — instead of the FY-only overload, which returns the
     * FY 2026-27 ₹25,000 ceiling for the whole FY and would rewrite Apr–Sep
     * 2026 payslips. A tenant-published {@code pf.wageCeilingMonthly} still
     * always wins in every period (period-aware overload contract).</p>
     */
    PayrollRuleConfig normalizedConfig(String tenant, PayrollRule rule, Integer month, Integer year) {
        PayrollRuleConfig published = rule == null ? PayrollRuleConfig.empty() : parseRuleConfig(rule.getConfig());
        return PayrollEngineConfig.normalizeRuleConfig(published, LocalDate.of(year, month, 1));
    }

    /**
     * Batch identity/statutory profiles via the foundation port (single funnel
     * for compute flags and statutory-export identity rows). A null port (legacy
     * wiring) or a null port result degrades to an empty map — never fabricated
     * profiles.
     */
    Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profilesById(
            String tenant, Iterable<String> employeeIds) {
        if (payrollProfilePort == null || employeeIds == null) {
            return Map.of();
        }
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                payrollProfilePort.profilesById(tenant, employeeIds);
        return profiles == null ? Map.of() : profiles;
    }

    /**
     * Wave AC divisor: ACTUAL = the calendar working days for the period;
     * FIXED_26 / FIXED_30 = the configured divisor (a full month still pays
     * in full because paid days = divisor when there is no LOP). Resolved
     * at create time (stored on the run) and re-resolved at compute time so
     * a republished rule takes effect on recalculate. Unknown modes fail
     * loudly (400) instead of silently falling back to ACTUAL.
     */
    static int resolveWorkingDays(PayrollRuleConfig config, int year, int month) {
        PayrollProcessingConfig processing = config == null ? null : config.processing();
        String mode = processing == null || processing.lopDivisorMode() == null
                ? "ACTUAL" : processing.lopDivisorMode().trim().toUpperCase();
        return switch (mode) {
            case "ACTUAL" -> PayrollEngine.workingDaysForMonth(year, month, List.of());
            case "FIXED_26" -> 26;
            case "FIXED_30" -> 30;
            case "FIXED" -> {
                Integer days = processing.lopDivisorDays();
                if (days == null || days <= 0 || days > 31) {
                    throw PayrollMapper.invalid("Processing config 'FIXED' requires lopDivisorDays between 1 and 31.");
                }
                yield days;
            }
            default -> throw PayrollMapper.invalid("Unknown lopDivisorMode '" + mode
                    + "' in the published payroll rule; use ACTUAL, FIXED_26 or FIXED_30.");
        };
    }

    /**
     * Attendance ABSENT feed via the foundation port (Wave AC). Fail-open by
     * design: any port failure (or a null map) degrades to "no attendance
     * feed" and manual LOP inputs still apply - a payroll compute must not
     * hard-fail because an auxiliary read is down. Documented deviation
     * from fail-loud, chosen deliberately here.
     *
     * <p>PAY-01: when {@code attendanceFeedFailClosed} is true (default, the
     * facade's {@code workzenhr.payroll.attendance-feed.fail-closed} property),
     * an attendance-feed failure or null response fails the compute loudly (400)
     * instead of fail-open empty, so absence-based LOP is never silently
     * dropped. Set the property to false only for a deliberate fail-open mode.
     */
    Map<String, BigDecimal> attendanceLopDays(String tenant, PayrollRun run, boolean attendanceFeedFailClosed) {
        try {
            LocalDate from = LocalDate.of(run.getPeriodYear(), run.getPeriodMonth(), 1);
            LocalDate to = from.plusMonths(1).minusDays(1);
            Map<String, BigDecimal> feed = attendanceLopPort == null ? null
                    : attendanceLopPort.lopDaysByEmployee(tenant, from, to);
            if (feed == null) {
                if (attendanceFeedFailClosed) {
                    throw PayrollMapper.invalid("Attendance LOP feed unavailable; refusing to compute payroll on incomplete inputs.");
                }
                return Map.of();
            }
            return feed;
        } catch (RuntimeException ex) {
            if (ex instanceof com.workzenhr.common.BusinessException) {
                throw ex;
            }
            if (attendanceFeedFailClosed) {
                throw PayrollMapper.invalid("Attendance LOP feed unavailable; refusing to compute payroll on incomplete inputs.");
            }
            return Map.of();
        }
    }

    /**
     * Immutable payslip snapshot: evaluated component lines as JSON (null in
     * legacy mode). Wave T1: lines produced by {@link #applyFbp} carry their
     * {@link FbpSnapshot} on the list ({@link FbpSnapshotLines}), so this
     * frozen-facade call site enriches FBP payslips automatically; any other
     * list keeps the exact pre-T1 bytes.
     */
    static String snapshotJson(List<PayrollComponentLine> lines) {
        if (lines instanceof FbpSnapshotLines fbpLines && fbpLines.fbp() != null) {
            return snapshotJson(lines, fbpLines.fbp());
        }
        return snapshotJson(lines, null);
    }

    /**
     * Payslip snapshot with optional FBP breakup (Wave T1). A null
     * {@code fbp} reproduces the legacy snapshot byte-for-byte (same
     * {@code Map.of} rows, same serialisation). With FBP metadata the root
     * STAYS the legacy line array — {@code [{key, category, amount}]} plus
     * an additive {@code fbp} object on FBP-sourced lines only — because
     * the GL journal reader ({@code PayrollJournalServiceImpl}) and the
     * arrears snapshot re-derivation require an array root and read only
     * key/category/amount, so both keep working untouched. The summary
     * (basket / residual / totals, incl. {@code totalExemptAnnualized})
     * rides inside each line's {@code fbp} object under {@code summary}
     * (identical on every FBP line; readers take it from any of them) —
     * there is no object root to hang a top-level key on without breaking
     * those readers. Amounts in {@code fbp} are full-month unless named
     * {@code prorated*}; the exempt totals are proof-adjusted (see
     * {@link FbpSnapshot}). Matching is by upper-cased component key,
     * first unmatched line wins (the {@link #applyFbp} override rule).
     */
    static String snapshotJson(List<PayrollComponentLine> lines, FbpSnapshot fbp) {
        if (lines == null) {
            return null;
        }
        if (fbp == null) {
            try {
                return RULE_MAPPER.writeValueAsString(lines.stream()
                        .map(line -> Map.of(
                                "key", line.key() == null ? "" : line.key(),
                                "category", line.category() == null ? "" : line.category(),
                                "amount", PayrollMapper.zeroIfNull(line.amount())))
                        .toList());
            } catch (Exception ex) {
                throw PayrollMapper.invalid("Could not serialise the payslip calculation snapshot.");
            }
        }
        try {
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("basket", PayrollMapper.zeroIfNull(fbp.basketMonthly()));
            summary.put("basketMonthly", PayrollMapper.zeroIfNull(fbp.basketMonthly()));
            summary.put("residual", PayrollMapper.zeroIfNull(fbp.residualMonthly()));
            summary.put("residualMonthly", PayrollMapper.zeroIfNull(fbp.residualMonthly()));
            summary.put("proratedResidualMonthly", PayrollMapper.zeroIfNull(fbp.proratedResidualMonthly()));
            summary.put("totalAllocatedMonthly", PayrollMapper.zeroIfNull(fbp.totalAllocatedMonthly()));
            summary.put("totalEffectiveMonthly", PayrollMapper.zeroIfNull(fbp.totalEffectiveMonthly()));
            summary.put("totalProratedMonthly", PayrollMapper.zeroIfNull(fbp.totalProratedMonthly()));
            summary.put("totalExemptMonthly", PayrollMapper.zeroIfNull(fbp.totalExemptMonthly()));
            summary.put("totalProratedExemptMonthly", PayrollMapper.zeroIfNull(fbp.totalProratedExemptMonthly()));
            summary.put("totalExemptAnnualized", PayrollMapper.zeroIfNull(fbp.totalExemptAnnualized()));

            Map<String, Integer> unmatchedByKey = new HashMap<>();
            List<FbpLineMeta> metas = fbp.lines();
            for (int i = 0; i < metas.size(); i++) {
                String key = normalizeKey(metas.get(i).componentKey());
                if (key != null) {
                    unmatchedByKey.putIfAbsent(key, i);
                }
            }
            List<Map<String, Object>> rows = new ArrayList<>(lines.size());
            for (PayrollComponentLine line : lines) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("key", line.key() == null ? "" : line.key());
                row.put("category", line.category() == null ? "" : line.category());
                row.put("amount", PayrollMapper.zeroIfNull(line.amount()));
                String key = normalizeKey(line.key());
                Integer metaIndex = key == null ? null : unmatchedByKey.remove(key);
                if (metaIndex != null) {
                    FbpLineMeta meta = metas.get(metaIndex);
                    Map<String, Object> fbpLine = new LinkedHashMap<>();
                    fbpLine.put("planId", meta.planId());
                    fbpLine.put("componentId", meta.componentId());
                    fbpLine.put("exempt", meta.exempt());
                    fbpLine.put("allocatedMonthly", PayrollMapper.zeroIfNull(meta.allocatedMonthly()));
                    fbpLine.put("effectiveMonthly", PayrollMapper.zeroIfNull(meta.effectiveMonthly()));
                    fbpLine.put("proratedMonthly", PayrollMapper.zeroIfNull(meta.proratedMonthly()));
                    fbpLine.put("proratedExemptMonthly", PayrollMapper.zeroIfNull(meta.proratedExemptMonthly()));
                    fbpLine.put("summary", summary);
                    row.put("fbp", fbpLine);
                }
                rows.add(row);
            }
            return RULE_MAPPER.writeValueAsString(rows);
        } catch (Exception ex) {
            throw PayrollMapper.invalid("Could not serialise the payslip calculation snapshot.");
        }
    }

    // ------------------------------------------------------------------
    // Wave AA per-employee inputs: tax profile + verified proofs, YTD from
    // earlier PAID runs of the same FY, request-level LOP, loan recovery.
    // ------------------------------------------------------------------

    private Map<String, EmployeeTaxProfile> taxProfilesByEmployee(String tenant, String fy) {
        if (fy == null) {
            return Map.of();
        }
        List<EmployeeTaxProfile> profiles = taxProfileRepository.findByTenantIdAndFinancialYear(tenant, fy);
        Map<String, EmployeeTaxProfile> byEmployee = new HashMap<>();
        if (profiles != null) {
            for (EmployeeTaxProfile profile : profiles) {
                byEmployee.putIfAbsent(profile.getEmployeeId(), profile);
            }
        }
        return byEmployee;
    }

    private Map<String, List<InvestmentProofLike>> verifiedProofsByEmployee(String tenant, String fy) {
        if (fy == null) {
            return Map.of();
        }
        List<InvestmentProof> proofs = investmentProofRepository
                .findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(tenant, fy, VERIFIED);
        Map<String, List<InvestmentProofLike>> byEmployee = new HashMap<>();
        if (proofs != null) {
            for (InvestmentProof proof : proofs) {
                byEmployee.computeIfAbsent(proof.getEmployeeId(), k -> new ArrayList<>())
                        .add(new InvestmentProofLike(proof.getSection(), proof.getAmount(), proof.getStatus()));
            }
        }
        return byEmployee;
    }

    /**
     * Stored profile -&gt; engine input, or {@code null} when the employee has
     * no profile for the FY (engine default then applies; never fabricated).
     * Declarations: a blank TEXT means "absent" (null map - the engine's
     * chapterVIAAnnual fallback path); malformed JSON fails the compute
     * loudly instead of silently dropping into that fallback.
     */
    // Package-private since Wave W4: PayrollArrearsAssembler rebuilds the
    // past period's tax input from the same FY maps.
    TaxProfileInput taxProfileFor(String employeeId,
                                          Map<String, EmployeeTaxProfile> profilesByEmployee,
                                          Map<String, List<InvestmentProofLike>> proofsByEmployee) {
        EmployeeTaxProfile profile = profilesByEmployee.get(employeeId);
        if (profile == null) {
            return null;
        }
        Map<String, BigDecimal> declared = parseDeclarations(profile.getDeclarations());
        List<InvestmentProofLike> proofs = proofsByEmployee.getOrDefault(employeeId, List.of());
        Map<String, BigDecimal> effective = declared == null ? null
                : TaxDeclarations.effectiveDeclarations(declared, proofs);
        return new TaxProfileInput(profile.getRegime(), PayrollMapper.zeroIfNull(profile.getRentPaidAnnual()),
                Boolean.TRUE.equals(profile.getMetroCity()), BigDecimal.ZERO, effective,
                profile.getIsSeniorSelf(), profile.getIsVerySeniorSelf(),
                profile.getSpecialRateIncomeAnnual(),
                PayrollMapper.zeroIfNull(profile.getPriorEmployerIncome()),
                PayrollMapper.zeroIfNull(profile.getPriorEmployerTds()),
                PayrollMapper.zeroIfNull(profile.getHousePropertyLoss()),
                PayrollMapper.zeroIfNull(profile.getOtherIncome()));
    }

    private static Map<String, BigDecimal> parseDeclarations(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return RULE_MAPPER.readValue(json, new TypeReference<Map<String, BigDecimal>>() { });
        } catch (Exception ex) {
            throw PayrollMapper.invalid("Tax declarations for an employee are not valid "
                    + "JSON (Map<String,BigDecimal>); fix the declaration before computing.");
        }
    }

    private Set<String> paidRunIdsInFinancialYear(String tenant, PayrollRun current) {
        Set<String> ids = new HashSet<>();
        // PAY-03/TDS: walk every page of PAID runs (no 1,000-run silent cap).
        int pageNumber = 0;
        while (true) {
            org.springframework.data.domain.Page<PayrollRun> page = runRepository
                    .findByTenantIdAndStatusOrderByPeriodYearDescPeriodMonthDesc(
                            tenant, PAID, org.springframework.data.domain.PageRequest.of(pageNumber, 1000));
            if (page == null || page.getContent() == null || page.getContent().isEmpty()) {
                break;
            }
            for (PayrollRun other : page.getContent()) {
                if (other == null || other.getId() == null || other.getId().equals(current.getId())
                        || other.getPeriodYear() == null || other.getPeriodMonth() == null) {
                    continue;
                }
                if (!financialYear(other.getPeriodYear(), other.getPeriodMonth())
                        .equals(financialYear(current.getPeriodYear(), current.getPeriodMonth()))) {
                    continue;
                }
                if (isBefore(other.getPeriodYear(), other.getPeriodMonth(),
                        current.getPeriodYear(), current.getPeriodMonth())) {
                    ids.add(other.getId());
                }
            }
            if (!page.hasNext()) {
                break;
            }
            pageNumber++;
        }
        return ids;
    }

    private YtdContext ytdFor(String tenant, String employeeId, Set<String> paidRunIds, PayrollRun current,
                              String joiningDate) {
        if (paidRunIds.isEmpty()) {
            return firstPayslipYtd(current, joiningDate);
        }
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal tds = BigDecimal.ZERO;
        BigDecimal pt = BigDecimal.ZERO;
        BigDecimal basic = BigDecimal.ZERO;
        BigDecimal hra = BigDecimal.ZERO;
        boolean found = false;
        // PAY-03/TDS: walk every page of the employee's payslips (no 200-row
        // silent cap that would understate YTD and TDS).
        int pageNumber = 0;
        while (true) {
            org.springframework.data.domain.Page<Payslip> page = payslipRepository
                    .findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                            tenant, employeeId, org.springframework.data.domain.PageRequest.of(pageNumber, 200));
            if (page == null || page.getContent() == null || page.getContent().isEmpty()) {
                break;
            }
            for (Payslip prior : page.getContent()) {
                if (prior == null || !paidRunIds.contains(prior.getPayrollRunId())) {
                    continue;
                }
                found = true;
                gross = gross.add(PayrollMapper.zeroIfNull(prior.getGross()));
                tds = tds.add(PayrollMapper.zeroIfNull(prior.getTds()));
                pt = pt.add(PayrollMapper.zeroIfNull(prior.getProfessionalTax()));
                basic = basic.add(PayrollMapper.zeroIfNull(prior.getBasic()));
                hra = hra.add(PayrollMapper.zeroIfNull(prior.getHra()));
            }
            if (!page.hasNext()) {
                break;
            }
            pageNumber++;
        }
        if (!found) {
            return firstPayslipYtd(current, joiningDate);
        }
        return new YtdContext(gross, tds, remainingMonthsInFinancialYear(current), pt, basic, hra);
    }

    /**
     * First-payslip YTD context (Task 10, H2): zero amounts with remaining
     * months counted from the joining month, so a mid-FY joiner's first
     * payslip annualises only their employment in the FY (Feb-2027 joiner at
     * ₹2,50,000/mo: 2 months → 87A rebate → TDS 0, not the engine's null-YTD
     * ×12 annualisation of ₹39,650). The engine itself is unchanged — a
     * direct null-YTD engine call still projects ×12.
     */
    static YtdContext firstPayslipYtd(PayrollRun current, String joiningDate) {
        return new YtdContext(BigDecimal.ZERO, BigDecimal.ZERO,
                remainingMonthsForFirstPayslip(current.getPeriodYear(), current.getPeriodMonth(), joiningDate),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /**
     * Remaining months for a first payslip (controller ruling R1, fix round 1):
     * months from {@code max(joining month, FY-start, current period month)}
     * through March inclusive, clamped 1..12. The current-period bound is
     * load-bearing: engine annualGross = ytdGross + current×remaining and the
     * remaining liability is spread over {@code remaining} payslips, while
     * {@code priorEmployerIncome} is added separately in GTI for Apr–Jan
     * earnings — so a pre-FY joiner's first payslip in Feb must use remaining
     * 2 (Feb..Mar), not 12, or Apr–Jan is double-counted and March (found-YTD,
     * remaining = current..Mar) collapses inconsistently. True joiners
     * (joining ≥ FY-start and ≤ current) are unaffected: Feb joiner → 2,
     * Apr joiner → 12. A null or unparseable joining date falls back to the
     * period index ({@link #remainingMonthsInFinancialYear} semantics:
     * current month through March); parse failures never break compute.
     */
    static int remainingMonthsForFirstPayslip(int periodYear, int periodMonth, String joiningDate) {
        YearMonth joiningMonth = parseJoiningMonth(joiningDate);
        if (joiningMonth == null) {
            int inFyIndex = periodMonth >= 4 ? periodMonth - 4 : periodMonth + 8;
            return Math.max(1, Math.min(12, 12 - inFyIndex));
        }
        int fyStartYear = periodMonth >= 4 ? periodYear : periodYear - 1;
        YearMonth fyStart = YearMonth.of(fyStartYear, 4);
        YearMonth current = YearMonth.of(periodYear, periodMonth);
        YearMonth start = joiningMonth.isAfter(fyStart) ? joiningMonth : fyStart;
        if (current.isAfter(start)) {
            start = current;
        }
        YearMonth fyEnd = YearMonth.of(fyStartYear + 1, 3);
        long months = (fyEnd.getYear() * 12L + fyEnd.getMonthValue())
                - (start.getYear() * 12L + start.getMonthValue()) + 1;
        if (months < 1) {
            return 1;
        }
        return months > 12 ? 12 : (int) months;
    }

    /**
     * Joining month from a strict ISO {@code yyyy-MM-dd} string; null,
     * blank, or any trailing garbage → null (fallback). Strict parse only —
     * never silently truncate a longer string to its first 10 chars (M3).
     */
    private static YearMonth parseJoiningMonth(String joiningDate) {
        if (joiningDate == null || joiningDate.isBlank()) {
            return null;
        }
        try {
            return YearMonth.from(LocalDate.parse(joiningDate.trim()));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Apr=12 .. Mar=1, current month included (engine: annual = YTD + current x remaining). */
    private static int remainingMonthsInFinancialYear(PayrollRun run) {
        int month = run.getPeriodMonth();
        int inFyIndex = month >= 4 ? month - 4 : month + 8; // 0-based: Apr=0 .. Mar=11
        return Math.max(1, Math.min(12, 12 - inFyIndex));
    }

    private static boolean isBefore(int yearA, int monthA, int yearB, int monthB) {
        return yearA != yearB ? yearA < yearB : monthA < monthB;
    }

    private static BigDecimal lopDaysFor(Map<String, BigDecimal> employeeLopDays, String employeeId, int workingDays) {
        BigDecimal lop = employeeLopDays == null ? null : employeeLopDays.get(employeeId);
        if (lop == null) {
            return BigDecimal.ZERO;
        }
        if (lop.signum() < 0 || lop.compareTo(BigDecimal.valueOf(workingDays)) > 0) {
            throw PayrollMapper.invalid("Loss-of-pay days for employee " + employeeId
                    + " must be between 0 and the working days (" + workingDays + ").");
        }
        return lop;
    }

    private Map<String, EmployeeLoan> approvedLoansById(String tenant) {
        Map<String, EmployeeLoan> byId = new HashMap<>();
        // PAY-03: walk every page of APPROVED loans (no 1,000-loan silent cap).
        int pageNumber = 0;
        while (true) {
            org.springframework.data.domain.Page<EmployeeLoan> page = loanRepository
                    .findByTenantIdAndStatusOrderByCreatedAtDesc(tenant, APPROVED_LOAN,
                            org.springframework.data.domain.PageRequest.of(pageNumber, 1000));
            if (page == null || page.getContent() == null || page.getContent().isEmpty()) {
                break;
            }
            for (EmployeeLoan loan : page.getContent()) {
                if (loan != null && loan.getId() != null) {
                    byId.put(loan.getId(), loan);
                }
            }
            if (!page.hasNext()) {
                break;
            }
            pageNumber++;
        }
        return byId;
    }

    private List<LoanInstallment> pendingInstallmentsForPeriod(String tenant, PayrollRun run,
                                                               Map<String, EmployeeLoan> loansById) {
        // Task 9 (C3): fetch every PENDING installment due on or before this run's
        // period, not just this exact period — an installment a prior period's
        // budget could not cover stays PENDING and must be re-offered here
        // (oldest period first, then earliest created) or it is leapfrogged forever.
        List<LoanInstallment> due = installmentRepository.findPendingDueOnOrBeforePeriod(
                tenant, PENDING_INSTALLMENT, run.getPeriodYear(), run.getPeriodMonth());
        List<LoanInstallment> owned = new ArrayList<>();
        if (due != null) {
            for (LoanInstallment installment : due) {
                if (loansById.containsKey(installment.getLoanId())) {
                    owned.add(installment);
                }
            }
        }
        owned.sort(Comparator
                .comparing(LoanInstallment::getPeriodYear, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(LoanInstallment::getPeriodMonth, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(LoanInstallment::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())));
        return owned;
    }

    private static List<LoanInstallment> dueInstallmentsFor(String employeeId,
                                                            List<LoanInstallment> dueInstallments,
                                                            Map<String, EmployeeLoan> loansById) {
        List<LoanInstallment> owned = new ArrayList<>();
        for (LoanInstallment installment : dueInstallments) {
            EmployeeLoan loan = loansById.get(installment.getLoanId());
            if (loan != null && employeeId.equals(loan.getEmployeeId())) {
                owned.add(installment);
            }
        }
        return owned;
    }

    /**
     * Persists loan recoveries for one payslip. Called only from the facade's
     * transactional compute path, so these saves join (and roll back with)
     * that transaction exactly as before the extraction.
     */
    void applyLoanRecoveries(String tenant, String runId, List<LoanInstallment> recovered,
                             Map<String, EmployeeLoan> loansById) {
        Set<String> touchedLoans = new HashSet<>();
        for (LoanInstallment installment : recovered) {
            installment.setStatus(RECOVERED_INSTALLMENT);
            installment.setPayrollRunId(runId);
            installment.setRecoveredAt(LocalDateTime.now());
            installmentRepository.save(installment);
            EmployeeLoan loan = loansById.get(installment.getLoanId());
            if (loan != null) {
                BigDecimal outstanding = PayrollMapper.zeroIfNull(loan.getOutstandingPrincipal())
                        .subtract(PayrollMapper.zeroIfNull(installment.getPrincipalPortion()));
                loan.setOutstandingPrincipal(outstanding.signum() <= 0 ? BigDecimal.ZERO : outstanding);
                touchedLoans.add(loan.getId());
            }
        }
        for (String loanId : touchedLoans) {
            EmployeeLoan loan = loansById.get(loanId);
            long pending = installmentRepository.countByTenantIdAndLoanIdAndStatus(
                    tenant, loanId, PENDING_INSTALLMENT);
            if (loan != null && (pending == 0
                    || PayrollMapper.zeroIfNull(loan.getOutstandingPrincipal()).signum() <= 0)) {
                loan.setOutstandingPrincipal(BigDecimal.ZERO);
                loan.setStatus(CLOSED_LOAN);
                loan.setClosedAt(LocalDateTime.now());
            }
            loanRepository.save(loan);
        }
    }

    /**
     * Recalculate safety: installments recovered by this run go back to
     * PENDING (run link cleared) and their principal returns to the loan
     * outstanding, so the recomputation recovers them exactly once.
     * Called only from the facade's transactional recalculate/reverse paths.
     */
    void revertLoanRecoveries(String tenant, String runId) {
        List<LoanInstallment> recovered = installmentRepository.findByTenantIdAndPayrollRunId(tenant, runId);
        if (recovered == null || recovered.isEmpty()) {
            return;
        }
        Map<String, EmployeeLoan> loansById = new HashMap<>();
        for (LoanInstallment installment : recovered) {
            installment.setStatus(PENDING_INSTALLMENT);
            installment.setPayrollRunId(null);
            installment.setRecoveredAt(null);
            installmentRepository.save(installment);
            EmployeeLoan loan = loanRepository.findByTenantIdAndId(tenant, installment.getLoanId()).orElse(null);
            if (loan != null) {
                loan.setOutstandingPrincipal(PayrollMapper.zeroIfNull(loan.getOutstandingPrincipal())
                        .add(PayrollMapper.zeroIfNull(installment.getPrincipalPortion())));
                if (CLOSED_LOAN.equals(loan.getStatus())) {
                    loan.setStatus(APPROVED_LOAN);
                    loan.setClosedAt(null);
                }
                loansById.put(loan.getId(), loan);
            }
        }
        loansById.values().forEach(loanRepository::save);
    }

    static Payslip toPayslip(String tenant, String runId, String employeeId,
                             PayslipComputation c, Integer ruleVersion,
                             String templateId, String calculationSnapshot) {
        Payslip payslip = new Payslip();
        payslip.setTenantId(tenant);
        payslip.setPayrollRunId(runId);
        payslip.setEmployeeId(employeeId);
        payslip.setWorkingDays(c.workingDays());
        payslip.setPaidDays(c.paidDays());
        payslip.setLopDays(c.lopDays());
        payslip.setBasic(c.basic());
        payslip.setHra(c.hra());
        payslip.setAllowances(c.allowances());
        payslip.setVariablePay(c.variablePay());
        payslip.setGross(c.gross());
        payslip.setPfEmployee(c.pfEmployee());
        payslip.setEsiEmployee(c.esiEmployee());
        payslip.setTds(c.tds());
        payslip.setProfessionalTax(c.professionalTax());
        payslip.setLwf(c.lwf());
        payslip.setOtherDeductions(c.otherDeductions());
        payslip.setTotalDeductions(c.totalDeductions());
        payslip.setNet(c.net());
        payslip.setEmployerPf(c.employerPf());
        payslip.setEmployerEsi(c.employerEsi());
        payslip.setLwfEmployer(c.lwfEmployer());
        payslip.setPfWages(c.pfWages());
        // Persist EPS wages too (Wiring W1): the column exists and ECR export
        // reads epsWages from the payslip; omitting it left every stored
        // payslip with null EPS wages.
        payslip.setEpsWages(c.epsWages());
        payslip.setEsiWages(c.esiWages());
        payslip.setEdli(c.edli());
        payslip.setGratuityProvision(c.gratuityProvision());
        payslip.setStatutoryBonus(c.statutoryBonus());
        payslip.setRuleVersion(ruleVersion);
        payslip.setTemplateId(templateId);
        payslip.setCalculationSnapshot(calculationSnapshot);
        payslip.setPaymentStatus(PAYMENT_PENDING);
        payslip.setCreatedAt(LocalDateTime.now());
        return payslip;
    }

    /**
     * The tenant's published rule pack for the period, or {@code null} when
     * the tenant has published none — {@code null} is a perfectly valid
     * state (Zoho model): computation then runs on the vendor FY preset
     * as-is. Resolution: latest rule effective on or before the period
     * start, else the tenant's active rule, else null.
     */
    PayrollRule resolveRule(String tenant, Integer month, Integer year) {
        LocalDate periodStart = LocalDate.of(year, month, 1);
        return ruleRepository.findByTenantIdOrderByEffectiveFromDescVersionDesc(tenant).stream()
                .filter(rule -> rule.getEffectiveFrom() != null
                        && !rule.getEffectiveFrom().isAfter(periodStart))
                .findFirst()
                .or(() -> ruleRepository.findFirstByTenantIdAndIsActiveTrueOrderByVersionDesc(tenant))
                .orElse(null);
    }

    /**
     * Whether the tenant's own statutory adviser has signed off the rates a
     * run was computed with (V43).
     *
     * <p>What counts as signed off:
     * <ul>
     *   <li>a rule pack was in force for the period and it carries an
     *       acknowledgment, or</li>
     *   <li>no rule pack was in force — the run computed on the shipped FY
     *       presets, so the tenant's latest acknowledged version (the pack
     *       they reviewed) is the applicable statement.</li>
     * </ul>
     *
     * <p>Honest limitation, surfaced rather than hidden: acknowledgment is per
     * version and does not diff residency/date-sensitive preset fields (e.g. an
     * EPF ceiling revision mid-FY). When the resolution changes anything the
     * signed version did not include, this still reports the tenant as signed
     * off. Closing that needs a period-aware effective-config hash — out of
     * scope for this change.
     */
    boolean isStatutorilyAcknowledged(String tenant, PayrollRule ruleForPeriod) {
        if (ruleForPeriod != null) {
            return ruleForPeriod.isStatutorilyAcknowledged();
        }
        return ruleRepository.findByTenantIdOrderByVersionDesc(tenant).stream()
                .anyMatch(PayrollRule::isStatutorilyAcknowledged);
    }

    private static PayrollRuleConfig parseRuleConfig(String configJson) {
        if (configJson == null || configJson.isBlank()) {
            return PayrollRuleConfig.empty();
        }
        try {
            return RULE_MAPPER.readValue(configJson, PayrollRuleConfig.class);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 501,
                    "The published payroll rule config does not match the engine shape "
                            + "(PayrollRuleConfig); republish the rule.");
        }
    }

    /** Package-private since Wave W4 (arrears FY scoping). */
    static String financialYear(int year, int month) {
        return StatutoryPresetsFy.financialYearForDate(
                String.format("%04d-%02d-01", year, month)).orElse(null);
    }
}
