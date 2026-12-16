package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Port of {@code tests/unit/tax-declarations.test.ts} (oracle values
 * verbatim): VERIFIED proofs override declared amounts per section, and
 * the tenant declaration lock (MM-DD at FY end) blocks after its date.
 */
class TaxDeclarationsTest {

    private static InvestmentProofLike proof(String section, long amount, String status) {
        return new InvestmentProofLike(section, bd(amount), status);
    }

    private static Map<String, BigDecimal> expected(Object... keyValues) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            out.put((String) keyValues[i], bd(((Number) keyValues[i + 1]).longValue()));
        }
        return out;
    }

    // --- effectiveDeclarations (tax-declarations.test.ts) ---

    @Test
    void verifiedProofsOverrideDeclaredAggregateForSection() {
        Map<String, BigDecimal> eff = TaxDeclarations.effectiveDeclarations(
                Map.of("80C", bd(150000), "80D", bd(25000)),
                List.of(proof("80C", 60000, "VERIFIED"), proof("80C", 30000, "VERIFIED")));
        assertEquals(expected("80C", 90000, "80D", 25000), eff);
    }

    @Test
    void submittedAndRejectedProofsDoNotOverride() {
        Map<String, BigDecimal> eff = TaxDeclarations.effectiveDeclarations(
                Map.of("80C", bd(150000)),
                List.of(proof("80C", 60000, "SUBMITTED"), proof("80C", 30000, "REJECTED")));
        assertEquals(expected("80C", 150000), eff);
    }

    @Test
    void sectionsWithoutVerifiedProofsKeepDeclaredValue() {
        Map<String, BigDecimal> eff = TaxDeclarations.effectiveDeclarations(
                Map.of("80C", bd(100000), "80D", bd(20000), "80G", bd(5000)),
                List.of(proof("80D", 12000, "VERIFIED")));
        assertEquals(expected("80C", 100000, "80D", 12000, "80G", 5000), eff);
    }

    @Test
    void verifiedProofsForUndeclaredSectionAreAdded() {
        Map<String, BigDecimal> eff = TaxDeclarations.effectiveDeclarations(
                Map.of("80D", bd(10000)),
                List.of(proof("80C", 50000, "VERIFIED")));
        assertEquals(expected("80D", 10000, "80C", 50000), eff);
    }

    @Test
    void clampsNegativeDeclaredAndVerifiedAmountsToZero() {
        Map<String, BigDecimal> eff = TaxDeclarations.effectiveDeclarations(
                Map.of("80C", bd(-100), "80D", bd(5000)),
                List.of(proof("80D", -2500, "VERIFIED")));
        assertEquals(expected("80C", 0, "80D", 0), eff);
    }

    @Test
    void doesNotMutateDeclaredInput() {
        Map<String, BigDecimal> declared = new LinkedHashMap<>();
        declared.put("80C", bd(150000));
        TaxDeclarations.effectiveDeclarations(declared, List.of(proof("80C", 10, "VERIFIED")));
        assertEquals(expected("80C", 150000), declared);
    }

    // --- derived by reading tax-declarations.ts ---

    @Test
    void derivedDeclarationSectionKeysAreTheEngineRecognisedKeys() {
        // Derived by reading DECLARATION_SECTION_KEYS (tax-declarations.ts:22-39).
        assertEquals(List.of(
                "80C", "80CCC", "80CCD1", "80CCD1B", "80CCD2", "80D", "80D_PARENTS",
                "80TTA", "80TTB", "80E", "HOME_LOAN_INTEREST", "80G",
                "80G_100_NOLIMIT", "80G_50_NOLIMIT", "80G_100_LIMIT", "80G_50_LIMIT"),
                TaxDeclarations.DECLARATION_SECTION_KEYS);
    }

    @Test
    void derivedZeroVerifiedProofStillOverridesLargerDeclaration() {
        // Derived by reading effectiveDeclarations (tax-declarations.ts:57-59):
        // presence in the verified map — not a positive sum — triggers the
        // override, so a VERIFIED proof of 0 replaces a 150000 declaration
        // with 0 (clampAmount(0) = 0 is still recorded in the map).
        Map<String, BigDecimal> eff = TaxDeclarations.effectiveDeclarations(
                Map.of("80C", bd(150000)),
                List.of(proof("80C", 0, "VERIFIED")));
        assertEquals(expected("80C", 0), eff);
    }

    @Test
    void derivedNullGuards() {
        // Java guards (TS would throw on Object.entries(undefined)): null
        // declarations/proofs behave as empty.
        assertEquals(Map.of(), TaxDeclarations.effectiveDeclarations(null, null));
        assertEquals(expected("80C", 150000),
                TaxDeclarations.effectiveDeclarations(Map.of("80C", bd(150000)), null));
    }

    // --- declarationLocked (tax-declarations.test.ts) ---

    @Test
    void locksOnlyAfterLockDateInFyEndYear() {
        // FY2026-27 ends 2027-03-31; lock "01-31" lands on 2027-01-31.
        assertFalse(TaxDeclarations.declarationLocked("01-31", "2026-27", "2027-01-31"));
        assertTrue(TaxDeclarations.declarationLocked("01-31", "2026-27", "2027-02-01"));
    }

    @Test
    void supportsFyEndLockDateItself() {
        assertFalse(TaxDeclarations.declarationLocked("03-31", "2026-27", "2027-03-31"));
        assertTrue(TaxDeclarations.declarationLocked("03-31", "2026-27", "2027-04-01"));
    }

    @Test
    void neverLocksWhenNoLockDateConfigured() {
        assertFalse(TaxDeclarations.declarationLocked(null, "2026-27", "2028-01-01"));
        assertFalse(TaxDeclarations.declarationLocked("", "2026-27", "2028-01-01"));
    }

    @Test
    void neverLocksForInvalidFinancialYearOrLockValue() {
        assertFalse(TaxDeclarations.declarationLocked("01-31", "2026/27", "2027-02-01"));
        assertFalse(TaxDeclarations.declarationLocked("01-31", "2026-28", "2027-02-01"));
        assertFalse(TaxDeclarations.declarationLocked("13-40", "2026-27", "2027-02-01"));
        assertFalse(TaxDeclarations.declarationLocked("Jan-31", "2026-27", "2027-02-01"));
    }

    // --- derived by reading declarationLocked (tax-declarations.ts:71-96) ---

    @Test
    void derivedInvalidTodayFormatNeverLocks() {
        // DATE_RE requires YYYY-MM-DD shape (tax-declarations.ts:73,89) —
        // a slash-formatted or null today never locks (null = Java guard).
        assertFalse(TaxDeclarations.declarationLocked("01-31", "2026-27", "2027/02/01"));
        assertFalse(TaxDeclarations.declarationLocked("01-31", "2026-27", null));
    }

    @Test
    void derivedLockValidationIsFormatOnlyDay31InAnyMonth() {
        // Derived by reading isValidLockDayMonth (tax-declarations.ts:75-80):
        // day 1..31 is accepted for EVERY month (no calendar validity), so
        // lock "02-31" is a real lock date string "2027-02-31" compared
        // lexicographically: 2027-03-01 is after it, 2027-02-15 is not.
        assertTrue(TaxDeclarations.declarationLocked("02-31", "2026-27", "2027-03-01"));
        assertFalse(TaxDeclarations.declarationLocked("02-31", "2026-27", "2027-02-15"));
    }

    @Test
    void derivedCenturyRolloverFinancialYearSuffix() {
        // Derived by reading the suffix check (tax-declarations.ts:93):
        // String(1999 + 1).slice(-2) is "00", so FY "1999-00" is valid and
        // its lock lands in end year 2000.
        assertTrue(TaxDeclarations.declarationLocked("01-31", "1999-00", "2000-02-01"));
        assertFalse(TaxDeclarations.declarationLocked("01-31", "1999-01", "2000-02-01"));
    }
}
