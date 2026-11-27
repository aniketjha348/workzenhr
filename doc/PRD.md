# WorkZenHR — Product Requirements Document

| | |
|---|---|
| Product | WorkZenHR — multi-tenant HRMS SaaS, India-first payroll and compliance |
| Status | Shipped (web + mobile + infrastructure). Open items in §9 |
| Version | 2.0 |
| Surfaces | Marketing, platform console, tenant workspace |

## 1. Vision

WorkZenHR gives small and mid-sized Indian organisations a complete HR back office in one workspace: employee records, attendance, leave, statutory payroll, recruitment, performance and employee self-service. The same codebase operates two businesses at once — the HRMS sold to tenant organisations, and the SaaS platform that owns, bills and operates those tenants.

India-first by default: INR, EPF/ESI/PT/TDS payroll rules, `Asia/Calcutta` timezone, GST invoices. Configurable per tenant where the law varies by state.

## 2. Product surfaces

| Surface | Host | Purpose |
|---|---|---|
| Marketing | `<root domain>` (`workzenhr.in`, `www.workzenhr.in`) | Product pages, pricing, module finder, legal, self-serve signup, login |
| Platform console | `admin.<root domain>` | Operator tooling: tenants, plans, subscriptions, payments, staff, audit, health |
| Tenant workspace | `{slug}.<root domain>` | The HRMS each customer uses, plus ESS for every employee |

Three surfaces, one deployment: the host header picks the surface, and `apps/web/src/proxy.ts` redirects `/` to `/login` on the login-only hosts. See [MULTI_TENANCY.md](MULTI_TENANCY.md).

## 3. Personas

| Persona | Surface | Primary needs |
|---|---|---|
| SaaS operator (`SUPER_ADMIN`) | Platform | Tenant health, provisioning, billing actions, staff management |
| Support / finance (`SUPPORT`, `FINANCE`) | Platform | Read-only oversight; finance records payments and manages subscriptions |
| Organisation owner (`OWNER`) | Tenant | Full control: settings, team, payroll approval, every module, billing |
| HR admin / manager (`HR_ADMIN`, `HR_MANAGER`) | Tenant | Employees, org, attendance, leave approvals, announcements, documents |
| Department manager / team lead (`DEPT_MANAGER`, `TEAM_LEAD`) | Tenant | Team attendance and leave approvals, reviews, scoped reports |
| Payroll administrator (`PAYROLL_ADMIN`) | Tenant | Rules, salary structures, run processing, audit visibility |
| Recruiter (`RECRUITER`) | Tenant | Jobs, candidates, applications, interviews |
| Employee (`EMPLOYEE`) | Tenant | ESS: punch in/out, leave requests, payslips, documents, announcements, goals |

## 4. Commercial model

Pricing is **per employee, per month, by module** — no free trial. `src/lib/plans.ts` is the source of truth.

| Module | ₹ / employee / month | What it unlocks |
|---|---|---|
| Core | 0 | Employees, org, attendance, leave, announcements, documents, settings |
| Payroll | 25 | Statutory rules, structures, runs, payslips, PDFs |
| Attendance Pro | 10 | Selfie/geofenced punch, corrections workflow, exports |
| Reports | 10 | Headcount, attrition, leave, attendance, payroll cost, audit log |
| Recruitment | 15 | Jobs, candidates, applications, interviews |
| Performance | 15 | Goal tracking and review cycles |

| Plan | Monthly | Annual | Employees | Modules |
|---|---|---|---|---|
| Starter | ₹0 | ₹0 | up to 10 | Core |
| Professional | ₹45 | ₹450 | unlimited | Core, Payroll, Attendance Pro, Reports |
| Business | ₹75 | — | unlimited | Everything |

- GST at 18% is added server-side (CGST+SGST intra-state, IGST inter-state) and shown as a real breakup on the invoice.
- Online checkout is capped at ₹1,00,000 per order (`MAX_ONLINE_PAYMENT_INR`); larger amounts go through assisted settlement.
- Seat count drives the amount: `per-employee price × active seats`, computed on the server. A client-supplied amount is never trusted.

## 5. Module requirements

### 5.1 Marketing and signup

- Landing page with module tour, plan comparison, and a module finder that recommends a plan from selected needs.
- Signup: org name, validated subdomain (reserved words blocked, live availability check), owner name/email/password, plan selection. Provisions a usable workspace in one transaction — leave types, default shift, statutory payroll rules, welcome announcement — and signs the owner in.
- Login: one form; the host decides the plane (platform on `admin`, tenant on a workspace subdomain, both on the apex with a workspace field).
- Legal and trust pages: privacy, terms, security, compliance, FAQ, changelog.

### 5.2 Platform console

- **Overview** — tenant counts by status, total employees, MRR/ARR from active subscriptions, 12-month tenant growth, 6-month revenue, plan distribution, recent activity.
- **Tenants** — searchable, paginated, with plan and subscription state. Create, rename, brand, suspend (revokes every session), activate, soft delete, restore, issue a temporary owner password, extend a trial.
- **Plans** — create, edit, deactivate when in use, delete when unused. Modules are part of the plan definition.
- **Subscriptions** — list, assign or change plan (employee-count guard against the plan cap), change cycle and seats, cancel, renew, reactivate, mark past due.
- **Payments** — ledger, assisted settlement with a derived GST breakup, order creation on a tenant's behalf, invoice download.
- **Platform users** — invite, change role, suspend. Cannot suspend yourself or remove the last active `SUPER_ADMIN`.
- **Audit logs**, **global settings** (brand, support email, root domain, feature flags, maintenance mode), **health** (database, queue, mail, session counts, 24-hour events).

### 5.3 Tenant workspace

- **Dashboard** — today's attendance, pending leave, recruitment funnel, current payroll status, department distribution, birthdays and anniversaries, upcoming holidays, activity feed.
- **Employees** — CRUD with auto-generated codes (`{PREFIX}-E###`), department/designation/manager links, statutory IDs (PAN, UAN, PF, ESI, bank), tax regime and declarations, shift assignment, emergency contacts, assets history. CSV import with a per-row error report and CSV export. Soft delete.
- **Organisation** — departments with heads, designations with levels, shifts with break and grace, org chart from the reporting hierarchy, holiday calendar.
- **Attendance** — daily sheet with bulk marking, range reports, ESS punch with optional selfie and GPS, late detection against shift grace, worked/overtime minutes, correction requests with an approval trail. LOP days feed payroll.
- **Leave** — leave types with annual entitlement and paid flag, requests with weekend-excluding day counts and half-day support, balance validation, approval that consumes balances and writes `LEAVE` attendance rows, manual adjustments and year-end carry-forward.
- **Payroll** — versioned statutory rules per tenant, salary structures with effective dates, monthly runs computed in the worker, the `DRAFT → APPROVED → PAID` state machine with separation of duties, payslip viewer with the full breakdown, PDF download, individual and bulk email, release to employees only after `PAID`.
- **Recruitment** — openings, candidates, applications with a stage pipeline, interviews with rounds, mode, feedback and rating.
- **Performance** — review cycles with self/manager/overall ratings and narrative fields; goals with metric, target, progress, status.
- **ESS** — one aggregate for the signed-in employee: profile, today's attendance, 30-day summary, leave balances and requests, payslips, announcements, holidays, goals, reviews, own documents.
- **Also** — announcements (all or by department), documents (categories, access levels, authenticated download), notifications, reports with CSV export, team and role management, workspace settings, audit log.

### 5.4 Mobile

`apps/mobile` — React Native + Expo client for Android and iOS. Employees punch in/out with GPS and camera capture, view attendance and leave balances, request leave, and read payslips. Session tokens are kept in `expo-secure-store`; the client authenticates with the same `/api/v1` endpoints and opts into a body token via `x-workzen-client: mobile`, because it has no cookie jar.

## 6. Payroll and statutory scope

Rates, ceilings and slabs live in per-tenant `PayrollRule` rows (versioned, effective-dated, JSON config). **The engine holds no statutory constants.** Defaults for a new workspace come from `src/lib/statutory-defaults.ts`, which ships `FY2025-26` and `FY2026-27` sets.

Computed per payslip: EPF (employee/employer rate on basic, capped at the wage ceiling, with EPS/EDLI/admin split), ESI (only under the gross ceiling), PT (state slab lookup with an annual cap and the Maharashtra February top-up), TDS (new or old regime, slabs, §87A, surcharge with marginal relief, cess, standard deduction, declared exemptions), gratuity provision, and LWF where the state enables it.

Structure: Basic and HRA as percentages of gross, fixed Conveyance and Medical, custom components, and a Special Allowance that balances to gross.

Every payslip stores a `taxBreakup` recording each rate, ceiling, applicability decision and rule version used, so any figure can be re-derived years later. A run is immutable once `PAID`, and each payslip stamps the `structureId` it was computed from.

## 7. RBAC

Eight tenant roles — `OWNER`, `HR_ADMIN`, `HR_MANAGER`, `DEPT_MANAGER`, `TEAM_LEAD`, `PAYROLL_ADMIN`, `RECRUITER`, `EMPLOYEE` — across 28 permissions. Three platform roles: `SUPER_ADMIN`, `SUPPORT`, `FINANCE`.

Enforcement is server-side at the API (`requireTenant(req, permission)`), never in the UI. Employee-scoped roles additionally resolve through a scope helper, so a manager sees their team and not the organisation.

Separation of duties is explicit: `PAYROLL_ADMIN` builds rules, structures and runs; only `OWNER` or `HR_ADMIN` can approve or pay.

## 8. Non-functional requirements

| Area | Requirement | Where |
|---|---|---|
| Isolation | Every tenant row carries `tenantId`; queries scoped by session tenant; spoofed identifiers rejected; RLS as a backstop | `db.ts`, `api.ts`, RLS policies |
| Security | scrypt hashing, DB-backed `httpOnly` sessions, OTP, Redis rate limits that fail closed, same-origin checks, CSP, audit at both planes | [SECURITY.md](SECURITY.md) |
| Availability | Health endpoint, container healthcheck, autoscaled ECS service, graceful worker shutdown | `infra/` |
| Durability | PostgreSQL with migrations; payroll runs recoverable via the orphan sweep | `prisma/migrations`, `worker.ts` |
| Auditability | Every privileged action writes an audit row with actor, role, entity and metadata | both audit tables |
| Performance | Indexed tenant-scoped queries, paginated lists (default 25, max 100) | schema indexes |
| Accessibility | Semantic landmarks, labelled controls, keyboard support, visible focus, AA contrast on tokens | design system docs |
| Portability | Schema and engine run on SQLite (dev/test) and PostgreSQL (production) unchanged | dual schema files |

## 9. Implementation status

| Area | Status |
|---|---|
| Marketing site, signup, provisioning, auth (password, OTP, reset, invite) | Shipped |
| Platform console (all sections above) | Shipped |
| Core HRMS: employees, org, dashboard, settings, team | Shipped |
| Attendance (incl. selfie/geofence), leave, shifts, holidays, corrections | Shipped |
| Payroll engine, runs, payslips, PDF, email | Shipped; **CA sign-off required** before live payroll |
| Recruitment, performance, ESS, documents, announcements, notifications, reports | Shipped |
| Billing: modules, plans, Razorpay orders, webhooks, GST invoices | Shipped |
| Background jobs (BullMQ worker), maintenance cron | Shipped |
| PostgreSQL + RLS, Redis, S3, SES/SMTP | Shipped |
| Tests and CI (30 test files, 2 GitHub Actions workflows) | Shipped |
| Deployment: Docker Compose, ECS Fargate, Terraform, wildcard DNS/TLS | Shipped |
| Mobile app (Expo, Android + iOS) | Shipped |

## 10. Open items

| Item | Why it matters |
|---|---|
| Chartered-accountant sign-off on statutory figures | Payroll must be correct before the first live run; rates follow published notifications but need professional review |
| MFA (TOTP) for `OWNER` and platform staff | Payroll approval and platform console are single-factor today |
| Dark mode toggle | Tokens exist; no product switch |
| Payslip emailing off the request path | Large batches are slow synchronously; a queue job is the natural next step |
| Custom domains | `Tenant.customDomain` is stored but host resolution does not yet map it |
| Formula-injection hardening on CSV export | Spreadsheet clients execute leading `=`, `+`, `-`, `@` |
