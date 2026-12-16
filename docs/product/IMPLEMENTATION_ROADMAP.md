# Implementation Roadmap — WorkZenHR (Phases 0–8)

| Field | Value |
|---|---|
| Status | Baseline roadmap, grounded in repository state at 2026-12-09 |
| Source | Prompt §20 (phases), §15 (quality gates), §22 (working/reporting rules); tailored to actual state in `docs/TASKS.md`, `docs/reports/INTEGRATION_REPORT.md`, `docs/architecture/BACKEND_ARCHITECTURE.md` |
| Tracker of record | `docs/TASKS.md` (integrator-owned; this roadmap states phase intent, gates, and dependencies — checklist truth lives there) |
| Companion | `docs/product/PRD.md` (personas, use cases, §21 acceptance mapping) |

**How to read statuses.** DONE requires verification evidence recorded in
`docs/TASKS.md` (prompt §22). "Contracts present" (skeleton entities /
repositories / service interfaces / controllers) never counts as a phase
deliverable by itself — a phase ships *working vertical slices*: domain
rules, permissions, lifecycle states, audit, notifications where applicable,
and automated tests (§3 preamble, §20).

**Standing gates (apply at every phase, prompt §15).** No phase is DONE
until its gate row below has actually run and passed:

- Frontend: `bun run typecheck` (or `npm run typecheck`) and `bun run build`
  in `frontend/` — scripts verified in `frontend/package.json`; `lint`
  exists as a script but no lint *pass* is recorded yet at baseline (§9 of
  PRD criterion 19) and must be evidenced, not assumed.
- Backend: `.\mvnw.cmd test` in `backend/` (compile + ArchUnit boundary
  test), plus the phase's new unit/integration/security tests.
- Migrations validate against a real PostgreSQL once persistence slices
  land; production build (`docker compose up --build` in `deploy/` for the
  local stack) at phase boundaries that touch deployables.
- Never disable/skip/weaken a failing test to pass a gate; fix root cause
  or record the exact environment blocker (§15).

## Dependency map

```mermaid
graph TD
  P0["Phase 0 — Baseline<br/>DONE"] --> P1["Phase 1 — Foundation<br/>IN_PROGRESS"]
  P1 --> P2["Phase 2 — Platform admin & billing"]
  P1 --> P3["Phase 3 — Org setup & core HR"]
  P2 --> P3
  P3 --> P4["Phase 4 — Lifecycle & workforce ops"]
  P4 --> P5["Phase 5 — Payroll & compensation"]
  P3 --> P5
  P4 --> P6["Phase 6 — Talent, engagement, ESS/MSS"]
  P5 --> P6
  P6 --> P7["Phase 7 — Analytics, integrations, commercial maturity"]
  P5 --> P7
  P2 --> P7
  P7 --> P8["Phase 8 — Production hardening & release"]
  P5 -->|professional verification gate| P8
```

Hard dependencies worth stating plainly:

- Nothing tenant-scoped is safe to build on placeholder tenant headers —
  Phase 1 resolution/context must land before Phase 3+ slices are exposed.
  (Early Wave C slices for employees/leave/attendance are being built
  against the in-flight Phase 1 contracts; they are not gate-passed until
  integration with the finished foundation is verified.)
- Payroll (Phase 5) consumes approved attendance/leave/compensation inputs
  — it cannot be accepted before Phases 3–4 slices produce payroll-ready
  summaries, and its statutory packs additionally depend on external
  qualified reviewers.
- Reports/analytics (Phase 7) depend on read-model/event contracts from
  every source module; they are not a substitute for source modules.

---

## Phase 0 — Repository audit & architecture baseline

**Status: DONE** (evidence in `docs/TASKS.md` Phase 0 / Wave A–B logs,
2026-12-09; §19 documentation set completed by Wave C agents and closed
out by the integrator).

Delivered:

- Repo inspected (`D:\hrms` Next.js monolith); physical split created:
  `frontend/` (UI-only closure copy, 422 files, 284/284 `ui` files),
  `backend/`, `deploy/`, `docs/`.
- Frontend baseline: typecheck + production build pass.
- Backend modular skeleton: Java 25 + Spring Boot 3.5.16 (ADR-001 in PRD
  §2 — prompt §2 permits retaining a sound stack; NestJS preference in
  prompt §13 deliberately not adopted), 20 modules, 904 module files,
  237 endpoints, 67 entities, `mvn test` BUILD SUCCESS, ArchUnit boundary
  test passing, 20 per-module spec docs in `docs/modules/`.
- Local deploy skeleton: `deploy/docker-compose.yml` + `Caddyfile`.
- `.env.example`, this roadmap, and PRD §19-baseline docs: Wave C
  deliverables (this wave).

Gate (recorded): frontend build+typecheck pass; `mvn test` BUILD SUCCESS.
Known baseline caveats carried forward (not Phase 0 failures): no service
implementations (app context will not start end-to-end), no lint-pass
evidence, placeholder tenant/actor headers in controllers.

## Phase 1 — Foundation, public site, authentication, multi-tenancy

**Status: IN_PROGRESS** — tenant foundation, auth foundation, and common
error kernel implementations are the Wave C (2026-12-09) workstreams per
`docs/TASKS.md`. Nothing here is claimed done until tests are recorded.

Scope (prompt §20 Phase 1, tailored):

- Server-side hostname → tenant resolution (normalized host, unknown/
  suspended/unverified rejected, no header/body tenant trust) + unit tests;
  tenant context propagation design (server-derived, transaction-local) +
  RLS strategy (with `DATABASE_DESIGN`/`MULTI_TENANCY` docs).
- Auth foundation: password hashing decision + implementation (BCrypt vs
  TS-scrypt migration), session service, `CurrentUserProvider` impl
  replacing placeholder `X-Tenant-Id`/`X-Actor-*` reads, stable error
  kernel (`BusinessException(code, status)` + global handler keeping the
  `{success, data, error}` envelope).
- Platform vs tenant session separation (host-based; includes resolving
  the `admin.<base>` vs `platform.<base>` canonical-label divergence —
  PRD §3.2).
- Public marketing surface final wiring (routes exist in UI; acquisition
  endpoints depend on `marketing` impls + Phase 2 provisioning).
- Decisions due this phase, before legacy data exists: ID format
  (cuid/String vs UUID generation), table naming (PascalCase Prisma vs
  snake_case JPA alignment), PATCH absent-vs-null presence tracking
  (`docs/reports/INTEGRATION_REPORT.md` open items).

Exit gate:

- Backend unit tests for resolver (known/unknown/suspended/custom-domain/
  malformed/forwarded-host cases), session service, and error envelope;
  `mvn test` green incl. ArchUnit.
- Cross-tenant security test *design* in place; executable cross-tenant
  tests require a running app + DB — tracked honestly into Phase 8
  (`docs/TASKS.md`: "needs running app + DB"), not faked here.
- Frontend typecheck+build pass against the new auth/contracts where
  touched.
- OpenAPI generation (springdoc) is listed TODO in `docs/TASKS.md` Phase 1;
  the gate either lands it or explicitly defers it with a recorded reason.

## Phase 2 — Platform administration & billing foundation

**Status: TODO** (contracts ready: `platformadmin` 20 endpoints,
`billing` 13 endpoints).

Scope: tenant lifecycle impls (activate/suspend/restore) on the
`platformadmin` contracts; idempotent tenant provisioning workflow with
owner invitation (placed here with billing per `docs/TASKS.md`, after the
Phase 1 resolver); plans/subscriptions/payments impls behind a
payment-provider interface (Razorpay optional/configurable); usage
metering & entitlement enforcement server-side; final plan names/prices/
limits decided by platform admins (placeholder tiers only until then —
PRD §6); platform dashboard metrics only from documented formulas over
real data.

Dependencies: Phase 1 (resolver, auth, sessions). Exit gate: provisioning
idempotency + duplicate-request tests; billing webhook signature/
idempotency tests (with provider test doubles, clearly labelled);
suspended-tenant cannot authenticate/write tests; `mvn test` + frontend
build green.

## Phase 3 — Organization setup & core HR

**Status: IN_PROGRESS (early slice)** — employees vertical slice
implementation (create/list/get/update/status/import-export + unit tests)
is a Wave C workstream; organization/departments/designations impls TODO
on ready contracts (`docs/TASKS.md`).

Scope: setup wizard flow; legal entities/locations; departments/
designations/teams; employee master with effective-dated history and
lifecycle-state transitions; bulk import/export (mapping, preview,
row-level errors, idempotency, audit); RBAC/ABAC server-side enforcement
(first real permission gates, incl. sensitive-field masking); organization
dashboard; employee data-change requests.

Dependencies: Phases 1–2 (identity, tenant context, provisioning).
Exit gate: employee-slice unit + authorization tests (incl. mass-
assignment and self-approval negatives per §15); import rollback/retry
tests; frontend verified against the live endpoints for this slice before
moving on (per `docs/reports/INTEGRATION_REPORT.md` "next step" rule: verify each
slice on the real frontend, then next module).

## Phase 4 — Employee lifecycle & workforce operations

**Status: IN_PROGRESS (early slices)** — leave and attendance
implementations are Wave C workstreams; onboarding/offboarding impls and
payroll-input integration TODO (`docs/TASKS.md`).

Scope: candidate preboarding + offers; versioned onboarding checklists;
offboarding/exit clearances; shifts, attendance capture + regularization,
period locks; leave policy engine + ledger (accrual/proration/carry-
forward/expiry/LOP conversion) with unit tests for each rule family
(§15); holiday calendars; **timesheets placement decision** (no dedicated
module exists among the 20 — extend `attendance` or add a module, recorded
as an ADR-style decision before building); payroll-ready
attendance/leave summaries as the Phase 5 input contract.

Dependencies: Phase 3 (employee master, hierarchy for approvals).
Exit gate: leave/attendance rule unit tests incl. overnight shifts,
grace/rounding/overtime, sandwich rules, proration edges; approval-chain
tests; payroll-input summary tests used later as Phase 5 fixtures.

## Phase 5 — Payroll & compensation

**Status: TODO — largest workstream.** Contracts ready (`payroll`:
52 endpoints, 94 files); the 31 TS calculators were inventoried only
(`docs/modules/payroll.md`, phased P0 engine core → P2).

Scope: P0 calculator port (structure, components, prorating/LOP) →
salary components/templates, effective-dated compensation, groups/
schedules → arrears, reimbursements, FBP, declarations/proofs, loans/
advances → run lifecycle with maker-checker, finalize snapshots,
payslips, payment recording, journals → India statutory rule packs
(PF/ESI/PT/LWF/TDS) as effective-dated, versioned, test-cased data —
**never hardcoded rates**.

**Professional-verification gate (blocking):** every statutory rule pack
ships in "configuration requires professional verification" state and
production payroll stays disabled for a tenant until qualified
payroll/legal review approves its configuration (prompt §3.8H guardrails
5–6, §20 Phase 5). No schedule pressure overrides this gate.

Dependencies: Phases 3–4 (compensation history, approved inputs), Phase 2
(not billing — payroll payments use their own provider abstraction).
Exit gate: deterministic calculation tests per component/rule incl.
negative/zero net, off-cycle, FnF, resettlement; arrears-delta tests
against finalized snapshots; reconciliation tests (payroll ↔ payments ↔
journal); frontend payroll journeys verified end-to-end.

## Phase 6 — Talent, engagement, and employee services

**Status: TODO** (contracts ready: `recruitment` 12, `performance` 7,
`communications` 13, `documents` 13, `notifications` 6 endpoints).

Scope: ATS + offer→preboarding handoff; performance/goals/appraisals;
help desk/cases incl. confidential grievance handling; announcements/
surveys; document storage with authorized signed URLs + e-sign adapter
(legality claimed only with a compliant provider/config); ESS/MSS
completion on server-enforced own/hierarchy rules; **LMS design**
(module absent from the current 20 — design before build, §3.11).

Dependencies: Phases 3–4 (employee/hierarchy), Phase 5 only for
reimbursement/FBP-adjacent ESS items. Exit gate: signed-URL authorization
+ expiry tests; candidate/employee data-separation tests; confidential-
case access tests; ESS/MSS negative-access tests.

## Phase 7 — Advanced analytics, integrations, and commercial maturity

**Status: TODO.**

Scope: reports read-models/event contracts + custom/scheduled reports
with permission-scoped, documented metrics; provider integrations (email/
SMS/push behind adapters, accounting, biometric, calendar/SSO) each with
its own contract doc; custom domains (verification → certificate →
canonical host → safe removal); configurable workflow engine (§4:
versioned definitions, idempotent observable execution, safe webhooks —
no user code/SQL execution); webhook/outbox infrastructure; tenant
usage/health dashboards; plan-entitlement hardening from Phase 2.

Dependencies: source modules (Phases 2–6) for read-models; Phase 1 for
event/outbox foundations. Exit gate: report tenant-scope + small-cohort
tests; webhook signature/retry/idempotency tests; custom-domain takeover
tests; workflow replay/audit tests.

## Phase 8 — Production hardening and release

**Status: TODO.** Gate for (and only for) any production claim.

Scope: full security audit + tenant-isolation penetration tests across
API/service/DB-RLS/storage/queue/report layers (§5.4 mandatory matrix);
load/performance baselining (the numeric budgets deferred since Phase 1);
payroll reconciliation sign-off (with the Phase 5 professional-verification
evidence); accessibility review (§21.17); backup/restore drill incl.
point-in-time behaviour where supported; CI/CD pipeline with the standing
gates above, migration validation, smoke tests, rollback procedure;
observability/alerts runbooks; DNS/wildcard-TLS/custom-domain production
runbook; go-live checklist mapping every PRD §9 criterion to evidence.

Exit gate: §21 criteria re-scored honestly in PRD §9 — DONE only where
evidence exists; known critical/high issues zero (§21.19).

---

## Risks & mitigations

| Risk | Impact | Mitigation / where tracked |
|---|---|---|
| Backend is contracts-only at baseline — controllers without impl beans fail at runtime; every PRD "PARTIAL" inherits this | Product cannot run end-to-end until slices land | Vertical-slice order in `docs/reports/INTEGRATION_REPORT.md` (foundation → employees → attendance/leave → payroll); verify each slice on the frontend before next module |
| Placeholder tenant/actor headers treated as trusted context | Cross-tenant data exposure if shipped | Phase 1 replaces them with server-derived context before any tenant slice is exposed (PRD §3.3) |
| Auth decisions open (BCrypt vs scrypt migration; DB-session vs JWT) | Rework / credential migration hazards | Decide in Phase 1 before users exist; legacy hashes handled by migration plan, never plaintext (§9) |
| ID/table-naming/PATCH-semantics decisions deferred | Expensive data migration if legacy data lands first | Phase 1 decision deadline, before persistence slices accept real data (`docs/reports/INTEGRATION_REPORT.md`) |
| Payroll calculator port (31 TS files) underestimated | Phase 5 schedule blowout; correctness risk | P0→P2 phased port (`docs/modules/payroll.md`); deterministic unit tests precede rule packs |
| Statutory packs need qualified external reviewers | Production payroll blocked regardless of engineering speed | Professional-verification gate is explicit (Phase 5); track reviewer engagement as a project dependency, not a code task |
| Scope gaps vs prompt: LMS, timesheets, workflow engine, custom domains | Acceptance criteria 8/16 cannot fully pass on current 20 modules | Named design decisions in Phases 4/6/7; PRD §5.4/§5.6 gaps recorded, not papered over |
| Host-label divergence (`admin.` prompt vs `platform.` frontend) | Broken platform routing/DNS/TLS if layers disagree | Single canonical label decided in Phase 1 across frontend, backend, DNS, `.env.example` |
| Boot 3.5.16 pinned; Boot 4.x deferred | Framework upgrade debt later | Deliberate recorded choice (PRD ADR-001); revisit only behind a green test suite |
| Documentation drift | §21.20 failure; false "done" claims | `docs/TASKS.md` evidence rule; this roadmap + PRD updated when behaviour changes (§19/§22) |

## Phase gate summary

| Phase | Status at 2026-12-09 | Gate evidence required to advance |
|---|---|---|
| 0 Baseline | DONE | Frontend build+typecheck; `mvn test` incl. ArchUnit (recorded) |
| 1 Foundation | IN_PROGRESS | Resolver/session/error-kernel unit tests; `mvn test`; frontend build; auth/ID/naming decisions recorded |
| 2 Platform & billing | TODO | Provisioning idempotency, webhook, suspended-tenant tests; `mvn test`; frontend build |
| 3 Core HR | IN_PROGRESS (employees slice) | Slice unit + authorization tests; import tests; frontend-on-live-endpoints verification |
| 4 Lifecycle & workforce ops | IN_PROGRESS (leave/attendance slices) | Leave/attendance rule + approval tests; payroll-input summary tests; timesheets decision recorded |
| 5 Payroll | TODO | Calculation/reconciliation test suites; statutory packs professionally verified — production enablement blocked until then |
| 6 Talent & services | TODO | Signed-URL, data-separation, ESS/MSS negative-access tests; LMS design approved |
| 7 Analytics & integrations | TODO | Report-scope, webhook, custom-domain, workflow tests |
| 8 Hardening & release | TODO | Security audit, load baseline, restore drill, accessibility review, §21 re-score with evidence |
