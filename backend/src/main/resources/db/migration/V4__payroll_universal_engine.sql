-- =============================================================================
-- WorkZenHR -- V4: Universal Configurable Payroll Engine completion (Wave AC)
-- =============================================================================
-- Additive only. V1__baseline.sql (frozen), V2__tenant_rls.sql and
-- V3__composite_fk_normalisation.sql are untouched. Every column below is
-- nullable, so existing rows and the RLS policies/composite FKs from V2/V3
-- need no change: new columns inherit the owning table's existing policy.
--
-- What this migration adds (all payroll tables already RLS-enabled in V2):
--   payroll_salary_structures.template_id / .ctc_monthly
--       Per-employee salary-template link + explicit monthly CTC basis.
--       Composite FK -> payroll_salary_templates (unique index
--       uq_payroll_salary_templates_tenant_id exists since V2).
--   payroll_template_components.formula varchar(1000)
--       Safe-DSL expression for FORMULA lines (numeric `value` column
--       cannot hold an expression string).
--   payroll_payslips.template_id / .calculation_snapshot TEXT
--       Immutable snapshot of the evaluated component lines + template id
--       used at compute time. Composite FK -> payroll_salary_templates.
--       Legacy-mode payslips keep both NULL (documented in domain code).
--   payroll_tax_profiles.is_senior_self / .is_very_senior_self /
--       .special_rate_income_annual
--       Senior-citizen exemption + special-rate (87A excluded) inputs.
--   payroll_runs.locked_at / .locked_by / .reversed_at / .reversed_by /
--       .reversal_reason
--       Lifecycle audit for the PAID -> LOCKED / REVERSED transitions.
--
-- FK-pair note: PostgreSQL only checks a composite FK when BOTH pair
-- columns are non-null, so legacy rows with template_id NULL are
-- unaffected (same behaviour relied on by V3 session FK).
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- Wave AC entities. Verified shape mirrors entity @Column definitions
-- exactly (varchar(255) defaults, numeric(14,2), timestamp(6) defaults).

ALTER TABLE payroll_salary_structures ADD COLUMN template_id varchar(255);
ALTER TABLE payroll_salary_structures ADD COLUMN ctc_monthly numeric(14,2);

ALTER TABLE payroll_salary_structures ADD CONSTRAINT fk_payroll_salary_structures_template_tenant
    FOREIGN KEY (tenant_id, template_id) REFERENCES payroll_salary_templates (tenant_id, id);

ALTER TABLE payroll_template_components ADD COLUMN formula varchar(1000);

ALTER TABLE payroll_payslips ADD COLUMN template_id varchar(255);
ALTER TABLE payroll_payslips ADD COLUMN calculation_snapshot TEXT;

ALTER TABLE payroll_payslips ADD CONSTRAINT fk_payroll_payslips_template_tenant
    FOREIGN KEY (tenant_id, template_id) REFERENCES payroll_salary_templates (tenant_id, id);

ALTER TABLE payroll_tax_profiles ADD COLUMN is_senior_self boolean;
ALTER TABLE payroll_tax_profiles ADD COLUMN is_very_senior_self boolean;
ALTER TABLE payroll_tax_profiles ADD COLUMN special_rate_income_annual numeric(14,2);

ALTER TABLE payroll_runs ADD COLUMN locked_at timestamp(6);
ALTER TABLE payroll_runs ADD COLUMN locked_by varchar(255);
ALTER TABLE payroll_runs ADD COLUMN reversed_at timestamp(6);
ALTER TABLE payroll_runs ADD COLUMN reversed_by varchar(255);
ALTER TABLE payroll_runs ADD COLUMN reversal_reason varchar(255);
