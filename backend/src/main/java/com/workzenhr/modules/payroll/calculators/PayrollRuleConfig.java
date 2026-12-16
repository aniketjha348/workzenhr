package com.workzenhr.modules.payroll.calculators;

/**
 * Port of {@code PayrollRuleConfig} in {@code types.ts} (the typed shape of the
 * opaque {@code PayrollRule.config} JSON TEXT on the Java entity). Any section
 * may be {@code null} in a partial/legacy config; {@code normalizeRuleConfig}
 * back-fills missing sections and fields from the FY preset / shipped default,
 * exactly as TS does. Unknown TS JSON keys (preserved by the TS spread) have no
 * Java record analogue and are dropped — see {@code PayrollEngineConfig}.
 */
public record PayrollRuleConfig(
        PfConfig pf,
        EsiConfig esi,
        ProfessionalTaxConfig professionalTax,
        TdsConfig tds,
        GratuityConfig gratuity,
        Wages50Config wages50,
        LwfConfig lwf,
        StatutoryBonusConfig statutoryBonus,
        PayrollProcessingConfig processing) {

    /** All sections absent — the Java analogue of a TS {@code {}} partial config. */
    public static PayrollRuleConfig empty() {
        return new PayrollRuleConfig(null, null, null, null, null, null, null, null, null);
    }

    public PayrollRuleConfig withPf(PfConfig v) {
        return new PayrollRuleConfig(v, esi, professionalTax, tds, gratuity, wages50, lwf, statutoryBonus, processing);
    }

    public PayrollRuleConfig withEsi(EsiConfig v) {
        return new PayrollRuleConfig(pf, v, professionalTax, tds, gratuity, wages50, lwf, statutoryBonus, processing);
    }

    public PayrollRuleConfig withProfessionalTax(ProfessionalTaxConfig v) {
        return new PayrollRuleConfig(pf, esi, v, tds, gratuity, wages50, lwf, statutoryBonus, processing);
    }

    public PayrollRuleConfig withTds(TdsConfig v) {
        return new PayrollRuleConfig(pf, esi, professionalTax, v, gratuity, wages50, lwf, statutoryBonus, processing);
    }

    public PayrollRuleConfig withGratuity(GratuityConfig v) {
        return new PayrollRuleConfig(pf, esi, professionalTax, tds, v, wages50, lwf, statutoryBonus, processing);
    }

    public PayrollRuleConfig withWages50(Wages50Config v) {
        return new PayrollRuleConfig(pf, esi, professionalTax, tds, gratuity, v, lwf, statutoryBonus, processing);
    }

    public PayrollRuleConfig withLwf(LwfConfig v) {
        return new PayrollRuleConfig(pf, esi, professionalTax, tds, gratuity, wages50, v, statutoryBonus, processing);
    }

    public PayrollRuleConfig withStatutoryBonus(StatutoryBonusConfig v) {
        return new PayrollRuleConfig(pf, esi, professionalTax, tds, gratuity, wages50, lwf, v, processing);
    }

    public PayrollRuleConfig withProcessing(PayrollProcessingConfig v) {
        return new PayrollRuleConfig(pf, esi, professionalTax, tds, gratuity, wages50, lwf, statutoryBonus, v);
    }
}
