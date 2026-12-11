package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Port of {@code tax-declarations.ts} (inventory P1 #21): pure helpers shared
 * by the declaration/proof workflow service and payroll-run computation.
 *
 * <p><b>Effective declarations:</b> a section carrying at least one VERIFIED
 * investment proof is overridden by the SUM of its verified proof amounts
 * (the reviewer's verified figure replaces the employee's raw declared
 * aggregate); sections without verified proofs keep the declared value;
 * SUBMITTED/REJECTED proofs never override. Amounts clamp at zero. The
 * engine still applies statutory per-section caps to the effective figures
 * (see {@link ChapterVIACalculator}), so an over-claimed verified total
 * cannot over-deduct.</p>
 *
 * <p><b>Lock date:</b> financial years run Apr–Mar, so FY "2026-27" ends
 * 2027-03-31; a tenant lock configured as "MM-DD" lands in that END year and
 * declarations lock once today ("YYYY-MM-DD") is strictly after it. Null/
 * invalid lock or invalid financial year never locks. Validation is
 * FORMAT-only exactly as TS (month 1–12, day 1–31 irrespective of month;
 * today only needs the YYYY-MM-DD shape) and the comparison is
 * lexicographic, matching TS string comparison.</p>
 *
 * <p>TODO (service layer, not ported): persisting declarations/proofs and
 * the lock submission workflow are DB-backed services; only these pure
 * aggregation/lock helpers live here.</p>
 */
public final class TaxDeclarations {

    /**
     * TS {@code DECLARATION_SECTION_KEYS}: declaration keys the engine
     * recognises — the only sections a proof may target (mirrors the
     * tax-profile UI fields plus the remaining engine keys).
     */
    public static final List<String> DECLARATION_SECTION_KEYS = List.of(
            "80C",
            "80CCC",
            "80CCD1",
            "80CCD1B",
            "80CCD2",
            "80D",
            "80D_PARENTS",
            "80TTA",
            "80TTB",
            "80E",
            "HOME_LOAN_INTEREST",
            "80G",
            "80G_100_NOLIMIT",
            "80G_50_NOLIMIT",
            "80G_100_LIMIT",
            "80G_50_LIMIT");

    private static final Pattern LOCK_DAY_MONTH_RE = Pattern.compile("^\\d{2}-\\d{2}$");
    private static final Pattern FINANCIAL_YEAR_RE = Pattern.compile("^(\\d{4})-(\\d{2})$");
    private static final Pattern DATE_RE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private TaxDeclarations() {
    }

    /** TS {@code clampAmount}: finite positive numbers only, else 0. */
    private static BigDecimal clampAmount(BigDecimal value) {
        return value != null && value.signum() > 0 ? value : BigDecimal.ZERO;
    }

    /**
     * TS {@code effectiveDeclarations(declarations, proofs)}: returns a new
     * map (the declared input is never mutated) with every declared value
     * clamped at zero, then each section that has at least one VERIFIED
     * proof replaced by the (clamped) sum of its verified amounts — presence
     * of a verified proof triggers the override even when that sum is zero.
     * Java guards: a {@code null} declarations map / proofs list is treated
     * as empty, and null proof entries / null sections are skipped (TS
     * would throw / key on "undefined").
     */
    public static Map<String, BigDecimal> effectiveDeclarations(
            Map<String, BigDecimal> declarations, List<InvestmentProofLike> proofs) {
        Map<String, BigDecimal> verifiedBySection = new LinkedHashMap<>();
        if (proofs != null) {
            for (InvestmentProofLike proof : proofs) {
                if (proof == null || !"VERIFIED".equals(proof.status()) || proof.section() == null) {
                    continue;
                }
                // Presence in the map (not a positive sum) is what triggers
                // the override: verified proofs totalling zero must still
                // replace a larger declaration (TS comment).
                verifiedBySection.merge(proof.section(), clampAmount(proof.amount()), BigDecimal::add);
            }
        }
        Map<String, BigDecimal> effective = new LinkedHashMap<>();
        if (declarations != null) {
            for (Map.Entry<String, BigDecimal> entry : declarations.entrySet()) {
                if (entry.getKey() == null) {
                    continue;
                }
                effective.put(entry.getKey(), clampAmount(entry.getValue()));
            }
        }
        for (Map.Entry<String, BigDecimal> entry : verifiedBySection.entrySet()) {
            effective.put(entry.getKey(), PayrollEngineShared.maxZero(entry.getValue()));
        }
        return Collections.unmodifiableMap(effective);
    }

    private static boolean isValidLockDayMonth(String lockDayMonth) {
        if (lockDayMonth == null || !LOCK_DAY_MONTH_RE.matcher(lockDayMonth).matches()) {
            return false;
        }
        int month = Integer.parseInt(lockDayMonth.substring(0, 2));
        int day = Integer.parseInt(lockDayMonth.substring(3, 5));
        return month >= 1 && month <= 12 && day >= 1 && day <= 31;
    }

    /**
     * TS {@code declarationLocked(lockDayMonth, financialYear, todayDateStr)}:
     * true iff a valid "MM-DD" lock exists, the financial year is a real
     * "YYYY-YY" pair (suffix = end year's last two digits), today has the
     * "YYYY-MM-DD" shape, and today is strictly after the lock date in the
     * FY end year (lexicographic string comparison). Never locks for a
     * null/invalid lock or financial year.
     */
    public static boolean declarationLocked(String lockDayMonth, String financialYear, String todayDateStr) {
        if (lockDayMonth == null || lockDayMonth.isEmpty() || !isValidLockDayMonth(lockDayMonth)) {
            return false;
        }
        if (financialYear == null || todayDateStr == null) {
            return false;
        }
        Matcher fy = FINANCIAL_YEAR_RE.matcher(financialYear);
        if (!fy.matches() || !DATE_RE.matcher(todayDateStr).matches()) {
            return false;
        }
        int startYear = Integer.parseInt(fy.group(1));
        // The two-digit suffix must be the end year's last two digits
        // (2026-27); anything else is not a financial year this codebase
        // produces.
        String endYear = String.valueOf(startYear + 1);
        String lastTwo = endYear.substring(endYear.length() - 2);
        if (!fy.group(2).equals(lastTwo)) {
            return false;
        }
        String lockDate = (startYear + 1) + "-" + lockDayMonth;
        // "YYYY-MM-DD" strings compare chronologically.
        return todayDateStr.compareTo(lockDate) > 0;
    }
}
