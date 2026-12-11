package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Port of {@code tests/unit/chapter-vi-a.test.ts} (oracle values verbatim).
 * This calculator is inventory P1, ported in this wave only as the P0 core's
 * TDS dependency (see {@code ChapterVIACalculator} javadoc);
 * {@code payroll-chapter-via-regime.test.ts} and tax-declaration cases remain
 * with the P1 wave.
 */
class ChapterVIACalculatorTest {

    private static Map<String, BigDecimal> bySection(ChapterVIAResult r) {
        var out = new java.util.HashMap<String, BigDecimal>();
        for (ChapterVIALine l : r.lines()) {
            out.put(l.section(), l.allowed());
        }
        return out;
    }

    private static ChapterVIAResult compute(Map<String, BigDecimal> declarations, ChapterVIAOptions options) {
        return ChapterVIACalculator.computeChapterVIADeductions(declarations, options);
    }

    private static BigDecimal allowed(Map<String, BigDecimal> sections, String key) {
        return sections.getOrDefault(key, BigDecimal.ZERO);
    }

    @Test
    void oldRegime80cAggregateShared() {
        var r = compute(Map.of("80C", bd(120000), "80CCC", bd(50000), "80CCD1", bd(30000)),
                ChapterVIAOptions.of("OLD"));
        assertMoney(150000, r.allowed());
        var s = bySection(r);
        assertMoney(120000, allowed(s, "80C"));
        assertMoney(30000, allowed(s, "80CCC"));
        assertMoney(0, allowed(s, "80CCD1"));
    }

    @Test
    void oldRegime80ccd1bSeparateFromAggregate() {
        var r = compute(Map.of("80C", bd(150000), "80CCD1B", bd(50000)), ChapterVIAOptions.of("OLD"));
        assertMoney(200000, r.allowed());
        assertMoney(50000, allowed(bySection(r), "80CCD1B"));
    }

    @Test
    void section80ccd1bCappedAt50000() {
        var r = compute(Map.of("80CCD1B", bd(80000)), ChapterVIAOptions.of("OLD"));
        assertMoney(50000, allowed(bySection(r), "80CCD1B"));
    }

    @Test
    void section80dSelfCapDependsOnSenior() {
        assertMoney(25000, allowed(bySection(compute(Map.of("80D", bd(60000)),
                ChapterVIAOptions.of("OLD"))), "80D"));
        assertMoney(50000, allowed(bySection(compute(Map.of("80D", bd(60000)),
                ChapterVIAOptions.of("OLD").withIsSeniorSelf(true))), "80D"));
    }

    @Test
    void section80tta80ttbMutuallyExclusiveByAge() {
        var young = bySection(compute(Map.of("80TTA", bd(12000), "80TTB", bd(40000)),
                ChapterVIAOptions.of("OLD")));
        assertMoney(10000, allowed(young, "80TTA"));
        assertMoney(0, allowed(young, "80TTB"));
        var senior = bySection(compute(Map.of("80TTA", bd(12000), "80TTB", bd(40000)),
                ChapterVIAOptions.of("OLD").withIsSeniorSelf(true)));
        assertMoney(0, allowed(senior, "80TTA"));
        assertMoney(40000, allowed(senior, "80TTB"));
    }

    @Test
    void newRegimeProhibitsEverythingExceptEmployerNps() {
        var r = compute(Map.of(
                "80C", bd(150000), "80D", bd(25000), "80CCD1B", bd(50000), "80CCD2", bd(20000)),
                ChapterVIAOptions.of("NEW").withBasicPlusDAAnnual(bd(600000)));
        assertMoney(20000, r.allowed());
        var s = bySection(r);
        assertMoney(0, allowed(s, "80C"));
        assertMoney(0, allowed(s, "80D"));
        assertMoney(0, allowed(s, "80CCD1B"));
        assertMoney(20000, allowed(s, "80CCD2"));
    }

    @Test
    void employerNpsCappedAt10PercentOfBasicPlusDa14PercentGovt() {
        var priv = compute(Map.of("80CCD2", bd(100000)),
                ChapterVIAOptions.of("OLD").withBasicPlusDAAnnual(bd(600000)));
        assertMoney(60000, allowed(bySection(priv), "80CCD2"));
        var govt = compute(Map.of("80CCD2", bd(100000)),
                ChapterVIAOptions.of("OLD").withBasicPlusDAAnnual(bd(600000)).withIsGovernmentEmployee(true));
        assertMoney(84000, allowed(bySection(govt), "80CCD2"));
    }

    @Test
    void homeLoanInterestCappedAt2L80eUncapped() {
        var r = compute(Map.of("HOME_LOAN_INTEREST", bd(350000), "80E", bd(90000)),
                ChapterVIAOptions.of("OLD"));
        var s = bySection(r);
        assertMoney(200000, allowed(s, "HOME_LOAN_INTEREST"));
        assertMoney(90000, allowed(s, "80E"));
    }

    @Test
    void unknownKeysAndInvalidValuesIgnored() {
        var r = compute(Map.of("MYSTERY", bd(99999), "80C", bd(-5)), ChapterVIAOptions.of("OLD"));
        assertMoney(0, r.allowed());
        assertEquals(0, r.lines().size());
    }

    @Test
    void tenantCapsOverrideShippedPreset() {
        ChapterVIACaps tenantCaps = ChapterVIACaps.CHAPTER_VIA_CAPS.withSection80CAggregate(bd(200000));
        var r = compute(Map.of("80C", bd(300000)),
                ChapterVIAOptions.of("OLD").withCaps(tenantCaps));
        assertMoney(200000, r.allowed());
    }

    @Test
    void section80g50WithLimitCappedAt10PercentOfAgti() {
        // GTI ₹10L − 80C ₹1.5L = AGTI ₹8.5L; qualifying limit 10% = ₹85,000; 50% → ₹42,500.
        var r = compute(Map.of("80C", bd(150000), "80G_50_LIMIT", bd(200000)),
                ChapterVIAOptions.of("OLD").withGrossTotalIncomeAnnual(bd(1000000)));
        assertMoney(42500, allowed(bySection(r), "80G"));
    }

    @Test
    void section80g100NoLimitFullyAllowed() {
        var r = compute(Map.of("80G_100_NOLIMIT", bd(200000)),
                ChapterVIAOptions.of("OLD").withGrossTotalIncomeAnnual(bd(1000000)));
        assertMoney(200000, allowed(bySection(r), "80G"));
    }

    @Test
    void section80g100WithLimitRespects10PercentAgti() {
        var r = compute(Map.of("80G_100_LIMIT", bd(200000)),
                ChapterVIAOptions.of("OLD").withGrossTotalIncomeAnnual(bd(1000000)));
        assertMoney(100000, allowed(bySection(r), "80G"));
    }

    @Test
    void legacyBare80gDefaultsTo50WithLimit() {
        var r = compute(Map.of("80G", bd(200000)),
                ChapterVIAOptions.of("OLD").withGrossTotalIncomeAnnual(bd(1000000)));
        assertMoney(50000, allowed(bySection(r), "80G"));
    }

    @Test
    void section80gProhibitedInNewRegime() {
        var r = compute(Map.of("80G_100_NOLIMIT", bd(100000)),
                ChapterVIAOptions.of("NEW").withGrossTotalIncomeAnnual(bd(1000000)));
        assertMoney(0, allowed(bySection(r), "80G"));
    }

    @Test
    void section80gWithoutGtiAppliesOnlyPercentage() {
        var r = compute(Map.of("80G_50_LIMIT", bd(200000)), ChapterVIAOptions.of("OLD"));
        assertMoney(100000, allowed(bySection(r), "80G"));
    }

    @Test
    void eightyGtiEngineCaseAllowedAmount() {
        // Engine half of payroll-engine.test.ts 80G case, asserted at the
        // calculator level: GTI ₹8,87,600 (see PayrollEngineCoreTest), legacy
        // 80G 50%-with-limit ₹1,00,000 → allowed ₹44,380.
        var r = compute(Map.of("80G", bd(100000)),
                ChapterVIAOptions.of("OLD").withGrossTotalIncomeAnnual(bd(887600)));
        assertMoney(44380, allowed(bySection(r), "80G"));
    }

    // --- age helpers (chapter-vi-a.test.ts) ---

    @Test
    void seniorAndVerySeniorBirthdaysInclusive() {
        assertFalse(ChapterVIACalculator.isSeniorCitizen("1966-05-10", "2026-05-09"));
        assertTrue(ChapterVIACalculator.isSeniorCitizen("1966-05-10", "2026-05-10"));
        assertFalse(ChapterVIACalculator.isSeniorCitizen(null, "2026-05-10"));
        assertFalse(ChapterVIACalculator.isSeniorCitizen("not-a-date", "2026-05-10"));
        assertFalse(ChapterVIACalculator.isVerySeniorCitizen("1946-05-10", "2026-05-09"));
        assertTrue(ChapterVIACalculator.isVerySeniorCitizen("1946-05-10", "2026-05-10"));
        assertFalse(ChapterVIACalculator.isVerySeniorCitizen(null, "2026-05-10"));
    }

    @Test
    void ageBandAndSlabsForAgeBand() {
        assertEquals(AgeBand.GENERAL, ChapterVIACalculator.ageBandFor("1990-01-01", "2026-03-31"));
        assertEquals(AgeBand.SENIOR, ChapterVIACalculator.ageBandFor("1966-03-31", "2026-03-31"));
        assertEquals(AgeBand.SENIOR, ChapterVIACalculator.ageBandFor("1946-04-01", "2026-03-31"));
        assertEquals(AgeBand.VERY_SENIOR, ChapterVIACalculator.ageBandFor("1946-03-31", "2026-03-31"));
        assertEquals(AgeBand.GENERAL, ChapterVIACalculator.ageBandFor(null, "2026-03-31"));

        List<TaxSlab> oldSlabs = List.of(
                new TaxSlab(bd(250000), bd("0")),
                new TaxSlab(bd(500000), bd("0.05")),
                new TaxSlab(bd(1000000), bd("0.2")),
                new TaxSlab(bd("9007199254740991"), bd("0.3")));
        var senior = ChapterVIACalculator.slabsForAgeBand(oldSlabs, AgeBand.SENIOR);
        assertEquals(0, bd(300000).compareTo(senior.get(0).upToAnnualIncome()));
        assertEquals(0, bd("0").compareTo(senior.get(0).rate()));
        assertEquals(4, senior.size());
        var verySenior = ChapterVIACalculator.slabsForAgeBand(oldSlabs, AgeBand.VERY_SENIOR);
        assertEquals(0, bd(500000).compareTo(verySenior.get(0).upToAnnualIncome()));
        assertEquals(3, verySenior.size()); // 5% slab to ₹5L subsumed by nil band
        assertEquals(oldSlabs, ChapterVIACalculator.slabsForAgeBand(oldSlabs, AgeBand.GENERAL));
    }

    // --- applyRebate special-rate exclusion (chapter-vi-a.test.ts) ---

    @Test
    void rebateSpecialRateIncomeExcludedFromThreshold() {
        // Total income 12.5L, of which 1L special-rate: normal income 11.5L is
        // inside the 12L limit, so the full ₹60,000 rebate applies (TS oracle).
        var withSpecial = PayrollEngineTax.applyRebate(
                bd(1250000), bd(75000), bd(1200000), bd(60000), true, bd(100000));
        assertMoney(60000, withSpecial.rebate());
        // Without the exclusion, marginal relief caps tax at income above the
        // limit: min(75000, 1250000−1200000)=50000 tax, rebate 25000
        // (derived by reading applyRebate in payroll-engine-tax.ts).
        var withoutSpecial = PayrollEngineTax.applyRebate(
                bd(1250000), bd(75000), bd(1200000), bd(60000), true, bd(0));
        assertMoney(25000, withoutSpecial.rebate());
        assertTrue(withoutSpecial.rebate().compareTo(bd(60000)) < 0);
    }
}
