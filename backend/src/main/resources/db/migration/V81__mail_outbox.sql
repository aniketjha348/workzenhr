-- =============================================================================
-- WorkZenHR -- V81: persistent mail outbox
-- =============================================================================
-- Additive only. Failed non-credential mail sends are queued here by the
-- foundation OutboxMailPort and retried by the mail-outbox worker with
-- exponential backoff. Credential mail (email verification / password reset)
-- is deliberately never queued: its callers need the synchronous transport
-- result to set delivery-aware flags.
--
-- tenant_id is nullable (platform-wide mail has no tenant). RLS follows the
-- V2/V52 convention; the worker runs without a tenant session exactly like
-- the other tenant fan-out jobs and is subject to the same deployment role.
-- =============================================================================

CREATE TABLE mail_outbox (
    id              varchar(255) NOT NULL,
    tenant_id       varchar(255),
    to_address      varchar(320) NOT NULL,
    subject         varchar(500) NOT NULL,
    html_body       text,
    text_body       text,
    category        varchar(64),
    status          varchar(32)  NOT NULL DEFAULT 'PENDING',
    attempts        integer      NOT NULL DEFAULT 0,
    next_attempt_at timestamp(6) NOT NULL DEFAULT now(),
    last_error      varchar(1000),
    created_at      timestamp(6) NOT NULL DEFAULT now(),
    updated_at      timestamp(6) NOT NULL DEFAULT now(),
    sent_at         timestamp(6),
    PRIMARY KEY (id),
    CONSTRAINT mail_outbox_status_check CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT mail_outbox_body_check CHECK (html_body IS NOT NULL OR text_body IS NOT NULL)
);

CREATE INDEX idx_mail_outbox_due ON mail_outbox (status, next_attempt_at);

ALTER TABLE mail_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE mail_outbox FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_mail_outbox ON mail_outbox
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON mail_outbox TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON mail_outbox TO workzenhr_platform;
