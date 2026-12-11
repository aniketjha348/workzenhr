package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.util.List;

/**
 * Lifecycle-owned full-and-final (F&amp;F) facts for a bulk
 * {@code FINAL_SETTLEMENT} payroll run: every amount is computed
 * lifecycle-side (the payroll module never re-derives settlement math and
 * never imports the lifecycle module). The adapter lives in the lifecycle
 * module's infrastructure package and mirrors the exit preview salary-base
 * source exactly (payroll salary structure via {@link ExitPayrollPort},
 * employee monthly-salary fallback, attendance LOP, leave encashment):
 * lines it cannot honestly compute are explicit {@code ZERO} with a named
 * entry in {@link ExitSettlementFact#unavailableReasons()} — never a
 * fabricated number.
 *
 * <p><b>Identity the implementor must preserve:</b> for every fact,
 * {@code (earnedTillLwd + leaveEncashment + noticePay + gratuity +
 * otherCredits) − (recoveries + statutoryDeductions) == netPayable}.
 * The payroll facade builds the settlement payslip from exactly that
 * identity (gross and deductions as above, both deduction kinds landing in
 * the payslip's {@code otherDeductions} bucket, net taken from
 * {@link ExitSettlementFact#netPayable()}). The current adapter reaches the
 * identity by folding the LOP deduction amount
 * ({@code lopDays × salaryBase ÷ days-in-LWD-month}, already inside the
 * preview net payable) into {@code recoveries}; {@code reimbursement} and
 * {@code advances} are zero in the bulk preview path (named in
 * {@code unavailableReasons}), so no other fold is needed.
 */
public interface ExitSettlementFactPort {

    /**
     * Settlement facts for exits whose last working date falls in
     * {@code (year, month)}; one fact per employee. Never null (empty when
     * nobody exits in the period).
     */
    List<ExitSettlementFact> listFacts(String tenantId, int year, int month);

    /**
     * One employee's bulk-settlement amounts (INR; scale-0 whole rupees, as
     * produced by the lifecycle settlement math). {@code lwd} is the ISO
     * {@code YYYY-MM-DD} last working date string; {@code unavailableReasons}
     * joins {@code "field: reason"} entries with {@code "; "} (null when
     * every line was computable). Null amounts passed to the constructor
     * read as {@code ZERO} — the honest "unavailable" amount, always paired
     * with a reason by the adapter.
     */
    record ExitSettlementFact(
            String employeeId,
            String employeeCode,
            String lwd,
            BigDecimal earnedTillLwd,
            BigDecimal leaveEncashment,
            BigDecimal noticePay,
            BigDecimal gratuity,
            BigDecimal lopDays,
            BigDecimal otherCredits,
            BigDecimal recoveries,
            BigDecimal statutoryDeductions,
            BigDecimal netPayable,
            String unavailableReasons) {

        public ExitSettlementFact {
            earnedTillLwd = earnedTillLwd == null ? BigDecimal.ZERO : earnedTillLwd;
            leaveEncashment = leaveEncashment == null ? BigDecimal.ZERO : leaveEncashment;
            noticePay = noticePay == null ? BigDecimal.ZERO : noticePay;
            gratuity = gratuity == null ? BigDecimal.ZERO : gratuity;
            lopDays = lopDays == null ? BigDecimal.ZERO : lopDays;
            otherCredits = otherCredits == null ? BigDecimal.ZERO : otherCredits;
            recoveries = recoveries == null ? BigDecimal.ZERO : recoveries;
            statutoryDeductions = statutoryDeductions == null ? BigDecimal.ZERO : statutoryDeductions;
            netPayable = netPayable == null ? BigDecimal.ZERO : netPayable;
        }

        /** The facade gross for this fact: earned + encashment + notice + gratuity + other credits. */
        public BigDecimal gross() {
            return earnedTillLwd.add(leaveEncashment).add(noticePay).add(gratuity).add(otherCredits);
        }

        /** The facade deductions for this fact: recoveries + statutory deductions (both land in otherDeductions). */
        public BigDecimal deductions() {
            return recoveries.add(statutoryDeductions);
        }
    }
}
