package com.workzenhr.modules.payroll.calculators;

/**
 * Port of the {@code wages50} section of {@code PayrollRuleConfig} in {@code types.ts}.
 * The 50% percent itself is fixed in code (see core), only the toggle is config.
 *
 * <p><b>Interim semantics (when enabled):</b> the PF wage base <em>and</em> the
 * ESI wage base are each floored at {@code round(0.5 × gross)}
 * ({@code max(componentFlagBase, floor)} in {@link PayrollEngineCore}). This is
 * the blunt aggregate form of the Labour-Codes "wages ≥ 50%" rule: the floor
 * amount a component-mode payslip needs is added back in aggregate, without a
 * per-component Always / Conditionally-Excluded / Exclude classification. The
 * denominator is gross earnings only — <em>not</em> total remuneration (gross +
 * employer EPF + employer NPS), and there is no conditional-pool spread cap, so
 * the floor can lift a base past what the conditionally-included components
 * alone would sum to. The full per-component classification needs a tri-state
 * field on the salary-component schema/API (today only boolean
 * {@code inPfWage}/{@code inEsiWage} flags exist) and is deferred — see the
 * Workstream-1 summary for the exact integration points.</p>
 *
 * <p><b>Default:</b> ON from FY 2026-27 (shipped default preset), OFF for
 * FY 2025-26 and earlier historical presets; a tenant-published toggle always
 * wins. See {@link StatutoryPresetsFy#wages50DefaultForFinancialYear(String)}.</p>
 */
public record Wages50Config(Boolean enabled) {

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    public Wages50Config overlayOn(Wages50Config base) {
        if (base == null) {
            return this;
        }
        return new Wages50Config(enabled != null ? enabled : base.enabled);
    }

    public Wages50Config withEnabled(Boolean v) {
        return new Wages50Config(v);
    }
}
