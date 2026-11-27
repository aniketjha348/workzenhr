# PostgreSQL + Row-Level Security: two roles are required

The Prisma schema ships an RLS migration (`prisma/migrations/1_hardening_rls`)
that enables **and forces** row-level security on every tenant table. That only
works when the connection role is neither the table owner nor a superuser, and
when the plane that runs *before* a tenant context exists can bypass it.

This was verified against PostgreSQL 18 with the seeded Acme workspace:

| plane | role | RLS | what it does |
| --- | --- | --- | --- |
| tenant (`DATABASE_URL`) | `workzen_app` | **enforced** | every request/job runs inside `runWithTenantContext`; without it the role sees **0 rows** and writes fail with `new row violates row-level security policy` (SQLSTATE 42501) |
| platform (`PLATFORM_DATABASE_URL`) | `workzen_platform` | **bypassed** (`BYPASSRLS`) | authentication (`tenant_user` lookup by email/slug), session resolution, OTP, password reset/invite, billing, platform console, cross-tenant sweeps |

Pointing both URLs at the same role breaks the deployment in two ways that look
unrelated to RLS:

- `/auth/login` answers `INVALID` for every tenant user, because `tenant_user`
  rows are invisible without `app.tenant_id`;
- the platform console and the orphan sweeper see empty lists.

And if the shared role happens to be the owner/superuser (which is what the
PostgreSQL image creates from `POSTGRES_USER`), RLS is simply **not applied**:
the migration is decorative and tenant isolation is app-layer only.

## Where each plane is wired

| deployment | tenant plane | platform plane | migrations |
| --- | --- | --- | --- |
| `infra/docker/docker-compose.yml` | `DATABASE_URL` = `APP_DB_USER` (`workzen_app`, created by `infra/docker/init/10-rls-app-role.sh`) | `PLATFORM_DATABASE_URL` = `POSTGRES_USER` (owner/superuser) | `migrate` service = `POSTGRES_USER` |
| AWS (`infra/terraform`) | `database_url_secret_arn` | `platform_database_url_secret_arn` (different secret; a `check` block fails the plan if they match) | `MIGRATION_DATABASE_URL_SECRET_ARN` in `.github/workflows/deploy.yml` |

The app warns about it at startup (`[db] PLATFORM_DATABASE_URL is identical to
DATABASE_URL...`).

## Provisioning

```sql
-- tenant plane: ordinary role, NOT the owner, no BYPASSRLS
CREATE ROLE workzen_app LOGIN PASSWORD '***';
GRANT USAGE ON SCHEMA public TO workzen_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO workzen_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO workzen_app;

-- platform plane: needs to read across tenants before context exists
CREATE ROLE workzen_platform LOGIN PASSWORD '***' BYPASSRLS;
GRANT USAGE ON SCHEMA public TO workzen_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO workzen_platform;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO workzen_platform;
```

On RDS/Aurora use the master user for `workzen_platform` (it has `BYPASSRLS` in
effect as `rds_superuser`) and a plain login role for `workzen_app`.

Production currently runs on Supabase, and the same two roles are used: the
connection strings live in Secrets Manager and the Terraform module refuses a plan
where both secret ARNs are the same. Two details matter there:

- The pooler port (6543) runs PgBouncer in transaction mode. That is compatible
  with this design because `src/lib/db.ts` sets the tenant with
  `set_config('app.tenant_id', $1, true)`, which is transaction-local - a
  session-level `SET` would leak one tenant's context into the next checkout.
- Supabase's per-role connection limit is small; the shipped strings set
  `connection_limit=10` (tenant) and `5` (platform). Raise them only with the
  plan's pooler limits in mind.

## What the worker needs

The payroll worker is a separate process. It must call
`runWithTenantContext(tenantId, ...)` around every job (it does, in
`src/lib/server/queue.ts`); otherwise every tenant query returns zero rows and
`preparePayrollRun` fails with "No active salary structures found". The orphan
sweeper is the one cross-tenant job: it lists tenants through `platformDb` and
then queries each tenant inside that tenant's context.

## Verifying a deployment

Copy `apps/web/.env.pgcheck.sample` to `apps/web/.env.pgcheck` and point the two
URLs at your own roles (the sample matches the roles created above).

```bash
# 1. the tenant role must see nothing without context
psql "$DATABASE_URL" -c "select count(*) from employee"            # → 0
# 2. ... and the tenant's rows inside a context
bun --env-file=.env.pgcheck scripts/pg-rls-proof.ts
# 3. the worker path end to end (needs redis + a running worker)
bun --env-file=.env.pgworker run src/worker.ts   # in another terminal
bun --env-file=.env.pgcheck scripts/pg-queue-proof.ts
# 4. the real handlers, queue included
bun --env-file=.env.pgcheck scripts/pg-route-proof.ts
# 5. the cross-tenant orphan sweeper
bun --env-file=.env.pgcheck scripts/pg-sweep-proof.ts
```

Generate the client from the Postgres schema before running them, and regenerate
from `prisma/schema.prisma` afterwards for local SQLite development:

```bash
bun --env-file=.env.pgcheck x prisma migrate deploy --schema prisma/schema.postgres.prisma
bun --env-file=.env.pgcheck x prisma generate       --schema prisma/schema.postgres.prisma
# ... run the four proofs ...
bun x prisma generate --schema prisma/schema.prisma   # back to SQLite for dev
```

Bun only reaches these roles through an env file: inline `VAR=value` assignments
do not cross into the Windows/POSIX boundary in a mixed WSL setup, and `.env`
(the SQLite dev database) must not be edited for this.
