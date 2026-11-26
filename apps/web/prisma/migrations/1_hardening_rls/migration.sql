-- WorkZenHR integrity constraints and PostgreSQL Row-Level Security.
-- Apply through `prisma migrate deploy`; never run db push at container startup.

-- Idempotent deltas for databases that previously used db push and were
-- baselined at 0_init without applying these columns/indexes.
ALTER TABLE "tenant_user" ADD COLUMN IF NOT EXISTS "invite_token_hash" TEXT;
ALTER TABLE "tenant_user" ADD COLUMN IF NOT EXISTS "invite_token_expires_at" TIMESTAMP(3);
ALTER TABLE "tenant_user" ADD COLUMN IF NOT EXISTS "must_change_password" BOOLEAN NOT NULL DEFAULT false;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'tenant_user' AND column_name = 'temp_password') THEN
    UPDATE "tenant_user" SET "temp_password" = NULL;
    ALTER TABLE "tenant_user" DROP COLUMN "temp_password";
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'OtpCode' AND column_name = 'code') THEN
    ALTER TABLE "OtpCode" RENAME COLUMN "code" TO "code_hash";
  END IF;
END
$$;
DELETE FROM "OtpCode";
CREATE UNIQUE INDEX IF NOT EXISTS "payment_reference_key" ON "payment"("reference");

CREATE UNIQUE INDEX IF NOT EXISTS salary_structure_one_active
  ON salary_structure (tenant_id, employee_id)
  WHERE is_active = true;

CREATE INDEX IF NOT EXISTS payment_reference_tenant_idx
  ON payment (tenant_id, reference);

ALTER TABLE payment
  DROP CONSTRAINT IF EXISTS payment_amount_positive;
ALTER TABLE payment
  ADD CONSTRAINT payment_amount_positive CHECK (amount > 0);

ALTER TABLE payslip
  DROP CONSTRAINT IF EXISTS payslip_values_non_negative;
ALTER TABLE payslip
  ADD CONSTRAINT payslip_values_non_negative CHECK (
    gross >= 0 AND total_earnings >= 0 AND total_deductions >= 0 AND net_pay >= 0
  );

ALTER TABLE payroll_run
  DROP CONSTRAINT IF EXISTS payroll_totals_non_negative;
ALTER TABLE payroll_run
  ADD CONSTRAINT payroll_totals_non_negative CHECK (
    employee_count >= 0 AND total_gross >= 0 AND total_deductions >= 0 AND total_net >= 0
  );

ALTER TABLE leave_balance
  DROP CONSTRAINT IF EXISTS leave_balance_used_non_negative;
ALTER TABLE leave_balance
  ADD CONSTRAINT leave_balance_used_non_negative CHECK (used >= 0);

-- Dedicated roles. Passwords are intentionally not created here; provision them
-- through your secret manager and place them in DATABASE_URL / PLATFORM_DATABASE_URL.
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'workzenhr_app') THEN
    CREATE ROLE workzenhr_app NOLOGIN;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'workzenhr_platform') THEN
    CREATE ROLE workzenhr_platform NOLOGIN BYPASSRLS;
  END IF;
END
$$;

ALTER ROLE workzenhr_app LOGIN;
ALTER ROLE workzenhr_platform LOGIN BYPASSRLS;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO workzenhr_app, workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO workzenhr_platform;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO workzenhr_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO workzenhr_platform;

-- Platform/auth tables are accessed only through platformDb. Disable stale RLS
-- left by earlier db-push schemas and remove runtime-role access. Plans remain
-- readable because tenant subscription joins expose the public plan catalog.
DO $$
DECLARE
  table_name text;
  platform_tables text[] := ARRAY[
    'platform_user', 'auth_session', 'tenant', 'platform_audit_log',
    'global_setting', 'OtpCode', 'plan'
  ];
BEGIN
  FOREACH table_name IN ARRAY platform_tables
  LOOP
    EXECUTE format('ALTER TABLE %I DISABLE ROW LEVEL SECURITY', table_name);
    EXECUTE format('REVOKE ALL ON TABLE %I FROM workzenhr_app', table_name);
  END LOOP;
END
$$;
GRANT SELECT ON TABLE plan TO workzenhr_app;
REVOKE ALL ON TABLE _prisma_migrations FROM workzenhr_app;

-- Every tenant-owned table is forced through RLS. The application sets
-- current_setting('app.tenant_id', true) inside each request transaction.
DO $$
DECLARE
  table_name text;
  tenant_tables text[] := ARRAY[
    'subscription', 'payment',
    'tenant_user',
    'employee', 'department', 'designation', 'shift',
    'attendance_record', 'leave_type', 'leave_request', 'leave_balance', 'holiday',
    'salary_structure', 'payroll_rule', 'payroll_run', 'payslip',
    'job_opening', 'candidate', 'application', 'interview',
    'performance_review', 'goal',
    'announcement', 'document_file', 'notification_msg',
    'tenant_audit_log', 'tenant_setting'
  ];
BEGIN
  FOREACH table_name IN ARRAY tenant_tables
  LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', table_name);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', table_name);
    EXECUTE format('DROP POLICY IF EXISTS tenant_isolation ON %I', table_name);
    EXECUTE format(
      'CREATE POLICY tenant_isolation ON %I USING (tenant_id = current_setting(''app.tenant_id'', true)) WITH CHECK (tenant_id = current_setting(''app.tenant_id'', true))',
      table_name
    );
  END LOOP;
END
$$;
