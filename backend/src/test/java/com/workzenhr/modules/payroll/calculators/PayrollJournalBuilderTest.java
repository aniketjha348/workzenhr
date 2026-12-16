package com.workzenhr.modules.payroll.calculators;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Hand-oracle tests for {@link PayrollJournalBuilder}. The anchor case is
 * computed by hand in the test from the payslip buckets (never by re-running
 * builder arithmetic): basic ₹50,000 + HRA ₹20,000 = gross ₹70,000; PF wages
 * ₹50,000 at 12% → employee ₹6,000 / employer ₹6,000; EPS wages capped at
 * ₹15,000 → EPS diversion round(15000 × 8.33%) = ₹1,250, employer-PF net
 * ₹4,750; EDLI round(15000 × 0.5%) = ₹75 (charged in addition to employer
 * PF); ESI nil (gross above threshold); TDS ₹5,000; PT ₹200; other
 * deductions ₹1,000. Deductions = 6,000 + 5,000 + 200 + 1,000 = ₹12,200 →
 * net ₹57,800. Employer statutory = 6,000 + 75 = ₹6,075. Expected journal
 * total = gross + employer = ₹76,075 on each side.
 *
 * <p>Slice U2 provision oracle reuses the engine's own hand values: on
 * basic ₹50,000 the engine books gratuityProvision ₹2,405 (PayrollEngineCore
 * high-earner case) and, at the ₹21,000 ESI-boundary case, statutoryBonus
 * ₹583. Adding both non-cash pairs to the anchor payslip lifts each side
 * by 2,405 + 583 = ₹2,988 → ₹79,063, with the net clearing line unchanged
 * at ₹57,800.
 */
class PayrollJournalBuilderTest {

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    /** Bucket-mode hand payslip (paid the full month: 30/30). */
    private static PayrollJournalBuilder.PayslipInput hand(String employeeId,
                                                           List<PayrollJournalBuilder.SnapshotLine> snapshot) {
        return new PayrollJournalBuilder.PayslipInput(
                employeeId, 30, bd("30"),
                bd("50000"), bd("20000"), bd("0"), bd("0"), bd("70000"),
                bd("6000"), bd("0"), bd("5000"), bd("200"), bd("0"), bd("0"),
                bd("1000"), bd("12200"), bd("57800"),
                bd("6000"), bd("0"), bd("75"), bd("15000"), snapshot);
    }

    /**
     * Anchor payslip plus U2 provision buckets (canonical 24-arg shape):
     * gratuity ₹2,405 / statutory bonus ₹583 by default — the engine's
     * hand-oracle values cited in the class javadoc.
     */
    private static PayrollJournalBuilder.PayslipInput handWithProvisions(String employeeId,
                                                                         String gratuityProvision,
                                                                         String statutoryBonus) {
        return new PayrollJournalBuilder.PayslipInput(
                employeeId, 30, bd("30"),
                bd("50000"), bd("20000"), bd("0"), bd("0"), bd("70000"),
                bd("6000"), bd("0"), bd("5000"), bd("200"), bd("0"), bd("0"),
                bd("1000"), bd("12200"), bd("57800"),
                bd("6000"), bd("0"), bd("75"), bd("15000"),
                bd(gratuityProvision), bd(statutoryBonus), null);
    }

    private static PayrollJournalBuilder.DraftLine line(List<PayrollJournalBuilder.DraftLine> lines,
                                                        String accountCode, String componentKey) {
        return lines.stream()
                .filter(l -> accountCode.equals(l.accountCode())
                        && java.util.Objects.equals(componentKey, l.componentKey()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("missing line " + accountCode + "/" + componentKey));
    }

    @Test
    void handCaseBalancesAtGrossPlusEmployerContributions() {
        PayrollJournalBuilder.JournalDraft draft = PayrollJournalBuilder.build(
                List.of(hand("emp-1", null)), Map.of(), false);

        assertThat(draft.totalDebit()).isEqualByComparingTo("76075");
        assertThat(draft.totalCredit()).isEqualByComparingTo("76075");

        // Earning expense debits tie to gross, bucket-mapped per component.
        assertThat(line(draft.lines(), "SALARY_EXPENSE", "BASIC").debit()).isEqualByComparingTo("50000");
        assertThat(line(draft.lines(), "SALARY_EXPENSE", "HRA").debit()).isEqualByComparingTo("20000");
        // Employer debits: PF share plus EDLI charged in addition.
        assertThat(line(draft.lines(), "PF_EMPLOYER_EXPENSE", "PF_EMPLOYER").debit())
                .isEqualByComparingTo("6000");
        assertThat(line(draft.lines(), "EDLI_EXPENSE", "EDLI").debit()).isEqualByComparingTo("75");
        // Net-pay clearing credit.
        PayrollJournalBuilder.DraftLine net = line(draft.lines(), "SALARY_PAYABLE_NET", null);
        assertThat(net.credit()).isEqualByComparingTo("57800");
        assertThat(net.employeeId()).isNull();
        // Zero provisions post nothing — the pre-U2 journal is unchanged.
        assertThat(draft.lines()).noneMatch(l -> "GRATUITY_PROVISION".equals(l.componentKey())
                || "STATUTORY_BONUS".equals(l.componentKey()));
        // Employee deduction credits into their payables.
        assertThat(line(draft.lines(), "PF_EMPLOYEE_PAYABLE", "PF_EMPLOYEE").credit())
                .isEqualByComparingTo("6000");
        assertThat(line(draft.lines(), "TDS_PAYABLE", "TDS").credit()).isEqualByComparingTo("5000");
        assertThat(line(draft.lines(), "PT_PAYABLE", "PROFESSIONAL_TAX").credit())
                .isEqualByComparingTo("200");
        assertThat(line(draft.lines(), "OTHER_DEDUCTIONS_PAYABLE", "OTHER_DEDUCTIONS").credit())
                .isEqualByComparingTo("1000");
        // Employer PF split: EPS diversion + net employer share + EDLI.
        assertThat(line(draft.lines(), "EPS_PAYABLE", "EPS").credit()).isEqualByComparingTo("1250");
        assertThat(line(draft.lines(), "PF_EMPLOYER_PAYABLE", "PF_EMPLOYER").credit())
                .isEqualByComparingTo("4750");
        assertThat(line(draft.lines(), "EDLI_PAYABLE", "EDLI").credit()).isEqualByComparingTo("75");
        // Every line is one-sided and run-level lines carry no employee.
        assertThat(draft.lines()).allSatisfy(l -> {
            assertThat(l.employeeId()).isNull();
            boolean debitSide = l.credit().signum() == 0 && l.debit().signum() > 0;
            boolean creditSide = l.debit().signum() == 0 && l.credit().signum() > 0;
            assertThat(debitSide || creditSide).isTrue();
        });
    }

    @Test
    void snapshotLinesAreReProratedLikeTheEngine() {
        // Half month paid (15/30): snapshot amounts are full-month, so the
        // earning debits halve; PF wages halve to 25,000 (EPS wages stay
        // capped at 15,000): PF 12% of 25,000 = 3,000 each side, EPS 1,250,
        // EDLI 75. Deductions 3,000 + 2,500 + 200 + 500 = 6,200 → net 28,800.
        // Expected total = 35,000 + 3,000 + 75 = 38,075.
        PayrollJournalBuilder.PayslipInput half = new PayrollJournalBuilder.PayslipInput(
                "emp-1", 30, bd("15"),
                bd("25000"), bd("10000"), bd("0"), bd("0"), bd("35000"),
                bd("3000"), bd("0"), bd("2500"), bd("200"), bd("0"), bd("0"),
                bd("500"), bd("6200"), bd("28800"),
                bd("3000"), bd("0"), bd("75"), bd("15000"),
                List.of(new PayrollJournalBuilder.SnapshotLine("BASIC", "EARNING", bd("50000")),
                        new PayrollJournalBuilder.SnapshotLine("HRA", "EARNING", bd("20000"))));

        PayrollJournalBuilder.JournalDraft draft = PayrollJournalBuilder.build(
                List.of(half), Map.of(), false);

        assertThat(draft.totalDebit()).isEqualByComparingTo("38075");
        assertThat(draft.totalCredit()).isEqualByComparingTo("38075");
        assertThat(line(draft.lines(), "SALARY_EXPENSE", "BASIC").debit()).isEqualByComparingTo("25000");
        assertThat(line(draft.lines(), "SALARY_EXPENSE", "HRA").debit()).isEqualByComparingTo("10000");
        assertThat(line(draft.lines(), "SALARY_PAYABLE_NET", null).credit())
                .isEqualByComparingTo("28800");
    }

    @Test
    void componentMappingOverridesAccountsWithoutChangingTotals() {
        Map<String, PayrollJournalBuilder.ComponentGlMapping> mapping = Map.of(
                "basic", new PayrollJournalBuilder.ComponentGlMapping("BASIC", "Basic pay",
                        "6100-BASIC-EXPENSE", null),
                "PF_EMPLOYEE", new PayrollJournalBuilder.ComponentGlMapping("PF_EMPLOYEE", "PF (EE)",
                        null, "2110-PF-EMPLOYEE"));

        PayrollJournalBuilder.JournalDraft draft = PayrollJournalBuilder.build(
                List.of(hand("emp-1", null)), mapping, false);

        assertThat(draft.totalDebit()).isEqualByComparingTo("76075");
        assertThat(draft.totalCredit()).isEqualByComparingTo("76075");
        PayrollJournalBuilder.DraftLine basic = line(draft.lines(), "6100-BASIC-EXPENSE", "BASIC");
        assertThat(basic.debit()).isEqualByComparingTo("50000");
        assertThat(basic.accountName()).isEqualTo("Basic pay");
        assertThat(line(draft.lines(), "2110-PF-EMPLOYEE", "PF_EMPLOYEE").credit())
                .isEqualByComparingTo("6000");
        // HRA keeps the untouched default.
        assertThat(line(draft.lines(), "SALARY_EXPENSE", "HRA").debit()).isEqualByComparingTo("20000");
    }

    @Test
    void customDeductionSnapshotSplitsOtherDeductions() {
        // otherDeductions ₹1,000 = LOAN_RECOVERY component ₹400 (own liability)
        // + ₹600 remainder (generic payable). Snapshot earnings still tie gross.
        PayrollJournalBuilder.PayslipInput withSnapshot = hand("emp-1", List.of(
                new PayrollJournalBuilder.SnapshotLine("BASIC", "EARNING", bd("50000")),
                new PayrollJournalBuilder.SnapshotLine("HRA", "EARNING", bd("20000")),
                new PayrollJournalBuilder.SnapshotLine("LOAN_RECOVERY", "DEDUCTION", bd("400"))));
        Map<String, PayrollJournalBuilder.ComponentGlMapping> mapping = Map.of(
                "LOAN_RECOVERY", new PayrollJournalBuilder.ComponentGlMapping("LOAN_RECOVERY",
                        "Loan recovery", null, "2150-LOAN-RECOVERY"));

        PayrollJournalBuilder.JournalDraft draft = PayrollJournalBuilder.build(
                List.of(withSnapshot), mapping, false);

        assertThat(draft.totalDebit()).isEqualByComparingTo(draft.totalCredit());
        assertThat(line(draft.lines(), "2150-LOAN-RECOVERY", "LOAN_RECOVERY").credit())
                .isEqualByComparingTo("400");
        assertThat(line(draft.lines(), "OTHER_DEDUCTIONS_PAYABLE", "OTHER_DEDUCTIONS").credit())
                .isEqualByComparingTo("600");
    }

    @Test
    void unbalancedGuardThrowsInsteadOfPosting() {
        // Net off by one rupee: gross - deductions (57,800) != stored net.
        PayrollJournalBuilder.PayslipInput corrupt = new PayrollJournalBuilder.PayslipInput(
                "emp-1", 30, bd("30"),
                bd("50000"), bd("20000"), bd("0"), bd("0"), bd("70000"),
                bd("6000"), bd("0"), bd("5000"), bd("200"), bd("0"), bd("0"),
                bd("1000"), bd("12200"), bd("57801"),
                bd("6000"), bd("0"), bd("75"), bd("15000"), null);

        assertThatThrownBy(() -> PayrollJournalBuilder.build(List.of(corrupt), Map.of(), false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unbalanced");
    }

    @Test
    void negativeNetThrowsInsteadOfPosting() {
        PayrollJournalBuilder.PayslipInput negative = new PayrollJournalBuilder.PayslipInput(
                "emp-1", 30, bd("30"),
                bd("50000"), bd("20000"), bd("0"), bd("0"), bd("70000"),
                bd("6000"), bd("0"), bd("5000"), bd("200"), bd("0"), bd("0"),
                bd("71000"), bd("82200"), bd("-12200"),
                bd("6000"), bd("0"), bd("75"), bd("15000"), null);

        assertThatThrownBy(() -> PayrollJournalBuilder.build(List.of(negative), Map.of(), false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("negative net");
    }

    @Test
    void employeeLevelKeepsPerEmployeeLinesRunLevelAggregates() {
        List<PayrollJournalBuilder.PayslipInput> two = List.of(
                hand("emp-1", null), hand("emp-2", null));

        PayrollJournalBuilder.JournalDraft runLevel = PayrollJournalBuilder.build(
                two, Map.of(), false);
        assertThat(runLevel.totalDebit()).isEqualByComparingTo("152150");
        assertThat(line(runLevel.lines(), "SALARY_EXPENSE", "BASIC").debit())
                .isEqualByComparingTo("100000");

        PayrollJournalBuilder.JournalDraft employeeLevel = PayrollJournalBuilder.build(
                two, Map.of(), true);
        assertThat(employeeLevel.totalDebit()).isEqualByComparingTo("152150");
        List<PayrollJournalBuilder.DraftLine> basics = employeeLevel.lines().stream()
                .filter(l -> "BASIC".equals(l.componentKey()) && "SALARY_EXPENSE".equals(l.accountCode()))
                .toList();
        assertThat(basics).hasSize(2);
        assertThat(basics).allSatisfy(l -> assertThat(l.debit()).isEqualByComparingTo("50000"));
        assertThat(basics.stream().map(PayrollJournalBuilder.DraftLine::employeeId).toList())
                .containsExactlyInAnyOrder("emp-1", "emp-2");
    }

    @Test
    void clearingOverrideChangesNetLineAccountWithoutChangingTotals() {
        // T10: tenant clearing override replaces SALARY_PAYABLE_NET + its chart
        // name on the net line only; every total stays at the ₹76,075 anchor.
        PayrollJournalBuilder.JournalDraft draft = PayrollJournalBuilder.build(
                List.of(hand("emp-1", null)), Map.of(), false,
                new PayrollJournalBuilder.ClearingAccount("2100-NET-PAY-CLEARING", "Net pay clearing (bank)"));

        assertThat(draft.totalDebit()).isEqualByComparingTo("76075");
        assertThat(draft.totalCredit()).isEqualByComparingTo("76075");
        PayrollJournalBuilder.DraftLine net = line(draft.lines(), "2100-NET-PAY-CLEARING", null);
        assertThat(net.credit()).isEqualByComparingTo("57800");
        assertThat(net.accountName()).isEqualTo("Net pay clearing (bank)");
        assertThat(draft.lines()).noneMatch(l -> "SALARY_PAYABLE_NET".equals(l.accountCode()));
        // Other lines keep their defaults.
        assertThat(line(draft.lines(), "PF_EMPLOYEE_PAYABLE", "PF_EMPLOYEE").credit())
                .isEqualByComparingTo("6000");
    }

    @Test
    void clearingOverrideWithBlankCodeOrNameFallsBackToDefaults() {
        // Blank code = no override (legacy default); blank name = chart name / code.
        PayrollJournalBuilder.JournalDraft blankCode = PayrollJournalBuilder.build(
                List.of(hand("emp-1", null)), Map.of(), false,
                new PayrollJournalBuilder.ClearingAccount("  ", null));
        assertThat(line(blankCode.lines(), "SALARY_PAYABLE_NET", null).credit())
                .isEqualByComparingTo("57800");
        assertThat(line(blankCode.lines(), "SALARY_PAYABLE_NET", null).accountName())
                .isEqualTo("Salary payable (net)");

        PayrollJournalBuilder.JournalDraft codeOnly = PayrollJournalBuilder.build(
                List.of(hand("emp-1", null)), Map.of(), false,
                new PayrollJournalBuilder.ClearingAccount("2100-NET-PAY-CLEARING", null));
        assertThat(line(codeOnly.lines(), "2100-NET-PAY-CLEARING", null).accountName())
                .isEqualTo("2100-NET-PAY-CLEARING");
    }

    // ------------------------------------------------------------------
    // Slice U2: non-cash provision postings (gratuity 2405 + bonus 583)
    // ------------------------------------------------------------------

    @Test
    void provisionsPostBalancedPairsWithoutTouchingNetClearing() {
        // Hand totals: anchor 76,075 + gratuity 2,405 + statutory bonus 583
        // = 79,063 on each side. Net clearing stays at the payslip net.
        PayrollJournalBuilder.JournalDraft draft = PayrollJournalBuilder.build(
                List.of(handWithProvisions("emp-1", "2405", "583")), Map.of(), false);

        assertThat(draft.totalDebit()).isEqualByComparingTo("79063");
        assertThat(draft.totalCredit()).isEqualByComparingTo("79063");
        assertThat(draft.lines()).hasSize(16); // 12 R3 lines + 2 provision pairs

        PayrollJournalBuilder.DraftLine gratuityExpense =
                line(draft.lines(), "GRATUITY_PROVISION_EXPENSE", "GRATUITY_PROVISION");
        assertThat(gratuityExpense.debit()).isEqualByComparingTo("2405");
        assertThat(gratuityExpense.credit()).isEqualByComparingTo("0");
        assertThat(gratuityExpense.accountName()).isEqualTo("Gratuity provision expense");
        assertThat(line(draft.lines(), "GRATUITY_PROVISION_PAYABLE", "GRATUITY_PROVISION").credit())
                .isEqualByComparingTo("2405");

        PayrollJournalBuilder.DraftLine bonusExpense =
                line(draft.lines(), "STATUTORY_BONUS_EXPENSE", "STATUTORY_BONUS");
        assertThat(bonusExpense.debit()).isEqualByComparingTo("583");
        assertThat(bonusExpense.accountName()).isEqualTo("Statutory bonus provision expense");
        assertThat(line(draft.lines(), "STATUTORY_BONUS_PAYABLE", "STATUTORY_BONUS").credit())
                .isEqualByComparingTo("583");

        // Non-cash: the net-pay clearing credit is still exactly the net.
        assertThat(line(draft.lines(), "SALARY_PAYABLE_NET", null).credit())
                .isEqualByComparingTo("57800");
    }

    @Test
    void provisionMappingOverridesBothAccountsWithoutChangingTotals() {
        // Pseudo-key mappings (one deliberately lower-case) replace both
        // sides of each pair; totals stay at the hand-computed 79,063.
        Map<String, PayrollJournalBuilder.ComponentGlMapping> mapping = Map.of(
                "GRATUITY_PROVISION", new PayrollJournalBuilder.ComponentGlMapping(
                        "GRATUITY_PROVISION", "Gratuity provision (mapped)",
                        "6200-GRATUITY-EXPENSE", "2300-GRATUITY-PAYABLE"),
                "statutory_bonus", new PayrollJournalBuilder.ComponentGlMapping(
                        "STATUTORY_BONUS", "Statutory bonus (mapped)",
                        "6210-STAT-BONUS-EXPENSE", "2310-STAT-BONUS-PAYABLE"));

        PayrollJournalBuilder.JournalDraft draft = PayrollJournalBuilder.build(
                List.of(handWithProvisions("emp-1", "2405", "583")), mapping, false);

        assertThat(draft.totalDebit()).isEqualByComparingTo("79063");
        assertThat(draft.totalCredit()).isEqualByComparingTo("79063");
        PayrollJournalBuilder.DraftLine gratuityExpense =
                line(draft.lines(), "6200-GRATUITY-EXPENSE", "GRATUITY_PROVISION");
        assertThat(gratuityExpense.debit()).isEqualByComparingTo("2405");
        assertThat(gratuityExpense.accountName()).isEqualTo("Gratuity provision (mapped)");
        assertThat(line(draft.lines(), "2300-GRATUITY-PAYABLE", "GRATUITY_PROVISION").credit())
                .isEqualByComparingTo("2405");
        assertThat(line(draft.lines(), "6210-STAT-BONUS-EXPENSE", "STATUTORY_BONUS").debit())
                .isEqualByComparingTo("583");
        assertThat(line(draft.lines(), "2310-STAT-BONUS-PAYABLE", "STATUTORY_BONUS").credit())
                .isEqualByComparingTo("583");
        assertThat(draft.lines()).noneMatch(l -> "GRATUITY_PROVISION_EXPENSE".equals(l.accountCode())
                || "GRATUITY_PROVISION_PAYABLE".equals(l.accountCode())
                || "STATUTORY_BONUS_EXPENSE".equals(l.accountCode())
                || "STATUTORY_BONUS_PAYABLE".equals(l.accountCode()));
        // Untouched lines keep their defaults.
        assertThat(line(draft.lines(), "SALARY_PAYABLE_NET", null).credit())
                .isEqualByComparingTo("57800");
    }

    @Test
    void negativeProvisionThrowsInsteadOfPosting() {
        assertThatThrownBy(() -> PayrollJournalBuilder.build(
                List.of(handWithProvisions("emp-1", "-1", "583")), Map.of(), false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("negative gratuityProvision");
        assertThatThrownBy(() -> PayrollJournalBuilder.build(
                List.of(handWithProvisions("emp-1", "2405", "-583")), Map.of(), false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("negative statutoryBonus");
    }
}
