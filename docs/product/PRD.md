# PRD — WorkZenHR Product Requirements

| Field | Value |
|---|---|
| Status | Baseline PRD, grounded in repository state at 2026-12-09 |
| Source prompt | `C:\Users\anike\Downloads\HRMS_Master_Project_Prompt_Enhanced.md` (Sections 0, 1, 6, 7, 18, 19, 20, 21 are the primary inputs to this document) |
| Companion docs | `docs/architecture/BACKEND_ARCHITECTURE.md`, `docs/reports/INTEGRATION_REPORT.md`, `docs/TASKS.md`, `docs/reports/MIGRATION.md`, `docs/modules/<module>.md`, `docs/product/IMPLEMENTATION_ROADMAP.md` |
| Tracker of record | `docs/TASKS.md` (owned by the integrator — this PRD does not duplicate its checklists) |

**Honesty rule for this document.** Every capability below is labelled by layer:
UI present (copied frontend) ≠ backend contract present (Spring skeleton) ≠
implementation present (working service logic) ≠ verified (tests run and
recorded). A module is not complete because a page or a CRUD endpoint exists
(prompt §3). Anything payroll- or law-related additionally carries the
prompt's guardrail: *configuration requires professional verification* until
qualified payroll/legal review has approved the relevant rule pack (§3.8H).

---

## 1. Evidence baseline — what actually exists today

Grounded in `README.md`, `docs/architecture/BACKEND_ARCHITECTURE.md`,
`docs/reports/INTEGRATION_REPORT.md`, and `docs/TASKS.md` (Wave A/B evidence,
2026-12-09). This PRD does not re-run those checks; where evidence is
recorded there, it is cited, not re-claimed.

| Layer | Actual state | Evidence |
|---|---|---|
| Physical structure | `frontend/` + `backend/` + `deploy/` + `docs/` in `D:\workzenhr` | `README.md` |
| Frontend (Next.js, UI-only) | Copied from `D:\hrms` with dependency closure — 422 files, 284/284 `ui` files. Build and typecheck pass (Wave A, 2026-12-09) | `docs/TASKS.md` Phase 0 |
| Frontend env consumed | `NEXT_PUBLIC_BASE_DOMAIN`, `NEXT_PUBLIC_MARKETING_URL` (see `.env.example`) | grep of `frontend/src` |
| Backend stack | Java 25 LTS + Spring Boot 3.5.16 modular monolith skeleton (decision recorded in §2) | `docs/architecture/BACKEND_ARCHITECTURE.md`, `docs/TASKS.md` header |
| Backend modules | 20 modules, each `api → application → domain → infrastructure`: 904 module Java files (911 total), 237 endpoints, 67 JPA entities, no duplicate table/entity names | `docs/reports/INTEGRATION_REPORT.md` (verified audit 2026-12-09) |
| Backend tests | `mvn test` BUILD SUCCESS; `ModularArchitectureTest` (ArchUnit module-boundary test) 1/1 pass | `docs/reports/INTEGRATION_REPORT.md` |
| Service implementations | **None yet at skeleton baseline.** Controllers are delegate-only; without impl beans the application context will fail at runtime. Compile/tests are green because no context-start test runs the full app | `docs/reports/INTEGRATION_REPORT.md` "Har module me kya hai (aur kya nahi)" |
| Wave C (in progress at writing) | Tenant foundation, auth foundation, common error kernel, and employees/leave/attendance implementations are `IN_PROGRESS` in `docs/TASKS.md`. They are **not** claimed done anywhere in this PRD until the integrator records test evidence | `docs/TASKS.md` Phase 1, 3, 4 |
| Deploy (local) | `deploy/docker-compose.yml` (frontend + backend + postgres:16 + redis:7), `deploy/Caddyfile` (`/api/*` → backend, rest → frontend) | `deploy/` |
| Legacy Next.js API | **Not** carried into this repo. `/api/v1/...` calls target the new Spring Boot backend once slices land | `README.md` |

Phase 0 (structure + frontend + contracts) is complete per
`docs/TASKS.md`; the §19 documentation set is being completed by the
2026-12-09 Wave C documentation agents and is closed out by the integrator.

## 2. Recorded decision — stack (ADR-style)

**ADR-001: Retain a Java/Spring Boot backend instead of the prompt's
preferred NestJS stack.**

- Prompt §13 prefers NestJS + Fastify + Prisma, but prompt §2 explicitly
  allows retaining an existing stack when it is sound ("retain it when it is
  sound and document a justified decision"). The user's explicit decision,
  recorded at the head of `docs/TASKS.md`, is **Java 25 + Spring Boot
  3.5.16**. This PRD records the decision; it does not re-litigate it.
- Consequences accepted with the modular-monolith shape
  (`docs/architecture/BACKEND_ARCHITECTURE.md`): one deployable, 20 self-contained
  modules, ArchUnit-enforced boundaries, cross-module communication via
  contracts/events in `common` rather than direct imports, and a documented
  extraction path to microservices later without rewriting module logic.
- Boot 4.x was deliberately not adopted yet (breaking-change avoidance,
  decided before code was written — `docs/architecture/BACKEND_ARCHITECTURE.md`).
- The frontend remains the copied Next.js application (Next 16, React 19,
  TypeScript, Tailwind — `frontend/package.json`); no frontend rewrite is
  planned. TypeScript remains the frontend language; Java DTOs are being
  created module-by-module on the backend.

## 3. Product vision and surfaces (prompt §1)

WorkZenHR is a multi-tenant HRMS + configurable payroll SaaS for Indian
businesses: one shared deployment and one shared PostgreSQL database serving
many independent organizations. Zoho People/Payroll are *functional*
benchmarks for workflow breadth (§3), not sources to copy — no proprietary
source, APIs, wording, or screen designs are reproduced, and no feature
parity is claimed until implemented and tested (§0).

### 3.1 Surface 1 — Public marketing & acquisition site

- Apex domain (env-driven, never hardcoded — §1.4): `https://<APEX_DOMAIN>`.
- Intended public routes: `/`, `/product`, `/solutions`, `/features`,
  `/pricing`, `/resources`, `/security`, `/contact`, `/book-demo`,
  `/signup`, `/login`, `/legal/*`.
- Truthfulness rules (§1.1): no invented customers, testimonials,
  certifications, integrations, metrics, or compliance claims. CTAs must
  lead to real workflows; unimplemented flows are labelled unavailable/in
  development, never faked.
- Current state: marketing UI is present in the copied frontend and builds;
  backend `marketing` module contracts exist (4 endpoints under
  `/api/v1/public/*` — demo request, plans, careers apply). Signup/demo
  end-to-end depends on Phase 1 auth + Phase 2 provisioning/billing
  implementations — **TODO** (§11, criteria 1).

### 3.2 Surface 2 — Platform administration console

- Dedicated host and dedicated session namespace, reachable only by
  platform identities with explicit platform permissions (§1.2). Platform
  admins do **not** inherit tenant access; any support access to a tenant
  must be time-limited, reason-coded, approval-gated, tenant-visible where
  appropriate, and fully audited.
- **Known divergence to resolve:** the prompt names the host
  `admin.example.com`, but the copied frontend's canonical platform label is
  `platform.<base>` (`PLATFORM_LABELS = {"platform"}` in
  `frontend/src/shared/tenant/host-topology.ts`, with an explicit "no `admin`
  alias" comment). Backend/tenant work in Phase 1 must pick one canonical
  label and align frontend, backend, DNS/TLS, and `.env.example` together.
  Until then, treat `.env.example`'s `ADMIN_HOST` as a *planned* deploy
  variable, not a consumed one.
- Current state: platform-admin UI present; backend `platformadmin` module
  contracts present (20 endpoints under `/api/v1/platform/*`); platform vs
  tenant session separation is **TODO** (needs tenant resolver + auth
  implementations, `docs/TASKS.md` Phase 1).

### 3.3 Surface 3 — Tenant HRMS workspace

- Host: `https://{tenant}.<APEX_DOMAIN>`, plus verified custom domains
  later (data model/routing must support verification, activation,
  certificate status, canonical-host selection, safe removal — §1.4).
- Each tenant has its own branding, configuration, employees, policies,
  payroll, documents, and audit history.
- Tenant identity is resolved **on the server** from the validated hostname/
  domain registry and the verified session. Browser-supplied tenant IDs,
  slugs, headers, cookies, or path segments are never authoritative
  (§1.3, §5.1). The skeleton's placeholder `X-Tenant-Id`/`X-Actor-*` header
  reads (noted in `docs/reports/INTEGRATION_REPORT.md`) must be replaced by
  server-derived context as the tenant/auth implementations land in
  Phase 1 — they must not ship as an authorization mechanism.
- Current state: tenant UI surface present; frontend host-topology
  classification exists (client-side, fail-closed to marketing on unknown
  hosts). Server-side hostname resolution + tenant context + RLS are
  `IN_PROGRESS` (Phase 1, Wave C) — **not yet verified**.

### 3.4 Domain & environment configuration

Apex domain, admin/platform host, tenant suffix, custom domains, canonical
URL, callbacks, cookies, and environment are env-driven (single reference:
repo-root `.env.example`). Wildcard DNS (`*.example.com`) and wildcard TLS
are required for tenant subdomains in production; the reverse proxy must be
trusted before forwarded-host headers are honoured. Unknown/malformed hosts
are rejected (host-header poisoning, forwarded-host spoofing, open
redirects, and cross-tenant cache leakage are in scope of the threat model
in `docs/engineering/SECURITY.md`).

## 4. Personas

Primary personas are the six required by the brief; the table also maps the
prompt §8 default tenant roles onto them, because RBAC/ABAC (§8) is the
enforcement mechanism and the persona list alone does not define
permissions. **Deny by default**; sensitive data (salary, bank, tax,
medical, grievances, private documents) requires separate permissions and
field-level masking on the server, never UI hiding alone.

| Persona (prompt §8 roles) | Surface | Goals / typical tasks | Hard boundaries |
|---|---|---|---|
| **Platform admin** (platform super-admin, support agent, billing ops) | Platform console (§3.2) | Create/activate/suspend/restore tenants; manage plans, subscriptions, payments; usage metering; platform users/roles; platform audit; health monitoring | No automatic tenant access; support access (if built) is approval-gated, time-limited, reason-coded, read-mostly, audited; never sees tenant passwords; cannot use a tenant session |
| **Tenant owner** (Organization Owner) | Tenant workspace | Accept invitation, complete setup wizard (branding, entity, locations, departments, work week, holidays, leave/shift/payroll/statutory profile, employee import/invite); assign roles incl. HR/payroll admins; own subscription/billing status within tenant | Full tenant scope, but still bound by server-side RBAC; cannot approve own payroll where segregation of duties is enabled |
| **HR admin** (HR Admin, HR Manager) | Tenant workspace | Employee master & lifecycle, org structure, onboarding/offboarding, attendance/leave oversight, approvals, documents/letters, announcements, help-desk oversight | Sensitive fields (bank/tax/medical) only with explicit permissions; bulk import/export audited |
| **Manager** (Department Manager, Team Lead) | Tenant workspace (MSS) | Team attendance & leave calendar, pending approvals (leave, regularization, timesheets, expenses), onboarding tasks, goals/reviews for reportees | Direct/indirect reportees only per permission; salary/bank/tax/medical/grievance data hidden unless separately granted; no self-approval of own requests |
| **Employee** (Employee) | Tenant workspace (ESS) | Own profile & change requests, documents, punches/summary, leave apply/balance, timesheets, goals/reviews, learning, help-desk cases, reimbursements, FBP/declarations/loans, payslips & own tax documents, notifications | Own records only; cannot reach peers' sensitive data; grievance categories restricted to need-to-know handling |
| **Payroll admin** (Payroll Administrator; paired with Finance/Payroll Approver) | Tenant workspace (payroll) | Configure components/templates/groups/schedules; prepare runs; resolve validation issues; maker-checker approval, finalize, payment recording, payslips; statutory filings support | Preparer cannot approve own run where SoD enabled; cannot edit finalized/paid payroll (corrections via reversal/arrears/resettlement); statutory rule packs require professional verification before production use (§3.8H) |

Secondary tenant roles from prompt §8 — Recruiter, Learning Administrator,
HR Help Desk Agent, Auditor/Read-only — map onto the HR-admin/manager
surfaces with narrower permissions (candidate data kept separate from
employee data until conversion; confidential cases never exposed to ordinary
managers; auditors read-only). Fine-grained permission names
(`employee.read_sensitive`, `payroll.prepare`, `payroll.approve`,
`payroll.finalize`, `case.read_confidential`, `platform.tenant.suspend`, …)
are a §8/Phase 3 deliverable; today role/permission *contracts* exist only
in skeleton form (`settings` module, 3 endpoints) — server enforcement is
**TODO**.

**Current persona support, honestly:** distinct dashboards/views exist in the
copied UI (platform, organization, employee, manager, payroll — §11), and
frontend host-topology separates surfaces. Server-side persona/permission
enforcement arrives with Phase 1 auth + Phase 3 RBAC slices.

## 5. Use cases by module group

Backend package names are from `docs/architecture/BACKEND_ARCHITECTURE.md`. Status
notation: **[UI]** copied frontend present · **[C]** backend contracts
present (entities/repositories/service interfaces/controllers) ·
**[I]** implementation in progress (Wave C) · **[—]** not yet built.
No group is claimed fully implemented at this baseline.

### 5.1 Foundation — `tenant`, `auth`, `common`, `infrastructure`, `worker`, `settings`, `notifications`

- Server-side tenant resolution from normalized hostname; unknown/suspended/
  unverified hosts rejected; platform routes only on the platform host;
  no trust in browser-supplied tenant context (§5.1). **[C]** tenant
  context design + resolver **[I]** (Phase 1).
- Authentication: email/password, verification, invitation acceptance,
  secure reset, activation/deactivation, session management/revocation,
  separate platform vs tenant sessions, host-bound cookies (§5.3, §9).
  Backend `auth` contracts (14 endpoints, incl. workspace lookup/signup);
  BCrypt hashing + session service + `CurrentUserProvider` impl **[I]**
  (Phase 1). Open decisions recorded in `docs/TASKS.md`: BCrypt vs legacy
  TS scrypt migration; DB-session vs JWT — **not decided in this PRD**.
- Common error kernel: stable error codes, `BusinessException`, global
  handler preserving the `{success, data, error}` envelope **[I]**.
- Infrastructure adapters: PostgreSQL (JPA, `ddl-auto: validate`), Redis,
  queue, email, storage — package skeleton present; behavioural wiring is
  per-phase workstream, not a claim. Background-job reliability rules
  (tenant-scoped payloads, idempotency, retries/DLQ, outbox) are §14
  requirements to be met by `worker` implementations as slices land.
- Settings & audit: tenant settings, roles, audit logs **[C]** (3 endpoints);
  enforcement **[—]**.
- Notifications: tenant notifications **[C]** (6 endpoints); delivery,
  preferences, templates **[—]** beyond contracts.

### 5.2 Platform & commercial — `platformadmin`, `billing`, `marketing`

- Platform dashboard with documented metric formulas and real data sources
  only — no fabricated revenue/customer counts (§7.1). **[UI+C]**, impl **[—]**.
- Tenant lifecycle: create/activate/suspend/restore/archive/delete via
  guarded workflows; slug/domain reservation; subscription/trial/seat/
  storage limits and feature flags; usage/audit visibility (§7.2).
  Contracts (20 platform + 13 billing endpoints) **[C]**; implementations
  **TODO** Phase 2.
- Provisioning: idempotent, state-machined tenant creation with retry/
  compensation and operator-visible failure reasons; owner invitation;
  deferred to Phase 2 with billing per `docs/TASKS.md` (resolver itself is
  Phase 1). **[—]** end-to-end.
- Billing: plans/subscriptions/invoices/payments, webhook verification,
  idempotent duplicate/out-of-order handling, Razorpay behind a
  payment-provider interface (never hardcoded into domain services) (§6).
  Contracts **[C]** incl. Razorpay adapter *interface*; real payment
  processing **[—]**.
- Public acquisition: plans/pricing feed, demo-request capture, careers
  application **[C]** (4 endpoints); email verification + trial flow **[—]**.

### 5.3 Core HR — `employees`, `lifecycle`, `documents`, `approvals`

- Employee master & versioned employment history: identity/contact,
  employment terms, effective-dated changes (manager, dept, compensation,
  pay group, entity), lifecycle states with allowed transitions, duplicate
  detection, rehire as a new episode linked to the same person, bulk
  import/export with validation preview and row-level errors (§3.1).
  Contracts **[C]** (17 endpoints incl. organization/org-chart/ESS);
  vertical-slice implementation **[I]** (Phase 3, Wave C).
- Organization structure: entities, departments, designations, teams,
  locations, cost centres; effective-dated org chart; hierarchy-cycle
  prevention (§3.2). **[C]**, impl TODO Phase 3.
- Lifecycle: two distinct flows — candidate preboarding (secure expiring
  invitation, offer/appointment letters from versioned templates, BGV
  consent/status) and employee onboarding (versioned checklists by
  entity/dept/type, tasked owners, mandatory-task gate with audited
  override); offboarding (notice calculation, clearances, asset return,
  access revocation, final-settlement triggers, rehire) (§3.3–3.4).
  Contracts **[C]** (16 endpoints); implementations TODO Phase 4.
- Documents & letters: private S3-compatible storage, short-lived signed
  URLs issued only after tenant/identity/permission checks, versioning,
  expiry/retention, template letters (§3.14). Contracts **[C]**
  (13 endpoints); storage/signing/scanning impl **[—]**.
- Approvals: generic approval requests surfaced to ESS/MSS **[C]**
  (7 endpoints); the configurable workflow engine (§4) is a much larger
  Phase 7 item — do not conflate this module's contracts with that engine.

### 5.4 Workforce operations — `attendance`, `leave`, `expenses`

- Attendance: pluggable sources (web/mobile/admin/biometric/API later),
  shift templates & assignments, clock in/out incl. cross-midnight and
  multiple sessions, grace/rounding/overtime rules as versioned policy,
  regularization with approval, immutable raw punches vs recalculable
  derived days, period lock/reopen, payroll-ready summaries (§3.5, §3.7).
  Contracts **[C]** (17 endpoints); implementation **[I]** (Phase 4,
  Wave C).
- Leave: policy engine with ledgers, not a balance field — accrual models,
  proration, carry-forward/expiry/encashment, sandwich/holiday rules as
  tenant config, clubbing/overlap rules, multi-level approvals, immutable
  ledger entries reversible only via compensating entries, paid vs unpaid
  vs LOP distinction for payroll (§3.6). Contracts **[C]** (9 endpoints);
  implementation **[I]** (Phase 4, Wave C).
- Expenses/reimbursements: categories, policy limits, receipt capture,
  multi-level + finance approval, duplicate detection, payroll inclusion
  or separate payable, taxable classification by versioned policy — never
  auto-assumed exempt (§3.8C). Contracts **[C]** (5 endpoints); impl TODO
  Phase 5 (payroll-adjacent).
- **Gap:** prompt §3.7 timesheets/projects have **no dedicated module** in
  the current 20. Phase 4 must decide placement (attendance extension vs new
  module) before anyone claims timesheet acceptance (§11 criterion 8).

### 5.5 Payroll & compensation — `payroll` (largest module: 52 endpoints)

- Configuration: entities, payroll groups, frequencies/schedules/cut-offs,
  employee payroll profiles (identifiers, bank, regime choice, PF/ESI/PT/
  LWF applicability with reason + effective dates), versioned salary
  structures/templates, components typed by formula/tax/wage-base/prorating/
  rounding/GL mapping. No statutory rates, slabs, ceilings, or dates
  hardcoded — ever (§3.8A/H).
- Inputs & adjustments: revisions, backdated changes, arrears as
  delta-vs-finalized (never overwriting closed payroll), one-time/scheduled
  variable pay, LOP from approved attendance/leave with configured divisor
  and visible breakdown (§3.8B).
- Run lifecycle: `draft → inputs_validated → calculated → review_pending →
  approved → finalized → payment_pending → partially_paid/paid → closed`
  (+ controlled rejected/withheld/reopened/cancelled states), preview +
  validation report, maker-checker, frozen input/rule versions + calculation
  hash at finalize, payslips only from finalized runs (§3.8F).
- Money handling: integer minor units or exact decimals, explicit
  rounding — never floating point (§12). Payments/journals behind provider
  and bank-format abstractions (§3.8G).
- Declarations/FBP/loans/advances (§3.8D–E) and India statutory packs
  (PF, ESI, PT, LWF, TDS/regimes, bonus/gratuity — effective-dated,
  jurisdiction-sourced, versioned, `draft/reviewed/approved/retired`,
  test-cased): **design target only at this baseline.** The 31 TS payroll
  calculators were inventoried, not ported (`docs/modules/payroll.md`,
  phased P0→P2); rule-pack data does not exist yet and *production payroll
  must not be enabled before professional review and acceptance tests*
  (§3.8H, §20 Phase 5).
- Status: contracts **[C]** (94 files — the largest module); engine,
  calculators, rule packs, payments, payslips **[—]** (Phase 5).

### 5.6 Talent & engagement — `recruitment`, `performance`, `communications`

- ATS: requisitions, openings, careers publishing, candidate profiles with
  consent/retention, pipelines/scorecards/interviews, offers → preboarding;
  candidate data separated from employee data until conversion (§3.9).
  Contracts **[C]** (12 endpoints + public careers); impl TODO Phase 6.
- Performance: goals/KRAs alignment, review cycles incl. 360/PIP, appraisal
  templates, calibration; hike/promotion outputs are *proposals* to
  compensation approval, never auto-changes (§3.10). Contracts **[C]**
  (7 endpoints); impl TODO Phase 6.
- Communications: targeted announcements with scheduling/expiry/read
  tracking, polls/surveys with anonymity thresholds, helpdesk cases
  (queues/SLA/escalation + confidential grievance handling), knowledge
  base (§3.12–3.13). Contracts **[C]** (13 endpoints); impl TODO Phase 6.
- **Gap:** LMS (§3.11) is **not** among the current 20 modules
  (`docs/TASKS.md` Phase 6: "TODO design"). Helpdesk depth beyond the
  communications contracts likewise remains Phase 6 scope.

### 5.7 Workspace & insight — `tenantworkspace`, `reports`

- Tenant workspace overview aggregation and cross-module reports/search
  (§3.16): every report tenant- and permission-scoped, with documented
  metric formula, range, timezone, and population; small-cohort suppression
  where required. These are read-model aggregations, not source-of-truth
  data — deliberately no duplicate entities were created for them
  (`docs/reports/INTEGRATION_REPORT.md` ruling 3). Contracts **[C]** (reports:
  3 endpoints; tenantworkspace: 0 endpoints, aggregation-only); read-model/
  event contracts and implementations TODO Phase 7.

## 6. Plan packaging basics (prompt §6, §18)

- Plan names in the prompt are *placeholder tiers* — Free/Starter,
  Professional, Business, Enterprise — with configurable modules, seats,
  storage, automation runs, API calls, and support levels. The copied
  signup UI already distinguishes a free "Starter" path from paid plans
  (paid selection is blocked with "payment required before activation"
  until billing exists). **Final plan names, prices, and numeric limits are
  not decided in this PRD and must not be invented in UI copy** (§1.1
  truthfulness). They are a Phase 2 platform-admin deliverable.
- Entitlements are independent of tenant roles (§18): roles govern *who in a
  tenant may do what*; plans govern *what the tenant has bought*. Both must
  be enforced server-side (APIs + workers), never UI-gating alone.
- Billing lifecycle to support: trial days, grace periods, monthly/annual
  cycles, per-seat/tiered pricing, coupons, prorated upgrades/downgrades,
  pause/cancel/reactivate, seat overage, dunning, immutable invoice
  snapshots (historical invoices never recomputed from today's plan config),
  configurable GST treatment, refund/credit records (§6, §7.3).
- Usage metering (§18): seats, active users, storage, API requests, report
  exports, automation runs, enabled modules — with soft/hard limits,
  warnings, grace, and overage behaviour defined per plan in Phase 2.
  Meter storage exists only as contracts today (`billing`/`platformadmin`);
  metering implementations are **TODO**.
- Payment-provider boundary: Razorpay is an optional, configurable India
  integration behind an interface; merchant secrets live in environment/
  secret storage only (`.env.example` carries placeholders, never real
  values).

## 7. Non-functional requirements

Targets below are requirements to engineer and *verify* against; where a
numeric target must be baselined by measurement (Phase 1/8), it is marked
TBD rather than asserted as already met.

| Area | Requirement | Current evidence / gap |
|---|---|---|
| Tenant isolation | Server-derived tenant context on every query/job/export/cache/storage path; `tenant_id` non-null + tenant-scoped unique/index/FK constraints; PostgreSQL RLS via transaction-local context as defence in depth; least-privilege DB roles (§5.2) | Entity-level `tenant_id` from day one + ArchUnit boundaries; RLS/context design Phase 1 **[I]**; cross-tenant tests TODO |
| Security | Deny-by-default RBAC+ABAC server-side; field masking for sensitive data; adaptive password hashing; rate limiting/lockout; CSRF/CORS/security headers; secrets via environment only; structured logs with correlation IDs and secret redaction; OWASP/API-Top-10 review (§8, §9) | Contracts only; auth impl **[I]**; security audit Phase 8 |
| Payroll correctness | Deterministic, versioned, explainable calculations; no hardcoded statutory data; immutable finalized snapshots; adjustments instead of edits; automated unit tests per component/rule (§3.8, §15) | Engine not ported; Phase 5 |
| Auditability | Immutable history for employment changes, payroll results, approvals, rule versions, exports, privileged platform actions (actor, target, tenant, timestamp, reason, correlation ID, redacted diff) (§7.4, §12) | Audit entities in contracts; wiring per slice |
| Data integrity | Normalized model, ledger tables for leave/payroll/payments/loans, effective-dated versions, optimistic concurrency, no cascading deletes of payroll/audit/statutory records, money as minor units/decimals (§12) | 67 entities (contracts); migration/naming/ID-format decisions open (§10) |
| Reliability & jobs | Idempotency keys (provisioning, payments, payroll actions, imports, webhooks); transactional outbox; retry only safe operations with backoff + DLQ; tenant-fair quotas; visible job state with redacted payloads (§10, §14) | `worker` package skeleton; per-slice TODO |
| Performance & scale | Modular monolith first (no premature microservices, §0/§13); stable tenant-scoped pagination with max page sizes; async generation for large exports/reports. Latency/throughput budgets: **TBD, baselined by Phase 8 load tests** — not claimed now | Skeleton compiles; no benchmarks recorded |
| Availability & ops | Health/readiness/liveness without leaking secrets; metrics/traces/error tracking; alerting for provisioning/payroll/payment/queue/backup failures; encrypted backups + restore drills + rollback runbooks (§16, §17) | Local compose only; Phase 7–8 |
| Privacy & compliance | Store only legally necessary personal data; consent/retention/legal-hold, export/correction/deletion workflows; no personal/payroll/document content to analytics (§9, §18); India statutory content only via reviewed rule packs (§3.8H) | Design requirements; impl per phase |
| Accessibility & UX | Responsive web (+ mobile-responsive; APIs shaped for future native clients); keyboard/focus/screen-reader basics, contrast, reduced motion, meaningful empty/loading/error/permission states (§11) | UI copied and builds; accessibility *verification* not recorded — Phase 8 |
| Documentation integrity | This PRD, roadmap, and the other §19 docs must track code; `docs/TASKS.md` statuses require evidence for DONE (§19, §22) | Wave C in progress; integrator closes out |

## 8. Explicit non-goals / deferred scope

- Microservice extraction (documented path exists; trigger is demonstrated
  need, not preference — §13).
- Custom tenant domains, native mobile apps, biometric/GPS capture,
  e-sign legality claims, accounting/biometric/SSO integrations: later
  capability behind provider interfaces, each gated on its own impl +
  verification (§1.4, §3.5, §3.14, §17).
- LMS as a module (§5.6 gap) and timesheets placement (§5.4 gap): design
  decisions owed in Phase 4/6, not silently absorbed.
- Any production payroll enablement before statutory rule packs pass
  professional verification (§3.8H guardrail 5–6).

## 9. Acceptance criteria — mapping to prompt §21

Status applies to the **end-to-end criterion**, not to contracts alone:
**DONE** = implemented and verified with recorded evidence ·
**PARTIAL** = at least the UI and/or backend contracts exist but the
criterion does not yet work end-to-end · **TODO** = no working
implementation (contracts-only counts as TODO where the criterion demands
behaviour). At this 2026-12-09 baseline **no §21 criterion is DONE**;
DONE items exist only at Phase 0 baseline level (see roadmap).

| # | Criterion (prompt §21, paraphrased) | Status | Evidence / gap | Phase |
|---|---|---|---|---|
| 1 | Marketing site + real acquisition routes work | PARTIAL | Marketing UI copied/builds; `marketing` contracts (4). Signup/demo need auth + provisioning impls | 1–2 |
| 2 | Platform admin isolated on dedicated host, separate auth/permissions | PARTIAL | `platformadmin` 20 contracts; frontend `platform.<base>` topology. Separate sessions TODO; `platform` vs `admin` label divergence (§3.2) | 1–2 |
| 3 | Tenant subdomains resolve server-side via verified registry | PARTIAL | Frontend topology + tenant contracts. Server resolver/context **[I]** Wave C, unverified; placeholder headers must go | 1 |
| 4 | Super admin can create/provision/activate/suspend/restore/archive tenants | PARTIAL | UI + contracts only. Idempotent provisioning workflow TODO | 2 |
| 5 | Tenant owner configures workspace, invites users | PARTIAL | Signup/setup UI + `auth` 14 contracts. Provisioning + invitation impls TODO | 1–2 |
| 6 | Sessions/APIs/queries/caches/jobs/search/reports/exports/storage isolated | PARTIAL | `tenant_id` in entities + module boundaries by design. Enforcement (RLS, scoped repos/keys/prefixes) not yet implemented/verified | 1+ |
| 7 | Cross-tenant tests pass at API/service/DB-RLS/storage/queue/report levels | TODO | Explicitly TODO in `docs/TASKS.md` (needs running app + DB) | 1 (design) → 8 |
| 8 | Employee lifecycle, org, onboarding/offboarding, attendance, leave, shifts, timesheets have real backend workflows | PARTIAL | UI + contracts for all named modules; employees/leave/attendance impls **[I]**; lifecycle impl TODO; timesheets module gap (§5.4) | 3–4 |
| 9 | RBAC/ABAC + resource/field permissions work server-side | TODO | Role contracts only (`settings`). Server enforcement is the Phase 3 deliverable | 1 (auth) → 3 |
| 10 | ESS/MSS enforce own-record & hierarchy access | TODO | ESS/MSS views in UI; server-side own/hierarchy enforcement TODO | 1 → 3–4 |
| 11 | Payroll deterministic, versioned, explainable, test-covered | TODO | 31 TS calculators inventoried, not ported; engine **[—]** | 5 |
| 12 | Reimbursements, declarations/proofs, FBP, loans, LOP, arrears, off-cycle, FnF end-to-end | TODO | Contracts exist (`payroll`, `expenses`); no implementations | 5 |
| 13 | India statutory rules configurable/effective-dated, professionally reviewable; no unverified rates hardcoded | TODO | No rule packs exist yet (absence of hardcoding ≠ compliance). *Configuration requires professional verification* before production | 5 |
| 14 | Payroll approval/finalization/payment/payslip/audit work | TODO | Contracts only | 5 |
| 15 | Documents in private storage with authorized signed URLs | TODO | `documents` contracts only; storage/signing/scanning **[—]** | 4–6 |
| 16 | Recruitment, performance, LMS, help desk, announcements, reports real per agreed phase scope | PARTIAL | Recruitment/performance/communications/reports UI+contracts; impls TODO; **LMS not in current 20 modules** | 6–7 |
| 17 | Responsive layouts + accessibility basics verified | TODO | Responsive UI inherited from copied frontend; no accessibility verification recorded | 6–8 |
| 18 | CI/CD, migrations, deployment, DNS, wildcard TLS, backups, monitoring, rollback documented & tested as supported | PARTIAL | Local `docker-compose` + `Caddyfile` exist; deployment docs in Wave C set. Wildcard TLS/custom domains/CI/backup drills TODO | 2 (docs) → 7–8 |
| 19 | No critical TS/lint errors, failing required tests, or known critical/high security issues | PARTIAL | Recorded: frontend build+typecheck pass; backend `mvn test` BUILD SUCCESS (Wave A/B). Lint pass is **not** recorded in sources read for this baseline; runtime app-start and security audit are unverified | every phase |
| 20 | `TASKS.md` + docs accurately reflect shipped/partial/blocked/pending | PARTIAL | `docs/TASKS.md` maintained by integrator; §19 doc set completing in Wave C (this PRD included) | continuous |

## 10. Open decisions & risks carried into the roadmap

1. **Auth mechanics:** BCrypt vs TS-scrypt migration of existing password
   hashes; DB-session vs JWT (§5.3 constraints apply either way). Owner:
   Phase 1 auth workstream (`docs/TASKS.md`).
2. **Persistence alignment:** Prisma PascalCase table names vs JPA
   snake_case `@Table`; Prisma `cuid` (String) vs JPA UUID generation —
   decide centrally *before* legacy data lands. Types are `String` today to
   keep this reversible (`docs/reports/INTEGRATION_REPORT.md`).
3. **PATCH semantics:** TS `undefined` vs explicit `null` is lost in Java
   records; presence-tracking where it matters, decided per slice.
4. **Actor/tenant context:** replace placeholder header reads with the
   `CurrentUserProvider` contract + server-derived tenant context (Phase 1).
5. **Host label:** `admin.<base>` (prompt) vs `platform.<base>` (frontend
   code) — pick one canonical label across all layers (§3.2).
6. **Module gaps:** LMS (§5.6) and timesheets (§5.4) have no module among
   the current 20; placement/design decisions are owed in Phase 4/6.
7. **Payroll scope:** the 31-calculator port is the largest single
   workstream; statutory packs additionally depend on external qualified
   reviewers — a schedule risk no engineering shortcut removes.
8. **Runtime incompleteness:** until service impls land module-by-module,
   the backend compiles and passes boundary tests but does not run as a
   product. Every "PARTIAL" above inherits this caveat.

## 11. References

- Prompt: `C:\Users\anike\Downloads\HRMS_Master_Project_Prompt_Enhanced.md`
  (§0 mission/principles, §1 surfaces, §6 provisioning/billing, §7 platform
  console, §18 commercial readiness, §19 doc set, §20 phases, §21 acceptance).
- `README.md` · `docs/architecture/BACKEND_ARCHITECTURE.md` · `docs/reports/INTEGRATION_REPORT.md`
  · `docs/TASKS.md` · `docs/reports/MIGRATION.md` · `docs/modules/payroll.md`
  (calculator port inventory) · `docs/product/IMPLEMENTATION_ROADMAP.md`.
