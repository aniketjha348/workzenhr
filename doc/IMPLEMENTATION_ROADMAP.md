# WorkZenHR — Implementation Roadmap

Phase log of the delivered scope, a task checklist, and acceptance criteria with evidence. **Phases 1–7 are complete.** What remains is the compliance gate, which is a review, not code.

Status legend: `[x]` shipped and verified, `[ ]` open.

---

## Phase 1 — Foundation (done)

- Prisma schema, **37 models**, shared-schema multi-tenancy with `tenantId` scoping, composite uniques and indexes leading with `tenantId`, soft deletes (`Tenant`, `Employee`). Dual schema: SQLite for dev/test, PostgreSQL for production.
- Authentication: scrypt hashing (`node:crypto`), DB-backed `AuthSession` tokens, `httpOnly` `SameSite=Lax` cookie, 7-day TTL, disjoint `PlatformUser` / `TenantUser` identities.
- Guards and plumbing: `requireTenant` / `requirePlatform` / `assertTenantMatch`, the `route()` wrapper, uniform error envelope, Zod parsing, audit writers, notifications, pagination, same-origin check.
- Marketing surface: landing, pricing, module finder, signup with slug validation and live availability, single login form resolved by host.
- Transactional idempotent provisioning (tenant + settings + subscription + owner + seeded leave types, shift, statutory rules, welcome announcement).

## Phase 2 — Platform console (done)

- Overview analytics: tenants by status, employees, MRR/ARR, growth, revenue, plan breakdown, activity feed.
- Tenant lifecycle: registry, create, suspend (session kill), activate, soft delete, restore, temporary owner password, trial extension.
- Plans CRUD (soft-deactivate when subscribed), subscriptions (assign, change cycle/seats, cancel, renew, reactivate, past due) with the employee-cap guard.
- Payments ledger, assisted settlement, order on a tenant's behalf, invoices.
- Platform users with last-super-admin and self-suspension guards, audit log viewer, global settings, health dashboard.

## Phase 3 — Core HRMS (done)

- Employees: CRUD, auto codes, org links with reference guards, statutory IDs, tax declarations, shift assignment, CSV import with row-level errors, CSV export, soft delete.
- Departments, designations (levels), shifts, org chart, holidays.
- Workspace dashboard, team management (invites, roles, status, password change), workspace settings and branding.

## Phase 4 — Workforce operations (done)

- Attendance: day sheet, bulk upsert marking, range summaries, correction requests with an approval trail, exports.
- ESS punch with optional selfie and GPS, late detection against shift grace, worked/overtime minutes, LOP days feeding payroll.
- Leave: types, requests (balance validation, weekend-excluding days, half-day), approval that consumes balances and writes `LEAVE` attendance, yearly balances, manual adjustments, carry-forward.

## Phase 5 — Payroll (done; compliance sign-off outstanding)

- Rule-driven engine (EPF, ESI, PT, TDS, gratuity, LWF) with **no hardcoded statutory rates**; rules versioned per tenant with `effectiveFrom`.
- Salary structures (basic/HRA percentages, custom components), monthly runs, `DRAFT → APPROVED → PAID / CANCELLED` with separation of duties.
- Payslips with full line items and a `taxBreakup` audit record; PDF download; individual and bulk email; released to ESS only after `PAID`.
- Processing moved to the BullMQ worker, with an orphan-run sweep so a crashed job cannot strand a run.
- **Open:** chartered-accountant sign-off on the fiscal-year rule values and TDS handling.

## Phase 6 — Advanced modules (done)

- Recruitment: jobs, candidates, applications pipeline, interviews with rounds and feedback.
- Performance: review cycles and goals.
- ESS aggregate and ESS leave flow.
- Announcements, documents (access matrix, authenticated download), notifications, reports, tenant audit log.

## Phase 7 — Production readiness (done)

- PostgreSQL schema with 11 migrations; RLS enabled and forced on every tenant table with dedicated `workzen_app` / `workzen_platform` roles.
- Redis rate limiting and BullMQ queue; S3 document storage; SES/End User Messaging for OTP; SMTP for mail; Razorpay orders and signed webhooks.
- Docker: multi-stage image, six compose services, non-root runtime, container healthcheck.
- AWS: ECS Fargate task running `web` and `worker` side by side behind an ALB with a wildcard-subdomain rule, ElastiCache, S3, CloudWatch logs, autoscaling; Terraform with variable validation.
- CI (`.github/workflows/ci.yml`) and deploy (`deploy.yml`); **30 test files** covering payroll, RBAC, tenancy, billing, migrations and security policy.
- Boot-time production config validation (`instrumentation.ts`) that fails fast instead of serving a misconfigured process.

---

## Checklist

### Foundation
- [x] Schema with tenant scoping and composite uniques
- [x] `passwordHash` scrypt module with timing-safe verify
- [x] DB sessions, `httpOnly` cookie, platform/tenant separation
- [x] `requirePlatform` / `requireTenant` / `assertTenantMatch`
- [x] API plumbing: error envelope, Zod, audit, notify, pagination
- [x] Landing, pricing, signup with slug rules and availability
- [x] Idempotent provisioning with default seeding
- [x] Login rate limiting (account **and** IP keyed) and login audit
- [x] OTP login, forgot/reset password, invite acceptance

### Platform console
- [x] Overview and console
- [x] Tenant registry, create, suspend/activate/restore/reset-password
- [x] Plans CRUD with soft-deactivate
- [x] Subscription lifecycle with plan-cap guard
- [x] Payment ledger, assisted settlement, orders, invoices
- [x] Platform users with lockout guards
- [x] Audit viewer, global settings, health
- [x] Maintenance cron (subscription sweeps, lead PII retention)

### Core HRMS
- [x] Employees CRUD, code generation, reference guards
- [x] CSV import and export
- [x] Departments / designations / shifts / org chart / holidays
- [x] Dashboard aggregate
- [x] Team invites and role management
- [x] Tenant settings and branding

### Workforce
- [x] Attendance sheet, bulk marking, range report, corrections
- [x] ESS punch with selfie/geofence
- [x] Leave types / requests / balances with validation
- [x] Approve/reject/cancel writing balances, attendance and notifications
- [x] Year-end carry-forward and manual adjustments

### Payroll
- [x] Rule-driven engine with `taxBreakup` output
- [x] Salary structures with custom components and effective dates
- [x] Runs: create, process (queued), approve, pay, cancel
- [x] Payslip API, PDF, print-ready UI, bulk email
- [x] ESS publication after `PAID`, immutable once paid
- [ ] Payroll compliance sign-off — **required before the first live run**

### Advanced
- [x] Recruitment: jobs / candidates / applications / interviews
- [x] Performance: reviews / goals
- [x] ESS aggregate
- [x] Announcements, documents with access matrix, notifications
- [x] Reports with CSV export
- [x] Tenant audit log viewer

### Production readiness
- [x] Security checklist executed (see [SECURITY.md](SECURITY.md))
- [x] Automated tests: 30 files, `bun test tests/`
- [x] CI/CD: `.github/workflows/ci.yml`, `deploy.yml`
- [x] PostgreSQL schema, migrations, RLS policies, two-role setup
- [x] Redis + BullMQ worker for payroll (and Redis-backed rate limits)
- [x] S3 document storage with authenticated streaming
- [x] SES / End User Messaging OTP, SMTP mail
- [x] Razorpay checkout, signature verification, webhook
- [x] Wildcard DNS `*.workzenhr.in` + TLS via Caddy locally, ALB + ACM in AWS
- [x] `src/proxy.ts` host routing (replaces the earlier hash-only model)
- [x] Failing-closed rate limiter, same-origin CSRF defence, CSP
- [ ] MFA for platform admins and payroll approvers
- [ ] Dark mode toggle
- [ ] CSV export formula-injection hardening
- [ ] Structured logging and alerting beyond CloudWatch logs
- [ ] Backup/restore runbook and tenant data export tooling
- [ ] Custom domain mapping (`Tenant.customDomain` is stored but not resolved)

---

## Acceptance criteria

| # | Criterion | Status | Evidence |
|---|---|---|---|
| 1 | A new org self-registers and gets a usable workspace immediately | Done | `provisionTenant` seeds leave types, shift, statutory rules and a welcome announcement; the owner is signed in |
| 2 | Tenant data is invisible across tenants | Done | Session-derived `tenantId` on every query, `assertTenantMatch`, scoped `findFirst`, app-layer guard, RLS |
| 3 | Roles enforce least privilege server-side | Done | RBAC in `requireTenant` plus workflow checks (payroll approve/pay, leave approvers, last-owner guards) |
| 4 | Payroll computes statutory deductions from configuration | Done | Engine reads `PayrollRule` configs; versioned and effective-dated; no constants in the engine |
| 5 | Payroll requires dual control before payment | Done | `PAYROLL_ADMIN` processes; approve/pay is `OWNER`/`HR_ADMIN`; illegal transitions are 409 |
| 6 | Employees see only their own data | Done | Self-scoping in leave, balances, documents, payslips and ESS |
| 7 | Privileged actions are auditable | Done | `PlatformAuditLog` + `TenantAuditLog` on privileged writes and logins |
| 8 | The operator can run the full tenant lifecycle | Done | create → ACTIVE → SUSPENDED → DELETED → restore; suspension kills sessions |
| 9 | Billing reflects plan and payments | Done | Module/plan assignment, Razorpay orders, webhook, assisted settlement, GST invoice |
| 10 | Health is observable | Done | `/platform/health` (DB latency, uptime, sessions, 24h events, queue, mail) + container healthcheck |
| 11 | All write inputs are validated | Done | Zod via `parseBody`; 400/422 semantics; CSV row validation |
| 12 | Sessions can be revoked instantly | Done | `deleteMany` on suspend/reset; expiry checked on read |
| 13 | Compliance gate before payroll go-live | **Pending (by design)** | A review item, not code: CA sign-off on statutory values |
| 14 | A production deployment path exists | Done | Docker Compose (6 services), ECS + Terraform, wildcard DNS/TLS — see [ARCHITECTURE.md](ARCHITECTURE.md) |

---

## Next actions, in order

1. **Compliance sign-off** on statutory figures for the current fiscal year — the only blocker to a live payroll run.
2. **MFA** for `SUPER_ADMIN`, `OWNER` and payroll approvers, given the value of those actions.
3. **Off-request payslip emailing** — move the bulk path onto the existing queue.
4. **Observability** beyond logs: request metrics, queue depth alarms, payroll failure alerts.
5. **Backup/restore runbook** plus a self-serve tenant export (the data model already supports a clean `tenantId`-scoped dump).
