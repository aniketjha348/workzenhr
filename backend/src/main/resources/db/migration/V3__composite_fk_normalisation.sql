-- =============================================================================
-- WorkZenHR — V3: composite-FK completion via varchar normalisation
-- =============================================================================
-- Wave X (2026-12-09, master prompt §5.1). V1__baseline.sql is frozen and
-- V2__tenant_rls.sql is untouched; everything here is additive.
--
-- V2 added composite (tenant_id, parent_id) FKs for the 35 relationships
-- whose column types already lined up exactly. The remaining verified
-- relationships were deliberately skipped because varchar lengths differ
-- between child and parent columns (PostgreSQL refuses a composite FK
-- unless the paired columns have identical type/length):
--
--   * tenant_id: most tenant tables map tenant_id as bare varchar(255)
--     (Hibernate default), while the employees/lifecycle/assets family
--     maps it as varchar(64). employee.id itself is varchar(64).
--   * parent ids: asset.id / document_file.id / letter_template.id /
--     candidate.id / job_opening.id are UUID-length varchar(36), while
--     children reference them as varchar(64) or varchar(255).
--
-- This migration widens the NARROWER side of every pair to varchar(255)
-- (pure widening: never truncates existing data, no row rewrite risk for
-- data loss; very long existing values cannot exist because they were
-- written through the narrower column). After widening, both columns of
-- each pair are varchar(255), so the composite FKs can be created.
--
-- Entity-side note: the affected @Column(length=...) annotations are
-- normalised in the same wave (Wave X) so Hibernate `validate` matches
-- the migrated schema; SchemaBaselineTest only asserts table coverage of
-- V1 (which stays frozen), not column lengths.
--
-- Relationships completed here (28) — all pairs verified against the
-- domain entities (child column -> parent table):
--   asset_assignment.asset_id        -> asset
--   announcement_acks.user_id        -> tenant_user
--   attendance_correction.employee_id-> employee
--   attendance_record.employee_id    -> employee
--   candidate.job_opening_id         -> job_opening
--   document_access_log.document_id  -> document_file
--   expense_claim.employee_id        -> employee
--   goal.employee_id                 -> employee
--   interview.candidate_id           -> candidate
--   leave_balance.employee_id        -> employee
--   leave_ledger_entry.employee_id   -> employee
--   leave_request.employee_id        -> employee
--   letter_request.template_id       -> letter_template
--   notification_preferences.user_id -> tenant_user
--   notifications.user_id            -> tenant_user
--   payroll_investment_proofs.employee_id -> employee
--   payroll_loans.employee_id        -> employee
--   payroll_payslips.employee_id     -> employee
--   payroll_salary_structures.employee_id -> employee
--   payroll_tax_certificates.employee_id -> employee
--   payroll_tax_profiles.employee_id -> employee
--   performance_review.employee_id   -> employee
--   performance_review.reviewer_id   -> employee
--   poll_votes.user_id               -> tenant_user
--   session.user_id                  -> tenant_user   (nullable tenant_id:
--                                                      platform sessions have
--                                                      NULL tenant_id; the FK
--                                                      pair only fires when
--                                                      both columns are
--                                                      non-null, so platform
--                                                      rows are unaffected)
--   tenant_user.employee_id          -> employee
--   tickets.assignee_user_id         -> tenant_user
--   tickets.requester_employee_id    -> employee
--
-- Deliberately NOT constrained (documented, not faked):
--   * announcements.department_id, polls.department_id, job_opening.department_id
--     (department_id varchar(255) vs department.id varchar(64), AND the
--     employees module's department ids are the varchar(64) family while
--     these three modules store free-form 255 ids — widening department.id
--     to 255 would touch the core employee hierarchy; needs a dedicated
--     id-family unification decision, tracked in docs/TASKS.md).
--   * employee.shift_id -> shift (shift.id is varchar(255), employee.shift_id
--     is varchar(64): widening employee.shift_id is safe, but shift rows are
--     seeded by attendance module with 255 ids — same narrowing needed on the
--     attendance side; included in the unification follow-up).
--   * payroll_investment_proofs.document_id (documents are uploaded blobs;
--     document_file.id is varchar(36) while proofs store 255 — proof->document
--     is a soft reference by design, no FK backstop).
--   * approval_step.approver_user_id / entity_id, tenant_audit_log.entity_id,
--     payroll_tax_certificates.supersedes_id (polymorphic/self references
--     whose targets are not single-table parents; RLS still isolates them).
--   * document_file.uploaded_by (stores an email, varchar(320), not a user id).
--   * asset_assignment.assigned_by (email/actor free text, not an FK).
--   * session.user_id for PLATFORM sessions points at platform_user, not
--     tenant_user — see the nullable-tenant note above: with tenant_id NULL
--     the pair never matches, so no platform session can be rejected; but a
--     tenant-scoped session row whose user_id is a platform user would be
--     rejected. AuthService only creates tenant sessions for tenant users,
--     so this is a correctness backstop, not a behaviour change.
--
-- Prerequisites: run as table owner (or superuser). Verified against
-- PostgreSQL 16 by SchemaMigrationVerificationTest (opt-in, disposable DB).

-- -----------------------------------------------------------------------------
-- 1. Widen narrower columns to varchar(255) so FK pairs have identical types.
--    Widening only — safe on populated tables (no truncation possible).
-- -----------------------------------------------------------------------------
-- Parent id columns (UUID-length 36 -> 255)
ALTER TABLE asset ALTER COLUMN id TYPE varchar(255);
ALTER TABLE document_file ALTER COLUMN id TYPE varchar(255);
ALTER TABLE letter_template ALTER COLUMN id TYPE varchar(255);
ALTER TABLE candidate ALTER COLUMN id TYPE varchar(255);
ALTER TABLE job_opening ALTER COLUMN id TYPE varchar(255);

-- Child-side previously-64 columns that reference the widened parents / employee
ALTER TABLE asset_assignment ALTER COLUMN asset_id TYPE varchar(255);
ALTER TABLE document_access_log ALTER COLUMN document_id TYPE varchar(255);

-- letter_request.template_id (64) references letter_template.id (was 36, now 255)
ALTER TABLE letter_request ALTER COLUMN template_id TYPE varchar(255);
-- letter_request.employee_id already 64 = employee.id 64; widened below with
-- employee.id for the 255-family children.

-- employee.id (64 -> 255): the single parent for the whole 255-family of
-- employee_id children (attendance, leave, payroll, performance, ...).
-- Its own tenant_id is widened alongside it below (policy-wrapped).
ALTER TABLE employee ALTER COLUMN id TYPE varchar(255);

-- Children currently at 64 that reference employee (id now 255)
ALTER TABLE document_file ALTER COLUMN employee_id TYPE varchar(255);
ALTER TABLE letter_request ALTER COLUMN employee_id TYPE varchar(255);

-- -----------------------------------------------------------------------------
-- 2. Parent unique indexes for the newly referenced parents
--    (tenant_id, id) — needed as FK targets, mirroring V2 section 5.
-- -----------------------------------------------------------------------------
CREATE UNIQUE INDEX uq_document_file_tenant_id ON document_file (tenant_id, id);
CREATE UNIQUE INDEX uq_asset_tenant_id ON asset (tenant_id, id);
CREATE UNIQUE INDEX uq_tenant_user_tenant_id ON tenant_user (tenant_id, id);
CREATE UNIQUE INDEX uq_candidate_tenant_id ON candidate (tenant_id, id);
CREATE UNIQUE INDEX uq_job_opening_tenant_id ON job_opening (tenant_id, id);
CREATE UNIQUE INDEX uq_letter_template_tenant_id ON letter_template (tenant_id, id);

-- -----------------------------------------------------------------------------
-- 3. Composite (tenant_id, parent_id) FKs — the remaining verified set.
--    NOTE on pairs: (tenant_id, x_id) -> parent(tenant_id, id). Both columns
--    must match exactly. employee.tenant_id is varchar(64) while the
--    255-family children carry varchar(255) tenant_id — employee is widened
--    next (step 4) BEFORE these constraints are added, so ordering matters
--    and is intentional.
-- -----------------------------------------------------------------------------

-- (employee.tenant_id widening lives in section 1, wrapped in its RLS-policy
-- drop/recreate; this block only adds the FK constraints.)
-- employee.tenant_id is named in V2's rls_employee policy; PG16 refuses
-- ALTER COLUMN TYPE on policy-referenced columns (SQLSTATE 0A000), so
-- the policy is dropped and recreated verbatim around the widening.
DROP POLICY rls_employee ON employee;
ALTER TABLE employee ALTER COLUMN tenant_id TYPE varchar(255);
CREATE POLICY rls_employee ON employee
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

-- Now every (child.tenant_id, child.fk) pair matches parent(tenant_id, id):
--   children tenant_id are varchar(255) (or widened above), parents 255/255.

ALTER TABLE asset_assignment ADD CONSTRAINT fk_asset_assignment_asset_tenant
    FOREIGN KEY (tenant_id, asset_id) REFERENCES asset (tenant_id, id);

ALTER TABLE announcement_acks ADD CONSTRAINT fk_announcement_acks_tenant_user_tenant
    FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_user (tenant_id, id);

ALTER TABLE attendance_correction ADD CONSTRAINT fk_attendance_correction_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE attendance_record ADD CONSTRAINT fk_attendance_record_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE candidate ADD CONSTRAINT fk_candidate_job_opening_tenant
    FOREIGN KEY (tenant_id, job_opening_id) REFERENCES job_opening (tenant_id, id);

ALTER TABLE document_access_log ADD CONSTRAINT fk_document_access_log_document_file_tenant
    FOREIGN KEY (tenant_id, document_id) REFERENCES document_file (tenant_id, id);

ALTER TABLE expense_claim ADD CONSTRAINT fk_expense_claim_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE goal ADD CONSTRAINT fk_goal_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE interview ADD CONSTRAINT fk_interview_candidate_tenant
    FOREIGN KEY (tenant_id, candidate_id) REFERENCES candidate (tenant_id, id);

ALTER TABLE leave_balance ADD CONSTRAINT fk_leave_balance_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE leave_ledger_entry ADD CONSTRAINT fk_leave_ledger_entry_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE leave_request ADD CONSTRAINT fk_leave_request_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE letter_request ADD CONSTRAINT fk_letter_request_letter_template_tenant
    FOREIGN KEY (tenant_id, template_id) REFERENCES letter_template (tenant_id, id);

ALTER TABLE notification_preferences ADD CONSTRAINT fk_notification_preferences_tenant_user_tenant
    FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_user (tenant_id, id);

ALTER TABLE notifications ADD CONSTRAINT fk_notifications_tenant_user_tenant
    FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_user (tenant_id, id);

ALTER TABLE payroll_investment_proofs ADD CONSTRAINT fk_payroll_investment_proofs_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE payroll_loans ADD CONSTRAINT fk_payroll_loans_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE payroll_payslips ADD CONSTRAINT fk_payroll_payslips_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE payroll_salary_structures ADD CONSTRAINT fk_payroll_salary_structures_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE payroll_tax_certificates ADD CONSTRAINT fk_payroll_tax_certificates_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE payroll_tax_profiles ADD CONSTRAINT fk_payroll_tax_profiles_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE performance_review ADD CONSTRAINT fk_performance_review_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE performance_review ADD CONSTRAINT fk_performance_review_reviewer_tenant
    FOREIGN KEY (tenant_id, reviewer_id) REFERENCES employee (tenant_id, id);

ALTER TABLE poll_votes ADD CONSTRAINT fk_poll_votes_tenant_user_tenant
    FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_user (tenant_id, id);

ALTER TABLE session ADD CONSTRAINT fk_session_tenant_user_tenant
    FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_user (tenant_id, id);

ALTER TABLE tenant_user ADD CONSTRAINT fk_tenant_user_employee_tenant
    FOREIGN KEY (tenant_id, employee_id) REFERENCES employee (tenant_id, id);

ALTER TABLE tickets ADD CONSTRAINT fk_tickets_assignee_tenant_user_tenant
    FOREIGN KEY (tenant_id, assignee_user_id) REFERENCES tenant_user (tenant_id, id);

ALTER TABLE tickets ADD CONSTRAINT fk_tickets_requester_employee_tenant
    FOREIGN KEY (tenant_id, requester_employee_id) REFERENCES employee (tenant_id, id);
