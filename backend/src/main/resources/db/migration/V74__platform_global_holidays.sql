-- =============================================================================
-- WorkZenHR -- V74: platform global holidays catalog
-- =============================================================================
-- Platform-owned repository of national/public holidays maintained by
-- Platform Admin (SUPPORT+ read, OPERATIONS+ write).

create table platform_global_holiday (
    id varchar(64) not null,
    holiday_key varchar(96) not null,
    name varchar(160) not null,
    holiday_date varchar(16) not null,
    holiday_year integer not null,
    country_code varchar(8) not null default 'IN',
    type varchar(32) not null default 'NATIONAL',
    description varchar(512),
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_platform_global_holiday_key_year unique (holiday_key, holiday_year, country_code)
);

create index idx_platform_global_holiday_year on platform_global_holiday (holiday_year, country_code);

grant select, insert, update, delete on platform_global_holiday to workzenhr_app;

alter table platform_global_holiday enable row level security;
create policy rls_platform_global_holiday on platform_global_holiday for all
    using (current_setting('app.scope', true) = 'platform')
    with check (current_setting('app.scope', true) = 'platform');

insert into platform_global_holiday (id, holiday_key, name, holiday_date, holiday_year, country_code, type, description, created_at, updated_at)
values
    ('gh-in-2026-republic', 'republic-day', 'Republic Day', '2026-01-26', 2026, 'IN', 'NATIONAL', 'India Republic Day', now(), now()),
    ('gh-in-2026-holi', 'holi', 'Holi', '2026-03-04', 2026, 'IN', 'PUBLIC', 'Festival of Colors', now(), now()),
    ('gh-in-2026-independence', 'independence-day', 'Independence Day', '2026-08-15', 2026, 'IN', 'NATIONAL', 'India Independence Day', now(), now()),
    ('gh-in-2026-gandhi', 'gandhi-jayanti', 'Gandhi Jayanti', '2026-10-02', 2026, 'IN', 'NATIONAL', 'Birthday of Mahatma Gandhi', now(), now()),
    ('gh-in-2026-diwali', 'diwali', 'Diwali', '2026-11-08', 2026, 'IN', 'PUBLIC', 'Festival of Lights', now(), now()),
    ('gh-in-2026-christmas', 'christmas', 'Christmas Day', '2026-12-25', 2026, 'IN', 'PUBLIC', 'Christmas Day', now(), now())
on conflict do nothing;
