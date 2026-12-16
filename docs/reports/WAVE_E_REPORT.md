# WAVE_E_REPORT — schema baseline + Wave E integration

Date: 2026-12-09 · Integrator pass over the Wave E workstreams (TASKS.md wave log).

## 1. What Wave E delivered (verified on disk)

| Workstream | Evidence |
|---|---|
| Payroll run impl | `payroll/application/PayrollRunService`, `PayslipService`, controllers wired |
| Calculators P1 | `salary-components`, `tax-declarations`, `chapter-VIA`, `loan` calculators + their port tests (`SalaryComponentsTest`, `TaxDeclarationsTest`, `ChapterVIACalculatorTest`, `LoanCalculatorTest`, …) |
| Performance impl | `GoalServiceImpl`, `PerformanceReviewServiceImpl`, `PerformanceOverviewServiceImpl` (+ tests) |
| Settings impl | `TenantSettingsServiceImpl`, `TenantAuditLogServiceImpl` (+ tests) |
| Actor wiring | employees/leave/attendance controllers resolve actor from session/tenant context, not headers |
| OpenAPI | `common/api/OpenApiConfiguration` (info, `bearerAuth` + `sessionCookie`, groups platform/tenant/public/auth), served at `/v3/api-docs` |
| Frontend↔backend wiring | `frontend/next.config.ts` rewrites `/api/*` → `BACKEND_URL` at build time; Caddy unchanged as the primary path |
| Auth cookie transport | `SessionCookieSupport` (host-only, `HttpOnly`, `SameSite=Lax`), `AuthController` sets/clears it, `AuthSessionFilter` reads cookie → header → bearer |
| Worker framework | `platform/worker` — `WorkerJobPort`/`WorkerJobContext`/`WorkerJobResult`, `DailyOpsJob`, `WorkerScheduler` (`@Scheduled`, cron property), `LastWorkerRun` |

## 2. What this integrator pass finished

**DB baseline (the last Wave E item, and the blocker for any DB-backed run).**

- Settled the two open ADRs (`docs/architecture/ARCHITECTURE.md` §6):
  - **ADR-003 DECIDED:** physical names are the Java snake_case `@Table` names.
    Fresh database, no legacy Prisma data migration in scope. Existing
    singular/plural inconsistency is accepted debt, not renamed.
  - **ADR-004 DECIDED:** opaque UUID string ids (`GenerationType.UUID`); no
    `IDENTITY` generation remains; the two `settings` entities keep
    application-assigned ids.
- Added `backend/src/main/resources/db/migration/V1__baseline.sql` — **67
  `create table`, 52 indexes, 3 FKs** (all inside `leave`; auto-generated FK
  names replaced with readable ones). Generated offline from the entity
  mappings by `SchemaBaselineTest#exportsSchemaDdl` (Hibernate
  `SchemaManagementToolCoordinator`, PostgreSQL dialect, no database needed),
  then reviewed and frozen.
- Added `SchemaBaselineTest#baselineCoversEveryEntityTable`: fails the build if
  an entity has no matching `create table` in the baseline.
- Added `SchemaMigrationVerificationTest` (opt-in via
  `WORKZENHR_VERIFY_DB_URL`): Flyway migrates an empty PostgreSQL 16, then
  Hibernate schema-validates all 67 entity mappings. **Green.**

**Defects fixed so the build is green again.** Wave E left the backend
non-compiling and three tests red:

1. `TenantSettingsServiceImpl` called `ZoneId.id()` → `getId()`.
2. `WorkerScheduler` captured a reassigned local in a lambda → capture the
   completed result.
3. `WorkerJobResultTest` used the pre-record 3-arg constructor → 4-arg.
4. `AuthSessionFilterTest` used `MockHttpServletRequest.cookie(...)` →
   `setCookies(...)`.
5. `OpenApiDocsSliceTest`: `@WebMvcTest` does not load springdoc's
   auto-configurations (so `/v3/api-docs` fell through to static resources) and
   pulled in the servlet filters that need DB repositories → springdoc
   auto-configs imported explicitly, the two filters excluded from the slice.
6. `TenantAuditLogServiceImplTest`: fixture declared page 1 / size 15 /
   total 1 — impossible, and Spring's `PageImpl` corrects the total to
   `offset + content.size() = 16`. Fixture made consistent (page 2 of 16).

## 3. Verification

```bash
JAVA_HOME=/c/Program\ Files/Eclipse\ Adoptium/jdk-25.0.5.10002-hotspot ./mvnw -o test
# Tests run: 744, Failures: 0, Errors: 0, Skipped: 1 — BUILD SUCCESS
# Skipped 1 = SchemaMigrationVerificationTest without WORKZENHR_VERIFY_DB_URL
```

Live-schema proof (run once, disposable container, no shared container touched):

```bash
docker run -d --rm --name workzenhr-schema-verify \
  -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5544:5432 postgres:16-alpine
WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5544/workzenhr \
WORKZENHR_VERIFY_DB_USERNAME=postgres WORKZENHR_VERIFY_DB_PASSWORD=verify \
  ./mvnw test -Dtest=SchemaMigrationVerificationTest   # pass
```

Not verified here: the Spring Boot application actually starting end-to-end
(needs a migrated DB + Redis and would exercise every remaining
`X-Tenant-Id` header placeholder in modules outside employees/leave/attendance).

## 4. Still open (tracked in TASKS.md)

- RLS policies + app/platform role split, append-only grants, composite
  `(tenant_id, <parent>)` FKs, money/time type normalization, seed data — V2+
  migrations (`DATABASE_DESIGN` §9).
- Header placeholder removal in the remaining modules (approvals, assets,
  billing, communications, documents, expenses, lifecycle, notifications,
  payroll, performance, recruitment, reports, settings, platformadmin).
- Cross-tenant security tests, worker async/timeout/queue, OpenAPI per-endpoint
  `@Operation` annotations.
