package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.payroll.calculators.ArrearsCalculator;
import com.workzenhr.modules.payroll.calculators.ArrearsPeriodInput;
import com.workzenhr.modules.payroll.calculators.ArrearsResult;
import com.workzenhr.modules.payroll.calculators.FbpCalculator;
import com.workzenhr.modules.payroll.calculators.NewJoineeArrearsInput;
import com.workzenhr.modules.payroll.calculators.PayrollComponentLine;
import com.workzenhr.modules.payroll.calculators.PayrollEngineShared;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
import com.workzenhr.modules.payroll.calculators.TaxProfileInput;
import com.workzenhr.modules.payroll.calculators.YtdContext;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.EmployeeFbpProof;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.domain.SalaryTemplate;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpProofRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.DayOfWeek;
import java.time.LocalDate;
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
 * Arrears enrollment for {@link PayrollArrearsAssembler}: resolves finalized
 * past payslips, enrolls revision periods and new-joinee missed months,
 * reconstructs the past-period config/YTD, and seeds the past-FY FBP
 * proof-capped TDS exemption.
 *
 * <p><b>Enrollment (revision arrears, the core deliverable):</b> for each
 * employee in the payout run, past payslips are candidates when their run
 * is PAID or LOCKED (finalized money), their period is earlier than the
 * payout period in ANY financial year (cross-FY lookback, S5: the Wave W4
 * same-FY restriction is lifted -- a Sep-2025 source can pay into an
 * Oct-2026 payout), the finalized snapshot is complete (core money/day
 * fields present; incomplete rows are skipped, never guessed), the
 * payslip is not already covered by arrears lines of a
 * non-CANCELLED/non-REVERSED payout run (the existing covered-check, any
 * FY), and the source is not held by an active deferral whose
 * {@code deferred_until} period is still ahead of the payout period (the
 * gate lives in {@link ArrearsDeferralSupport}). The revised side is the
 * salary structure effective at the past period start <em>as it exists
 * now</em> (newest {@code effective_from} on or before the period start,
 * the same selection computeRun uses), so a backdated revision row
 * inserted after the past run -- or an in-place edit of the governing row
 * -- both surface as arrears. Config is reconstructed for the past period
 * (rule matching the payslip's stored ruleVersion when present, else the
 * effective-dated pack resolution via {@code resolveRule} for the past
 * period), normalized period-aware for the past period's date -- so the FY
 * preset, PF ceiling timing and wages treatment of the PAST period govern
 * the recompute, not the payout FY's (tenant pack fields still always
 * win). YTD is summed from finalized payslips strictly before the past
 * period AND inside the past period's financial year
 * ({@code ytdForPastPeriod} filters by the past FY, so a resolved list
 * spanning several FYs never leaks across the FY boundary). Tax profile /
 * PF-exempt still come from the payout FY maps (no historical tax-profile
 * source exists -- unchanged from W4, and the PF flag is the current
 * employee flag); for employees without a payout-FY profile the engine's
 * FY-preset defaults apply, which ARE period-correct cross-FY. Template
 * mode follows the PAST payslip: a snapshot-bearing payslip recomputes
 * through the template resolved for the past period (skipped, documented,
 * when that template no longer resolves -- mode switches are never
 * fabricated); a legacy payslip recomputes in legacy mode. Zero deltas
 * persist no lines.
 *
 * <p><b>FBP revised-side proof caps (Wave U1; new-joinee Wave BN
 * round-3).</b> When the employee has FBP allocations for the PAST period's
 * financial year, the revised payslip's TDS exemption is seeded BEFORE
 * {@code ArrearsCalculator} computes it: {@code fbpExemptAnnual =
 * proofCappedProratedExempt x 12} on the revised side's tax profile (the
 * calculator's engine input clone -- the same {@code withTaxProfile} feed
 * S1/T1 use in {@code PayrollRunComputeAssembler.applyFbp}, so legacy AND
 * template revised modes both pick it up through the engine). Allocations
 * come from the past FY (new employee+FY finder); heads come from the
 * CURRENT plan rows + live salary components as they exist now (a plan may
 * have changed since the past FY: allocations whose head no longer exists
 * in the current plan contribute 0 exempt, allocations under a
 * since-deactivated plan stop applying -- the S1 active-plan filter --
 * while an unknown/deleted plan, a vanished salary component, a component
 * shared by two active plans, or a restrict-override violation fails the
 * compute loudly 400, mirroring S1 enrollment). Proof caps mirror T1
 * exactly: no proof row for a head = legacy full prorated exempt; an
 * APPROVED proof caps at {@code round(approved x paid/working)};
 * PENDING/REJECTED cap at 0. Approvals gate ONLY the TDS exemption --
 * revised gross and every non-TDS deduction are untouched by proofs,
 * exactly as at live compute. Approximations (documented, T5-style): the
 * revised earning lines are NOT replayed through the S1 head overrides /
 * residual settlement (pre-existing arrears behaviour -- {@code deltaGross}
 * and component deltas inherit it unchanged); only the TDS exempt feed is
 * corrected, with a null basket (the calculator's residual is unused
 * here). In {@code PAYOUT_MONTH} mode the adjusted revised payslip
 * remains the audit {@code pastPeriodTdsDelta}; the payout allocation
 * still replaces {@code deltaTds} in the result (T5 transform unchanged).
 * New-joinee enrollment seeds the same way (Wave BN round-3):
 * {@code enrollNewJoinee} calls the identical helper with the missed
 * month's year/month, so the FY is the MISSED period's FY (the missed-month
 * window stays inside the payout FY) and proration is by that month's
 * paidDays/workingDays -- the joining-window days the assembler already
 * derived (there is no finalized payslip to read days from, but the window
 * math supplies them). The loud-400 unknown-plan/missing-component posture
 * is U1's exactly: it can only fire when the employee HAS missed-FY
 * allocations (unwired repositories or no allocation rows short-circuit
 * untouched, and same-FY allocations would already 400 a live S1 compute
 * -- the missed window is inside the payout FY), so legacy no-allocation
 * enrollment never breaks. <b>Finalized-side verification (no composition
 * change needed):</b> revision deltas take the finalized amounts as-is
 * from the stored payslip columns ({@code toComputation}) and -- template
 * mode -- snapshot key/category/amount only ({@code parseSnapshot} ignores
 * the additive S1/T1 {@code fbp{...}}/summary metadata), while
 * {@code fbpExemptAnnual} is a TDS-only engine input that never alters
 * paid amounts; the finalized TDS column already embeds the exemption that
 * applied at finalize time, so seeding only the revised/missed side cannot
 * double-count. The new-joinee finalized side is the calculator's
 * synthetic zero (no payslip or snapshot exists for a missed month). No
 * past-FY allocations (or legacy wiring without the FBP repositories)
 * leaves the revised/missed tax profile byte-identical to pre-U1.
 *
 * <p><b>New-joinee arrears (best-effort):</b> employees whose earliest
 * structure (joining proxy -- payroll has no joining-date port) starts in
 * an earlier month of the payout FY, who have no payslip for a month whose
 * run already processed PAID/LOCKED, get that month computed from the
 * joining date: paid days are the engine-ACTUAL working days (Mon-Sat,
 * Sundays off, exactly as {@code resolveWorkingDays} counts ACTUAL) from
 * the joining date to month-end, minus the attendance feed's LOP days in
 * that window; later missed months use the full month's working days minus
 * the feed. When the attendance port is absent/fails, or the window math
 * is inconsistent, the month is skipped -- data is never fabricated.
 * Months before joining, months with no processed run, and months already
 * covered by arrears lines are never enrolled. The missed-month window
 * stays inside the payout FY (unchanged by the S5 cross-FY lookback, which
 * is about payslip-backed revision sources; a missed month has no source
 * payslip to defer or look back from).
 */
class ArrearsEnrollmentSupport {

    private static final String CANCELLED = "CANCELLED";
    private static final String REVERSED = "REVERSED";
    private static final String KIND_NEW_JOINEE = "NEW_JOINEE";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final PayrollRunComputeAssembler assembler;
    private final PayslipRepository payslipRepository;
    private final PayrollRunRepository runRepository;
    private final PayrollRuleRepository ruleRepository;
    private final PayrollArrearsLineRepository arrearsRepository;
    private final AttendanceLopPort attendanceLopPort;
    private final EmployeeFbpAllocationRepository fbpAllocationRepository;
    private final FbpPlanRepository fbpPlanRepository;
    private final FbpPlanComponentRepository fbpPlanComponentRepository;
    private final SalaryComponentRepository salaryComponentRepository;
    private final EmployeeFbpProofRepository fbpProofRepository;

    ArrearsEnrollmentSupport(PayrollRunComputeAssembler assembler,
                             PayslipRepository payslipRepository,
                             PayrollRunRepository runRepository,
                             PayrollRuleRepository ruleRepository,
                             PayrollArrearsLineRepository arrearsRepository,
                             AttendanceLopPort attendanceLopPort,
                             EmployeeFbpAllocationRepository fbpAllocationRepository,
                             FbpPlanRepository fbpPlanRepository,
                             FbpPlanComponentRepository fbpPlanComponentRepository,
                             SalaryComponentRepository salaryComponentRepository,
                             EmployeeFbpProofRepository fbpProofRepository) {
        this.assembler = assembler;
        this.payslipRepository = payslipRepository;
        this.runRepository = runRepository;
        this.ruleRepository = ruleRepository;
        this.arrearsRepository = arrearsRepository;
        this.attendanceLopPort = attendanceLopPort;
        this.fbpAllocationRepository = fbpAllocationRepository;
        this.fbpPlanRepository = fbpPlanRepository;
        this.fbpPlanComponentRepository = fbpPlanComponentRepository;
        this.salaryComponentRepository = salaryComponentRepository;
        this.fbpProofRepository = fbpProofRepository;
    }

    /** One finalized past payslip with its run resolved. */
    record ResolvedPayslip(Payslip payslip, PayrollRun run, int year, int month) {
    }

    ArrearsPeriodInput buildRevisionPeriod(
            String tenant, PayrollRunComputeAssembler.ComputeContext context, String employeeId,
            ResolvedPayslip rp, SalaryStructure revised, List<ResolvedPayslip> resolved,
            Map<String, PayrollRuleConfig> configCache) {
        Payslip past = rp.payslip();
        int year = rp.year();
        int month = rp.month();
        LocalDate pastStart = LocalDate.of(year, month, 1);
        PayslipComputation finalized = toComputation(past);
        PayrollRuleConfig pastConfig = pastConfigForPeriod(
                tenant, past.getRuleVersion(), year, month, configCache);
        SalaryInput revisedSalary = salaryOf(revised);
        YtdContext ytd = ytdForPastPeriod(resolved, year, month);
        var taxProfile = assembler.taxProfileFor(employeeId,
                context.profilesByEmployee(), context.proofsByEmployee());
        Boolean pfExempt = pfExemptOf(context, employeeId);
        int workingDays = past.getWorkingDays();
        BigDecimal paidDays = PayrollMapper.zeroIfNull(past.getPaidDays());
        // Wave U1: seed the past-FY proof-capped FBP exemption into the
        // revised side's tax profile BEFORE ArrearsCalculator recomputes
        // the revised payslip (its engine input clones this profile), so
        // revised TDS/net/total reflect the past FY's allocations + proofs
        // exactly like a live T1 compute (see the class notes for the
        // approximations). Gross/non-TDS fields are untouched by this.
        taxProfile = withPastFyFbpExemption(tenant, employeeId, year, month,
                workingDays, paidDays, taxProfile);

        String snapshot = past.getCalculationSnapshot();
        if (snapshot != null && !snapshot.isBlank()) {
            // Template-mode history: recompute through the template resolved
            // for the past period. Unresolvable now = skip (documented);
            // snapshot flags were not persisted, but the calculator only
            // needs key/category/full-month amount on the finalized side.
            SalaryTemplate defaultTemplate = context.defaultTemplate() == null ? null
                    : context.defaultTemplate().orElse(null);
            Map<String, PayrollRunComputeAssembler.TemplateResolution> cache =
                    context.templatesById() == null ? new HashMap<>() : context.templatesById();
            PayrollRunComputeAssembler.TemplateResolution resolution =
                    assembler.resolveTemplate(tenant, revised, defaultTemplate, pastStart, cache);
            List<PayrollComponentLine> finalizedLines = parseSnapshot(snapshot, employeeId, year, month);
            if (resolution == null || resolution.lines() == null || resolution.lines().isEmpty()) {
                // Wave BN G1 fix: legacy-mode payslips ALWAYS carry a snapshot
                // (default component lines), so a non-blank snapshot does not
                // imply template mode. When no template resolves now and every
                // snapshot key is a default-registry bucket, fall through to
                // the legacy recompute instead of silently skipping the period
                // (arrears could never enroll for template-less tenants).
                // Genuine template-mode history (keys outside the registry)
                // with a vanished template still skips (documented above).
                if (!isLegacySnapshotKeys(snapshot, finalizedLines)) {
                    return null;
                }
                return ArrearsPeriodInput.legacy(year, month, revised.getEffectiveFrom(), finalized,
                                revisedSalary, pastConfig, workingDays, paidDays)
                        .withYtd(ytd)
                        .withTaxProfile(taxProfile)
                        .withPfExempt(pfExempt);
            }
            return new ArrearsPeriodInput(year, month, revised.getEffectiveFrom(), finalized,
                    finalizedLines, revisedSalary, resolution.lines(), null, revised.getCtcMonthly(),
                    pastConfig, workingDays, paidDays, null, null, ytd, taxProfile, pfExempt);
        }
        return ArrearsPeriodInput.legacy(year, month, revised.getEffectiveFrom(), finalized,
                        revisedSalary, pastConfig, workingDays, paidDays)
                .withYtd(ytd)
                .withTaxProfile(taxProfile)
                .withPfExempt(pfExempt);
    }

    /** Default-registry bucket keys a legacy-mode snapshot can contain (see {@code SalaryComponents.DEFAULT_SALARY_COMPONENTS}). */
    private static final Set<String> LEGACY_SNAPSHOT_KEYS =
            Set.of("BASIC", "HRA", "OTHER_ALLOWANCES", "VARIABLE_PAY");

    private static boolean isLegacySnapshotKeys(String snapshot, List<PayrollComponentLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return false;
        }
        // FBP-appended lines (snapshot "fbp" object) can carry non-registry
        // keys (e.g. FUEL) in an otherwise legacy-mode payslip (Wave BN G1
        // residual, found by T18 runtime): treat the snapshot as legacy when
        // every line is either a default-registry bucket or FBP-sourced.
        java.util.Set<String> fbpKeys = fbpSnapshotKeys(snapshot);
        for (PayrollComponentLine line : lines) {
            if (line == null || line.key() == null) {
                return false;
            }
            if (!LEGACY_SNAPSHOT_KEYS.contains(line.key()) && !fbpKeys.contains(line.key())) {
                return false;
            }
        }
        return true;
    }

    private static java.util.Set<String> fbpSnapshotKeys(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return java.util.Set.of();
        }
        try {
            com.fasterxml.jackson.databind.JsonNode root = MAPPER.readTree(snapshot);
            if (root == null || !root.isArray()) {
                return java.util.Set.of();
            }
            java.util.Set<String> keys = new java.util.HashSet<>();
            for (com.fasterxml.jackson.databind.JsonNode node : root) {
                if (node.has("fbp")) {
                    String key = node.path("key").asText(null);
                    if (key != null) {
                        keys.add(key);
                    }
                }
            }
            return keys;
        } catch (Exception ex) {
            return java.util.Set.of();
        }
    }

    /**
     * Wave U1 revised-side FBP exemption for one past period (shared with
     * new-joinee missed months, Wave BN round-3 -- there {@code year}/
     * {@code month} are the missed period and {@code workingDays}/
     * {@code paidDays} are the joining-window days): returns that side's
     * tax profile with {@code fbpExemptAnnual} seeded to the
     * past/missed FY's proof-capped prorated exempt total x 12, or the profile
     * UNCHANGED when there is nothing to seed (FBP repositories unwired in
     * legacy wiring -- the pre-U1 byte-identical path -- or the employee
     * has no allocations for the past FY, short-circuiting before any
     * plan/component/proof read).
     *
     * <p>Mirrors {@code PayrollRunComputeAssembler.applyFbp} (S1 enrollment
     * + T1 proof gating) with the adaptations the class notes document:
     * past-FY allocations (employee+FY finder) over CURRENT plan heads +
     * live salary components; unknown/deleted plan, missing salary
     * component, cross-plan duplicate component and restrict-override
     * violations fail loudly 400; deactivated plans and allocations whose
     * head no longer exists in the current plan contribute nothing. The
     * calculator runs with a null basket (only its exempt lines are read;
     * the residual/gross composition is the documented approximation).
     * A profile-less employee gets S1's empty NEW-regime profile carrying
     * only the exemption.
     */
    private TaxProfileInput withPastFyFbpExemption(String tenant, String employeeId, int year, int month,
                                                   int workingDays, BigDecimal paidDays,
                                                   TaxProfileInput taxProfile) {
        if (fbpAllocationRepository == null || fbpPlanRepository == null
                || fbpPlanComponentRepository == null || salaryComponentRepository == null
                || fbpProofRepository == null) {
            return taxProfile;
        }
        String fy = PayrollRunComputeAssembler.financialYear(year, month);
        if (fy == null || workingDays < 1) {
            return taxProfile;
        }
        List<EmployeeFbpAllocation> rows = fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByPlanIdAscComponentIdAsc(
                        tenant, employeeId, fy);
        if (rows == null || rows.isEmpty()) {
            return taxProfile;
        }
        Map<String, FbpPlan> plansById = new HashMap<>();
        List<FbpPlan> plans = fbpPlanRepository
                .findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenant);
        if (plans != null) {
            for (FbpPlan plan : plans) {
                if (plan != null && plan.getId() != null) {
                    plansById.put(plan.getId(), plan);
                }
            }
        }
        Map<String, SalaryComponent> componentsById = new HashMap<>();
        List<SalaryComponent> components = salaryComponentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant);
        if (components != null) {
            for (SalaryComponent component : components) {
                if (component != null && component.getId() != null) {
                    componentsById.put(component.getId(), component);
                }
            }
        }
        Map<String, List<EmployeeFbpAllocation>> byPlan = new LinkedHashMap<>();
        for (EmployeeFbpAllocation row : rows) {
            if (row == null || !fy.equals(row.getFinancialYear())) {
                continue;
            }
            String planId = PayrollMapper.trimToNull(row.getPlanId());
            if (planId == null) {
                throw PayrollMapper.invalid("FBP allocation for employee " + employeeId
                        + " in financial year " + fy
                        + " has no plan; fix the allocation before computing arrears.");
            }
            byPlan.computeIfAbsent(planId, k -> new ArrayList<>()).add(row);
        }
        if (byPlan.isEmpty()) {
            return taxProfile;
        }
        List<FbpCalculator.PlanComponent> heads = new ArrayList<>();
        List<FbpCalculator.Allocation> allocations = new ArrayList<>();
        Map<String, String> headComponentIds = new HashMap<>();
        for (Map.Entry<String, List<EmployeeFbpAllocation>> entry : byPlan.entrySet()) {
            String planId = entry.getKey();
            FbpPlan plan = plansById.get(planId);
            if (plan == null) {
                throw PayrollMapper.invalid("FBP allocation for employee " + employeeId
                        + " references unknown plan (" + planId + ") for financial year " + fy
                        + "; fix the allocation before computing arrears.");
            }
            if (Boolean.FALSE.equals(plan.getIsActive())) {
                continue; // S1 active-plan filter: since-deactivated plans stop applying
            }
            Set<String> planHeadComponentIds = new HashSet<>();
            List<FbpPlanComponent> headRows = fbpPlanComponentRepository
                    .findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant, planId);
            if (headRows != null) {
                for (FbpPlanComponent headRow : headRows) {
                    if (headRow == null) {
                        continue;
                    }
                    SalaryComponent component = componentsById.get(headRow.getComponentId());
                    if (component == null) {
                        throw PayrollMapper.invalid("FBP plan references a missing or deleted "
                                + "salary component (" + headRow.getComponentId()
                                + "); fix the plan before computing arrears.");
                    }
                    if (!planHeadComponentIds.add(headRow.getComponentId())) {
                        continue; // defensive: the V20 unique key already admits one row per component
                    }
                    if (headComponentIds.putIfAbsent(headRow.getComponentId(), planId) != null) {
                        throw PayrollMapper.invalid("Employee " + employeeId
                                + " is enrolled in multiple active FBP plans sharing component "
                                + component.getKey() + " (" + headRow.getComponentId()
                                + "); refusing to merge ambiguous FBP heads for arrears.");
                    }
                    heads.add(new FbpCalculator.PlanComponent(headRow.getComponentId(),
                            component.getKey(), component.getCategory(),
                            Boolean.TRUE.equals(component.getIsTaxable()),
                            headRow.getMonthlyLimit(),
                            Boolean.TRUE.equals(headRow.getRestrictOverride())));
                }
            }
            for (EmployeeFbpAllocation row : entry.getValue()) {
                String componentId = PayrollMapper.trimToNull(row.getComponentId());
                if (componentId != null && planHeadComponentIds.contains(componentId)) {
                    allocations.add(new FbpCalculator.Allocation(
                            row.getComponentId(), row.getMonthlyAmount()));
                }
                // else: the head no longer exists in the CURRENT plan (the
                // plan changed since the past FY) -- contributes 0 exempt,
                // per the documented current-heads rule in the class notes.
            }
        }
        if (allocations.isEmpty()) {
            return taxProfile;
        }
        FbpCalculator.Result result;
        try {
            result = FbpCalculator.compute(heads, allocations, workingDays, paidDays, null);
        } catch (IllegalArgumentException ex) {
            throw PayrollMapper.invalid(ex.getMessage());
        }
        // T1 proof gating, mirrored exactly from applyFbp (post-adjustment;
        // the calculator signature is frozen): a proof row caps the head's
        // prorated exempt at round(approved x paid/working) when APPROVED,
        // at 0 when PENDING/REJECTED; no proof row = legacy full exempt.
        Map<String, EmployeeFbpProof> proofsByComponent = new HashMap<>();
        List<EmployeeFbpProof> proofs = fbpProofRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        tenant, employeeId, fy);
        if (proofs != null) {
            for (EmployeeFbpProof proof : proofs) {
                if (proof != null && proof.getComponentId() != null) {
                    proofsByComponent.putIfAbsent(proof.getComponentId(), proof);
                }
            }
        }
        BigDecimal ratio = paidDays.divide(BigDecimal.valueOf(workingDays), MathContext.DECIMAL128);
        BigDecimal adjustedProratedExempt = BigDecimal.ZERO;
        for (FbpCalculator.Line headLine : result.lines()) {
            if (!headLine.exempt()) {
                continue;
            }
            EmployeeFbpProof proof = proofsByComponent.get(headLine.componentId());
            if (proof == null) {
                adjustedProratedExempt = adjustedProratedExempt
                        .add(PayrollMapper.zeroIfNull(headLine.proratedMonthly()));
            } else if ("APPROVED".equals(proof.getStatus())) {
                BigDecimal proratedCap = PayrollEngineShared.round(
                        PayrollMapper.zeroIfNull(proof.getApprovedAmount()).multiply(ratio));
                adjustedProratedExempt = adjustedProratedExempt.add(
                        PayrollMapper.zeroIfNull(headLine.proratedMonthly()).min(proratedCap));
            }
            // PENDING/REJECTED (or any other status): cap 0 -- contributes nothing.
        }
        BigDecimal exemptAnnual = adjustedProratedExempt.multiply(BigDecimal.valueOf(12));
        TaxProfileInput base = taxProfile == null ? TaxProfileInput.empty(null) : taxProfile;
        return base.withFbpExemptAnnual(exemptAnnual);
    }

    void enrollNewJoinee(
            String tenant, PayrollRun payoutRun, PayrollRunComputeAssembler.ComputeContext context,
            String employeeId, List<ResolvedPayslip> resolved, Map<String, ResolvedPayslip> byPeriod,
            Map<String, Optional<PayrollRun>> runCache, Map<String, PayrollRuleConfig> configCache,
            List<ArrearsResult> parts, Map<String, PayrollArrearsAssembler.SourceRef> sources) {
        if (attendanceLopPort == null || context.structures() == null) {
            return;
        }
        SalaryStructure joining = earliestStructure(context.structures(), employeeId);
        if (joining == null || joining.getEffectiveFrom() == null) {
            return;
        }
        LocalDate joiningDate = joining.getEffectiveFrom();
        int payoutYear = payoutRun.getPeriodYear();
        int payoutMonth = payoutRun.getPeriodMonth();
        int fyStartYear = payoutMonth >= 4 ? payoutYear : payoutYear - 1;
        LocalDate cursor = LocalDate.of(fyStartYear, 4, 1);
        LocalDate payoutStart = LocalDate.of(payoutYear, payoutMonth, 1);
        while (cursor.isBefore(payoutStart)) {
            int year = cursor.getYear();
            int month = cursor.getMonthValue();
            LocalDate monthStart = cursor;
            LocalDate monthEnd = cursor.withDayOfMonth(cursor.lengthOfMonth());
            cursor = cursor.plusMonths(1);
            if (monthEnd.isBefore(joiningDate)) {
                continue;
            }
            if (byPeriod.containsKey(ArrearsAdjustmentSupport.periodKey(year, month))) {
                continue;
            }
            // Wave R1: a period may now hold several runs (types/groups), so
            // the single-result period finder would blow up; the period's
            // REGULAR run (else any) is the processed-run witness here.
            Optional<PayrollRun> pastRun = Optional.empty();
            if (runRepository != null) {
                List<PayrollRun> periodRuns = runRepository
                        .findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(tenant, month, year);
                if (periodRuns != null) {
                    pastRun = periodRuns.stream()
                            .filter(candidate -> "REGULAR".equals(ArrearsAdjustmentSupport.runTypeOf(candidate)))
                            .findFirst()
                            .or(() -> periodRuns.stream().findFirst());
                }
            }
            if (pastRun == null || pastRun.isEmpty()
                    || !ArrearsAdjustmentSupport.isFinalized(pastRun.get().getStatus())) {
                continue;
            }
            if (isCoveredNewJoinee(tenant, employeeId, payoutRun.getId(), year, month, runCache)) {
                continue;
            }
            SalaryStructure governing = structureEffectiveAt(context.structures(), employeeId, monthEnd);
            if (governing == null) {
                continue;
            }
            PayrollRuleConfig pastConfig = pastConfigForPeriod(tenant, null, year, month, configCache);
            int workingDays = PayrollRunComputeAssembler.resolveWorkingDays(pastConfig, year, month);
            boolean joiningMonth = joiningDate.getYear() == year && joiningDate.getMonthValue() == month;
            LocalDate windowFrom = joiningMonth ? joiningDate : monthStart;
            int windowWorkingDays = joiningMonth
                    ? countWorkingDays(windowFrom, monthEnd) : workingDays;
            BigDecimal lop;
            try {
                Map<String, BigDecimal> feed =
                        attendanceLopPort.lopDaysByEmployee(tenant, windowFrom, monthEnd);
                lop = feed == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(feed.get(employeeId));
            } catch (RuntimeException ex) {
                // Best-effort documented: an unavailable feed skips this month
                // rather than fabricating paid days (revision arrears unaffected).
                continue;
            }
            BigDecimal paidDays = BigDecimal.valueOf(windowWorkingDays).subtract(lop);
            if (paidDays.signum() <= 0
                    || paidDays.compareTo(BigDecimal.valueOf(workingDays)) > 0) {
                continue;
            }
            BigDecimal payableDays = joiningMonth ? BigDecimal.valueOf(windowWorkingDays) : null;
            // The calculator requires the joining date inside the missed
            // period; later missed months pass the month start (employment
            // already ongoing there -- paidDays carries the proration).
            LocalDate joiningParam = joiningMonth ? joiningDate : monthStart;
            SalaryInput salary = salaryOf(governing);
            YtdContext ytd = ytdForPastPeriod(resolved, year, month);
            var taxProfile = assembler.taxProfileFor(employeeId,
                    context.profilesByEmployee(), context.proofsByEmployee());
            Boolean pfExempt = pfExemptOf(context, employeeId);
            // Wave BN round-3: seed the missed period's FY FBP exemption
            // exactly like the revision path (withPastFyFbpExemption):
            // allocations for (employee, FY of this missed month) over the
            // CURRENT plan heads, T1 proof caps (no proof row = legacy full
            // exempt; APPROVED capped prorated; PENDING/REJECTED = 0),
            // prorated by this window's paidDays/workingDays (full-month
            // working days; joining-month paid days are the window days
            // minus LOP). No finalized payslip exists to read days/proofs
            // from -- the joining-window math above supplies the days, and
            // the calculator's finalized side is synthetic zero, so the
            // seeded exempt (TDS-only) cannot double-count. Unknown
            // plan-head components fail loudly 400, mirroring U1; unwired
            // repos / no allocations short-circuit to the untouched
            // profile, so legacy enrollment is byte-identical.
            taxProfile = withPastFyFbpExemption(tenant, employeeId, year, month,
                    workingDays, paidDays, taxProfile);
            NewJoineeArrearsInput input;
            SalaryTemplate defaultTemplate = context.defaultTemplate() == null ? null
                    : context.defaultTemplate().orElse(null);
            Map<String, PayrollRunComputeAssembler.TemplateResolution> cache =
                    context.templatesById() == null ? new HashMap<>() : context.templatesById();
            var resolution = assembler.resolveTemplate(
                    tenant, governing, defaultTemplate, monthStart, cache);
            if (resolution != null && resolution.lines() != null && !resolution.lines().isEmpty()) {
                input = new NewJoineeArrearsInput(employeeId, year, month, joiningParam, salary,
                        resolution.lines(), null, governing.getCtcMonthly(), pastConfig,
                        workingDays, paidDays, payableDays, null, ytd, taxProfile, pfExempt);
            } else {
                input = NewJoineeArrearsInput.legacy(employeeId, year, month, joiningParam,
                                salary, pastConfig, workingDays, paidDays)
                        .withPayableDays(payableDays)
                        .withYtd(ytd)
                        .withTaxProfile(taxProfile)
                        .withPfExempt(pfExempt);
            }
            ArrearsResult result;
            try {
                result = ArrearsCalculator.newJoineeArrears(input);
            } catch (IllegalArgumentException ex) {
                throw PayrollMapper.invalid("New-joinee arrears recomputation failed for employee "
                        + employeeId + " for period " + year + "-" + month + ": " + ex.getMessage());
            }
            if (result.hasArrears()) {
                parts.add(result);
                sources.put(ArrearsAdjustmentSupport.periodKey(year, month, KIND_NEW_JOINEE),
                        new PayrollArrearsAssembler.SourceRef(null, governing.getId()));
            }
        }
    }

    List<ResolvedPayslip> resolveEmployeePayslips(
            String tenant, String employeeId, Map<String, Optional<PayrollRun>> runCache) {
        List<ResolvedPayslip> resolved = new ArrayList<>();
        Page<Payslip> page = payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                tenant, employeeId, PageRequest.of(0, 200));
        List<Payslip> slips = page == null || page.getContent() == null ? List.of() : page.getContent();
        for (Payslip payslip : slips) {
            if (payslip == null || payslip.getPayrollRunId() == null) {
                continue;
            }
            PayrollRun run = lookupRun(runCache, tenant, payslip.getPayrollRunId());
            if (run == null || run.getPeriodYear() == null || run.getPeriodMonth() == null) {
                continue;
            }
            resolved.add(new ResolvedPayslip(payslip, run, run.getPeriodYear(), run.getPeriodMonth()));
        }
        resolved.sort(Comparator.comparingInt(ResolvedPayslip::year)
                .thenComparingInt(ResolvedPayslip::month));
        return resolved;
    }

    private PayrollRun lookupRun(Map<String, Optional<PayrollRun>> cache, String tenant, String runId) {
        if (runId == null) {
            return null;
        }
        return cache.computeIfAbsent(runId, id -> {
            if (runRepository == null) {
                return Optional.empty();
            }
            Optional<PayrollRun> run = runRepository.findByTenantIdAndId(tenant, id);
            return run == null ? Optional.empty() : run;
        }).orElse(null);
    }

    /**
     * Past-period config reconstruction: the published pack matching the
     * payslip's stored ruleVersion when one is still published, else the
     * effective-dated resolution for the past period (the create-time
     * precedent), normalized for the past period's financial year.
     */
    private PayrollRuleConfig pastConfigForPeriod(String tenant, Integer ruleVersion,
                                                  int year, int month,
                                                  Map<String, PayrollRuleConfig> cache) {
        String key = year + "-" + month + "-" + ruleVersion;
        PayrollRuleConfig cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        PayrollRule rule = null;
        if (ruleVersion != null && ruleRepository != null) {
            List<PayrollRule> all = ruleRepository
                    .findByTenantIdOrderByEffectiveFromDescVersionDesc(tenant);
            if (all != null) {
                rule = all.stream().filter(candidate -> ruleVersion.equals(candidate.getVersion()))
                        .findFirst().orElse(null);
            }
        }
        if (rule == null) {
            rule = assembler.resolveRule(tenant, month, year);
        }
        PayrollRuleConfig config = assembler.normalizedConfig(tenant, rule, month, year);
        cache.put(key, config);
        return config;
    }

    /**
     * YTD from finalized payslips before the past period, restricted to the
     * PAST period's financial year: the resolved list may span several FYs
     * (cross-FY lookback), and payslips from an earlier/later FY must never
     * leak into this FY's year-to-date accumulation.
     */
    private YtdContext ytdForPastPeriod(List<ResolvedPayslip> resolved, int pastYear, int pastMonth) {
        String pastFy = PayrollRunComputeAssembler.financialYear(pastYear, pastMonth);
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal tds = BigDecimal.ZERO;
        BigDecimal pt = BigDecimal.ZERO;
        BigDecimal basic = BigDecimal.ZERO;
        BigDecimal hra = BigDecimal.ZERO;
        boolean found = false;
        for (ResolvedPayslip rp : resolved) {
            if (!ArrearsAdjustmentSupport.isFinalized(rp.run().getStatus())) {
                continue;
            }
            if (!ArrearsAdjustmentSupport.isBefore(rp.year(), rp.month(), pastYear, pastMonth)) {
                continue;
            }
            if (pastFy == null || !pastFy.equals(
                    PayrollRunComputeAssembler.financialYear(rp.year(), rp.month()))) {
                continue;
            }
            found = true;
            gross = gross.add(PayrollMapper.zeroIfNull(rp.payslip().getGross()));
            tds = tds.add(PayrollMapper.zeroIfNull(rp.payslip().getTds()));
            pt = pt.add(PayrollMapper.zeroIfNull(rp.payslip().getProfessionalTax()));
            basic = basic.add(PayrollMapper.zeroIfNull(rp.payslip().getBasic()));
            hra = hra.add(PayrollMapper.zeroIfNull(rp.payslip().getHra()));
        }
        if (!found) {
            return null;
        }
        return new YtdContext(gross, tds, remainingMonths(pastMonth), pt, basic, hra);
    }

    /** Apr=12 .. Mar=1, past month included (mirrors the assembler YTD rule). */
    private static int remainingMonths(int month) {
        int inFyIndex = month >= 4 ? month - 4 : month + 8;
        return Math.max(1, Math.min(12, 12 - inFyIndex));
    }

    boolean isCoveredRevision(String tenant, String sourcePayslipId, String payoutRunId,
                                      Map<String, Optional<PayrollRun>> runCache) {
        if (sourcePayslipId == null) {
            return false;
        }
        List<PayrollArrearsLine> existing =
                arrearsRepository.findByTenantIdAndSourcePayslipId(tenant, sourcePayslipId);
        if (existing == null) {
            return false;
        }
        for (PayrollArrearsLine line : existing) {
            if (line == null) {
                continue;
            }
            if (payoutRunId != null && payoutRunId.equals(line.getPayoutRunId())) {
                return true;
            }
            if (isClaimingRun(lookupRun(runCache, tenant, line.getPayoutRunId()))) {
                return true;
            }
        }
        return false;
    }

    private boolean isCoveredNewJoinee(String tenant, String employeeId, String payoutRunId,
                                       int year, int month, Map<String, Optional<PayrollRun>> runCache) {
        List<PayrollArrearsLine> existing =
                arrearsRepository.findByTenantIdAndEmployeeId(tenant, employeeId);
        if (existing == null) {
            return false;
        }
        for (PayrollArrearsLine line : existing) {
            if (line == null || !KIND_NEW_JOINEE.equals(line.getKind())) {
                continue;
            }
            if (line.getPeriodYear() == null || line.getPeriodYear() != year
                    || line.getPeriodMonth() == null || line.getPeriodMonth() != month) {
                continue;
            }
            if (payoutRunId != null && payoutRunId.equals(line.getPayoutRunId())) {
                return true;
            }
            if (isClaimingRun(lookupRun(runCache, tenant, line.getPayoutRunId()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A payout run claims its arrears lines unless it was CANCELLED or
     * REVERSED (both mean the money never settled / was unwound); an
     * unresolvable payout run is treated as claiming (conservative:
     * never double-pay on a lookup miss).
     */
    private static boolean isClaimingRun(PayrollRun payoutRun) {
        if (payoutRun == null) {
            return true;
        }
        return !CANCELLED.equals(payoutRun.getStatus()) && !REVERSED.equals(payoutRun.getStatus());
    }

    static SalaryStructure structureEffectiveAt(List<SalaryStructure> structures,
                                                String employeeId, LocalDate periodStart) {
        if (structures == null) {
            return null;
        }
        SalaryStructure best = null;
        for (SalaryStructure candidate : structures) {
            if (candidate == null || !employeeId.equals(candidate.getEmployeeId())
                    || candidate.getEffectiveFrom() == null
                    || candidate.getEffectiveFrom().isAfter(periodStart)) {
                continue;
            }
            if (best == null || candidate.getEffectiveFrom().isAfter(best.getEffectiveFrom())) {
                best = candidate;
            }
        }
        return best;
    }

    private static SalaryStructure earliestStructure(List<SalaryStructure> structures, String employeeId) {
        if (structures == null) {
            return null;
        }
        SalaryStructure best = null;
        for (SalaryStructure candidate : structures) {
            if (candidate == null || !employeeId.equals(candidate.getEmployeeId())
                    || candidate.getEffectiveFrom() == null) {
                continue;
            }
            if (best == null || candidate.getEffectiveFrom().isBefore(best.getEffectiveFrom())) {
                best = candidate;
            }
        }
        return best;
    }

    private static SalaryInput salaryOf(SalaryStructure structure) {
        return new SalaryInput(PayrollMapper.zeroIfNull(structure.getBasicMonthly()),
                PayrollMapper.zeroIfNull(structure.getHraMonthly()),
                PayrollMapper.zeroIfNull(structure.getOtherAllowancesMonthly()),
                PayrollMapper.zeroIfNull(structure.getVariablePayMonthly()));
    }

    private Boolean pfExemptOf(PayrollRunComputeAssembler.ComputeContext context, String employeeId) {
        if (context.payrollProfiles() == null) {
            return null;
        }
        var profile = context.payrollProfiles().get(employeeId);
        return profile == null ? null : profile.pfExempt();
    }

    /** Finalized entity -> computation 1:1 (employerContributions has no column: null = 0 downstream). */
    private static PayslipComputation toComputation(Payslip payslip) {
        return new PayslipComputation(
                payslip.getWorkingDays() == null ? 0 : payslip.getWorkingDays(),
                PayrollMapper.zeroIfNull(payslip.getPaidDays()),
                PayrollMapper.zeroIfNull(payslip.getLopDays()),
                PayrollMapper.zeroIfNull(payslip.getBasic()),
                PayrollMapper.zeroIfNull(payslip.getHra()),
                PayrollMapper.zeroIfNull(payslip.getAllowances()),
                PayrollMapper.zeroIfNull(payslip.getVariablePay()),
                PayrollMapper.zeroIfNull(payslip.getGross()),
                PayrollMapper.zeroIfNull(payslip.getPfEmployee()),
                PayrollMapper.zeroIfNull(payslip.getEsiEmployee()),
                PayrollMapper.zeroIfNull(payslip.getTds()),
                PayrollMapper.zeroIfNull(payslip.getProfessionalTax()),
                PayrollMapper.zeroIfNull(payslip.getLwf()),
                PayrollMapper.zeroIfNull(payslip.getLwfEmployer()),
                PayrollMapper.zeroIfNull(payslip.getOtherDeductions()),
                PayrollMapper.zeroIfNull(payslip.getTotalDeductions()),
                PayrollMapper.zeroIfNull(payslip.getNet()),
                PayrollMapper.zeroIfNull(payslip.getEmployerPf()),
                PayrollMapper.zeroIfNull(payslip.getEmployerEsi()),
                PayrollMapper.zeroIfNull(payslip.getPfWages()),
                PayrollMapper.zeroIfNull(payslip.getEpsWages()),
                PayrollMapper.zeroIfNull(payslip.getEsiWages()),
                PayrollMapper.zeroIfNull(payslip.getEdli()),
                PayrollMapper.zeroIfNull(payslip.getGratuityProvision()),
                PayrollMapper.zeroIfNull(payslip.getStatutoryBonus()),
                null);
    }

    /**
     * Core-field completeness guard: a payslip row missing money/day fields
     * (legacy partial rows) cannot be recomputed honestly -- null-as-zero
     * would fabricate a delta. Such candidates are skipped, never guessed.
     */
    static boolean isCompleteFinalized(Payslip payslip) {
        return payslip.getGross() != null && payslip.getBasic() != null
                && payslip.getPfEmployee() != null && payslip.getNet() != null
                && payslip.getPaidDays() != null && payslip.getWorkingDays() != null
                && payslip.getWorkingDays() > 0;
    }

    /** Snapshot JSON [{key,category,amount}] -> full-month lines (flags not persisted; see class notes). */
    private static List<PayrollComponentLine> parseSnapshot(String json, String employeeId,
                                                            int year, int month) {
        try {
            List<Map<String, Object>> rows = MAPPER.readValue(json,
                    new TypeReference<List<Map<String, Object>>>() { });
            List<PayrollComponentLine> lines = new ArrayList<>(rows.size());
            for (Map<String, Object> row : rows) {
                String key = row.get("key") == null ? "" : String.valueOf(row.get("key"));
                String category = row.get("category") == null ? "" : String.valueOf(row.get("category"));
                Object amount = row.get("amount");
                BigDecimal value = amount == null ? BigDecimal.ZERO
                        : amount instanceof BigDecimal number ? number
                        : new BigDecimal(amount.toString());
                lines.add(new PayrollComponentLine(key, category, value, false, false, false, false));
            }
            return lines;
        } catch (Exception ex) {
            throw PayrollMapper.invalid("The finalized payslip calculation snapshot for employee "
                    + employeeId + " (" + year + "-" + month + ") is not valid JSON; "
                    + "refusing to recompute arrears from corrupt history.");
        }
    }

    /** Engine-ACTUAL window count: every day except Sundays (assembleWorkingDays precedent). */
    private static int countWorkingDays(LocalDate from, LocalDate to) {
        int count = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (date.getDayOfWeek() != DayOfWeek.SUNDAY) {
                count++;
            }
        }
        return count;
    }
}
