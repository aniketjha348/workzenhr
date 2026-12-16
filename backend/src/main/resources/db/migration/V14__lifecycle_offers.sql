-- =============================================================================
-- WorkZenHR -- V14: Lifecycle offers, preboarding, checklist hardening, exit flows
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V7/V12 RLS conventions reused
-- (ENABLE + FORCE RLS, deny-by-default policy keyed on app.tenant_id, CRUD
-- grants to workzenhr_app / workzenhr_platform, composite (tenant_id, id) FKs
-- between lifecycle-owned tables).
--
-- Zoho parity note (ZOHO_GAP_ANALYSIS_DEC2026 P3/P4/P5, MODULE_GAP_AUDIT
-- 3.3/3.4): candidate portal + offer management (2026), per-department/type
-- onboarding templates with versioning + dependencies + completion gate,
-- configurable per-exit-type flows. This migration adds the durable rows for
-- offers / preboarding / field reviews / exit-flow configs and snapshot
-- columns on hr_task / hr_task_template / exit_record. Cross-module
-- references (letter_template.id, employee.id) stay scalar ids (no FK), the
-- established module-boundary precedent (cf. LetterRequest.templateId).
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. offer_letter (offer entity; template snapshot frozen at create time)
-- ----------------------------------------------------------------------------
CREATE TABLE offer_letter (
    id                          varchar(64) NOT NULL,
    tenant_id                   varchar(64) NOT NULL,
    candidate_ref               varchar(255),
    employee_id                 varchar(64),
    candidate_name              varchar(255),
    candidate_email             varchar(255),
    job_title                   varchar(255),
    template_id                 varchar(255),
    template_snapshot           text,
    issued_letter_request_id    varchar(64),
    comp_summary                varchar(1000),
    comp_detail                 text,
    pay_schedule_type           varchar(16) NOT NULL DEFAULT 'MONTHLY'
        CHECK (pay_schedule_type IN ('ANNUAL', 'MONTHLY', 'DAILY', 'HOURLY')),
    pay_schedule_amount         numeric(14,2),
    currency                    varchar(8) NOT NULL DEFAULT 'INR',
    joining_date                varchar(16),
    status                      varchar(32) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'SENT', 'ACCEPTED', 'DECLINED', 'EXPIRED', 'WITHDRAWN')),
    esign_status                varchar(32) NOT NULL DEFAULT 'NOT_REQUESTED'
        CHECK (esign_status IN ('NOT_REQUESTED', 'PENDING', 'SENT', 'SIGNED', 'DECLINED', 'EXPIRED')),
    expires_at                  timestamptz,
    responded_at                timestamptz,
    responded_by                varchar(255),
    response_note               varchar(1000),
    response_token_hash         varchar(64),
    supersedes_id               varchar(64),
    created_by                  varchar(255),
    created_at                  timestamptz NOT NULL DEFAULT now(),
    updated_at                  timestamptz NOT NULL DEFAULT now(),
    deleted_at                  timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT uq_offer_letter_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_offer_letter_supersedes_tenant
        FOREIGN KEY (tenant_id, supersedes_id) REFERENCES offer_letter (tenant_id, id)
);
CREATE INDEX idx_offer_letter_tenant_status ON offer_letter (tenant_id, status);
CREATE INDEX idx_offer_letter_tenant_candidate ON offer_letter (tenant_id, candidate_ref);

-- ----------------------------------------------------------------------------
-- 2. preboarding_record (candidate-submitted personal/bank/tax capture)
-- ----------------------------------------------------------------------------
CREATE TABLE preboarding_record (
    id                          varchar(64) NOT NULL,
    tenant_id                   varchar(64) NOT NULL,
    candidate_ref               varchar(255),
    first_name                  varchar(255) NOT NULL,
    last_name                   varchar(255),
    email                       varchar(255),
    phone                       varchar(64),
    date_of_birth               varchar(16),
    gender                      varchar(32),
    address                     varchar(512),
    city                        varchar(128),
    state                       varchar(128),
    country                     varchar(128) NOT NULL DEFAULT 'India',
    pincode                     varchar(32),
    emergency_contact_name      varchar(255),
    emergency_contact_phone     varchar(64),
    department_id               varchar(255),
    designation_id              varchar(64),
    manager_id                  varchar(64),
    location_id                 varchar(64),
    employment_type             varchar(32) NOT NULL DEFAULT 'FULL_TIME',
    joining_date                varchar(16),
    salary_monthly              numeric(14,2),
    bank_name                   varchar(255),
    bank_account_number         varchar(64),
    ifsc_code                   varchar(32),
    bank_account_last4          varchar(16),
    pan                         varchar(32),
    pan_last4                   varchar(16),
    uan                         varchar(32),
    esi_number                  varchar(32),
    pf_number                   varchar(64),
    bgv_status                  varchar(32) NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (bgv_status IN ('NOT_STARTED', 'CONSENTED', 'IN_PROGRESS', 'CLEAR', 'FLAG')),
    invite_token_hash           varchar(64),
    invite_expires_at           timestamptz,
    status                      varchar(32) NOT NULL DEFAULT 'INVITED'
        CHECK (status IN ('INVITED', 'SUBMITTED', 'VERIFIED', 'CONVERTED', 'EXPIRED')),
    hr_partner                  varchar(255),
    linked_employee_id          varchar(64),
    submitted_at                timestamptz,
    verified_at                 timestamptz,
    verified_by                 varchar(255),
    converted_at                timestamptz,
    notes                       varchar(1000),
    created_at                  timestamptz NOT NULL DEFAULT now(),
    updated_at                  timestamptz NOT NULL DEFAULT now(),
    deleted_at                  timestamptz,
    PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_preboarding_record_tenant_id ON preboarding_record (tenant_id, id);
CREATE INDEX idx_preboarding_record_tenant_status ON preboarding_record (tenant_id, status);
CREATE UNIQUE INDEX uq_preboarding_record_invite_token_hash
    ON preboarding_record (invite_token_hash) WHERE invite_token_hash IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 3. preboarding_field_review (HR field-level correction requests)
-- ----------------------------------------------------------------------------
CREATE TABLE preboarding_field_review (
    id                  varchar(64) NOT NULL,
    tenant_id           varchar(64) NOT NULL,
    preboarding_id      varchar(64) NOT NULL,
    field_name          varchar(64) NOT NULL,
    comment             varchar(1000) NOT NULL,
    status              varchar(32) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'RESOLVED')),
    candidate_response  varchar(1000),
    resolution_note     varchar(1000),
    raised_by           varchar(255),
    raised_at           timestamptz,
    resolved_by         varchar(255),
    resolved_at         timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    deleted_at          timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT fk_preboarding_field_review_record_tenant
        FOREIGN KEY (tenant_id, preboarding_id) REFERENCES preboarding_record (tenant_id, id)
);
CREATE UNIQUE INDEX uq_preboarding_field_review_tenant_id ON preboarding_field_review (tenant_id, id);
CREATE INDEX idx_preboarding_field_review_tenant_record_status
    ON preboarding_field_review (tenant_id, preboarding_id, status);

-- ----------------------------------------------------------------------------
-- 4. exit_flow_config (per-exit-type configurable clearance flows)
-- ----------------------------------------------------------------------------
CREATE TABLE exit_flow_config (
    id              varchar(64) NOT NULL,
    tenant_id       varchar(64) NOT NULL,
    exit_type       varchar(32) NOT NULL
        CHECK (exit_type IN ('RESIGNATION', 'TERMINATION', 'DECEASED', 'RETIREMENT', 'CONTRACT_END')),
    name            varchar(255) NOT NULL,
    clearance_steps text NOT NULL,
    is_active       boolean NOT NULL DEFAULT true,
    created_by      varchar(255),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    deleted_at      timestamptz,
    PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_exit_flow_config_tenant_id ON exit_flow_config (tenant_id, id);
CREATE INDEX idx_exit_flow_config_tenant_type_active
    ON exit_flow_config (tenant_id, exit_type, is_active);

-- ----------------------------------------------------------------------------
-- 5. Checklist hardening: template versioning/scoping + task snapshot/gate cols
-- ----------------------------------------------------------------------------
ALTER TABLE hr_task_template ADD COLUMN version_no integer NOT NULL DEFAULT 1;
ALTER TABLE hr_task_template ADD COLUMN department_id varchar(64);
ALTER TABLE hr_task_template ADD COLUMN designation_id varchar(64);
ALTER TABLE hr_task_template ADD COLUMN location_id varchar(64);
ALTER TABLE hr_task_template ADD COLUMN employment_type varchar(32);
ALTER TABLE hr_task_template ADD COLUMN mandatory boolean NOT NULL DEFAULT false;
ALTER TABLE hr_task_template ADD COLUMN remind_before_days integer;
ALTER TABLE hr_task_template ADD COLUMN depends_on_template_id varchar(64);
ALTER TABLE hr_task_template ADD CONSTRAINT fk_hr_task_template_depends_on_tenant
    FOREIGN KEY (tenant_id, depends_on_template_id) REFERENCES hr_task_template (tenant_id, id);

ALTER TABLE hr_task ADD COLUMN depends_on_task_id varchar(64);
ALTER TABLE hr_task ADD COLUMN mandatory boolean NOT NULL DEFAULT false;
ALTER TABLE hr_task ADD COLUMN remind_before_days integer;
ALTER TABLE hr_task ADD COLUMN template_version_no integer;
ALTER TABLE hr_task ADD COLUMN completion_override_reason varchar(1000);
ALTER TABLE hr_task ADD COLUMN completion_override_by varchar(255);
CREATE UNIQUE INDEX IF NOT EXISTS uq_hr_task_tenant_id ON hr_task (tenant_id, id);
ALTER TABLE hr_task ADD CONSTRAINT fk_hr_task_depends_on_tenant
    FOREIGN KEY (tenant_id, depends_on_task_id) REFERENCES hr_task (tenant_id, id);

ALTER TABLE exit_record ADD COLUMN flow_id varchar(64);
ALTER TABLE exit_record ADD CONSTRAINT fk_exit_record_flow_tenant
    FOREIGN KEY (tenant_id, flow_id) REFERENCES exit_flow_config (tenant_id, id);

-- ----------------------------------------------------------------------------
-- 6. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V12 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE offer_letter ENABLE ROW LEVEL SECURITY;
ALTER TABLE offer_letter FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_offer_letter ON offer_letter
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE preboarding_record ENABLE ROW LEVEL SECURITY;
ALTER TABLE preboarding_record FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_preboarding_record ON preboarding_record
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE preboarding_field_review ENABLE ROW LEVEL SECURITY;
ALTER TABLE preboarding_field_review FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_preboarding_field_review ON preboarding_field_review
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE exit_flow_config ENABLE ROW LEVEL SECURITY;
ALTER TABLE exit_flow_config FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_exit_flow_config ON exit_flow_config
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON offer_letter TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON preboarding_record TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON preboarding_field_review TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON exit_flow_config TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON offer_letter TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON preboarding_record TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON preboarding_field_review TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON exit_flow_config TO workzenhr_platform;
