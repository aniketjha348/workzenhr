package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code TemplateComponentLineLike} from
 * {@code payroll-run-computation-components.server.ts}: one default-template
 * line flattened to the fields evaluation needs. {@code kind} is a
 * validator-constrained string domain; an unknown kind evaluates to 0 in
 * {@link SalaryComponents#evaluateComponentAmount} rather than throwing.
 * {@code formula} (Wave AC) carries the optional safe-DSL expression for
 * {@code FORMULA} lines - null for every other kind - and is passed through
 * the eight-arg constructor for back-compatibility.
 */
public record TemplateComponentLineLike(
        String key,
        String category,
        boolean isTaxable,
        boolean inPfWage,
        boolean inEsiWage,
        boolean inBonusWage,
        String kind,
        BigDecimal value,
        String formula) {

    public TemplateComponentLineLike(String key, String category, boolean isTaxable,
                                     boolean inPfWage, boolean inEsiWage, boolean inBonusWage,
                                     String kind, BigDecimal value) {
        this(key, category, isTaxable, inPfWage, inEsiWage, inBonusWage, kind, value, null);
    }
}
