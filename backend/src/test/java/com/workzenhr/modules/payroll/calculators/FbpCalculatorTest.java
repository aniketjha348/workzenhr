package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * FBP calculator oracles. Every expected value is hand-derived from the
 * fixture plan below and the engine's proration rule
 * ({@code round(effective × paidDays/workingDays)}, whole-rupee, ties up —
 * {@link PayrollEngineShared#round}); derivations are spelled out per test.
 *
 * <p>Fixture plan: FUEL (REIMBURSEMENT, limit 8,000), MOBILE (REIMBURSEMENT,
 * limit 2,000), CONVEYANCE (EARNING/taxable, limit 1,600), DRIVER
 * (REIMBURSEMENT, limit 12,000, restrict-override), LTA (REIMBURSEMENT,
 * limit 10,000 — left unallocated unless a test says otherwise).</p>
 */
class FbpCalculatorTest {

    private static FbpCalculator.PlanComponent fuel() {
        return new FbpCalculator.PlanComponent("comp-fuel", "FUEL", "REIMBURSEMENT", false, bd(8000), false);
    }

    private static FbpCalculator.PlanComponent mobile() {
        return new FbpCalculator.PlanComponent("comp-mobile", "MOBILE", "REIMBURSEMENT", false, bd(2000), false);
    }

    private static FbpCalculator.PlanComponent conveyance() {
        return new FbpCalculator.PlanComponent("comp-conv", "CONVEYANCE", "EARNING", true, bd(1600), false);
    }

    private static FbpCalculator.PlanComponent driver() {
        return new FbpCalculator.PlanComponent("comp-driver", "DRIVER", "REIMBURSEMENT", false, bd(12000), true);
    }

    private static FbpCalculator.PlanComponent lta() {
        return new FbpCalculator.PlanComponent("comp-lta", "LTA", "REIMBURSEMENT", false, bd(10000), false);
    }

    private static List<FbpCalculator.PlanComponent> plan() {
        return List.of(fuel(), mobile(), conveyance(), driver(), lta());
    }

    private static FbpCalculator.Allocation alloc(String componentId, long amount) {
        return new FbpCalculator.Allocation(componentId, bd(amount));
    }

    private static FbpCalculator.Line line(FbpCalculator.Result result, String componentId) {
        return result.lines().stream()
                .filter(l -> l.componentId().equals(componentId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no line for " + componentId));
    }

    @Test
    void fullMonthClampAndExemptTotalsHandOracle() {
        // FUEL 10,000 clamps to its 8,000 limit; MOBILE takes 1,500; CONVEYANCE
        // (EARNING) takes its full 1,600; DRIVER takes the restrict max 12,000;
        // LTA unallocated. Basket 25,000.
        //   allocated total = 10000+1500+1600+12000 = 25100
        //   effective total =  8000+1500+1600+12000 = 23100
        //   exempt (REIMBURSEMENT effective) = 8000+1500+12000 = 21500
        //   taxable (EARNING effective)       = 1600
        //   residual = max(0, 25000-23100)      = 1900 (other allowance, taxable)
        // Full month (22/22): prorated == effective everywhere.
        FbpCalculator.Result result = FbpCalculator.compute(plan(),
                List.of(alloc("comp-fuel", 10000), alloc("comp-mobile", 1500),
                        alloc("comp-conv", 1600), alloc("comp-driver", 12000)),
                22, bd(22), bd(25000));

        assertEquals(5, result.lines().size());
        assertMoney(10000, line(result, "comp-fuel").allocatedMonthly());
        assertMoney(8000, line(result, "comp-fuel").effectiveMonthly());
        assertMoney(8000, line(result, "comp-fuel").proratedMonthly());
        assertTrue(line(result, "comp-fuel").exempt());
        assertMoney(0, line(result, "comp-lta").effectiveMonthly());
        assertMoney(25100, result.totalAllocatedMonthly());
        assertMoney(23100, result.totalEffectiveMonthly());
        assertMoney(23100, result.totalProratedMonthly());
        assertMoney(21500, result.totalExemptMonthly());
        assertMoney(21500, result.totalProratedExemptMonthly());
        assertMoney(1600, result.totalTaxableMonthly());
        assertMoney(1600, result.totalProratedTaxableMonthly());
        assertMoney(25000, result.basketMonthly());
        assertMoney(1900, result.residualMonthly());
        assertMoney(1900, result.proratedResidualMonthly());
    }

    @Test
    void halfMonthProration13Of26HandOracle() {
        // Ratio 13/26 = 0.5, engine per-line whole-rupee rounding (ties up):
        //   FUEL       8000 -> 4000
        //   MOBILE     1501 -> round(750.5) = 751
        //   CONVEYANCE 1600 -> 800
        //   DRIVER    12000 -> 6000 (restrict max)
        //   effective total = 8000+1501+1600+12000 = 23101
        //   prorated total  = 4000+751+800+6000    = 11551
        //   prorated exempt = 4000+751+6000        = 10751
        //   residual = 25000-23101 = 1899; prorated round(949.5) = 950
        FbpCalculator.Result result = FbpCalculator.compute(plan(),
                List.of(alloc("comp-fuel", 8000), alloc("comp-mobile", 1501),
                        alloc("comp-conv", 1600), alloc("comp-driver", 12000)),
                26, bd(13), bd(25000));

        assertMoney(4000, line(result, "comp-fuel").proratedMonthly());
        assertMoney(751, line(result, "comp-mobile").proratedMonthly());
        assertMoney(800, line(result, "comp-conv").proratedMonthly());
        assertMoney(6000, line(result, "comp-driver").proratedMonthly());
        assertMoney(23101, result.totalEffectiveMonthly());
        assertMoney(11551, result.totalProratedMonthly());
        assertMoney(10751, result.totalProratedExemptMonthly());
        assertMoney(800, result.totalProratedTaxableMonthly());
        assertMoney(1899, result.residualMonthly());
        assertMoney(950, result.proratedResidualMonthly());
    }

    @Test
    void restrictOverrideRejectsPartAmounts() {
        // Partial take on a restrict head (0 < 5000 < 12000 limit) rejects in
        // both postures; an over-max take also rejects (it is neither 0 nor
        // the limit the employee was offered).
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.compute(plan(),
                List.of(alloc("comp-driver", 5000)), 22, bd(22), bd(25000)));
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.compute(plan(),
                List.of(alloc("comp-driver", 13000)), 22, bd(22), bd(25000)));
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.validateAllocations(plan(),
                List.of(alloc("comp-driver", 5000))));

        // 0 (excluded) and the full limit are the two legal choices.
        FbpCalculator.Result excluded = FbpCalculator.compute(plan(),
                List.of(alloc("comp-driver", 0)), 22, bd(22), bd(25000));
        assertMoney(0, line(excluded, "comp-driver").effectiveMonthly());
        FbpCalculator.Result full = FbpCalculator.compute(plan(),
                List.of(alloc("comp-driver", 12000)), 22, bd(22), bd(25000));
        assertMoney(12000, line(full, "comp-driver").effectiveMonthly());
    }

    @Test
    void writeTimeValidationRejectsOverLimitWhileComputeClamps() {
        // The two postures: submit-time validation rejects 8,001 against the
        // 8,000 FUEL limit; compute-time clamps the same stored choice to
        // 8,000 (a lowered limit must not overpay the exempt amount).
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.validateAllocations(plan(),
                List.of(alloc("comp-fuel", 8001))));
        FbpCalculator.Result clamped = FbpCalculator.compute(plan(),
                List.of(alloc("comp-fuel", 8001)), 22, bd(22), bd(25000));
        assertMoney(8001, line(clamped, "comp-fuel").allocatedMonthly());
        assertMoney(8000, line(clamped, "comp-fuel").effectiveMonthly());
    }

    @Test
    void unknownComponentAndNegativeAndDuplicateRules() {
        // Unknown allocation component: rejected in both postures.
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.compute(plan(),
                List.of(alloc("comp-ghost", 100)), 22, bd(22), bd(25000)));
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.validateAllocations(plan(),
                List.of(alloc("comp-ghost", 100))));
        // Negative amount: rejected.
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.compute(plan(),
                List.of(new FbpCalculator.Allocation("comp-fuel", bd(-1))), 22, bd(22), bd(25000)));
        // Duplicate rows: write-time validation rejects; compute merges by sum.
        assertThrows(IllegalArgumentException.class, () -> FbpCalculator.validateAllocations(plan(),
                List.of(alloc("comp-fuel", 3000), alloc("comp-fuel", 3000))));
        FbpCalculator.Result merged = FbpCalculator.compute(plan(),
                List.of(alloc("comp-fuel", 3000), alloc("comp-fuel", 3000)), 22, bd(22), bd(25000));
        assertMoney(6000, line(merged, "comp-fuel").allocatedMonthly());
        assertMoney(6000, line(merged, "comp-fuel").effectiveMonthly());
    }

    @Test
    void uncappedHeadPassesThroughAndStaysTaxable() {
        // A null limit means no cap: the full 99,999 lands, and as an EARNING
        // head it is taxable (never exempt) regardless of amount.
        FbpCalculator.PlanComponent other = new FbpCalculator.PlanComponent(
                "comp-other", "OTHER", "EARNING", true, null, false);
        FbpCalculator.Result result = FbpCalculator.compute(List.of(other),
                List.of(alloc("comp-other", 99999)), 22, bd(22), bd(25000));
        assertMoney(99999, line(result, "comp-other").effectiveMonthly());
        assertFalse(line(result, "comp-other").exempt());
        assertMoney(99999, result.totalTaxableMonthly());
        assertMoney(0, result.totalExemptMonthly());
        // Allocations already exceed the basket: residual floors at 0.
        assertMoney(0, result.residualMonthly());
    }

    @Test
    void exemptionFollowsCategoryNotTaxableFlag() {
        // EARNING head flagged non-taxable: still taxable for FBP (its relief
        // is the engine's HRA/exemption machinery, not FBP's).
        // REIMBURSEMENT head mis-flagged taxable: still exempt (category wins).
        FbpCalculator.PlanComponent convNoTax = new FbpCalculator.PlanComponent(
                "comp-conv", "CONVEYANCE", "EARNING", false, bd(1600), false);
        FbpCalculator.PlanComponent fuelTaxable = new FbpCalculator.PlanComponent(
                "comp-fuel", "FUEL", "REIMBURSEMENT", true, bd(8000), false);
        FbpCalculator.Result result = FbpCalculator.compute(List.of(convNoTax, fuelTaxable),
                List.of(alloc("comp-conv", 1600), alloc("comp-fuel", 8000)), 22, bd(22), bd(25000));
        assertFalse(line(result, "comp-conv").exempt());
        assertTrue(line(result, "comp-fuel").exempt());
        assertMoney(1600, result.totalTaxableMonthly());
        assertMoney(8000, result.totalExemptMonthly());
        // The flags are still carried verbatim for payslip metadata.
        assertFalse(line(result, "comp-conv").taxable());
        assertTrue(line(result, "comp-fuel").taxable());
    }

    @Test
    void emptyAllocationsAndUnknownBasket() {
        // No choices: every head reads 0; with a known basket the whole basket
        // is residual-to-other-allowance; with an unknown (null) basket the
        // residual is 0 by definition (never guess a basket).
        FbpCalculator.Result known = FbpCalculator.compute(plan(), List.of(), 22, bd(22), bd(25000));
        assertEquals(5, known.lines().size());
        assertMoney(0, known.totalEffectiveMonthly());
        assertMoney(25000, known.residualMonthly());

        FbpCalculator.Result unknown = FbpCalculator.compute(plan(),
                List.of(alloc("comp-fuel", 8000)), 22, bd(22), null);
        assertMoney(0, unknown.basketMonthly());
        assertMoney(0, unknown.residualMonthly());
        assertMoney(8000, unknown.totalExemptMonthly());
    }

    @Test
    void brokenPlanAndDayRangesFailLoud() {
        // Restrict-override without a positive limit is a broken plan.
        FbpCalculator.PlanComponent broken = new FbpCalculator.PlanComponent(
                "comp-x", "X", "REIMBURSEMENT", false, null, true);
        assertThrows(IllegalArgumentException.class,
                () -> FbpCalculator.validatePlanComponents(List.of(broken)));
        // Duplicate head in the plan.
        assertThrows(IllegalArgumentException.class,
                () -> FbpCalculator.validatePlanComponents(List.of(fuel(), fuel())));
        // Negative limit.
        FbpCalculator.PlanComponent negative = new FbpCalculator.PlanComponent(
                "comp-y", "Y", "EARNING", true, bd(-5), false);
        assertThrows(IllegalArgumentException.class,
                () -> FbpCalculator.validatePlanComponents(List.of(negative)));
        // Day ranges (arrears-precedent fail-loud, never clamped).
        assertThrows(IllegalArgumentException.class,
                () -> FbpCalculator.compute(plan(), List.of(), 0, bd(0), bd(25000)));
        assertThrows(IllegalArgumentException.class,
                () -> FbpCalculator.compute(plan(), List.of(), 26, bd(27), bd(25000)));
        assertThrows(IllegalArgumentException.class,
                () -> FbpCalculator.compute(plan(), List.of(), 26, null, bd(25000)));
    }

    @Test
    void zeroPaidDaysProratesEverythingToZeroButKeepsFullMonthAmounts() {
        // LOP full month: effective (full-month) amounts stand for the
        // template override, prorated reads 0 — the engine would do the same.
        FbpCalculator.Result result = FbpCalculator.compute(plan(),
                List.of(alloc("comp-fuel", 8000)), 26, BigDecimal.ZERO, bd(25000));
        assertMoney(8000, line(result, "comp-fuel").effectiveMonthly());
        assertMoney(0, line(result, "comp-fuel").proratedMonthly());
        assertMoney(0, result.totalProratedExemptMonthly());
        assertMoney(17000, result.residualMonthly()); // 25000 - 8000
        assertMoney(0, result.proratedResidualMonthly());
    }
}
