# App Discovery: WorkZen HR

Generated: 2026-12-10 · Source: `frontend/src` (SPA shell + 20 module UIs) and `backend` endpoints.

## Application Type

Multi-tenant HRMS + payroll SaaS. One Next.js app serving **three surfaces by hostname**, resolved in
`components/layout/router-core.client.ts` via `parseHostTopology(hostname, NEXT_PUBLIC_BASE_DOMAIN)`:

| Host | Surface | Entry | Internal prefix |
|---|---|---|---|
| apex / `www` | Public marketing site | `MarketingApp` | `/` |
| `admin.*` | Platform super-admin console | `PlatformLoginPage` → `PlatformApp` | `/admin` |
| `<tenant>.*` | Tenant HR workspace | `LoginPage` → `TenantApp` | `/app` |

The whole tenant workspace is a **client-side SPA** (`app/page.tsx` renders `AppRoot`, `instant = false`).
Navigation is a hash/History router (`router.client.tsx`), not file-based routes, so every screen below is
reached through `/app/<section>` (external path `/dashboard`, `/employees`, …).

## Tech Stack

- Frontend: Next.js App Router shell, React client SPA, TypeScript, Tailwind + shadcn-style `components/ui`
  (Dialog, Sheet, Card, Tabs, Table, Toast), lucide icons, React Query-style mutation hooks per module.
- Backend: Java 25 / Spring Boot 3.5.16, PostgreSQL 16 (+RLS), Redis, 20 modules, 241 endpoints.
- Auth: cookie session (HttpOnly) + CSRF echo, host-bound sessions, TOTP MFA, lockout.

## User Roles

Tenant side (`TenantPermissions`, 8 roles):

- **OWNER** — everything (`*`), tenant-wide settings, billing, roles.
- **HR_ADMIN** — employees/org writes, lifecycle, leave/attendance admin, payroll read+process+approve, documents, recruitment, performance, settings, audit.
- **HR_MANAGER** — same day-to-day HR minus payroll approve and audit.
- **DEPT_MANAGER** — read employees/org, approve leave, write performance, approve expenses, read documents/assets, reports.
- **TEAM_LEAD** — read team, approve leave, write performance, request expenses.
- **PAYROLL_ADMIN** — payroll read/process/approve, salary reads, attendance reads, expenses approve.
- **RECRUITER** — recruitment read/write, candidate hire.
- **EMPLOYEE** — ESS only: `ess:access`, `leave:request`, `announcements:read`, `expenses:request`, `letters:request`, `helpdesk:request`, `polls:vote`.

Platform side: `PlatformUser` with a free-form `role` string (no platform permission map), plus SUPER_ADMIN-like
handling in the console.

## Feature Map

### Public marketing (`modules/marketing`)
- Landing sections (hero, features, pricing, testimonials, FAQ, CTA) with anchor scrolling
- Book a demo form (`/demo`: name, email, company, size, website, message)
- Careers page listing public jobs + apply form (`/careers`)
- Legal page, OG image, sitemap, robots

### Signup & provisioning (`modules/auth/ui/SignupPage`)
- Create workspace: company name, owner name, email, password, subdomain slug with live availability check, plan choice, industry/company size
- Returns temp password/plan context; owner lands in the workspace with `mustChangePassword`

### Tenant authentication (`modules/auth`)
- Login (email + password), TOTP code when enrolled, "Demo credentials" helper
- Temporary-password gate (`ChangePasswordScreen`) blocking the workspace
- Profile menu (account menu), sign out, theme toggle
- Platform login is a separate surface/login

### Tenant workspace shell (`modules/tenant-workspace`)
- Sidebar with 8 groups: Overview, People, Time, Finance, Talent, Workplace, Insights, Configure
- Topbar: command palette trigger ("Search workspace"), notification bell, theme toggle, profile menu
- Command palette with fuzzy nav + entity search
- Maintenance banner, brand color theming, role-gated nav (perm + plan module + tenant feature flags)
- RoleGate wrappers (Organization, Lifecycle, Recruitment, Assets, Reports)

### Dashboard & ESS (`modules/reports/ui/DashboardPage`, `modules/employees/ui/EssPage`)
- KPI strip, momentum sparkline, absence meter, activity timeline, upcoming holidays, birthdays/anniversaries, who's out, pending approvals
- My Workspace: profile, attendance summary, leave balances/requests, holidays, payslips, announcements, MFA card

### Employees & organization (`modules/employees`)
- Employee list (search, filters, pagination), create/edit, detail with tabs (Personal, Employment, Salary, Timeline)
- Salary revision dialog + revision history, reset password, upload document, status actions (exit/reinstate)
- CSV import (upload, mapping/preview, row errors) and CSV export
- Organization page: departments, designations, locations, teams (+ org chart view)

### Time (`modules/attendance`, `modules/leave`)
- Attendance register, my attendance, punch in/out, punch-correction request + review
- Shifts (create/patch, assign to employee), holidays CRUD
- Biometric: register device, add connector, mint connector token, map device employee, reprocess events
- Leave: apply (type, dates, reason), my requests, approvals (bulk approve/reject), balances, calendar, leave types CRUD

### Payroll (`modules/payroll`)
- Runs list + detail, New payroll run, recalculate draft, submit/approve/paid/lock/reverse, LOP inputs
- Export CSV / bank advice / ECR / ESI / PT files
- Salary components, templates, structures, salary revision history
- Payroll rules: publish a new rule version, version history, toggle active
- Loans (create/approve/settle), tax profiles + declarations + investment proofs review, TDS challans, TDS return, Form 16 certificates (import/publish/download)
- Payslips (self and admin list)

### Recruitment (`modules/recruitment`)
- Jobs (create/edit/close), candidates list + detail, add candidate, interview scheduling + feedback, hiring funnel, analytics KPIs (time-to-hire, hires this quarter), "Also create employee record" on hire

### Lifecycle (`modules/lifecycle`)
- Onboarding checklist + setup checklist, task add/complete, templates
- Probation list + confirm, Exit initiate/cancel/preview settlement/settle

### Workplace (`modules/expenses`, `assets`, `documents`, `communications`)
- Expense claims: new claim, my claims, approvals, mark reimbursed
- Assets: add, allocate, return with condition, allocations to date, statuses
- Documents: upload (drag/drop), categories, download, delete, access logs
- Letters: templates CRUD, request letter, approve/reject, issue, download
- Announcements: create (audience/priority/pin/expiry), acknowledge
- Polls: create with options, anonymous, vote/change vote, close
- Helpdesk: create ticket, list/filter, assign, status, resolution
- Notifications: list, mark read/all read, preferences, bell dropdown, live stream

### Talent cycle & approvals (`modules/performance`, `modules/approvals`)
- Goals: create/patch, progress, quarter/status filters
- Reviews: create, ratings, manager comments, acknowledge
- Approvals: workflow config (module, levels, approver by role/member), inbox, approve/reject with note

### Insights (`modules/reports`)
- Dashboard (see above), six report tabs (headcount, attrition, attendance, leave, payroll, recruitment), CSV export
- Global search (`/search`)

### Settings (`modules/settings`)
- Branding (name, logo text, brand color), company details, statutory profile (PAN/TAN/PF/ESI/PT codes, signatory)
- Leave year config, cross-year requests, tax declaration lock date, weekly offs
- Custom roles (create/edit permissions), member role assignment
- Audit log list, maintenance mode toggle

### Platform console (`modules/platform-admin`)
- Dashboard, Tenants (create/edit/activate/suspend/restore/delete, verify domain, reset admin), Plans (create/edit/pricing),
  Subscriptions, Billing/payments (retry), Users, Audit logs, Monitoring, Platform settings

## Navigation Structure

```text
/                      marketing (sections + anchors)
/demo                  demo request form
/careers               public careers + apply
/signup                create workspace
/login                 tenant login
/app/dashboard         Dashboard            (perm employees:read)
/app/ess               My Workspace
/app/employees[/:id]   Employees list/detail (employees:read)
/app/lifecycle         Onboarding & Exit     (lifecycle:manage)
/app/organization      Organization          (org:read)
/app/attendance        Attendance            (feature attendance)
/app/leave             Leave                 (feature leave)
/app/payroll           Payroll               (feature payroll)
/app/expenses          Expenses
/app/recruitment       Recruitment           (recruitment:read)
/app/performance       Performance           (feature performance)
/app/announcements     Announcements
/app/documents         Documents             (feature documents)
/app/assets            Assets                (assets:read)
/app/letters           Letters
/app/helpdesk          Helpdesk              (helpdesk:request)
/app/polls             Polls                 (polls:vote)
/app/notifications     Notifications
/app/reports           Reports               (reports:read)
/app/approvals         Approvals
/app/settings          Settings
/admin/login           platform login
/admin/dashboard|tenants|subscriptions|billing|plans|users|audit-logs|monitoring|settings
```

## Data Entities (user-visible)

employee (+events), department, designation, office location, team, shift, attendance record, attendance correction,
holiday, leave type/request/balance/ledger, salary component/template/structure, payroll rule/run/payslip,
loan + installments, tax profile + investment proof + TDS challan + tax certificate, expense claim, asset +
assignment, document + access log, letter template/request, announcement (+ack), poll (+option/vote),
helpdesk ticket, notification (+preferences), goal, performance review, approval workflow/step,
job opening, candidate, interview, exit record, hr task/template, tenant settings, statutory profile,
tenant role, tenant audit log, platform tenant/plan/subscription/payment/user/audit log/setting.

## Integrations

- Razorpay (signup order + signature/webhook verify) — optional, configured.
- Biometric devices: ADMS push, Hikvision push, Matrix push, pull connectors with device tokens.
- Local document storage driver (presigned drivers supported by the port; local streams bytes).
- No email/SMS/WhatsApp provider is wired (notifications are in-app + SSE); email verification token is returned out-of-band.
- No SSO/e-sign/calendar integrations.

## Error, empty and loading states

- `Not iffound` screen with "Back to dashboard", global `error.tsx`/"Try again", `PageLoading` skeleton per view.
- Mutation toasts + inline form errors; 403 role gates; 401 → login redirect; maintenance banner blocks writes contextually.
- Empty states per table/tab (e.g. "No claims yet", "No documents").
- Locked states: `mustChangePassword` gate, plan module hidden nav, tenant feature flag off.

## Recommended Story Topics

1. **Public site → trial signup** — the acquisition path (marketing, demo, careers, signup, slug check, first login, forced password change).
2. **Authentication & session security** — tenant login, lockout, TOTP enrolment, sign out, platform login, admin reset.
3. **Dashboard & self-service** — what an employee and a manager see first, ESS actions.
4. **Employees & organization** — the core record, salary revision, import, org structure, documents.
5. **Attendance & leave** — daily punch, correction, shift/holiday setup, leave apply/approve/calendar, biometrics.
6. **Payroll** — configure → run → approve → pay → payslip, plus revisions, loans, tax, statutory exports.
7. **Recruitment → onboarding → exit** — hire a candidate, onboard, confirm probation, exit with settlement.
8. **Workplace services** — expenses, assets, letters, documents.
9. **Communication, performance & approvals** — announcements, polls, helpdesk, goals/reviews, approval config.
10. **Insights & settings** — reports/export/search, branding, statutory profile, roles, audit, maintenance.
11. **Platform console** — tenant lifecycle, plan/billing, users, audit, monitoring.
