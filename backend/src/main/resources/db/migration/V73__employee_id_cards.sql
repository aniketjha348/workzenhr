-- =============================================================================
-- WorkZenHR -- V73: employee ID cards (templates and issuances)
-- =============================================================================
-- Additive only. Tenant-scoped tables follow the V2/V70 RLS convention.

create table id_card_template (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    name varchar(120) not null,
    subtitle varchar(160),
    accent_color varchar(16) not null default '#2563EB',
    validity_months integer not null default 24,
    show_department boolean not null default true,
    show_designation boolean not null default true,
    show_blood_group boolean not null default false,
    show_phone boolean not null default true,
    is_default boolean not null default false,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create index idx_id_card_template_tenant on id_card_template (tenant_id);

create table id_card_issuance (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    employee_id varchar(255) not null,
    template_id varchar(64),
    card_number varchar(64) not null,
    barcode_value varchar(96) not null,
    status varchar(24) not null default 'ISSUED',
    issued_at timestamp(6) with time zone not null,
    expires_at timestamp(6) with time zone,
    revoked_at timestamp(6) with time zone,
    issued_by varchar(255),
    primary key (id),
    constraint uq_id_card_tenant_number unique (tenant_id, card_number)
);

create index idx_id_card_issuance_tenant_emp on id_card_issuance (tenant_id, employee_id);
create index idx_id_card_issuance_tenant_status on id_card_issuance (tenant_id, status);

alter table id_card_template enable row level security;
alter table id_card_template force row level security;
create policy rls_id_card_template on id_card_template
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table id_card_issuance enable row level security;
alter table id_card_issuance force row level security;
create policy rls_id_card_issuance on id_card_issuance
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

grant select, insert, update, delete on id_card_template to workzenhr_app;
grant select, insert, update, delete on id_card_issuance to workzenhr_app;
