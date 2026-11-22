# Meridian HR — Implementation Roadmap

Phase log mapping the delivered scope to the build plan, followed by a
TASKS-style checklist and the acceptance criteria status table. All phases 1-6
are complete in the sandbox; Phase 7 (production readiness) is partially
complete with the remaining items listed explicitly.

## Phase Log

### Phase 1 — Foundation (done)
- Prisma schema: ~30 models, shared-schema multi-tenancy with tenantId scoping,
  composite uniques/indexes, soft deletes (Tenant, Employee), SQLite runtime
  written PostgreSQL-portable.
- Authentication: scrypt password hashing (node:crypto), DB-backed AuthSession
  tokens, httpOnly SameSite cookie, 7-day TTL, separate PlatformUser vs
  TenantUser identities, login rate limiting (10 / 5 min per IP+email).
- Tenant resolution and guards: requireTenant / requirePlatform /
  assertTenantMatch; shared API plumbing (route wrapper, error envelope, zod
  parse, audit writers, notifications, pagination).
- Marketing surface: landing page with modules and pricing, signup with slug
  validation / reserved words / availability check, login (platform + tenant).
- Transactional, idempotent provisioning (tenant + settings + subscription +
  owner + seeded leave types / shift / statutory rules / welcome announcement).

### Phase 2 — Platform super-admin (done)
- Overview analytics (tenants by status, employees, MRR/ARR, growth, revenue,
  plan breakdown, activity feed).
- Tenant management: paginated registry, create, suspend (session kill),
  activate, restore, admin password reset with temporary password.
- Plans CRUD with soft-deactivate, subscriptions lifecycle (assign, cancel,
  renew, reactivate, extend trial, past due), payment ledger + manual recording
  that settles subscriptions, platform user admin (invite, role, suspend with
  last-super-admin guard), audit log viewer, global settings, health dashboard.

### Phase 3 — Core HRMS (done)
- Employees: CRUD, auto employee codes, org links with reference guards, CSV
  import (validated, row-level errors) and export, soft delete, activity history.
- Departments, designations (levels), shifts, org chart, holidays.
- Workspace dashboard (attendance today, approvals, funnel, payroll status,
  birthdays/anniversaries, holidays, activity).
- Team management (invites with temp passwords, role/status, password change)
  and organization settings.

### Phase 4 — Workforce operations (done)
- Attendance: daily sheet, bulk marking with upsert, range summaries, single
  corrections with corrector stamping; ESS check-in/check-out with late
  detection, worked minutes, overtime.
- Leave: types, requests (balance validation, weekend-excluding days, half-day),
  approval workflow consuming balances and writing LEAVE attendance, yearly
  balances; notifications to approvers and requesters.

### Phase 5 — Payroll (done; compliance review required before production)
- Rule-driven engine (EPF, ESI, PT, TDS) — no hardcoded statutory rates; rules
  versioned per tenant with effectiveFrom.
- Salary structures (basic/HRA percentages, custom components), monthly runs
  (DRAFT -> APPROVED -> PAID / CANCELLED) with separation of duties
  (PAYROLL_ADMIN processes; OWNER/HR_ADMIN approve and pay), payslips with full
  line items and tax breakup, publication to ESS only after PAID.
- Engine review note recorded in code: fiscal-year rule values require payroll
  compliance sign-off before go-live.

### Phase 6 — Advanced modules (done)
- Recruitment: jobs, candidates (tenant-unique emails), applications pipeline,
  interviews with rounds/feedback.
- Performance: review cycles (self/manager/overall ratings, narratives), goals
  (metric, target, progress, status).
- Employee self-service aggregate (profile, attendance, balances, payslips,
  announcements, holidays, goals, reviews, own documents) and ESS leave flow.
- Announcements (audience, priority), documents (categories, access-level
  matrix, secure downloads), in-app notifications, reports (headcount,
  attendance, leave, payroll, attrition, recruitment), tenant audit logs.

### Phase 7 — Production readiness (partially done in sandbox)
Done in sandbox: security checklist passes (cross-tenant, IDOR, RBAC, session
isolation), schema portability verified by design, provider abstractions for
payments and email defined, health endpoint, deviation documentation.
Remaining: see checklist below.

## TASKS Checklist

### Phase 1 — Foundation
- [x] Prisma schema with tenant scoping and composite uniques
- [x] scrypt password module (hash + verify, timing-safe)
- [x] DB sessions, httpOnly cookie, platform/tenant separation
- [x] requirePlatform / requireTenant / assertTenantMatch guards
- [x] API plumbing: error envelope, zod parse, audit, notify, pagination
- [x] Landing page + pricing + signup (slug rules, availability)
- [x] Transactional idempotent provisioning with default seeding
- [x] Login rate limiting and login audit events

### Phase 2 — Platform admin
- [x] Overview endpoint + console (stats, growth, revenue, activity)
- [x] Tenant registry, create, suspend/activate/restore/reset-admin
- [x] Plans CRUD (soft-deactivate when subscribed)
- [x] Subscriptions lifecycle actions with plan-cap guard
- [x] Payments ledger + manual recording that settles subscriptions
- [x] Platform user admin with self-lockout guards
- [x] Platform audit log viewer, global settings, health dashboard

### Phase 3 — Core HRMS
- [x] Employees CRUD + code generation + reference guards
- [x] CSV import (validation, error report) and CSV export
- [x] Departments / designations / shifts / org chart / holidays
- [x] Workspace dashboard aggregate
- [x] Team invites (temp password) + role/status mgmt + password change
- [x] Tenant settings and branding

### Phase 4 — Workforce
- [x] Attendance day sheet + bulk marking + range report + corrections
- [x] ESS check-in/check-out (late, worked minutes, overtime)
- [x] Leave types / requests / balances with balance validation
- [x] Leave approve/reject/cancel writing balances + attendance + notifications

### Phase 5 — Payroll
- [x] Rule-driven engine (EPF/ESI/PT/TDS) with taxBreakup audit output
- [x] Salary structures with custom components
- [x] Payroll runs: create + process, approve, pay, cancel (state machine)
- [x] Payslip detail API + print-ready payslip UI
- [x] ESS payslip publication after PAID
- [ ] Payroll compliance sign-off (fiscal-year rule values, TDS exemptions) — REQUIRED before production

### Phase 6 — Advanced
- [x] Recruitment: jobs / candidates / applications / interviews
- [x] Performance: reviews / goals
- [x] ESS aggregate endpoint + surface
- [x] Announcements, documents with access matrix, notifications
- [x] Reports suite (headcount, attendance, leave, payroll, attrition, recruitment)
- [x] Tenant audit log viewer

### Phase 7 — Production readiness
- [x] Security test checklist executed (SECURITY.md) — cross-tenant, IDOR, RBAC, spoofing, session isolation
- [x] Sandbox deviations documented with migration paths (ARCHITECTURE.md)
- [ ] Automated test suite (unit: payroll engine, RBAC matrix, csv; integration: auth + tenant isolation)
- [ ] CI/CD pipeline (lint, typecheck, tests, migrations, build)
- [ ] PostgreSQL migration + RLS policies (DATABASE_DESIGN.md)
- [ ] Redis + BullMQ workers (payroll runs, renewals, trial expiry, email queue)
- [ ] S3-compatible document storage with signed URLs
- [ ] Real SMTP integration (invites, approvals, payroll events) + templates
- [ ] Razorpay live integration (checkout + webhook verification, live keys)
- [ ] Wildcard DNS `*.meridianhr.io` + wildcard TLS deployment (Caddy/Nginx)
- [ ] Middleware hostname resolution replacing hash routing (MULTI_TENANCY.md)
- [ ] MFA for platform admins (and optional tenant-level MFA)
- [ ] Dark mode theme tokens
- [ ] CSV export formula-injection hardening; observability (structured logs, alerts)
- [ ] Backup/restore runbook and tenant data export tooling

## Acceptance Criteria Status

| # | Criterion | Status | Evidence |
|---|---|---|---|
| 1 | New org can self-register and gets a usable workspace immediately | Done | signup -> provisionTenant seeds leave types, shift, statutory rules, welcome announcement; owner auto-logged in |
| 2 | Tenant data is invisible across tenants | Done | Session-derived tenantId on every query; assertTenantMatch; scoped findFirst (SECURITY.md checklist 1-3) |
| 3 | Roles enforce least privilege server-side | Done | RBAC matrix enforced in requireTenant; workflow-level checks (payroll approve/pay, leave approvers, last-owner guards) |
| 4 | Payroll computes statutory deductions from configuration | Done | computePayslip reads PayrollRule configs; versioned + effectiveFrom; zero hardcoded rates in engine |
| 5 | Payroll requires dual control before payment | Done | PAYROLL_ADMIN processes; approve/pay restricted to OWNER/HR_ADMIN; state machine enforced (409 on skips) |
| 6 | Employees see only their own leave/payslip/document data | Done | Self-scoping in leave/balances/documents/ess (API_SPECIFICATION.md section 5) |
| 7 | Privileged actions are auditable | Done | PlatformAuditLog + TenantAuditLog on all privileged writes and logins |
| 8 | Platform admin can operate the full tenant lifecycle | Done | Create -> TRIALING/ACTIVE -> SUSPENDED -> DELETED -> restore; suspension kills sessions |
| 9 | Billing reflects plan assignment and payments | Done | Subscription actions + payment recording settles TRIALING/PAST_DUE and activates tenants |
| 10 | System health is observable | Done (basic) | /platform/health (DB latency, uptime, sessions, 24h events); production observability pending |
| 11 | All write inputs are validated | Done | zod schemas via parseBody; 400/422 semantics; CSV row validation |
| 12 | Sessions can be revoked instantly | Done | Session deleteMany on suspend/reset; expiry cleanup on read |
| 13 | Compliance gate before payroll go-live | Pending (by design) | Engine review note; Phase 5 sign-off item |
| 14 | Production deployment path defined | Documented | ARCHITECTURE.md topology + deviation table; MULTI_TENANCY.md subdomain plan |

## Sequenced Next Actions (recommended order)

1. Automated tests around the payroll engine, RBAC matrix, and tenant isolation
   (highest regression risk, pure functions first).
2. PostgreSQL + RLS migration rehearsal against the documented path.
3. CI/CD with typecheck, lint, tests, and migration gates.
4. Redis/BullMQ extraction of payroll runs and email.
5. Wildcard DNS/TLS deployment, then Razorpay webhook integration and live SMTP.
