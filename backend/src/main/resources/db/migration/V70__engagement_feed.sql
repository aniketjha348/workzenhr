-- =============================================================================
-- WorkZenHR -- V70: employee social feed, greeting cards and engagement settings (issue #117)
-- =============================================================================
-- Additive only. Tenant-scoped tables follow the V2/V69 RLS convention.

create table feed_posts (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    author_email varchar(255) not null,
    author_user_id varchar(255),
    author_employee_id varchar(255),
    body TEXT not null,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    primary key (id)
);

create index idx_feed_posts_tenant_created on feed_posts (tenant_id, created_at);

create table feed_post_reactions (
    id varchar(64) not null,
    tenant_id varchar(255) not null,
    post_id varchar(64) not null,
    user_id varchar(255) not null,
    emoji varchar(16) not null,
    created_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uq_feed_post_reactions_post_user_emoji unique (post_id, user_id, emoji)
);

create index idx_feed_post_reactions_tenant_post on feed_post_reactions (tenant_id, post_id);

create table engagement_settings (
    tenant_id varchar(255) not null,
    greetings_enabled boolean not null default true,
    updated_at timestamp(6) with time zone not null,
    primary key (tenant_id)
);

alter table feed_posts enable row level security;
alter table feed_posts force row level security;
create policy rls_feed_posts on feed_posts
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table feed_post_reactions enable row level security;
alter table feed_post_reactions force row level security;
create policy rls_feed_post_reactions on feed_post_reactions
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

alter table engagement_settings enable row level security;
alter table engagement_settings force row level security;
create policy rls_engagement_settings on engagement_settings
    using (tenant_id = current_setting('app.tenant_id', true))
    with check (tenant_id = current_setting('app.tenant_id', true));

grant select, insert, update, delete on feed_posts to workzenhr_app;
grant select, insert, update, delete on feed_post_reactions to workzenhr_app;
grant select, insert, update, delete on engagement_settings to workzenhr_app;

grant select, insert, update, delete on feed_posts to workzenhr_platform;
grant select, insert, update, delete on feed_post_reactions to workzenhr_platform;
grant select, insert, update, delete on engagement_settings to workzenhr_platform;
