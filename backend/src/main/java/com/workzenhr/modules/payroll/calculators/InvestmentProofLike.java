package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code InvestmentProofLike} in {@code tax-declarations.ts}: the
 * fields of an investment proof that effective-declaration aggregation
 * reads. {@code status} is the TS string domain; only {@code "VERIFIED"}
 * overrides a declaration.
 */
public record InvestmentProofLike(String section, BigDecimal amount, String status) {
}
