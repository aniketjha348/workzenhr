package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of the calculator cases of {@code tests/unit/salary-components.test.ts}
 * (registry defaults, {@code evaluateComponentAmount}, {@code round2},
 * {@code wageBasesForComponents}) plus the template/default line synthesis
 * cases of {@code tests/unit/payroll-component-registry.test.ts} that
 * exercise the pure evaluators now ported in {@link SalaryComponents}.
 * The TS validator-schema cases in salary-components.test.ts (Zod
 * percent-bound / duplicate-line / key-format guards) belong to the
 * validators wave, not the calculators, and are not ported here.
 * Engine parity cases from payroll-component-registry.test.ts are already
 * covered by {@code PayrollComponentModeTest} (P0, explicit fixtures).
 */
class SalaryComponentsTest {

    private static SalaryComponentBasis basis(long basic, long gross) {
        return new SalaryComponentBasis(bd(basic), bd(gross));
    }

    // --- DEFAULT_SALARY_COMPONENTS (salary-components.test.ts) ---

    @Test
    void defaultRegistryReproducesLegacyBucketsWithVerifiedFlags() {
        assertEquals(List.of(
                new SalaryComponentDefinition("BASIC", "Basic", "EARNING", true, true, true, true, "FIXED", 10),
                new SalaryComponentDefinition("HRA", "HRA", "EARNING", true, false, true, false, "FIXED", 20),
                new SalaryComponentDefinition("OTHER_ALLOWANCES", "Other allowances", "EARNING",
                        true, false, true, true, "FIXED", 30),
                new SalaryComponentDefinition("VARIABLE_PAY", "Variable pay", "EARNING",
                        true, false, true, false, "FIXED", 40)),
                SalaryComponents.DEFAULT_SALARY_COMPONENTS);
    }

    // --- evaluateComponentAmount / round2 (salary-components.test.ts) ---

    @Test
    void fixedReturnsValueRoundedToPaise() {
        assertMoney("5000", SalaryComponents.evaluateComponentAmount("FIXED", bd(5000), basis(50000, 85000)));
        assertMoney("5000", SalaryComponents.evaluateComponentAmount("FIXED", bd("5000.004"), basis(0, 0)));
    }

    @Test
    void percentOfBasicMultipliesBasicBasis() {
        assertMoney("20000",
                SalaryComponents.evaluateComponentAmount("PERCENT_OF_BASIC", bd(40), basis(50000, 85000)));
    }

    @Test
    void percentOfGrossMultipliesGrossBasis() {
        assertMoney("8000",
                SalaryComponents.evaluateComponentAmount("PERCENT_OF_GROSS", bd(10), basis(50000, 80000)));
    }

    @Test
    void halfUpPaiseRoundingOnDot005Boundaries() {
        assertMoney("1.01", SalaryComponents.round2(bd("1.005")));
        assertMoney("2.68", SalaryComponents.round2(bd("2.675")));
        assertMoney("100.01", SalaryComponents.evaluateComponentAmount("FIXED", bd("100.005"), basis(0, 0)));
        // 33.33% of 33,333 = 11,109.8889 -> 11,109.89 (TS oracle)
        assertMoney("11109.89",
                SalaryComponents.evaluateComponentAmount("PERCENT_OF_BASIC", bd("33.33"), basis(33333, 33333)));
    }

    @Test
    void negativeAndNonFiniteInputsClampToZero() {
        // TS NaN/Infinity map to Java null (BigDecimal cannot be non-finite).
        assertMoney("0", SalaryComponents.evaluateComponentAmount("FIXED", bd(-100), basis(50000, 85000)));
        assertMoney("0", SalaryComponents.evaluateComponentAmount("PERCENT_OF_BASIC", bd(40), basis(-50000, 85000)));
        assertMoney("0", SalaryComponents.evaluateComponentAmount("PERCENT_OF_GROSS", bd(10),
                new SalaryComponentBasis(bd(0), null)));
        assertMoney("0", SalaryComponents.evaluateComponentAmount("FIXED", null, basis(0, 0)));
    }

    // Derived by reading evaluateComponentAmount (salary-components.ts):
    @Test
    void derivedUnknownAndNullKindsEvaluateToZero() {
        // TS switch default branch returns 0 for any other kind; the TS
        // validator separately rejects PERCENT_OF_CTC at the schema layer,
        // but the pure calculator computes 0 (salary-components.ts:143-144).
        assertMoney("0", SalaryComponents.evaluateComponentAmount("PERCENT_OF_CTC", bd(40), basis(50000, 85000)));
        assertMoney("0", SalaryComponents.evaluateComponentAmount(null, bd(40), basis(50000, 85000)));
    }

    @Test
    void derivedPercentBoundsAreValidatorConcernNotCalculator() {
        // TS comment: "Percent bounds (0..100) are a validator concern; this
        // pure function just computes" — 150% of basic 10,000 is 15,000.
        assertMoney("15000",
                SalaryComponents.evaluateComponentAmount("PERCENT_OF_BASIC", bd(150), basis(10000, 10000)));
        // And a negative percent value clamps at the nonNeg(value) step
        // before the switch (salary-components.ts:135), yielding 0.
        assertMoney("0", SalaryComponents.evaluateComponentAmount("PERCENT_OF_BASIC", bd(-10), basis(10000, 10000)));
    }

    @Test
    void derivedNullBasisGuard() {
        // TS FIXED returns round2(v) without ever reading basis
        // (salary-components.ts:137-138), so a missing basis still returns
        // the fixed value. The percent branches would throw in TS on a
        // missing basis object; the Java guard treats bases as 0.
        assertMoney("5000", SalaryComponents.evaluateComponentAmount("FIXED", bd(5000), null));
        assertMoney("0", SalaryComponents.evaluateComponentAmount("PERCENT_OF_BASIC", bd(40), null));
        assertMoney("0", SalaryComponents.evaluateComponentAmount("PERCENT_OF_GROSS", bd(40), null));
    }

    // --- wageBasesForComponents (salary-components.test.ts) ---

    private static List<WageBaseLine> linesFor(BigDecimal basic, BigDecimal hra, BigDecimal other, BigDecimal variable) {
        BigDecimal[] amounts = {basic, hra, other, variable};
        List<WageBaseLine> out = new java.util.ArrayList<>();
        for (int i = 0; i < SalaryComponents.DEFAULT_SALARY_COMPONENTS.size(); i++) {
            SalaryComponentDefinition c = SalaryComponents.DEFAULT_SALARY_COMPONENTS.get(i);
            out.add(new WageBaseLine(amounts[i], c.inPfWage(), c.inEsiWage(), c.inBonusWage()));
        }
        return out;
    }

    @Test
    void highEarnerWageBasesAndEngineCrossCheck() {
        WageBases bases = SalaryComponents.wageBasesForComponents(
                linesFor(bd(50000), bd(20000), bd(10000), bd(5000)));
        assertMoney("50000", bases.pfWage());
        assertMoney("85000", bases.esiWage());
        assertMoney("60000", bases.bonusWage());

        // Cross-check against the live engine: registry pfWage above is the
        // pre-cap flag sum (50,000 = basic); engine pfWages is capped at the
        // ₹25,000 FY2026-27 ceiling (Task 10, C1) → 25,000. Gross is 85,000.
        // (Engine esiWages is 0 here only because gross exceeds the ESI threshold.)
        PayslipComputation slip = PayrollEngineCore.computePayslip(ComputePayslipInput.of(
                sal(50000, 20000, 10000, 5000), PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22));
        assertMoney("25000", slip.pfWages());
        assertMoney("85000", slip.gross());
    }

    @Test
    void esiEligibleEarnerRegistryBasesEqualEngine() {
        WageBases bases = SalaryComponents.wageBasesForComponents(
                linesFor(bd(15000), bd(6000), bd(0), bd(0)));
        assertMoney("15000", bases.pfWage());
        assertMoney("21000", bases.esiWage());
        assertMoney("15000", bases.bonusWage());

        PayslipComputation slip = PayrollEngineCore.computePayslip(ComputePayslipInput.of(
                sal(15000, 6000, 0, 0), PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22));
        assertMoney("15000", slip.pfWages());
        assertMoney("21000", slip.esiWages()); // gross, at the inclusive threshold
    }

    @Test
    void customFlagsSumIndependentlyAndEmptyIsZero() {
        WageBases empty = SalaryComponents.wageBasesForComponents(List.of());
        assertMoney("0", empty.pfWage());
        assertMoney("0", empty.esiWage());
        assertMoney("0", empty.bonusWage());

        WageBases bases = SalaryComponents.wageBasesForComponents(List.of(
                new WageBaseLine(bd("1000.1"), true, false, true),
                new WageBaseLine(bd("2000.2"), true, true, false),
                new WageBaseLine(bd(-50), true, true, true)));
        assertMoney("3000.3", bases.pfWage());
        assertMoney("2000.2", bases.esiWage());
        assertMoney("1000.1", bases.bonusWage());
    }

    @Test
    void derivedNullListGuardAndPayrollLineAdapter() {
        // Java guard (TS would throw iterating null): all-zero bases.
        WageBases fromNull = SalaryComponents.wageBasesForComponents(null);
        assertMoney("0", fromNull.pfWage());
        assertMoney("0", fromNull.esiWage());
        assertMoney("0", fromNull.bonusWage());

        // Derived by reading the adapter: wageBasesForPayrollComponentLines
        // must delegate to the same flag sums over PayrollComponentLine.
        List<PayrollComponentLine> lines = SalaryComponents.defaultComponentLinesForSalary(
                sal(50000, 20000, 10000, 5000));
        WageBases viaAdapter = SalaryComponents.wageBasesForPayrollComponentLines(lines);
        assertMoney("50000", viaAdapter.pfWage());
        assertMoney("85000", viaAdapter.esiWage());
        assertMoney("60000", viaAdapter.bonusWage());
    }

    // --- template/default synthesis (payroll-component-registry.test.ts) ---

    @Test
    void synthesisedDefaultLinesCarryRegistryFlagsAndBucketAmounts() {
        SalaryInput salary = sal(50000, 20000, 10000, 5000);
        List<PayrollComponentLine> lines = SalaryComponents.defaultComponentLinesForSalary(salary);
        assertEquals(List.of("BASIC", "HRA", "OTHER_ALLOWANCES", "VARIABLE_PAY"),
                lines.stream().map(PayrollComponentLine::key).toList());
        BigDecimal[] expectedAmounts = {bd(50000), bd(20000), bd(10000), bd(5000)};
        // TS expect(lines).toEqual(DEFAULT_SALARY_COMPONENTS.map(...)) —
        // asserted field-wise with compareTo (BigDecimal scale-insensitive).
        for (int i = 0; i < lines.size(); i++) {
            PayrollComponentLine l = lines.get(i);
            SalaryComponentDefinition c = SalaryComponents.DEFAULT_SALARY_COMPONENTS.get(i);
            assertEquals(c.key(), l.key());
            assertEquals(c.category(), l.category());
            assertEquals(0, expectedAmounts[i].compareTo(l.amount()), () -> "amount mismatch for " + l.key());
            assertEquals(c.isTaxable(), l.isTaxable());
            assertEquals(c.inPfWage(), l.inPfWage());
            assertEquals(c.inEsiWage(), l.inEsiWage());
            assertEquals(c.inBonusWage(), l.inBonusWage());
        }
    }

    @Test
    void templatePercentOfBasicLineEvaluatesAgainstStructureBasic() {
        // TS oracle: HRA at 40% of basic 50000 evaluates to a 20000 HRA line.
        assertMoney("20000",
                SalaryComponents.evaluateComponentAmount("PERCENT_OF_BASIC", bd(40), basis(50000, 85000)));

        SalaryInput salary = sal(50000, 20000, 10000, 5000);
        List<TemplateComponentLineLike> template = List.of(
                new TemplateComponentLineLike("BASIC", "EARNING", true, true, true, true, "FIXED", bd(50000)),
                new TemplateComponentLineLike("HRA", "EARNING", true, false, true, false, "PERCENT_OF_BASIC", bd(40)),
                new TemplateComponentLineLike("OTHER_ALLOWANCES", "EARNING", true, false, true, true, "FIXED", bd(10000)),
                new TemplateComponentLineLike("VARIABLE_PAY", "EARNING", true, false, true, false, "FIXED", bd(5000)));
        List<PayrollComponentLine> lines = SalaryComponents.componentLinesFromTemplate(template, salary);
        BigDecimal hraAmount = lines.stream().filter(l -> "HRA".equals(l.key()))
                .findFirst().orElseThrow().amount();
        assertMoney("20000", hraAmount);

        // The synthesised lines drive the P0 engine to the legacy payslip
        // (gross 85,000 / HRA 20,000 — TS registry parity oracle).
        PayslipComputation component = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22)
                        .withComponents(lines));
        assertMoney("20000", component.hra());
        assertMoney("85000", component.gross());
        assertTrue(component.net().signum() > 0);
    }

    @Test
    void derivedNullSalaryAndNullTemplateGuards() {
        // Java guards for the service evaluators (TS would throw on a
        // missing salary object): null salary = all-zero structure.
        List<PayrollComponentLine> lines = SalaryComponents.defaultComponentLinesForSalary(null);
        assertEquals(4, lines.size());
        for (PayrollComponentLine l : lines) {
            assertMoney("0", l.amount());
        }
        assertTrue(SalaryComponents.componentLinesFromTemplate(null, sal(50000)).isEmpty());
    }

    // --- Wave AC: PERCENT_OF_CTC / BALANCE_OF_CTC / FORMULA ---

    @Test
    void percentOfCtcMultipliesCtcBasisWhenPresent() {
        // 50% of monthly CTC 100,000 = 50,000 (exact arithmetic oracle).
        SalaryComponentBasis withCtc = new SalaryComponentBasis(bd(50000), bd(75000), bd(100000));
        assertMoney("50000", SalaryComponents.evaluateComponentAmount("PERCENT_OF_CTC", bd(50), withCtc));
        // No CTC on basis (2-arg TS shape): still the documented 0.
        assertMoney("0", SalaryComponents.evaluateComponentAmount("PERCENT_OF_CTC", bd(50), basis(50000, 75000)));
        // Standalone evaluator has no running-sum/expression context.
        assertMoney("0", SalaryComponents.evaluateComponentAmount("BALANCE_OF_CTC", bd(0), withCtc));
        assertMoney("0", SalaryComponents.evaluateComponentAmount("FORMULA", bd(0), withCtc));
    }

    @Test
    void balanceOfCtcPaysRemainderAfterEarlierEarnings() {
        SalaryInput salary = sal(50000, 20000, 0, 0);
        List<TemplateComponentLineLike> template = List.of(
                new TemplateComponentLineLike("BASIC", "EARNING", true, true, true, true, "FIXED", bd(50000)),
                new TemplateComponentLineLike("HRA", "EARNING", true, false, true, false, "PERCENT_OF_BASIC", bd(40)),
                new TemplateComponentLineLike("OTHER_ALLOWANCES", "EARNING", true, false, true, true, "BALANCE_OF_CTC", null));
        // CTC 75000: 50000 + 20000 already earned, balance line pays 5000.
        List<PayrollComponentLine> lines = SalaryComponents.componentLinesFromTemplate(template, salary, bd(75000));
        assertMoney("5000", lines.get(2).amount());
        // Explicit CTC below earnings already evaluated clamps to zero.
        List<PayrollComponentLine> clamped = SalaryComponents.componentLinesFromTemplate(template, salary, bd(60000));
        assertMoney("0", clamped.get(2).amount());
    }

    @Test
    void formulaLineEvaluatesMinIfAgainstBasesAndRunning() {
        SalaryInput salary = sal(50000, 0, 0, 0);
        List<TemplateComponentLineLike> template = List.of(
                new TemplateComponentLineLike("BASIC", "EARNING", true, true, true, true, "FIXED", bd(50000)),
                new TemplateComponentLineLike("HRA", "EARNING", true, false, true, false, "FORMULA", null,
                        "MIN(BASIC*0.4, 15000)"),
                new TemplateComponentLineLike("TRANSPORT", "EARNING", true, false, true, false, "FORMULA", null,
                        "IF(RUNNING>60000, 3200, 1600)"));
        List<PayrollComponentLine> lines = SalaryComponents.componentLinesFromTemplate(template, salary, bd(75000));
        assertMoney("15000", lines.get(1).amount()); // MIN(20000, 15000)
        assertMoney("3200", lines.get(2).amount()); // RUNNING is 65000 here
    }

    @Test
    void malformedFormulaInTemplateThrowsLoudly() {
        SalaryInput salary = sal(50000, 0, 0, 0);
        List<TemplateComponentLineLike> template = List.of(
                new TemplateComponentLineLike("HRA", "EARNING", true, false, true, false, "FORMULA", null,
                        "BASIC+UNKNOWN_VAR"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> SalaryComponents.componentLinesFromTemplate(template, salary, bd(75000)));
    }
}
