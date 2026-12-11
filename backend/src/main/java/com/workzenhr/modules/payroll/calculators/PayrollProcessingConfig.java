package com.workzenhr.modules.payroll.calculators;

/**
 * Wave AC processing section of {@link PayrollRuleConfig}: how a month's
 * salary is divisor-prorated when there are LOP (loss-of-pay) days, and (Wave
 * BM/T5) how arrears TDS is taken in the payout month.
 *
 * <ul>
 *   <li>{@code ACTUAL} (default, TS parity): divisor = the month's actual
 *       working days on the run; a full month pays in full and LOP days
 *       deduct {@code salary * lopDays / workingDays}.</li>
 *   <li>{@code FIXED_26} / {@code FIXED_30}: the divisor is fixed at
 *       {@code lopDivisorDays} (26 or 30) regardless of the calendar month;
 *       a full month still pays in full (paid days = divisor) and each LOP
 *       day deducts {@code salary / divisor}.</li>
 *   <li>{@code arrearsTdsMode = PAST_PERIOD} (default): arrears folded into
 *       the payout payslip carry the past-period TDS recompute delta
 *       ({@code ArrearsResult.deltaNet}, Wave W4 behaviour, unchanged).</li>
 *   <li>{@code arrearsTdsMode = PAYOUT_MONTH}: the arrears adjustment uses
 *       {@code deltaNetBeforeTds} and the arrears gross is instead taxed in
 *       the payout month (the payout input is re-run through the engine
 *       with the arrears gross added; see the arrears assembler).</li>
 * </ul>
 *
 * <p>Stored in the tenant-published rule JSON under
 * {@code processing.lopDivisorMode} / {@code processing.lopDivisorDays} /
 * {@code processing.arrearsTdsMode}; unknown modes are rejected loudly at
 * compute time (service 400), never silently treated as the default.</p>
 */
public record PayrollProcessingConfig(String lopDivisorMode, Integer lopDivisorDays, String arrearsTdsMode) {

    /** Arrears TDS = past-period recompute delta (Wave W4 default). */
    public static final String ARREARS_TDS_PAST_PERIOD = "PAST_PERIOD";

    /** Arrears TDS = payout-month annualisation on the arrears gross. */
    public static final String ARREARS_TDS_PAYOUT_MONTH = "PAYOUT_MONTH";

    /** Overlay this (possibly partial) section on {@code defaults}: non-null fields win. */
    public PayrollProcessingConfig overlayOn(PayrollProcessingConfig defaults) {
        if (defaults == null) {
            return this;
        }
        return new PayrollProcessingConfig(
                lopDivisorMode != null ? lopDivisorMode : defaults.lopDivisorMode(),
                lopDivisorDays != null ? lopDivisorDays : defaults.lopDivisorDays(),
                arrearsTdsMode != null ? arrearsTdsMode : defaults.arrearsTdsMode());
    }
}
