# Meridian HR — API Specification

Base URL: `/api/v1`. All endpoints exchange JSON; the session cookie
(`mhr_session`, httpOnly, SameSite=Lax, 7-day TTL) authenticates every request.
Source of truth: `src/app/api/v1/**` with shared plumbing in
`src/lib/server/api.ts`.

## 1. Conventions

- **Versioning**: `/api/v1/...`; breaking changes add a new version segment.
- **Success**: 200 (read/update), 201 (create), JSON body; list endpoints return
  `{ total, page, pageSize, ...items }`.
- **Error envelope**: `{ "error": "message", "code": "MACHINE_CODE" }`.
- **Validation**: zod schemas on every write (`parseBody`); first issue becomes a
  422 `VALIDATION` response.
- **Pagination**: `?page=1&pageSize=25` (default 25, max 100) via `pageParams`.
- **Status semantics**:

| Status | Meaning | Typical `code` |
|---|---|---|
| 400 | Malformed JSON body | — |
| 401 | No/invalid/expired session, suspended user or tenant | UNAUTHENTICATED |
| 403 | Wrong surface (platform vs tenant), missing permission/role, tenant spoof | FORBIDDEN, NO_PERMISSION, TENANT_MISMATCH |
| 404 | Resource missing in this tenant scope | — |
| 409 | Conflict: duplicate slug/email/period, invalid state transition, self-lockout guard | SLUG_TAKEN |
| 413 | CSV import over 2 MB | — |
| 422 | Validation failure (zod, slug rules, bad references, date logic) | VALIDATION, INVALID_SLUG |
| 429 | Login rate limit exceeded | RATE_LIMITED |
| 500 | Unhandled server error (details logged, not returned) | INTERNAL |

- **Roles/permissions**: platform endpoints check platform roles via
  `requirePlatform(req, roles?)`; tenant endpoints check the RBAC matrix via
  `requireTenant(req, permission)`. "any" below = authenticated context only.

## 2. Auth Endpoints

| Method | Path | Auth | Notes |
|---|---|---|---|
| POST | /api/v1/auth/login | none (rate limited) | `{mode: "platform"\|"tenant", email, password, workspace?}`; sets session cookie; `TENANT_MISMATCH` if slug does not match the user's tenant; audits platform.login / auth.login |
| POST | /api/v1/auth/logout | any | Deletes the session row; clears cookie |
| GET | /api/v1/auth/session | any | Returns `{authenticated, surface, user, tenant, permissions}` |
| POST | /api/v1/auth/signup | none | Self-serve provisioning: `{orgName, slug, ownerName, email, password, planCode}`; transactional workspace creation + auto-login; email simulated |
| GET | /api/v1/auth/slugs/[slug] | none | Subdomain availability check for the signup form |

## 3. Platform Endpoints (`/api/v1/platform`)

| Method | Path | Role | Notes |
|---|---|---|---|
| GET | /platform/overview | any platform | Stats (tenants, employees, MRR/ARR, growth, revenue), plan breakdown, recent activity |
| GET | /platform/tenants | any platform | Paginated, searchable; includes plan, subscription status, employee/user counts |
| POST | /platform/tenants | SUPER_ADMIN | Provision workspace via shared `provisionTenant` |
| POST | /platform/tenants/[id]/actions | SUPER_ADMIN | `suspend` (kills sessions) / `activate` / `restore` / `reset-admin` (temp password, forced change) |
| GET | /platform/plans | any platform | Plans with subscriber counts |
| POST | /platform/plans | SUPER_ADMIN | Create plan |
| PATCH | /platform/plans/[id] | SUPER_ADMIN | Edit pricing, limits, features, isActive |
| DELETE | /platform/plans/[id] | SUPER_ADMIN | Deletes if unused; otherwise soft-deactivates |
| GET | /platform/subscriptions | any platform | Paginated with plan + tenant |
| POST | /platform/subscriptions | SUPER_ADMIN, FINANCE | Assign/change plan (employee-count cap guard), start trial |
| PATCH | /platform/subscriptions/[id] | SUPER_ADMIN, FINANCE | `cancel` / `renew` / `reactivate` / `extend-trial` / `mark-past-due` |
| GET | /platform/payments | any platform | Paginated ledger, filter by status/tenant |
| POST | /platform/payments | SUPER_ADMIN, FINANCE | Record manual/Razorpay payment; PAID settles TRIALING/PAST_DUE subscription and activates tenant |
| GET | /platform/users | any platform | Platform staff list |
| POST | /platform/users | SUPER_ADMIN | Invite staff (role, password) |
| PATCH | /platform/users | SUPER_ADMIN | Role/status change; guards: no self-suspend, keep >=1 active SUPER_ADMIN; suspension kills sessions |
| GET | /platform/audit-logs | any platform | Paginated, searchable platform trail |
| GET | /platform/settings | any platform | Global settings singleton |
| PUT | /platform/settings | SUPER_ADMIN | Branding, support email, root domain, email config, notification toggles, feature flags, maintenance mode |
| GET | /platform/health | any platform | DB status/latency, uptime, sessions, 24h event counts, service status |

## 4. Tenant Endpoints (`/api/v1/tenant`)

Permission labels map to `src/lib/rbac.ts`. "self" rows note employee-scoping.

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET | /dashboard | dashboard:view | Today's attendance, approvals, funnel, payroll status, birthdays, holidays, activity |
| GET | /employees | employees:read | Paginated; q, departmentId, employmentStatus filters; embeds departments/designations |
| POST | /employees | employees:write | Auto employee code; reference guards within tenant |
| GET | /employees/[id] | employees:read | Full profile with relations and history |
| PATCH | /employees/[id] | employees:write | Update profile/status/org links |
| DELETE | /employees/[id] | employees:delete | Soft delete (`deletedAt`) |
| POST | /employees/import | employees:write | CSV bulk import (2 MB cap, row-level validation/errors) |
| GET | /employees/export | employees:read | CSV export (RFC-4180 quoting) |
| GET/POST | /departments | org:read / org:manage | List / create |
| PATCH/DELETE | /departments/[id] | org:manage | Update / delete (guard: employee or designation in use) |
| GET/POST | /designations | org:read / org:manage | List / create |
| PATCH/DELETE | /designations/[id] | org:manage | Update / delete |
| GET/POST | /shifts | org:read / org:manage | List / create |
| PATCH/DELETE | /shifts/[id] | org:manage | Update / delete |
| GET | /org-chart | org:read | Reporting hierarchy nodes/roots + departments |
| GET | /attendance | attendance:read | Day sheet (default today) or `from/to` range summary; holiday flag |
| POST | /attendance | attendance:write | Bulk mark/upsert one day; cross-tenant employee ids ignored; corrections stamped with corrector |
| PATCH | /attendance/[id] | attendance:write | Correct a single record |
| POST | /attendance/check-in | attendance:read (ESS) | self: check-in/check-out; late detection via shift grace; worked/overtime minutes |
| GET/POST | /leave-types | leave:read / leave:manage | List / create policy types |
| PATCH/DELETE | /leave-types/[id] | leave:manage | Update / delete |
| GET | /leave-requests | leave:read | Filter status/mine/employeeId; **EMPLOYEE role always scoped to own requests** |
| POST | /leave-requests | leave:request | self (HR may file for others); balance check, weekend-excluding day count |
| PATCH | /leave-requests/[id] | leave:read + approver role | `approve`/`reject` (OWNER/HR_ADMIN/HR_MANAGER/DEPT_MANAGER/TEAM_LEAD) consume balance and write LEAVE attendance; `cancel` allowed for own pending/approved requests |
| GET | /leave-balances | leave:read | Per year; EMPLOYEE role scoped to own balances |
| GET/POST | /holidays | org:read / leave:manage | List (upcoming) / create |
| PATCH/DELETE | /holidays/[id] | leave:manage | Update / delete |
| GET/POST | /payroll/rules | payroll:read / payroll:manage | Versioned statutory configs (EPF/ESI/PT/TDS) |
| GET/POST | /payroll/structures | payroll:read / payroll:manage | Salary structures; deactivate via isActive |
| GET | /payroll/runs | payroll:read | Run history |
| POST | /payroll/runs | payroll:manage | Create DRAFT + process all active structures into payslips |
| GET | /payroll/runs/[id] | payroll:read | Run + payslips with lines and tax breakup |
| PATCH | /payroll/runs/[id] | payroll:read + OWNER/HR_ADMIN | `approve` (DRAFT->APPROVED), `pay` (APPROVED->PAID, publishes), `cancel` (not PAID; deletes payslips) |
| GET | /payroll/runs/[id]/payslips/[pid] | payroll:read | Single payslip detail |
| GET/POST | /recruitment/jobs | recruitment:read / recruitment:manage | Openings list / create |
| PATCH/DELETE | /recruitment/jobs/[id] | recruitment:manage | Update / delete |
| GET/POST | /recruitment/candidates | recruitment:read / recruitment:manage | Candidate master (`@@unique([tenantId,email])`) / create |
| PATCH/DELETE | /recruitment/candidates/[id] | recruitment:manage | Update / delete |
| GET/POST | /recruitment/applications | recruitment:read / recruitment:manage | Pipeline list / create |
| PATCH | /recruitment/applications/[id] | recruitment:manage | Stage moves, rating, notes |
| GET/POST | /recruitment/interviews | recruitment:read / recruitment:manage | List / schedule |
| PATCH | /recruitment/interviews/[id] | recruitment:manage | Feedback, rating, status |
| GET/POST | /performance/reviews | performance:read / performance:manage | Review cycles |
| PATCH | /performance/reviews/[id] | performance:read (structured) | Progress/completion updates |
| GET/POST | /performance/goals | performance:read / performance:manage | Goals list / create |
| PATCH/DELETE | /performance/goals/[id] | performance:read (progress) / performance:manage | Update / delete |
| GET/POST | /announcements | announcements:read / announcements:manage | Audience ALL/DEPARTMENT, priority |
| PATCH/DELETE | /announcements/[id] | announcements:manage | Update / delete |
| GET | /documents | documents:read | Metadata list (org-level + per access level) |
| POST | /documents | documents:manage | Register/upload document (stored under `db/storage/<tenantId>/`) |
| GET | /documents/[id] | documents:read + access matrix | Secure streamed download (SECURITY.md) |
| PATCH | /documents/[id] | documents:manage | Rename, access level, expiry |
| DELETE | /documents/[id] | documents:manage | Delete record + file |
| GET | /notifications | any | Own notifications + unread count |
| PATCH | /notifications | any | Mark read (ids or all) |
| GET | /reports | reports:read | `type=headcount|attendance|leave|payroll|attrition|recruitment` |
| GET | /team | team:manage | Workspace users + invite status |
| POST | /team | team:manage | Invite user (temp password, INVITED status; email simulated) |
| PATCH | /team | team:manage | Role/status/resetPassword; guards: keep >=1 active OWNER, owner cannot be suspended; suspension/reset kills sessions |
| PUT | /team | any | Change own password (verifies current; must differ; clears tempPassword) |
| GET | /settings | settings:manage | Org profile + settings JSON |
| PATCH | /settings | settings:manage | Org name, branding, work hours/days, fiscal year, code prefix |
| GET | /audit-logs | audit:read | Tenant action trail (paginated, searchable) |
| GET | /ess | any with employee profile | Self-service aggregate (profile, attendance, balances, payslips, docs, goals...) |

## 5. Self-Scoping Rules (EMPLOYEE role)

- `leave-requests` GET: query forced to `employeeId = session.employeeId`
  (or `"none"` when unlinked) regardless of client parameters.
- `leave-balances`: same forced scoping.
- `attendance/check-in` and `ess`: operate strictly on the linked employee
  record; 404 `NO_EMPLOYEE_PROFILE` when the account has no profile.
- `documents` download: access matrix allows EMPLOYEE only `SELF`-level documents
  where `employeeId` equals the session's own.
- `notifications`: always filtered by the session user id.
- Payslips reach employees only via `ess` (own employeeId) after a run is PAID;
  the payroll run endpoints remain gated behind `payroll:read`, which EMPLOYEE
  holds only for self-service aggregates.

## 6. Rate Limiting

- Login: sliding window per `ip + email`, 10 attempts / 5 minutes, reset on
  success (`clearRateLimit`); response 429 `RATE_LIMITED`.
- Storage: in-memory map keyed `login:{ip}:{email}` — process-local by design in
  the sandbox; production replaces the store with Redis (same interface).
- General API calls are not rate-limited in the sandbox; production adds
  per-IP/per-tenant middleware at the gateway for burst control.

## 7. Cross-Tenant Protection Notes

- **Server-side tenant resolution**: `requireTenant` derives `tenantId` only from
  the authenticated `TenantUser` record; the client cannot pass a tenant id that
  is honored.
- **`assertTenantMatch(ctx, slugOrId)`**: any client-supplied tenant identifier
  (slug header, query, path param) must equal the session tenant's slug or id;
  mismatch -> 403 `TENANT_MISMATCH`.
- **Scoped reads/writes**: every Prisma query in tenant routes includes
  `tenantId: ctx.tenant.id`; id-based lookups use `findFirst` with the scope
  rather than bare `findUnique`, so foreign ids resolve to 404.
- **Reference validation**: creating employees/leave/attendance validates that
  referenced department/designation/manager/employee rows belong to the tenant.
- **Composite uniques** (DATABASE_DESIGN.md) prevent cross-tenant key collisions
  even under direct DB access.
- **Platform/tenant surface separation**: platform sessions are rejected by
  `requireTenant` (403) and vice versa; suspended tenants fail authentication
  outright.
