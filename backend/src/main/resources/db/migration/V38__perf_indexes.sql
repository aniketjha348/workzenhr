-- =============================================================================
-- WorkZenHR -- V38: Performance indexes on hot tenant predicates (Task 15)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen. Plain CREATE INDEX (prevailing
-- migration style, e.g. V17 -- no IF NOT EXISTS): Flyway tracks applied
-- versions, and a duplicate name fails loudly rather than silently masking
-- drift. Every table/column below was re-verified against V1-V37 before
-- writing (all columns originate in V1__baseline.sql; none rely on a later
-- rename or additive column).
--
-- Why (audit CODEBASE_AUDIT_2026-12-11 §4 + §9): twelve tenant tables had no
-- tenant-leading index, so RLS-predicate lookups seq-scan; and the hottest
-- read paths filter/order by columns no existing index serves:
--   * audit §4's 12-table list: approval_step, attendance_correction,
--     employee_event, holiday, payments, payroll_investment_proofs,
--     payroll_loan_installments, payroll_tax_certificates,
--     payroll_tds_challans, subscription_snapshots (plus shift and
--     tenant_statutory_profile, skipped below).
--   * audit §9 hot predicates: payslips by run/employee newest-first (the
--     Task 15 DB-paginated run-detail / payslip-list finders order by
--     created_at DESC, id ASC, so (tenant_id, payroll_run_id, created_at
--     DESC) and (tenant_id, employee_id, created_at DESC) serve them; the
--     pre-existing uniques (tenant_id, id) and (tenant_id, payroll_run_id,
--     employee_id) do not carry the ordering), attendance_record by
--     (tenant_id, date, status) (overview 14-day trend + today counts; the
--     existing (tenant_id, employee_id, date) unique does not), employee
--     directory by (tenant_id, employment_status, department_id).
--
-- Skipped from the audit §4 list -- already tenant-leading, so a new index
-- would only duplicate an existing one:
--   * payroll_salary_structures: UNIQUE (tenant_id, employee_id,
--     effective_from) in V1, plus uq_payroll_salary_structures_tenant_id
--     (tenant_id, id) in V17.
--   * shift: uq_shift_tenant_id (tenant_id, id) in V6.
--   * tenant_statutory_profile: tenant_id UNIQUE in V1 (one profile row per
--     tenant, so the unique index already serves every tenant predicate).
--
-- Indexes only: no DDL on existing columns, no RLS/policy/grant changes
-- (V38 adds no table, so SchemaBaselineTest's tables-only guard is
-- unaffected), and Hibernate `validate` does not require index declarations.
-- =============================================================================

-- payroll_payslips: DB-paginated run-detail + payslip-list finders
-- (tenant, run/employee, newest first).
CREATE INDEX idx_payroll_payslips_tenant_run_created ON payroll_payslips (tenant_id, payroll_run_id, created_at DESC);
CREATE INDEX idx_payroll_payslips_tenant_employee_created ON payroll_payslips (tenant_id, employee_id, created_at DESC);

-- attendance_record: overview 14-day trend / per-day buckets + today counts.
CREATE INDEX idx_attendance_record_tenant_date_status ON attendance_record (tenant_id, date, status);

-- employee: directory / overview employee scan by status + department.
CREATE INDEX idx_employee_tenant_status_department ON employee (tenant_id, employment_status, department_id);

-- approval_step: pending-approval counts and queues.
CREATE INDEX idx_approval_step_tenant_status ON approval_step (tenant_id, status);

-- attendance_correction: per-employee correction queues by status.
CREATE INDEX idx_attendance_correction_tenant_employee_status ON attendance_correction (tenant_id, employee_id, status);

-- employee_event: per-employee event history, newest first.
CREATE INDEX idx_employee_event_tenant_employee_created ON employee_event (tenant_id, employee_id, created_at DESC);

-- holiday: upcoming-holiday lookups by date.
CREATE INDEX idx_holiday_tenant_date ON holiday (tenant_id, date);

-- payments: platform payment lists, newest first.
CREATE INDEX idx_payments_tenant_created ON payments (tenant_id, created_at DESC);

-- payroll_investment_proofs: per-employee proofs for a financial year.
CREATE INDEX idx_payroll_investment_proofs_tenant_employee_fy ON payroll_investment_proofs (tenant_id, employee_id, financial_year);

-- payroll_loan_installments: due-period scans + per-run recovery lookups.
CREATE INDEX idx_payroll_loan_installments_tenant_status_period ON payroll_loan_installments (tenant_id, status, period_year, period_month);
CREATE INDEX idx_payroll_loan_installments_tenant_run ON payroll_loan_installments (tenant_id, payroll_run_id);

-- payroll_tax_certificates: per-employee certificates for a financial year.
CREATE INDEX idx_payroll_tax_certificates_tenant_employee_fy ON payroll_tax_certificates (tenant_id, employee_id, financial_year);

-- payroll_tds_challans: quarterly TDS-return aggregation.
CREATE INDEX idx_payroll_tds_challans_tenant_fy_quarter ON payroll_tds_challans (tenant_id, financial_year, quarter);

-- subscription_snapshots: per-subscription snapshot history, newest first.
CREATE INDEX idx_subscription_snapshots_tenant_subscription_created ON subscription_snapshots (tenant_id, subscription_id, created_at DESC);
