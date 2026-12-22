-- =============================================================================
-- WorkZenHR -- V75: platform access bundles & role templates catalog
-- =============================================================================
-- Platform-owned governance catalogs managed from Platform Admin.

create table platform_access_bundle (
    id varchar(64) not null,
    slug varchar(64) not null,
    name varchar(120) not null,
    description varchar(512),
    category varchar(64) not null default 'core',
    modules_csv text not null default '',
    is_active boolean not null default true,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_platform_access_bundle_slug unique (slug)
);

create table platform_role_template (
    id varchar(64) not null,
    slug varchar(64) not null,
    name varchar(120) not null,
    description varchar(512),
    role_type varchar(48) not null default 'CUSTOM',
    permissions_csv text not null default '',
    is_system boolean not null default false,
    is_active boolean not null default true,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_platform_role_template_slug unique (slug)
);

grant select, insert, update, delete on platform_access_bundle to workzenhr_app;
grant select, insert, update, delete on platform_role_template to workzenhr_app;

alter table platform_access_bundle enable row level security;
create policy rls_platform_access_bundle on platform_access_bundle for all
    using (current_setting('app.scope', true) = 'platform')
    with check (current_setting('app.scope', true) = 'platform');

alter table platform_role_template enable row level security;
create policy rls_platform_role_template on platform_role_template for all
    using (current_setting('app.scope', true) = 'platform')
    with check (current_setting('app.scope', true) = 'platform');

insert into platform_access_bundle (id, slug, name, description, category, modules_csv, is_active, created_at, updated_at)
values
    ('ab-core-hr', 'core-hr', 'Core HR Suite', 'Employee directory, org structure, ID cards, self-service & documents.', 'core', 'employees,organization,ess,documents,letters', true, now(), now()),
    ('ab-time-leave', 'time-leave', 'Time & Attendance', 'Shifts, WFH, corrections, biometric sync, leave & holiday calendars.', 'operations', 'attendance,leave', true, now(), now()),
    ('ab-payroll', 'payroll-compliance', 'Payroll & Compliance', 'Salary structures, runs, TDS, payslips, loans & contractor payouts.', 'finance', 'payroll,expenses', true, now(), now()),
    ('ab-talent', 'talent-suite', 'Talent & Performance', 'Recruitment pipeline, requisitions, goals, reviews & PIP tracking.', 'talent', 'recruitment,performance,reports', true, now(), now())
on conflict do nothing;

insert into platform_role_template (id, slug, name, description, role_type, permissions_csv, is_system, is_active, created_at, updated_at)
values
    ('rt-hr-admin', 'hr-admin', 'HR Administrator', 'Full people, org, attendance, leave, lifecycle & documents management.', 'ADMIN', 'employees:read,employees:write,org:read,org:write,attendance:read_all,leave:approve,leave:read_all,leave:manage_types,lifecycle:manage,reports:read', true, true, now(), now()),
    ('rt-payroll-mgr', 'payroll-manager', 'Payroll Manager', 'Runs payroll, manages salaries, statutory deductions & TDS compliance.', 'MANAGER', 'employees:read,employees:read_salary,payroll:read,payroll:manage,reports:read', true, true, now(), now()),
    ('rt-people-mgr', 'people-manager', 'People Manager', 'Reviews team attendance, approves leave & runs performance check-ins.', 'MANAGER', 'employees:read,ess:access,leave:approve,attendance:read_all,performance:review', true, true, now(), now()),
    ('rt-recruiter', 'recruiter', 'Recruiter', 'Manages openings, requisitions, candidate pipeline & interviews.', 'SPECIALIST', 'recruitment:read,recruitment:write,employees:read', true, true, now(), now()),
    ('rt-employee', 'employee', 'Employee (ESS)', 'Self-service access to profile, attendance, leave, payslips & helpdesk.', 'MEMBER', 'ess:access,helpdesk:request,polls:vote,surveys:respond', true, true, now(), now())
on conflict do nothing;
