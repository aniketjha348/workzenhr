package com.workzenhr.modules.payroll.calculators;

/**
 * Port of {@code SalaryComponentDefinition} in {@code salary-components.ts}:
 * a component definition with no persisted id/tenant — the shape the service
 * persists and template synthesis seeds from. {@code category} and
 * {@code defaultKind} are the TS string unions
 * ({@code EARNING|DEDUCTION|EMPLOYER_CONTRIBUTION|BENEFIT|REIMBURSEMENT|INFO}
 * and {@code FIXED|PERCENT_OF_BASIC|PERCENT_OF_GROSS}); they stay {@code String}
 * here exactly as {@link PayrollComponentLine#category()} does in P0, so an
 * unknown kind flows to the evaluator's TS default branch (0) instead of
 * failing to construct.
 */
public record SalaryComponentDefinition(
        String key,
        String name,
        String category,
        boolean isTaxable,
        boolean inPfWage,
        boolean inEsiWage,
        boolean inBonusWage,
        String defaultKind,
        int sortOrder) {
}
