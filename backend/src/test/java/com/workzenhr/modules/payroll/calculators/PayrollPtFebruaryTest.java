package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;

import org.junit.jupiter.api.Test;

/**
 * Port of {@code payroll-pt-february.test.ts} (engine cases) and the
 * PT February/annual-cap describe block in {@code payroll-engine.test.ts}
 * (oracle values verbatim). The {@code ptForPreset} cases from the same TS
 * file live in {@code StatutoryPresetsTest}.
 */
class PayrollPtFebruaryTest {

    private static final PayrollRuleConfig CONFIG = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG
            .withProfessionalTax(PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.professionalTax()
                    .withSlabs(java.util.List.of(
                            new PtSlab(bd(12000), bd(0)),
                            new PtSlab(bd(15000), bd(150)),
                            new PtSlab(bd(999999999), bd(200))))
                    .withFebruaryAmount(bd(300))
                    .withAnnualCap(bd(2500)));

    private static java.math.BigDecimal pt(long basic, Integer periodMonth, Long ytdPt) {
        ComputePayslipInput input = ComputePayslipInput.of(sal(basic), CONFIG, 22, 22)
                .withPeriodMonth(periodMonth);
        if (ytdPt != null) {
            input = input.withYtd(YtdContext.of(bd(0), bd(0), 12).withPt(bd(ytdPt)));
        }
        return PayrollEngineCore.computePayslip(input).professionalTax();
    }

    @Test
    void februaryAmountNotChargedWhenSlabNil() {
        assertMoney(0, pt(5000, 2, null));
    }

    @Test
    void februaryAmountDoesNotReplaceMiddleBand() {
        assertMoney(150, pt(13000, 2, null));
        assertMoney(150, pt(13000, 3, null));
    }

    @Test
    void februaryAmountAppliesToTopBand() {
        assertMoney(300, pt(50000, 2, null));
        assertMoney(200, pt(50000, 3, null));
        // No periodMonth → slab amount (back-compat, payroll-engine.test.ts).
        assertMoney(200, pt(50000, null, null));
    }

    @Test
    void annualCapTruesUpAgainstYtdPt() {
        assertMoney(100, pt(50000, 2, 2400L));
        assertMoney(0, pt(50000, 2, 2500L));
    }

    @Test
    void annualCapHeadroomExactAndExhaustedFromEngineTest() {
        // payroll-engine.test.ts: Feb with ytdPt 2200 -> exactly 300 at cap headroom.
        assertMoney(300, pt(50000, 2, 2200L));
        // March with ytdPt 2500 -> cap exhausted 0.
        assertMoney(0, pt(50000, 3, 2500L));
    }

    @Test
    void withoutFebruaryOrCapSlabAlwaysApplies() {
        // payroll-engine.test.ts: default config in February with large ytdPt
        // still deducts the ₹200 slab (no februaryAmount/annualCap configured).
        ComputePayslipInput input = ComputePayslipInput.of(
                sal(50000), PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22)
                .withPeriodMonth(2)
                .withYtd(YtdContext.of(bd(0), bd(0), 12).withPt(bd(99999)));
        assertMoney(200, PayrollEngineCore.computePayslip(input).professionalTax());
    }
}
