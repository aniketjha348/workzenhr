-- =============================================================================
-- WorkZenHR — V43: tenant statutory acknowledgment on payroll rules
-- =============================================================================
-- Engineering scope, business responsibility (2026-12-12). Statutory rates and
-- slabs are tenant-owned DATA (V19/V20 rule packs, FY presets as defaults).
-- Whether that data matches the law is the tenant's own statutory adviser's
-- call, not the vendor's. This migration adds the place to record that call
-- on the version it was made about.
--
-- Why on the rule row (not a separate table): the acknowledgment is about one
-- published, effective-dated rule version. Putting it on the row keeps
-- "which rates were signed off" and "who signed them" in one place, and lets
-- payroll approval compare the acknowledged rule with the rule actually in
-- force for the period.
--
-- Nullable on purpose: existing rules are unacknowledged. Whether an
-- unacknowledged rule blocks payroll *approval* is deployment policy
-- (workzenhr.payroll.statutory-acknowledgment-required, default false), so
-- upgrades do not break tenants that have not signed off yet.
--
-- First sign-off wins. A different acknowledgment for the same rule version
-- is a correction that must be published as a new version (409 in the
-- service), preserving the immutable-history rule from master §2.4.

ALTER TABLE payroll_rules
    ADD COLUMN IF NOT EXISTS acknowledged_by_email varchar(255),
    ADD COLUMN IF NOT EXISTS acknowledged_at timestamp(6),
    ADD COLUMN IF NOT EXISTS acknowledged_authority varchar(255),
    ADD COLUMN IF NOT EXISTS acknowledged_rule_ref varchar(255);

COMMENT ON COLUMN payroll_rules.acknowledged_by_email IS
    'Tenant-side statutory approver (CA / tax consultant / payroll head) who verified this rule version.';
COMMENT ON COLUMN payroll_rules.acknowledged_at IS
    'When the acknowledgment was recorded; immutable once set (corrections = new rule version).';
COMMENT ON COLUMN payroll_rules.acknowledged_authority IS
    'Free-text capacity of the approver (e.g. "Chartered Accountant, FRN 123456").';
COMMENT ON COLUMN payroll_rules.acknowledged_rule_ref IS
    'Tenant reference for the sign-off document, so an auditor can find it.';
