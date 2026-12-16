package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of {@code loan.ts} (inventory P1 #23): loan/advance mathematics —
 * reducing-balance EMI, month-by-month amortisation, schedule totals,
 * strict-due-order recovery allocation, and the run statuses that lock
 * loan closure. Pure, deterministic, IO-free, as in TS.
 *
 * <p><b>Rounding (critical):</b> TS {@code roundMoney} rounds to paise at
 * EVERY row ({@code Math.round((n + EPSILON) * 100) / 100}) so the persisted
 * schedule sums exactly: the final installment absorbs rounding drift
 * (last-row principal = remaining balance), keeping
 * sum(principalPortion) === principal to the paisa. Delegates to
 * {@link ChapterVIACalculator#round2(BigDecimal)} (exact-decimal HALF_UP —
 * identical for the non-negative money handled here). Do NOT switch this
 * file to the engine's whole-rupee rounding.</p>
 *
 * <p><b>EMI precision:</b> TS uses double {@code Math.pow(1+r, n)}. This port
 * uses exact {@link BigDecimal#pow(int, MathContext)} with
 * {@link MathContext#DECIMAL128} (34 significant digits) and divides in
 * DECIMAL128, then paise-rounds — the mathematically exact value of the TS
 * formula, so oracle paise results (e.g. ₹1,00,000 @ 12% × 12 → 8,884.88)
 * are reproduced; only an exact half-paisa boundary could differ from the
 * double approximation, and none exists in the oracle tests.</p>
 *
 * <p>{@code null} inputs are the Java analogue of TS non-finite/absent and
 * follow the TS guards (0 / empty schedule), documented per method.
 * Persisted schedule/loan rows themselves are the service wave's concern.</p>
 */
public final class LoanCalculator {

    /**
     * TS {@code LOAN_LOCKING_RUN_STATUSES}: run statuses whose persisted
     * payslips may already carry a loan EMI deduction — a loan cannot be
     * closed/cancelled while one exists. DRAFT is included because nothing
     * forces a recalculation after the loan changes; PENDING_APPROVAL
     * cannot be recalculated at all.
     */
    public static final List<String> LOAN_LOCKING_RUN_STATUSES =
            List.of("DRAFT", "PENDING_APPROVAL", "APPROVED");

    private static final BigDecimal HALF_RUPEE = new BigDecimal("0.5");
    private static final BigDecimal RATE_DIVISOR = new BigDecimal("1200"); // 12 months × 100 percent

    private LoanCalculator() {
    }

    /** TS {@code roundMoney}: paise rounding (see class javadoc). */
    public static BigDecimal roundMoney(BigDecimal value) {
        return ChapterVIACalculator.round2(value);
    }

    /** Monthly rate r = annualRatePct / 12 / 100 (TS arithmetic, DECIMAL128). */
    private static BigDecimal monthlyRate(BigDecimal annualRatePct) {
        BigDecimal rate = annualRatePct == null ? BigDecimal.ZERO : annualRatePct;
        return rate.divide(RATE_DIVISOR, MathContext.DECIMAL128);
    }

    /**
     * TS {@code computeEmi(principal, annualRatePct, tenureMonths)}: standard
     * reducing-balance EMI P·r·(1+r)^n / ((1+r)^n − 1). Zero/non-positive rate
     * degrades to P/n. Returns 0 (scale 2) instead of NaN/Infinity for an
     * invalid input: TS returns 0 when {@code !(principal > 0) ||
     * !(tenureMonths >= 1)}, and when the computed EMI is non-finite; here
     * {@code null}/non-positive principal and tenure &lt; 1 map to that guard,
     * and a zero {@code (factor − 1)} denominator (the non-finite analogue)
     * also returns 0. A {@code null} rate is treated as 0% (Java guard —
     * TS would produce NaN and return the P/n value via the same
     * {@code !(r > 0)} branch only for a numeric 0).
     */
    public static BigDecimal computeEmi(BigDecimal principal, BigDecimal annualRatePct, int tenureMonths) {
        if (principal == null || principal.signum() <= 0 || tenureMonths < 1) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal r = monthlyRate(annualRatePct);
        if (r.signum() <= 0) {
            return roundMoney(principal.divide(BigDecimal.valueOf(tenureMonths), MathContext.DECIMAL128));
        }
        BigDecimal factor = BigDecimal.ONE.add(r).pow(tenureMonths, MathContext.DECIMAL128);
        BigDecimal denominator = factor.subtract(BigDecimal.ONE);
        if (denominator.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal emi = principal.multiply(r).multiply(factor)
                .divide(denominator, MathContext.DECIMAL128);
        return roundMoney(emi);
    }

    /**
     * TS {@code buildLoanSchedule(input)}: exactly {@code tenureMonths} rows —
     * interest accrues on the opening balance, the EMI pays it first, the
     * remainder reduces principal, and the final row clears whatever balance
     * is left (rounding drift included, so the loan always matures at tenure
     * end). {@code emiOverride} (when positive) fixes the EMI, but it must
     * exceed the first month's interest or no schedule is produced.
     * Returns an empty list for invalid input ({@code !(principal > 0)},
     * {@code tenureMonths < 1}, start month outside 1..12, computed/fixed EMI
     * ≤ 0, or a fixed EMI ≤ first month's interest), exactly as TS. A
     * {@code null} input yields an empty list (Java guard).
     */
    public static List<LoanScheduleRow> buildLoanSchedule(LoanScheduleInput input) {
        if (input == null) {
            return List.of();
        }
        BigDecimal principal = input.principal();
        int tenureMonths = input.tenureMonths();
        if (principal == null || principal.signum() <= 0 || tenureMonths < 1) {
            return List.of();
        }
        if (input.startMonth() < 1 || input.startMonth() > 12) {
            return List.of();
        }
        BigDecimal r = monthlyRate(input.annualRatePct());
        BigDecimal emiOverride = input.emiOverride();
        BigDecimal emi = emiOverride != null && emiOverride.signum() > 0
                ? roundMoney(emiOverride)
                : computeEmi(principal, input.annualRatePct(), tenureMonths);
        if (emi.signum() <= 0) {
            return List.of();
        }
        // A fixed EMI that cannot cover the first month's interest never repays.
        if (r.signum() > 0 && emi.compareTo(roundMoney(principal.multiply(r))) <= 0) {
            return List.of();
        }

        List<LoanScheduleRow> rows = new ArrayList<>(tenureMonths);
        BigDecimal balance = principal;
        for (int i = 0; i < tenureMonths; i++) {
            int monthIndex = input.startMonth() - 1 + i;
            int periodMonth = (monthIndex % 12) + 1;
            int periodYear = input.startYear() + monthIndex / 12;

            BigDecimal interest = roundMoney(balance.multiply(r));
            // Final row clears the remaining balance (rounding drift, or the
            // residual of a fixed EMI override) — TS assigns the raw balance
            // here without roundMoney (balance is already roundMoney'd after
            // the first iteration; only a 1-month schedule can carry a
            // >2-decimal principal into this branch).
            boolean isLast = i == tenureMonths - 1;
            BigDecimal principalPortion = isLast
                    ? balance
                    : roundMoney(balance.min(emi.subtract(interest)));
            BigDecimal amount = roundMoney(principalPortion.add(interest));
            balance = roundMoney(balance.subtract(principalPortion));
            rows.add(new LoanScheduleRow(periodMonth, periodYear, principalPortion, interest, amount));
        }
        return List.copyOf(rows);
    }

    /**
     * TS {@code scheduleTotals(rows)}: running paise-rounded sums of the
     * three schedule columns. A {@code null}/empty list totals zero; null
     * rows/fields count as 0 (Java guards — TS would throw on a missing row).
     */
    public static ScheduleTotals scheduleTotals(List<LoanScheduleRow> rows) {
        BigDecimal principal = BigDecimal.ZERO.setScale(2);
        BigDecimal interest = BigDecimal.ZERO.setScale(2);
        BigDecimal amount = BigDecimal.ZERO.setScale(2);
        if (rows != null) {
            for (LoanScheduleRow row : rows) {
                if (row == null) {
                    continue;
                }
                principal = roundMoney(principal.add(PayrollEngineShared.orZero(row.principalPortion())));
                interest = roundMoney(interest.add(PayrollEngineShared.orZero(row.interestPortion())));
                amount = roundMoney(amount.add(PayrollEngineShared.orZero(row.amount())));
            }
        }
        return new ScheduleTotals(principal, interest, amount);
    }

    /**
     * TS {@code allocateLoanRecovery(amounts, budgetIn)}: allocates a
     * payslip's loan-deduction budget STRICTLY in due order (callers supply
     * installments oldest-first) — allocation stops at the first installment
     * the remaining budget cannot cover, and later installments are not
     * recovered ahead of it even if a smaller one would fit. The payslip is
     * stored in whole rupees while installments carry paise, so a ₹0.50
     * tolerance (the most whole-rupee rounding can hide) is applied before
     * stopping: recovery proceeds while {@code budget + 0.5 >= amount}.
     * Amounts/budget are non-neg-clamped and paise-rounded exactly as TS
     * ({@code null} elements/budget clamp to 0 — the Java analogue of TS
     * non-finite, which recovers a NaN amount at zero cost). A {@code null}
     * amounts list yields no recoveries and the (rounded, clamped) budget as
     * remaining (Java guard).
     */
    public static LoanRecoveryAllocation allocateLoanRecovery(List<BigDecimal> amounts, BigDecimal budgetIn) {
        BigDecimal budget = roundMoney(PayrollEngineShared.maxZero(budgetIn));
        List<Integer> recoveredIndices = new ArrayList<>();
        if (amounts != null) {
            for (int index = 0; index < amounts.size(); index++) {
                BigDecimal amount = roundMoney(PayrollEngineShared.maxZero(amounts.get(index)));
                if (budget.add(HALF_RUPEE).compareTo(amount) < 0) {
                    break;
                }
                budget = roundMoney(PayrollEngineShared.maxZero(budget.subtract(amount)));
                recoveredIndices.add(index);
            }
        }
        return new LoanRecoveryAllocation(recoveredIndices, budget);
    }
}
