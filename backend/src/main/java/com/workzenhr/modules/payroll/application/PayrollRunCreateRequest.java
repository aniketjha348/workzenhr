package com.workzenhr.modules.payroll.application;

import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Create-run request. {@code employeeLopDays} is the optional per-employee
 * loss-of-pay day count for this period (Zoho pay-run LOP input; fractional
 * since Wave AD, e.g. 2.5 for two absences plus a half day): employees
 * absent from the map get zero LOP and, when the attendance feed has data,
 * the feed fills them in (a manual entry always replaces the feed value,
 * never adds to it).
 *
 * <p>Wave R1: {@code runType} (REGULAR/OFF_CYCLE/BONUS/FINAL_SETTLEMENT,
 * null/blank = REGULAR) and {@code payGroupId} (null = whole-tenant run)
 * are additive; every pre-R1 caller omitting them gets exactly the old
 * behaviour. The canonical record constructor (Jackson) accepts all seven
 * components; the 3-/4-/6-arg constructors are source-compatible
 * delegations with {@code manualSettlementLines = null}.</p>
 *
 * <p>Wave T2: {@code manualSettlementLines} is the optional additive bulk
 * HR-supplied settlement lines, FINAL_SETTLEMENT runs only (see
 * {@link ManualSettlementLine}). Null/empty = no manual lines (the exact
 * pre-T2 behaviour: fact lines verbatim, zero manual lines carrying their
 * unavailable reasons). Lines live only in the payslip snapshot
 * ({@code "manualLines"}) — there is intentionally no persistence table:
 * recalculate replays them from the previous payslip snapshots.</p>
 */
public record PayrollRunCreateRequest(Integer month, Integer year, Boolean allowNegativeNet,
                                      Map<String, BigDecimal> employeeLopDays,
                                      String runType, String payGroupId,
                                      List<ManualSettlementLine> manualSettlementLines) {

    public PayrollRunCreateRequest(Integer month, Integer year, Boolean allowNegativeNet) {
        this(month, year, allowNegativeNet, null, null, null, null);
    }

    public PayrollRunCreateRequest(Integer month, Integer year, Boolean allowNegativeNet,
                                   Map<String, BigDecimal> employeeLopDays) {
        this(month, year, allowNegativeNet, employeeLopDays, null, null, null);
    }

    public PayrollRunCreateRequest(Integer month, Integer year, Boolean allowNegativeNet,
                                   Map<String, BigDecimal> employeeLopDays,
                                   String runType, String payGroupId) {
        this(month, year, allowNegativeNet, employeeLopDays, runType, payGroupId, null);
    }

    /**
     * One employee's HR-supplied bulk settlement amounts (Wave T2). Every
     * amount is optional: null = not supplied (the lifecycle fact value
     * stands); a supplied (non-null) amount must be {@code >= 0} and
     * overrides the fact's zero placeholder for that line. Field names
     * mirror the lifecycle settle DTO's manual lines
     * ({@code noticePayAmount} etc. there, {@code noticePay} here).
     *
     * <p>Merge semantics (facade {@code computeSettlementRun}; see its
     * notes for the full contract): {@code noticePay}, {@code gratuity},
     * {@code otherCredits} and {@code statutoryDeductions} override the
     * fact value when supplied; {@code reimbursement} folds additively
     * into other credits and {@code advances} additively into recoveries
     * (the fact record has no slots for them); {@code recoveries} adds to
     * the fact recoveries, which already carry the LOP-amount fold, so
     * supplying recoveries never silently drops the LOP deduction.
     * Supplied lines clear the matching {@code unavailableReasons} entries
     * and are recorded verbatim in the payslip snapshot under
     * {@code "manualLines"}.</p>
     */
    public record ManualSettlementLine(
            String employeeId,
            @DecimalMin("0") BigDecimal noticePay,
            @DecimalMin("0") BigDecimal gratuity,
            @DecimalMin("0") BigDecimal reimbursement,
            @DecimalMin("0") BigDecimal advances,
            @DecimalMin("0") BigDecimal otherCredits,
            @DecimalMin("0") BigDecimal recoveries,
            @DecimalMin("0") BigDecimal statutoryDeductions) {
    }
}
