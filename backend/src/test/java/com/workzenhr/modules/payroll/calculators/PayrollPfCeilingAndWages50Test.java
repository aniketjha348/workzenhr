package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertInvariants;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Workstream 1 (Zoho gap Y6a/Y8): EPF wage-ceiling currency and the interim
 * Labour-Codes wages-50% floor.
 *
 * <p>Design under test: FY presets are FY-keyed, but the ₹15,000 → ₹25,000
 * ceiling revision took effect mid-FY on 17 Sep 2026. FY 2025-26 (and earlier)
 * presets keep ₹15,000 so historical payslips are never rewritten; the
 * FY 2026-27 preset and the shipped default carry ₹25,000; and the
 * period-aware {@code normalizeRuleConfig(config, LocalDate)} resolves the
 * ceiling by pay-period start (₹15,000 for periods starting before 1 Oct 2026,
 * ₹25,000 from 1 Oct 2026 — the first full period after the notification).
 * Tenant-published ceilings/toggles always win.</p>
 *
 * <p>Wages-50% here is the interim blunt floor (option b):
 * {@code max(flagBase, round(0.5 × gross))} applied to both the PF and ESI
 * bases. It is <em>not</em> the Zoho per-component Always/Conditional/Exclude
 * spread (that needs a tri-state component field — see {@link Wages50Config});
 * these tests pin the interim behaviour exactly as implemented.</p>
 */
class PayrollPfCeilingAndWages50Test {

    private static PayrollRuleConfig fyConfig(String fy) {
        return PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), fy);
    }

    private static PayrollRuleConfig periodConfig(LocalDate payPeriodStart) {
        return PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), payPeriodStart);
    }

    private static PayslipComputation compute(SalaryInput salary, PayrollRuleConfig config) {
        return PayrollEngineCore.computePayslip(ComputePayslipInput.of(salary, config, 22, 22));
    }

    // --- preset / normalize ceiling resolution ---

    @Test
    void historicalFyPresetsKeep15000Ceiling() {
        assertMoney(15000, StatutoryPresetsFy.presetForFinancialYear("2024-25").orElseThrow()
                .pf().wageCeilingMonthly());
        assertMoney(15000, StatutoryPresetsFy.presetForFinancialYear("2025-26").orElseThrow()
                .pf().wageCeilingMonthly());
        assertMoney(15000, fyConfig("2025-26").pf().wageCeilingMonthly());
        assertFalse(fyConfig("2025-26").wages50().isEnabled());
    }

    @Test
    void fy2026_27PresetAndShippedDefaultCarry25000Ceiling() {
        assertMoney(25000, StatutoryPresetsFy.presetForFinancialYear("2026-27").orElseThrow()
                .pf().wageCeilingMonthly());
        assertMoney(25000, fyConfig("2026-27").pf().wageCeilingMonthly());
        assertTrue(fyConfig("2026-27").wages50().isEnabled());
        // Shipped default config is the FY 2026-27 vendor preset.
        assertMoney(25000, PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.pf().wageCeilingMonthly());
        assertTrue(PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.wages50().isEnabled());
    }

    @Test
    void periodAwareNormalizeResolvesMidFyCeilingByPayPeriodStart() {
        // FY 2026-27 pre-revision periods: ₹15,000 (wages-50% already ON: the
        // Codes wages rule is FY-based, the ceiling revision is period-based).
        PayrollRuleConfig april2026 = periodConfig(LocalDate.of(2026, 4, 1));
        assertMoney(15000, april2026.pf().wageCeilingMonthly());
        assertTrue(april2026.wages50().isEnabled());
        assertMoney(15000, periodConfig(LocalDate.of(2026, 9, 1)).pf().wageCeilingMonthly());
        // First full period after 17 Sep 2026 onward: ₹25,000.
        assertMoney(25000, periodConfig(LocalDate.of(2026, 10, 1)).pf().wageCeilingMonthly());
        assertMoney(25000, periodConfig(LocalDate.of(2026, 12, 1)).pf().wageCeilingMonthly());
        assertMoney(25000, periodConfig(LocalDate.of(2027, 3, 1)).pf().wageCeilingMonthly());
        // FY 2025-26 period: historical ceiling and floor OFF.
        PayrollRuleConfig march2026 = periodConfig(LocalDate.of(2026, 3, 1));
        assertMoney(15000, march2026.pf().wageCeilingMonthly());
        assertFalse(march2026.wages50().isEnabled());
    }

    @Test
    void payPeriodCeilingHelperBoundaries() {
        assertMoney(15000, StatutoryPresetsFy.pfWageCeilingForPayPeriodStarting(LocalDate.of(2026, 9, 1)));
        // The notification date itself is mid-period: September stays ₹15,000.
        assertMoney(15000, StatutoryPresetsFy.pfWageCeilingForPayPeriodStarting(
                StatutoryPresetsFy.PF_CEILING_25000_EFFECTIVE_FROM));
        assertMoney(25000, StatutoryPresetsFy.pfWageCeilingForPayPeriodStarting(LocalDate.of(2026, 10, 1)));
        assertMoney(15000, StatutoryPresetsFy.pfWageCeilingForPayPeriodStarting(LocalDate.of(2026, 3, 31)));
        assertMoney(25000, StatutoryPresetsFy.pfWageCeilingForPayPeriodStarting(LocalDate.of(2027, 4, 1)));
    }

    @Test
    void tenantPublishedCeilingAndToggleAlwaysWin() {
        PayrollRuleConfig tenant = PayrollRuleConfig.empty()
                .withPf(new PfConfig(true, bd("0.12"), bd("0.12"), bd(18000)))
                .withWages50(new Wages50Config(false));
        assertMoney(18000, PayrollEngineConfig.normalizeRuleConfig(tenant, LocalDate.of(2026, 10, 1))
                .pf().wageCeilingMonthly());
        assertMoney(18000, PayrollEngineConfig.normalizeRuleConfig(tenant, LocalDate.of(2026, 4, 1))
                .pf().wageCeilingMonthly());
        assertFalse(PayrollEngineConfig.normalizeRuleConfig(tenant, LocalDate.of(2026, 10, 1))
                .wages50().isEnabled());
        assertFalse(fyConfigWithTenantToggleOff().wages50().isEnabled());
    }

    private static PayrollRuleConfig fyConfigWithTenantToggleOff() {
        return PayrollEngineConfig.normalizeRuleConfig(
                PayrollRuleConfig.empty().withWages50(new Wages50Config(false)), "2026-27");
    }

    // --- payslip-level ceiling behaviour (EPS capped, EDLI on capped wage) ---

    private static final SalaryInput SALARY_70K = sal(50000, 20000, 0, 0);

    @Test
    void fy2025_26PayslipStillUses15000Ceiling() {
        // Task 10 (C1): basic 50,000 + HRA 20,000, FY25-26 ceiling 15,000,
        // wages-50 OFF, PT 200 (top slab in this config). pfWages =
        // min(50,000, 15,000) = 15,000; shares 12% × 15,000 = 1,800 each;
        // EPS wages 15,000; EDLI 0.5% × 15,000 = 75; TDS 0 (annual gross
        // 840,000 − 75,000 std = 765,000 ≤ 12L rebate limit, fully rebated).
        // net = 70,000 − 1,800 − 200 = 68,000.
        PayslipComputation c = compute(SALARY_70K, fyConfig("2025-26"));
        assertInvariants(c);
        assertMoney(70000, c.gross());
        assertMoney(15000, c.pfWages());
        assertMoney(15000, c.epsWages());
        assertMoney(1800, c.pfEmployee());
        assertMoney(1800, c.employerPf());
        assertMoney(75, c.edli()); // 0.5% of ₹15,000
        assertMoney(68000, c.net());
    }

    @Test
    void oct2026PayslipUses25000CeilingEpsAndEdliTrackIt() {
        // Same ₹70,000 gross from 1 Oct 2026: ceiling 25,000 → pfWages/EPS
        // wages 25,000, shares 12% × 25,000 = 3,000, EDLI 125. TDS 0 and PT
        // 200 as above → net = 70,000 − 3,000 − 200 = 66,800.
        PayslipComputation c = compute(SALARY_70K, periodConfig(LocalDate.of(2026, 10, 1)));
        assertInvariants(c);
        assertMoney(70000, c.gross());
        assertMoney(25000, c.pfWages());
        assertMoney(25000, c.epsWages());
        assertMoney(3000, c.pfEmployee());
        assertMoney(3000, c.employerPf());
        assertMoney(125, c.edli()); // 0.5% of ₹25,000
        assertMoney(66800, c.net());
    }

    @Test
    void sep2026PeriodPayslipStaysAt15000Ceiling() {
        // September 2026 period starts before the 1 Oct 2026 revision: the
        // ₹15,000 ceiling still governs pfWages/EPS/EDLI (1,800/share, EDLI 75).
        PayslipComputation c = compute(SALARY_70K, periodConfig(LocalDate.of(2026, 9, 1)));
        assertMoney(15000, c.pfWages());
        assertMoney(1800, c.pfEmployee());
        assertMoney(15000, c.epsWages());
        assertMoney(75, c.edli());
    }

    @Test
    void zeroCeilingIsUncappedEscapeHatchForPfShares() {
        // Task 10 (C1) escape hatch: a tenant-published ceiling of 0 (or null,
        // before normalize back-fill) leaves pfWages uncapped — 12% of the full
        // ₹50,000 = 6,000/share. EPS wages stay exactly as today
        // (min(pfWages, orZero(ceiling)) = 0, EDLI 0) — see engine comment.
        PayrollRuleConfig uncapped = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG
                .withPf(PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG.pf().withWageCeilingMonthly(BigDecimal.ZERO));
        PayslipComputation c = compute(sal(50000), uncapped);
        assertMoney(50000, c.pfWages());
        assertMoney(6000, c.pfEmployee());
        assertMoney(6000, c.employerPf());
        assertMoney(0, c.epsWages());
        assertMoney(0, c.edli());
    }

    @Test
    void belowCeilingWagesUnaffectedByRevision() {
        // PF wage ₹10,000 < both ceilings: EPS/EDLI track the actual wage.
        PayslipComputation fy25 = compute(sal(10000), fyConfig("2025-26"));
        PayslipComputation oct26 = compute(sal(10000), periodConfig(LocalDate.of(2026, 10, 1)));
        assertMoney(10000, fy25.epsWages());
        assertMoney(10000, oct26.epsWages());
        assertMoney(50, fy25.edli());
        assertEquals(0, fy25.edli().compareTo(oct26.edli()));
        assertEquals(0, fy25.net().compareTo(oct26.net()));
    }

    // --- oracle preservation under the new defaults ---

    @Test
    void legacyPayslipNowCapsPfAt25000CeilingDec2026() {
        // Task 10 (C1) re-derivation (was the 43,800 uncapped oracle): basic-only
        // ₹50,000, Dec-2026 ceiling ₹25,000, wages-50 floor ₹25,000 (50% × gross)
        // does not exceed basic. pfWages = min(50,000, 25,000) = 25,000 → PF
        // 3,000; PT 200; TDS 0 (annual 600,000 − 75,000 = 525,000 ≤ 12L rebate).
        // net = 50,000 − 3,000 − 200 = 46,800.
        PayslipComputation c = compute(sal(50000), periodConfig(LocalDate.of(2026, 12, 1)));
        assertInvariants(c);
        assertMoney(50000, c.gross());
        assertMoney(25000, c.pfWages());
        assertMoney(3000, c.pfEmployee());
        assertMoney(200, c.professionalTax());
        assertMoney(46800, c.net());
        assertMoney(25000, c.epsWages());
        assertMoney(125, c.edli());
    }

    @Test
    void templatePayslipNowCapsPfAt25000CeilingDec2026() {
        // Task 10 (C1) re-derivation (was 67,800 uncapped): BASIC ₹50,000 (in PF
        // wage), HRA ₹20,000, other ₹5,000, canteen deduction ₹1,000 → gross
        // ₹75,000. pfWages = min(50,000, 25,000 Dec-2026 ceiling) = 25,000 →
        // PF 3,000; deductions = 3,000 PF + 200 PT + 1,000 canteen = 4,200;
        // TDS 0 (annual 900,000 − 75,000 = 825,000 ≤ 12L rebate).
        // net = 75,000 − 4,200 = 70,800.
        List<PayrollComponentLine> lines = List.of(
                PayrollComponentLine.earning("BASIC", bd(50000), true, true, true),
                PayrollComponentLine.earning("HRA", bd(20000), false, true, false),
                PayrollComponentLine.earning("OTHER_ALLOWANCES", bd(5000), false, true, true),
                new PayrollComponentLine("CANTEEN", "DEDUCTION", bd(1000), false, false, false, false));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(50000), periodConfig(LocalDate.of(2026, 12, 1)), 22, 22)
                        .withComponents(lines));
        assertInvariants(c);
        assertMoney(75000, c.gross());
        assertMoney(25000, c.pfWages()); // capped; wages-50 floor ₹37,500 also capped away
        assertMoney(3000, c.pfEmployee());
        assertMoney(1000, c.otherDeductions());
        assertMoney(70800, c.net());
    }

    // --- wages-50% floor: PF (interim blunt floor) ---

    private static final SalaryInput LOW_BASIC_80K = sal(20000, 30000, 20000, 10000);

    @Test
    void wages50FloorOnByDefaultInFy2026_27OffInFy2025_26() {
        // Task 10 (C1): floor lifts pfBaseWages to ₹40,000 (ON) / ₹20,000 (OFF),
        // then the ceiling caps pfWages at ₹25,000 (Oct-2026) / ₹15,000 (FY25-26):
        // PF 3,000 / 1,800; net 80,000 − PF − 200 PT (TDS 0, rebate) = 76,800 /
        // 78,000; difference = 1,200.
        PayslipComputation on = compute(LOW_BASIC_80K, periodConfig(LocalDate.of(2026, 10, 1)));
        assertInvariants(on);
        assertMoney(80000, on.gross());
        assertMoney(25000, on.pfWages()); // min(max(₹20,000, 50% × ₹80,000), ₹25,000)
        assertMoney(3000, on.pfEmployee());
        assertMoney(25000, on.epsWages());
        assertMoney(125, on.edli());
        assertMoney(76800, on.net()); // 80,000 − 3,000 PF − 200 PT

        PayslipComputation off = compute(LOW_BASIC_80K, fyConfig("2025-26"));
        assertMoney(15000, off.pfWages()); // min(₹20,000, ₹15,000 ceiling)
        assertMoney(1800, off.pfEmployee());
        assertMoney(15000, off.epsWages());
        assertMoney(75, off.edli());
        assertEquals(0, off.net().subtract(on.net()).compareTo(bd(1200)));
    }

    // --- wages-50% floor: ESI (same interim floor, symmetric) ---

    @Test
    void wages50FloorLiftsEsiBaseInComponentMode() {
        // BASIC ₹10,000 is the only ESI-flagged line; SPECIAL (₹21,000) is
        // excluded from both wage bases. Floor = 50% × gross ₹31,000 = ₹15,500.
        List<PayrollComponentLine> lines = List.of(
                PayrollComponentLine.earning("BASIC", bd(10000), true, true, true),
                PayrollComponentLine.earning("SPECIAL_ALLOWANCE", bd(21000), false, false, false));
        PayrollRuleConfig on = periodConfig(LocalDate.of(2026, 10, 1));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(10000), on, 22, 22).withComponents(lines));
        // No assertInvariants here: SPECIAL_ALLOWANCE is not one of the four
        // legacy buckets, so gross (₹31,000) exceeds basic+hra+allowances+
        // variablePay by design in component mode.
        assertMoney(31000, c.gross());
        assertMoney(15500, c.pfWages());
        assertMoney(1860, c.pfEmployee());
        assertMoney(78, c.edli()); // round(15,500 × 0.5%) = round(77.5) = 78
        assertMoney(15500, c.esiWages());
        assertMoney(117, c.esiEmployee()); // ceil(15,500 × 0.75% = 116.25)
        assertMoney(504, c.employerEsi()); // ceil(15,500 × 3.25% = 503.75)
        assertMoney(28823, c.net()); // 31,000 − 1,860 − 117 − 200 PT
    }

    @Test
    void wages50FloorPushingEsiOverThresholdPaysNoEsi() {
        // Floor = 50% × ₹50,000 = ₹25,000 > ₹21,000 threshold → no ESI at all,
        // even though the raw ESI flag sum (₹10,000) is under the threshold.
        List<PayrollComponentLine> lines = List.of(
                PayrollComponentLine.earning("BASIC", bd(10000), true, true, true),
                PayrollComponentLine.earning("SPECIAL_ALLOWANCE", bd(40000), false, false, false));
        PayrollRuleConfig on = periodConfig(LocalDate.of(2026, 10, 1));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(10000), on, 22, 22).withComponents(lines));
        assertMoney(50000, c.gross());
        assertMoney(25000, c.pfWages());
        assertMoney(3000, c.pfEmployee());
        assertMoney(0, c.esiWages());
        assertMoney(0, c.esiEmployee());
        assertMoney(0, c.employerEsi());
    }

    @Test
    void wages50FloorIsNoOpForLegacyEsiBase() {
        // Legacy mode: esiBase == gross, so max(gross, 50% × gross) == gross.
        PayslipComputation c = compute(sal(15000, 6000, 0, 0), periodConfig(LocalDate.of(2026, 10, 1)));
        assertInvariants(c);
        assertMoney(21000, c.esiWages());
        assertMoney(158, c.esiEmployee());
        assertMoney(683, c.employerEsi());
        assertMoney(18842, c.net());
    }

    @Test
    void wages50ExplicitOffRestoresFlagSumBases() {
        List<PayrollComponentLine> lines = List.of(
                PayrollComponentLine.earning("BASIC", bd(10000), true, true, true),
                PayrollComponentLine.earning("SPECIAL_ALLOWANCE", bd(21000), false, false, false));
        PayrollRuleConfig off = periodConfig(LocalDate.of(2026, 10, 1))
                .withWages50(new Wages50Config(false));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(10000), off, 22, 22).withComponents(lines));
        assertMoney(10000, c.pfWages());
        assertMoney(10000, c.esiWages());
        assertMoney(75, c.esiEmployee());
    }
}
