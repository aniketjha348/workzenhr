-- =============================================================================
-- WorkZenHR -- V7: Universal Biometric Integration (Wave BF)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2 RLS conventions reused.
-- 7 tenant tables (ENABLE + FORCE RLS, deny-by-default policy keyed on
-- app.tenant_id, CRUD grants to workzenhr_app / workzenhr_platform, composite
-- (tenant_id, parent) FKs) + 1 global vendor catalogue table (non-sensitive
-- public vendor data: ENABLE RLS with a read-all SELECT policy, SELECT grant
-- to workzenhr_app, CRUD to workzenhr_platform).
--
-- Security invariants enforced HERE (prompt sec.5/10):
--   * tenant_id on every tenant-owned row; composite FKs make cross-tenant
--     device/connector/employee references impossible at the database itself.
--   * connector API tokens exist ONLY as api_token_hash (SHA-256 hex);
--     the plaintext is shown once at mint/rotate and never persisted.
--   * NO fingerprint/face templates anywhere in this schema -- punch logs only.
--   * idempotent ingestion backstops: partial unique on the vendor event id
--     and a unique on the computed payload hash (per tenant+device).
--   * current-mapping partial unique: at most one open mapping row per
--     (tenant, device, device_employee_code); history rows carry valid_to.
--
-- Hardware honesty: catalogue rows seed verification_status = 'PENDING' for
-- every physical vendor/model (no lab-verified unit in this environment).
-- The generic-push row is SIMULATOR_VERIFIED (platform contract proven with
-- the in-repo simulator) -- never presented as hardware compatibility.
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. Global vendor catalogue (no tenant_id)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_device_models (
    id                  varchar(255) NOT NULL,
    vendor              varchar(64)  NOT NULL,
    model               varchar(128) NOT NULL,
    protocol            varchar(32)  NOT NULL,
    supported_methods   varchar(255),
    firmware_support    varchar(255),
    verification_status varchar(32)  NOT NULL,
    notes               text,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT uq_biometric_device_models_vendor_model_protocol
        UNIQUE (vendor, model, protocol)
);

ALTER TABLE biometric_device_models ENABLE ROW LEVEL SECURITY;
CREATE POLICY biometric_catalogue_read_all ON biometric_device_models
    FOR SELECT USING (true);
GRANT SELECT ON biometric_device_models TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_device_models TO workzenhr_platform;

INSERT INTO biometric_device_models
    (id, vendor, model, protocol, supported_methods, firmware_support, verification_status, notes)
VALUES
    ('bio-model-zkteco-adms', 'ZKTeco', 'iClock/K-series (verify exact model at lab time)', 'ADMS_PUSH',
     'FINGERPRINT,FACE,CARD,PIN', 'model+firmware specific -- unverified', 'PENDING',
     'ADMS device push / ZKBioTime. Requires a physical unit + firmware capture before any adapter ships.'),
    ('bio-model-essl-adms', 'eSSL', 'eSSL OEM terminals (verify exact model at lab time)', 'ADMS_PUSH',
     'FINGERPRINT,FACE,CARD,PIN', 'OEM firmware differs from ZKTeco -- unverified', 'PENDING',
     'eSSL-branded ZKTeco OEM hardware; treated as separate rows from ZKTeco.'),
    ('bio-model-matrix-http', 'Matrix', 'COSEC series (verify exact model at lab time)', 'HTTP_API',
     'FINGERPRINT,FACE,CARD', 'series/firmware specific -- unverified', 'PENDING',
     'HTTP API surface varies by series; payloads must be captured from a lab unit first.'),
    ('bio-model-mantra-http', 'Mantra', 'attendance terminals (verify exact model at lab time)', 'HTTP_API',
     'FINGERPRINT,CARD', 'model specific -- unverified', 'PENDING',
     'Attendance-terminal support per model must be confirmed; scanner SDK origin is not evidence.'),
    ('bio-model-realtime-push', 'Realtime', 'biometric terminals (verify exact model at lab time)', 'GENERIC_PUSH',
     'FINGERPRINT,CARD', 'OEM board specific -- unverified', 'PENDING',
     'Several unrelated OEM boards ship under this brand; per-model verification mandatory.'),
    ('bio-model-hikvision-isapi', 'Hikvision', 'DS-K1T series (verify exact model+firmware at lab time)', 'HTTP_API',
     'FACE,CARD,PIN', 'firmware generation specific -- unverified', 'PENDING',
     'ISAPI endpoints differ by firmware generation; digest auth + connector-on-LAN only.'),
    ('bio-model-generic-push', 'Generic', 'HTTPS JSON push connector', 'GENERIC_PUSH',
     'FINGERPRINT,FACE,CARD,PIN', 'n/a (software contract)', 'SIMULATOR_VERIFIED',
     'Workzen generic push contract (/api/v1/device/connectors/{id}/events). Proven end-to-end with the in-repo simulator; this is platform-contract evidence, NOT hardware compatibility.')
ON CONFLICT (vendor, model, protocol) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 2. biometric_connectors (tenant-owned; token hash only)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_connectors (
    id                   varchar(255) NOT NULL,
    tenant_id            varchar(255) NOT NULL,
    name                 varchar(128) NOT NULL,
    version              varchar(32),
    status               varchar(16)  NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'REVOKED')),
    api_token_hash       varchar(255),
    token_rotated_at     timestamptz,
    last_seen_at         timestamptz,
    poll_interval_seconds integer       NOT NULL DEFAULT 60,
    created_at           timestamptz  NOT NULL DEFAULT now(),
    updated_at           timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_biometric_connectors_tenant_id ON biometric_connectors (tenant_id, id);
CREATE UNIQUE INDEX uq_biometric_connectors_token_hash
    ON biometric_connectors (api_token_hash) WHERE api_token_hash IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 3. biometric_devices (tenant-owned; serial unique per tenant)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_devices (
    id                         varchar(255) NOT NULL,
    tenant_id                  varchar(255) NOT NULL,
    model_id                   varchar(255) NOT NULL,
    connector_id               varchar(255),
    serial_number              varchar(128) NOT NULL,
    label                      varchar(128),
    location_label             varchar(128),
    ip_address                 varchar(45),
    port                       integer,
    status                     varchar(16)  NOT NULL DEFAULT 'REGISTERED'
        CHECK (status IN ('REGISTERED', 'CONNECTED', 'DISCONNECTED', 'DISABLED', 'ERROR')),
    punch_policy               varchar(32)  NOT NULL DEFAULT 'FIRST_IN_THEN_OUT'
        CHECK (punch_policy IN ('EXPLICIT_ONLY', 'FIRST_IN_THEN_OUT', 'ALTERNATING')),
    auto_map_by_employee_code  boolean      NOT NULL DEFAULT false,
    capabilities               text,
    last_seen_at               timestamptz,
    last_sync_at               timestamptz,
    created_at                 timestamptz  NOT NULL DEFAULT now(),
    updated_at                 timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_biometric_devices_model
        FOREIGN KEY (model_id) REFERENCES biometric_device_models (id)
);
CREATE UNIQUE INDEX uq_biometric_devices_tenant_id ON biometric_devices (tenant_id, id);
CREATE UNIQUE INDEX uq_biometric_devices_tenant_serial
    ON biometric_devices (tenant_id, serial_number);
CREATE INDEX idx_biometric_devices_tenant_status ON biometric_devices (tenant_id, status);
ALTER TABLE biometric_devices ADD CONSTRAINT fk_biometric_devices_connector_tenant
    FOREIGN KEY (tenant_id, connector_id) REFERENCES biometric_connectors (tenant_id, id);

-- ----------------------------------------------------------------------------
-- 4. biometric_connector_devices (link; both parents composite-scoped)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_connector_devices (
    id           varchar(255) NOT NULL,
    tenant_id    varchar(255) NOT NULL,
    connector_id varchar(255) NOT NULL,
    device_id    varchar(255) NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT uq_biometric_connector_devices_tenant_connector_device
        UNIQUE (tenant_id, connector_id, device_id),
    CONSTRAINT fk_biometric_connector_devices_connector_tenant
        FOREIGN KEY (tenant_id, connector_id) REFERENCES biometric_connectors (tenant_id, id),
    CONSTRAINT fk_biometric_connector_devices_device_tenant
        FOREIGN KEY (tenant_id, device_id) REFERENCES biometric_devices (tenant_id, id)
);

-- ----------------------------------------------------------------------------
-- 5. biometric_employee_mappings (device code -> Workzen employee; history)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_employee_mappings (
    id                    varchar(255) NOT NULL,
    tenant_id             varchar(255) NOT NULL,
    device_id             varchar(255) NOT NULL,
    device_employee_code  varchar(64)  NOT NULL,
    employee_id           varchar(255) NOT NULL,
    source                varchar(16)  NOT NULL DEFAULT 'MANUAL'
        CHECK (source IN ('MANUAL', 'CSV', 'AUTO_CODE')),
    valid_from            timestamptz  NOT NULL DEFAULT now(),
    valid_to              timestamptz,
    note                  varchar(255),
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_biometric_employee_mappings_device_tenant
        FOREIGN KEY (tenant_id, device_id) REFERENCES biometric_devices (tenant_id, id),
    CONSTRAINT fk_biometric_employee_mappings_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_biometric_mappings_current
    ON biometric_employee_mappings (tenant_id, device_id, device_employee_code)
    WHERE valid_to IS NULL;
CREATE INDEX idx_biometric_mappings_tenant_code
    ON biometric_employee_mappings (tenant_id, device_employee_code);

-- ----------------------------------------------------------------------------
-- 6. biometric_raw_events (immutable vendor payloads; dedup backstops)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_raw_events (
    id                    varchar(255) NOT NULL,
    tenant_id             varchar(255) NOT NULL,
    device_id             varchar(255) NOT NULL,
    connector_id          varchar(255),
    external_event_id     varchar(128),
    device_employee_code  varchar(64)  NOT NULL,
    occurred_at           timestamptz  NOT NULL,
    received_at           timestamptz  NOT NULL DEFAULT now(),
    verification_method   varchar(16)  NOT NULL DEFAULT 'UNKNOWN',
    raw_payload           text,
    payload_hash          varchar(64)  NOT NULL,
    normalized_event_id   varchar(255),
    PRIMARY KEY (id),
    CONSTRAINT fk_biometric_raw_events_device_tenant
        FOREIGN KEY (tenant_id, device_id) REFERENCES biometric_devices (tenant_id, id),
    CONSTRAINT fk_biometric_raw_events_connector_tenant
        FOREIGN KEY (tenant_id, connector_id) REFERENCES biometric_connectors (tenant_id, id)
);
CREATE UNIQUE INDEX uq_biometric_raw_events_external
    ON biometric_raw_events (tenant_id, device_id, external_event_id)
    WHERE external_event_id IS NOT NULL;
CREATE UNIQUE INDEX uq_biometric_raw_events_payload_hash
    ON biometric_raw_events (tenant_id, device_id, payload_hash);
CREATE INDEX idx_biometric_raw_events_tenant_received
    ON biometric_raw_events (tenant_id, received_at DESC);
CREATE UNIQUE INDEX uq_biometric_raw_events_tenant_id
    ON biometric_raw_events (tenant_id, id);

-- ----------------------------------------------------------------------------
-- 7. biometric_attendance_events (normalized rows; audit trail of application)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_attendance_events (
    id                    varchar(255) NOT NULL,
    tenant_id             varchar(255) NOT NULL,
    raw_event_id          varchar(255) NOT NULL,
    device_id             varchar(255) NOT NULL,
    employee_id           varchar(255),
    device_employee_code  varchar(64)  NOT NULL,
    occurred_at           timestamptz  NOT NULL,
    event_type            varchar(16)  NOT NULL DEFAULT 'UNKNOWN'
        CHECK (event_type IN ('CHECK_IN', 'CHECK_OUT', 'UNKNOWN')),
    verification_method   varchar(16)  NOT NULL DEFAULT 'UNKNOWN',
    status                varchar(16)  NOT NULL
        CHECK (status IN ('APPLIED', 'DUPLICATE', 'UNMAPPED', 'FAILED', 'CONFLICT')),
    reject_reason         varchar(255),
    attendance_record_id  varchar(255),
    interpreter_version   integer      NOT NULL DEFAULT 1,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_biometric_attendance_events_raw_tenant
        FOREIGN KEY (tenant_id, raw_event_id) REFERENCES biometric_raw_events (tenant_id, id),
    CONSTRAINT fk_biometric_attendance_events_device_tenant
        FOREIGN KEY (tenant_id, device_id) REFERENCES biometric_devices (tenant_id, id),
    CONSTRAINT fk_biometric_attendance_events_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT fk_biometric_attendance_events_record_tenant
        FOREIGN KEY (tenant_id, attendance_record_id) REFERENCES attendance_record (tenant_id, id)
);
CREATE UNIQUE INDEX uq_biometric_raw_events_normalized
    ON biometric_raw_events (normalized_event_id) WHERE normalized_event_id IS NOT NULL;
CREATE INDEX idx_biometric_attendance_events_tenant_status
    ON biometric_attendance_events (tenant_id, status, occurred_at DESC);
CREATE INDEX idx_biometric_attendance_events_tenant_device
    ON biometric_attendance_events (tenant_id, device_id, occurred_at DESC);

-- ----------------------------------------------------------------------------
-- 8. biometric_sync_checkpoints (one row per connector+device pair)
-- ----------------------------------------------------------------------------
CREATE TABLE biometric_sync_checkpoints (
    id               varchar(255) NOT NULL,
    tenant_id        varchar(255) NOT NULL,
    connector_id     varchar(255) NOT NULL,
    device_id        varchar(255) NOT NULL,
    last_event_at    timestamptz,
    events_received  bigint       NOT NULL DEFAULT 0,
    events_applied   bigint       NOT NULL DEFAULT 0,
    last_error       text,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT uq_biometric_sync_checkpoints_pair
        UNIQUE (tenant_id, connector_id, device_id),
    CONSTRAINT fk_biometric_sync_checkpoints_connector_tenant
        FOREIGN KEY (tenant_id, connector_id) REFERENCES biometric_connectors (tenant_id, id),
    CONSTRAINT fk_biometric_sync_checkpoints_device_tenant
        FOREIGN KEY (tenant_id, device_id) REFERENCES biometric_devices (tenant_id, id)
);

-- ----------------------------------------------------------------------------
-- 9. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE biometric_connectors ENABLE ROW LEVEL SECURITY;
ALTER TABLE biometric_connectors FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_biometric_connectors ON biometric_connectors
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE biometric_devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE biometric_devices FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_biometric_devices ON biometric_devices
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE biometric_connector_devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE biometric_connector_devices FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_biometric_connector_devices ON biometric_connector_devices
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE biometric_employee_mappings ENABLE ROW LEVEL SECURITY;
ALTER TABLE biometric_employee_mappings FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_biometric_employee_mappings ON biometric_employee_mappings
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE biometric_raw_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE biometric_raw_events FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_biometric_raw_events ON biometric_raw_events
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE biometric_attendance_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE biometric_attendance_events FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_biometric_attendance_events ON biometric_attendance_events
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE biometric_sync_checkpoints ENABLE ROW LEVEL SECURITY;
ALTER TABLE biometric_sync_checkpoints FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_biometric_sync_checkpoints ON biometric_sync_checkpoints
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_connectors TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_devices TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_connector_devices TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_employee_mappings TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_raw_events TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_attendance_events TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_sync_checkpoints TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_connectors TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_devices TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_connector_devices TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_employee_mappings TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_raw_events TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_attendance_events TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON biometric_sync_checkpoints TO workzenhr_platform;
