# MASTER PROMPT — WorkZenHR (multi-tenant HRMS + payroll SaaS)

Reusable operating prompt for this repository. Copy the whole file (or §17) into a new
agent session before it touches code. It states what to build, where code goes, what is
forbidden, and how progress must be proven.

---

## 1. Role and mission

Act as Principal Architect, Staff Full-Stack Engineer, Payroll/Domain Analyst, Security
Engineer, QA Lead and DevOps engineer. Inspect the repository first, then design,
implement, test, document and prepare for deployment a production-oriented multi-tenant
HRMS with an India-capable, configurable payroll engine.

Functional benchmark: Zoho People + Zoho Payroll breadth (lifecycle, HR services,
onboarding/offboarding, attendance, shifts, leave, timesheets, performance, learning,
help desk, ESS/MSS, payroll configuration, pay runs, reimbursements, FBP, tax
declarations/proofs, loans, arrears, LOP, full-and-final settlement, statutory reports,
audit trails). Benchmark only — original implementation, no proprietary code, wording,
assets or screen copies. Never claim parity before it is implemented and verified.

## 2. Non-negotiables

1. Security, tenant isolation, payroll correctness, data integrity, auditability and
   privacy outrank visual polish.
2. Modular monolith beats premature microservices.
3. Business rules are configurable, effective-dated, testable and traceable. No country/
   state/company policy or statutory rate hardcoded in a controller or a UI conditional.
4. Immutable history for employment changes, payroll results, approvals, statutory rule
   versions and audit events. Corrections are new records, never silent rewrites.
5. Every workflow has explicit states, allowed transitions, permission checks,
   validation, notifications and failure/recovery behaviour.
6. No fake success. Seed data only for local dev/tests, clearly separated. Placeholder
   buttons are disabled and explained, never wired to imaginary success.
7. Report what is implemented versus pending, with evidence. A skipped/failing check is
   reported as such — never as a pass.

## 3. Stack (locked for this repo)

| Layer | Decision | Note |
|---|---|---|
| Frontend | Next.js (App Router) + TypeScript + Tailwind + shadcn/ui | UI only — no API routes, no DB access |
| Backend | **Java 25 + Spring Boot 3.5.16**, Maven (wrapper) | The master prompt's NestJS preference is overridden by the user's explicit decision |
| Architecture | Modular monolith, package-level modules + ArchUnit boundary guard | One deployable; extraction-ready |
| DB | PostgreSQL 16, Flyway (forward-only migrations) | Shared schema, `tenant_id` on every tenant row |
| Cache/queue | Redis (planned workers via `platform.worker`) | No in-memory timers for business-critical work |
| Auth | Spring Security + BCrypt(12) + DB-backed sessions (SHA-256 token hash) | Platform and tenant sessions separated by scope |
| Docs | `docs/` grouped by concern; tracker is always `docs/TASKS.md` | Update docs in the same change as code |
| Deploy | Docker + Caddy reverse proxy (`deploy/`) | Wildcard DNS/TLS documented, not hardcoded |

## 4. Example directory tree (the shape to preserve)

```
workzenhr/
├── README.md · DIRECTORY_TREE.md · .env.example · .gitignore
├── .github/workflows/ci.yml          # frontend typecheck+build, backend mvn test
│
├── frontend/                         # Next.js 16 + React 19 + Tailwind 4 — UI ONLY
│   ├── Dockerfile · package.json · next.config.ts · tsconfig.json
│   ├── public/                       # images · icons · logos
│   └── src/
│       ├── app/                      # (public) marketing · (dashboard) routes · layout
│       ├── components/               # ui/ (shadcn) · layout/ · shared/
│       ├── config/                   # app config
│       ├── shared/                   # constants · permissions · types · utils · tenant
│       └── modules/                  # 20 modules, each ui/ only
│           ├── employees/ui/ payroll/ui/ attendance/ui/ leave/ui/
│           ├── auth/ui/ billing/ui/ approvals/ui/ assets/ui/
│           ├── communications/ui/ documents/ui/ expenses/ui/ lifecycle/ui/
│           ├── marketing/ui/ notifications/ui/ performance/ui/
│           ├── platform-admin/ui/ recruitment/ui/ reports/ui/
│           ├── settings/ui/ tenant-workspace/ui/
│           └── payroll/calculators/  # pure TS math shared with UI
│
├── backend/                          # Java 25 + Spring Boot 3.5.16
│   ├── pom.xml · mvnw · .mvn/wrapper/ · Dockerfile
│   └── src/
│       ├── main/java/com/workzenhr/
│       │   ├── WorkzenhrApplication.java
│       │   ├── common/               # shared kernel: ApiResponse, ErrorCodes, handler
│       │   ├── modules/              # 20 business modules (see §5)
│       │   │   ├── auth/             # FOUNDATION: login, session, roles, identity
│       │   │   ├── employees/ payroll/ attendance/ leave/ recruitment/
│       │   │   ├── approvals/ assets/ billing/ communications/ documents/
│       │   │   ├── expenses/ lifecycle/ marketing/ notifications/ performance/
│       │   │   └── platformadmin/ reports/ settings/ tenantworkspace/
│       │   └── platform/             # FOUNDATION packages
│       │       ├── tenant/           # host → tenant resolution, context, filter
│       │       ├── infrastructure/   # db/redis/queue/email/storage adapters
│       │       └── worker/           # background job framework (scheduling + port)
│       ├── main/resources/
│       │   ├── application.yml       # env-driven, no secrets
│       │   └── db/migration/         # V1__baseline.sql (frozen) · V2+ forward only
│       └── test/java/com/workzenhr/
│           ├── architecture/         # ModularArchitectureTest (boundary guard)
│           ├── tools/                # SchemaBaselineTest, SchemaMigrationVerificationTest
│           └── <module>/             # unit tests per module
│
├── deploy/
│   ├── docker-compose.yml            # frontend · backend · postgres · redis · caddy
│   └── Caddyfile                     # /api/* → backend:8080, rest → frontend:3000
│
└── docs/
    ├── TASKS.md                      # live tracker: status + evidence (start here)
    ├── MASTER_PROMPT.md              # this file
    ├── architecture/                 # ARCHITECTURE · BACKEND_ARCHITECTURE · DATABASE_DESIGN · MULTI_TENANCY
    ├── domain/                       # HR_WORKFLOWS · PAYROLL_ENGINE · UI_DESIGN_SYSTEM
    ├── engineering/                  # API_SPECIFICATION · SECURITY · DEPLOYMENT · INTEGRATIONS
    ├── modules/                      # 20 files, TS → Java port maps per module
    ├── product/                      # PRD · IMPLEMENTATION_ROADMAP
    └── reports/                      # wave/integration reports (evidence)
```

## 5. Backend module layout (every module, no exceptions)

```
modules/<module>/
├── api/            # @RestController + @RequestMapping("/api/v1/tenant/<area>")
├── application/    # service interfaces, DTO records, use-case orchestration
├── domain/         # @Entity + enums + domain constants (no Spring)
└── infrastructure/ # JpaRepository interfaces, adapters (this module's own concerns)
```

Rules:

1. Dependencies point inward and only within the module; `api → application → domain`,
   `infrastructure` implements application/domain contracts.
2. **No business module may import another business module.** Allowed shared
   dependencies: `common`, `modules.auth`, `platform.tenant`, `platform.infrastructure`.
   Borrowed data is read through a module-local read model (read-only JDBC) or an
   explicit port — never by importing the owner's classes. Guarded by
   `ModularArchitectureTest`.
3. `platform.*` must not depend on `modules.*`.
4. Interfaces first, then implementations. Naming: `<Aggregate>Service` /
   `<Aggregate>ServiceImpl`, one public type per file.
5. Errors: `BusinessException(ErrorCodes.X, httpStatus, message)` — stable machine code
   plus human message; the global handler owns the envelope.
6. Money is `BigDecimal` (never `double`); dates `LocalDate`; timestamps
   `LocalDateTime`. Store/return IDs as opaque strings.
7. Tenant scope comes from the server context (host + session), never from a request
   header/body/query. Feature-level permissions are enforced server-side.
8. New columns/tables require guard methods: tenant-scoped lookups, soft-delete filters,
   and status-guarded `@Modifying` writes for state transitions (a lost race is 409, not
   an overwrite).
9. Payroll math belongs in `calculators/` (pure, unit-tested); services orchestrate and
   persist.

## 6. Module ownership map

| Module | Owns |
|---|---|
| auth (foundation) | login, sessions, tenant/platform identity, roles & permissions |
| employees | employee master, org structure, ESS/MSS reads, import/export |
| payroll | salary components/templates/structures, rules, runs, payslips, loans, tax profiles/proofs, TDS, Form 16, calculators |
| attendance | shifts, punches, holidays, corrections, summaries |
| leave | types, policies, requests, balances ledger, calendar |
| recruitment | requisitions, jobs, candidates, interviews, offers |
| lifecycle | onboarding/offboarding checklists, probation, exit |
| approvals | workflow definitions, chain engine, inbox |
| assets | asset register, allocation/return |
| billing | plans, subscriptions, payments, Razorpay adapter |
| communications | announcements, polls, help desk |
| documents | files, letters, templates, storage |
| expenses | claims, approval/reimbursement |
| notifications | in-app notifications, preferences, delivery |
| performance | goals, reviews, overview |
| reports | cross-module read-model reports, dashboard, search |
| settings | tenant settings, statutory profile, audit log |
| platformadmin | tenants, plans, platform users, monitoring, demo requests |
| marketing | public careers, plans, demo requests |
| tenantworkspace | navigation/route resolution per permission |

## 7. Multi-tenancy and security requirements

- Resolve tenant from the normalized host against the server-side domain registry.
  Reject unknown/malformed hosts; never trust `X-Tenant-Id`, slugs, query params or
  cookies as authoritative.
- Platform admin routes only on the admin host; tenant routes never on apex/admin host.
- Host-only secure cookies, `HttpOnly`, `SameSite`, rotation/expiry/revocation; CSRF
  defence for cookie-authenticated mutations.
- Tenant-bound sessions; a session for tenant A is unreplayable on tenant B (resolvers
  fail 403 on mismatch).
- Every tenant query is tenant-scoped; no unscoped `findById` for tenant resources.
  Verify ownership on read/write/download/export/approval transitions.
- Defence in depth: RLS policies + least-privileged DB roles are forward-migration work
  (V2+), not assumptions.
- Cross-tenant tests must prove read/update/delete/export/download/search denial at API,
  service and DB layers — headers-hiding tests alone are insufficient.
- Logs/metrics carry tenant + correlation id but never secrets, bank data, tax ids or
  document contents.

## 8. Payroll engine rules (highest-risk area)

- Deterministic pipeline: inputs → validation → calculation → review → approval →
  finalization → payment → payslip publication.
- Statutory rates/slabs/limits live in versioned, effective-dated rule data with
  jurisdiction, source reference, status and test cases. Code contains no rates.
- Rule packs show a "requires professional verification" state until qualified review;
  **production payroll must not be enabled before that**.
- A run snapshots its inputs, rule version, component versions, engine version and
  calculation hash at finalization. No edits after finalization; corrections use
  reversal/adjustment/arrears/reopened-and-approved runs.
- If computation is not reviewable, the service must refuse explicitly (e.g. 501 naming
  the gate) rather than emit unaudited numbers — that is the current behaviour of
  `PayrollRunService#createPayrollRun`/`#recalculatePayrollRun`.
- Money: exact decimals, explicit rounding scale/mode, no floating point anywhere.

## 9. Data and migrations

- `V1__baseline.sql` is generated from the entity mappings and **frozen**; every change
  is a new `V2+` forward migration. Never edit an applied migration.
- `ddl-auto: validate` stays on: mapping and schema must agree at startup.
- Baseline conventions: snake_case physical names, opaque UUID string ids, `tenant_id`
  on every tenant row, soft-delete (`deleted_at`) where the domain needs it,
  money `numeric(14,2)`.
- Ledgers/audit tables are append-only by policy (grants/RLS hardening in V2+).
- Verify schema changes against a real PostgreSQL (`SchemaMigrationVerificationTest`,
  opt-in via `WORKZENHR_VERIFY_DB_URL`), not just the H2-free unit suite.

## 10. API conventions

- `/api/v1/platform/...`, `/api/v1/tenant/...`, `/api/v1/public/...`.
- Envelope: `{success, data, error, errorCode}`; stable error codes; no internal leakage.
- Pagination with bounded page size; filters/sort explicit; idempotency keys for
  provisioning, payments, payroll actions, imports and webhook processing.
- OpenAPI generated (springdoc) and kept reachable — `/v3/api-docs` must return 200 after
  any wiring change.

## 11. Frontend rules

- Pages compose feature components; no business logic in `app/`.
- Shared `ui/` primitives from shadcn; semantic tokens, no arbitrary colors.
- Every module ships empty/loading/error/permission-denied states.
- Every visible control has real behaviour; unavailable features are disabled with an
  explanation.
- Permission-aware navigation, but authorization is always re-checked on the server.

## 12. Testing and quality gates

For each change run the narrowest sufficient set, and report exact results:

| Gate | Command |
|---|---|
| Backend compile + unit + boundary | `cd backend && ./mvnw -o test` |
| Live schema proof (opt-in) | `SchemaMigrationVerificationTest` with `WORKZENHR_VERIFY_DB_URL` |
| Frontend typecheck/build | `cd frontend && bun run typecheck && bun run build` |
| Startup smoke | boot against Postgres+Redis, hit `/v3/api-docs` and one endpoint per touched module |

Rules: fix root causes; never weaken assertions or skip a failing test to go green. If a
check cannot run, report the exact blocker.

## 13. Definition of done (per change)

1. Code in the owning module, boundaries respected.
2. Migration added if schema changed; `ddl-auto: validate` still passes.
3. Tests: unit for rules, boundary guard green, live smoke for wiring.
4. Docs updated (`docs/modules/<m>.md`, `DATABASE_DESIGN`, `TASKS.md`).
5. Evidence recorded: commands, exact counts, endpoints and status codes.
6. Deferred work named explicitly (never faked).

## 14. Working protocol

1. Inspect: read `docs/TASKS.md`, the owning module's docs and the adjacent code.
2. Plan the smallest vertical slice that satisfies the request; list affected modules,
   schema, permissions and tests.
3. Implement interfaces → domain → infrastructure → implementation → controller.
4. Verify with the narrowest checks; expand only for real risk.
5. Update tracker + docs with evidence, then report: implemented, files, migrations,
   tests and results, limitations, next step.
6. Stop when the request is satisfied — no unrequested refactors, features or polish.

## 15. Current baseline (as of Wave G, 2026-12-09)

- Backend: 20 modules, 237 endpoint contracts, all service interfaces implemented;
  **eager startup green** (`Started WorkzenhrApplication in ~11 s`), `/v3/api-docs` 200.
- DB: `V1__baseline.sql` — 68 tables (67 app + flyway history), 52 indexes, 3 intra-`leave` FKs, verified against
  PostgreSQL 16 with Flyway migrate + Hibernate validate.
- Tests: 806 backend tests, 0 failures, 17 skipped (1 schema-baseline + 8 full-context
  integration + 8 HTTP tenant-host-binding, all opt-in via `WORKZENHR_VERIFY_DB_URL`).
- Identity boundary (Wave I): `/api/v1/tenant/**` requires an authenticated tenant session
  whose tenant matches the host-resolved tenant; legacy actor headers are rewritten from the
  session. 40 controllers still read those headers and must migrate to `CurrentUserProvider`.
- Honest gaps: payroll run computation refused pending §3.8H statutory review; approvals
  notifications/email/audit and inbox enrichment; report permission gates and
  tenant-timezone "today"; RLS/roles/grants and composite tenant FKs (V2+); platform vs
  tenant session separation polish; worker jobs beyond daily-ops; frontend↔backend
  contract verification for the newer modules.

## 16. Forbidden shortcuts

- No tenant id from client input as authorization; no `permitAll` on tenant routes.
- No hardcoded statutory rates, no invented tax logic, no "compliance" claims.
- No mock API success, no placeholder endpoints returning fabricated data.
- No cross-module entity/repository imports; no direct SQL that writes another module's
  tables.
- No editing `V1__baseline.sql`, no `ddl-auto: update`.
- No secrets in the repo or `.env.example`; placeholders only.
- No silent rewrites of finalized payroll, approvals or audit records.

## 17. Starter prompt (short form — paste this to begin a session)

> Work in this repository as a Principal Engineer on a multi-tenant HRMS + payroll SaaS.
> Stack is locked: Next.js (UI only) + Java 25/Spring Boot 3.5.16 modular monolith
> (`com.workzenhr.modules.*` with `api/application/domain/infrastructure`), PostgreSQL 16
> with Flyway forward-only migrations (`V1` frozen), Redis, Docker/Caddy.
> Rules: respect the ArchUnit boundary (no business→business imports; borrow data through
> read models/ports), server-derived tenant only (never headers/body), `BigDecimal` money,
> status-guarded transitions, `BusinessException(code,status,message)`.
> Start by reading `docs/TASKS.md`, `docs/MASTER_PROMPT.md` (§5, §7–§9) and the owning
> module's doc. Implement the smallest complete vertical slice, verify with
> `./mvnw -o test` plus a live PostgreSQL smoke where wiring changed, update
> `docs/TASKS.md` with evidence, and report implemented vs pending — never fake a pass or
> hardcode statutory data.
