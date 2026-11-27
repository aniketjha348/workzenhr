# WorkZenHR — API Specification

All HTTP endpoints live under `/api/v1` in `apps/web/src/app/api/v1/`. There are **94 route files**; several expose more than one method.

- [1. Conventions](#1-conventions)
- [2. Permissions](#2-permissions)
- [3. Authentication endpoints](#3-authentication-endpoints)
- [4. Tenant endpoints](#4-tenant-endpoints)
- [5. Platform endpoints](#5-platform-endpoints)
- [6. Error codes](#6-error-codes)
- [7. Module gating](#7-module-gating)

---

## 1. Conventions

### Envelope

Every response is JSON. Success returns the resource directly; failure returns:

```json
{ "error": "Human readable message", "code": "MACHINE_CODE" }
```

`route()` in `src/lib/server/api.ts` produces these envelopes. `ZodError` becomes `422 VALIDATION` with a `details` array; unknown errors become `500 INTERNAL` and are logged server-side only.

### Authentication

Session cookie `mhr_session` (`httpOnly`, `SameSite=Lax`, `Secure` in production). Two disjoint identity planes:

- `/api/v1/tenant/*` requires a `TENANT` session and resolves the tenant from that session, then checks it matches the request host.
- `/api/v1/platform/*` requires a `PLATFORM` session with an allowed platform role.
- `/api/v1/auth/*` is public except `GET /auth/session` and `POST /auth/logout`.

An unreachable auth backend answers `503 AUTH_BACKEND_UNAVAILABLE`; a missing or expired session answers `401 UNAUTHENTICATED`. They are deliberately distinct.

### CSRF

Mutating requests (`POST`, `PUT`, `PATCH`, `DELETE`) are origin-checked when `Origin` or `Referer` is present; a mismatch answers `403 CSRF`. Non-browser clients (the mobile app, integrations) omit those headers, and are protected by the `httpOnly` + `SameSite=Lax` cookie instead. `SameSite=None` must never be used without adding a token scheme.

### Pagination and filtering

List endpoints accept `?page=` (1-based) and `?pageSize=` (default 25, capped 100), and return a page object. Many accept `?q=` for free-text search and entity filters (`status`, `departmentId`, `from`, `to`).

### Money

Payroll amounts are integer **rupees**. Payment and billing amounts are integer **paise** internally and surface as whole rupees at the HTTP boundary with an explicit GST breakup.

### Rate limits

Distributed fixed-window counters in Redis; production fails **closed** if Redis is unavailable (a per-process bucket is used in development only). Limiter keys: `ip+email` for login and OTP send, `ip` for password reset and demo requests.

### Idempotency

Payment verification and the Razorpay webhook are idempotent on `PaymentOrder.orderId`; provisioning is idempotent on `Tenant.slug`; payroll enqueue is idempotent on the BullMQ job id `payroll-{runId}`.

---

## 2. Permissions

`src/lib/rbac.ts` defines 8 roles and 28 permissions. `requireTenant(req, permission)` checks both the role grant and — through `PERM_MODULE` — the tenant's plan.

| Role | Label | Typical scope |
|---|---|---|
| `OWNER` | Owner | Everything, including payroll approve/pay and billing |
| `HR_ADMIN` | HR Admin | Employees, org, leave, attendance, payroll approve |
| `HR_MANAGER` | HR Manager | Employees, org, leave, attendance |
| `DEPT_MANAGER` | Department Manager | Team-scoped employee and leave views |
| `TEAM_LEAD` | Team Lead | Team-scoped views, attendance |
| `PAYROLL_ADMIN` | Payroll Admin | Payroll read/manage (no approve) |
| `RECRUITER` | Recruiter | Recruitment module |
| `EMPLOYEE` | Employee | Self-service only (`payroll:self:read`, `leave:request`) |

Permission keys: `dashboard:view`, `employees:read`, `employees:write`, `employees:delete`, `org:read`, `org:manage`, `attendance:read`, `attendance:write`, `leave:read`, `leave:request`, `leave:approve`, `leave:manage`, `payroll:read`, `payroll:manage`, `payroll:approve`, `payroll:self:read`, `recruitment:read`, `recruitment:manage`, `performance:read`, `performance:manage`, `documents:read`, `documents:manage`, `announcements:read`, `announcements:manage`, `reports:read`, `audit:read`, `team:manage`, `settings:manage`, `notifications:read`.

Platform roles (`src/lib/platform-roles.ts`): `SUPER_ADMIN`, `SUPPORT`, `FINANCE`.

---

## 3. Authentication endpoints

### `POST /auth/login`

Body: `{ email, password, workspace?, mode? }`. The resolved host wins: `admin` logs a platform user, a tenant host logs a workspace user, and the apex tries platform then tenant.

- Host-scoped failures return a generic `401 INVALID` to avoid account enumeration; the legacy body-slug path returns `401 TENANT_MISMATCH` ("does not belong to that workspace"), `SUSPENDED`, or `INVITED`.
- Apex login with no `workspace` returns `401 WORKSPACE_REQUIRED` — the server will not scan tenants to guess one.
- Maintenance mode blocks **tenant** logins only (`503 MAINTENANCE`); platform staff must be able to sign in and turn it off.
- Rate limited twice, per account and per IP+account, so rotating `X-Forwarded-For` does not bypass it.
- Sets `mhr_session`. A native client sending `x-workzen-client: mobile` also receives the token in the body, because it cannot use `httpOnly` cookies.

### `POST /auth/logout`

Deletes the current `AuthSession` and clears the cookie. Safe to call without a session.

### `GET /auth/session`

Returns the resolved session (user, tenant, role, permissions, plan modules) or `401 UNAUTHENTICATED`. Used on boot to restore the shell.

### `POST /auth/signup`

Public self-serve provisioning: `{ tenantName, slug, name, email, password, planId, seats? }`. Runs the provisioning transaction (see [MULTI_TENANCY.md](MULTI_TENANCY.md)) and auto-logs the owner in. Rejects reserved or taken slugs.

### `GET /auth/slugs/{slug}`

Availability check for the signup form: `{ slug, available, reason? }`. No side effects, no auth.

### `POST /auth/otp/send`

Body: `{ identifier, workspace? }`. `identifier` is an email or an Indian mobile number; the channel follows the type (SES email / End User Messaging SMS). Stores a hashed 6-digit code in `OtpCode` with a short TTL and returns `{ channel, destination, expiresInSeconds }`. In development with `OTP_DEMO_MODE=true` it also returns `simulatedOtp`. Missing workspace answers `400 WORKSPACE_REQUIRED`.

### `POST /auth/otp/verify`

Body: `{ identifier, code, workspace? }`. Constant-time comparison, attempt-capped, single-use on success. Creates the session exactly like password login.

### `POST /auth/forgot-password`

Body: `{ email, workspace?, mode? }`. Always answers success (no account enumeration). When the account exists, creates a single-use `PasswordResetToken` (hash stored) and emails the link.

### `POST /auth/reset-password`

Body: `{ token, password }`. Verifies the hashed token, enforces the password policy (`password-policy.ts`), updates the hash, marks the token used, and revokes every existing session for that user.

### `POST /auth/invite/accept`

Body: `{ token, password }`. Completes an invited account: sets the real password and clears the temporary one. Returns a session.

### `POST /auth/demo-request`

Public marketing lead capture (company, name, email, phone, size, message). Stored with a retention window enforced by `lead-retention.ts`; PII is purged by the maintenance sweep.

---

## 4. Tenant endpoints

All require a `TENANT` session. Permissions below are the ones passed to `requireTenant`.

### 4.1 Dashboard, shell and self-service

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET | `/tenant/dashboard` | `dashboard:view` | Headcount, attendance trend, leave queue, payroll status, announcements |
| GET | `/tenant/ess` | session only | Aggregated employee self-service payload (own profile, balances, payslips) |
| GET | `/tenant/org-chart` | `org:read` | Reporting hierarchy |
| GET | `/tenant/notifications` | session only | Paged inbox |
| PATCH | `/tenant/notifications` | session only | Mark read / mark all read |
| GET | `/tenant/audit-logs` | `audit:read` | Tenant audit trail (module `reports`) |

### 4.2 Employees

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET | `/tenant/employees` | `employees:read` | Paged, searchable, department/status filters; employee-scoped roles see only their scope |
| POST | `/tenant/employees` | `employees:write` | Creates the employee and, when an email is supplied, an invited `TenantUser` |
| GET | `/tenant/employees/{id}` | `employees:read` | Full profile, salary structure, documents, balances |
| PATCH | `/tenant/employees/{id}` | `employees:write` | Partial update |
| DELETE | `/tenant/employees/{id}` | `employees:delete` | Refused while unpaid payroll references the employee |
| GET | `/tenant/employees/options` | `employees:read` | Lightweight id/label list for pickers |
| GET | `/tenant/employees/export` | `employees:read` | CSV |
| POST | `/tenant/employees/import` | `employees:write` | CSV upload with per-row validation report |

### 4.3 Organisation

| Method | Path | Permission |
|---|---|---|
| GET, POST | `/tenant/departments` | `org:read` / `org:manage` |
| PATCH, DELETE | `/tenant/departments/{id}` | `org:manage` |
| GET, POST | `/tenant/designations` | `org:read` / `org:manage` |
| PATCH, DELETE | `/tenant/designations/{id}` | `org:manage` |
| GET, POST | `/tenant/shifts` | `org:read` / `org:manage` |
| PATCH, DELETE | `/tenant/shifts/{id}` | `org:manage` |
| GET | `/tenant/team` | `team:manage` | Reporting-line assignments |
| POST, PATCH, PUT | `/tenant/team` | `team:manage` | Assign / reassign / bulk update managers |

### 4.4 Attendance

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET | `/tenant/attendance` | `attendance:read` | Daily records with date-range and employee filters |
| POST | `/tenant/attendance` | `attendance:write` | Manual entry (HR) |
| PATCH | `/tenant/attendance/{id}` | `attendance:write` | Correct a record |
| POST | `/tenant/attendance/check-in` | `attendance:read` | Punch in/out for the signed-in employee. Accepts GPS coordinates and an optional base64 selfie when the workspace requires one |
| GET | `/tenant/attendance/selfie` | `attendance:read` | Streams a stored punch selfie to an authorised viewer |
| GET | `/tenant/attendance/export` | `attendance:read` | CSV |
| GET, POST | `/tenant/attendance/corrections` | `attendance:read` | Request/list an attendance correction |
| PATCH | `/tenant/attendance/corrections/{id}` | `attendance:write` | Approve or reject with a decision note |

### 4.5 Leave

| Method | Path | Permission |
|---|---|---|
| GET, POST | `/tenant/leave-types` | `leave:read` / `leave:manage` |
| PATCH, DELETE | `/tenant/leave-types/{id}` | `leave:manage` |
| GET | `/tenant/leave-requests` | `leave:read` |
| POST | `/tenant/leave-requests` | `leave:request` |
| PATCH | `/tenant/leave-requests/{id}` | `leave:read` + approver role | Approve/reject/cancel |
| GET | `/tenant/leave-balances` | `leave:read` |
| POST | `/tenant/leave-balances/adjust` | `leave:manage` | Manual adjustment with reason |
| POST | `/tenant/leave-balances/carry-forward` | `leave:manage` | Year-end carry-forward per policy |
| GET, POST | `/tenant/holidays` | `org:read` / `leave:manage` |
| PATCH, DELETE | `/tenant/holidays/{id}` | `leave:manage` |

### 4.6 Payroll

Module `payroll`. `payroll:self:read` is the ESS lane and is available to every role.

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET, POST | `/tenant/payroll/structures` | `payroll:read` / `payroll:manage` | Salary structures, versioned by effective date |
| GET, POST | `/tenant/payroll/rules` | `payroll:read` / `payroll:manage` | Statutory rule versions; a new FY is a new row, never an edit |
| GET, POST | `/tenant/payroll/runs` | `payroll:read` / `payroll:manage` | `POST` creates a DRAFT run and enqueues the job (202). `202` also returned when the queue is disabled and processing is synchronous |
| GET | `/tenant/payroll/runs/{id}` | `payroll:read` | Run summary plus payslip list |
| PATCH | `/tenant/payroll/runs/{id}` | `payroll:read` | `action: approve` (OWNER/HR_ADMIN), `pay`, `cancel` |
| GET | `/tenant/payroll/runs/{id}/export` | `payroll:read` | Run-level CSV |
| GET | `/tenant/payroll/runs/{id}/payslips/{pid}` | `payroll:read` | Single payslip |
| GET | `/tenant/payroll/runs/{id}/payslips/export` | `payroll:read` | Zip of PDFs |
| POST | `/tenant/payroll/runs/{id}/payslips/email` | `payroll:manage` | Bulk email |
| GET | `/tenant/payroll/payslips/{id}` | `payroll:self:read` | ESS view — restricted to the caller's own payslip |
| GET | `/tenant/payroll/payslips/{id}/pdf` | `payroll:self:read` | PDF stream |
| POST | `/tenant/payroll/payslips/{id}/email` | `payroll:self:read` | Email the caller's own payslip |

Run transitions are `DRAFT → APPROVED → PAID`, with `CANCELLED` reachable from `DRAFT`/`APPROVED`. Approve and pay require `OWNER` or `HR_ADMIN`. A `PAID` run is frozen.

### 4.7 Recruitment

Module `recruitment`.

| Method | Path | Permission |
|---|---|---|
| GET, POST | `/tenant/recruitment/jobs` | `recruitment:read` / `recruitment:manage` |
| PATCH, DELETE | `/tenant/recruitment/jobs/{id}` | `recruitment:manage` |
| GET, POST | `/tenant/recruitment/candidates` | `recruitment:read` / `recruitment:manage` |
| PATCH, DELETE | `/tenant/recruitment/candidates/{id}` | `recruitment:manage` |
| GET, POST | `/tenant/recruitment/applications` | `recruitment:read` / `recruitment:manage` |
| PATCH | `/tenant/recruitment/applications/{id}` | `recruitment:manage` | Stage movement |
| GET, POST | `/tenant/recruitment/interviews` | `recruitment:read` / `recruitment:manage` |
| PATCH | `/tenant/recruitment/interviews/{id}` | `recruitment:manage` | Reschedule, outcome |

### 4.8 Performance

Module `performance`.

| Method | Path | Permission |
|---|---|---|
| GET, POST | `/tenant/performance/goals` | `performance:read` / `performance:manage` |
| PATCH, DELETE | `/tenant/performance/goals/{id}` | `performance:manage` |
| GET, POST | `/tenant/performance/reviews` | `performance:read` / `performance:manage` |
| PATCH | `/tenant/performance/reviews/{id}` | `performance:read` | Submit/acknowledge a review |

### 4.9 Documents and announcements

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET, POST | `/tenant/documents` | `documents:read` / `documents:manage` | Upload goes to S3 (or the local fallback) with metadata in `DocumentFile` |
| GET | `/tenant/documents/{id}` | `documents:read` | Authenticated stream; enforce owner checks |
| PATCH, DELETE | `/tenant/documents/{id}` | `documents:manage` | |
| GET, POST | `/tenant/announcements` | `announcements:read` / `announcements:manage` | |
| PATCH, DELETE | `/tenant/announcements/{id}` | `announcements:manage` | |

### 4.10 Reports

Module `reports`.

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET | `/tenant/reports` | `reports:read` | Headcount, attrition, leave, attendance, payroll cost |
| GET | `/tenant/reports/export` | `reports:read` | CSV per report |

### 4.11 Settings, team and billing

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET, PATCH | `/tenant/settings` | `settings:manage` | Workspace profile, branding, work hours, fiscal year, payroll toggles |
| GET | `/tenant/subscription` | `settings:manage` | Current plan, seats, renewal, module list |
| PATCH | `/tenant/subscription` | `settings:manage` | Change plan/cycle; a paid change returns an order to complete |
| GET, POST, PATCH, PUT | `/tenant/team` | `team:manage` | Workspace users, roles, invites |
| POST | `/tenant/payments/order` | `settings:manage` | Creates a `PaymentOrder` (amount + GST from the server, never the client) |
| POST | `/tenant/payments/verify` | `settings:manage` | Verifies the Razorpay signature and settles the order |
| GET | `/tenant/payments/{id}/invoice` | `settings:manage` | GST invoice PDF |

---

## 5. Platform endpoints

All require a `PLATFORM` session. Roles in brackets are the allowed set.

| Method | Path | Roles | Notes |
|---|---|---|---|
| GET | `/platform/health` | any | DB status/latency, uptime, session counts, 24h events, queue and mail state. **Public liveness** is served from this path by the container healthcheck |
| GET | `/platform/overview` | any | MRR, tenant counts, churn, recent activity |
| GET | `/platform/tenants` | any | Paged tenant list with plan and status |
| POST | `/platform/tenants` | SUPER_ADMIN | Provision a tenant (same transaction as signup) |
| GET | `/platform/tenants/{id}` | any | Full tenant detail |
| PATCH | `/platform/tenants/{id}` | SUPER_ADMIN | Rename, branding, status |
| DELETE | `/platform/tenants/{id}` | SUPER_ADMIN | Soft delete (`DELETED`) |
| POST | `/platform/tenants/{id}/actions` | SUPER_ADMIN | `suspend`, `reactivate`, `impersonate-issue`, `reset-owner-password`, `extend-trial` |
| GET, POST | `/platform/plans` | `GET` any / `POST` SUPER_ADMIN | Plan catalogue |
| PATCH, DELETE | `/platform/plans/{id}` | SUPER_ADMIN | Repricing and retirement |
| GET, POST | `/platform/subscriptions` | `GET` any / `POST` SUPER_ADMIN, FINANCE | |
| PATCH | `/platform/subscriptions/{id}` | SUPER_ADMIN, FINANCE | Change plan, cycle, seats, or cancel |
| GET, POST | `/platform/payments` | `GET` any / `POST` SUPER_ADMIN, FINANCE | List, or record an assisted payment with a derived GST breakup |
| POST | `/platform/payments/order` | SUPER_ADMIN, FINANCE | Create an order on a tenant's behalf |
| POST | `/platform/payments/webhook` | none (signature) | Razorpay webhook; verified with `RAZORPAY_WEBHOOK_SECRET` |
| GET, PUT | `/platform/settings` | `GET` any / `PUT` SUPER_ADMIN | Global settings (platform branding, defaults, feature switches) |
| GET, POST, PATCH | `/platform/users` | SUPER_ADMIN | Platform staff accounts |
| GET | `/platform/audit-logs` | any | Platform audit trail |
| POST | `/platform/cron/maintenance` | `x-cron-secret` | Subscription sweep + lead PII retention. Idempotent; POST only |

---

## 6. Error codes

The full catalogue, as emitted by `new ApiError(...)` / `fail(...)` in the codebase. Grep for the code string to find the throw site.

### 400 `BAD_REQUEST`

| Code | Meaning |
|---|---|
| `BAD_REQUEST` | Malformed body or missing required field outside Zod |
| `VALIDATION` (422) | Zod failure; `details` names the fields |
| `INVITE_INVALID` | Invite token unknown, used, or expired |
| `OTP_INVALID` | Wrong or expired OTP code |
| `INVALID_SIGNATURE` | Razorpay signature check failed |
| `ORDER_NOT_FOUND` | Payment order missing or expired |
| `AMOUNT_MISMATCH` | Settled amount does not match the order |

### 401 `UNAUTHENTICATED`

| Code | Meaning |
|---|---|
| `UNAUTHENTICATED` | No, expired, or invalid session |
| `ACCOUNT_UNAVAILABLE` | Account exists but is suspended, invited, or locked |
| `CREDENTIAL_CONFLICT` | Valid credentials for the wrong identity plane |
| `BEARER_NOT_ALLOWED` | `Authorization: Bearer` sent; sessions are cookie-only |
| `AUTH_BACKEND_UNAVAILABLE` (503) | Auth database unreachable — retry, do **not** log the user out |

### 403 `FORBIDDEN`

| Code | Meaning |
|---|---|
| `FORBIDDEN` / `NO_PERMISSION` | Authenticated but the role lacks the permission |
| `CSRF` | `Origin`/`Referer` mismatch on a mutation |
| `HOST_MISMATCH` | Platform or workspace API called from the wrong host |
| `TENANT_MISMATCH` | Session tenant does not match the workspace slug/id supplied |
| `ORDER_TENANT_MISMATCH` | Payment order belongs to another workspace |
| `WORKSPACE_INACTIVE` | Tenant is suspended or deleted |
| `SELF_APPROVAL_FORBIDDEN` | Approving your own request |

### 404

`NO_PAYSLIPS`, `NO_SELFIE`, `NO_EMPLOYEE_PROFILE` — the resource genuinely does not exist or is not in the caller's scope (out-of-tenant ids are a 404, never a 403 that confirms existence).

### 409 `CONFLICT` — state and uniqueness

| Code | Meaning |
|---|---|
| `SLUG_TAKEN` | Provisioning slug collision (also from a raced `P2002`) |
| `DUPLICATE_RUN` | A payroll run already exists for that period |
| `DUPLICATE_STRUCTURE` | Overlapping salary structure for the same effective date |
| `RUN_CANCELLED` / `RUN_NOT_PAID` / `RUN_INCONSISTENT` | Illegal payroll transition or mismatched totals |
| `PAYSLIP_NOT_PUBLISHED` | Payslip exists but is not released to the employee |
| `ALREADY_CANCELLED` | Cancelling an already-cancelled entity |
| `CORRECTION_PENDING` | An attendance correction is already open for that day |
| `HOLIDAY_PUNCH_BLOCKED` | Punch attempted on a holiday |
| `INSUFFICIENT_LEAVE_BALANCE` | Request exceeds the available balance |
| `SEAT_LIMIT` | Employee count exceeds the plan ceiling |
| `NO_SUBSCRIPTION` / `SUBSCRIPTION_ENDED` / `PLAN_GONE` | Billing state blocks the action |
| `ORDER_ALREADY_SETTLED` / `PAYMENT_NOT_CAPTURED` / `PAYMENT_REFERENCE_CONFLICT` | Payment settlement conflicts |
| `MANUAL_SETTLEMENT_ONLY` | This order cannot be settled online |
| `RULES_MISSING` | Payroll run with no statutory rule set effective for the period |
| `CORRUPT_PRIOR_PAYSLIP` | A prior PAID payslip has an unreadable `taxBreakup`, so YTD TDS/PT would be wrong |

### 402 / 422 / 429 / 503

| Code | Status | Meaning |
|---|---|---|
| `PLAN_MODULE_REQUIRED` | 402 | The permission requires a module the tenant has not bought; the message names the cheapest upgrade |
| `MODULE_DISABLED` | 503 | A platform feature flag has killed the module |
| `VALIDATION` | 422 | Zod failure with `details` |
| `INVALID_SLUG` / `INVALID_PLAN` | 422 | Provisioning input rejected |
| `FUTURE_PERIOD` | 422 | Payroll period in the future |
| `INVALID_EXPORT_TYPE` | 422 | Unknown report/export type |
| `SELFIE_REQUIRED` / `INVALID_SELFIE` / `NO_SELFIE` | 422 / 422 / 404 | Punch selfie policy |
| `LOCATION_REQUIRED` | 422 | Geofenced punch without coordinates |
| `NO_EMPLOYEE_EMAIL` / `NO_EMPLOYEE_PROFILE` | 422 | Email or employee record missing for the action |
| `AMOUNT_GST_MISMATCH` | 422 | Base + GST does not equal the settled amount |
| `RATE_LIMITED` | 429 | Limiter rejected the request |
| `OTP_MAX_ATTEMPTS` | 429 | Too many wrong codes; request a new one |
| `OTP_DELIVERY_FAILED` | 503 | SES / End User Messaging delivery failed |
| `INTERNAL` | 500 | Unhandled — logged server-side with an `[api]` prefix, never returned with a stack |

---

## 7. Module gating

`PERM_MODULE` in `src/lib/plans.ts` binds a permission to a billable module, so `requireTenant` enforces the plan as well as the role:

| Permission | Module | Plans that include it |
|---|---|---|
| `payroll:read`, `payroll:manage`, `payroll:approve` | `payroll` | Professional, Business |
| `recruitment:read`, `recruitment:manage` | `recruitment` | Business |
| `performance:read`, `performance:manage` | `performance` | Business |
| `reports:read`, `audit:read` | `reports` | Professional, Business |

A permission **absent** from this map has no billing gate. That is the dangerous default: every new gated permission must be added, and `tests/plans.test.ts` locks the key list.
