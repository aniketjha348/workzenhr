-- =============================================================================
-- WorkZenHR — baseline schema, V1 (Flyway)
-- =============================================================================
-- Generated from the JPA entity mappings (67 entities) by
-- `SchemaBaselineTest#exportsSchemaDdl` — PostgreSQLDialect, offline export —
-- then reviewed and frozen here. `spring.jpa.hibernate.ddl-auto: validate`
-- keeps Hibernate and this file in agreement; the guard test
-- `SchemaBaselineTest#baselineCoversEveryEntityTable` fails the build if an
-- entity is added without a matching migration.
--
-- Regenerating after an entity change (review the diff, never auto-DDL):
--   JAVA_HOME=<jdk-25> ./mvnw test -Dtest=SchemaBaselineTest
--   -> target/generated-schema.sql, then add a NEW forward migration
--      (V2__...) instead of editing this file.
--
-- Decisions frozen here (docs/architecture/ARCHITECTURE.md §6):
--   ADR-003  Physical names are the Java snake_case @Table names. The repo
--            starts on a fresh database; legacy Prisma PascalCase tables are
--            not mapped (no legacy data migration in scope — MIGRATION.md).
--            Observed singular/plural inconsistency (employee vs payroll_runs)
--            is accepted technical debt, not renamed.
--   ADR-004  Ids are opaque UUID strings (varchar(255)), except the two
--            settings entities whose ids are application-assigned. Supported
--            by the plugins in pom.xml.
--   ADR-005  No cross-module foreign keys: related rows are String id columns
--            resolved tenant-scoped in the owning service. The only FKs are
--            inside the leave module (below).
--   Money      numeric(14,2); instants timestamptz; LocalDateTime fields are
--              timestamp(6): the time-type normalization in
--              DATABASE_DESIGN §7 is still TARGET, so this baseline mirrors
--              the current mappings rather than pre-empting it.
--
-- NOT in this baseline (tracked in docs/TASKS.md):
--   - Row-level security policies / app-vs-platform role split (§5).
--   - Append-only grants on ledger/audit tables (§6).
--   - Composite (tenant_id, <parent>) FKs (§5.2).
-- =============================================================================


create table announcement_acks (
    id varchar(255) not null,
    announcement_id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    tenant_id varchar(255) not null,
    user_id varchar(255) not null,
    primary key (id),
    constraint uq_announcement_acks_announcement_user unique (announcement_id, user_id)
);

create table announcements (
    id varchar(255) not null,
    audience varchar(255) not null,
    body TEXT not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    department_id varchar(255),
    expires_at varchar(255),
    pinned boolean not null,
    priority varchar(255) not null,
    published_at timestamp(6) with time zone not null,
    published_by varchar(255) not null,
    tenant_id varchar(255) not null,
    title varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table approval_step (
    id varchar(255) not null,
    acted_at timestamp(6),
    acted_by_email varchar(255),
    approver_email varchar(255),
    approver_role varchar(255),
    approver_type varchar(255) check (approver_type in ('MANAGER','ROLE','USER')),
    approver_user_id varchar(255),
    created_at timestamp(6),
    entity_id varchar(255),
    entity_type varchar(255),
    level integer,
    module varchar(255) check (module in ('LEAVE','ATTENDANCE_CORRECTION','EXPENSE','LETTER','EXIT')),
    note varchar(255),
    status varchar(255) check (status in ('PENDING','APPROVED','REJECTED','SKIPPED')),
    tenant_id varchar(255),
    workflow_id varchar(255),
    primary key (id)
);

create table approval_workflow (
    id varchar(255) not null,
    created_at timestamp(6),
    deleted_at timestamp(6),
    description varchar(255),
    is_active boolean,
    levels TEXT,
    module varchar(255) check (module in ('LEAVE','ATTENDANCE_CORRECTION','EXPENSE','LETTER','EXIT')),
    name varchar(255),
    tenant_id varchar(255),
    updated_at timestamp(6),
    primary key (id)
);

create table asset (
    id varchar(36) not null,
    category varchar(32) check (category in ('LAPTOP','MONITOR','PHONE','FURNITURE','ACCESSORY','SOFTWARE','OTHER')),
    created_at timestamp(6),
    deleted_at timestamp(6),
    make varchar(60),
    model varchar(60),
    name varchar(255) not null,
    notes varchar(300),
    purchase_date date,
    serial_number varchar(80),
    status varchar(32) check (status in ('AVAILABLE','ASSIGNED','RETIRED')),
    tenant_id varchar(64) not null,
    updated_at timestamp(6),
    value numeric(14,2),
    primary key (id)
);

create table asset_assignment (
    id varchar(36) not null,
    asset_id varchar(64) not null,
    assigned_at timestamp(6),
    assigned_by varchar(64) not null,
    employee_id varchar(64) not null,
    note varchar(300),
    return_condition varchar(32) check (return_condition in ('GOOD','DAMAGED','LOST')),
    returned_at timestamp(6),
    tenant_id varchar(64) not null,
    primary key (id)
);

create table attendance_correction (
    id varchar(255) not null,
    attendance_id varchar(255) not null,
    created_at timestamp(6),
    employee_id varchar(255) not null,
    reason varchar(255) not null,
    requested_check_in timestamp(6),
    requested_check_out timestamp(6),
    review_note varchar(255),
    reviewed_at timestamp(6),
    reviewer_email varchar(255),
    status varchar(255) not null check (status in ('PENDING','APPROVED','REJECTED')),
    tenant_id varchar(255) not null,
    primary key (id)
);

create table attendance_record (
    id varchar(255) not null,
    break_minutes integer not null,
    check_in timestamp(6),
    check_out timestamp(6),
    correction_status varchar(255) check (correction_status in ('PENDING','APPROVED','REJECTED')),
    created_at timestamp(6),
    date date not null,
    employee_id varchar(255) not null,
    late_minutes integer not null,
    note varchar(255),
    overtime_minutes integer not null,
    source varchar(255) not null,
    status varchar(255) not null check (status in ('PRESENT','LATE','ABSENT','ON_LEAVE','HALF_DAY','HOLIDAY')),
    tenant_id varchar(255) not null,
    updated_at timestamp(6),
    worked_minutes integer,
    primary key (id),
    constraint attendance_record_tenant_id_employee_id_date_key unique (tenant_id, employee_id, date)
);

create table candidate (
    id varchar(36) not null,
    applied_at timestamp(6) with time zone not null,
    email varchar(255) not null,
    hired_at timestamp(6) with time zone,
    job_opening_id varchar(255) not null,
    name varchar(255) not null,
    notes varchar(4000),
    phone varchar(255),
    rating integer,
    source varchar(255),
    stage varchar(255) not null,
    summary varchar(2000),
    tenant_id varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uk_candidate_tenant_job_email unique (tenant_id, job_opening_id, email)
);

create table demo_request (
    id varchar(255) not null,
    anonymised_at timestamp(6) with time zone,
    company varchar(255) not null,
    company_size varchar(255),
    created_at timestamp(6) with time zone not null,
    email varchar(255) not null,
    legal_hold boolean not null,
    message TEXT,
    name varchar(255) not null,
    status varchar(255) not null,
    primary key (id)
);

create table department (
    id varchar(64) not null,
    created_at timestamp(6) with time zone,
    deleted_at timestamp(6) with time zone,
    description varchar(512),
    head_employee_id varchar(64),
    location varchar(512),
    name varchar(255) not null,
    tenant_id varchar(64) not null,
    updated_at timestamp(6) with time zone,
    primary key (id),
    constraint uk_department_tenant_name unique (tenant_id, name)
);

create table designation (
    id varchar(64) not null,
    created_at timestamp(6) with time zone,
    deleted_at timestamp(6) with time zone,
    department_id varchar(64),
    level varchar(64),
    tenant_id varchar(64) not null,
    title varchar(255) not null,
    updated_at timestamp(6) with time zone,
    primary key (id),
    constraint uk_designation_tenant_title unique (tenant_id, title)
);

create table document_access_log (
    id varchar(36) not null,
    action varchar(64) not null,
    created_at timestamp(6) with time zone not null,
    document_id varchar(64) not null,
    ip varchar(255),
    tenant_id varchar(64) not null,
    user_id varchar(64) not null,
    primary key (id)
);

create table document_file (
    id varchar(36) not null,
    category varchar(64) not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    employee_id varchar(64),
    expires_at varchar(32),
    mime_type varchar(255) not null,
    name varchar(255) not null,
    size_bytes integer not null,
    storage_path varchar(1024) not null,
    tenant_id varchar(64) not null,
    uploaded_by varchar(320) not null,
    visibility varchar(64) not null,
    primary key (id)
);

create table employee (
    id varchar(64) not null,
    address varchar(512),
    bank_account_last4 varchar(16),
    bank_account_number varchar(64),
    bank_name varchar(255),
    bonus_note varchar(512),
    city varchar(128),
    confirmed_at timestamp(6) with time zone,
    country varchar(128) not null,
    created_at timestamp(6) with time zone,
    date_of_birth varchar(32),
    deleted_at timestamp(6) with time zone,
    department_id varchar(64),
    designation_id varchar(64),
    email varchar(255),
    emergency_contact_name varchar(255),
    emergency_contact_phone varchar(64),
    employee_code varchar(64) not null,
    employment_status varchar(32) not null,
    employment_type varchar(32) not null,
    eps_eligible boolean not null,
    esi_number varchar(32),
    exit_date varchar(32),
    first_name varchar(255) not null,
    gender varchar(32),
    ifsc_code varchar(32),
    joining_date varchar(32) not null,
    last_name varchar(255) not null,
    location_id varchar(64),
    login_status_before_delete varchar(32),
    manager_id varchar(64),
    pan varchar(32),
    pan_last4 varchar(16),
    pf_exempt boolean not null,
    pf_number varchar(64),
    phone varchar(255),
    pincode varchar(32),
    probation_months integer,
    salary_monthly numeric(14,2),
    shift_id varchar(64),
    state varchar(128),
    tenant_id varchar(64) not null,
    uan varchar(32),
    updated_at timestamp(6) with time zone,
    work_location varchar(255),
    primary key (id),
    constraint uk_employee_tenant_code unique (tenant_id, employee_code)
);

create table employee_event (
    id varchar(64) not null,
    actor_email varchar(255),
    created_at timestamp(6) with time zone,
    detail varchar(2000),
    employee_id varchar(64) not null,
    tenant_id varchar(64) not null,
    type varchar(64) not null,
    primary key (id)
);

create table exit_record (
    id varchar(64) not null,
    employee_id varchar(64) not null,
    initiated_at timestamp(6) with time zone not null,
    initiated_by varchar(255) not null,
    last_working_date varchar(16) not null,
    notes varchar(2000),
    notice_date varchar(16) not null,
    reason varchar(1000) not null,
    settled_at timestamp(6) with time zone,
    settled_by varchar(255),
    settlement TEXT,
    status varchar(32) not null,
    tenant_id varchar(64) not null,
    type varchar(32) not null,
    primary key (id),
    constraint uq_exit_record_tenant_employee_lwd unique (tenant_id, employee_id, last_working_date)
);

create table expense_claim (
    id varchar(255) not null,
    amount numeric(14,2) not null,
    approver_email varchar(255),
    category varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    decided_at timestamp(6) with time zone,
    deleted_at timestamp(6) with time zone,
    description varchar(500),
    employee_id varchar(255) not null,
    expense_date varchar(10) not null,
    receipt_name varchar(200),
    reimbursed_at timestamp(6) with time zone,
    review_note varchar(300),
    status varchar(255) not null,
    tenant_id varchar(255) not null,
    title varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table goal (
    id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    current_value float(53),
    description TEXT,
    due_date varchar(255),
    employee_id varchar(255) not null,
    metric varchar(255) not null,
    progress integer,
    quarter varchar(255) not null,
    status varchar(255),
    target_value float(53) not null,
    tenant_id varchar(255) not null,
    title varchar(255) not null,
    unit varchar(255),
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table holiday (
    id varchar(255) not null,
    created_at timestamp(6),
    date date not null,
    deleted_at timestamp(6),
    name varchar(255) not null,
    tenant_id varchar(255) not null,
    type varchar(255) not null check (type in ('PUBLIC','OPTIONAL','COMPANY')),
    updated_at timestamp(6),
    primary key (id)
);

create table hr_task (
    id varchar(64) not null,
    assignee_email varchar(255),
    category varchar(32) not null,
    completed_at timestamp(6) with time zone,
    completed_by varchar(255),
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    description varchar(1000),
    due_date varchar(16),
    employee_id varchar(64) not null,
    exit_record_id varchar(64),
    kind varchar(32) not null,
    note varchar(1000),
    status varchar(32) not null,
    template_id varchar(64),
    tenant_id varchar(64) not null,
    title varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table hr_task_template (
    id varchar(64) not null,
    active boolean not null,
    category varchar(32) not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    description varchar(1000),
    kind varchar(32) not null,
    offset_days integer not null,
    tenant_id varchar(64) not null,
    title varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table interview (
    id varchar(36) not null,
    candidate_id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    feedback varchar(4000),
    interviewer varchar(255) not null,
    location_or_link varchar(255),
    mode varchar(255) not null,
    outcome varchar(255),
    rating integer,
    round varchar(255) not null,
    scheduled_at timestamp(6) with time zone not null,
    tenant_id varchar(255) not null,
    primary key (id)
);

create table job_opening (
    id varchar(36) not null,
    closed_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone not null,
    department_id varchar(255),
    description varchar(4000),
    employment_type varchar(255) not null,
    location varchar(255),
    max_salary integer,
    min_salary integer,
    openings integer not null,
    posted_at timestamp(6) with time zone not null,
    status varchar(255) not null,
    tenant_id varchar(255) not null,
    title varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    work_mode varchar(255) not null,
    primary key (id)
);

create table leave_balance (
    id varchar(255) not null,
    carried_forward integer not null,
    created_at timestamp(6) with time zone not null,
    employee_id varchar(255) not null,
    entitled numeric(14,2) not null,
    leave_type_id varchar(255) not null,
    pending integer not null,
    tenant_id varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    used integer not null,
    year integer not null,
    primary key (id),
    constraint uq_leave_balance_tenant_emp_type_year unique (tenant_id, employee_id, leave_type_id, year)
);

create table leave_ledger_entry (
    id varchar(255) not null,
    actor_email varchar(255),
    balance_after numeric(14,2),
    bucket varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    days numeric(14,2) not null,
    employee_id varchar(255) not null,
    leave_request_id varchar(255),
    leave_type_id varchar(255) not null,
    note text,
    tenant_id varchar(255) not null,
    type varchar(255) not null,
    year integer not null,
    primary key (id)
);

create table leave_request (
    id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    days integer not null,
    employee_id varchar(255) not null,
    end_date varchar(255) not null,
    leave_type_id varchar(255) not null,
    reason text not null,
    review_note text,
    reviewed_at timestamp(6) with time zone,
    reviewer_email varchar(255),
    start_date varchar(255) not null,
    status varchar(255) not null,
    tenant_id varchar(255) not null,
    primary key (id)
);

create table leave_request_segment (
    id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    days integer not null,
    end_date varchar(255) not null,
    leave_request_id varchar(255) not null,
    start_date varchar(255) not null,
    tenant_id varchar(255) not null,
    year integer not null,
    primary key (id),
    constraint uq_leave_segment_request_year unique (leave_request_id, year)
);

create table leave_type (
    id varchar(255) not null,
    accrual_amount numeric(14,2) not null,
    accrual_ceiling numeric(14,2),
    accrual_model varchar(255) not null,
    annual_quota integer not null,
    carry_forward boolean not null,
    carry_forward_cap integer,
    code varchar(255),
    color_key varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    description text,
    is_paid boolean not null,
    name varchar(255) not null,
    requires_approval boolean not null,
    tenant_id varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_leave_type_tenant_name unique (tenant_id, name)
);

create table letter_request (
    id varchar(36) not null,
    created_at timestamp(6) with time zone not null,
    decided_at timestamp(6) with time zone,
    decided_by varchar(320),
    employee_id varchar(64) not null,
    issued_at timestamp(6) with time zone,
    letter_body TEXT,
    note varchar(1000),
    review_note varchar(1000),
    serial_number varchar(64),
    status varchar(64) not null,
    template_id varchar(64) not null,
    tenant_id varchar(64) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uk_letter_request_tenant_serial unique (tenant_id, serial_number)
);

create table letter_template (
    id varchar(36) not null,
    active boolean not null,
    body TEXT not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    kind varchar(64) not null,
    name varchar(255) not null,
    requires_approval boolean not null,
    tenant_id varchar(64) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table notification_preferences (
    id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    prefs TEXT not null,
    tenant_id varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    user_id varchar(255) not null unique,
    primary key (id)
);

create table notifications (
    id varchar(255) not null,
    body TEXT,
    created_at timestamp(6) with time zone not null,
    kind varchar(255) not null,
    link varchar(255),
    read_at timestamp(6) with time zone,
    tenant_id varchar(255) not null,
    title varchar(255) not null,
    user_id varchar(255) not null,
    primary key (id)
);

create table office_location (
    id varchar(64) not null,
    address varchar(512),
    city varchar(128),
    created_at timestamp(6) with time zone,
    deleted_at timestamp(6) with time zone,
    is_hq boolean not null,
    name varchar(255) not null,
    tenant_id varchar(64) not null,
    updated_at timestamp(6) with time zone,
    primary key (id),
    constraint uk_office_location_tenant_name unique (tenant_id, name)
);

create table payments (
    id varchar(255) not null,
    amount numeric(14,2) not null,
    created_at timestamp(6) with time zone not null,
    currency varchar(255) not null,
    failure_reason varchar(255),
    invoice_number varchar(255) not null unique,
    method varchar(255) not null,
    paid_at timestamp(6) with time zone,
    period_month integer not null,
    period_year integer not null,
    provider varchar(255) not null,
    provider_ref varchar(255),
    status varchar(255) not null,
    subscription_id varchar(255),
    tenant_id varchar(255) not null,
    primary key (id)
);

create table payroll_investment_proofs (
    id varchar(255) not null,
    amount numeric(14,2),
    created_at timestamp(6),
    created_by_email varchar(255),
    deleted_at timestamp(6),
    document_id varchar(255),
    employee_id varchar(255),
    financial_year varchar(255),
    label varchar(255),
    review_note varchar(255),
    reviewed_at timestamp(6),
    reviewed_by_email varchar(255),
    section varchar(255),
    status varchar(255),
    tax_profile_id varchar(255),
    tenant_id varchar(255),
    updated_at timestamp(6),
    primary key (id)
);

create table payroll_loan_installments (
    id varchar(255) not null,
    amount numeric(14,2),
    created_at timestamp(6),
    interest_portion numeric(14,2),
    loan_id varchar(255),
    payroll_run_id varchar(255),
    period_month integer,
    period_year integer,
    principal_portion numeric(14,2),
    recovered_at timestamp(6),
    status varchar(255),
    tenant_id varchar(255),
    primary key (id),
    unique (loan_id, period_year, period_month)
);

create table payroll_loans (
    id varchar(255) not null,
    approved_at timestamp(6),
    approved_by_email varchar(255),
    closed_at timestamp(6),
    created_at timestamp(6),
    created_by_email varchar(255),
    emi_amount numeric(14,2),
    employee_id varchar(255),
    interest_rate numeric(5,2),
    kind varchar(255),
    outstanding_principal numeric(14,2),
    principal numeric(14,2),
    reason varchar(255),
    start_date date,
    status varchar(255),
    tenant_id varchar(255),
    tenure_months integer,
    updated_at timestamp(6),
    primary key (id)
);

create table payroll_payslips (
    id varchar(255) not null,
    allowances numeric(14,2),
    basic numeric(14,2),
    created_at timestamp(6),
    edli numeric(14,2),
    employee_id varchar(255),
    employer_esi numeric(14,2),
    employer_pf numeric(14,2),
    eps_wages numeric(14,2),
    esi_employee numeric(14,2),
    esi_wages numeric(14,2),
    gratuity_provision numeric(14,2),
    gross numeric(14,2),
    hra numeric(14,2),
    lop_days integer,
    lwf numeric(14,2),
    lwf_employer numeric(14,2),
    net numeric(14,2),
    other_deductions numeric(14,2),
    paid_days integer,
    payment_date date,
    payment_failure_reason varchar(255),
    payment_reference varchar(255),
    payment_status varchar(255),
    payroll_run_id varchar(255),
    pf_employee numeric(14,2),
    pf_wages numeric(14,2),
    professional_tax numeric(14,2),
    rule_version integer,
    statutory_bonus numeric(14,2),
    tds numeric(14,2),
    tenant_id varchar(255),
    total_deductions numeric(14,2),
    variable_pay numeric(14,2),
    working_days integer,
    primary key (id),
    unique (tenant_id, payroll_run_id, employee_id)
);

create table payroll_rules (
    id varchar(255) not null,
    config TEXT,
    created_at timestamp(6),
    effective_from date,
    is_active boolean,
    name varchar(255),
    tenant_id varchar(255),
    version integer,
    primary key (id),
    unique (tenant_id, version)
);

create table payroll_runs (
    id varchar(255) not null,
    approved_at timestamp(6),
    approved_by varchar(255),
    compute_status varchar(255),
    computed_at timestamp(6),
    created_at timestamp(6),
    employee_count integer,
    employer_cost numeric(14,2),
    last_compute_error varchar(255),
    notes varchar(255),
    paid_at timestamp(6),
    period_month integer,
    period_year integer,
    processed_at timestamp(6),
    processed_by varchar(255),
    status varchar(255),
    tenant_id varchar(255),
    total_deductions numeric(14,2),
    total_gross numeric(14,2),
    total_net numeric(14,2),
    total_tds numeric(14,2),
    updated_at timestamp(6),
    working_days integer,
    primary key (id),
    unique (tenant_id, period_month, period_year)
);

create table payroll_salary_components (
    id varchar(255) not null,
    category varchar(255),
    created_at timestamp(6),
    default_kind varchar(255),
    deleted_at timestamp(6),
    in_bonus_wage boolean,
    in_esi_wage boolean,
    in_pf_wage boolean,
    is_taxable boolean,
    component_key varchar(255),
    name varchar(255),
    sort_order integer,
    tenant_id varchar(255),
    updated_at timestamp(6),
    primary key (id)
);

create table payroll_salary_structures (
    id varchar(255) not null,
    basic_monthly numeric(14,2),
    created_at timestamp(6),
    effective_from date,
    employee_id varchar(255),
    hra_monthly numeric(14,2),
    note varchar(255),
    other_allowances_monthly numeric(14,2),
    tenant_id varchar(255),
    variable_pay_monthly numeric(14,2),
    primary key (id),
    unique (tenant_id, employee_id, effective_from)
);

create table payroll_salary_templates (
    id varchar(255) not null,
    created_at timestamp(6),
    deleted_at timestamp(6),
    description varchar(255),
    effective_from date,
    is_default boolean,
    name varchar(255),
    tenant_id varchar(255),
    updated_at timestamp(6),
    primary key (id)
);

create table payroll_tax_certificates (
    id varchar(255) not null,
    annexure_i_by_this_employer boolean,
    authenticated_at timestamp(6),
    authentication_method varchar(255),
    control_number varchar(255),
    created_at timestamp(6),
    created_by_email varchar(255),
    deleted_at timestamp(6),
    employee_id varchar(255),
    file_name varchar(255),
    financial_year varchar(255),
    form_number varchar(255),
    is_duplicate boolean,
    mime_type varchar(255),
    published_at timestamp(6),
    signatory_name varchar(255),
    size_bytes integer,
    status varchar(255),
    storage_path varchar(255),
    supersedes_id varchar(255),
    tenant_id varchar(255),
    traces_downloaded_at timestamp(6),
    updated_at timestamp(6),
    primary key (id)
);

create table payroll_tax_profiles (
    id varchar(255) not null,
    created_at timestamp(6),
    declaration_status varchar(255),
    declarations TEXT,
    employee_id varchar(255),
    financial_year varchar(255),
    house_property_loss numeric(14,2),
    metro_city boolean,
    other_income numeric(14,2),
    prior_employer_income numeric(14,2),
    prior_employer_tds numeric(14,2),
    regime varchar(255),
    rent_paid_annual numeric(14,2),
    review_note varchar(255),
    reviewed_at timestamp(6),
    reviewed_by_email varchar(255),
    submitted_at timestamp(6),
    submitted_by_email varchar(255),
    tenant_id varchar(255),
    updated_at timestamp(6),
    updated_by_email varchar(255),
    primary key (id),
    unique (tenant_id, employee_id, financial_year)
);

create table payroll_tds_challans (
    id varchar(255) not null,
    bin varchar(255),
    bsr_code varchar(255),
    challan_serial varchar(255),
    created_at timestamp(6),
    deleted_at timestamp(6),
    deposit_date date,
    fee_amount numeric(14,2),
    financial_year varchar(255),
    interest_amount numeric(14,2),
    note varchar(255),
    quarter integer,
    section varchar(255),
    status varchar(255),
    tds_amount numeric(14,2),
    tenant_id varchar(255),
    updated_at timestamp(6),
    primary key (id)
);

create table payroll_template_components (
    id varchar(255) not null,
    component_id varchar(255),
    created_at timestamp(6),
    deleted_at timestamp(6),
    kind varchar(255),
    sort_order integer,
    template_id varchar(255),
    tenant_id varchar(255),
    updated_at timestamp(6),
    value numeric(14,2),
    primary key (id),
    unique (tenant_id, template_id, component_id)
);

create table performance_review (
    id varchar(255) not null,
    acknowledged_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone not null,
    cycle_name varchar(255) not null,
    due_date varchar(255),
    employee_comment TEXT,
    employee_id varchar(255) not null,
    improvements TEXT,
    overall_rating float(53),
    period_end varchar(255) not null,
    period_start varchar(255) not null,
    ratings TEXT,
    reviewer_id varchar(255),
    status varchar(255),
    strengths TEXT,
    submitted_at timestamp(6) with time zone,
    tenant_id varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table plans (
    id varchar(255) not null,
    annual_policy varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    description TEXT not null,
    features TEXT not null,
    included_seats integer not null,
    is_active boolean not null,
    is_popular boolean not null,
    key varchar(255) not null unique,
    max_employees integer not null,
    max_seats integer not null,
    modules TEXT,
    name varchar(255) not null,
    per_seat_monthly_paise integer not null,
    per_seat_yearly_paise integer not null,
    price_monthly integer not null,
    price_yearly integer not null,
    pricing_model varchar(255) not null,
    sort_order integer not null,
    tiers_json TEXT not null,
    updated_at timestamp(6) with time zone not null,
    version integer not null,
    primary key (id)
);

create table platform_audit_log (
    id varchar(255) not null,
    action varchar(255) not null,
    actor_email varchar(255) not null,
    actor_id varchar(255),
    created_at timestamp(6) with time zone not null,
    entity_id varchar(255),
    entity_type varchar(255),
    ip varchar(255),
    metadata TEXT,
    summary TEXT not null,
    primary key (id)
);

create table platform_setting (
    id varchar(255) not null,
    key varchar(255) not null unique,
    updated_at timestamp(6) with time zone not null,
    updated_by_id varchar(255),
    value TEXT not null,
    primary key (id)
);

create table platform_user (
    id varchar(255) not null,
    created_at timestamp(6),
    deleted_at timestamp(6),
    email varchar(255) not null unique,
    last_login_at timestamp(6),
    must_change_password boolean,
    name varchar(255),
    password_hash varchar(255) not null,
    role varchar(255),
    status varchar(255),
    updated_at timestamp(6),
    primary key (id)
);

create table poll_options (
    id varchar(255) not null,
    label varchar(255) not null,
    poll_id varchar(255) not null,
    position integer not null,
    tenant_id varchar(255) not null,
    primary key (id)
);

create table poll_votes (
    id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    option_id varchar(255) not null,
    poll_id varchar(255) not null,
    tenant_id varchar(255) not null,
    user_id varchar(255) not null,
    primary key (id),
    constraint uq_poll_votes_poll_user unique (poll_id, user_id)
);

create table polls (
    id varchar(255) not null,
    anonymous boolean not null,
    audience varchar(255) not null,
    closes_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone not null,
    created_by_email varchar(255) not null,
    deleted_at timestamp(6) with time zone,
    department_id varchar(255),
    description TEXT,
    question varchar(255) not null,
    status varchar(255) not null,
    tenant_id varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table session (
    id varchar(255) not null,
    created_at timestamp(6),
    expires_at timestamp(6),
    ip varchar(255),
    revoked_at timestamp(6),
    role varchar(255),
    tenant_id varchar(255),
    token_hash varchar(64) unique,
    user_agent varchar(255),
    user_id varchar(255) not null,
    user_type varchar(255) not null,
    primary key (id)
);

create table shift (
    id varchar(255) not null,
    break_minutes integer not null,
    created_at timestamp(6),
    deleted_at timestamp(6),
    end_time varchar(255) not null,
    grace_minutes integer not null,
    is_default boolean not null,
    name varchar(255) not null,
    overtime_after_minutes integer not null,
    start_time varchar(255) not null,
    tenant_id varchar(255) not null,
    updated_at timestamp(6),
    primary key (id)
);

create table subscription_snapshots (
    id varchar(255) not null,
    annual_policy varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    created_by_email varchar(255),
    included_seats integer not null,
    max_seats integer not null,
    modules TEXT not null,
    per_seat_monthly_paise integer not null,
    per_seat_yearly_paise integer not null,
    plan_id varchar(255) not null,
    plan_version integer not null,
    pricing_model varchar(255) not null,
    reason varchar(255) not null,
    subscription_id varchar(255) not null,
    tenant_id varchar(255) not null,
    tiers_json TEXT not null,
    primary key (id)
);

create table subscriptions (
    id varchar(255) not null,
    billing_cycle varchar(255) not null,
    cancelled_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone not null,
    current_period_end timestamp(6) with time zone not null,
    plan_id varchar(255) not null,
    seats integer not null,
    started_at timestamp(6) with time zone not null,
    status varchar(255) not null,
    tenant_id varchar(255) not null unique,
    trial_ends_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table team (
    id varchar(64) not null,
    created_at timestamp(6) with time zone,
    deleted_at timestamp(6) with time zone,
    department_id varchar(64),
    description varchar(512),
    lead_employee_id varchar(64),
    name varchar(255) not null,
    tenant_id varchar(64) not null,
    updated_at timestamp(6) with time zone,
    primary key (id),
    constraint uk_team_tenant_name unique (tenant_id, name)
);

create table tenant (
    id varchar(255) not null,
    about TEXT,
    allow_cross_year_leave boolean not null,
    brand_color varchar(255) not null,
    company_size varchar(255),
    created_at timestamp(6) with time zone not null,
    custom_domain varchar(255),
    deleted_at timestamp(6) with time zone,
    domain_verified boolean not null,
    industry varchar(255),
    leave_year_start_month integer not null,
    leave_year_type varchar(255) not null,
    logo_text varchar(255),
    name varchar(255) not null,
    owner_email varchar(255) not null,
    owner_name varchar(255) not null,
    slug varchar(255) not null unique,
    status varchar(255) not null,
    suspended_at timestamp(6) with time zone,
    tax_declaration_lock_day_month varchar(255),
    timezone varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    weekly_off_days integer[],
    primary key (id)
);

create table tenant_audit_log (
    id varchar(255) not null,
    action varchar(255) not null,
    actor_email varchar(255) not null,
    actor_role varchar(255),
    created_at timestamp(6) with time zone not null,
    entity_id varchar(255),
    entity_type varchar(255),
    metadata varchar(255),
    summary varchar(255) not null,
    tenant_id varchar(255) not null,
    primary key (id)
);

create table tenant_role (
    id varchar(255) not null,
    created_at timestamp(6),
    deleted_at timestamp(6),
    description varchar(255),
    name varchar(255),
    permissions TEXT,
    tenant_id varchar(255) not null,
    updated_at timestamp(6),
    primary key (id)
);

create table tenant_statutory_profile (
    id varchar(255) not null,
    address_line varchar(255),
    city varchar(255),
    created_at timestamp(6) with time zone not null,
    deductor_category varchar(255),
    email varchar(255),
    esi_employer_code varchar(255),
    legal_name varchar(255),
    pan varchar(255),
    pf_establishment_code varchar(255),
    phone varchar(255),
    pincode varchar(255),
    pt_registration_number varchar(255),
    responsible_person_designation varchar(255),
    responsible_person_name varchar(255),
    responsible_person_phone varchar(255),
    state varchar(255),
    tan varchar(255),
    tenant_id varchar(255) not null unique,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create table tenant_user (
    id varchar(255) not null,
    created_at timestamp(6),
    custom_role_id varchar(255),
    deleted_at timestamp(6),
    email varchar(255) not null,
    email_verified boolean,
    employee_id varchar(255) unique,
    last_login_at timestamp(6),
    must_change_password boolean,
    password_hash varchar(255) not null,
    role varchar(255),
    status varchar(255),
    tenant_id varchar(255) not null,
    updated_at timestamp(6),
    primary key (id),
    constraint tenant_user_tenant_email_key unique (tenant_id, email)
);

create table tickets (
    id varchar(255) not null,
    assignee_email varchar(255),
    assignee_user_id varchar(255),
    body TEXT not null,
    category varchar(255) not null,
    closed_at timestamp(6) with time zone,
    code integer not null,
    created_at timestamp(6) with time zone not null,
    priority varchar(255) not null,
    requester_employee_id varchar(255) not null,
    resolution TEXT,
    resolved_at timestamp(6) with time zone,
    status varchar(255) not null,
    subject varchar(255) not null,
    tenant_id varchar(255) not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_tickets_tenant_code unique (tenant_id, code)
);

create index idx_announcement_acks_tenant_announcement
   on announcement_acks (tenant_id, announcement_id);

create index idx_announcements_tenant_published
   on announcements (tenant_id, published_at);

create index idx_asset_tenant_status
   on asset (tenant_id, status);

create index idx_asset_tenant_serial
   on asset (tenant_id, serial_number);

create index idx_asset_assignment_tenant_employee
   on asset_assignment (tenant_id, employee_id);

create index idx_asset_assignment_tenant_asset
   on asset_assignment (tenant_id, asset_id);

create index idx_candidate_tenant_stage
   on candidate (tenant_id, stage);

create index idx_candidate_tenant_job_stage
   on candidate (tenant_id, job_opening_id, stage);

create index idx_demo_request_status_created_at
   on demo_request (status, created_at);

create index idx_demo_request_anonymised_at
   on demo_request (anonymised_at);

create index idx_document_access_log_tenant_document_created
   on document_access_log (tenant_id, document_id, created_at);

create index idx_document_file_tenant_category
   on document_file (tenant_id, category);

create index idx_document_file_tenant_employee
   on document_file (tenant_id, employee_id);

create index idx_exit_record_tenant_status
   on exit_record (tenant_id, status);

create index idx_expense_claim_tenant_status
   on expense_claim (tenant_id, status);

create index idx_expense_claim_tenant_employee
   on expense_claim (tenant_id, employee_id);

create index idx_goal_tenant_employee
   on goal (tenant_id, employee_id);

create index idx_goal_tenant_quarter
   on goal (tenant_id, quarter);

create index idx_hr_task_tenant_kind_status
   on hr_task (tenant_id, kind, status);

create index idx_hr_task_tenant_employee
   on hr_task (tenant_id, employee_id);

create index idx_hr_task_template_tenant_kind_active
   on hr_task_template (tenant_id, kind, active);

create index idx_interview_tenant_scheduled
   on interview (tenant_id, scheduled_at);

create index idx_job_opening_tenant_status
   on job_opening (tenant_id, status);

create index idx_leave_ledger_tenant_emp_type_year_created
   on leave_ledger_entry (tenant_id, employee_id, leave_type_id, year, created_at);

create index idx_leave_ledger_tenant_request
   on leave_ledger_entry (tenant_id, leave_request_id);

create index idx_leave_request_tenant_status
   on leave_request (tenant_id, status);

create index idx_leave_request_tenant_employee
   on leave_request (tenant_id, employee_id);

create index idx_leave_request_tenant_start
   on leave_request (tenant_id, start_date);

create index idx_leave_request_tenant_status_created
   on leave_request (tenant_id, status, created_at);

create index idx_leave_request_tenant_emp_status_range
   on leave_request (tenant_id, employee_id, status, start_date, end_date);

create index idx_leave_segment_tenant_year
   on leave_request_segment (tenant_id, year);

create index idx_letter_request_tenant_status
   on letter_request (tenant_id, status);

create index idx_letter_request_tenant_employee
   on letter_request (tenant_id, employee_id);

create index idx_notification_preferences_tenant
   on notification_preferences (tenant_id);

create index idx_notifications_tenant_user_read
   on notifications (tenant_id, user_id, read_at);

create index idx_notifications_tenant_user_created
   on notifications (tenant_id, user_id, created_at);

create index idx_performance_review_tenant_status
   on performance_review (tenant_id, status);

create index idx_performance_review_tenant_employee
   on performance_review (tenant_id, employee_id);

create index idx_platform_audit_log_created_at
   on platform_audit_log (created_at);

create index idx_platform_audit_log_entity
   on platform_audit_log (entity_type, entity_id);

create index idx_platform_audit_log_actor_email
   on platform_audit_log (actor_email);

create index idx_poll_options_tenant_poll
   on poll_options (tenant_id, poll_id);

create index idx_poll_votes_tenant_poll
   on poll_votes (tenant_id, poll_id);

create index idx_polls_tenant_status_created
   on polls (tenant_id, status, created_at);

create index session_user_id_idx
   on session (user_id);

create index session_expires_at_idx
   on session (expires_at);

create index session_tenant_expires_idx
   on session (tenant_id, expires_at);

create index idx_tenant_status
   on tenant (status);

create index idx_tenant_audit_log_tenant_created
   on tenant_audit_log (tenant_id, created_at);

create index idx_tickets_tenant_status_created
   on tickets (tenant_id, status, created_at);

create index idx_tickets_tenant_requester
   on tickets (tenant_id, requester_employee_id);

create index idx_tickets_tenant_assignee_status
   on tickets (tenant_id, assignee_user_id, status);

alter table if exists leave_balance
   add constraint fk_leave_balance_leave_type
   foreign key (leave_type_id)
   references leave_type;

alter table if exists leave_request
   add constraint fk_leave_request_leave_type
   foreign key (leave_type_id)
   references leave_type;

alter table if exists leave_request_segment
   add constraint fk_leave_request_segment_leave_request
   foreign key (leave_request_id)
   references leave_request;
