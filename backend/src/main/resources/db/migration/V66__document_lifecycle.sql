-- =============================================================================
-- WorkZenHR -- V66: document lifecycle (issue #116)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V59 RLS conventions reused.
--
--   1. document_file.current_version: latest version number shown by the
--      register. Every upload (including the first) also lands in
--      document_version, so the chain is complete for old and new rows.
--   2. document_version: immutable per-upload snapshots (storage path, size,
--      mime, uploader, note) of one logical document. Re-uploading supersedes
--      the previous version without deleting it; any version stays
--      addressable/downloadable by id.
--   3. document_access_log.document_version_id: which version a download
--      touched (null = the document row / legacy rows).
--   4. document_signature_request + document_signature_signer: manual
--      e-sign envelope state (SENT -> SIGNED | DECLINED | VOIDED) with a
--      provider and envelope id. The provider adapter is a port; today the
--      manual provider only mints an envelope id and records state.
--   5. offer_letter.esign_envelope_id / esign_signed_document_id: the offer
--      record surfaces the same envelope state (documents owns the flow,
--      lifecycle shows it through OfferEsignPort).
-- =============================================================================

ALTER TABLE document_file ADD COLUMN IF NOT EXISTS current_version integer NOT NULL DEFAULT 1;

CREATE TABLE document_version (
    id             varchar(36)   NOT NULL,
    tenant_id      varchar(64)   NOT NULL,
    document_id    varchar(255)  NOT NULL,
    version_number integer       NOT NULL,
    name           varchar(255)  NOT NULL,
    storage_path   varchar(1024) NOT NULL,
    size_bytes     integer       NOT NULL,
    mime_type      varchar(255)  NOT NULL,
    uploaded_by    varchar(320)  NOT NULL,
    note           varchar(500),
    created_at     timestamp(6) with time zone NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_document_version_document_number UNIQUE (document_id, version_number),
    CONSTRAINT fk_document_version_document_tenant
        FOREIGN KEY (tenant_id, document_id) REFERENCES document_file (tenant_id, id)
);
CREATE INDEX idx_document_version_tenant_document
    ON document_version (tenant_id, document_id, version_number DESC);

-- Backfill version 1 for documents created before V66 so every row has a
-- chain. document_file is FORCE RLS, so the backfill runs per tenant with
-- app.tenant_id bound (the V2 policy convention), before document_version
-- itself gets RLS. The id is deterministic and fits varchar(36).
DO $$
DECLARE
    t record;
BEGIN
    FOR t IN SELECT DISTINCT tenant_id FROM document_file LOOP
        PERFORM set_config('app.tenant_id', t.tenant_id, true);
        INSERT INTO document_version (id, tenant_id, document_id, version_number, name,
                                       storage_path, size_bytes, mime_type, uploaded_by, note, created_at)
        SELECT 'legacy-' || substr(md5(d.id), 1, 29), d.tenant_id, d.id, 1, d.name,
               d.storage_path, d.size_bytes, d.mime_type, d.uploaded_by,
               'Backfilled from the register (V66)', d.created_at
        FROM document_file d
        WHERE d.tenant_id = t.tenant_id
          AND NOT EXISTS (
              SELECT 1 FROM document_version v WHERE v.document_id = d.id AND v.version_number = 1
          );
    END LOOP;
    PERFORM set_config('app.tenant_id', '', true);
END $$;

ALTER TABLE document_access_log
    ADD COLUMN IF NOT EXISTS document_version_id varchar(36);

CREATE TABLE document_signature_request (
    id                  varchar(36)  NOT NULL,
    tenant_id           varchar(64)  NOT NULL,
    subject_type        varchar(32)  NOT NULL,
    subject_id          varchar(255) NOT NULL,
    document_id         varchar(255),
    letter_request_id   varchar(36),
    offer_id            varchar(64),
    provider            varchar(64)  NOT NULL,
    envelope_id         varchar(255) NOT NULL,
    status              varchar(32)  NOT NULL,
    subject             varchar(255) NOT NULL,
    message             varchar(1000),
    created_by          varchar(320),
    sent_at             timestamp(6) with time zone,
    completed_at        timestamp(6) with time zone,
    signed_document_id  varchar(255),
    created_at          timestamp(6) with time zone NOT NULL,
    updated_at          timestamp(6) with time zone NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_document_signature_request_tenant_id UNIQUE (tenant_id, id)
);
CREATE INDEX idx_document_signature_request_tenant_subject
    ON document_signature_request (tenant_id, subject_type, subject_id);
CREATE INDEX idx_document_signature_request_tenant_status
    ON document_signature_request (tenant_id, status);
CREATE INDEX idx_document_signature_request_tenant_letter
    ON document_signature_request (tenant_id, letter_request_id);

CREATE TABLE document_signature_signer (
    id            varchar(36)  NOT NULL,
    tenant_id     varchar(64)  NOT NULL,
    request_id    varchar(36)  NOT NULL,
    signer_name   varchar(255) NOT NULL,
    signer_email  varchar(320) NOT NULL,
    signer_order  integer      NOT NULL,
    status        varchar(32)  NOT NULL,
    signed_at     timestamp(6) with time zone,
    created_at    timestamp(6) with time zone NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_document_signature_signer_request_tenant
        FOREIGN KEY (tenant_id, request_id) REFERENCES document_signature_request (tenant_id, id)
);
CREATE INDEX idx_document_signature_signer_tenant_request
    ON document_signature_signer (tenant_id, request_id, signer_order);

ALTER TABLE offer_letter ADD COLUMN IF NOT EXISTS esign_envelope_id varchar(255);
ALTER TABLE offer_letter ADD COLUMN IF NOT EXISTS esign_signed_document_id varchar(255);

ALTER TABLE document_version ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_version FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_document_version ON document_version
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE document_signature_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_signature_request FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_document_signature_request ON document_signature_request
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE document_signature_signer ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_signature_signer FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_document_signature_signer ON document_signature_signer
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON document_version TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_version TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_signature_request TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_signature_request TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_signature_signer TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_signature_signer TO workzenhr_platform;
