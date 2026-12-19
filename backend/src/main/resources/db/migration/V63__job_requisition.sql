-- =============================================================================
-- WorkZenHR -- V63: manpower requisitions (issue #112)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V58 RLS conventions reused.
--
-- A requisition is a headcount request with a budget. It starts PENDING and
-- only an APPROVED one creates (or re-opens) the linked job opening, so
-- openings are fed by an approved request instead of appearing unapproved.
-- =============================================================================

create table job_requisition (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    title varchar(255) not null,
    department_id varchar(255),
    headcount integer not null,
    budget_max integer,
    status varchar(32) not null,
    job_opening_id varchar(255),
    requested_by varchar(255),
    decided_by varchar(255),
    decided_at timestamp(6) with time zone,
    decision_note varchar(1000),
    notes varchar(2000),
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create index idx_job_requisition_tenant_status on job_requisition (tenant_id, status);

alter table job_requisition enable row level security;
alter table job_requisition force row level security;
create policy rls_job_requisition on job_requisition
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

grant select, insert, update, delete on job_requisition to workzenhr_app;
grant select, insert, update, delete on job_requisition to workzenhr_platform;
