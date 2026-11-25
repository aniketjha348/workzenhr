# WorkZenHR — Product Requirements Document (PRD)

Product: WorkZenHR — multi-tenant HRMS SaaS platform (India-first payroll and compliance)
Status: Implemented in sandbox (see "Implementation status" per section)
Version: 1.0

## 1. Vision

WorkZenHR gives small and mid-sized organizations a complete HR back office in one
workspace: employee records, attendance, leave, statutory payroll, recruitment,
performance, and employee self-service. The same codebase operates two businesses:
the HRMS product sold to tenant organizations, and the SaaS platform that owns,
bills, and operates those tenants. The platform is India-first (INR currency,
EPF/ESI/PT/TDS payroll rules, Asia/Calcutta default timezone) while remaining
configurable per tenant.

## 2. Product Surfaces

1. **Public marketing site (`#/`)** — product overview, module tour, pricing plans,
   self-serve workspace signup with live subdomain availability check, and login
   entry points for both platform staff and tenant users.
2. **Platform super-admin (`#/admin/*`)** — internal console for the SaaS operator:
   business overview, tenant lifecycle management, plan and subscription management,
   payment recording, platform user administration, audit logs, global settings,
   and system health.
3. **Tenant HRMS (`#/app/*`)** — the workspace each customer uses: full HR modules
   plus Employee Self-Service (ESS) for every employee.

In the sandbox all three surfaces are hash-routed inside a single Next.js page;
production maps them to `workzenhr.in`, `{tenant}.workzenhr.in`, and an internal
admin host (see MULTI_TENANCY.md).

## 3. Personas

| Persona | Surface | Primary needs |
|---|---|---|
| SaaS operator (SUPER_ADMIN) | Platform | Tenant health, provisioning, billing actions, platform staff management |
| SaaS support / finance (SUPPORT, FINANCE) | Platform | Read-only oversight; FINANCE records payments and manages subscriptions |
| Organization owner (OWNER) | Tenant | Full control: settings, team, payroll approval, all modules |
| HR admin / manager (HR_ADMIN, HR_MANAGER) | Tenant | Employees, org structure, attendance, leave approvals, announcements, documents |
| Department manager / team lead (DEPT_MANAGER, TEAM_LEAD) | Tenant | Team attendance and leave approvals, reviews, reports |
| Payroll administrator (PAYROLL_ADMIN) | Tenant | Payroll rules, salary structures, run processing, audit visibility |
| Recruiter (RECRUITER) | Tenant | Jobs, candidates, applications, interviews |
| Employee (EMPLOYEE) | Tenant | ESS: check-in/out, leave requests, payslips, documents, announcements, goals |

## 4. Module Requirements

### 4.1 Marketing and signup (implemented)
- Landing page with module overview and pricing per plan (STARTER, PROFESSIONAL,
  BUSINESS; per-employee/month pricing ex-GST, 14-day trial on paid plans).
- Signup: org name, subdomain slug (validated, reserved words blocked, availability
  check), owner name/email/password, plan selection. Provisions a usable workspace
  immediately (seeded leave types, shift, statutory payroll rules, welcome
  announcement) and auto-logs the owner in.
- Login with mode selector (tenant workspace, optional workspace slug; platform mode).

### 4.2 Platform admin (implemented)
- Overview: tenant counts by status, total employees, MRR/ARR computed from active
  subscriptions and employee counts, 12-month tenant growth, 6-month revenue,
  plan distribution, recent activity.
- Tenants: searchable/paginated list with plan and subscription status; create
  (SUPER_ADMIN); actions: suspend (kills all sessions), activate, restore deleted
  tenant, reset workspace admin password (temporary password, forced change).
- Plans: create, edit, deactivate (soft-delete when in use), delete when unused.
- Subscriptions: list, assign/change plan (employee-count guard against plan cap),
  cancel, renew, reactivate, extend trial, mark past due (SUPER_ADMIN, FINANCE).
- Payments: paginated ledger; record manual/Razorpay-referenced payments; a PAID
  payment settles a TRIALING or PAST_DUE subscription and activates the tenant
  (SUPER_ADMIN, FINANCE).
- Platform users: list, invite, role change, suspend (SUPER_ADMIN); guards: cannot
  suspend self, must keep at least one active SUPER_ADMIN.
- Audit logs, global settings (branding, support email, root domain, feature flags,
  maintenance mode), health dashboard (DB, app, jobs, email status + metrics).

### 4.3 Tenant HRMS (implemented)
- **Dashboard**: today's attendance, pending leave approvals, recruitment funnel,
  payroll status for the current period, department distribution, birthdays and
  work anniversaries, upcoming holidays, recent activity feed.
- **Employees**: CRUD with auto-generated employee codes (`{PREFIX}-E###`),
  department/designation/manager links, employment status and type, emergency
  contacts, activity history; CSV bulk import (validated per row, error report)
  and CSV export; soft delete.
- **Org**: departments (with head), designations (with level), shifts (time,
  break, grace), organization chart by reporting hierarchy, holidays calendar.
- **Attendance**: daily sheet with bulk marking, range reports, ESS check-in /
  check-out with late detection (shift grace), worked-minute and overtime
  computation, corrections recorded with the approver's identity.
- **Leave**: leave types (annual days, paid flag), employee requests with balance
  validation (weekend-excluding day count, half-day support), approval workflow
  (approve/reject/cancel) that consumes balances and writes LEAVE attendance
  records, per-year leave balances.
- **Payroll**: versioned statutory rules (EPF, ESI, PT, TDS) per tenant; salary
  structures (gross, basic/HRA percent, custom components); monthly runs that
  compute payslips for all active structures; state machine DRAFT -> APPROVED ->
  PAID (or CANCELLED) with separation of duties; payslip viewer with full
  earnings/deductions/tax breakdown; published to employees only after PAID.
- **Recruitment**: job openings, candidates (unique per tenant email), applications
  with stage pipeline (APPLIED -> SCREENING -> INTERVIEW -> OFFER -> HIRED/REJECTED),
  interviews with rounds, mode, feedback, rating.
- **Performance**: review cycles with self/manager/overall ratings and narrative
  fields; goals with metric, target, progress, status.
- **ESS**: single aggregate for the signed-in employee — profile, today's attendance,
  30-day attendance summary, leave balances and requests, payslips, announcements,
  upcoming holidays, goals, reviews, own documents.
- **Announcements** (ALL or department audience, priority), **Documents** (categories,
  access levels, file download), **Notifications** (in-app, unread count, mark read),
  **Reports** (headcount, attendance, leave, payroll, attrition, recruitment),
  **Team** (user invites with temporary passwords, role/status management, password
  change), **Settings** (org profile, work hours, week start, work days, fiscal year
  start, employee code prefix, branding), **Audit logs**.

## 5. Payroll and Statutory Scope (implemented, review pending)

- Rates, ceilings, and slabs live in per-tenant `PayrollRule` rows (versioned,
  `effectiveFrom`, JSON config); the engine contains no statutory constants.
- Computed per payslip: EPF (employee rate on basic capped at wage ceiling), ESI
  (gross ceiling check), PT (slab lookup), TDS (optional; simplified annual
  projection with standard deduction, new-regime slabs; monthly = annual/12).
- Fixed structure components: Basic and HRA as percentages of gross; Conveyance
  and Medical as fixed allowances; Special Allowance as the balancing figure;
  custom earnings/deductions supported.
- Requirement for production: sign-off from payroll compliance; extend TDS with
  declared exemptions and regime choice; verify current fiscal-year values.

## 6. RBAC Roles

Tenant roles (enforced server-side per permission): OWNER, HR_ADMIN, HR_MANAGER,
DEPT_MANAGER, TEAM_LEAD, PAYROLL_ADMIN, RECRUITER, EMPLOYEE. Permissions span
dashboard, employees, org, attendance, leave, payroll, recruitment, performance,
announcements, documents, reports, team, settings, audit. Platform roles:
SUPER_ADMIN, SUPPORT, FINANCE. Full matrix in src/lib/rbac.ts and API_SPECIFICATION.md.
Payroll separation of duties: PAYROLL_ADMIN manages structures/rules and processes
runs; only OWNER or HR_ADMIN can approve or mark a run paid.

## 7. Non-Functional Requirements

- **Isolation**: every tenant-owned row carries `tenantId`; all queries scoped by
  the server-resolved session tenant; spoofed tenant identifiers rejected.
- **Security**: scrypt password hashing, DB-backed httpOnly session cookies,
  login rate limiting, session revocation on suspension/reset, audit logging at
  both platform and tenant levels, zod validation on all writes.
- **Availability and operability**: single deployable app in sandbox; production
  adds PostgreSQL, Redis-backed job queue, object storage, health endpoints.
- **Portability**: schema and engine are SQLite/PostgreSQL-portable; no vendor
  lock-in in payroll configuration.
- **Auditability**: every privileged action writes an audit row with actor, role,
  entity, and metadata.
- **Performance**: indexed tenant-scoped queries, paginated lists (default 10,
  max 100), client-side table search/sort/filter within a page.
- **Accessibility and responsiveness**: semantic landmarks, keyboard support,
  focus rings, mobile-first layouts.

## 8. Implementation Status

| Area | Status |
|---|---|
| Marketing, signup, provisioning, auth | Implemented |
| Platform admin (all sections above) | Implemented |
| Core HRMS (employees, org, dashboard) | Implemented |
| Attendance, leave, shifts, holidays | Implemented |
| Payroll engine, runs, payslips | Implemented; compliance review required before production |
| Recruitment, performance, ESS, documents, announcements | Implemented |
| Automated test suite, CI/CD | Planned |
| PostgreSQL + RLS, Redis/BullMQ, S3, SMTP | Planned (sandbox deviations documented) |
| Wildcard DNS/TLS deployment, Razorpay live keys, MFA, dark mode | Planned |
