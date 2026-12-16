package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.ArrearsCalculator;
import com.workzenhr.modules.payroll.calculators.ArrearsInput;
import com.workzenhr.modules.payroll.calculators.ArrearsPeriodInput;
import com.workzenhr.modules.payroll.calculators.ArrearsResult;
import com.workzenhr.modules.payroll.calculators.PayrollProcessingConfig;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Arrears (retro-pay) facade for the payout-run compute (Wave W4 wiring of
 * the pure {@link ArrearsCalculator}): keeps the public/package API --
 * enrollment ({@link #computeArrears}), the signed fold
 * ({@link #applyArrears}), persistence ({@link #persistArrearsLines}),
 * payout-run cleanup/badges ({@link #deleteLinesForRun},
 * {@link #employeeIdsWithArrears}) and the per-source deferral API -- and
 * delegates the mechanics to package-private collaborators:
 * <ul>
 *   <li>{@link ArrearsEnrollmentSupport}: past-payslip resolution, revision
 *       and new-joinee enrollment, past-period config/YTD reconstruction and
 *       the past-FY FBP proof caps (its Javadoc carries the Zoho-model
 *       enrollment semantics);</li>
 *   <li>{@link ArrearsAdjustmentSupport}: payout-month TDS transform, the
 *       signed adjustment fold, result merge and the persistence row/JSON
 *       builders (its Javadoc carries the TDS-mode and approximation
 *       notes);</li>
 *   <li>{@link ArrearsDeferralSupport}: the V27 per-source deferral store
 *       and the active-deferral gate.</li>
 * </ul>
 *
 * <p>Non-transactional like {@link PayrollRunComputeAssembler}: every method
 * runs inside the facade's {@code @Transactional} create/recalculate, so
 * payslip save, arrears-line saves and run totals commit or roll back
 * together, and a negative-net refusal leaves no half-paid arrears behind.</p>
 *
 * <p><b>Double-pay handling (mirrors the loan-recovery precedent):</b>
 * recalculate deletes this run's arrears lines before recomputing (facade
 * calls {@link #deleteLinesForRun} next to loan revert), then enrollment
 * re-derives the same deltas exactly once -- {@code payout_run_id} is
 * stable across recalculate while payslip ids are recreated, and source
 * payslip ids belong to past runs. Reverse deletes the run's lines the
 * same way, so a corrected re-pay can enroll again; LOCKED runs are
 * terminal (lines immutable, reverse refused by the facade). Cancelled
 * payout runs keep their lines as audit but do not block re-enrollment.
 * The V17 partial unique indexes backstop concurrent writers. When the
 * arrears repository is null (legacy unit-test constructors), every method
 * is a no-op and compute behaves exactly as before this slice.</p>
 */
@Component
public class PayrollArrearsAssembler {

    static final String STATUTORY_KEY = "__STATUTORY__";
    static final String STATUTORY_CATEGORY = "STATUTORY";

    private final PayrollArrearsLineRepository arrearsRepository;
    private final ArrearsEnrollmentSupport enrollment;
    private final ArrearsAdjustmentSupport adjustment;
    private final ArrearsDeferralSupport deferral;

    /** Legacy constructor (unit tests / pre-S5 wiring): no deferral store, no FBP sources. */
    public PayrollArrearsAssembler(PayrollRunComputeAssembler assembler,
                                   PayslipRepository payslipRepository,
                                   PayrollRunRepository runRepository,
                                   PayrollRuleRepository ruleRepository,
                                   PayrollArrearsLineRepository arrearsRepository,
                                   AttendanceLopPort attendanceLopPort) {
        this(assembler, payslipRepository, runRepository, ruleRepository, arrearsRepository,
                attendanceLopPort, (DeferralStore) null, null, null, null, null, null);
    }

    /**
     * Pre-U1 production constructor kept delegating (deferral store backed
     * by {@link JdbcTemplate}, V27 table; FBP sources null). Spring wiring
     * uses the {@code @Autowired} constructor below.
     */
    public PayrollArrearsAssembler(PayrollRunComputeAssembler assembler,
                                   PayslipRepository payslipRepository,
                                   PayrollRunRepository runRepository,
                                   PayrollRuleRepository ruleRepository,
                                   PayrollArrearsLineRepository arrearsRepository,
                                   AttendanceLopPort attendanceLopPort,
                                   JdbcTemplate jdbcTemplate) {
        this(assembler, payslipRepository, runRepository, ruleRepository, arrearsRepository,
                attendanceLopPort,
                jdbcTemplate == null ? null : new ArrearsDeferralSupport.JdbcDeferralStore(jdbcTemplate),
                null, null, null, null, null);
    }

    /** Production constructor (Wave U1): JDBC deferral store + past-FY FBP sources. */
    @Autowired
    public PayrollArrearsAssembler(PayrollRunComputeAssembler assembler,
                                   PayslipRepository payslipRepository,
                                   PayrollRunRepository runRepository,
                                   PayrollRuleRepository ruleRepository,
                                   PayrollArrearsLineRepository arrearsRepository,
                                   AttendanceLopPort attendanceLopPort,
                                   JdbcTemplate jdbcTemplate,
                                   EmployeeFbpAllocationRepository fbpAllocationRepository,
                                   FbpPlanRepository fbpPlanRepository,
                                   FbpPlanComponentRepository fbpPlanComponentRepository,
                                   SalaryComponentRepository salaryComponentRepository,
                                   EmployeeFbpProofRepository fbpProofRepository) {
        this(assembler, payslipRepository, runRepository, ruleRepository, arrearsRepository,
                attendanceLopPort,
                jdbcTemplate == null ? null : new ArrearsDeferralSupport.JdbcDeferralStore(jdbcTemplate),
                fbpAllocationRepository, fbpPlanRepository, fbpPlanComponentRepository,
                salaryComponentRepository, fbpProofRepository);
    }

    /** Store-injecting constructor (tests supply an in-memory store). */
    PayrollArrearsAssembler(PayrollRunComputeAssembler assembler,
                            PayslipRepository payslipRepository,
                            PayrollRunRepository runRepository,
                            PayrollRuleRepository ruleRepository,
                            PayrollArrearsLineRepository arrearsRepository,
                            AttendanceLopPort attendanceLopPort,
                            DeferralStore deferralStore) {
        this(assembler, payslipRepository, runRepository, ruleRepository, arrearsRepository,
                attendanceLopPort, deferralStore, null, null, null, null, null);
    }

    /** Full wiring (tests supply the FBP repository mocks; any source may be null). */
    PayrollArrearsAssembler(PayrollRunComputeAssembler assembler,
                            PayslipRepository payslipRepository,
                            PayrollRunRepository runRepository,
                            PayrollRuleRepository ruleRepository,
                            PayrollArrearsLineRepository arrearsRepository,
                            AttendanceLopPort attendanceLopPort,
                            DeferralStore deferralStore,
                            EmployeeFbpAllocationRepository fbpAllocationRepository,
                            FbpPlanRepository fbpPlanRepository,
                            FbpPlanComponentRepository fbpPlanComponentRepository,
                            SalaryComponentRepository salaryComponentRepository,
                            EmployeeFbpProofRepository fbpProofRepository) {
        this.arrearsRepository = arrearsRepository;
        this.enrollment = new ArrearsEnrollmentSupport(assembler, payslipRepository,
                runRepository, ruleRepository, arrearsRepository, attendanceLopPort,
                fbpAllocationRepository, fbpPlanRepository, fbpPlanComponentRepository,
                salaryComponentRepository, fbpProofRepository);
        this.adjustment = new ArrearsAdjustmentSupport(assembler);
        this.deferral = new ArrearsDeferralSupport(deferralStore, payslipRepository);
    }

    /**
     * Calculator outcome plus, per period, where it came from (for persistence).
     * {@code arrearsTdsMode} is the applied pack mode ({@code PAST_PERIOD}
     * default; null normalizes to it) and {@code payoutTdsDelta} the total
     * payout-month TDS delta already folded into {@code result} in
     * {@code PAYOUT_MONTH} mode (zero in {@code PAST_PERIOD} mode, where
     * {@code result} is the calculator's untouched output).
     */
    record ComputedArrears(ArrearsResult result, Map<String, SourceRef> sourcesByPeriod,
                           String arrearsTdsMode, BigDecimal payoutTdsDelta) {

        ComputedArrears {
            arrearsTdsMode = arrearsTdsMode == null || arrearsTdsMode.isBlank()
                    ? PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD : arrearsTdsMode;
            payoutTdsDelta = payoutTdsDelta == null ? BigDecimal.ZERO : payoutTdsDelta;
        }

        /** Pre-T5 two-component shape (past-period behaviour). */
        ComputedArrears(ArrearsResult result, Map<String, SourceRef> sourcesByPeriod) {
            this(result, sourcesByPeriod, PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, BigDecimal.ZERO);
        }
    }

    /** Audit pointers for one period line: past payslip (null for new-joinee) + governing structure. */
    record SourceRef(String sourcePayslipId, String revisedStructureId) {
    }

    /**
     * Enrolls revision + new-joinee periods for one employee and runs the
     * pure calculator. Returns an empty result (never null) when arrears are
     * disabled or nothing is owed; the facade folds the result in via
     * {@link #applyArrears} and persists via {@link #persistArrearsLines}.
     */
    ComputedArrears computeArrears(String tenant, PayrollRun payoutRun,
                                   PayrollRunComputeAssembler.ComputeContext context,
                                   String employeeId) {
        ArrearsResult empty = ArrearsResult.empty(employeeId,
                payoutRun == null ? null : payoutRun.getPeriodYear(),
                payoutRun == null ? null : payoutRun.getPeriodMonth());
        // Wave BM/T5: the pack's arrears TDS mode is validated loudly (400) at
        // compute time -- mirroring the lopDivisorMode refusal in
        // resolveWorkingDays -- before any arrears-disabled shortcut, so an
        // unknown mode never silently computes as PAST_PERIOD. The funnel
        // (normalizedConfig) lives in the non-owned compute assembler, so the
        // refusal sits here, the first arrears-aware step of the compute.
        String arrearsTdsMode = arrearsTdsModeOf(context == null ? null : context.config());
        if (arrearsRepository == null || payoutRun == null || context == null
                || payoutRun.getPeriodYear() == null || payoutRun.getPeriodMonth() == null) {
            return new ComputedArrears(empty, Map.of(), arrearsTdsMode, BigDecimal.ZERO);
        }
        Map<String, Optional<PayrollRun>> runCache = new HashMap<>();
        List<ArrearsEnrollmentSupport.ResolvedPayslip> resolved =
                enrollment.resolveEmployeePayslips(tenant, employeeId, runCache);
        Map<String, PayrollRuleConfig> configCache = new HashMap<>();
        Map<String, SourceRef> sources = new LinkedHashMap<>();
        Map<String, ArrearsEnrollmentSupport.ResolvedPayslip> byPeriod = new HashMap<>();
        for (ArrearsEnrollmentSupport.ResolvedPayslip rp : resolved) {
            byPeriod.putIfAbsent(ArrearsAdjustmentSupport.periodKey(rp.year(), rp.month()), rp);
        }

        List<ArrearsPeriodInput> periods = new ArrayList<>();
        for (ArrearsEnrollmentSupport.ResolvedPayslip rp : resolved) {
            if (payoutRun.getId() != null && payoutRun.getId().equals(rp.run().getId())) {
                continue;
            }
            if (!ArrearsAdjustmentSupport.isFinalized(rp.run().getStatus())) {
                continue;
            }
            // S5 cross-FY lookback: ANY earlier FY qualifies (the W4
            // same-FY guard is gone). The covered-check below, the
            // complete-snapshot guard and past-period config/YTD
            // reconstruction keep the delta honest across FY boundaries.
            if (!ArrearsAdjustmentSupport.isBefore(rp.year(), rp.month(),
                    payoutRun.getPeriodYear(), payoutRun.getPeriodMonth())) {
                continue;
            }
            if (!ArrearsEnrollmentSupport.isCompleteFinalized(rp.payslip())) {
                continue;
            }
            if (enrollment.isCoveredRevision(tenant, rp.payslip().getId(), payoutRun.getId(), runCache)) {
                continue;
            }
            if (deferral.isDeferred(tenant, rp.payslip().getId(),
                    payoutRun.getPeriodYear(), payoutRun.getPeriodMonth())) {
                continue;
            }
            LocalDate pastStart = LocalDate.of(rp.year(), rp.month(), 1);
            SalaryStructure revised =
                    ArrearsEnrollmentSupport.structureEffectiveAt(context.structures(), employeeId, pastStart);
            if (revised == null) {
                continue;
            }
            ArrearsPeriodInput period = enrollment.buildRevisionPeriod(
                    tenant, context, employeeId, rp, revised, resolved, configCache);
            if (period == null) {
                continue;
            }
            periods.add(period);
            sources.put(ArrearsAdjustmentSupport.periodKey(rp.year(), rp.month(), "REVISION"),
                    new SourceRef(rp.payslip().getId(), revised.getId()));
        }

        List<ArrearsResult> parts = new ArrayList<>();
        if (!periods.isEmpty()) {
            try {
                parts.add(ArrearsCalculator.compute(new ArrearsInput(employeeId,
                        payoutRun.getPeriodYear(), payoutRun.getPeriodMonth(), periods)));
            } catch (IllegalArgumentException ex) {
                throw PayrollMapper.invalid("Arrears recomputation failed for employee "
                        + employeeId + ": " + ex.getMessage());
            }
        }
        enrollment.enrollNewJoinee(tenant, payoutRun, context, employeeId, resolved, byPeriod,
                runCache, configCache, parts, sources);

        ArrearsResult merged = empty;
        for (ArrearsResult part : parts) {
            merged = ArrearsAdjustmentSupport.merge(merged, part);
        }
        // Wave BM/T5 payout-month TDS: PAST_PERIOD returns the calculator
        // result untouched (byte-identical W4 behaviour); PAYOUT_MONTH swaps
        // each period's past TDS delta for its sequential payout-month
        // allocation (see payoutMonthTransform) so applyArrears folds
        // baseNet + deltaNetBeforeTds - payoutTdsDelta with no facade change.
        // The rebuild is skipped only when every applied line has zero gross
        // AND zero past-TDS delta -- then every sequential allocation is
        // provably zero and the transform is the identity.
        BigDecimal payoutTdsDelta = BigDecimal.ZERO;
        if (PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH.equals(arrearsTdsMode)
                && merged.lines().stream().anyMatch(line -> line.applied()
                        && (PayrollMapper.zeroIfNull(line.deltaGross()).signum() != 0
                                || PayrollMapper.zeroIfNull(line.deltaTds()).signum() != 0))) {
            ArrearsAdjustmentSupport.PayoutTdsOutcome outcome =
                    adjustment.payoutMonthTransform(tenant, payoutRun, context, employeeId, merged);
            merged = outcome.result();
            payoutTdsDelta = outcome.payoutTdsDelta();
        }
        return new ComputedArrears(merged, Map.copyOf(sources), arrearsTdsMode, payoutTdsDelta);
    }

    /**
     * Canonical arrears TDS mode for a normalized config: absent/blank reads
     * {@code PAST_PERIOD} (the normalize default already back-fills it);
     * anything else unknown is a loud 400 -- never silently PAST_PERIOD.
     */
    static String arrearsTdsModeOf(PayrollRuleConfig config) {
        String raw = config == null || config.processing() == null
                ? null : config.processing().arrearsTdsMode();
        if (raw == null || raw.isBlank()) {
            return PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD;
        }
        String mode = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (!PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD.equals(mode)
                && !PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH.equals(mode)) {
            throw PayrollMapper.invalid("Unknown arrearsTdsMode '" + raw
                    + "' in the published payroll rule; use PAST_PERIOD or PAYOUT_MONTH.");
        }
        return mode;
    }

    /**
     * Folds the signed arrears deltas into a freshly computed payout
     * payslip (mode-agnostic; the fold itself is in
     * {@link ArrearsAdjustmentSupport#applyArrears}).
     */
    PayslipComputation applyArrears(PayslipComputation base, ArrearsResult arrears) {
        return adjustment.applyArrears(base, arrears);
    }

    /**
     * Persists one employee's arrears detail for the payout run: a row per
     * non-zero component delta plus the single {@code __STATUTORY__} row per
     * period that carried money. Skipped (zero) periods persist nothing.
     * Called by the facade inside its transaction, after the payslip save.
     */
    void persistArrearsLines(String tenant, String payoutRunId, String employeeId,
                             ComputedArrears computed) {
        if (arrearsRepository == null || computed == null || computed.result() == null) {
            return;
        }
        for (ArrearsResult.PeriodLine line : computed.result().lines()) {
            if (!line.applied()) {
                continue;
            }
            SourceRef ref = computed.sourcesByPeriod() == null ? null
                    : computed.sourcesByPeriod().get(ArrearsAdjustmentSupport.periodKey(
                            line.periodYear(), line.periodMonth(),
                            line.kind() == null ? "REVISION" : line.kind().name()));
            boolean componentSaved = false;
            for (ArrearsResult.ComponentDelta delta : line.componentDeltas()) {
                if (PayrollMapper.zeroIfNull(delta.deltaAmount()).signum() == 0) {
                    continue;
                }
                PayrollArrearsLine row = ArrearsAdjustmentSupport.baseRow(tenant, payoutRunId,
                        employeeId, ref, line, delta.key(), delta.category());
                row.setFinalizedAmount(PayrollMapper.zeroIfNull(delta.finalizedAmount()));
                row.setRevisedAmount(PayrollMapper.zeroIfNull(delta.revisedAmount()));
                row.setDeltaAmount(PayrollMapper.zeroIfNull(delta.deltaAmount()));
                arrearsRepository.save(row);
                componentSaved = true;
            }
            boolean statutorySaved = componentSaved || ArrearsAdjustmentSupport.hasStatutoryDelta(line);
            if (statutorySaved) {
                PayrollArrearsLine row = ArrearsAdjustmentSupport.baseRow(tenant, payoutRunId,
                        employeeId, ref, line, STATUTORY_KEY, STATUTORY_CATEGORY);
                row.setFinalizedAmount(line.finalizedPayslip() == null ? BigDecimal.ZERO
                        : PayrollMapper.zeroIfNull(line.finalizedPayslip().net()));
                row.setRevisedAmount(line.revisedPayslip() == null ? BigDecimal.ZERO
                        : PayrollMapper.zeroIfNull(line.revisedPayslip().net()));
                row.setDeltaAmount(PayrollMapper.zeroIfNull(line.deltaNet()));
                row.setStatutoryDeltasJson(ArrearsAdjustmentSupport.statutoryJson(line, computed));
                arrearsRepository.save(row);
            }
            // S5: a deferred source that has now actually enrolled (lines
            // persisted in this transaction) has its deferral consumed --
            // deleted here, same tx as the saves, so a rollback (e.g. the
            // facade's negative-net gate never reaches persist) or a later
            // reverse (lines deleted, source re-enrollable) both leave the
            // correct state. Zero-delta periods persist nothing above and
            // are deliberately NOT consumed.
            if (statutorySaved && ref != null
                    && ref.sourcePayslipId() != null
                    && (line.kind() == null || "REVISION".equals(line.kind().name()))) {
                deferral.consumeDeferral(tenant, ref.sourcePayslipId());
            }
        }
    }

    /**
     * Deletes one payout run's arrears lines (recalculate / reverse, the
     * loan-recovery revert precedent): enrollment then re-derives the same
     * source payslips exactly once under the stable payout_run_id.
     */
    void deleteLinesForRun(String tenant, String payoutRunId) {
        if (arrearsRepository == null || payoutRunId == null) {
            return;
        }
        List<PayrollArrearsLine> lines = arrearsRepository.findByTenantIdAndPayoutRunId(tenant, payoutRunId);
        if (lines == null || lines.isEmpty()) {
            return;
        }
        arrearsRepository.deleteAllInBatch(lines);
    }

    /**
     * Batch presence for payslip-list arrears badges (run-detail read path,
     * Wave BL): employee ids holding any arrears line on this payout run.
     * One finder call; empty when arrears are disabled (null repository).
     */
    Set<String> employeeIdsWithArrears(String tenant, String payoutRunId) {
        if (arrearsRepository == null || payoutRunId == null) {
            return Set.of();
        }
        List<PayrollArrearsLine> lines = arrearsRepository.findByTenantIdAndPayoutRunId(tenant, payoutRunId);
        if (lines == null || lines.isEmpty()) {
            return Set.of();
        }
        Set<String> ids = new HashSet<>();
        for (PayrollArrearsLine line : lines) {
            if (line.getEmployeeId() != null) {
                ids.add(line.getEmployeeId());
            }
        }
        return ids;
    }

    // ------------------------------------------------------------------
    // Per-source deferral API (S5; controller: ArrearsDeferralController)
    // ------------------------------------------------------------------

    /** One deferral row (V27 {@code payroll_arrears_deferral}) as the API sees it. */
    public record ArrearsDeferral(String id, String tenantId, String sourcePayslipId,
                                  Integer deferredUntilYear, Integer deferredUntilMonth,
                                  String reason, String createdBy,
                                  LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    /**
     * Postpones one source payslip's arrears until the given payout period
     * (inclusive-eligible). UPSERT semantics and tenant-scoped 404s are
     * documented on {@link ArrearsDeferralSupport#deferSource}.
     */
    @Transactional
    public ArrearsDeferral deferSource(String tenantId, String actorEmail, String sourcePayslipId,
                                       Integer deferredUntilYear, Integer deferredUntilMonth,
                                       String reason) {
        return deferral.deferSource(tenantId, actorEmail, sourcePayslipId,
                deferredUntilYear, deferredUntilMonth, reason);
    }

    /**
     * Lists deferrals for the tenant, optionally narrowed to one source
     * payslip (null/blank = every active deferral in the tenant).
     */
    @Transactional(readOnly = true)
    public List<ArrearsDeferral> listDeferral(String tenantId, String sourcePayslipId) {
        return deferral.listDeferral(tenantId, sourcePayslipId);
    }

    /**
     * Reverts (deletes) one deferral by row id, re-enabling enrollment of
     * its source at the next payout immediately. Unknown/foreign id = 404.
     */
    @Transactional
    public ArrearsDeferral deleteDeferral(String tenantId, String deferralId) {
        return deferral.deleteDeferral(tenantId, deferralId);
    }

    /** Deferral persistence port (production: JDBC against V27; tests: in-memory). */
    interface DeferralStore {
        Optional<ArrearsDeferral> findBySource(String tenant, String sourcePayslipId);

        List<ArrearsDeferral> findByTenant(String tenant, String sourcePayslipIdOrNull);

        ArrearsDeferral upsert(String tenant, String sourcePayslipId, int year, int month,
                               String reason, String createdBy);

        Optional<ArrearsDeferral> deleteById(String tenant, String id);

        boolean deleteBySource(String tenant, String sourcePayslipId);
    }
}
