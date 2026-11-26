# Implicit contracts — now explicit

This file records the behaviours the codebase relies on but which used to be
invisible: things that worked only because of a convention, a duplicated list,
a framework default or an ordering accident. Each entry says where the rule
lives now and how it is enforced, so nobody has to rediscover it from a bug.

Anything listed here is **load-bearing**. Changing it requires changing the
enforcement too.

---

## 1. Tenant isolation allowlist

- **Where:** `apps/web/src/lib/db.ts` — `TENANT_OWNED_MODELS`.
- **Rule:** every model with a `tenantId` field must be in that set, or in the
  documented platform-database exemption list
  (`Subscription`, `Payment`, `PaymentOrder`, `OtpCode` — written by webhooks,
  platform admin and pre-auth OTP flows that have no tenant context).
- **Enforced by:** `tests/implicit-contracts.test.ts` (IMPLICIT-01) reads
  `prisma/schema.prisma` and fails when a model gains `tenantId` without being
  covered.
- **History:** `AttendanceCorrection` shipped without being listed, so bulk
  queries against it were not tenant-guarded.

## 2. Dev schema ⟷ production schema parity

- **Where:** `prisma/schema.prisma` (SQLite) and `prisma/schema.postgres.prisma`
  (PostgreSQL, snake_case, native enums).
- **Rule:** identical model and field names; only `@map` names and enum typing
  differ. Two schemas are maintained by hand, so drift is possible.
- **Enforced by:** IMPLICIT-02 (model + field level comparison). It already
  caught a missing `Plan.modules` column in the production schema.
- **Consequence:** enum-like `String` fields are validated by Zod, never by the
  dev database — an invalid value passes tests and fails in production.

## 3. JSON columns

- **Where:** `apps/web/src/lib/server/json.ts`.
- **Rule:** JSON stored in TEXT columns is read with `readJson` /
  `readJsonArray` (fail-soft, with a fallback) or `parseJsonStrict` (fail-hard,
  for signed webhooks and security decisions). `JSON.parse` is not used in API
  routes at all.
- **Enforced by:** IMPLICIT-04 asserts no route contains `JSON.parse(`.
- **Why:** before this, one malformed row turned a dashboard — or the attendance
  punch path — into a 500.

## 4. Request lifecycle and auth cache

- **Where:** `apps/web/src/lib/server/api.ts` — `route()`, `cachedAuth()`.
- **Rule:** auth is resolved at most once per `Request`; the cached promise is
  never mutated during a request.
- **Failure distinction:** an auth **backend** failure (DB unavailable) is thrown
  as `AuthBackendError` and answered with `503 AUTH_BACKEND_UNAVAILABLE`; a
  missing/expired session is `401 UNAUTHENTICATED`. The two were previously
  indistinguishable (both 401), so outages looked like mass logouts.

## 5. CSRF posture

- **Where:** `assertSameOrigin()` in `apps/web/src/lib/server/api.ts`.
- **Rule:** mutating requests are origin-checked **when** `Origin`/`Referer` are
  present. Non-browser clients (mobile app, integrations) omit them by design.
  Their protection is `httpOnly` + `SameSite=lax` cookies.
- **Constraint:** never set `SameSite=none` without adding a token-based CSRF
  scheme. IMPLICIT-10 asserts the string does not appear.

## 6. Permissions imply modules (billing gate)

- **Where:** `PERM_MODULE` in `apps/web/src/lib/plans.ts`, consumed by
  `requireTenant()`.
- **Rule:** a permission listed there also enforces the tenant's plan module.
  A permission that is *not* listed fails **open** — that is the dangerous
  default, so any new gated permission must be added to the map.
- **Exposed as:** `PERM_MODULE_KEYS`, asserted by IMPLICIT-03.

## 7. Employee scope

- **Where:** `employeeScope()` + `employeeScopeWhere()` + `scopeAllows()` in
  `apps/web/src/lib/server/authorization.ts`.
- **Rule:** `null` means "the whole organisation", `[]` means "nobody". A raw
  scope must never be spread into a where clause; `employeeScopeWhere()` is the
  single place the distinction is resolved.
- **Enforced by:** IMPLICIT-07 forbids the old inline ternary.

## 8. Roles

- **Where:** `apps/web/src/lib/roles.ts`.
- **Rule:** one named set per intent (`HR_ROLES`, `MANAGER_ROLES`,
  `ORG_ATTENDANCE_ROLES`, `PAYROLL_STAFF_ROLES`, `SENSITIVE_EMPLOYEE_ROLES`,
  `LEAVE_ADMIN_ROLES`, `WORKFORCE_VIEW_ROLES`). Routes import them; they do not
  declare literal arrays. The 26 hand-written copies had already drifted.
- **Enforced by:** IMPLICIT-08.

## 9. Business dates

- **Where:** `localNow()`, `addDaysISO()` in `apps/web/src/lib/time-ist.ts`.
- **Rule:** "today" is the tenant's date (`Tenant.timezone`), never the server's
  UTC date. For IST, UTC dates are a day behind between 00:00 and 05:29 local.
- **Enforced by:** IMPLICIT-05 forbids `new Date().toISOString().slice(0, 10)`
  in API routes.

## 10. CSV serialisation

- **Where:** `toCsv()` / `toCsvRows()` in `apps/web/src/lib/server/csv.ts`.
- **Rule:** one serializer, one escaping rule, one formula-injection guard
  (CWE-1236). Statutory worksheets use `toCsvRows` because they carry their own
  banner.
- **Enforced by:** IMPLICIT-06 forbids a local `function csv(` in routes.

## 11. Money and rounding

- All money is an `Int` in INR **whole rupees**; rounding is half-up at the point
  of computation. Documented in the `schema.prisma` header (IMPLICIT-16).

## 12. Layered defaults

- **Where:** `apps/web/src/lib/defaults.ts` (constants) and
  `prisma/schema.prisma` (the `@default` literals).
- **Rule:** exactly ONE layer applies the defaults — the Prisma schema. Request
  schemas keep `taxRegime`, `employmentStatus` and `employmentType` optional, so
  an omitted field falls through to the database. The constants exist so tests
  and UI can name the values.
- **Enforced by:** IMPLICIT-14 (schema literals must match the constants, and the
  employee route must not re-apply a Zod default). These defaults change payroll
  tax for every new employee, so a second silent source is a money bug.

## 13. Payslip allowances

- **Where:** `StructureInput.allowances` (engine) ← `settings.payslipAllowances`
  (tenant settings) ← `payroll/runs` route.
- **Rule:** conveyance/medical are tenant configuration. The historical
  ₹1,600 / ₹1,250 values remain only as documented fallbacks.

## 14. Statutory rules effective dates

- **Where:** `pickEffectiveRules()` in `apps/web/src/lib/payroll-engine/statutory.ts`.
- **Rule:** one rule version applies to a whole period. A mid-month
  `effectiveFrom` takes effect from the next period that starts after it — it is
  never split. Surfaced in the rule editor UI.

## 15. Plan catalog vs. database

- **Where:** `effectiveModulesForPlan()` / `isCatalogPlan()` in
  `apps/web/src/lib/plans.ts`.
- **Rule:** built-in plan codes take their modules from code; only custom codes
  read `Plan.modules`. The admin API reports `catalogManaged` and the dialog
  says so, because editing modules for a built-in plan changes nothing.

## 16. Response payloads

- **Where:** `ok()` in `apps/web/src/lib/server/api.ts`.
- **Rule:** there is no response schema — anything selected or included reaches
  the client. Employee/payroll/billing payloads must mask explicitly (see
  `employees/route.ts`; `tdsDeclarations` was previously leaked to any role with
  `employees:read`).

## 17. Production configuration

- **Where:** `apps/web/src/instrumentation.ts`.
- **Rule:** the app refuses to boot in production with `RAZORPAY_MOCK`,
  `OTP_DEMO_MODE`, a missing S3 bucket or **`ALLOW_VIRTUAL_HOST_HEADER`** (which
  lets a client choose its tenant host by header).

## 18. Destructive seed

- **Where:** `apps/web/prisma/seed.ts`.
- **Rule:** the seed deletes every tenant and now requires `ALLOW_SEED=true` in
  **every** environment, not only production.

## 19. Login resolution

- **Where:** `apps/web/src/app/api/v1/auth/login/route.ts`,
  `loginTenantUser()` in `lib/server/auth.ts`.
- **Rule:** on a tenant host the workspace comes from the host. On apex/www,
  platform credentials are tried first, then a tenant login **with an explicit
  workspace**. Without one the response is `WORKSPACE_REQUIRED` — the server
  never scans tenants to guess.

## 20. Rate limiting availability

- **Where:** `apps/web/src/lib/server/rate-limit.ts`.
- **Rule:** production fails **closed** when Redis is unavailable; only
  development falls back to the per-process memory bucket, and that fallback
  logs once so it is never mistaken for distributed protection.

## 21. Background work runs in a second process, not in the request

- **Where:** `apps/web/src/lib/server/queue.ts`, `apps/web/src/lib/server/payroll-run.ts`,
  `apps/web/src/worker.ts`, and the `worker` service in
  `infra/docker/docker-compose.yml`.
- **Rule:** the web container only *enqueues*. A separate container — same image,
  same code, same Postgres — consumes. Payroll at or above
  `PAYROLL_ASYNC_MIN_EMPLOYEES` (default 25) is queued; smaller payrolls are
  computed inside the request so preflight problems stay normal 4xx responses.
- **Fallback contract:** a dispatch reports `queued: true` only when the enqueue
  really happened. On failure — including a Redis that is configured but
  unreachable — the route deletes the placeholder run and computes inline.
  Measured before the fix: a dead Redis held the request open for four minutes
  and left an empty run behind. Dispatch is now bounded by
  `PAYROLL_QUEUE_DISPATCH_TIMEOUT_MS` (default 4000) and producers use a
  fail-fast Redis profile (`retryStrategy: () => null`).
- **No black-holed work:** `dispatchCsvImportJob` and `dispatchNotificationJob`
  refuse to enqueue because no consumer exists yet.
- **Orphan sweeper:** `sweepOrphanedPayrollRuns()` runs at worker start and every
  15 minutes. It removes DRAFT runs with zero payslips older than
  `PAYROLL_ORPHAN_AFTER_MINUTES` (default 60) and never touches a partly filled
  run.
- **One job per run:** the BullMQ job id is derived from the payroll run id, and
  `fillQueuedPayrollRun()` deletes prior payslips before inserting, so a retry
  cannot double-pay.
- **Connections:** web uses `connection_limit=30`, worker `connection_limit=10`
  (Postgres default `max_connections` is 100 — revisit before adding replicas).
- **Enforced by:** `tests/payroll-queue.test.ts` (wiring + docker),
  `tests/payroll-queue-behaviour.test.ts` (dispatch, fallback and worker with
  BullMQ mocked), and `scripts/verify-worker-path.mjs` (real DB round-trip).

## 22. The payslip tax breakup is a typed contract

- **Where:** `apps/web/src/lib/payroll-engine/tax-breakup.ts`.
- **Rule:** `Payslip.taxBreakup` is written by the engine and read by the PDF
  renderer and the statutory exports. Every reader goes through
  `readTaxBreakup()`, which returns `{ breakup, reliable }` and never throws — a
  legacy or corrupt row comes back with `reliable: false` instead of a
  half-parsed object that looks trustworthy.
- **No invented numbers:** the ECR export reconstructs a missing EPF block from
  the tenant's own rule (`wageCeiling`, `epsCeiling`, `epsRate`,
  `employeeRate`). It previously hardcoded a 15,000 ceiling and 8.33%, which is
  wrong for any tenant on the raised ceiling. Reconstructed rows are counted and
  disclosed in the file banner (`# WARNING: N row(s) were reconstructed...`).
- **Enforced by:** `tests/tax-breakup-contract.test.ts` (shape, tamper handling,
  reader wiring, ceiling behaviour) and `scripts/verify-legacy-ecr.sh` (live
  export of a legacy payslip).

## 23. Login precedence on apex/www

- Platform credentials are tried first, then a tenant login **with an explicit
  workspace**. The precedence is intentional and now fails loudly instead of
  guessing: without a workspace the response is `WORKSPACE_REQUIRED`. When an
  email exists in both stores the platform account wins, because the platform
  surface has no tenant.

## 24. Row selection must be ordered (review checklist, not enforced)

- Any `findFirst()` that can match several rows must carry an `orderBy`: shifts
  use `createdAt asc`, payroll rules `version desc`, salary structures
  `effectiveFrom desc`. The remaining `findFirst` calls are unique-key lookups by
  `id`/`tenantId`, where ordering is irrelevant.
- Reviewed across `src/app` and `src/lib` and left as a code-review item: there is
  no reliable static test for "this query could have matched two rows".

## 25. Role gates come from `lib/roles.ts` — including `.includes()`

- A literal role array is a permission gate wherever it appears, whether it is
  `new Set(["OWNER", ...])` or `["OWNER", ...].includes(role)`. Test IMPLICIT-08
  scans every line in `src/app` and `src/lib` for a literal array starting with a
  role name and fails, excepting notification targets (`toRoles: [...]`) and the
  role vocabulary enum.

## Contracts added by the P0/P1/P2 remediation batch

26. **A payroll period is mandatory.** `computePayslip` throws without `period`
    because a missing month meant a 30-day month with factor 1 — a full month's
    pay for someone with LOP days.
27. **Custom earnings can never exceed gross.** Rows that bypass the API (seed,
    import, legacy JSON) are clamped, and the LINE ITEMS are clamped too, so the
    printed payslip still balances to the rupee.
28. **There is exactly one LOP rule.** `deriveLopDays()` in
    `src/lib/payroll-engine/lop.ts` is used by payroll, bulk mark, single-record
    correction and correction approval. A correction now writes `lopDays`, so
    turning ABSENT into PRESENT actually restores the day's pay.
29. **Tax regime is per employee.** The tenant rule's `regime` key is ignored: it
    could never win against the employee row, and pretending otherwise misled
    admins.
30. **Structure validation uses the tenant's allowances.** `tenantPayslipAllowances()`
    is the single source for the fixed allowance block; the writer and the engine
    cannot disagree.
31. **An empty DRAFT run is the only fillable run.** `fillQueuedPayrollRun` claims
    the run atomically (`status = DRAFT AND employeeCount = 0`) and approve
    refuses a run with no payslips. A timed-out dispatch plus a queued job can no
    longer overwrite numbers a human approved, and the loser of the claim is a
    quiet skip.
32. **A worker primes tenant context.** Every job wraps its work in
    `runWithTenantContext`; without it Postgres RLS returns zero rows and rejects
    every write (`WITH CHECK`). The orphan sweeper enumerates tenants through
    `platformDb` and then queries inside each tenant's context.
33. **Reset links carry a password-reset token, never an invitation token.**
    `issuePasswordResetToken()` mints a 64-hex, single-use, 60-minute token in
    `passwordResetToken`; `/auth/reset-password` rejects anything else.
34. **Cookie and bearer are mutually exclusive.** A request carrying both, or a
    bearer from a browser origin, is rejected (`CREDENTIAL_CONFLICT`,
    `BEARER_NOT_ALLOWED`) instead of silently preferring one.
35. **Demo OTP codes need an explicit switch.** `OTP_DEMO_MODE=true` and
    `NODE_ENV !== production`; nothing else leaks the code in a response.
36. **Untrusted proxy headers need a trusted hop.** `X-Real-IP` is only read when
    `trustedHops > 0`, so a spoofed header cannot move a client out of its rate
    limit bucket.
37. **A visibility predicate is AND-ed with search, never spread over it.** In
    documents, `AND: [visibility, category?, { OR: searchOr }?]`.
38. **`payroll:self:read` is universal, `payroll:read` is org-wide.** ESS payslip
    routes use the self permission; the org-wide permission stays module-gated.
39. **Session introspection mirrors the guards.** An admin host only reports a
    platform session; off-host tenant sessions get a redirect hint (slug only) —
    never permissions, plan or profile.
40. **A malformed request URL is a 400.** The anti-spoofing checks no longer skip
    themselves when parsing fails.
41. **An auth outage is not a logout.** The store keeps `error`, the shell renders
    a retry screen, and the user is not bounced to `/login`.
42. **The mobile leave form sends a leave type id**, never a balance row id.
43. **Report dates come from the workspace calendar** (`localNow`/`addDaysISO`),
    not the server's UTC clock — IST reports were a day off before 05:30.
44. **`readJsonWith` validates; `readJson` does not.** Use the validated variant
    for settings documents where a half-valid object would change behaviour.
45. **A lock that cannot be taken is not granted.** `acquireDistributedLock`
    returns null when a configured Redis errors; callers must refuse the work.

## Contracts added by the platform/OTP/payroll hardening batch

46. **Platform reads follow the same matrix as writes.** `PLATFORM_ADMIN_ROLES`
    (SUPER_ADMIN) gates the staff directory and global settings;
    `PLATFORM_FINANCE_ROLES` (SUPER_ADMIN, FINANCE) gates MRR, payments and
    subscriptions. SUPPORT keeps organizations, leads, audit trail and health.
    The console sidebar and route guard both read `PLATFORM_NAV_ACCESS`, so a role
    is never parked on a page whose API answers 403.
47. **OTP login names its workspace.** `findUserByIdentifier` resolves a platform
    user on the admin surface, or a tenant user from the host/workspace. There is
    no cross-tenant scan — same rule as password login. Without either, the OTP
    endpoints answer `400 WORKSPACE_REQUIRED`.
48. **Payroll refuses to invent statutory rates.** An empty rule set for the
    period is `409 RULES_MISSING`; a partial one still computes (documented engine
    fallbacks) but reports `warnings.missingRuleKeys` for EPF/ESI/PT/TDS.
49. **Unreadable prior payslips block the run.** YTD TDS/PT are taken from each
    PAID payslip's `taxBreakup`; a corrupt one used to contribute zero and silently
    over-deduct for the rest of the year. It is now `409 CORRUPT_PRIOR_PAYSLIP`
    naming the employees.
50. **Two database roles, two planes.** `DATABASE_URL` is a non-owner role with
    RLS enforced (tenant plane); `PLATFORM_DATABASE_URL` bypasses RLS for auth and
    the platform console; migrations use the owner. `docker-compose.yml` creates
    the runtime role from `init/10-rls-app-role.sh`, Terraform has a `check` block
    that fails when both planes point at the same secret, and `db.ts` warns at
    startup. See `doc/POSTGRES_RLS.md`.
