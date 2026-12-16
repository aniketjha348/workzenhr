package com.workzenhr.modules.payroll.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of the {@code applySurcharge} / {@code applyRebate} describe blocks from
 * {@code payroll-engine.test.ts} (oracle values verbatim), plus
 * {@code progressiveTax}/{@code ptFor} cases derived by reading
 * {@code payroll-engine-tax.ts} against the shipped default slabs.
 */
class PayrollEngineTaxTest {

    private static BigDecimal bd(long v) {
        return CalculatorAssertions.bd(v);
    }

    // --- applySurcharge (payroll-engine.test.ts) ---

    @Test
    void surchargeNoneAtOrBelow50L() {
        var r = PayrollEngineTax.applySurcharge(bd(5000000), bd(1080000),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().slabs(),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().surchargeSlabs(), true);
        CalculatorAssertions.assertMoney(0, r.surcharge());
    }

    @Test
    void surcharge10PercentAt60L() {
        var r = PayrollEngineTax.applySurcharge(bd(6000000), bd(1380000),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().slabs(),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().surchargeSlabs(), true);
        CalculatorAssertions.assertMoney(138000, r.surcharge());
        CalculatorAssertions.assertMoney(1518000, r.tax());
    }

    @Test
    void surchargeMarginalReliefCapsTotalAt51L() {
        // TS comment: uncapped 1,110,000 + 10% = 1,221,000; cap = tax on ₹50L
        // (1,080,000) + ₹1,00,000 above threshold -> total 1,180,000.
        var noRelief = PayrollEngineTax.applySurcharge(bd(5100000), bd(1110000),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().slabs(),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().surchargeSlabs(), false);
        CalculatorAssertions.assertMoney(111000, noRelief.surcharge());
        CalculatorAssertions.assertMoney(1221000, noRelief.tax());

        var relief = PayrollEngineTax.applySurcharge(bd(5100000), bd(1110000),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().slabs(),
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().surchargeSlabs(), true);
        CalculatorAssertions.assertMoney(70000, relief.surcharge());
        CalculatorAssertions.assertMoney(1180000, relief.tax());
    }

    // --- applyRebate (payroll-engine.test.ts) ---

    @Test
    void rebateWipesTaxAtOrBelow12LNewRegimeLimit() {
        var a = PayrollEngineTax.applyRebate(bd(925000), bd(30000), bd(1200000), bd(60000), true);
        CalculatorAssertions.assertMoney(30000, a.rebate());
        CalculatorAssertions.assertMoney(0, a.tax());
        var b = PayrollEngineTax.applyRebate(bd(1200000), bd(60000), bd(1200000), bd(60000), true);
        CalculatorAssertions.assertMoney(60000, b.rebate());
        CalculatorAssertions.assertMoney(0, b.tax());
    }

    @Test
    void rebateMarginalReliefJustAbove12L() {
        var r = PayrollEngineTax.applyRebate(bd(1210000), bd(75000), bd(1200000), bd(60000), true);
        CalculatorAssertions.assertMoney(65000, r.rebate());
        CalculatorAssertions.assertMoney(10000, r.tax());
    }

    @Test
    void rebateNoReliefFarAboveAndOldRegimeCliff() {
        var far = PayrollEngineTax.applyRebate(bd(2000000), bd(200000), bd(1200000), bd(60000), true);
        CalculatorAssertions.assertMoney(0, far.rebate());
        CalculatorAssertions.assertMoney(200000, far.tax());
        var oldAt = PayrollEngineTax.applyRebate(bd(500000), bd(12500), bd(500000), bd(12500), false);
        CalculatorAssertions.assertMoney(12500, oldAt.rebate());
        CalculatorAssertions.assertMoney(0, oldAt.tax());
        var oldAbove = PayrollEngineTax.applyRebate(bd(510000), bd(14500), bd(500000), bd(12500), false);
        CalculatorAssertions.assertMoney(0, oldAbove.rebate());
        CalculatorAssertions.assertMoney(14500, oldAbove.tax());
    }

    // --- progressiveTax / ptFor (derived from payroll-engine-tax.ts + default slabs) ---

    @Test
    void progressiveTaxOnDefaultNewRegimeSlabs() {
        // Default slabs: 0% to 4L, 5% to 8L, 10% to 12L, ...
        // taxable 5L -> (5L-4L)*5% = 5,000. taxable 9L -> 4L*5% + 1L*10% = 30,000.
        List<TaxSlab> slabs = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.tds().slabs();
        CalculatorAssertions.assertMoney(0, PayrollEngineTax.progressiveTax(bd(400000), slabs));
        CalculatorAssertions.assertMoney(5000, PayrollEngineTax.progressiveTax(bd(500000), slabs));
        CalculatorAssertions.assertMoney(30000, PayrollEngineTax.progressiveTax(bd(900000), slabs));
        CalculatorAssertions.assertMoney(0, PayrollEngineTax.progressiveTax(bd(0), slabs));
        CalculatorAssertions.assertMoney(0, PayrollEngineTax.progressiveTax(bd(900000), List.of()));
    }

    @Test
    void ptForSlabBoundariesAndTopSlabFallback() {
        // payroll-engine.test.ts PT boundaries via the engine; ptFor is the lookup it uses.
        List<PtSlab> slabs = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.professionalTax().slabs();
        CalculatorAssertions.assertMoney(0, PayrollEngineTax.ptFor(bd(12000), slabs));
        CalculatorAssertions.assertMoney(150, PayrollEngineTax.ptFor(bd(12001), slabs));
        CalculatorAssertions.assertMoney(150, PayrollEngineTax.ptFor(bd(15000), slabs));
        CalculatorAssertions.assertMoney(200, PayrollEngineTax.ptFor(bd(15001), slabs));
        CalculatorAssertions.assertMoney(0, PayrollEngineTax.ptFor(bd(0), slabs));
        // Above the top configured slab -> top amount (TS comment in ptFor).
        List<PtSlab> truncated = List.of(
                new PtSlab(bd(12000), bd(0)), new PtSlab(bd(15000), bd(150)));
        CalculatorAssertions.assertMoney(150, PayrollEngineTax.ptFor(bd(50000), truncated));
        assertEquals(0, bd(0).compareTo(PayrollEngineTax.ptFor(bd(50000), List.of())));
    }
}
