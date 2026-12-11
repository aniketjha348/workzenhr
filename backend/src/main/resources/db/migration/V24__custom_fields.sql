-- =============================================================================
-- WorkZenHR -- V24: employee-scoped custom fields (foundation, v1)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V15/V17 conventions reused
-- (lowercase create table, composite tenant FKs, ENABLE+FORCE RLS, grants).
-- Closes phase 1 of ZOHO_GAP_ANALYSIS_DEC2026 P1 / section 10A forms-builder
-- depth: tenant-defined fields on the employee record. Deliberately narrower
-- than Zoho's full forms engine (see deferred list in CustomFieldService):
-- v1 is EMPLOYEE-only, flat fields (no tabular/repeating sections, no lookup
-- or formula fields), no per-field encryption at rest and no quota engine.
--
--   custom_field_def   -- tenant-defined field definitions:
--                         field types TEXT/NUMBER/DATE/BOOLEAN/SELECT/
--                         TEXTAREA, SELECT options as a JSON string array,
--                         required/sensitive flags, sort order, soft delete.
--   custom_field_value -- one typed value per (tenant, entity, employee,
--                         field_def): exactly one of value_text /
--                         value_number / value_date / value_bool is set.
--                         entity_id is the employee id in v1 (entity_type is
--                         CHECKed to 'EMPLOYEE'). Clearing a value deletes
--                         the row (the service contract), so no deleted_at.
--
-- Sensitive fields (is_sensitive) store values in the same typed columns;
-- masking is a read-path rule in the service layer (values are returned as
-- null + masked=true unless the caller holds employees:read_salary), never
-- a client-side option. There is no per-request unmask parameter.
--
-- Column families follow V15: employee id+tenant_id are varchar(255), so
-- custom_field_def.tenant_id and custom_field_value.{tenant_id,entity_id,
-- field_def_id} are varchar(255) so the composite FKs pair exactly with
-- employee(tenant_id, id) and custom_field_def(tenant_id, id).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. custom_field_def (tenant-defined field definitions)
-- ----------------------------------------------------------------------------
create table custom_field_def (
    id           varchar(255) NOT NULL,
    tenant_id    varchar(255) NOT NULL,
    entity_type  varchar(32)  NOT NULL DEFAULT 'EMPLOYEE',
    field_key    varchar(64)  NOT NULL,
    label        varchar(255) NOT NULL,
    field_type   varchar(32)  NOT NULL,
    options_json text,
    is_required  boolean      NOT NULL DEFAULT false,
    is_sensitive boolean      NOT NULL DEFAULT false,
    sort_order   integer      NOT NULL DEFAULT 0,
    is_active    boolean      NOT NULL DEFAULT true,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    deleted_at   timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT ck_custom_field_def_entity_type
        CHECK (entity_type = 'EMPLOYEE'),
    CONSTRAINT ck_custom_field_def_field_type
        CHECK (field_type IN ('TEXT', 'NUMBER', 'DATE', 'BOOLEAN', 'SELECT', 'TEXTAREA')),
    CONSTRAINT ck_custom_field_def_field_key
        CHECK (field_key ~ '^[a-z][a-z0-9_]*$'),
    CONSTRAINT ck_custom_field_def_sort_order
        CHECK (sort_order >= 0),
    CONSTRAINT ck_custom_field_def_select_options
        CHECK ((field_type = 'SELECT' AND options_json IS NOT NULL AND btrim(options_json) <> '')
            OR (field_type <> 'SELECT' AND options_json IS NULL))
);
CREATE UNIQUE INDEX uq_custom_field_def_tenant_id ON custom_field_def (tenant_id, id);
-- One live definition per (tenant, entity, field_key); a soft-deleted key may
-- be reused by a later definition (partial unique, V17 precedent).
CREATE UNIQUE INDEX uq_custom_field_def_tenant_entity_key_live
    ON custom_field_def (tenant_id, entity_type, field_key) WHERE deleted_at IS NULL;
CREATE INDEX idx_custom_field_def_tenant_entity_sort
    ON custom_field_def (tenant_id, entity_type, sort_order, field_key);

-- ----------------------------------------------------------------------------
-- 2. custom_field_value (typed values; entity_id is the employee id in v1)
-- ----------------------------------------------------------------------------
create table custom_field_value (
    id           varchar(255) NOT NULL,
    tenant_id    varchar(255) NOT NULL,
    entity_type  varchar(32)  NOT NULL DEFAULT 'EMPLOYEE',
    entity_id    varchar(255) NOT NULL,
    field_def_id varchar(255) NOT NULL,
    value_text   text,
    value_number numeric(19,4),
    value_date   date,
    value_bool   boolean,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_custom_field_value_field_def_tenant
        FOREIGN KEY (tenant_id, field_def_id) REFERENCES custom_field_def (tenant_id, id),
    CONSTRAINT fk_custom_field_value_employee_tenant
        FOREIGN KEY (tenant_id, entity_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT ck_custom_field_value_entity_type
        CHECK (entity_type = 'EMPLOYEE'),
    CONSTRAINT ck_custom_field_value_exactly_one_typed
        CHECK ((CASE WHEN value_text IS NOT NULL THEN 1 ELSE 0 END
              + CASE WHEN value_number IS NOT NULL THEN 1 ELSE 0 END
              + CASE WHEN value_date IS NOT NULL THEN 1 ELSE 0 END
              + CASE WHEN value_bool IS NOT NULL THEN 1 ELSE 0 END) = 1),
    CONSTRAINT uk_custom_field_value_tenant_entity_field
        UNIQUE (tenant_id, entity_type, entity_id, field_def_id)
);
CREATE UNIQUE INDEX uq_custom_field_value_tenant_id ON custom_field_value (tenant_id, id);
CREATE INDEX idx_custom_field_value_tenant_entity
    ON custom_field_value (tenant_id, entity_type, entity_id);
CREATE INDEX idx_custom_field_value_tenant_field_def
    ON custom_field_value (tenant_id, field_def_id);

-- ----------------------------------------------------------------------------
-- 3. RLS: ENABLE + FORCE + deny-by-default policy + grants (V15/V17 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE custom_field_def ENABLE ROW LEVEL SECURITY;
ALTER TABLE custom_field_def FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_custom_field_def ON custom_field_def
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE custom_field_value ENABLE ROW LEVEL SECURITY;
ALTER TABLE custom_field_value FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_custom_field_value ON custom_field_value
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field_def TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field_value TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field_def TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field_value TO workzenhr_platform;
