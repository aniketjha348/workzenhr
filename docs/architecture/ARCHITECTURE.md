# ARCHITECTURE — WorkZenHR System Architecture

Status: **snapshot of actual state on 2026-12-09** (Wave B baseline verified in
`docs/reports/INTEGRATION_REPORT.md`; Wave C foundation agents — `tenant`, `common` —
landed during this doc's preparation and are recorded as such).
Sources read for this document: `README.md`, `docs/architecture/BACKEND_ARCHITECTURE.md`,
`docs/reports/INTEGRATION_REPORT.md`, `docs/TASKS.md`, `backend/pom.xml`,
`backend/src/main/resources/application.yml`, the backend package tree under
`backend/src/main/java/com/workzenhr/`, `deploy/docker-compose.yml`,
`deploy/Caddyfile`, and master prompt §§0, 1, 2, 5, 12, 13, 14, 17, 19
(`HRMS_Master_Project_Prompt_Enhanced.md`).

**Reading rule used throughout:** items marked **CURRENT** exist in code/config
today. Items marked **TARGET** are designed/intended (master prompt or module
docs) but are **not built yet** — they must never be read as existing behaviour.

Evidence baseline (Wave B, per `docs/reports/INTEGRATION_REPORT.md`, verified there):
904 module Java files (+ `common`/app = 911 total), 237 endpoints,
67 JPA entities, 20 module specs in `docs/modules/`, `mvn test` BUILD SUCCESS
with `ModularArchitectureTest` passing. Per-module service *interfaces* and
delegate-only controllers exist; service implementations were absent at the
Wave B baseline (controllers therefore cannot serve requests yet — see §9).
Vertical-slice implementations are in progress in Wave C (`docs/TASKS.md`
Phases 1, 3, 4); check `TASKS.md` for the live status rather than this snapshot.

---

## 1. System context

WorkZenHR is a multi-tenant HRMS + payroll SaaS: one shared deployment serves
many independent organizations (tenants), each with its own employees, policies,
payroll and audit history, on one shared PostgreSQL database (master prompt §1,
§5.2). The product is split into the three surfaces of §1 of the prompt; the
repository has two deployable processes (frontend, backend) plus infrastructure.

```mermaid
flowchart LR
    subgraph Actors
        VIS[Visitor / prospect]
        PA[Platform operator<br/>platform admin]
        TU[Tenant users<br/>owner, HR, manager, employee]
    end
    subgraph Surfaces["Product surfaces (host-separated, TARGET topology)"]
        PUB["Public marketing site<br/>apex host: /, /pricing, /signup, /login …"]
        ADM["Platform administration<br/>admin host: /platform console"]
        TEN["Tenant HRMS workspace<br/>tenant host: HR/payroll/ESS"]
    end
    subgraph Runtime["Runtime (deploy/docker-compose.yml)"]
        CAD[Caddy<br/>/api/* to backend, rest to frontend]
        FE[Next.js frontend :3000]
        BE[Spring Boot backend :8080<br/>modular monolith, 20 modules]
        PG[(PostgreSQL 16)]
        RD[(Redis 7)]
    end
    VIS --> PUB
    PA --> ADM
    TU --> TEN
    PUB --> CAD
    ADM --> CAD
    TEN --> CAD
    CAD -->|non-API| FE
    CAD -->|/api/*| BE
    BE --> PG
    BE -.->|dependency present, not yet used| RD
```

| Actor / surface | Host (TARGET, prompt §1.4) | Served by | Backend modules primarily involved |
|---|---|---|---|
| Public marketing & acquisition | apex (`example.com` placeholder — env-driven, never hardcode) | Next.js pages in `frontend/src/app` | `marketing`, `billing` (public plans), `recruitment` (public careers) |
| Platform administration | admin host (`admin.example.com`) | Next.js pages + `/api/v1/platform/*` | `platformadmin`, `billing`, `auth` (platform login) |
| Tenant HRMS workspace | tenant host (`{slug}.example.com`, later verified custom domains) | Next.js module UIs + `/api/v1/tenant/*`, `/api/v1/auth/*` | all tenant modules (§5) |

**CURRENT vs TARGET for surfaces:** the three surfaces exist as *frontend page
groups and backend route prefixes* (see inventory in §5), but host separation is
**not yet wired**: `deploy/Caddyfile` listens on `:80` with no domain/host rules,
`application.yml` has no apex/admin/tenant-suffix configuration, and tenant
resolution code exists in `com.workzenhr.tenant` but no request filter binds it
yet (see `docs/architecture/MULTI_TENANCY.md`). The diagram above is the TARGET topology;
today everything is reached via the single local `:80`/`localhost` entry point.

---

## 2. Runtime architecture

### 2.1 Components (CURRENT)

| Component | Technology (evidence) | Where | Notes |
|---|---|---|---|
| Frontend | Next.js 16.5.1, React 19.3, TypeScript 5.9 (`frontend/package.json`); standalone output | `frontend/` (`src/app`, `src/components`, `src/modules/*/ui`, `src/shared`, `src/config/app.ts` only) | UI-only copy from the legacy `D:\hrms` Next.js monolith: `src/app/api`/`env.ts` server code was deliberately **not** copied (`README.md`). Frontend build/typecheck verified at copy time (TASKS Phase 0); live data calls depend on backend impls that are still landing |
| Backend | Java 25, Spring Boot **3.5.16** (`backend/pom.xml`): web, validation, data-jpa, security, data-redis, PostgreSQL driver | `backend/` — one deployable jar, modular monolith (§4) | Flyway (V1 baseline in `src/main/resources/db/migration`) and springdoc 2.8.6 (`/v3/api-docs`, `/swagger-ui.html`) are on the classpath since Wave E; scheduling is Spring `@Scheduled` (no queue client); Actuator still absent |
| Database | PostgreSQL 16 (`postgres:16-alpine`) | `deploy/docker-compose.yml` service `postgres`, volume `postgres-data` | Single shared database `workzenhr`; Flyway applies `db/migration/V1__baseline.sql` at startup, then `ddl-auto: validate` asserts the mapping matches it — see `docs/architecture/DATABASE_DESIGN.md` §9 |
| Cache / broker-to-be | Redis 7 (`redis:7-alpine`), volume `redis-data` | compose service `redis`; Spring Data Redis dependency + `spring.data.redis` config | **Not used by any Java code yet** (no `RedisTemplate`, no cache annotations found at snapshot); intended for cache/session/job substrate per prompt §13/§14 |
| Reverse proxy | Caddy | `deploy/Caddyfile` (standalone; comment says add a Caddy service to compose for docker use) | CURRENT rules only: `/api/*` → `backend:8080`, everything else → `frontend:3000`, `auto_https disable_redirects`, plain `:80`. No TLS, wildcard tenant routing, or trusted forwarded-host policy yet (TARGET, prompt §§5.1/17) |
| Containers | Dockerfiles for both apps | `frontend/Dockerfile` (node:20 standalone), `backend/Dockerfile` (maven temurin-25 build → temurin-25 JRE) | `docker compose up --build` from `deploy/` |

Compose wiring (CURRENT): frontend `3000:3000`, backend `8080:8080`
(`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_HOST/PORT` env), postgres
`5432:5432` and redis `6379:6379` are also **published to the host** — fine for
local development, must not be exposed in production (TARGET hardening).
Healthchecks exist for postgres (`pg_isready`) and redis (`redis-cli ping`);
backend does not depend on frontend and vice versa only via `depends_on`.

Two config defects to fix before the first real run (observed, not yet fixed):

1. Password defaults mismatch: backend `DB_PASSWORD` defaults to empty while
   postgres `POSTGRES_PASSWORD` defaults to `workzenhr`; with neither set, the
   backend cannot authenticate. Set both explicitly (`.env.example` is still
   TODO per TASKS Phase 0).
2. `ddl-auto: validate` with an empty database volume means startup fails
   validation until a schema exists — migration decision required first
   (`docs/architecture/DATABASE_DESIGN.md` §9, ADR-003/004 below).

### 2.2 Request flow (TARGET shape; mechanics per layer marked)

```mermaid
sequenceDiagram
    actor U as Browser (tenant host)
    participant C as Caddy (trusted proxy)
    participant F as Backend filter chain
    participant T as tenant resolver (server-side)
    participant A as auth (session/permission)
    participant M as module api → application service
    participant DB as PostgreSQL

    U->>C: GET /api/v1/tenant/… (host = tenant host)
    C->>F: forwarded with original host (trusted proxy only)
    F->>T: resolve tenant from normalized host
    Note over T: CURRENT: resolver + normalizer + tests exist;<br/>filter binding + DB registry impl pending
    T-->>F: TenantContext (or reject unknown/malformed host)
    F->>A: session → CurrentUser (platform vs tenant separated)
    Note over A: CURRENT: CurrentUserProvider contract exists;<br/>impl + cookie/session decision pending (TASKS Phase 1)
    A-->>F: actor + permissions (never client-supplied tenant id)
    F->>M: tenant-scoped service call
    M->>DB: queries with tenant_id predicate
    Note over DB: TARGET: + transaction-local SET LOCAL / RLS policy<br/>CURRENT: tenant_id columns only, no RLS yet
    DB-->>M: rows
    M-->>U: ApiResponse {success,data,error,errorCode}
```

The response envelope is **CURRENT**: `com.workzenhr.common.ApiResponse`
(`{success, data, error, errorCode}` — the 4th field was added in Wave C and is
backward-compatible) with `BusinessException(errorCode, status, message)`,
stable codes in `common.ErrorCodes`, and `common.api.GlobalExceptionHandler`
mapping business/validation/unknown failures to the envelope without leaking
internals. Controllers are delegate-only and return this envelope.

---

## 3. Three surfaces in the code today

| Surface | Frontend (CURRENT) | Backend prefixes (CURRENT contracts) | Auth context (TARGET) |
|---|---|---|---|
| Public marketing | `frontend/src/app` pages (marketing site per `README.md` layout) | `/api/v1/public/*` — `marketing` (`careers`, `demo-request`, `plans` facades), plus public plan/career/demo endpoints also declared in `billing`/`recruitment`/`platformadmin` (see overlap note §9) | none |
| Platform administration | platform pages in the copied UI tree | `/api/v1/platform/*` — `platformadmin` (tenants, users, dashboard, audit-logs, settings, monitoring, demo-requests), `billing` (plans, subscriptions, payments) | dedicated platform session on the admin host only; platform identities get **no** automatic tenant access |
| Tenant workspace | `frontend/src/modules/*/ui` pages | `/api/v1/tenant/*` per module (§5), `/api/v1/auth/*` for login/session/signup/slug-check/workspace | tenant-bound session per tenant host; `TenantUser`/`Session` entities exist (`auth` domain), session mechanism decision pending |

Prompt §1.2 constraints carried as TARGET: support access into a tenant (if ever
built) must be time-limited, reason-coded, approval-gated and audited — platform
admins do not inherit tenant access by default. Prompt §5.3: host-only cookies,
no shared parent-domain cookie across tenant subdomains.

---

## 4. Backend shape: modular monolith

### 4.1 Layout (CURRENT)

```
backend/src/main/java/com/workzenhr/
├── WorkzenhrApplication.java
├── common/            shared kernel — ApiResponse, BusinessException,
│                      ErrorCodes, api/GlobalExceptionHandler (Wave C)
├── tenant/            FOUNDATION — hostname normalization, resolver,
│                      TenantContext + ThreadLocal holder (Wave C, see §4.3)
├── auth/              FOUNDATION — identity/session contracts + entities
├── infrastructure/    FOUNDATION — DB/Redis/queue/email/storage adapters
│                      (package-info placeholder ONLY today)
├── worker/            background jobs (package-info placeholder ONLY today)
└── <module>/          20 business modules (§5), each self-contained:
    ├── api/           REST controllers (/api/v1/... contracts)
    ├── application/   service interfaces + DTO records (business logic home)
    ├── domain/        JPA entities + enums (port of the Prisma models)
    └── infrastructure/ Spring Data repositories, external clients
```

### 4.2 Boundary rules and their enforcement

Stated rules (`docs/architecture/BACKEND_ARCHITECTURE.md`):

1. **No business module may import another business module.**
2. Modules may depend only on foundation packages: `common`, `tenant`, `auth`,
   `infrastructure`.
3. Business logic lives in `application`; DB access only in the module's
   `infrastructure` (repositories); HTTP mapping only in `api`; no
   controller/service annotations on domain entities.
4. Cross-module needs are expressed as contracts in/behind `common` (or the
   relevant foundation port) — later the same contract becomes HTTP/events if a
   module is extracted. Observed practice: cross-module references are plain
   `String` id columns (e.g. `TenantUser.employeeId`, `Employee.shiftId`,
   `Payslip.employeeId`); the only JPA associations in the codebase are
   intra-module, inside `leave` (`LeaveType` ↔ `LeaveRequest`/`LeaveBalance`/
   `LeaveRequestSegment`).

Enforcement — **partial, be precise about scope:**

- Rule 1 is the **only rule codified in tests**: `ModularArchitectureTest`
  (ArchUnit 1.3.0, runs on every `mvn test`) asserts for every pair in its
  `MODULES` list that no class in `..workzenhr.<source>..` depends on
  `..workzenhr.<target>..`. Its module list is the 19 business modules plus
  `worker`; `auth` is treated as foundation (not in the list), matching rule 2.
  `allowEmptyShould(true)` means still-empty modules pass vacuously.
- Rules 3–4 are conventions visible in the current code shape, **not** asserted
  by any test at this snapshot. Adding ArchUnit layer rules
  (api→application→domain→infrastructure direction, repositories only in
  infrastructure) is a TARGET hardening item.
- Adding a module: create `com.workzenhr.<name>` with the four layers, add the
  name to `ModularArchitectureTest.MODULES`, add a row to §5 — per
  `BACKEND_ARCHITECTURE.md`.

Microservice extraction path (TARGET, designed-in, `BACKEND_ARCHITECTURE.md`):
copy the module's four layer folders into a new Boot app, copy `common` +
`tenant` + `auth` client stubs, repoint Caddy `/api/v1/tenant/<module>/*` to the
new service, move its tables (every tenant table already carries `tenant_id`).
No extraction has happened or is planned until demonstrated need (ADR-002).

### 4.3 Foundation packages — actual status at snapshot

| Package | CURRENT contents | Still missing (TARGET) |
|---|---|---|
| `common` | `ApiResponse` envelope (+`errorCode`), `BusinessException(code,status)`, `ErrorCodes` (NOT_FOUND, VALIDATION_FAILED, UNAUTHORIZED, FORBIDDEN, CONFLICT, INTERNAL_ERROR), `GlobalExceptionHandler`; unit tests present (`ApiResponseTest`, `BusinessExceptionTest`, `ErrorCodesTest`, `GlobalExceptionHandlerTest`) | module-specific error codes stay with modules by design |
| `tenant` | `HostnameNormalizer` (trim/lowercase/port-strip/trailing-dot, LDH + IDN/punycode validation, reserved labels `admin`/`platform`/`www`, slug shape), `TenantResolver` interface, `HostTenantResolver` (admin-host reject → registry-by-host → slug fallback → fail-closed), `TenantRegistryPort` (port only), `TenantContext`, ThreadLocal `TenantContextHolder`, `TenantNotResolvedException`; unit tests present | **DB-backed registry implementation** (no `TenantDomain` entity/table yet), servlet filter/interceptor binding, ACTIVE-only gate, transaction-local RLS binding — all documented TODOs in the code itself. Controllers still read `X-Tenant-Id`/`X-Actor-*` header placeholders (41 files at Wave B count) — explicitly **not** the §5.1 mechanism |
| `auth` | entities `PlatformUser`, `TenantUser`, `TenantRole`, `Session` (+`SessionScope`); service **interfaces** incl. the foundation contract `CurrentUserProvider` (tenant id from resolved session, never body/query/header; ACTIVE-only, must-change-password, `*` permission semantics ported from TS) | impls, password-hashing decision (BCrypt vs TS scrypt `salt:hash` kept in entity comments), DB-session vs JWT decision, cookie/CSRF/session-revocation wiring, subscription/suspension/module gates (flagged TODO in the contract) |
| `infrastructure` | `package-info` only ("database, redis, queue, email, storage" TODO) | every adapter; Spring Data JPA + Redis starters are configured in `application.yml`/compose but no adapter code exists |
| `worker` | `package-info` only ("background jobs (daily-ops)" TODO) | entire worker design — see §7 (TARGET) |

---

## 5. Module inventory (20 modules)

Counts are Wave B (`docs/reports/INTEGRATION_REPORT.md`): Java files / endpoints.
All 20 have contracts (entities where the source owned data, repositories,
service interfaces, delegate-only controllers); **service implementations are
the Wave C+ work** (TASKS Phases 1–6). `reports`, `tenantworkspace` and
`marketing` intentionally own no entities (aggregation / public-facade modules —
duplicating source-owned data would break modularity, INTEGRATION_REPORT ruling 3).

| # | Package | Responsibility | API prefix(es) | Files / endpoints |
|---|---|---|---|---|
| 1 | `auth` (foundation) | login/session/identity for tenant + platform users, roles/members, signup, slug-check, workspace resolution; separates platform vs tenant identity | `/api/v1/auth/*`, `/api/v1/tenant/members`, `/api/v1/tenant/roles` | 53 / 14 |
| 2 | `employees` | employee master, org structure (department/designation/team/location), org-chart, ESS profile | `/api/v1/tenant/employees`, `/organization`, `/org-chart`, `/ess` | 77 / 17 |
| 3 | `payroll` | salary components/templates/structures, payroll runs, payslips, loans, tax profiles/certificates, TDS challans/returns | `/api/v1/tenant/payroll/*` | 94 / 52 |
| 4 | `attendance` | shifts, punch capture, attendance records, holidays, corrections/regularization | `/api/v1/tenant/attendance/*` | 66 / 17 |
| 5 | `leave` | leave types, requests (+segments), balances, append-only ledger, calendar | `/api/v1/tenant/leave/*` | 54 / 9 |
| 6 | `recruitment` | jobs, candidates, interviews, analytics; public careers apply | `/api/v1/tenant/recruitment/*`, `/api/v1/public/careers` | 48 / 12 |
| 7 | `approvals` | approval workflows/steps (shared approval contracts for other modules) | `/api/v1/tenant/approvals/*` | 41 / 7 |
| 8 | `assets` | asset register + assignments | `/api/v1/tenant/assets/*` | 24 / 6 |
| 9 | `billing` | plans, subscriptions (+immutable snapshots), payments, Razorpay order adapter contract | `/api/v1/platform/plans|subscriptions|payments`, `/api/v1/public/plans`, `/api/v1/auth/razorpay-order` | 68 / 13 |
| 10 | `communications` | announcements (+acks), polls/votes, helpdesk tickets | `/api/v1/tenant/announcements`, `/polls`, `/helpdesk` | 47 / 13 |
| 11 | `documents` | document records (+access log), letter templates/requests | `/api/v1/tenant/documents`, `/letters/templates|requests` | 39 / 13 |
| 12 | `expenses` | expense claims | `/api/v1/tenant/expenses/*` | 18 / 5 |
| 13 | `lifecycle` | onboarding tasks/templates, probation, exits | `/api/v1/tenant/onboarding`, `/lifecycle/tasks|templates|probation|exits` | 52 / 16 |
| 14 | `marketing` | public facade: careers apply, demo request, public plans (no owned entities) | `/api/v1/public/*` | 21 / 4 |
| 15 | `notifications` | tenant notifications + preferences | `/api/v1/tenant/notifications/*` | 21 / 6 |
| 16 | `performance` | goals, performance reviews, overview | `/api/v1/tenant/performance/*` | 33 / 7 |
| 17 | `platformadmin` | platform console: tenant lifecycle, platform users, dashboard, audit log, settings, monitoring, demo requests; owns the `Tenant` entity | `/api/v1/platform/*` (+ public demo-request facade) | 64 / 20 |
| 18 | `reports` | tenant overview/reports/search aggregation (no owned entities) | `/api/v1/tenant/overview`, `/reports`, `/search` | 51 / 3 |
| 19 | `settings` | tenant settings, tenant audit-log viewer, statutory profile | `/api/v1/tenant/settings`, `/audit-logs` | 25 / 3 |
| 20 | `tenantworkspace` | workspace/overview aggregation contracts (no endpoints/entities yet) | — (aggregation only) | 8 / 0 |

Foundation packages outside the 20: `common`, `tenant`, `infrastructure`,
`worker` (§4.3). Note the prompt's §3.11 LMS module is **not** among the 20 —
recorded as a TODO design item in TASKS Phase 6.

Ownership rulings already taken (INTEGRATION_REPORT): `PlatformUser` owned by
`auth` (platformadmin duplicate deleted); `Tenant` owned by `platformadmin`
(settings slice-entity deleted; settings impls will read via tenant foundation).

---

## 6. Key decisions (ADRs)

### ADR-001 — Java 25 + Spring Boot 3.5.16 instead of prompt §13 NestJS — **DECIDED (user decision)**
Prompt §13 prefers NestJS/Fastify + Prisma + BullMQ; prompt §2 says retain a
sound existing stack, and the user's explicit decision (recorded in
`docs/TASKS.md` Phase 0 and `BACKEND_ARCHITECTURE.md`) is Spring Boot.
Boot 4.x was deliberately not taken (breaking changes; decided before code was
written). Consequences: Spring MVC/Data JPA/Spring Security/Spring Data Redis
replace Nest/Prisma/BullMQ — the BullMQ-equivalent queue and Prisma-equivalent
migration tooling are **not yet chosen/added** (§7, DATABASE_DESIGN §9);
TS assets (31 payroll calculator files) must be ported to Java, not reused.

### ADR-002 — Modular monolith, not microservices — **DECIDED (prompt §0 principle 2, §13)**
"Prefer a well-structured modular monolith over premature microservices."
One deployable Boot jar; module boundaries enforced by ArchUnit rule 1 today
and by the extraction path in §4.2 later. Splitting requires demonstrated need.

### ADR-003 — Physical table naming: snake_case Java vs Prisma PascalCase — **DECIDED (Wave E, 2026-12-09): Java snake_case is canonical**

Decision: the physical schema is the Java `@Table` names (snake_case), frozen
in `db/migration/V1__baseline.sql`. This repo starts on a **fresh** database —
the Wave A scope was frontend code only and legacy Prisma data is not being
migrated (`docs/reports/MIGRATION.md`), so there is nothing to map onto
PascalCase tables. Mapping onto legacy names later, if data is ever imported,
is a separate data-migration wave. The singular/plural inconsistency noted
below (`employee` vs `payroll_runs`, prefixed `payroll_payslips`) is accepted
technical debt: renaming 20 tables to normalize would churn every module for
no behavioural gain.
Java entities use snake_case `@Table` names while the legacy Prisma schema had
no `@@map`, i.e. PascalCase Postgres tables (e.g. Prisma `Tenant` → Java
`tenant`). Naming is also internally inconsistent today: singular
(`tenant`, `employee`, `department`, `session`) vs plural (`payroll_runs`,
`payments`, `plans`, `subscriptions`, `announcements`, `notifications`) vs
prefixed (`payroll_payslips`, `document_file`). **Decision needed before any
schema is generated/migrated:** either align one convention going forward
(fresh DB) or map Java names onto legacy PascalCase tables (data migration).
Recorded as a common TODO in INTEGRATION_REPORT and per-module docs; do not
let Hibernate generate a baseline until this is settled.

### ADR-004 — ID format: cuid vs UUID vs IDENTITY — **DECIDED (Wave E, 2026-12-09): opaque UUID strings**

Decision: every entity id is an opaque UUID string (`varchar`, generated by
`GenerationType.UUID`), as the 61 majority already were. The four platformadmin
entities that were `IDENTITY` on a `String` were corrected to `UUID` in Wave C;
no `IDENTITY` generation remains (verified in Wave E). The two `settings`
entities keep **application-assigned** ids (the service supplies a UUID) —
compatible with the same column type, and they need no generator because their
ids are minted with the audit row. The concept below still holds: ids are
opaque and never authorization.
Observed mix at snapshot: 61 entities `GenerationType.UUID` on a `String` id;
4 platformadmin entities (`Tenant`, `PlatformSetting`, `PlatformAuditLog`,
`DemoRequest`) `GenerationType.IDENTITY` on a `String` id (inconsistent — needs
review under whichever strategy wins); 2 settings entities have **no** JPA
generation (application-assigned cuid, mirroring Prisma `@default(cuid())`).
Legacy IDs are Prisma cuids. Prompt §12 asks for UUIDs/opaque IDs and warns IDs
are never authorization. Because every id field is typed `String`, switching
strategy is cheap **now** and expensive after data exists — central decision
required before the schema baseline (INTEGRATION_REPORT common TODO).

### ADR-005 — Cross-module references as plain String ids; shared database, `tenant_id` everywhere — **DECIDED (de facto, in code)**
No JPA relations cross module boundaries (ArchUnit would forbid the imports);
relationships between modules are `String` id columns + tenant-scoped
repository queries in the owning service. One shared DB/schema for all tenants
(prompt §5.2); tenant-owned tables carry `tenant_id`. Composite FKs
`(tenant_id, employee_id)` are TARGET (prompt §5.2) — not present in current
entity mappings except ordinary single-column FKs inside `leave`.
See `docs/architecture/DATABASE_DESIGN.md` and `docs/architecture/MULTI_TENANCY.md`.

### ADR-006 — Tenant identity is server-derived from hostname, never client input — **DECIDED (prompt §5.1), foundation landed, wiring pending**
`tenant` package (§4.3) implements normalization + fail-closed resolution
against a registry port; `CurrentUserProvider` contract binds tenant id to the
resolved session. Remaining: DB registry impl, request filter, replacing
controller `X-Tenant-Id` header placeholders, RLS transaction binding.
Details and checklist in `docs/architecture/MULTI_TENANCY.md`.

---

## 7. Background jobs / worker — TARGET design (nothing built yet)

CURRENT: `worker/` is a `package-info` placeholder; no `@Scheduled`, `@Async`,
queue client, outbox table, or Redis usage in Java at snapshot. Redis 7 runs in
compose with a data volume, ready as the substrate.

TARGET (prompt §14, adapted to the Java stack):

- **Deployment:** separate worker process(es) from the same codebase
  (Spring profile / main class split), scalable independently of the web app;
  never in-process timers for business-critical schedules (payroll actions,
  leave accrual, reminders).
- **Job catalogue:** tenant provisioning + domain verification; invitations,
  email, notifications, reminders; attendance aggregation/rosters; leave
  accrual/expiry; payroll calculation, payslip generation, payment exports,
  report generation; file scanning, imports/exports, document conversion,
  e-sign callbacks; workflow/SLA timers; billing dunning, provider webhooks,
  usage metering.
- **Payload contract:** every job carries validated `tenantId`, actor/system
  identity, correlation id, and idempotency key; the worker re-validates tenant
  status + target ownership before any sensitive write (a suspended tenant's
  queued job must not execute side effects). `TenantContextHolder` is
  ThreadLocal and does **not** propagate — payload must carry the context
  explicitly and the worker must set/clear it per job (documented in the class).
- **Reliability:** transactional outbox/inbox for domain events + webhooks;
  retry only idempotent operations with exponential backoff; dead-letter queue
  with operator-visible, payload-redacted state and safe replay; per-job
  timeouts, concurrency limits and tenant fairness/quotas.
- **Stack choice pending:** Redis-backed queue library for Spring (e.g. a
  BullMQ-analogous Redis Streams/queue starter) vs scheduled-DB-jobs
  (e.g. ShedLock-style) — decide with the `infrastructure` foundation wave;
  the module boundary (contracts in `common`/foundation ports) must not change
  either way.

---

## 8. Observability — TARGET (minimal today)

CURRENT: no Actuator/metrics/tracing/error-tracking dependency in `pom.xml`;
no structured-logging configuration in `application.yml`. The only logging in
the kernel is `GlobalExceptionHandler`'s server-side `slf4j` error log
(message never leaks internals to clients). Healthchecks exist only at the
compose level (postgres/redis containers).

TARGET (prompt §16): structured JSON logs with request/correlation id, actor,
tenant, module, operation (secrets/PII redacted); Actuator health/readiness/
liveness that expose no secrets or tenant data; metrics for API latency/error
rate, queue depth/failures, DB pool, per-tenant usage, payroll job duration,
email/payment-provider status; distributed tracing across API→DB→queue→storage
→providers where practical; error tracking with release metadata and scrubbed
payloads; alerts for error spikes, failed provisioning, payroll-job and
payment-webhook failures, queue backlog, backup failures, and suspected
cross-tenant access (tie-in: §5.4 tests in `docs/architecture/MULTI_TENANCY.md`).

---

## 9. Known gaps / blockers (from this snapshot)

| # | Gap | Impact | Reference |
|---|---|---|---|
| G1 | Service implementations absent at Wave B baseline (interfaces only; Wave C slices landing per TASKS) | app context/startup and all data flows blocked until impls land; INTEGRATION_REPORT warns controllers fail without impl beans at runtime | TASKS Phases 1–6 |
| G2 | ~~No DB schema / migration tooling~~ — **resolved in Wave E** | Flyway `V1__baseline.sql` (67 tables, 52 indexes, 3 intra-`leave` FKs) applies before Hibernate validation; verified against a live PostgreSQL 16 (Flyway migrate + `ddl-auto: validate`) | DATABASE_DESIGN §9 |
| G3 | Tenant resolution not wired (no filter, no DB registry, no Caddy host routing, no apex/admin/suffix config); controllers use `X-Tenant-Id` header placeholders | §5.1 host-based isolation not yet effective end-to-end | MULTI_TENANCY §1 |
| G4 | Auth impls absent; hashing + session-mechanism decisions pending | login/session flows are contracts only | TASKS Phase 1; auth module doc §6 |
| G5 | No RLS, no composite FKs, no `@Version` optimistic locking anywhere | DB-layer defense-in-depth (prompt §5.2) is entity-column-only today | DATABASE_DESIGN §§1,4,5 |
| G6 | Public-route overlap to verify: `/api/v1/public/careers` declared by both `marketing` and `recruitment` controllers; `/public/plans` by `marketing` and `billing`; `/public/demo-request` by `marketing` and `platformadmin` | check method-level overlap before first run — ambiguous mappings fail context startup | §3, controller scan at snapshot |
| G7 | Compose password-default mismatch; DB/Redis ports published; Caddy not in compose | local first-run friction; production-exposure risk if reused as-is | §2.1 |
| G8 | Worker, infrastructure adapters, cache, queue, storage, email: placeholders/starter-deps only | §7/§8 targets unmet; Redis running but unused | §4.3, §7 |

Related docs: `docs/architecture/DATABASE_DESIGN.md` (data layer), `docs/architecture/MULTI_TENANCY.md`
(isolation), `docs/architecture/BACKEND_ARCHITECTURE.md` (module conventions),
`docs/reports/INTEGRATION_REPORT.md` (Wave B evidence), `docs/TASKS.md` (live status).
