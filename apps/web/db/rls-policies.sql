-- ---------------------------------------------------------------------------
-- WorkZenHR — PostgreSQL Row-Level Security (tenant isolation)
--
-- Applies database-level tenant isolation on every tenant-owned table, keyed
-- on the per-request setting `app.tenant_id`. Mirrors the app-layer guard in
-- src/lib/db.ts (defense-in-depth: the app rejects unscoped bulk queries;
-- PostgreSQL enforces the same scope even if the app is bypassed).
--
-- DEPLOY
--   1. prisma migrate deploy --schema prisma/schema.postgres.prisma
--   2. Use a non-BYPASSRLS workzenhr_app role for DATABASE_URL and a separate
--      workzenhr_platform role for PLATFORM_DATABASE_URL.
--
-- HOW THE APP SETS THE TENANT
--   The tenant id ALWAYS comes from the server-resolved session, never the
--   client. Per request (Prisma, pooled connections — set_config with
--   is_local=true keeps it transaction-scoped and leak-free):
--
--     await prisma.$transaction([
--       prisma.$executeRaw`SELECT set_config('app.tenant_id', ${ctx.tenant.id}, true)`,
--       prisma.employee.findMany({ where: { ... } }),   -- RLS applies
--     ])
--
-- CONNECTION ROLES
--   • workzenhr_app   — the tenant-facing app role. Must NOT be a superuser
--     and should not own the tables (or rely on FORCE below). RLS applies.
--   • workzenhr_platform — platform-admin service role, granted:
--         ALTER ROLE workzenhr_platform BYPASSRLS;
--     Platform flows legitimately aggregate across tenants (dashboard,
--     billing). The platform schema/API still scopes every query by tenantId.
--
--   FORCE ROW LEVEL SECURITY makes even the table OWNER subject to the
--   policies; only superusers and BYPASSRLS roles are exempt.
-- ---------------------------------------------------------------------------

BEGIN;

-- Every tenant-owned table: RLS enabled + forced, one policy for SELECT/
-- UPDATE/DELETE (USING) and one for INSERT/UPDATE (WITH CHECK).
DO $$
DECLARE
  t text;
BEGIN
  FOR t IN SELECT unnest(ARRAY[
    'subscription', 'payment',
    'tenant_user',
    'employee', 'department', 'designation', 'shift',
    'attendance_record', 'leave_type', 'leave_request', 'leave_balance', 'holiday',
    'salary_structure', 'payroll_rule', 'payroll_run', 'payslip',
    'job_opening', 'candidate', 'application', 'interview',
    'performance_review', 'goal',
    'announcement', 'document_file', 'notification_msg',
    'tenant_audit_log', 'tenant_setting'
  ])
  LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY;', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY;', t);
    EXECUTE format('DROP POLICY IF EXISTS tenant_isolation ON %I;', t);
    EXECUTE format('CREATE POLICY tenant_isolation ON %I USING (tenant_id = current_setting(''app.tenant_id'', true)::text) WITH CHECK (tenant_id = current_setting(''app.tenant_id'', true)::text);', t);
    RAISE NOTICE 'RLS applied to %', t;
  END LOOP;
END $$;

-- Platform-owned tables (platform_user, auth_session, plan, tenant,
-- platform_audit_log, global_setting) stay WITHOUT RLS: platform flows are
-- authenticated separately (session kinds never interchange) and the tenant
-- table itself is the isolation anchor.

COMMIT;

-- ---------------------------------------------------------------------------
-- Verification (run as workzenhr_app, expect 0 rows then tenant rows):
--   SET app.tenant_id = '<some tenant id>';
--   SELECT count(*) FROM employee;         -- only that tenant's employees
--   RESET app.tenant_id;
--   SELECT count(*) FROM employee;         -- ERROR/null setting → 0 rows
-- ---------------------------------------------------------------------------
