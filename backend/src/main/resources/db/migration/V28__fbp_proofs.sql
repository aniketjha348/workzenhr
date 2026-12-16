-- =============================================================================
-- WorkZenHR -- V28: FBP reimbursement proofs (payroll-owned, slice T1)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V12/V13/V20 conventions
-- reused (lowercase create table, composite (tenant_id, parent) FKs,
-- ENABLE + FORCE RLS deny-by-default policy, CRUD grants). One new tenant
-- table:
--
--   employee_fbp_proof
--       One employee's expense/investment proof claim against ONE FBP head
--       (salary component) of ONE plan for ONE financial year. Amounts are
--       FULL-MONTH amounts on the same basis as
--       employee_fbp_allocation.monthly_amount (the compute caps a head's
--       prorated exempt amount at the approved amount prorated by
--       paidDays/workingDays, exactly like the calculator's lines).
--
-- Lifecycle: an ESS submission lands PENDING; HR review moves it APPROVED
-- (approved_amount set, > 0 and <= claimed_amount -- the CHECK below pins
-- the same rule at the DB) or REJECTED (approved_amount NULL). Exactly ONE
-- row per (tenant, employee, component, FY): a PENDING row is updated in
-- place on resubmit, a REJECTED row is resubmitted back to PENDING (review
-- fields cleared), and an APPROVED row refuses resubmission (409 in the
-- service). The unique key deliberately omits plan_id: compute merges an
-- employee's plans but rejects two active plans sharing one component, so
-- a component maps to at most one applied plan per employee/FY and the
-- proof cap needs no plan disambiguation (fbp_plan_id is carried for
-- audit/display and validated as a live plan head by the service).
--
-- Compute gating (PayrollRunComputeAssembler.applyFbp, slice T1): when ANY
-- proof row exists for (employee, component, FY), that head's tax-exempt
-- amount counts only up to the APPROVED amount (PENDING/REJECTED approve
-- nothing, cap 0). When NO proof row exists for the head, the pre-T1 legacy
-- behaviour applies untouched (exempt = allocated). Paid amounts are never
-- gated -- proofs cap the TDS exemption only.
--
-- Composite FKs: (tenant_id, employee_id) -> employee (tenant_id, id);
-- (tenant_id, fbp_plan_id) -> fbp_plan (tenant_id, id) and
-- (tenant_id, component_id) -> payroll_salary_components (tenant_id, id)
-- use the V2/V20 (tenant_id, id) unique indexes. Whether the component is
-- a head of the named plan is enforced by the service (FbpServiceImpl
-- precedent), not by a triple FK.
--
-- Prerequisites: run as table owner (or superuser). Deploy contract:
-- Hibernate `validate` requires this migration applied together with the
-- EmployeeFbpProof entity. Entity @Column shapes mirror this DDL exactly
-- (varchar(255) defaults, numeric(14,2), timestamp(6)).
-- =============================================================================

create table employee_fbp_proof (
    id              varchar(255) NOT NULL,
    tenant_id       varchar(255) NOT NULL,
    employee_id     varchar(255) NOT NULL,
    fbp_plan_id     varchar(255) NOT NULL,
    component_id    varchar(255) NOT NULL,
    financial_year  varchar(255) NOT NULL,
    claimed_amount  numeric(14,2) NOT NULL,
    approved_amount numeric(14,2),
    status          varchar(255) NOT NULL DEFAULT 'PENDING',
    submitted_by    varchar(255),
    reviewed_by     varchar(255),
    review_note     varchar(255),
    reviewed_at     timestamp(6),
    created_at      timestamp(6) NOT NULL DEFAULT now(),
    updated_at      timestamp(6) NOT NULL DEFAULT now(),
    deleted_at      timestamp(6),
    primary key (id),
    constraint uq_employee_fbp_proof_tenant_employee_component_fy
        unique (tenant_id, employee_id, component_id, financial_year),
    constraint employee_fbp_proof_status_check
        check (status in ('PENDING', 'APPROVED', 'REJECTED')),
    constraint employee_fbp_proof_claimed_check
        check (claimed_amount > 0),
    -- Approved money must be real and never exceed what was claimed; the
    -- service enforces the same rule as a 400 before any write.
    constraint employee_fbp_proof_approved_check
        check (approved_amount is null
               or (approved_amount > 0 and approved_amount <= claimed_amount)),
    constraint fk_employee_fbp_proof_employee_tenant
        foreign key (tenant_id, employee_id) references employee (tenant_id, id),
    constraint fk_employee_fbp_proof_plan_tenant
        foreign key (tenant_id, fbp_plan_id) references fbp_plan (tenant_id, id),
    constraint fk_employee_fbp_proof_component_tenant
        foreign key (tenant_id, component_id) references payroll_salary_components (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_fbp_proof_tenant_id ON employee_fbp_proof (tenant_id, id);
CREATE INDEX idx_employee_fbp_proof_tenant_employee_fy
    ON employee_fbp_proof (tenant_id, employee_id, financial_year);
CREATE INDEX idx_employee_fbp_proof_tenant_status_fy
    ON employee_fbp_proof (tenant_id, status, financial_year);

-- ----------------------------------------------------------------------------
-- RLS: ENABLE + FORCE + deny-by-default policy + grants (V20 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE employee_fbp_proof ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_fbp_proof FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_fbp_proof ON employee_fbp_proof
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON employee_fbp_proof TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_fbp_proof TO workzenhr_platform;
