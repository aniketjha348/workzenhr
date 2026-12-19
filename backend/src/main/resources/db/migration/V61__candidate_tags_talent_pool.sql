-- Candidate tags + talent pool (issue #112).
-- Recruiter-owned labels and a silver-medalist pool flag keep a candidate
-- discoverable after the opening closes. Additive and defaulted, so existing
-- rows are unchanged: no tags, not pooled.
alter table candidate add column tags varchar(1000);

alter table candidate add column talent_pool boolean not null default false;

create index idx_candidate_tenant_pool on candidate (tenant_id, talent_pool);
