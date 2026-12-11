-- =============================================================================
-- WorkZenHR -- V33: custom field section grouping (round 3)
-- =============================================================================
-- Additive only; V24__custom_fields.sql stays frozen. Adds a nullable
-- free-text `section` grouping label to custom_field_def: definitions sharing
-- a section are presented together by clients (forms-builder grouping),
-- while the backend ordering contract is unchanged (sort_order, field_key;
-- the frontend groups). NULL means "no explicit section" — presentation
-- falls back to a default "Details" heading client-side; the column itself
-- deliberately carries no default so null stays distinguishable from a
-- section literally named "Details". Clearing a section (patch with "" in
-- the service contract) stores NULL again.
--
-- No index: section is a presentation grouping over the already-indexed
-- (tenant_id, entity_type, sort_order, field_key) display order.
-- RLS/grants: custom_field_def already carries its V24 policy and grants;
-- the new column inherits them unchanged.
--
-- Deploy contract: Hibernate `validate` runs together with the updated
-- CustomFieldDef entity (section varchar(255) nullable).
-- =============================================================================

ALTER TABLE custom_field_def
    ADD COLUMN section varchar(255);
