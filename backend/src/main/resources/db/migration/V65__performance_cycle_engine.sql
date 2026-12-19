-- =============================================================================
-- WorkZenHR -- V65: performance cycle engine (issue #113)
-- =============================================================================
-- Additive only; V1__baseline.sql stays frozen, V2/V15 RLS conventions reused.
--
--   1. performance_appraisal_template -- configurable question sets, a rating
--      scale and per-question weights (admin builder). Questions live as a
--      JSON array: [{key,label,type(RATING|TEXT),weight,maxScore}].
--   2. performance_review_cycle -- one appraisal cycle: period, template,
--      current stage (SELF -> MANAGER -> CALIBRATION -> SHARE -> ACKNOWLEDGE ->
--      CLOSED) and per-stage due dates.
--   3. performance_cycle_participant -- one employee (and their manager
--      reviewer) inside a cycle, with the stage-locked rating trail:
--      self -> manager -> calibrated -> final, plus share/acknowledge stamps.
--      final_rating is only exposed to the employee after shared_at is set
--      (acceptance criterion 3).
--   4. performance_feedback_360 -- multi-rater requests (peer/reportee/...)
--      with an anonymity flag and the submitted response. Aggregation is
--      served only above a response threshold (acceptance criterion 2).
--   5. performance_pip_plan -- performance improvement plans: objectives,
--      check-in schedule and outcome state.
--   6. goal -- alignment columns: parent_goal_id (company -> department ->
--      individual cascade), weight and alignment_level.
--
-- Every new table is tenant-scoped with ENABLE/FORCE RLS + CRUD grants to
-- workzenhr_app / workzenhr_platform (V2/V15 pattern).
-- =============================================================================

-- ---------------------------------------------------------------------------
-- 1. Appraisal templates
-- ---------------------------------------------------------------------------
CREATE TABLE performance_appraisal_template (
    id                varchar(255) NOT NULL,
    tenant_id         varchar(255) NOT NULL,
    name              varchar(120) NOT NULL,
    description       varchar(1000),
    questions_json    TEXT         NOT NULL,
    rating_scale_max  integer      NOT NULL DEFAULT 5,
    status            varchar(32)  NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at        timestamp(6) with time zone NOT NULL DEFAULT now(),
    updated_at        timestamp(6) with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT performance_appraisal_template_scale_check
        CHECK (rating_scale_max BETWEEN 1 AND 10)
);
CREATE UNIQUE INDEX uq_performance_appraisal_template_tenant_id
    ON performance_appraisal_template (tenant_id, id);
CREATE INDEX idx_performance_appraisal_template_tenant_status
    ON performance_appraisal_template (tenant_id, status);

ALTER TABLE performance_appraisal_template ENABLE ROW LEVEL SECURITY;
ALTER TABLE performance_appraisal_template FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_performance_appraisal_template ON performance_appraisal_template
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON performance_appraisal_template TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON performance_appraisal_template TO workzenhr_platform;

-- ---------------------------------------------------------------------------
-- 2. Review cycles
-- ---------------------------------------------------------------------------
CREATE TABLE performance_review_cycle (
    id                    varchar(255) NOT NULL,
    tenant_id             varchar(255) NOT NULL,
    name                  varchar(160) NOT NULL,
    template_id           varchar(255) NOT NULL,
    period_start          varchar(10)  NOT NULL,
    period_end            varchar(10)  NOT NULL,
    stage                 varchar(32)  NOT NULL DEFAULT 'SELF'
        CHECK (stage IN ('SELF', 'MANAGER', 'CALIBRATION', 'SHARE', 'ACKNOWLEDGE', 'CLOSED')),
    status                varchar(32)  NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('DRAFT', 'ACTIVE', 'COMPLETED')),
    self_due_date         varchar(10),
    manager_due_date      varchar(10),
    calibration_due_date  varchar(10),
    share_due_date        varchar(10),
    acknowledge_due_date  varchar(10),
    created_by_email      varchar(255),
    created_at            timestamp(6) with time zone NOT NULL DEFAULT now(),
    updated_at            timestamp(6) with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_performance_review_cycle_template
        FOREIGN KEY (tenant_id, template_id)
        REFERENCES performance_appraisal_template (tenant_id, id)
);
CREATE UNIQUE INDEX uq_performance_review_cycle_tenant_id
    ON performance_review_cycle (tenant_id, id);
CREATE INDEX idx_performance_review_cycle_tenant_status
    ON performance_review_cycle (tenant_id, status);

ALTER TABLE performance_review_cycle ENABLE ROW LEVEL SECURITY;
ALTER TABLE performance_review_cycle FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_performance_review_cycle ON performance_review_cycle
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON performance_review_cycle TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON performance_review_cycle TO workzenhr_platform;

-- ---------------------------------------------------------------------------
-- 3. Cycle participants (stage-locked rating trail)
-- ---------------------------------------------------------------------------
CREATE TABLE performance_cycle_participant (
    id                  varchar(255) NOT NULL,
    tenant_id           varchar(255) NOT NULL,
    cycle_id            varchar(255) NOT NULL,
    employee_id         varchar(255) NOT NULL,
    reviewer_id         varchar(255),
    stage               varchar(32)  NOT NULL DEFAULT 'SELF'
        CHECK (stage IN ('SELF', 'MANAGER', 'CALIBRATION', 'SHARE', 'ACKNOWLEDGE', 'DONE')),
    potential_rating    integer      CHECK (potential_rating BETWEEN 1 AND 3),
    self_rating         float(53) CHECK (self_rating BETWEEN 1 AND 5),
    self_comment        TEXT,
    manager_rating      float(53) CHECK (manager_rating BETWEEN 1 AND 5),
    manager_comment     TEXT,
    calibrated_rating   float(53) CHECK (calibrated_rating BETWEEN 1 AND 5),
    final_rating        float(53) CHECK (final_rating BETWEEN 1 AND 5),
    shared_at           timestamp(6) with time zone,
    acknowledged_at     timestamp(6) with time zone,
    created_at          timestamp(6) with time zone NOT NULL DEFAULT now(),
    updated_at          timestamp(6) with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_performance_cycle_participant_cycle
        FOREIGN KEY (tenant_id, cycle_id)
        REFERENCES performance_review_cycle (tenant_id, id),
    CONSTRAINT fk_performance_cycle_participant_employee
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT fk_performance_cycle_participant_reviewer
        FOREIGN KEY (tenant_id, reviewer_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_performance_cycle_participant_tenant_id
    ON performance_cycle_participant (tenant_id, id);
CREATE UNIQUE INDEX uq_performance_cycle_participant_cycle_employee
    ON performance_cycle_participant (tenant_id, cycle_id, employee_id);
CREATE INDEX idx_performance_cycle_participant_tenant_employee
    ON performance_cycle_participant (tenant_id, employee_id);
CREATE INDEX idx_performance_cycle_participant_tenant_reviewer
    ON performance_cycle_participant (tenant_id, reviewer_id);

ALTER TABLE performance_cycle_participant ENABLE ROW LEVEL SECURITY;
ALTER TABLE performance_cycle_participant FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_performance_cycle_participant ON performance_cycle_participant
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON performance_cycle_participant TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON performance_cycle_participant TO workzenhr_platform;

-- ---------------------------------------------------------------------------
-- 4. 360 feedback (request + response, anonymity flag)
-- ---------------------------------------------------------------------------
CREATE TABLE performance_feedback_360 (
    id                    varchar(255) NOT NULL,
    tenant_id             varchar(255) NOT NULL,
    cycle_id              varchar(255) NOT NULL,
    participant_id        varchar(255) NOT NULL,
    reviewee_employee_id  varchar(255) NOT NULL,
    rater_employee_id     varchar(255) NOT NULL,
    relation              varchar(32)  NOT NULL
        CHECK (relation IN ('SELF', 'PEER', 'REPORTEE', 'MANAGER')),
    anonymous             boolean      NOT NULL DEFAULT true,
    status                varchar(32)  NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SUBMITTED', 'DECLINED')),
    ratings_json          TEXT,
    comment               TEXT,
    submitted_at          timestamp(6) with time zone,
    created_at            timestamp(6) with time zone NOT NULL DEFAULT now(),
    updated_at            timestamp(6) with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_performance_feedback_360_participant
        FOREIGN KEY (tenant_id, participant_id)
        REFERENCES performance_cycle_participant (tenant_id, id),
    CONSTRAINT fk_performance_feedback_360_rater
        FOREIGN KEY (tenant_id, rater_employee_id) REFERENCES employee (tenant_id, id)
);
CREATE UNIQUE INDEX uq_performance_feedback_360_participant_rater
    ON performance_feedback_360 (tenant_id, participant_id, rater_employee_id);
CREATE INDEX idx_performance_feedback_360_tenant_rater_status
    ON performance_feedback_360 (tenant_id, rater_employee_id, status);
CREATE INDEX idx_performance_feedback_360_tenant_cycle
    ON performance_feedback_360 (tenant_id, cycle_id);

ALTER TABLE performance_feedback_360 ENABLE ROW LEVEL SECURITY;
ALTER TABLE performance_feedback_360 FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_performance_feedback_360 ON performance_feedback_360
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON performance_feedback_360 TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON performance_feedback_360 TO workzenhr_platform;

-- ---------------------------------------------------------------------------
-- 5. PIP tracker
-- ---------------------------------------------------------------------------
CREATE TABLE performance_pip_plan (
    id                  varchar(255) NOT NULL,
    tenant_id           varchar(255) NOT NULL,
    employee_id         varchar(255) NOT NULL,
    manager_employee_id varchar(255),
    title               varchar(160) NOT NULL,
    reason              TEXT,
    objectives_json     TEXT         NOT NULL,
    checkins_json       TEXT         NOT NULL,
    start_date          varchar(10)  NOT NULL,
    end_date            varchar(10)  NOT NULL,
    outcome             varchar(32)  NOT NULL DEFAULT 'ACTIVE'
        CHECK (outcome IN ('ACTIVE', 'COMPLETED', 'EXTENDED', 'TERMINATED')),
    outcome_note        TEXT,
    created_by_email    varchar(255),
    created_at          timestamp(6) with time zone NOT NULL DEFAULT now(),
    updated_at          timestamp(6) with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CONSTRAINT fk_performance_pip_plan_employee
        FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT fk_performance_pip_plan_manager
        FOREIGN KEY (tenant_id, manager_employee_id) REFERENCES employee (tenant_id, id),
    CONSTRAINT performance_pip_plan_range_check CHECK (end_date >= start_date)
);
CREATE UNIQUE INDEX uq_performance_pip_plan_tenant_id
    ON performance_pip_plan (tenant_id, id);
CREATE INDEX idx_performance_pip_plan_tenant_employee
    ON performance_pip_plan (tenant_id, employee_id);
CREATE INDEX idx_performance_pip_plan_tenant_outcome
    ON performance_pip_plan (tenant_id, outcome);

ALTER TABLE performance_pip_plan ENABLE ROW LEVEL SECURITY;
ALTER TABLE performance_pip_plan FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_performance_pip_plan ON performance_pip_plan
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON performance_pip_plan TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON performance_pip_plan TO workzenhr_platform;

-- ---------------------------------------------------------------------------
-- 6. Goal alignment (company -> department -> individual cascade)
-- ---------------------------------------------------------------------------
CREATE UNIQUE INDEX uq_goal_tenant_id ON goal (tenant_id, id);

ALTER TABLE goal
    ADD COLUMN parent_goal_id varchar(255),
    ADD COLUMN weight integer NOT NULL DEFAULT 100,
    ADD COLUMN alignment_level varchar(32) NOT NULL DEFAULT 'INDIVIDUAL';

ALTER TABLE goal
    ADD CONSTRAINT goal_weight_range_check CHECK (weight BETWEEN 1 AND 100),
    ADD CONSTRAINT goal_alignment_level_check
        CHECK (alignment_level IN ('COMPANY', 'DEPARTMENT', 'INDIVIDUAL')),
    ADD CONSTRAINT fk_goal_parent_tenant
        FOREIGN KEY (tenant_id, parent_goal_id) REFERENCES goal (tenant_id, id);

CREATE INDEX idx_goal_tenant_parent ON goal (tenant_id, parent_goal_id);
