-- =============================================================================
-- WorkZenHR -- V15: employee org core (department hierarchy, grades, profile
-- sections, effective-dated history, rehire link) -- employees-owned
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V3/V7 conventions reused.
-- Closes the org-structure half of ZOHO_GAP_ANALYSIS_DEC2026 P1/P2 and
-- MODULE_GAP_AUDIT 3.1/3.2 (employees-owned slice):
--
--   1. department.parent_id  -- department hierarchy (null = root, backward
--                               compatible with every existing flat row).
--   2. employee_grade table  -- grades/bands (name unique per tenant, level,
--                               description) + designation.grade_id link.
--   3. Profile child sections -- employee_education / employee_experience /
--                               employee_skill / employee_certification /
--                               employee_dependant (nominee flag + pct).
--   4. employee_history      -- effective-dated field-change capture written
--                               by EmployeeServiceImpl.patchEmployee in the
--                               same transaction (department/designation/
--                               manager/location/employment-status changes).
--   5. employee.previous_employment_id -- rehire episode link (self FK); the
--                               prior EXITED record is never restored.
--
-- Column-length families (PostgreSQL composite FKs need EXACT type matches,
-- V2/V3 precedent):
--   * department / designation / office_location id+tenant_id are varchar(64)
--     (V1, never widened) -> department.parent_id and the whole grade family
--     use varchar(64) so (tenant_id, parent_id) / (tenant_id, grade_id) pair
--     exactly. Widening department.id would break the pre-existing
--     fk_employee_department_tenant / fk_designation_department_tenant pairs.
--   * employee id+tenant_id are varchar(255) since V3 -> previous_employment_id
--     and every profile/history child use varchar(255).
--
-- Circular department hierarchies are guarded in the service layer (self and
-- descendant parents rejected, mirroring the manager-cycle guard); the
-- CHECK constraints below are a database backstop for the self-parent case.
-- =============================================================================

-- ----------------------------------------------------------------------------
-- 1. Department hierarchy: department.parent_id (+ composite FK tenant style)
-- ----------------------------------------------------------------------------
ALTER TABLE department ADD COLUMN parent_id varchar(64);

ALTER TABLE department
    ADD CONSTRAINT fk_department_department_tenant
        FOREIGN KEY (tenant_id, parent_id) REFERENCES department (tenant_id, id);

ALTER TABLE department
    ADD CONSTRAINT ck_department_parent_not_self
        CHECK (parent_id IS NULL OR parent_id <> id);

CREATE INDEX idx_department_tenant_parent ON department (tenant_id, parent_id);

-- ----------------------------------------------------------------------------
-- 2a. employee_grade (tenant-owned; name unique per tenant like department)
-- ----------------------------------------------------------------------------
CREATE TABLE employee_grade (
    id          varchar(64)  NOT NULL,
    tenant_id   varchar(64)  NOT NULL,
    name        varchar(255) NOT NULL,
    level       integer,
    description varchar(512),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    deleted_at  timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT uk_employee_grade_tenant_name UNIQUE (tenant_id, name)
);
CREATE UNIQUE INDEX uq_employee_grade_tenant_id ON employee_grade (tenant_id, id);
CREATE INDEX idx_employee_grade_tenant_level ON employee_grade (tenant_id, level, name);

-- ----------------------------------------------------------------------------
-- 2b. designation.grade_id link (nullable; composite FK tenant style)
-- ----------------------------------------------------------------------------
ALTER TABLE designation ADD COLUMN grade_id varchar(64);

ALTER TABLE designation
    ADD CONSTRAINT fk_designation_employee_grade_tenant
        FOREIGN KEY (tenant_id, grade_id) REFERENCES employee_grade (tenant_id, id);

CREATE INDEX idx_designation_tenant_grade ON designation (tenant_id, grade_id);

-- ----------------------------------------------------------------------------
-- 3. Rehire episode link: employee.previous_employment_id (self composite FK)
-- ----------------------------------------------------------------------------
ALTER TABLE employee ADD COLUMN previous_employment_id varchar(255);

ALTER TABLE employee
    ADD CONSTRAINT fk_employee_previous_employment_tenant
        FOREIGN KEY (tenant_id, previous_employment_id) REFERENCES employee (tenant_id, id);

ALTER TABLE employee
    ADD CONSTRAINT ck_employee_previous_employment_not_self
        CHECK (previous_employment_id IS NULL OR previous_employment_id <> id);

CREATE INDEX idx_employee_tenant_previous_employment
    ON employee (tenant_id, previous_employment_id);

-- ----------------------------------------------------------------------------
-- 4. Profile child sections (tenant_id + employee_id composite FK each)
-- ----------------------------------------------------------------------------
CREATE TABLE employee_education (
    id             varchar(255) NOT NULL,
    tenant_id      varchar(255) NOT NULL,
    employee_id    varchar(255) NOT NULL,
    institution    varchar(255) NOT NULL,
    degree         varchar(255) NOT NULL,
    field_of_study varchar(255),
    start_date     varchar(32),
    end_date       varchar(32),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    deleted_at     timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT fk_employee_education_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_education_tenant_id ON employee_education (tenant_id, id);
CREATE INDEX idx_employee_education_tenant_employee
    ON employee_education (tenant_id, employee_id);

CREATE TABLE employee_experience (
    id          varchar(255) NOT NULL,
    tenant_id   varchar(255) NOT NULL,
    employee_id varchar(255) NOT NULL,
    employer    varchar(255) NOT NULL,
    job_title   varchar(255) NOT NULL,
    start_date  varchar(32),
    end_date    varchar(32),
    description varchar(512),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    deleted_at  timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT fk_employee_experience_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_experience_tenant_id ON employee_experience (tenant_id, id);
CREATE INDEX idx_employee_experience_tenant_employee
    ON employee_experience (tenant_id, employee_id);

CREATE TABLE employee_skill (
    id          varchar(255) NOT NULL,
    tenant_id   varchar(255) NOT NULL,
    employee_id varchar(255) NOT NULL,
    skill_name  varchar(128) NOT NULL,
    proficiency varchar(32),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    deleted_at  timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT fk_employee_skill_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_skill_tenant_id ON employee_skill (tenant_id, id);
CREATE INDEX idx_employee_skill_tenant_employee
    ON employee_skill (tenant_id, employee_id);

CREATE TABLE employee_certification (
    id             varchar(255) NOT NULL,
    tenant_id      varchar(255) NOT NULL,
    employee_id    varchar(255) NOT NULL,
    name           varchar(255) NOT NULL,
    issuer         varchar(255),
    issued_date    varchar(32),
    expiry_date    varchar(32),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    deleted_at     timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT fk_employee_certification_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_certification_tenant_id ON employee_certification (tenant_id, id);
CREATE INDEX idx_employee_certification_tenant_employee
    ON employee_certification (tenant_id, employee_id);

CREATE TABLE employee_dependant (
    id            varchar(255) NOT NULL,
    tenant_id     varchar(255) NOT NULL,
    employee_id   varchar(255) NOT NULL,
    name          varchar(255) NOT NULL,
    relation      varchar(64),
    date_of_birth varchar(32),
    is_nominee    boolean      NOT NULL DEFAULT false,
    nominee_pct   integer,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    PRIMARY KEY (id),
    CONSTRAINT fk_employee_dependant_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT ck_employee_dependant_nominee_pct
        CHECK (nominee_pct IS NULL OR (nominee_pct >= 0 AND nominee_pct <= 100))
);
CREATE UNIQUE INDEX uq_employee_dependant_tenant_id ON employee_dependant (tenant_id, id);
CREATE INDEX idx_employee_dependant_tenant_employee
    ON employee_dependant (tenant_id, employee_id);

-- ----------------------------------------------------------------------------
-- 5. Effective-dated change history (capture only; no as-of reporting yet)
-- ----------------------------------------------------------------------------
CREATE TABLE employee_history (
    id             varchar(255) NOT NULL,
    tenant_id      varchar(255) NOT NULL,
    employee_id    varchar(255) NOT NULL,
    field_name     varchar(64)  NOT NULL,
    old_value      varchar(512),
    new_value      varchar(512),
    effective_from date         NOT NULL,
    changed_by     varchar(255),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_employee_history_employee_tenant
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_employee_history_tenant_id ON employee_history (tenant_id, id);
CREATE INDEX idx_employee_history_tenant_employee_created
    ON employee_history (tenant_id, employee_id, created_at DESC);

-- ----------------------------------------------------------------------------
-- 6. RLS: ENABLE + FORCE + deny-by-default policy + grants (V2/V7 pattern)
-- ----------------------------------------------------------------------------
ALTER TABLE employee_grade ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_grade FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_grade ON employee_grade
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_education ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_education FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_education ON employee_education
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_experience ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_experience FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_experience ON employee_experience
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_skill ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_skill FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_skill ON employee_skill
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_certification ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_certification FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_certification ON employee_certification
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_dependant ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_dependant FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_dependant ON employee_dependant
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

ALTER TABLE employee_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_history FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_employee_history ON employee_history
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON employee_grade TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_education TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_experience TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_skill TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_certification TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_dependant TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_history TO workzenhr_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON employee_grade TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_education TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_experience TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_skill TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_certification TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_dependant TO workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON employee_history TO workzenhr_platform;
