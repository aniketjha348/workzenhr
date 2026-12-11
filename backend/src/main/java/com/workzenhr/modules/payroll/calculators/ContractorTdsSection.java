package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Contractor TDS section under Income-tax Act 2025 §393 (the former §194J),
 * as surfaced by Zoho Payroll contractor onboarding (ZOHO_GAP_ANALYSIS
 * Y14): Technical services 2%, Professional services 10%, or None.
 *
 * <p>Column values ({@code tds_section} in V22) keep the familiar 194J label
 * for continuity with TDS challans/returns that still speak of §194J, while
 * the current-law citation is §393. Rates here are fraction form (0.02 =
 * 2%) matching the employee-engine rate convention.</p>
 */
public enum ContractorTdsSection {

    NONE(BigDecimal.ZERO),
    TECHNICAL_194J(new BigDecimal("0.02")),
    PROFESSIONAL_194J(new BigDecimal("0.10"));

    private final BigDecimal rate;

    ContractorTdsSection(BigDecimal rate) {
        this.rate = rate;
    }

    /** Statutory flat rate for the section (fraction), before any per-contractor override. */
    public BigDecimal rate() {
        return rate;
    }

    /**
     * Parses a stored/API value case-insensitively; {@code null}/blank means
     * {@link #NONE} (no TDS deduction configured). Unknown values are a
     * caller validation problem, signalled with {@link IllegalArgumentException}.
     */
    public static ContractorTdsSection fromString(String value) {
        if (value == null || value.isBlank()) {
            return NONE;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown contractor TDS section: " + value, e);
        }
    }
}
