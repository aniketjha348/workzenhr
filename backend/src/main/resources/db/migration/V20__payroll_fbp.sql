-- =============================================================================
-- WorkZenHR -- V20: Flexible Benefit Plan (FBP) foundation (payroll-owned)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V12/V13/V17 RLS +
-- composite-FK conventions reused. Three new tenant tables (ENABLE + FORCE
-- RLS deny-by-default policies + CRUD grants to workzenhr_app /
-- workzenhr_platform):
--
--   fbp_plan               One named Flexible Benefit Plan per tenant
--                          (e.g. "Standard FBP FY2026-27"): employees
--                          distribute a CTC basket across its heads.
--   fbp_plan_component     One head of a plan: a payroll_salary_components
--                          row plus the per-month employee limit for that
--                          head (NULL = no cap) and the Zoho-style
--                          restrict-override flag (employee may take only
--                          0 or the full limit).
--   employee_fbp_allocation One employee's monthly choice for one head of
--                          one plan in one financial year. Unique per
--                          (tenant, employee, plan, component, FY) -- the
--                          write path upserts on that key.
--
-- Zoho parity note (ZOHO_GAP_ANALYSIS_DEC2026 Y4 + section 3): Zoho FBP lets
-- the employee distribute CTC across HRA/LTA/conveyance/fuel/driver within
-- preset limits, with an override restriction (take max or exclude), and the
-- unallocated remainder falls to a taxable other-allowance head. This
-- migration is the persistence half only. The pure arithmetic lives in
-- FbpCalculator (clamp-to-limit, restrict-override 0-or-max, paid-days
-- proration with the engine's whole-rupee rounding, residual-to-other-
-- allowance and REIMBURSEMENT-exempt totals); computeRun wiring (overriding
-- template component amounts with allocations, TDS exemption input) is a
-- documented follow-up hook in PayrollRunComputeAssembler, deliberately not
-- done here so this slice does not touch the run assembler/facade.
--
-- Exempt rule (defined in FbpCalculator, pinned here for the schema):
-- an allocation is tax-assessable-exempt only when its salary component's
-- category is REIMBURSEMENT (the monthly_limit caps the exempt amount);
-- EARNING-category FBP heads stay taxable (old-regime HRA relief, if any,
-- remains the engine's existing computation, not FBP's).
--
-- Composite FKs: (tenant_id, plan_id) -> fbp_plan (tenant_id, id) uses the
-- unique index created below; (tenant_id, component_id) ->
-- payroll_salary_components and (tenant_id, employee_id) -> employee use
-- the V2 (tenant_id, id) unique indexes. Whether an allocated component
-- belongs to the allocated plan is enforced by the service (and by the
-- calculator's plan-membership check), not by a triple FK: plan components
-- are replaced wholesale on plan update (SalaryTemplate precedent), and a
-- triple FK would block that replacement while allocations exist.
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- FbpPlan / FbpPlanComponent / EmployeeFbpAllocation entities. Entity
-- @Column shapes mirror this DDL exactly (varchar(255) defaults,
-- numeric(14,2), boolean, timestamp(6)).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. fbp_plan (named plan; soft-deleted like payroll_salary_templates)
-- ----------------------------------------------------------------------------
create table fbp_plan (
    id            varchar(255) NOT NULL,
    tenant_id     varchar(255) NOT NULL,
    name          varchar(255) NOT NULL,
    description   varchar(255),
    is_active     boolean      NOT NULL DEFAULT true,
    created_at    timestamp(6) NOT NULL DEFAULT now(),
    updated_at    timestamp(6) NOT NULL DEFAULT now(),
    deleted_at    timestamp(6),
    primary key (id)
);
CREATE UNIQUE INDEX uq_fbp_plan_tenant_id ON fbp_plan (tenant_id, id);
CREATE INDEX idx_fbp_plan_tenant_active ON fbp_plan (tenant_id, is_active);

-- ----------------------------------------------------------------------------
-- 2. fbp_plan_component (one capped head of a plan)
-- ----------------------------------------------------------------------------
create table fbp_plan_component (
    id                varchar(255) NOT NULL,
    tenant_id         varchar(255) NOT NULL,
    plan_id           varchar(255) NOT NULL,
    component_id      varchar(255) NOT NULL,
    monthly_limit     numeric(14,2),
    restrict_override boolean      NOT NULL DEFAULT false,
    sort_order        integer,
    created_at        timestamp(6) NOT NULL DEFAULT now(),
    updated_at        timestamp(6) NOT NULL DEFAULT now(),
    deleted_at        timestamp(6),
    primary key (id),
    constraint uq_fbp_plan_component_tenant_plan_component
        unique (tenant_id, plan_id, component_id),
    constraint fbp_plan_component_limit_check
        check (monthly_limit is null or monthly_limit >= 0),
    -- restrict-override means "0 or the full limit"; without a positive
    -- limit there is no max to take, so the combination is rejected here
    -- (the calculator and the service enforce the same rule above the DB).
    constraint fbp_plan_component_restrict_check
        check (restrict_override = false or (monthly_limit is not null and monthly_limit > 0)),
    constraint fk_fbp_plan_component_plan_tenant
        foreign key (tenant_id, plan_id) references fbp_plan (tenant_id, id),
    constraint fk_fbp_plan_component_component_tenant
        foreign key (tenant_id, component_id) references payroll_salary_components (tenant_id, id)
);
CREATE UNIQUE INDEX uq_fbp_plan_component_tenant_id ON fbp_plan_component (tenant_id, id);
CREATE INDEX idx_fbp_plan_component_tenant_plan
    ON fbp_plan_component (tenant_id, plan_id, sort_order);

-- ----------------------------------------------------------------------------
-- 3. employee_fbp_allocation (one employee choice; upserted on its unique key)
-- ----------------------------------------------------------------------------
create table employee_fbp_allocation (
    id              varchar(255) NOT NULL,
    tenant_id       varchar(255) NOT NULL,
    employee_id     varchar(255) NOT NULL,
    plan_id         varchar(255) NOT NULL,
    component_id    varchar(255) NOT NULL,
    monthly_amount  numeric(14,2) NOT NULL,
    financial_year  varchar(255)  NOT NULL,
    created_at      timestamp(6) NOT NULL DEFAULT now(),
    updated_at      timestamp(6) NOT NULL DEFAULT now(),
    deleted_at      timestamp(6),
    primary key (id),
    constraint uq_employee_fbp_allocation_tenant_employee_plan_component_fy
        unique (tenant_id, employee_id, plan_id, component_id, financial_year),
    constraint employee_fbp_allocation_amount_check
        check (monthly_amount >= 0),
    constraint fk_employee_fbp_allocation_employee_tenant
        foreign key (tenant_id, employee_id) references employee (tenant_id, id),
    constraint fk_employee_fbp_allocation_plan_tenant
        foreign key (tenant_id, plan_id) references fbp_plan (tenant_id, id),
    constraint fk_employee_fbp_allocation_component_tenant
        foreign key (tenant_id, component_id) references payroll_salary_components (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_fbp_allocation_tenant_id ON employee_fbp_allocation (tenant_id, id);
CREATE INDEX idx_employee_fbp_allocation_tenant_employee_fy
    ON employee_fbp_allocation (tenant_id, employee_id, financial_year);
CREATE INDEX idx_employee_fbp_allocation_tenant_plan_employee
    ON employee_fbp_allocation (tenant_id, plan_id, employee_id);

-- ----------------------------------------------------------------------------
-- 4. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V12/V13 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE fbp_plan ENABLE ROW LEVEL SECURITY;
ALTER TABLE fbp_plan FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_fbp_plan ON fbp_plan
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE fbp_plan_component ENABLE ROW LEVEL SECURITY;
ALTER TABLE fbp_plan_component FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_fbp_plan_component ON fbp_plan_component
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_fbp_allocation ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_fbp_allocation FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_fbp_allocation ON employee_fbp_allocation
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON fbp_plan TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON fbp_plan_component TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_fbp_allocation TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON fbp_plan TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON fbp_plan_component TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_fbp_allocation TO workzenhr_platform;
