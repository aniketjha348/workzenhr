-- =============================================================================
-- WorkZenHR -- V64: expense depth (issue #115)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V63 RLS conventions reused.
--
-- 1. Receipt capture: the claim keeps the display name in receipt_name and now
--    also stores the object-storage key + sniffed media type + byte size, so
--    approvers/finance can view the receipt inline instead of a bare filename.
-- 2. Status timeline: submitted_at records when the claim entered the
--    workflow (createdAt only says when the draft was made).
-- 3. Payroll hand-off: finance records whether the reimbursement is paid out
--    of the payroll run and for which month. The payroll run does not consume
--    this flag yet (documented in docs/modules/expenses.md).
-- 4. Expense policy: per-category monthly/annual limits and a receipt-mandatory
--    toggle, evaluated at entry time (warnings) and on submit (receipt gate).
-- =============================================================================

ALTER TABLE expense_claim ADD COLUMN IF NOT EXISTS receipt_key varchar(512);
ALTER TABLE expense_claim ADD COLUMN IF NOT EXISTS receipt_mime varchar(128);
ALTER TABLE expense_claim ADD COLUMN IF NOT EXISTS receipt_size bigint;
ALTER TABLE expense_claim ADD COLUMN IF NOT EXISTS submitted_at timestamp(6) with time zone;
ALTER TABLE expense_claim ADD COLUMN IF NOT EXISTS include_in_payroll boolean NOT NULL DEFAULT false;
ALTER TABLE expense_claim ADD COLUMN IF NOT EXISTS payroll_month varchar(7);

create table expense_policy (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    category varchar(32) not null,
    monthly_limit numeric(14,2),
    annual_limit numeric(14,2),
    receipt_required boolean not null default false,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_expense_policy_tenant_category unique (tenant_id, category)
);

create index idx_expense_policy_tenant on expense_policy (tenant_id);

alter table expense_policy enable row level security;
alter table expense_policy force row level security;
create policy rls_expense_policy on expense_policy
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

grant select, insert, update, delete on expense_policy to workzenhr_app;
grant select, insert, update, delete on expense_policy to workzenhr_platform;
