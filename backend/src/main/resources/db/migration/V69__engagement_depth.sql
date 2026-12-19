-- =============================================================================
-- WorkZenHR -- V69: engagement depth (issue #117)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V58 RLS conventions reused.
--
-- Announcements gain: scheduled publishing (scheduled_at), per-user read
-- receipts (announcement_reads), file attachments (announcement_attachments,
-- bytes live in object storage), comments with moderation (announcement_comments)
-- and emoji reactions (announcement_reactions).
--
-- audience_targets is the one reusable custom-audience table shared by
-- announcements and polls: owner_type names the aggregate, target_type is
-- DEPARTMENT | LOCATION | DESIGNATION and target_id points at the owning
-- module's org row (no cross-module FK by design).
--
-- Surveys are the structured engagement surface (polls stay lightweight):
-- survey -> questions -> options, survey_responses (one per member, the user
-- id is never exposed) and survey_answers (numeric / text / chosen option ids).
-- =============================================================================

alter table announcements add column scheduled_at timestamp(6) with time zone;

create table announcement_reads (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    announcement_id varchar(255) not null,
    user_id varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_announcement_reads_announcement_user unique (announcement_id, user_id)
);

create index idx_announcement_reads_tenant_announcement
    on announcement_reads (tenant_id, announcement_id);

create table announcement_attachments (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    announcement_id varchar(255) not null,
    file_name varchar(255) not null,
    content_type varchar(255) not null,
    size_bytes bigint not null,
    storage_key varchar(512) not null,
    created_at timestamp(6) with time zone not null,
    primary key (id)
);

create index idx_announcement_attachments_tenant_announcement
    on announcement_attachments (tenant_id, announcement_id);

create table announcement_comments (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    announcement_id varchar(255) not null,
    author_email varchar(255) not null,
    body TEXT not null,
    hidden boolean not null default false,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    primary key (id)
);

create index idx_announcement_comments_tenant_announcement
    on announcement_comments (tenant_id, announcement_id, created_at);

create table announcement_reactions (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    announcement_id varchar(255) not null,
    user_id varchar(255) not null,
    emoji varchar(16) not null,
    created_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_announcement_reactions_announcement_user_emoji
        unique (announcement_id, user_id, emoji)
);

create index idx_announcement_reactions_tenant_announcement
    on announcement_reactions (tenant_id, announcement_id);

create table audience_targets (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    owner_type varchar(32) not null,
    owner_id varchar(64) not null,
    target_type varchar(32) not null,
    target_id varchar(64) not null,
    created_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_audience_targets_owner_target
        unique (owner_type, owner_id, target_type, target_id)
);

create index idx_audience_targets_tenant_owner
    on audience_targets (tenant_id, owner_type, owner_id);

create table surveys (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    title varchar(160) not null,
    description TEXT,
    kind varchar(32) not null,
    status varchar(16) not null,
    anonymous boolean not null,
    anonymity_threshold integer not null,
    closes_at timestamp(6) with time zone,
    created_by_email varchar(255) not null,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    primary key (id)
);

create index idx_surveys_tenant_status_created on surveys (tenant_id, status, created_at);

create table survey_questions (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    survey_id varchar(64) not null,
    prompt varchar(500) not null,
    type varchar(32) not null,
    position integer not null,
    required boolean not null,
    scale_min integer,
    scale_max integer,
    primary key (id)
);

create index idx_survey_questions_tenant_survey on survey_questions (tenant_id, survey_id, position);

create table survey_options (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    question_id varchar(64) not null,
    label varchar(160) not null,
    position integer not null,
    primary key (id)
);

create index idx_survey_options_tenant_question on survey_options (tenant_id, question_id, position);

create table survey_responses (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    survey_id varchar(64) not null,
    user_id varchar(255) not null,
    submitted_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_survey_responses_survey_user unique (survey_id, user_id)
);

create index idx_survey_responses_tenant_survey on survey_responses (tenant_id, survey_id);

create table survey_answers (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    response_id varchar(64) not null,
    question_id varchar(64) not null,
    number_value integer,
    text_value TEXT,
    option_ids TEXT,
    primary key (id)
);

create index idx_survey_answers_tenant_response on survey_answers (tenant_id, response_id);
create index idx_survey_answers_tenant_question on survey_answers (tenant_id, question_id);

-- RLS: same tenant-isolation convention as V2/V58/V63.
alter table announcement_reads enable row level security;
alter table announcement_reads force row level security;
create policy rls_announcement_reads on announcement_reads
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table announcement_attachments enable row level security;
alter table announcement_attachments force row level security;
create policy rls_announcement_attachments on announcement_attachments
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table announcement_comments enable row level security;
alter table announcement_comments force row level security;
create policy rls_announcement_comments on announcement_comments
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table announcement_reactions enable row level security;
alter table announcement_reactions force row level security;
create policy rls_announcement_reactions on announcement_reactions
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table audience_targets enable row level security;
alter table audience_targets force row level security;
create policy rls_audience_targets on audience_targets
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table surveys enable row level security;
alter table surveys force row level security;
create policy rls_surveys on surveys
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table survey_questions enable row level security;
alter table survey_questions force row level security;
create policy rls_survey_questions on survey_questions
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table survey_options enable row level security;
alter table survey_options force row level security;
create policy rls_survey_options on survey_options
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table survey_responses enable row level security;
alter table survey_responses force row level security;
create policy rls_survey_responses on survey_responses
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table survey_answers enable row level security;
alter table survey_answers force row level security;
create policy rls_survey_answers on survey_answers
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

grant select, insert, update, delete on announcement_reads to workzenhr_app;
grant select, insert, update, delete on announcement_attachments to workzenhr_app;
grant select, insert, update, delete on announcement_comments to workzenhr_app;
grant select, insert, update, delete on announcement_reactions to workzenhr_app;
grant select, insert, update, delete on audience_targets to workzenhr_app;
grant select, insert, update, delete on surveys to workzenhr_app;
grant select, insert, update, delete on survey_questions to workzenhr_app;
grant select, insert, update, delete on survey_options to workzenhr_app;
grant select, insert, update, delete on survey_responses to workzenhr_app;
grant select, insert, update, delete on survey_answers to workzenhr_app;

grant select, insert, update, delete on announcement_reads to workzenhr_platform;
grant select, insert, update, delete on announcement_attachments to workzenhr_platform;
grant select, insert, update, delete on announcement_comments to workzenhr_platform;
grant select, insert, update, delete on announcement_reactions to workzenhr_platform;
grant select, insert, update, delete on audience_targets to workzenhr_platform;
grant select, insert, update, delete on surveys to workzenhr_platform;
grant select, insert, update, delete on survey_questions to workzenhr_platform;
grant select, insert, update, delete on survey_options to workzenhr_platform;
grant select, insert, update, delete on survey_responses to workzenhr_platform;
grant select, insert, update, delete on survey_answers to workzenhr_platform;
