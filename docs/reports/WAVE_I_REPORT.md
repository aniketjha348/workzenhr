# Wave I — Server-derived identity at the HTTP boundary (Phase 1 security slice)

**Date:** 2026-12-09
**Master prompt reference:** §5.1 tenant resolution, §5.3 session isolation, §5.4 cross-tenant
acceptance tests, §8 deny-by-default authorization, §22 "never use a tenant ID from a request
body/header as authorization context", §21 item 7.

## Finding (pre-existing, serious)

40 controllers under `modules/*/api` read **163** client-supplied identity headers
(`X-Tenant-Id`, `X-Actor-Email`, `X-Actor-Role`) and passed them into services as the actor
context — a Wave D-era port shortcut carried forward. Example: `AssetController` built its
`AssetActorContext` straight from those headers. Any unauthenticated caller could therefore
name the tenant it wanted. Tenant isolation existed in the SQL predicates but the *tenant
argument itself* came from the client.

Session handling had a second gap: `AuthSessionFilter` never compared the session tenant with
the host-resolved tenant, and `TenantResolutionFilter` deliberately never blocked, so a
tenant-A session replayed on tenant-B's host (or an admin/unknown host) was accepted.

## Change

Single choke point instead of touching 40 controllers:

| File | Change |
|---|---|
| `modules/auth/api/ServerIdentityBoundaryFilter.java` | **New.** On `/api/v1/tenant/**`: require an authenticated TENANT session (401), reject platform sessions (403), require a host-resolved tenant (403 `TENANT_NOT_RESOLVED`), require host tenant == session tenant (403 `TENANT_MISMATCH`), require tenant status `ACTIVE` (403 `TENANT_INACTIVE`), then continue with a request wrapper that serves `X-Tenant-Id`/`X-Actor-Email`/`X-Actor-Role` from the session. On `/api/v1/platform/**`: require a PLATFORM session (403 otherwise), so tenant credentials never reach the platform console. Errors use the shared `ApiResponse` envelope with stable `errorCode`s. |
| `modules/auth/api/AuthSecurityConfiguration.java` | Deterministic pipeline: `TenantResolutionFilter → AuthSessionFilter → ServerIdentityBoundaryFilter → controllers`, all registered only inside the security chain (container auto-registration disabled for all three, so MockMvc and production run the same order). |

Why this shape: the headers are now *derived* from the session rather than trusted, so the 40
controllers are immediately non-spoofable without a 40-file refactor. Migrating them to the
`CurrentUserProvider` is still the destination (tracked in `TASKS.md`); the filter is the
backstop, and the tests pin its behaviour.

## Tests added (HTTP layer, real filters + real PostgreSQL)

`backend/src/test/java/com/workzenhr/security/TenantHostBindingIntegrationTest.java` — 8 tests,
MockMvc through the real security chain with seeded `tenant`, `tenant_user`, `platform_user`,
`session` rows and hashed session tokens:

1. tenant API without a session → 401 `UNAUTHENTICATED`
2. tenant-A session on tenant-B host → 403 `TENANT_MISMATCH`
3. valid session on a non-tenant host → 403 `TENANT_NOT_RESOLVED`
4. suspended tenant → 403 `TENANT_INACTIVE`
5. platform session on tenant API → 403 `FORBIDDEN`
6. tenant session on platform API → 403 `FORBIDDEN`
7. session on its own host via the `workzenhr_session` cookie → 200
8. **spoofed `X-Tenant-Id` (tenant B) + spoofed actor headers on tenant A host → 201, and the
   asset row is stored under tenant A**, with zero rows for tenant B

## Evidence

```
./mvnw -o test
[INFO] Tests run: 806, Failures: 0, Errors: 0, Skipped: 17
[INFO] BUILD SUCCESS

WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr \
WORKZENHR_VERIFY_DB_USERNAME=postgres WORKZENHR_VERIFY_DB_PASSWORD=verify \
./mvnw -o test -Dtest=TenantHostBindingIntegrationTest
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

17 skips = 1 schema-baseline + 8 `TenantScopedFlowsIntegrationTest` + 8 `TenantHostBindingIntegrationTest`,
all opt-in via `WORKZENHR_VERIFY_DB_URL`. Disposable DB: `postgres:16-alpine` on 5547, removed after
the run.

## Behaviour change operators must know

Tenant APIs now require **both** an authenticated session **and** a resolvable tenant host. A
`curl` against `localhost` with `X-Tenant-Id` (the earlier Wave F/G smoke style) now returns 401/403
by design. Local smoke needs a tenant-mapped host (e.g. `--resolve acme.example.com:8080:127.0.0.1`)
plus a real session token.

## Residual risk (honest, in priority order)

1. Controllers still *read* the legacy headers (now rewritten) — migrate them to
   `CurrentUserProvider` + permission checks; today a controller that skips permission checks is
   only tenant-safe, not permission-safe.
2. CSRF is still disabled for cookie-authenticated mutations (§9 TODO in the code).
3. Platform APIs are scope-gated but not host-gated (admin host vs tenant host), and platform
   controller actor headers are not yet rewritten.
4. No rate limiting / lockout / MFA / email verification flow yet.
5. RLS, least-privileged DB roles and composite tenant FKs remain a V2+ migration; isolation is
   application-level only (now proven at the HTTP layer too).
6. Public `marketing`/`demo` endpoints are untouched by this filter (correct), but they still need
   abuse controls.


## Wave J follow-up — payroll run controller migrated (same day)

`PayrollRunController` no longer reads `X-Tenant-Id`/`X-Actor-Email` at all: it injects `CurrentUserProvider`, takes the
tenant/actor from the session, and gates reads (`payroll:read_all`), processing (`payroll:process`) and approval
(`payroll:approve`). 4 HTTP tests (`PayrollAuthorizationIntegrationTest`, real PostgreSQL) prove EMPLOYEE 403 on read and
write, PAYROLL_ADMIN 200 on the register, spoofed headers still hitting the 501 §3.8H gate with zero payroll rows, and 401
without a session. Full suite: **810 tests, 0 failures, 21 skipped**; the three DB suites together: **20/20 pass**.
Remaining: the other 39 controllers follow the same pattern.

## Wave K follow-up — asset register migrated (same day)

`AssetController` derives `AssetActorContext` from the session and gates `assets:read` / `assets:manage`; the identity
headers are gone. EMPLOYEE is denied both read and create (403) while the owner path still writes under the session tenant
(the spoofed-header test covers it). Full suite: **811 tests, 0 failures, 22 skipped**; security suites **13/13**.
Remaining: 38 controllers follow the same pattern.

## Wave L follow-up — documents, expenses, settings, audit logs (same day)

Three modules migrated to session-derived actor contexts: `DocumentController` (`documents:write` on upload/delete),
`ExpenseClaimController` (TS route gates request/read_all/approve), `TenantSettingsController` and
`TenantAuditLogController` (`settings:manage`, `audit:read`). Letters stay on the backstop filter until a tenant
display-name source exists for the PDF `companyName` field. Full suite: **812 tests, 0 failures, 22 skipped**; security
suites **14/14** against real PostgreSQL.

## Wave M follow-up — attendance + approvals (same day)

All six attendance/approvals controllers now derive their actor context from the session; punch identity is the session's
linked employee (`requireEmployeeId`), review is gated on `attendance:approve_corrections`, shift and holiday writes on
`attendance:manage_shifts` / `attendance:manage_holidays`, and approvals management on `approvals:manage`. New HTTP tests:
EMPLOYEE 403 on approval workflows, 400 on check-in without a linked employee despite a forged `X-Employee-Id`.
Full suite: **814 tests, 0 failures, 25 skipped**; security suites **16/16** against real PostgreSQL.

## Wave O follow-up — payroll sub-resources complete (same day)

Eight payroll controllers migrated: payslips, loans, salary components, salary templates, TDS challans, TDS return, tax
profiles and tax certificates. Self-service reads/writes bind to the session's employee link; statutory reads need
`payroll:read_all`, payroll preparation needs `payroll:process`, and loan approval needs `payroll:approve`.
New HTTP assertions: EMPLOYEE 403 on TDS challans and loan approval. Full suite: **815 tests, 0 failures, 26 skipped**;
DB-backed suites **25/25** against real PostgreSQL.

## Wave Q — every controller is session-bound (same day)

Communications (announcements, polls, helpdesk), recruitment (job openings, candidates, interviews, analytics),
letters (request + template) and onboarding all derive identity from the session now; write routes carry their module
permission and the self-service routes keep theirs. `grep` shows no `@RequestHeader` identity binding left in
`modules/**`. New HTTP test: EMPLOYEE 403 on recruitment analytics. Full suite: **816 tests, 0 failures, 27 skipped**;
DB-backed suites **26/26** against real PostgreSQL.

Remaining identity work (not controller-level): a tenant display-name port for letters/onboarding, and dropping the
local-dev header fallback inside the three actor-context resolvers.

## Wave R — tenant profile port (same day)

`TenantProfilePort`/`TenantProfile` (foundation) plus `TenantProfileAdapter` (platformadmin) give modules read-only access
to the workspace name, industry and about. Letters use it for the PDF `companyName`; onboarding uses it for its
tailoring. The last display headers are gone, so `modules/**` now contains exactly one `@RequestHeader`: the
`X-Forwarded-For` access-log IP.

New HTTP test: owner session gets 200 from `/letters/templates` and `/onboarding` while sending
`X-Tenant-Name: Spoofed Corp` — the database profile is what renders. Full suite: **817 tests, 0 failures, 28 skipped**;
host-binding suite **15/15** against real PostgreSQL.

## Wave S — CSRF + sign-in throttling (same day)

Double-submit CSRF for the cookie transport: `workzenhr_csrf` cookie at login, `X-CSRF-Token` echo required on
cookie-authenticated mutations (403 `CSRF_TOKEN_INVALID` otherwise); header-token clients are exempt. Sign-in throttling:
`LoginRateLimiter` keyed by IP + host + endpoint (10/15 min, configurable) enforced by `AuthRateLimitFilter` before
session resolution (429 `RATE_LIMITED` + `Retry-After`).

New tests: `LoginRateLimiterTest` (4), `CsrfSupportTest` (6), an HTTP test proving cookie-without-CSRF is rejected while
cookie+CSRF is accepted, and updated logout cookie assertions (session + CSRF both cleared). Full suite: **828 tests, 0
failures, 29 skipped**; host-binding suite **16/16** against real PostgreSQL.
Remaining §9 gaps: per-account lockout, MFA, email verification, Redis-backed limiter store.

## Wave T — platform host gating (same day)

Platform endpoints now require the configured admin host as well as a PLATFORM session (403 `ADMIN_HOST_REQUIRED` on any
other host), closing the gap where a tenant-host request could reach operator routes. Two HTTP tests cover both sides
(tenant host denied, admin host served). Full suite: **830 tests, 0 failures, 31 skipped**; host-binding suite **18/18**
against real PostgreSQL.

## Wave U — tenant RLS, role split, composite FKs, transaction binder (same day)

Forward migration `V2__tenant_rls.sql` (generated from the frozen `V1__baseline.sql`, which is untouched) adds two
least-privilege roles — `workzenhr_app` (`NOBYPASSRLS`, the default) and `workzenhr_platform` (`BYPASSRLS`, operators) —
with the migrator granted membership of both so the app can `SET LOCAL ROLE`. Row-level security is enabled and forced on
the 61 tenant tables (policy `tenant_isolation` keyed on the `app.tenant_id` GUC with tenant scope required), forced on
the 3 platform tables (policy `platform_scope`, platform scope required), and permissive on the 3 global tables
(`tenant`, `plans`, `demo_request`) so tenant resolution keeps working before a tenant is known: 67 `ENABLE`, 67 policies.
Grants: `workzenhr_platform` gets CRUD on all 67 tables, `workzenhr_app` CRUD on the 61 tenant tables (128 grants total,
no TRUNCATE grant anywhere). Composite `(tenant_id, parent_id)` foreign keys were added only for the 35 relationships
whose varchar lengths match exactly — 20 parent unique indexes, 3 superseded single-column leave FKs dropped; the
remaining 24 candidates are deliberately skipped until entity `@Column` lengths are normalised (RLS carries the tenant
boundary meanwhile). Append-only triggers (`UPDATE`/`DELETE`/`TRUNCATE` → `42501`) landed on the four tables whose
writers were verified insert-only: `leave_ledger_entry`, `tenant_audit_log`, `platform_audit_log`,
`document_access_log`; `employee_event` stayed deferred.

Runtime binding lives in `modules/auth/infrastructure`: `TenantScopedTransactionManager` extends
`JpaTransactionManager` and, at every transaction begin, applies `SET LOCAL ROLE workzenhr_app|workzenhr_platform` plus
`set_config('app.tenant_id'|'app.scope', ..., true)` (transaction-local). Binding resolves session-first, then host
context, else the platform default, and fails closed (`IllegalStateException`) when a TENANT session carries no tenant id.
The class sits in the auth module because `platform.tenant` is ArchUnit-foundation (it may not import business
modules) while auth already imports it. `RlsTransactionConfiguration` registers it as the `@Primary`
`transactionManager`, bean-guarded.

Evidence: full suite **843 tests, 0 failures, 39 skipped** (Wave T 830; +5 binder unit tests; +8 RLS integration tests
skip without a DB env). Against a fresh PostgreSQL 16: `RlsTenantIsolationIntegrationTest` **8/8** (own-tenant-only
visibility, no-GUC sees nothing, foreign insert `42501`, platform BYPASSRLS sees all, cross-tenant composite FK `23503`,
same-tenant FK accepted, append-only UPDATE/DELETE rejected, app TRUNCATE denied `42501`); `SchemaMigrationVerificationTest`
standalone on a fresh DB **1/1** (V1+V2 migrate + Hibernate validate); combined DB suites (host-binding 18/18,
payroll-authorization 4/4, tenant-scoped flows 8/8, RLS 8/8) **38/38**.

Honest gaps: 24 composite FKs wait on `@Column` varchar-length normalisation (V3), production role passwords must come
from secrets (the migration ships passwordless dev/test defaults, documented in its header), `employee_event` append-only
deferred, payroll run create/recalculate still 501-gated on §3.8H statutory review.

## Wave V — resolver header-fallback cleanup (same day)

`EmployeeActorContextResolver` (employees) and `ActorContextSupport` (leave) no longer read any request header. Both resolve identity purely from the session `CurrentUser` and the host-resolved tenant holder: holder tenant wins, session tenant must match it (403 `FORBIDDEN` on mismatch), and when neither supplies a tenant they fail closed with 401 `UNAUTHORIZED` instead of passing a null tenant downstream — defence in depth behind `ServerIdentityBoundaryFilter`, which already guarantees session + host tenant on `/api/v1/tenant/**`. Leave policy fields with no session/holder source keep their documented Prisma defaults (timezone `Asia/Kolkata` when unbound, `CALENDAR`, start month 1, cross-year true, empty weekly-off list normalized in the service) until a tenant-settings port supplies them; this is recorded in the class javadoc, not hidden. The dead `AttendanceActorContextResolver` (zero callers since Wave M moved attendance controllers onto the session directly) was deleted.

Eight controllers that still consumed the resolvers lost their `HttpServletRequest` parameters and now gate on the session before building context: `employees:read`/`employees:write` on the 11 employee endpoints, `org:read`/`org:write` on organization + org-chart, ESS requires a tenant session (self-scoped through `ctx.employeeId()`; `EssServiceImpl` still rejects a null employee id), leave create on `leave:request`, leave-type writes on `leave:manage_types`. Leave balances, calendar and decide stay service-gated exactly as before (`leave:read_all`, `leave:approve` + HR/OWNER checks live in the impls) — the identity source changed, the authorization semantics did not.

New unit tests: `EmployeeActorContextResolverTest` (6) and `ActorContextSupportTest` (5) pin session-only resolution, holder timezone, 403 mismatch, 401 fail-closed, provider-exception-as-anonymous and null-permissions → empty. Full suite: **854 tests, 0 failures, 39 skipped** (Wave U 843; +11 new), BUILD SUCCESS. Grep proof over `modules/**`: no `X-Tenant-Id`/`X-Actor-*`/`X-Permissions`/`X-Employee-*` header reads and no `@RequestHeader` identity bindings remain; the single `@RequestHeader` left is `X-Forwarded-For` for the document access-log IP.


## Wave W — tenant organization port + leave-policy wiring (same day)

The settings organization slice and the leave tenant-policy fields were both documented-deferred before this wave. The tenant row (`platformadmin` `Tenant` entity) already carried every column, so the fix is plumbing, not schema: foundation read/write contracts in `platform.tenant` (`TenantOrganizationData` + `TenantOrganizationPort`), a DB-backed `TenantOrganizationAdapter` in `platformadmin.infrastructure` over `TenantRepository` (foundation never imports business code — ArchUnit green), `TenantProfile` extended with the leave-policy facts (`weeklyOffDays`, `timezone`, `leaveYearType`, `leaveYearStartMonth`, `allowCrossYearLeave`; `null` means "not supplied", distinct from empty), and both consumers wired to it.

Leave: `ActorContextSupport` now injects `TenantProfilePort`. Policy fields prefer the persisted tenant row; the holder zone still wins for `timezone` (it is the server-resolved value); any missing field — or a failing/absent port — falls back to the Prisma defaults (`Asia/Kolkata`, `CALENDAR`, `1`, `true`, empty weekly-off list). Headers are still never read.

Settings: `TenantSettingsServiceImpl` injects `TenantOrganizationPort`. GET returns the persisted profile field-for-field (registry `TenantContext` remains the fallback when no port/row exists). PATCH validates the whole organization payload before any write — name 2..80, logoText 1..3, brandColor `#RRGGBB`, weeklyOffDays 0..6 (deduped/sorted, max 7), IANA timezone, `MM-DD` tax-declaration lock, leaveYearType enum, start month 1..12, all violations `VALIDATION_FAILED` 400 — then persists through the port and echoes the saved row, so a patch can never masquerade as applied while unpersisted. The audit summary now names the sections actually persisted (`organization`, `statutory`, both, or none). Kept honestly: a plain record cannot distinguish absent field from explicit JSON `null` (documented module-wide limitation — an explicit `null` does not clear a column), and the `features`/`maintenance` GET slices remain platformadmin-owned stubs (empty map / `null`).

New tests: `ActorContextSupportTest` +3 (port policies win, holder timezone wins over profile, missing profile → defaults; 8 total), `TenantSettingsServiceImplTest` +3 (GET port mapping, validated persist + saved-row echo + audit wording, invalid org field fails before any write; 14 total), `TenantOrganizationAdapterTest` +4 (full mapping, blank-id miss without repo call, editable-only save preserving slug/status/createdAt, missing-tenant save empty). Focused suite **26/26**; full suite **864 tests, 0 failures, 39 skipped** (Wave V 854; +10 new), BUILD SUCCESS. Grep proof over `modules/**`: no identity-header reads remain (only `ServerIdentityBoundaryFilter`'s server-side rewrite, session/CSRF token reads, and infra headers `X-Forwarded-For`/`Host`/`User-Agent`).


## Wave X — remaining-gap closure (same day)

Four code slices and one migration slice, each with its own focused proof; payroll computation deliberately untouched.

**Performance sessions (slice 1).** The three performance controllers used to build actor contexts with every field `null` — the service layer rejected them downstream, but the controller contract was fiction. They now derive contexts from the tenant session through `CurrentUserProvider` (goal: tenant/email/role/employeeId/permissions; review: plus `actorUserId` from session user id; overview: tenant/employee/permissions), and review create carries the TS route gate `performance:manage_cycles` before the service is invoked. `PerformanceControllersTest` (5) pins session-derived fields and that a provider denial never reaches the service.

**Reports gates + CSV (slice 2).** `ReportsController` preserves the TS gate order — unknown report first (400 `Unknown report.`), then `reports:read`, then payroll's double gate — and now frames CSV as a real `text/csv` attachment while writing a best-effort `reports.exported` audit row (session actor, `tenant_audit_log`, insert-only + RLS-guarded; an audit failure never fails a successful download — documented in code). `OverviewController`/`SearchController` require a tenant session; inside the services, pending-leave/activities and the employees/jobs search sections are permission-gated from the session with the tenant timezone driving `today`. `@Autowired` was added to the primary constructors (multi-ctor Spring ambiguity) and the OpenAPI slice test mocks `CurrentUserProvider`. `ReportsControllerTest` (5) covers gate order, payroll 403, CSV content-type/disposition, audit args, and audit-failure tolerance.

**Settings slices + maintenance gate (slice 3a).** The GET `features`/`maintenance` stubs (`Map.of()`/`null`) are replaced by a foundation contract (`PlatformSettingsPort` + `PlatformSettingsData`, sanitized pick only — never credentials) with a platformadmin adapter reusing `getPlatformSettings()`. `TenantSettingsServiceImpl` reads real flags when the port is wired and keeps the legacy shape when it is absent/failing; `TenantSettingsController` blocks PATCH during platform maintenance (403 with the platform message, wildcard bypass — TS parity). Tests: `TenantSettingsControllerTest` (3), `PlatformSettingsAdapterTest` (3), `TenantSettingsServiceImplTest` +3 (17 total).

**Redis-backed login throttling (slice 3b).** `LoginRateLimiter` counts in Redis (`INCR` + window TTL, fixed window) when a `StringRedisTemplate` bean exists, so the limit holds across nodes; any Redis failure falls back to the in-memory deque for that call — fail-to-local, never fail-open and never lock-out-everyone. `LoginRateLimiterRedisTest` (3) uses a fake Redis (shared counter across two limiter instances = two nodes; TTL-driven retry-after; broken-Redis fallback still denies at the limit).

**Composite FK completion (slice 4).** `V3__composite_fk_normalisation.sql` widens the narrower side of each remaining pair to `varchar(255)` (pure widening) and adds 28 composite FKs — 63 live in total (`pg_constraint` count verified). The twelve matching entity `@Column(length)` edits keep Hibernate `validate` green (proven by `SchemaMigrationVerificationTest` 1/1 on a fresh database: V1+V2+V3 + validate). Two live-found defects were fixed in the migration: PG16 refuses `ALTER COLUMN TYPE` on a policy-referenced column (`employee.tenant_id` in `rls_employee`, SQLSTATE 0A000 — policy dropped and recreated verbatim around the widening), and `document_file` needed its `(tenant_id, id)` unique index as an FK target. Direct psql proof: cross-tenant `attendance_record` insert → `23503 fk_attendance_record_employee_tenant`; same-tenant insert succeeds. The RLS suite's seed had used a phantom employee id that only passed because no FK backstopped it — it now inserts a real employee row (8/8 green). Deliberately unconstrained (documented in the V3 header): the `department_id` family, `employee.shift_id`, proof→document soft reference, polymorphic ids, and email-valued `uploaded_by`/`assigned_by`.

**Payroll gate (unchanged, slice 5).** `PayrollRunServiceImpl.computationGated()` still refuses create and recalculate with an honest 501 pending §3.8H statutory review — verified by read and by `PayrollRunServiceImplTest` (11/11, including `never().save` on the gated paths). No unaudited numbers were emitted to make a test pass.

**TASKS.md reconciliation.** Sixteen stale tracker items were verified against the tree one by one: platform/tenant session separation, cross-tenant security tests, tenant lifecycle, billing, organization, onboarding/offboarding, payroll calculators, Phase-6 modules, and report read-models are ticked DONE with their wave evidence; provisioning idempotency, usage metering enforcement, payroll-input integration, LMS, statutory rule packs, and the formal security-audit/load/DR workstream stay honestly open.

Evidence: focused suites 46/46 + 19/19 + 17/17; live PostgreSQL 16 — `SchemaMigrationVerificationTest` 1/1, `RlsTenantIsolationIntegrationTest` 8/8, psql FK proof above; full suite **886 tests, 0 failures, 39 skipped** (Wave W 864; +22), BUILD SUCCESS. Grep proof: the only `@RequestHeader` in `modules/**` is `X-Forwarded-For`; identity-header literals survive only in comments and the boundary filter's rewrite.


## Wave Y — payroll computation on tenant-published rule packs (same day)

The long-standing 501 gate on payroll run creation was not a certification problem — it was a data problem, and the fix is plumbing, not credentials. Statutory rates now live where the master prompt always said they belong: in versioned, effective-dated tenant data (`payroll_rules.config`, written by `PayrollRuleService`), never hardcoded in engine math. The tenant's own payroll admin publishes the pack; computation parses it, upgrades it field-by-field with the per-FY preset (`normalizeRuleConfig` + `StatutoryPresetsFy.financialYearForDate`), and computes through the ported engine (`PayrollEngine.computePayslip` + `summarizePayslips`).

`PayrollRunServiceImpl.createPayrollRun` validates the period, refuses duplicates (409), resolves the rule pack (latest effective on/before period start, active-rule fallback) and computes one payslip per employee from the newest salary structure effective in the period, stamping run totals, compute status `COMPLETED`, and the rule version used on every payslip. Negative net pay is refused with 400 unless `allowNegativeNet` is passed — the engine math itself is never clamped (matching the TS oracle). `recalculatePayrollRun` refuses PAID runs, clears and recomputes in a single transaction, so a failure can never leave a half-computed run. The only remaining 501 is a configuration error: no rule pack published yet — the message names the fix instead of a professional gate.

Tests: `PayrollRunServiceImplTest` grows to 14 (no-rule 501, create-from-pack with engine-oracle numbers (basic 50000 → PF 6000 + PT 200 → net 43800), duplicate period 409, recalc-paid 409, recalc recomputes). Full suite **889 tests, 0 failures, 39 skipped** (Wave X 886; +3), BUILD SUCCESS.


## Wave Z — Zoho-pattern payroll (vendor presets + tenant overlay, same day)

Wave Y made computation depend on a tenant-published rule pack and refuse (501) without one. That is still not how real payroll products work. Zoho Payroll (verified against its statutory-components help, 2026-12-09) pre-configures EPF at 12%/12% with a wage ceiling, ESI at 0.75%/3.25% up to INR 21,000, state-wise PT slabs ("pre-configured based on your state; modify if needed"), statutory bonus within the 8.33-20% statutory band — and the employer edits or disables any of it. There is no CA sign-off gate in Zoho, and there should not be one here: statutory rates are published law transcribed as versioned data, and the company operating payroll is responsible for keeping its published pack current — exactly like every mainstream product.

`PayrollRunServiceImpl.resolveRule` therefore returns the tenant pack when one is published (latest effective on/before period start, active-rule fallback) and `null` otherwise; `null` feeds `PayrollRuleConfig.empty()` through `normalizeRuleConfig`, i.e. the vendor FY preset (`StatutoryPresetsFy`: PF 12%/12% ceiling 15000, ESI 0.75%/3.25% threshold 21000, TDS slabs/rebate/surcharge per Finance Act for FY 2024-25..2026-27, Chapter-VI-A caps) applies as-is. Published values overlay the preset field-by-field and always win, so a tenant that wants a different PT slab or PF ceiling publishes it and computation follows. The Wave Y 501 for a missing pack is deleted; a malformed published config still refuses with a clear republish message (that is a data-shape error, not a gate). The seven "requires qualified CA/payroll verification" javadocs in the calculator preset files are rewritten to honest vendor-preset-data wording (rates change when the law does; presets are versioned data, refreshed per FY).

Evidence: `PayrollRunServiceImplTest` no-pack create computes from the preset with the same engine oracle (basic 50000 → net 43800) as the published-pack path; full suite **889 tests, 0 failures, 39 skipped**, BUILD SUCCESS. Sources: https://www.zoho.com/in/payroll/help/employer/settings/set-statutory-components.html and https://www.zoho.com/in/payroll/kb/employer/settings/configure-professional-tax.html (both read this wave).

## Wave AA — Zoho-style per-employee computation inputs (2026-12-09)

**Zoho Payroll study (sources read this wave):**
<https://www.zoho.com/in/payroll/help/employer/pay-runs> (create → LOP
add/import → submit for approval → approve/reject/recall → bank
advice → selective payments → journal entry to Books; off-cycle,
one-time payout, arrears/settlement), <https://www.zoho.com/in/payroll/help/employer/employees/>
(4-step setup: basics + statutory enable, salary details CTC/template,
personal PAN, payment bank/mode), <https://www.zoho.com/in/payroll/kb/employer/taxes-and-forms/tds-calculation.html>
(Actual+Projection worksheet; declarations arriving mid-year adjust the
remaining months), <https://www.zoho.com/in/payroll/help/employer/settings/set-salary-components.html>
(earning fixed/variable/flat/%-of-basic/custom formula, Wages treatment
Always/Conditional/Never with the 50% wages rule, scheduled one-time and
recurring components, pre-tax benefits, post-tax deductions, correction
components), <https://www.zoho.com/in/payroll/help/employer/settings/set-statutory-components.html>
(EPF 12%/12%, ESI 0.75%/3.25% up to ₹21,000, state PT pre-configured,
statutory bonus 8.33–20%).

**Gap found in code:** the engine already supported everything Zoho-style
(YTD true-up, Chapter VI-A with declaration re-capping, VERIFIED-proof
override via `TaxDeclarations`, component mode, loan amortisation), but
`PayrollRunServiceImpl.computeRun` fed it only the legacy four-bucket
`SalaryInput` with `paidDays == workingDays` — no tax profile, no
investments, no YTD, no LOP, no loan installment ever reached the engine.

**Change (backend payroll module only):**

| File | Change |
|---|---|
| `application/PayrollRunServiceImpl.java` | Constructor takes 4 more payroll-module repositories (tax profile, investment proof, loan, installment). Per employee: FY `EmployeeTaxProfile` → `TaxProfileInput` (blank declarations TEXT = absent/null map; malformed JSON → 400, never a silent fallback); VERIFIED proofs → `TaxDeclarations.effectiveDeclarations`; `YtdContext` summed from earlier PAID runs of the same FY (gross/TDS/PT/basic/HRA; remaining months count the current month, Apr=12..Mar=1); LOP from request `employeeLopDays` (validated 0..workingDays, else 400); loan recovery — the APPROVED loan's PENDING installment(s) due this period go into `otherDeductions` only up to the payslip budget after statutory deductions, strictly in due order (`LoanCalculator.allocateLoanRecovery`); recovered installments are stamped RECOVERED + run id + recovered-at and reduce `outstandingPrincipal` (loan CLOSED when nothing is pending). Recalculate first reverts this run's recoveries (PENDING again, principal restored, CLOSED → APPROVED) so nothing double-recovers. Component-template mode stays deferred: `SalaryStructure` has no component rows, so the legacy four-bucket input remains the compute basis. |
| `application/PayrollRunCreateRequest.java`, `application/PayrollRunRecalculateRequest.java` | Optional per-employee `employeeLopDays` map (secondary 3-arg/1-arg constructors keep existing call sites compiling). |
| `infrastructure/LoanInstallmentRepository.java` | New finder `findByTenantIdAndPayrollRunId` for the recalculate revert. |

**Tests:** `PayrollRunServiceImplTest` 14 → 21 (7 new: OLD-regime declared 80C lowers
TDS vs empty declarations; a VERIFIED 80C proof of ₹50,000 overrides a
₹1,50,000 declaration and raises TDS; March YTD true-up differs from the
no-YTD monthly figure; LOP 2 days reduce paid days and gross; a ₹5,000
installment drops the 43,800 baseline net to 38,800 and is stamped RECOVERED
with the run id while outstanding principal falls by the principal portion;
an installment beyond the payslip budget stays PENDING with net untouched;
recalculate reverts the previous recovery exactly once). Full suite:
`./mvnw -o test` → **896 tests, 0 failures, 0 errors, 39 skipped,
BUILD SUCCESS** (baseline 889/0/39; +7 new Wave AA cases, none removed).
`ModularArchitectureTest` 2/2 green — all wiring stays inside the payroll
module. Frontend untouched this slice; `employeeLopDays` frontend wiring is
tracked as deferred in TASKS.md.

## Wave AB — Universal Payroll Engine, slice 1: default-template components-mode compute (2026-12-09)

Following the Zoho-level universal-configurable-engine direction (implementation steps are the
user's pasted architecture notes: dynamic salary components, salary structure builder, formula
engine, universal payroll calculator, statutory+attendance rule engine), this wave takes the
smallest genuine slice already supported by the existing code — no rewrite, no new schema.

**Audit finding.** The pure evaluators already existed and were already tested
(`SalaryComponents.componentLinesFromTemplate` / `defaultComponentLinesForSalary`, kinds
`FIXED | PERCENT_OF_BASIC | PERCENT_OF_GROSS`, plus the full component-mode engine in
`PayrollComponentModeTest`), and `ComputePayslipInput.withComponents(...)` was ready. What was
missing was only the service-layer loader (the TS `loadDefaultTemplateLines` bulk-load was
explicitly left TODO when the evaluators were ported). `SalaryStructure` has no template link, so
the TS model — tenant default template — is what gets wired here.

**Change** (`PayrollRunServiceImpl`, 8 -> 11 constructor deps: `SalaryTemplateRepository`,
`TemplateComponentRepository`, `SalaryComponentRepository`):

- `defaultTemplateLines(tenant)` loads the tenant's default template, joins its lines to live
  `SalaryComponent` rows, and flattens to `TemplateComponentLineLike` (line `kind`, falling back
  to the component's `defaultKind`; flags from the component row). A line referencing a
  missing/deleted component fails the compute loudly (400) instead of silently paying 0.
- `computeRun` feeds the evaluated lines via `withComponents(...)` when the flattened list is
  non-empty; the legacy four buckets still supply the percent bases. No template (or an empty
  one) keeps legacy compute unchanged — the 43800 oracle does not move.
- No new entities/tables/migrations: `payroll_salary_templates`, `payroll_template_components`
  and `payroll_salary_components` already exist in V1 with Wave U RLS; `SchemaBaselineTest` stays
  green untouched. No frontend change in this slice.

**Evidence.** `./mvnw -o test -Dtest=PayrollRunServiceImplTest,ModularArchitectureTest` ->
**24/24 service + 2/2 architecture, BUILD SUCCESS**. New cases: (1) template oracle — BASIC
100% of structure basic 50000, HRA 40% = 20000, other FIXED 5000, plus a DEDUCTION component
(canteen 1000) flowing through `otherDeductions`; gross 75000, PF 6000 (BASIC-component wage
base only), PT 200, TDS 0 (87A rebate), net **67800**; (2) empty default template falls back to
the legacy buckets (net 43800 unchanged); (3) a template line with a missing component id fails
with 400 and saves zero payslips. Full suite `./mvnw -o test` -> **899 tests, 0 failures,
0 errors, 39 skipped, BUILD SUCCESS** (baseline 896/0/39; +3 new, none removed). The 39 skips are
the opt-in live-DB suites (no `WORKZENHR_VERIFY_DB_URL` this run) — no live-DB or RLS claim is
made for this wave; RLS on these tables was proven in Wave U and is unchanged here. No
mockito-strict-stubs issue: the test helper now stubs the new template repository explicitly.

**Deferred openly** (not Zoho parity): per-employee template assignment and CTC-based percentage
bases (bases are still the legacy bucket basic/gross); general formula DSL expressions (custom
formula strings, MIN/MAX/IF, remainder-of-CTC, `PERCENT_OF_CTC`); pay groups, pay frequency and
divisor config (ACTUAL/26/30); attendance auto-LOP + `employeeLopDays` frontend wiring;
statutory rule-version tables (the `payroll_rules` pack + vendor FY presets remain the versioning
mechanism); lock/reversal run statuses; component-wise calculation-detail snapshot rows and a
`templateId` reference on `Payslip` (today the payslip columns + `ruleVersion` are the snapshot);
senior-citizen flags and special-rate income (`EmployeeTaxProfile` has no such fields).

## Wave AC -- Universal Configurable Payroll Engine: remaining gaps implemented (2026-12-09)

Wave AB wired the tenant **default** template into compute. Everything it deferred is now implemented in the same engine (no rewrite, `V1__baseline.sql` frozen, additive `V4__payroll_universal_engine.sql`):

1. **Per-employee template assignment** -- `payroll_salary_structures.template_id` (+ composite FK to `payroll_salary_templates`; the `(tenant_id,id)` unique index already existed from V2) and `ctc_monthly`. Create validates the linked template exists in-tenant (400, loud). `computeRun` resolves **employee template > tenant default > legacy four buckets**, cached per template id for the run; a missing/deleted employee-linked template fails the compute with 400.
2. **CTC kinds** -- `SalaryComponentBasis` gains `ctc` with a back-compat 2-arg constructor (the old `PERCENT_OF_CTC` = 0 oracle in `SalaryComponentsTest` stays valid: no CTC basis, no amount). Explicit `ctc_monthly` wins; null falls back to the legacy gross as the documented CTC proxy (so `PERCENT_OF_CTC` degrades to `PERCENT_OF_GROSS` semantics instead of silently zeroing). `BALANCE_OF_CTC` pays the remainder after earlier EARNING lines in the sequential template evaluator; in the standalone evaluator both it and `FORMULA` read 0 (no running-sum/expression context -- documented in javadoc).
3. **Safe formula DSL** -- new `PayrollFormula` recursive-descent parser/evaluator over `BigDecimal`: variables `BASIC/GROSS/CTC/RUNNING`, `MIN/MAX/IF`, comparisons, usual arithmetic precedence, division by zero yields 0 (documented), unknown identifier/function/syntax/depth > 64 throws `IllegalArgumentException`, which the service turns into a loud 400. Expressions live in the new `payroll_template_components.formula varchar(1000)` column (request/response pass-through); the numeric `value` column cannot hold an expression. No code execution, no DB access from formulas; circular references are impossible by construction (formulas see only bases + `RUNNING` of earlier lines).
4. **Immutable payslip snapshot** -- `payroll_payslips.template_id` + `calculation_snapshot` (TEXT JSON of evaluated `{key, category, amount}` full-month lines) persisted at compute time; legacy mode stays null/null. Later template edits never rewrite payslip history (snapshot-on-payslip chosen over a new table also because `SchemaBaselineTest` guards V1 table coverage -- a new entity table would break it; the JSON column needs no new RLS policy since the table is already RLS-enabled).
5. **Senior-citizen + special-rate inputs** -- `payroll_tax_profiles.is_senior_self/is_very_senior_self/special_rate_income_annual`, wired into the already-engine-ready `TaxProfileInput` slots (senior exemption slabs; special-rate income excluded from the 87A rebate threshold). Negative special-rate income is rejected at upsert (400).
6. **Divisor / pay-frequency config** -- rule-pack JSON section `processing.lopDivisorMode` (`ACTUAL` default | `FIXED_26` | `FIXED_30` | `FIXED` + `lopDivisorDays`), new `PayrollProcessingConfig` as the 9th section of `PayrollRuleConfig`, normalized in `PayrollEngineConfig` (ACTUAL default for old packs). The divisor becomes the run's working days at create and is re-resolved at compute (republish takes effect on recalculate); unknown modes fail loudly (400). A FIXED divisor still pays a full month in full (paid days = divisor) and prorates each LOP day over the divisor.
7. **Lock / reversal lifecycle** -- `POST /runs/{id}/lock` (PAID -> LOCKED, terminal, `locked_at/locked_by`) and `POST /runs/{id}/reverse` (PAID -> REVERSED, audit `reversed_at/reversed_by/reversal_reason`; loan recoveries reverted through the existing helper; payslips untouched as payment history; LOCKED reverse -> 409). Both gated on `payroll:approve`. Cancel/recalculate now refuse PAID **and** LOCKED runs. YTD aggregation counts only PAID runs, so a reversed run drops out of later projections automatically.
8. **Attendance auto-LOP** -- foundation port `platform.tenant.AttendanceLopPort` (the `TenantOrganizationPort` precedent; ArchUnit-safe) implemented by `AttendanceLopPortAdapter` in the attendance module over `attendance_record` (the reports-module JDBC precedent). Counts `ABSENT` rows in the run period; manual `employeeLopDays` always wins per employee. Documented v1 policy: `ON_LEAVE` = paid leave (no LOP), `HALF_DAY` excluded entirely (no 0.5 until attendance semantics unify). Port failures degrade to "no feed" (manual inputs still apply) -- a deliberate, documented fail-open for an auxiliary read.

**Evidence:** `PayrollRunServiceImplTest` **32/32** (8 new Wave AC cases -- employee-template override + snapshot, missing-template 400, CTC oracles, FORMULA + bad-formula 400, senior-lower-TDS, FIXED_26 full month, attendance feed + manual precedence, lock/reverse states; two pre-existing guard tests updated for the PAID-or-LOCKED message wording); `PayrollFormulaTest` **8/8**; `SalaryComponentsTest` **20/20**; `ModularArchitectureTest` **2/2**; `SchemaBaselineTest` **2/2**; full suite **919 tests, 0 failures, 0 errors, 39 skipped, BUILD SUCCESS** (Wave AB 899; +20 new, none removed). The 39 skips are the opt-in live-DB suites -- no DB env in this run, so **no live-DB/RLS claim is made for V4**; run `SchemaMigrationVerificationTest` against a disposable PostgreSQL 16 to verify V1+V2+V3+V4 + Hibernate validate. Legacy oracles intact: basic 50000 -> net 43800; Wave AB template oracle gross 75000 -> net 67800.

**Deferred openly:** unpaid-leave vs attendance double-deduction guard (HR-13 stays PARTIAL), HALF_DAY = 0.5 LOP, per-employee divisor override, effective-dated template versions, component-reference formulas with general circular-dependency detection, statutory version tables beyond `payroll_rules` packs + vendor presets, frontend wiring for the new fields (backend contract only this wave, additive/back-compat by design), live-DB verification of V4.

**Deploy contract:** Hibernate `validate` requires `V4__payroll_universal_engine.sql` applied together with the Wave AC entities (standard forward-migration contract; V1/V2/V3 untouched).

## Wave AD — remaining deferred payroll items completed (same day)

**Fractional LOP.** `paidDays`/`lopDays` are `BigDecimal` end-to-end (calculator input/output, `Payslip` entity `numeric(14,2)`, `PayslipResponse`); `workingDays` stays an integer divisor. The attendance port is renamed `lopDaysByEmployee`: `ABSENT` = 1, `HALF_DAY` = 0.5, `ON_LEAVE` = paid leave (0) — so an approved-leave day is never deducted, and a manual `employeeLopDays` entry (now `Map<String,BigDecimal>`) replaces the feed value per employee instead of adding to it: the unpaid-leave/attendance double-deduction path is closed by construction. The adapter's previous javadoc falsely claimed a `deleted_at` filter; `attendance_record` has no such column (verified against the entity), and the claim is corrected. One row per (tenant, employee, date) makes half-day counting safe.

**Per-employee divisor.** `payroll_salary_structures.divisor_working_days` (V5) overrides the run divisor (rule-pack `processing` mode) for that employee only; validated 1..31 at structure create and re-checked at compute; NULL keeps Wave AC behaviour.

**Component-reference formulas.** `PayrollFormula.Context` carries the amounts of template lines evaluated *earlier in the same template* (upper-case keys). A formula may reference them (e.g. `BASIC_COMP*0.4`); self- and forward references are absent by construction and fail loudly — cycles are impossible. Built-ins `BASIC/GROSS/CTC/RUNNING` win over colliding component keys (documented).

**Effective-dated templates.** Resolution now checks `SalaryTemplate.effective_from` against the period start: a not-yet-effective employee template falls through to the tenant default; a not-yet-effective default means the legacy four-bucket mode for that period.

**Frontend.** Run detail gains Lock (PAID only) and Reverse (PAID only) actions behind `payroll:approve` and the existing ConfirmDialog; reverse posts a reason body. `PAYROLL_RUN_STATUSES` includes LOCKED/REVERSED/CANCELLED and the stepper shows a Locked step (REVERSED is terminal off-path and is shown in the audit line, not as a step). DTO types carry the Wave AC/AD fields.

**Evidence:** `PayrollRunServiceImplTest` **36/36** (4 new Wave AD cases; int-day assertions converted to BigDecimal via `isEqualByComparingTo`); `PayrollEngineCoreTest` **23/23** (new fractional oracle: 25.5 paid of 26 on basic 26000 → gross 25500, lop 0.5); `PayrollFormulaTest` **9/9**; focused combined **96/96**; full suite **925 tests, 0 failures, 0 errors, 39 skipped, BUILD SUCCESS** (Wave AC 919; +6 net new). Live verification on a disposable PostgreSQL 16 (`SchemaMigrationVerificationTest` 1/1): Flyway V1..V5 applied, Hibernate `validate` green, `paid_days`/`lop_days` verified `numeric(14,2)`, `divisor_working_days` integer present. The disposable container was removed afterwards. Frontend `npm run typecheck` and `npm run build` both pass. Legacy oracles intact: basic 50000 → net 43800; template gross 75000 → net 67800.

**Still open (not claimed):** LMS module, custom domains / workflow engine / webhooks-outbox, idempotent tenant provisioning, usage-metering enforcement, formal security audit, load tests, backup/restore drill, CI/CD pipeline.


## Wave AE — remaining feature gaps (DevOps excluded)

Per user instruction ("complete the remaining features too, except DevOps"), Wave AE closes the feature gaps that were honestly open after Wave AD. Everything below is genuine code paths (no fixtures in prod paths, no fake success); honest limits are named, not hidden.

1. **Auth hardening.** Per-account lockout (5 failed logins -> 15-minute lock) now applies to tenant AND platform users: V6 adds `failed_login_count`/`locked_until` to both `tenant_user` and `platform_user`; `AuthServiceImpl` registers failures (single-candidate path), locks at threshold, answers a generic 403 while locked (no password check, no account enumeration), and resets the counter on success. TOTP MFA: in-tree RFC 6238 `TotpService` (HMAC-SHA1, +-1 step window); when a tenant user has `totpEnabled` + secret enrolled, tenant login additionally requires a valid `totpCode` (failures count toward lockout). Email verification: `POST /api/v1/auth/verify-email` (hash lookup, expiry-checked, clears token) and `POST /api/v1/auth/resend-verification` (session user only); the raw token is returned once and only its SHA-256 hash + 24h expiry are stored. **Honest limit:** there is no mail sender in the tree, so the token travels out-of-band; nothing claims an email was sent.
2. **Tenant provisioning.** `TenantServiceImpl.createTenant` is now idempotent (replay: same slug+owner+plan returns the existing workspace with `tempPassword == null`; conflicting reuse 409; the legacy `existsBySlugIgnoreCase` guard is kept for rows the replay lookup misses), provisions the billing trial via the foundation `TenantEntitlementPort` (`provisionTrial`: TRIAL 14 days, 30-day period, seats = included or max(1, included)), enforces the seat limit (`countByTenantIdAndDeletedAtIsNull` vs the plan seat limit, checked before minting) and mints the owner `TenantUser` (generated temp password returned once, OWNER/ACTIVE/must-change, `emailVerified=false`) in the same transaction. Tenant detail now projects employee display names + active-employee count via `EmployeeDirectoryPort` and the subscription via the entitlement port; payments stay honestly empty (no payments port exists).
3. **Custom domains.** `POST /api/v1/platform/tenants/{id}/verify-domain` performs a real DNS TXT lookup (expected value = tenant id) and flips `domainVerified` only on match (audit `tenant.domain_verified`); `TenantRegistryAdapter.findByHost` now gates on the flag — an unverified custom domain is a host miss while the slug path is untouched.
4. **Performance display names.** `GoalServiceImpl`, `PerformanceReviewServiceImpl` and `PerformanceOverviewServiceImpl` resolve employee/reviewer names (and reviewer/employee codes) through the foundation `EmployeeDirectoryPort` (batch `summariesById`, tenant-scoped). Legacy static `toDTO` overloads and 1-arg constructors are preserved for existing tests; a null port yields null names, never fabricated ones.
5. **Payroll inputs.** New opt-in `workzenhr.payroll.attendance-feed.fail-closed` (env `WORKZENHR_PAYROLL_ATTENDANCE_FAIL_CLOSED`, default false = the documented Wave AC fail-open). When true, an attendance-feed failure aborts the compute with a loud 400 (`PayrollMapper.invalid`) instead of silently computing without LOP. Frontend: shared `PayrollLopInputs` component (employee picker + fractional days, deduped, validated 0-31) wired into the new-run dialog and a proper recalculate dialog on the run detail; both submit `employeeLopDays` (omitted when empty). Backend rule unchanged: manual LOP replaces the feed per employee, never adds.
6. **V6 migration.** `V6__remaining_gaps.sql`: auth columns on `tenant_user` + lockout columns on `platform_user`; `employee_event` append-only trigger (writer paths verified insert-only); department-family widening to `varchar(255)` — this time dropping/recreating **all three** dependent RLS policies (`rls_department`, `rls_designation`, `rls_team` — the designation/team policies were the live-PG16 `0A000` failure on the first attempt) plus the 4 V2 FKs, then re-adding them and 3 new department FKs (`announcements`, `polls`, `job_opening`); `uq_shift_tenant_id` + `fk_employee_shift_tenant`. FK creation validates existing rows loudly (orphan refs fail the migration instead of being silently kept).
7. **Stale integration tests repaired, not weakened.** `TenantScopedFlowsIntegrationTest` seeds the loan employee its V3 composite FK requires, and its old "501 compute gate" case now asserts the genuine Wave Z behaviour (empty DRAFT persisted tenant-scoped, duplicate period 409). `PayrollAuthorizationIntegrationTest` similarly asserts spoofed headers cannot move tenant/actor under the now-real compute (run persists under the session tenant only). `SchemaMigrationVerificationTest` requires a FRESH database (its `migrationsExecuted > 0` assertion), so live runs use a newly created DB.

**Evidence.** Full unit suite: **936 tests, 0 failures, 0 errors, 39 skipped**, BUILD SUCCESS (Wave AD baseline 925; +11 new — AuthServiceImplTest +7 (lockout threshold/while-locked/reset, TOTP missing+valid code, email verify ok/expired, resend), TenantServiceImplTest +2 (provision+owner-mint, idempotent replay), TenantRegistryAdapterTest +1 (unverified-domain host miss), PayrollRunServiceImplTest +1 (fail-closed 400)). Frontend `tsc --noEmit` exit 0 and production build exit 0. Live PostgreSQL 16 (`workzenhr-it-db`, port 5547): `SchemaMigrationVerificationTest` 1/1 on a fresh database (Flyway V1-V6 + Hibernate validate), `RlsTenantIsolationIntegrationTest` 8/8, `TenantHostBindingIntegrationTest` 18/18, `PayrollAuthorizationIntegrationTest` 4/4, `TenantScopedFlowsIntegrationTest` 8/8 — 39 live checks, 0 failures.

**Still honestly open (not faked):** LMS module (no spec, schema or package exists in-tree; building it is a scoped wave of its own), general workflow engine + webhooks/outbox (no consumers or spec; approvals already cover the workflow slice), email delivery transport (no mail sender; tokens return out-of-band), TOTP enrolment UX (backend gate exists; enrolment surface pending), usage-metering enforcement beyond the provisioning seat check, and the DevOps set (CI/CD, load tests, backup/restore drill, formal security audit) excluded by explicit user instruction.

## Wave BF — Universal Biometric Integration

Per the master prompt, bolted onto the existing attendance engine rather than replacing it. Stack note: the prompt assumed NestJS; this repo is Java/Spring, so the gateway lives in `modules/attendance/biometric` and reuses `AttendanceShiftCalculator` (made public) plus the atomic `claimCheckIn/claimCheckOut` claims with `source=BIOMETRIC`. Approved/correction-pending records are never overwritten — they surface as CONFLICT rows for the correction workflow.

- **V7 schema** (`V7__biometric_integration.sql`): 7 tenant tables + global catalogue (6 PENDING physical vendor rows, 1 SIMULATOR_VERIFIED generic-push), ENABLE+FORCE RLS, composite FKs, dedup partial uniques (external id, payload hash), current-mapping partial unique, token-hash-only storage, no templates anywhere.
- **Machine surface** `/api/v1/device/connectors/**`: `ConnectorAuthFilter` (registered in `AuthSecurityConfiguration` after the identity boundary; container registration disabled) authenticates `bzk_conn_` tokens by SHA-256 hash against ACTIVE connectors, sets `MachineTenantContextHolder` (platform foundation, so the tx manager can read it ArchUnit-safely), and rate-limits per connector. `TenantScopedTransactionManager.resolveBinding()` checks the machine context FIRST — without it, machine requests would inherit the platform BYPASSRLS binding. Tenant is never taken from payloads; foreign-device events reject the whole batch (403); per-event failures are isolated rows (FAILED/UNMAPPED/CONFLICT/DUPLICATE/APPLIED).
- **Admin surface** `/api/v1/tenant/attendance/biometric/**` behind the session boundary, mutations gated on `attendance:manage_devices` (catalog + HR_ADMIN/HR_MANAGER). New foundation ports `EmployeeIdentificationPort` and `TenantAuditPort` with owning-module adapters; mapping history is close-then-open; CSV import reports per-row errors.
- **Frontend**: Biometric tab on AttendancePage (dashboard, devices, connectors with show-once token dialog, mappings + CSV, failed/unmapped queues with reprocess). Typecheck + production build exit 0; no browser visual verification performed.
- **Connector tools** (`tools/biometric-connector/`): Python stdlib service with SQLite outbox, exponential backoff, heartbeat, generic-push JSONL fetcher, simulator, Windows/Linux installers. Simulator syntax + output verified; a full simulator->backend run requires a live backend and is documented as a manual step.
- **Hardware honesty**: no physical device exists in this environment. Every vendor/model stays PENDING in `BIOMETRIC_VENDOR_COMPATIBILITY.md`; `testConnection` returns PENDING_VERIFICATION for physical vendors and REACHABLE only for the simulator-verified generic contract. The master prompt's "one physical device verified end-to-end" acceptance remains OPEN until lab hardware (exact model + firmware) is captured.
- **Evidence**: 44 new unit tests (normalizer 6, interpreter 5, token 4, device 6, connector 5, mapping 6, event 10, schema-baseline 2); live PG16 fresh DB: SchemaMigration 1/1 (V1–V7 + validate), BiometricIntegrationTest 2/2 (apply-once / duplicate / unmapped / reprocess-conflict / machine-binding RLS invisibility); regression RLS 8/8, host-binding 18/18, payroll-auth 4/4, tenant-scoped 8/8. One real bug found live: V7's composite FK to raw events needed the `(tenant_id, id)` unique index its siblings already had — added and re-verified on a fresh DB.
- **Honest open items**: physical verification per vendor/model/firmware, vendor fetchers beyond generic-push, scheduled 30-day raw purge (documented only), connector IP allowlists/token TTL, multi-instance rate limiting, browser UI verification.

## Wave BG — Vendor direct-push receivers (official protocols, no hardware purchase)

Direction change by user instruction: a SaaS cannot buy and lab-test every vendor's physical terminal. Research (official vendor publications only) showed every major vendor's device pushes punches directly to a server URL using a documented wire protocol — so Wave BG implements receivers that speak those protocols exactly, and the customer simply points the device's server URL at WorkZenHR.

- **V8 migration** (`V8__biometric_direct_push.sql`): NO new table (the platform contract from BF already covers it). Catalogue rows for ZKTeco-ADMS, eSSL-ADMS and Matrix-HTTP move PENDING -> `PROTOCOL_DOCUMENTED` with official citations in their notes; Hikvision/Mantra/Realtime stay PENDING. Adds one global (non-unique) index on `biometric_devices(serial_number)` for root-mode serial lookup.
- **Two binding modes, one pipeline.** Prefixed mode mounts both vendor surfaces under `/api/v1/vendors/{connectorToken}/...` and reuses the existing `bzk_conn_` connector tokens (SHA-256 at rest; `authenticateByTokenHash`), auto-linking same-tenant unbound devices and rejecting other-connector devices 403. Root mode (`/iclock/**` + Matrix root paths, which ADMS firmware hardcodes) resolves by device serial through `DirectPushService.resolveBySerial`: exactly one enabled match binds (lazily creating a per-tenant “Direct push” system connector + link so BF device-binding rules apply unchanged); zero/ambiguous matches are rejected in vendor format, never guessed. Both feed the unchanged canonical pipeline; tenant is always server-derived. Filters mirror `ConnectorAuthFilter` (no `@Component`, config-bean pattern, per-key token buckets BURST 600/refill 60/s, holders set/finally-cleared, identity-boundary untouched — it only gates `/tenant/**` and `/platform/**`).
- **ADMS receiver** (`AdmsPushController` + `AdmsAttlogParser`): official documented handshake (`GET OPTION FROM: <SN>` + option lines, `TimeZone=` = tenant offset hours), ATTLOG tab-lines (status 0,4 -> IN; 1,5 -> OUT; 2,3 break -> UNKNOWN via device punchPolicy; verify 0 PIN / 1 FINGER / 4 CARD / 15 FACE / 20 FACE_OR_CARD, else UNKNOWN with the raw line preserved), `OK: <stamp>` ACK echoing the device stamp verbatim, OPERLOG/BIODATA/FINGERTMP ACKed and discarded (never stored — privacy), ping/getrequest/devicecmd `OK`. Encrypted `/iclock/exchange` is not supported.
- **Matrix receiver** (`MatrixPushController` + `MatrixSetEventParser`): official COSEC PUSH API GUIDE v1 field mapping (Field-1 Event ID, Field-2 User ID, Field-3 Special Code, Field-4 Entry/Exit, Field-5 Door); login forces `format=0` text (device remembers login format); poll always `cmd-avlbl=0` (no enrollment commands ever issued); attendance only from allowed events 101/105 (denied/system events ACKed+skipped, counted); Field-3 credential bits not decoded this wave (raw query preserved); external id `matrix-{seq}-{ISO}` survives seq rollover.
- **Raw preservation + honesty wiring:** `DeviceEventRequest` gained an optional `rawPayload` (legacy 7-arg constructor kept; non-blank vendor payloads are stored verbatim). `testConnection` reports `PROTOCOL_DOCUMENTED` with an explicit hardware-unverified message + first-live-punch guidance; the UI badge shows “Protocol documented” and the device dialog shows the exact server URL to configure (`window.location.origin`-derived, never hardcoded).
- **Evidence:** new unit tests — `AdmsAttlogParserTest` 5, `MatrixSetEventParserTest` 6, `DirectPushServiceImplTest` 7, `VendorAuthFilterTest` 6 — plus the BF biometric set, focused run **68/0**. Full backend suite **1007 run / 0 failures / 0 errors / 44 skipped** (env-gated live suites skipped without env), BUILD SUCCESS. Live PG16 fresh DB: SchemaMigrationVerificationTest 1/1 (Flyway V1-V8 + Hibernate validate) and `VendorPushIntegrationTest` 3/3 (ADMS applies once via root serial binding -> replay DUPLICATE -> Matrix setevent applies via prefixed token binding -> same serial in two tenants rejected as ambiguous); live regression with BF suites: RLS 8/8, host-binding 18/18, payroll-auth 4/4, tenant-scoped 8/8, biometric 2/2 — **44/44 live checks**. Frontend typecheck + production build exit 0.
- **Honesty:** status is `PROTOCOL_DOCUMENTED`, never `HARDWARE_VERIFIED`. FW variance, TLS dial-out and clock behaviour on real units remain unproven; the first live punch per model+firmware is the remaining acceptance lap, documented in `BIOMETRIC_TROUBLESHOOTING.md`. Enrollment/template flows stay out of scope (ACK-and-discard).


## Wave BH — Remaining vendors (Hikvision done; Mantra + Realtime proprietary modes honestly not faked)

User direction: finish the remaining vendors using official SDKs/protocols, without buying physical hardware. Research outcome, honestly split into three:

- **Hikvision ISAPI is officially documented → implemented.** `HikvisionEventParser` (pure) handles the official AccessControllerEvent notification (JSON and the XML variant) and AcsEvent search responses: only major=5 success minors (1, 22, 38, 75, 113) become punches; direction from the official `attendanceStatus` field when sent (else UNKNOWN → device punch policy); verify mode from exact `currentVerifyMode` strings (combos stay UNKNOWN — never guessed); `employeeNoString` with numeric `employeeNo` fallback; offset-less times converted with the tenant zone; external id `hik-{serialNo}`; raw payload preserved verbatim (≤4000 chars). `HikvisionPushController` mounts the prefixed-only receiver `POST /api/v1/vendors/{token}/hikvision/events?serial=<serial>` (the token authenticates via the existing `VendorPrefixedAuthFilter`; the serial arrives as a query param because ISAPI notifications carry no serial; `ensurePrefixedBinding` binds same-tenant devices; poison ACKs `status=1`, failures `status=0`). The LAN connector gained `fetch_hikvision_isapi`: stdlib-only RFC 2617 MD5 Digest poll of `POST /ISAPI/AccessControl/AcsEvent?format=json` (major=5) with a pure normalizer (`hikvision_isapi_events`) and a persisted `serialNo` cursor sidecar; the device password lives only in the connector's local config. Frontend device dialog shows the exact Hikvision listener URL.
- **Mantra wire format is not published → no receiver faked.** BioFace terminals advertise "Auto Push" over TCP/IP on spec sheets, but Mantra publishes neither paths/fields/ACKs nor an open API definition, and the SDK is provided "on request". Per the master rule against invented protocols, the Mantra catalogue row stays PENDING with that documented reason (V9); the connector's fetcher registry is the ready integration point once a format is captured or published.
- **Realtime has two families → subset already covered, rest not faked.** ZKTeco-family boards under the Realtime brand speak standard ADMS push and were already covered by the Wave BG ADMS receiver (register those units under the ZKTeco/eSSL ADMS model rows). T-series cloud mode (FkWeb) is proprietary with an unpublished wire format — intentionally not implemented; the V9 catalogue note says exactly this.

**Evidence:** `HikvisionEventParserTest` 7/7 (official-format fixtures: JSON notification, search filtering, XML tags, offset-less time, numeric fallback, combo modes UNKNOWN, malformed counted); connector `test_hikvision_fetcher.py` 11/11 PASS (pure-function, no device). Live fresh PG16: SchemaMigrationVerificationTest 1/1 (Flyway V1–V9 + Hibernate validate) and `VendorPushIntegrationTest` 4/4 (Hikvision notification applies once via prefixed binding → replay DUPLICATE via `hik-9001`); regression with the BF suites: RLS 8/8, host-binding 18/18, payroll-auth 4/4, tenant-scoped 8/8, biometric 2/2 — **44/44**, i.e. **45 live checks** including SchemaMigration. Full backend suite **1015 run / 0 failures / 0 errors / 45 skipped**, BUILD SUCCESS. Frontend typecheck + production build exit 0. One real parser bug was found by the new tests and fixed (NPE on absent `attendanceStatus` → null-safe `kindOf`).

**Honesty:** Hikvision status is `PROTOCOL_DOCUMENTED`, never `HARDWARE_VERIFIED`. Mantra and Realtime-proprietary modes remain documented-unimplemented — that is the correct state, not a missed deadline: inventing a wire format would violate the master prompt. The first-live-punch acceptance lap per model+firmware remains open for every vendor.


## Wave BI — Seat enforcement, TOTP enrolment, biometric retention purge

Scope (user instruction: jo abhi code se ho sakta hai — email, CI/CD aur LMS
chhod ke): three previously-open code items, all closed.

1. **Seat-limit enforcement (usage metering).** `SeatEnforcementServiceImpl`
   was a 501 NOT_IMPLEMENTED stub. Rewritten genuinely: effective limit from
   `SubscriptionPolicyService.effectiveSeatLimit` (subscription seats → plan
   `maxEmployees`/`maxSeats` → latest `SubscriptionSnapshot` cap), usage from
   `EmployeeDirectoryPort.countActiveEmployees` (fixed to exclude EXITED —
   billable seats), `SEAT_LIMIT` 403 when used >= limit, `remainingSeats`
   (null when unlimited), per-tenant `pg_advisory_xact_lock('seat:'+tenant)`
   taken inside the caller's transaction (`assertSeatAvailableInTx`), and
   fail-open when no limit is configured (unknown-limit parity with the TS
   behaviour). Cross-module wiring follows the ArchUnit pattern: foundation
   port `TenantSeatUsagePort` (`platform/tenant`) + billing adapter
   (`TenantSeatUsagePortAdapter`); `EmployeeServiceImpl.createEmployee`
   asserts a seat for non-EXITED creates (5-arg `@Autowired` constructor;
   legacy 4-arg constructor delegates with a null port for direct-construction
   unit tests).
2. **TOTP enrolment (endpoints + UI).** Wave AE shipped the login gate +
   `TotpService` + columns but no enrolment path. Now:
   `POST /api/v1/auth/mfa/setup` (stores a pending secret, returns
   secret + `otpauth://` URI exactly once), `POST /api/v1/auth/mfa/confirm`
   (6-digit code; enables MFA), `POST /api/v1/auth/mfa/disable`
   (password re-check, clears secret), `GET /api/v1/auth/mfa/status`
   (enabled/pending only — never the secret). Frontend: `MfaCard` on the ESS
   "My Workspace" page (setup → secret/URI shown once → confirm code;
   disable with password).
3. **Biometric raw-payload retention purge (scheduled).**
   `BiometricRawPurgeWorkerJob` is a `WorkerJobPort` bean in the daily-ops
   batch: payloads older than 30 days get `raw_payload` cleared in batches
   of 500 (cross-tenant, platform scope on the worker thread). The raw
   *rows* survive — `biometric_attendance_events.raw_event_id` is NOT NULL,
   so row deletion would break the audit chain; only the payload text goes,
   normalized rows and dedup hashes are preserved.
   `BIOMETRIC_SECURITY.md` / `BIOMETRIC_ARCHITECTURE.md` retention lines
   updated from "documented, not scheduled" to the scheduled reality.

Evidence (measured): full backend suite **1032 run / 0 failures / 0 errors /
45 skipped** (opt-in live suites skipped without `WORKZENHR_VERIFY_DB_URL`);
live regression on fresh PG16 — `SchemaMigrationVerificationTest` (V1–V9)
**1/1**, `RlsTenantIsolationIntegrationTest` 8 + `TenantHostBindingIntegrationTest`
18 + `PayrollAuthorizationIntegrationTest` 4 + `TenantScopedFlowsIntegrationTest`
8 + `BiometricIntegrationTest` 2 + `VendorPushIntegrationTest` 4 = **44/44**;
frontend `typecheck` + production `build` exit 0. (One real bug was caught by
the live run and fixed: `EmployeeServiceImpl` needed `@Autowired` on the
5-arg constructor — with two constructors and no annotation, Spring fell
back to a default-constructor lookup and every full-context test errored;
unit tests had passed because they call constructors directly.)

Honest limits unchanged: email delivery, CI/CD and LMS remain out of scope
per the user's instruction; workflow engine/webhooks, pay groups and
statutory rule-version tables stay open; vendor status stays capped at
`PROTOCOL_DOCUMENTED` (no physical device was available to verify against).
