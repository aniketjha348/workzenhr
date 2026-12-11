-- ============================================================================
-- V6: Wave AE remaining feature gaps (DevOps excluded).
--   * tenant_user: per-account lockout + email verification token + MFA(TOTP)
--   * employee_event: append-only trigger (writer paths insert-only verified)
--   * remaining composite FKs proven by data-length reality in V1 baseline:
--       - announcements/polls/job_opening.department_id (varchar(255)) -> department:
--           department.id/tenant_id are varchar(64) in V1 and are REFERENCED by
--           the V2 FKs on employee/designation/team (child varchar(64)) and by
--           rls_department. PG16 refuses ALTER COLUMN TYPE on a policy-referenced
--           column (SQLSTATE 0A000) and a parent column cannot be widened while
--           FKs pin the old type, so this migration (same pattern as V3):
--           drops rls_department + the 4 dependent FKs, widens the whole
--           department family to varchar(255) (department.id/tenant_id,
--           employee/designation/team.department_id, designation/team.tenant_id,
--           department.head_employee_id -> employee.id is already 255 since V3),
--           recreates the policy verbatim, then re-adds the 4 FKs plus the 3
--           new department FKs. Pure widening: no existing value can truncate.
--           NOTE: FK creation validates existing rows; orphan free-form
--           department_id values (unmatched (tenant_id, department_id)) will
--           fail the migration loudly instead of being silently kept - clean
--           them first on any populated database.
--       - employee.shift_id (varchar(64)) -> shift (varchar(255)): widen
--           employee.shift_id to 255, then FK. shift needs (tenant_id, id) unique.
--   * uploaded_by / assigned_by are emails/free text per V3 header -- no FK.
-- ============================================================================

-- --- 1. Auth hardening columns on tenant_user (safe nullable adds) ----------
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS failed_login_count integer;
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS locked_until timestamp(6) with time zone;
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS email_verification_token_hash varchar(255);
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS email_verification_expires_at timestamp(6) with time zone;
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS totp_secret varchar(255);
ALTER TABLE tenant_user ADD COLUMN IF NOT EXISTS totp_enabled boolean;
UPDATE tenant_user SET failed_login_count = 0 WHERE failed_login_count IS NULL;
UPDATE tenant_user SET totp_enabled = false WHERE totp_enabled IS NULL;
ALTER TABLE tenant_user ALTER COLUMN failed_login_count SET DEFAULT 0;
ALTER TABLE tenant_user ALTER COLUMN totp_enabled SET DEFAULT false;
ALTER TABLE tenant_user ALTER COLUMN failed_login_count SET NOT NULL;
ALTER TABLE tenant_user ALTER COLUMN totp_enabled SET NOT NULL;

-- Platform operators get the same per-account lockout (Wave AE): same
-- threshold/policy as tenant users, enforced in AuthServiceImpl#loginPlatform.
ALTER TABLE platform_user ADD COLUMN IF NOT EXISTS failed_login_count integer;
ALTER TABLE platform_user ADD COLUMN IF NOT EXISTS locked_until timestamp(6) with time zone;
UPDATE platform_user SET failed_login_count = 0 WHERE failed_login_count IS NULL;
ALTER TABLE platform_user ALTER COLUMN failed_login_count SET DEFAULT 0;
ALTER TABLE platform_user ALTER COLUMN failed_login_count SET NOT NULL;

-- --- 2. employee_event append-only -----------------------------------------
-- Writers (EmployeeServiceImpl, EmployeeLifecycleServiceImpl,
-- EmployeeImportExportServiceImpl) only INSERT via newEvent(); no UPDATE path.
CREATE TRIGGER trg_employee_event_append_only
    BEFORE UPDATE OR DELETE ON employee_event
    FOR EACH ROW EXECUTE FUNCTION workzenhr_forbid_append_only_mutation();

-- --- 3. Department family widening + remaining composite FKs ----------------
-- rls_department names department.tenant_id; drop/recreate verbatim (V3 pattern).
-- The 4 V2 FKs touching department columns are dropped and re-added below.
DROP POLICY rls_department ON department;
DROP POLICY rls_designation ON designation;
DROP POLICY rls_team ON team;
ALTER TABLE employee DROP CONSTRAINT fk_employee_department_tenant;
ALTER TABLE designation DROP CONSTRAINT fk_designation_department_tenant;
ALTER TABLE team DROP CONSTRAINT fk_team_department_tenant;
ALTER TABLE department DROP CONSTRAINT fk_department_employee_tenant;

ALTER TABLE department ALTER COLUMN id TYPE varchar(255);
ALTER TABLE department ALTER COLUMN tenant_id TYPE varchar(255);
ALTER TABLE department ALTER COLUMN head_employee_id TYPE varchar(255);
ALTER TABLE employee ALTER COLUMN department_id TYPE varchar(255);
ALTER TABLE designation ALTER COLUMN department_id TYPE varchar(255);
ALTER TABLE designation ALTER COLUMN tenant_id TYPE varchar(255);
ALTER TABLE team ALTER COLUMN department_id TYPE varchar(255);
ALTER TABLE team ALTER COLUMN tenant_id TYPE varchar(255);

CREATE POLICY rls_department ON department
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));
CREATE POLICY rls_designation ON designation
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));
CREATE POLICY rls_team ON team
    USING (tenant_id = current_setting('app.tenant_id', true))
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true));

-- Re-add the dropped V2 FKs (now type-matched at 255/255) ...
ALTER TABLE employee ADD CONSTRAINT fk_employee_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE designation ADD CONSTRAINT fk_designation_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE team ADD CONSTRAINT fk_team_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE department ADD CONSTRAINT fk_department_employee_tenant
    FOREIGN KEY (tenant_id, head_employee_id) REFERENCES employee (tenant_id, id);

-- ... plus the 3 remaining department FKs deferred since V2/V3.
CREATE UNIQUE INDEX IF NOT EXISTS uq_shift_tenant_id ON shift (tenant_id, id);

ALTER TABLE announcements ADD CONSTRAINT fk_announcements_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE polls ADD CONSTRAINT fk_polls_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);
ALTER TABLE job_opening ADD CONSTRAINT fk_job_opening_department_tenant
    FOREIGN KEY (tenant_id, department_id) REFERENCES department (tenant_id, id);

ALTER TABLE employee ALTER COLUMN shift_id TYPE varchar(255);
ALTER TABLE employee ADD CONSTRAINT fk_employee_shift_tenant
    FOREIGN KEY (tenant_id, shift_id) REFERENCES shift (tenant_id, id);
