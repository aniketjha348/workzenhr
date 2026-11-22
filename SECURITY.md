# Meridian HR — Security

## 1. Trust Boundaries and Threat Model

| Boundary | Threat | Primary control |
|---|---|---|
| Anonymous internet -> app | Credential stuffing, enumeration, brute force | Rate limiting, uniform error messages, scrypt hashing |
| Client -> API | Forged tenant context, IDOR, privilege escalation | Server-side tenant resolution, scoped queries, RBAC at API layer |
| Tenant A -> Tenant B | Cross-tenant data access | tenantId scoping + assertTenantMatch + composite uniques + (production) RLS |
| Browser -> session | Cookie theft, CSRF, session fixation | httpOnly + SameSite=Lax cookie, server-side token store, logout/suspension invalidation |
| Insiders (platform staff) | Unauthorized tenant actions | Role gates (SUPER_ADMIN/FINANCE), platform audit log |
| Payroll insiders | Unauthorized payroll changes/publishing | Separation of duties (process vs approve/pay), taxBreakup audit trail |
| Document consumers | Unauthorized file access | accessLevel matrix enforced on every download |

## 2. Core Controls (as implemented)

### 2.1 Server-side tenant resolution
- `requireTenant()` builds the request context exclusively from the
  authenticated `TenantUser` row (`AuthSession` -> `tenantUserId` -> tenant).
- No endpoint trusts a client-supplied tenantId. Every Prisma query embeds
  `tenantId: ctx.tenant.id`; id lookups use tenant-scoped `findFirst`, so a
  foreign id returns 404 rather than leaking existence.
- `assertTenantMatch(ctx, slugOrId)` rejects any client-provided slug/id that
  differs from the session tenant (403 `TENANT_MISMATCH`) — anti-spoofing for
  login (`workspace` field) and any tenant-identifying request data.

### 2.2 RBAC enforcement at the API layer
- `src/lib/rbac.ts` defines 8 tenant roles x granular permissions; handlers call
  `requireTenant(req, perm)` before any logic runs. The UI hides unavailable
  actions but is never the enforcement point.
- Platform endpoints gate on platform roles; sensitive ones require SUPER_ADMIN
  (tenants create/actions, plans, users, settings) or SUPER_ADMIN/FINANCE
  (subscriptions, payments).
- Workflow-specific checks layer on top: payroll approve/pay restricted to
  OWNER/HR_ADMIN; leave approve restricted to approver roles; employees may only
  cancel their own pending requests; platform-user guards prevent self-suspension
  and removal of the last active SUPER_ADMIN (tenant side: last active OWNER).

### 2.3 Authentication hardening
- **scrypt password hashing** (`src/lib/server/passwords.ts`): N=16384, r=8, p=1,
  64-byte key, per-password random 16-byte salt, stored as
  `scrypt$N$r$p$salt$hash`; verification uses `timingSafeEqual`. No plaintext or
  reversible storage anywhere.
- **Session model**: 32-byte random tokens persisted in `AuthSession` with kind
  (PLATFORM/TENANT), TTL 7 days, IP + user-agent recorded; the browser holds only
  an httpOnly, SameSite=Lax cookie. Tokens are single-purpose (surface-bound).
- **Session TTL + invalidation**: expired sessions are deleted on use; suspension
  (platform user, tenant user, tenant) and password resets delete all matching
  sessions immediately; invited/reset users hold a temp password that is cleared
  on first login (forced change flow).
- **Brute-force rate limiting**: login attempts capped at 10 per IP+email per
  5 minutes (429 `RATE_LIMITED`), counter reset on success. Uniform "Invalid
  email or password." message prevents user enumeration; suspended accounts get
  a distinct message without confirming existence of other accounts.
- **Login audit**: every successful platform/tenant login writes an audit row
  (`platform.login` / `auth.login`).

### 2.4 Audit logging
- `PlatformAuditLog`: tenant create/suspend/activate/restore/admin-reset, plan
  changes, subscription actions, payment recording, platform user changes,
  settings updates, logins.
- `TenantAuditLog`: employee lifecycle, attendance marking/corrections, leave
  decisions, payroll process/approve/pay/cancel, user invites/updates/password
  changes, document changes, settings, provisioning marker.
- Rows capture actorEmail, actorRole, action, entityType/entityId, meta JSON —
  sufficient to reconstruct who did what to which record.

### 2.5 Payroll separation of duties
- PAYROLL_ADMIN (and only `payroll:manage` holders) create rules/structures and
  process runs (DRAFT).
- Approve and pay actions require OWNER or HR_ADMIN (explicit in-handler check
  in addition to RBAC); the UI also gates these buttons.
- State machine prevents skips: DRAFT -> APPROVED -> PAID; paid runs cannot be
  cancelled; every transition stamps actor + timestamp and notifies the other
  role group (in-app), keeping both sides informed.

### 2.6 Document access matrix

| Role | ADMIN_ONLY | HR | MANAGER | SELF |
|---|---|---|---|---|
| OWNER, HR_ADMIN | yes | yes | yes | yes |
| HR_MANAGER, PAYROLL_ADMIN | no | yes | yes | yes |
| DEPT_MANAGER, TEAM_LEAD | no | no | yes | yes |
| EMPLOYEE, RECRUITER | no | no | no | own employeeId only |

Downloads stream from `db/storage/<tenantId>/` after the tenant-scope + matrix
check; missing records and missing files return 404 (no existence oracle for
unauthorized callers); `Content-Disposition` filenames have quotes stripped.

### 2.7 Input validation and CSV handling
- zod schemas validate every write body (types, lengths, enums, email format,
  date format); invalid JSON -> 400, schema failure -> 422 with a message.
- CSV import: 2 MB size cap (413), header normalization, required-column check,
  per-row email regex + duplicate detection + date format validation, row-level
  error report returned to the caller; all writes go through parameterized
  Prisma calls (no string interpolation into SQL anywhere).
- CSV export quotes fields containing commas/quotes/newlines (RFC-4180 style);
  formula-injection hardening (prefixing `=`/`+`/`-`/`@` cells on export) is a
  documented production hardening item.
- Uploaded document names are stored as metadata; downloads force
  `Content-Disposition: attachment`, so inline HTML/SVG execution is avoided.

## 3. Security Test Checklist (expected results)

| # | Test | Expected result |
|---|---|---|
| 1 | Tenant A session requests `/api/v1/tenant/employees/[tenant B employee id]` | 404 — lookup is tenant-scoped |
| 2 | Tenant A session calls any tenant endpoint with tenant B slug in query/header | 403 TENANT_MISMATCH via assertTenantMatch (or silently ignored where no identifier is honored) |
| 3 | Tenant A login with `workspace: "tenant-b"` | 401 TENANT_MISMATCH — "This account does not belong to that workspace." |
| 4 | EMPLOYEE calls `POST /api/v1/tenant/employees` | 403 NO_PERMISSION (employees:write not in matrix) |
| 5 | PAYROLL_ADMIN calls `PATCH /payroll/runs/[id] {action:"approve"}` | 403 — approve is OWNER/HR_ADMIN only |
| 6 | EMPLOYEE GET `/leave-requests?employeeId=<other>` | Only own requests returned (server-forced scope) |
| 7 | EMPLOYEE downloads ADMIN_ONLY document | 403 NO_PERMISSION (access matrix) |
| 8 | Tenant session calls `/api/v1/platform/overview` | 403 "Platform administration access required" |
| 9 | Platform session calls `/api/v1/tenant/dashboard` | 403 "Tenant workspace access required" |
| 10 | Session cookie of suspended tenant user | 401 — getAuth resolves suspended users/tenants to unauthenticated; sessions deleted on suspension |
| 11 | 11th failed login within 5 minutes from same IP+email | 429 RATE_LIMITED |
| 12 | Password hash exposure in any API response | Never returned (passwordHash/tempPassword excluded from user payloads; team endpoint exposes only hasTempPassword flag and admin-issued temp explicitly) |
| 13 | Signup with reserved slug (`www`, `admin`, `api`, ...) or double hyphens | 422 INVALID_SLUG |
| 14 | Concurrent signup with the same slug | One succeeds, other 409 SLUG_TAKEN (unique index + in-transaction check) |
| 15 | IDOR on payslip of another employee within tenant | Payslip endpoints require payroll:read; employees see payslips only via self-scoped `ess` |
| 16 | Host-header/subdomain spoofing to change tenant | No effect — tenant context comes from the session record only; hash/host data is cosmetic |
| 17 | Malformed JSON / wrong types on any write | 400 / 422 VALIDATION, no partial writes |
| 18 | CSV import with duplicate tenant emails or bad dates | Rows rejected with row-level errors; valid rows still imported atomically via createMany |
| 19 | Session token reuse after logout | 401 — logout deletes the AuthSession row |
| 20 | Non-owner invitee promoted to OWNER via PATCH /team | Allowed only to existing team:manage holders; last-owner suspension/downgrade blocked (409) |

## 4. Known Sandbox Limitations

- **Cookie `secure` flag off**: the preview serves plain HTTP, so
  `mhr_session` is sent without the Secure attribute; production sets
  `secure: true` behind HTTPS (commented in the login handler).
- **Email simulated**: invites, admin resets, and notifications exist only
  in-app/API responses; temporary passwords are returned to admins for manual
  secure delivery. Real SMTP replaces this in production.
- **No CSRF tokens**: rationale — cookies are SameSite=Lax (cross-site POSTs do
  not carry the session), all state-changing endpoints are JSON-only
  (`Content-Type: application/json`; form posts fail body parsing), and there
  are no cross-site readable endpoints. Production keeps these properties; a
  double-submit token is the documented upgrade path if requirements change.
- **Rate limiting is in-process**: resets on restart and does not span replicas;
  production uses Redis.
- **No MFA**, no password-strength scoring beyond minimum length, no password
  history — all planned (IMPLEMENTATION_ROADMAP.md).
- **Local filesystem document storage** in `db/storage/`: fine for demo, no
  antivirus scan or signed-URL access; production moves to S3 with private
  buckets.
- **SQLite**: single-writer database without row-level security; PostgreSQL +
  RLS policies are the production isolation hardening (DATABASE_DESIGN.md).

## 5. Reporting and Response (process)

- Security issues found in review should be logged with the audit trail as
  context (actor, action, entity, meta) and fixed via the roadmap checklist.
- Payroll correctness issues route to the compliance sign-off gate before any
  production go-live; the taxBreakup field exists specifically to make every
  computed statutory amount auditable.
