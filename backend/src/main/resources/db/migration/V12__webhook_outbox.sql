-- =============================================================================
-- WorkZenHR -- V12: Webhook outbox (Wave BI foundation slice, notifications-owned)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V7 RLS conventions reused.
-- 2 tenant tables (ENABLE + FORCE RLS, deny-by-default policy keyed on
-- app.tenant_id, CRUD grants to workzenhr_app / workzenhr_platform, composite
-- (tenant_id, subscription_id) FK).
--
-- Zoho parity note (ZOHO_GAP_ANALYSIS_DEC2026 X1/Y16): Zoho People ships
-- workflow-fired webhooks even on the Free plan, with delivery success/failure
-- logs and redo; Payroll Premium adds webhook rules. This migration is the
-- durable outbox half of that: events are enqueued as PENDING delivery rows in
-- the producer's transaction scope and attempted later by a worker
-- (modules/notifications webhook WorkerJobPort handler), so a producer never
-- depends on the receiver being up.
--
-- Secret handling (deliberate deviation from the biometric connector pattern):
-- connector tokens are bearer credentials the SERVER verifies, so only their
-- SHA-256 hash is persisted (V7 api_token_hash, plaintext shown once). A
-- webhook signing secret is the opposite shape: the server must produce
-- HMAC-SHA256 signatures with it and the receiver verifies with the same shared
-- secret, so the secret must be stored in recoverable form server-side.
-- signing_secret therefore holds the shared secret itself -- never returned by
-- any API after the one-time create response, protected by RLS + app-role-only
-- grants. If the database is dumped, secrets must be treated as compromised
-- and rotated (regenerate per subscription). Envelope encryption with a
-- KMS/env-managed key is the documented hardening follow-up; no such convention
-- exists in-tree yet, and inventing one here would be unreviewed crypto.
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. webhook_subscription (tenant-owned; secret server-side only)
-- ----------------------------------------------------------------------------
CREATE TABLE webhook_subscription (
    id             varchar(255)  NOT NULL,
    tenant_id      varchar(255)  NOT NULL,
    name           varchar(128),
    event_type     varchar(128)  NOT NULL,
    target_url     varchar(1024) NOT NULL,
    signing_secret varchar(255)  NOT NULL,
    is_active      boolean       NOT NULL DEFAULT true,
    created_by     varchar(255)  NOT NULL,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_webhook_subscription_tenant_id ON webhook_subscription (tenant_id, id);
CREATE INDEX idx_webhook_subscription_tenant_event_active
    ON webhook_subscription (tenant_id, event_type, is_active);

-- ----------------------------------------------------------------------------
-- 2. webhook_delivery (outbox rows; bounded-attempt delivery state machine)
-- ----------------------------------------------------------------------------
CREATE TABLE webhook_delivery (
    id                  varchar(255)  NOT NULL,
    tenant_id           varchar(255)  NOT NULL,
    subscription_id     varchar(255)  NOT NULL,
    event_type          varchar(128)  NOT NULL,
    payload             text          NOT NULL,
    status              varchar(16)   NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    attempt_count       integer       NOT NULL DEFAULT 0,
    last_error          text,
    last_response_status integer,
    last_attempt_at     timestamptz,
    next_attempt_at     timestamptz,
    delivered_at        timestamptz,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_webhook_delivery_subscription_tenant
        FOREIGN KEY (tenant_id, subscription_id) REFERENCES webhook_subscription (tenant_id, id)
);
CREATE INDEX idx_webhook_delivery_tenant_status_next
    ON webhook_delivery (tenant_id, status, next_attempt_at);
CREATE INDEX idx_webhook_delivery_tenant_subscription_created
    ON webhook_delivery (tenant_id, subscription_id, created_at DESC);

-- ----------------------------------------------------------------------------
-- 3. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V7 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE webhook_subscription ENABLE ROW LEVEL SECURITY;
ALTER TABLE webhook_subscription FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_webhook_subscription ON webhook_subscription
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE webhook_delivery ENABLE ROW LEVEL SECURITY;
ALTER TABLE webhook_delivery FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_webhook_delivery ON webhook_delivery
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON webhook_subscription TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON webhook_delivery TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON webhook_subscription TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON webhook_delivery TO workzenhr_platform;
