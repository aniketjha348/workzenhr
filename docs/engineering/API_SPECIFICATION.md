# API SPECIFICATION — WorkZenHR

> Status legend: **CURRENT** = verified in controllers/code at grounding
> time (2026-12-09, Wave C); **TARGET** = master-prompt §10 design not yet
> implemented; **TODO** = open. This document inventories routes from the
> actual `backend/src/main/java` controllers. The **full per-endpoint
> tables live in `docs/modules/*.md`** (one per module) and are referenced,
> not duplicated, here.
>
> Reality check up front: controllers were delegate-only scaffolding at the
> Wave-B baseline (**237 mappings, 0 `@Service` impls**). During Wave C,
> 4 duplicate public mappings were retired (**233 unique mappings** today)
> and **20 `@Service` implementations** landed (auth/employees/leave/
> attendance). The other 16 business modules remain contract-only, so the
> full context may still not start — treat non-impl'd routes as *contracts*,
> not working endpoints (`docs/reports/INTEGRATION_REPORT.md`, `docs/TASKS.md`).

---

## 1. Base paths & surfaces

| Base path | Surface | Host (TARGET) | Mappings CURRENT* | Auth (TARGET — see §5) |
|---|---|---|---|---|
| `/api/v1/platform/...` | Platform administration (plans, subscriptions, payments, tenants, users, settings, dashboard, monitoring, audit) | `admin.{baseDomain}` only | 30 | Platform session + minimum platform role |
| `/api/v1/tenant/...` | Tenant HRMS workspace (all business modules) | `{tenant-slug}.{baseDomain}` / verified custom domain | 189 | Tenant session + permission / self / hierarchy scope |
| `/api/v1/public/...` | Public acquisition (plans catalogue, careers, demo-request) | apex host | 4 (duplicates retired in Wave C, §6) | None — rate-limited (TARGET) |
| `/api/v1/auth/...` | Identity entry points (login, signup, me, logout, slug-check, workspace, change-password, Razorpay signup order) | tenant host for tenant flows, admin host for platform-login, apex/Caddy-fronted for signup surfaces (TARGET binding per `auth.md` §6.3) | 10 | Mixed per endpoint (§5) |

\* Counted by grep over `backend/src/main/java`: `@GetMapping` 91 +
`@PostMapping` 84 + `@PatchMapping` 36 + `@PutMapping` 2 + `@DeleteMapping`
20 = **233 verb mappings across 68 controllers** at the Wave C delivery
check (Wave-B baseline was 237/71; the 4 retired duplicates are §6.1).
Method-level annotations only; class-level `@RequestMapping` bases are
listed in §4. Group counts
were derived from each controller's class-level base path; the
auth-owned tenant routes (`/api/v1/tenant/roles`, `/members/{id}/role`)
count inside the `/tenant` 189.

Master §10 defines exactly the first three groups; `/api/v1/auth` is the
legacy TS surface preserved verbatim for the copied frontend. **TARGET:**
keep `/auth` only as the identity entry group; do not add business routes
there (the one exception, `POST /auth/razorpay-order`, is priced by
billing and owned by the signup flow — see `INTEGRATIONS.md`).

Versions: only `v1` exists. **TARGET:** breaking changes require a new
major path (`/api/v2/...`); additive fields are non-breaking
(the `errorCode` addition in §2 is the worked example).

---

## 2. Response envelope & error model

### 2.1 Envelope — CURRENT (Wave C common kernel, `com.workzenhr.common`)

Every controller returns `ApiResponse<T>` (`common/ApiResponse.java`). The
Wave C common agent has extended the legacy 3-field shape with a fourth
field — clients reading only the first three are unaffected:

```jsonc
// success
{ "success": true,  "data": { /* payload */ }, "error": null,        "errorCode": null }
// failure
{ "success": false, "data": null,               "error": "human text", "errorCode": "NOT_FOUND" }
```

- `ApiResponse.ok(data)` · `ApiResponse.fail(error)` (legacy, `errorCode=null`)
  · `ApiResponse.fail(errorCode, message)` (preferred for new code).
  A legacy 3-arg constructor is retained so existing call sites compile.
- **Per-module payload shapes inside `data` vary and are frozen by the
  frontend contract**, e.g. list endpoints return
  `{rows,total,page,pageSize}`, single-resource endpoints return the DTO
  directly (TS sometimes wrapped `{document}`/`{request}` — Java returns
  the DTO; flagged for frontend reconciliation in `documents.md`), deletes
  often return `Boolean` for TS `{ok:true}`. Do not “normalize” these
  without checking `frontend/src` call sites.

### 2.2 Error codes & HTTP mapping — CURRENT/TARGET

`common/ErrorCodes.java` (Wave C, deliberately small — generic codes only;
**module-specific codes stay with their module**) and
`common/api/GlobalExceptionHandler.java` (`@RestControllerAdvice`):

| Code | HTTP (typical) | Raised by |
|---|---|---|
| `NOT_FOUND` | 404 | Referenced (and tenant-owned) resource absent — also the correct answer for *another tenant's* id (no existence leak) |
| `VALIDATION_FAILED` | 400 | Bean-validation failures (field messages joined `"; "`), `IllegalArgumentException` |
| `UNAUTHORIZED` | 401 | Not authenticated (TARGET — auth impls pending) |
| `FORBIDDEN` | 403 | Authenticated but permission/role/scope denied (TARGET) |
| `CONFLICT` | 409 | State conflicts (e.g. `TEMPLATE_IN_USE`, duplicate run period) — module codes may refine this |
| `INTERNAL_ERROR` | 500 | Unhandled exceptions; body is the fixed text `"Internal server error"`, real exception logged server-side only |

`BusinessException` (Wave C shape): `BusinessException(String message)`
legacy → status 400, code `null`; preferred
`BusinessException(errorCode, status, message)`. **TARGET:** services
throw coded exceptions for every business-rule failure; controllers never
hand-build error bodies; errors never leak stack traces, SQL, or provider
payloads (master §10). Known drift to burn down: many Wave-B controllers
still document TS `ApiError(404)`-style semantics WITHOUT a Java equivalent
(e.g. notifications `[id]/read` on another user) — impls must map them to
the codes above.

### 2.3 Request conventions — CURRENT

- JSON bodies bound to **record DTOs** with `jakarta.validation`
  annotations mirroring the TS zod schemas (password-strength/cross-field
  rules stay service-side, as in TS). Multipart only where contracted
  (documents upload; payroll tax-certificate import is still a metadata
  stub — TODO multipart PDF).
- Dates: DTOs frequently carry ISO-8601 `String`s (verbatim TS); some
  newer DTOs use `Instant` (Jackson emits ISO strings). Money is
  `BigDecimal` (DB `Decimal(14,2)`); billing amounts are integer **paise**
  end-to-end inside the gateway/pricing layer (see `INTEGRATIONS.md`).
- IDs are opaque `String`s. ⚠ **ID generation is undecided**: Prisma
  `cuid()` vs JPA `@GeneratedValue(UUID)` differ across modules today —
  one central decision before data migration (`INTEGRATION_REPORT.md`).
- ⚠ **PATCH absent-vs-null:** TS distinguishes omitted (`undefined`: keep)
  from explicit `null` (clear); plain Java records collapse both to
  `null` ("null = no change" interim convention on affected DTOs). Impls
  that need the distinction must adopt presence-aware binding — documented
  per module (`auth.md` §6.6, `settings.md`, `billing.md`).

### 2.4 Pagination, idempotency, concurrency — TARGET (partial CURRENT)

| Convention | TARGET (master §10/§14) | CURRENT |
|---|---|---|
| Pagination | Tenant-scoped, **stable ordering**, max page size enforced server-side (100 is the de-facto cap in contracted controllers); cursor vs offset decision per endpoint family still open — offset `{rows,total,page,pageSize}` is the frozen frontend shape today | Offset shape contracted per module with varying defaults (documents list 24/100; letters 20/100; audit-logs 20/100; billing lists cap 100 in controllers). `notifications` has a dual shape (bare `{rows,unread}` without page params vs paged) — preserve, don't “fix” blindly |
| Idempotency | `Idempotency-Key` header (or provider event id) **required** for tenant provisioning, payments, payroll actions (create/calculate/approve/finalize/pay), imports, webhook processing; stored-response replay semantics; duplicate submit = same result, no double side-effect | **Not implemented as a header convention.** Partial substitutes contracted per module: unique `(tenantId, periodMonth, periodYear)` on payroll runs, atomic `claimPaymentRetry` update, status-guarded transitions, letter-serial retry-on-unique-conflict. Provisioning/payment idempotency is Phase-2 design work |
| Concurrency | Optimistic version fields on mutable high-conflict records; `@Transactional` multi-step writes; outbox pattern for reliable events | **0 `@Version` annotations today.** Payroll relies on `computeStatus` gating + status-guarded updates (spec'd, impl TODO); billing uses Postgres advisory locks in TS (Java equivalent = impl decision). No outbox exists yet |
| Filtering/sorting | Allowlisted fields only; never client-supplied JPQL/SQL fragments | Per-module query DTOs contracted; allowlist enforcement is impl work |

---

## 3. Endpoint inventory by group (counts from actual controllers)

Full route-by-route tables: `docs/modules/<module>.md` §Endpoints
(slug notes: `platform-admin.md` covers module `platformadmin`;
`tenant-workspace.md` covers the 0-endpoint aggregation module).

### 3.1 Platform group — `/api/v1/platform/**` (30 mappings)

| Module | Base path | Endpoints | Main routes (representative) | Spec |
|---|---|---|---|---|
| platformadmin | `/api/v1/platform/tenants` (+`/users`, `/settings`, `/audit-logs`, `/dashboard`, `/monitoring`, `/demo-requests`) | 19 | `GET|POST /tenants`, `GET|PATCH /tenants/{id}`, `POST /tenants/{id}/activate\|suspend\|delete\|restore\|reset-admin`, `GET|POST /users`, `PATCH /users/{id}`, `POST /users/{id}/reset-password`, `GET /dashboard`, `GET|PATCH /settings`, `GET /audit-logs`, `PATCH /demo-requests/{id}`, `GET /monitoring` | `platform-admin.md` |
| billing | `/api/v1/platform/plans`, `/subscriptions`, `/payments` | 11 | `GET|POST /plans`, `PATCH /plans/{id}`, `GET /subscriptions`, `PATCH /subscriptions/{id}`, `POST .../{id}/renew\|reprice`, `GET .../{id}/snapshots`, `GET /payments`, `GET /payments/{id}`, `POST /payments/{id}/retry` | `billing.md` |

### 3.2 Tenant group — `/api/v1/tenant/**` (189 mappings)

| Module | Base path(s) | Endpoints | Main routes (representative) | Spec |
|---|---|---|---|---|
| employees | `/employees`, `/organization`, `/org-chart`, `/ess` | 17 | employee CRUD + status, org kinds (departments/designations/teams/locations), ESS profile | `employees.md` |
| payroll | `/payroll/runs\|payslips\|loans\|rules\|salary-components\|salary-templates\|structures\|tax-profiles\|tax-certificates\|tds-challans\|tds-return` | 52 | `GET|POST /runs`, `POST /runs/{id}/submit\|approve\|cancel\|recalculate\|mark-paid\|record-payment`, `GET /runs/{id}/export`, payslips, loans (+approve/settle), rules, salary components/templates/structures, tax profiles (+submit/review/proofs), tax certificates (+authenticate/publish/withdraw/download), TDS challans/return | `payroll.md` |
| attendance | `/attendance` (+`/shifts`, `/corrections`, `/holidays`) | 17 | punches/check-in-out, summaries, regularization corrections, shifts, holidays | `attendance.md` |
| leave | `/leave/requests\|balances\|calendar\|types` | 9 | leave requests (+approve flows in impl), balances, calendar, types | `leave.md` |
| lifecycle | `/onboarding`, `/lifecycle/{exits,probation,tasks,templates}` | 16 | onboarding instances/tasks, probation, exits, templates | `lifecycle.md` |
| recruitment | `/recruitment/{jobs,candidates,interviews,analytics}` | 12 | job openings, candidates, interviews, analytics | `recruitment.md` |
| performance | `/performance/{goals,reviews,overview}` | 7 | goals, reviews, overview | `performance.md` |
| communications | `/announcements`, `/helpdesk`, `/polls` | 13 | announcements, helpdesk cases, polls | `communications.md` |
| documents | `/documents`, `/letters/{templates,requests}` | 13 | `GET|POST /documents` (multipart upload), `DELETE /documents/{id}`, `GET /documents/{id}/download\|access-logs`, letter templates CRUD, letter requests (+approve/reject/issue act) | `documents.md` |
| expenses | `/expenses` | 5 | expense claims CRUD/approve-flow | `expenses.md` |
| assets | `/assets` | 6 | asset CRUD/allocations | `assets.md` |
| approvals | `/approvals` | 7 | approval requests/actions | `approvals.md` |
| notifications | `/notifications` | 6 | `GET /` (list), `POST /{id}/read`, `POST /read-all`, `GET\|PUT /preferences`, `GET /stream` (SSE stub) | `notifications.md` |
| reports | `/reports`, `/overview`, `/search` | 3 | reports list/read, tenant overview aggregation, global search | `reports.md` |
| settings | `/settings`, `/audit-logs` | 3 | `GET\|PATCH /settings`, `GET /audit-logs` | `settings.md` |
| auth (tenant-admin slice) | `/roles`, `/members/{userId}/role` | 5 of auth's 14 | `GET\|POST /roles`, `PATCH\|DELETE /roles/{id}`, `PATCH /members/{userId}/role` | `auth.md` |
| tenantworkspace | *(none — aggregation module, 8 files, 0 controllers)* | 0 | Frontend aggregates via other modules' endpoints today | `tenant-workspace.md` |

### 3.3 Public group — `/api/v1/public/**` (4 mappings, 4 unique routes ✅ Wave C)

| Route | Owning module (sole controller after Wave C dedupe) | Spec |
|---|---|---|
| `GET /public/plans` | `billing` (`PublicPlanController`) — marketing duplicate retired | `billing.md`, `marketing.md` |
| `GET /public/careers`, `POST /public/careers/apply` | `recruitment` (`PublicCareersController`) — marketing duplicate retired | `recruitment.md`, `marketing.md` |
| `POST /public/demo-request` | `platformadmin` (`PublicDemoRequestController`, end-to-end owner) — marketing duplicate retired | `platform-admin.md` |

The `marketing` module now has **0 backend controllers** (frontend
marketing UI remains; its former public facades were removed in the dedupe).

### 3.4 Auth group — `/api/v1/auth/**` (10 mappings)

`AuthController` (9): login, platform-login, signup, logout, me,
slug-check, workspace, change-password, razorpay-order
(razorpay-order also has a billing-side controller — check `billing.md`
ownership ruling before impl: `RazorpayOrderController` lives in billing
code but routes under `/auth`). Plus `RazorpayOrderController` (1).
Full table: `auth.md` §3 (14 incl. the 5 tenant-admin routes above).

**Verb totals (all groups, delivery check):** GET 91 · POST 84 · PATCH 36 · PUT 2 ·
DELETE 20 = **233** (Wave-B baseline 237 minus 4 retired duplicates, §6.1).

---

## 4. Class-level base paths (as found in controllers)

`/api/v1/platform/{tenants,users,settings,audit-logs,dashboard,monitoring,demo-requests,plans,subscriptions,payments}` ·
`/api/v1/tenant/{employees,organization,org-chart,ess,payroll/*,attendance*,leave/*,onboarding,lifecycle/*,recruitment/*,performance/*,announcements,helpdesk,polls,documents,letters/*,expenses,assets,approvals,notifications,reports,overview,search,settings,audit-logs,roles,members}` ·
`/api/v1/public/{plans,careers,demo-request}` · `/api/v1/auth`,
`/api/v1/auth/razorpay-order`. (`*` = sub-bases listed in §3.2.)

---

## 5. Auth requirements per group

**CURRENT reality (delivery check):** `auth/api/AuthSecurityConfiguration`
defines a stateless chain (CSRF off for the token transport,
`anyRequest().permitAll()` at the edge) with `AuthSessionFilter` resolving
tokens; enforcement is via `CurrentUserProvider.require*` in services —
there is still no `@PreAuthorize`/CORS config, and most non-auth controllers
still accept header placeholders (§`SECURITY.md` §0) — **never expose this
state**. Enforcement seam for impls:
`CurrentUserProvider.requireTenantUser(permission)` /
`requirePlatformUser(minRole)` / `requireEmployeeId()` (`auth.md` §4), fed
by host-derived `TenantContext` (Wave C tenant foundation, in progress).

| Group | TARGET requirement | Examples from module specs |
|---|---|---|
| `/api/v1/platform/**` | Platform session (admin host only) + minimum role per route: `SUPPORT` read, `OPERATIONS` mutations, `SUPER_ADMIN` destructive/config | `POST /tenants/{id}/delete\|restore` SUPER_ADMIN; tenant create/activate/suspend OPERATIONS+; plans create/patch SUPER_ADMIN (`billing.md`); settings PATCH SUPER_ADMIN |
| `/api/v1/tenant/**` | Tenant session (tenant host only) + permission (catalog in `SECURITY.md` §4.2) and/or self/hierarchy scope; maintenance + plan-module gates re-applied server-side | payroll: `payroll:read_all` reads, `payroll:process` create/recalculate, `payroll:approve` approve; documents: `documents:write` upload/delete, visibility tiers on download; settings: `settings:manage` PATCH, `audit:read` logs; letters: `letters:manage` act vs requester-or-manage get |
| `/api/v1/auth/login`, `platform-login`, `signup`, `slug-check` | Public entry points — **hardened**: rate-limit/lockout (IP+email, source-scoped), enumeration resistance, host-surface binding (TARGET) | TS failure-accounting order must be preserved (`auth.md` §6.4) |
| `/api/v1/auth/me`, `logout`, `change-password` | Authenticated (either scope for `me`; scope-specific logout; change-password is the one `mustChangePassword`-exempt path) | `SessionService` contract |
| `/api/v1/auth/workspace?slug=` | Public lookup hint for login page branding only — never authorization (TARGET clarification, `SECURITY.md` §2.3) | — |
| `/api/v1/auth/razorpay-order` | Public in TS with host-surface + rate-limit gates; amount **server-priced only** | rejects free plans; <100 paise rejected at gateway layer |
| `/api/v1/public/**` | No auth. Rate-limit + honeypot REQUIRED before exposure (TS demo-request: 5/hr/IP, indistinguishable throttled success) | Careers apply: account-free application to OPEN roles only |

---

## 6. Known inventory defects (fix before first runnable context)

1. **Duplicate public routes — RESOLVED in Wave C.** At Wave B,
   `GET /public/plans`, `GET /public/careers`, `POST /public/careers/apply`,
   `POST /public/demo-request` were each mapped by **two** controllers
   (marketing facade vs domain owner; 237 mappings/71 controllers). The
   marketing duplicates were retired (68 controllers/**233 mappings**,
   grep-verified at delivery); sole owners are billing (plans),
   recruitment (careers), platformadmin (demo-request) — §3.3.
   **Remaining TARGET:** a startup/CI route-uniqueness test so this class
   of defect fails loudly instead of at first boot.
2. **Stub-shaped downloads/exports:** `GET /documents/{id}/download`,
   `GET /payroll/runs/{id}/export`, `GET /payroll/tax-certificates/{id}/download`
   return `ApiResponse<String>` (presigned URL placeholder / TODO streaming).
   The copied frontend expects blobs for documents — download shape
   (stream-through-API vs presigned redirect) is an integration decision
   (`documents.md` Risks). These routes will break the envelope convention
   by design when implemented (binary/redirect responses).
3. **SSE exception:** `GET /notifications/stream` is
   `text/event-stream` in TS; the Java stub returns
   `ApiResponse<String>("SSE stream not yet implemented")`. Real
   implementation (`SseEmitter` + per-user registry + Redis pub/sub for
   multi-instance) intentionally leaves the JSON envelope.
4. **CSV collapsing:** payroll `tax-profiles?format=` and `tds-return?format=`
   accept format params but return JSON (TODO csv) — frontend-visible drift
   to resolve in the payroll impl wave.

---

## 7. OpenAPI / Swagger — CURRENT status: ❌ not generated

- **No springdoc dependency** in `backend/pom.xml` (verified), no
  `@Operation`/`@Schema` annotations, no `/v3/api-docs` or Swagger UI.
- **TODO (Phase 1, `TASKS.md`):** add springdoc-openapi (version compatible
  with Boot 3.5.16), generate from the DTO records/controllers directly,
  document per-group security schemes (platform cookie vs tenant cookie —
  two schemes, never a shared bearer), pagination params, error codes
  (§2.2), and examples. Decide artifact location (runtime `/v3/api-docs`
  on admin host only vs published static file) — **do not expose API docs
  publicly**; tenant enumeration via schema endpoints is a real concern.
- Until then, `docs/modules/*.md` endpoint tables are the specification of
  record. Add a CI check that fails on duplicate method+path mappings
  (§6.1) once context can start.

---

## 8. Webhooks — TARGET conventions (no outbound webhooks exist yet)

Inbound webhooks today: **only Razorpay is planned** and **no webhook
route exists** (checkout verification vs webhook endpoint is an open
decision — see `INTEGRATIONS.md`). Outbound tenant webhooks: **no
subscription/delivery module in the current 20 modules** (master §12 lists
`WebhookSubscription/WebhookDelivery` as platform minimums — future work).

Conventions every webhook (inbound or outbound) must follow (master §4/§10):

1. **Versioned event envelope**: `id` (dedupe key), `type`, `apiVersion`,
   `createdAt`, `tenantId` (inbound: server-derived from the subscription/
   account, never trusted from payload alone), `data` (minimal, no secrets).
2. **Signature**: HMAC (provider scheme) over the **raw body bytes** —
   never over re-serialized JSON — compared in constant time; include a
   timestamp/tolerance window where the provider supports it to bound
   replay. Reject unsigned/oversized bodies before parsing business data.
3. **Idempotency**: record provider event ids in an inbox table (unique
   constraint); duplicate or out-of-order deliveries ack `200` without
   double-applying; subscription/payment state transitions are guarded
   (status-guarded updates), never blind writes.
4. **Async processing**: ack fast after durable inbox write; process via
   worker with exponential-backoff retries, dead-letter queue, and
   operator-visible delivery logs (payloads redacted).
5. **Outbound SSRF guards** (when tenant webhooks are built): operator-
   approved URL allowlist rules, https-only, block private/link-local/
   metadata addresses (incl. after DNS resolution, re-check on redirect),
   connect/read timeouts, ownership-challenge (DNS/token) before first
   delivery, per-tenant rate limits. User-authored URLs get the same
   treatment as any untrusted input (master §4 still applies).

---

## 9. Non-envelope & miscellaneous TARGET rules

- **Health endpoints** (TARGET, §16 observability): actuator-style
  liveness/readiness that expose no secrets/tenant data; not contracted
  yet (`DEPLOYMENT.md`).
- **Long-running operations** (imports, exports, payroll compute ≥500
  employees per TS `payroll-queue-policy`): async job pattern with status
  polling — contracted in payroll/notifications specs, worker impl pending.
- **Money/rounding:** never float math; per-calculator rounding must match
  the TS oracle tests (payroll `round` vs `round2` divergence documented in
  `payroll.md` Risks) — a single global rounding rule silently breaks totals.
- **Response codes:** creates return 201 where TS did (roles, documents,
  letters…); the envelope `success` flag is the primary contract, HTTP
  status mirrors it via the global handler (§2.2).

---

*Canonical detail: `docs/modules/*.md` (per-module endpoint tables,
permissions, TODOs) · envelope code `backend/.../com/workzenhr/common/` ·
auth contract `docs/modules/auth.md` · security model `SECURITY.md` ·
provider webhooks `INTEGRATIONS.md`.*
