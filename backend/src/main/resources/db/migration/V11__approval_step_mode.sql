-- =============================================================================
-- V11: per-step approval mode (parallel approvals)
-- =============================================================================
-- A level may now have more than one approver (any-one / all-must). Each
-- generated step records which mode its level uses so the decision logic can
-- group steps of the same level. Existing rows are null, which the entity
-- maps to SINGLE — exactly the behaviour they already had.
--
-- Nullable by design: an older application version tolerates and ignores the
-- column.

alter table approval_step
    add column if not exists mode varchar(255);

alter table approval_step
    add constraint approval_step_mode_check
        check (mode is null or mode in ('SINGLE', 'ANY_ONE', 'ALL'));

-- Decisions read the full chain for one entity; this index keeps the
-- "is my level satisfied yet?" lookup cheap as chains grow.
create index if not exists idx_approval_step_chain
    on approval_step (tenant_id, entity_type, entity_id, level);
