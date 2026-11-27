# WorkZenHR — Security

## 1. Trust boundaries

| Boundary | Threat | Primary control |
|---|---|---|
| Anonymous internet → app | Credential stuffing, enumeration, brute force | Redis rate limits, uniform error messages, scrypt hashing |
| Client → API | Forged tenant context, IDOR, privilege escalation | Session-derived tenant, scoped queries, RBAC + plan gating at the API |
| Tenant A → Tenant B | Cross-tenant read/write | `tenantId` scoping, composite uniques, app-layer guard, RLS |
| Browser → session | Cookie theft, CSRF, fixation | `httpOnly` + `SameSite=Lax` + `Secure`, DB-backed tokens, same-origin check |
| Tenant subdomain → tenant subdomain | Same-site scripts writing across tenants | `Origin`/`Referer` enforcement on every mutation |
| Platform staff | Unauthorised tenant actions | Role gates, host binding, platform audit log |
| Payroll insiders | Unauthorised payroll changes or publishing | Separation of duties, `taxBreakup` audit trail |
| Document consumers | Unauthorised file access | `accessLevel` matrix + authenticated streaming |
| Webhook callers | Forged payment notifications | HMAC signature verification |

---

## 2. Authentication

### 2.1 Password storage

`src/lib/server/passwords.ts` — scrypt, Node built-in, no dependency: `N=16384, r=8, p=1`, 64-byte key, 16-byte random salt per password, stored as `scrypt$N$r$p$salt$hash`, verified with `timingSafeEqual`. No plaintext or reversible storage anywhere.

One policy for every password-setting path (`src/lib/password-policy.ts`, used by signup, reset, invite accept and change-password): 8–128 characters, must contain a letter and a digit. Sharing the schema is the point — a weaker rule on one path is a bypass.

### 2.2 Sessions

- 32 random bytes, hex, persisted in `AuthSession` with `kind` (`PLATFORM` | `TENANT`), IP and user agent. The browser holds only `mhr_session`: `httpOnly`, `SameSite=Lax`, `Secure` by default in production, `Domain` scoped to the root domain for subdomains.
- TTL `AUTH_SESSION_TTL_DAYS` (default 7). Expired rows are deleted on read.
- A session is surface-bound: a platform token cannot reach tenant endpoints and vice versa.
- Invalidation is immediate and broad: suspension, admin password reset, and account status changes delete every matching `AuthSession` row.
- Browsers use the cookie; native clients use `Authorization: Bearer`. A bearer token accompanied by an `Origin` header is refused (`401 BEARER_NOT_ALLOWED`) so an XSS cannot mint a token and then sidestep the origin check, and a cookie that disagrees with the bearer is refused (`401 CREDENTIAL_CONFLICT`) rather than silently preferring one.

### 2.3 OTP

`src/lib/server/otp/` — 6-digit code from `randomInt`, stored **hashed** in `OtpCode` with a 5-minute TTL. Verification is constant-time (`safeEqualHex`) and consumption is atomic: `deleteMany({ where: { key, codeHash, expiresAt: { gt: now }, attempts: { lt: 5 } } })`, so two concurrent verifications cannot both succeed. Five wrong attempts lock and delete the key (`429 OTP_MAX_ATTEMPTS`). The send endpoint always answers generically so it cannot be used to enumerate accounts. Delivery: AWS SES for email, AWS End User Messaging for SMS; `OTP_DEMO_MODE` returns the code instead and is rejected in production.

### 2.4 Password reset and invites

Reset tokens are random, stored **hashed** (`PasswordResetToken.tokenHash`), single-use, expiring, and scoped to the correct identity plane. Forgot-password always responds success. A successful reset revokes all existing sessions for that user. Invited users hold a temporary password plus a hashed invite token; both are cleared on acceptance.

### 2.5 Brute force

`src/lib/server/rate-limit.ts` is a distributed fixed-window counter (`INCR` + `EXPIRE` in a single Lua `eval`). Login is limited **twice** — per account and per IP+account — so rotating `X-Forwarded-For` does not bypass the account limit. Counters reset on success.

**Fails closed.** In production, an unavailable Redis returns `success: false` (deny) rather than granting access. The in-memory bucket exists only in development and warns once that it is per-process.

### 2.6 Client IP

`clientIp()` trusts `X-Forwarded-For` only for `TRUSTED_PROXY_HOPS` hops counted from the right, and `X-Real-IP` only when a proxy is trusted. An untrusted `X-Real-IP` previously let any client pick its own rate-limit bucket. With no trusted header in production the limiter buckets everyone together and logs a warning — degraded, never bypassed.

---

## 3. Authorisation

### 3.1 Server-side tenant resolution

`requireTenant()` builds context exclusively from the authenticated `TenantUser` row (`AuthSession` → `tenantUserId` → tenant). No endpoint accepts a client-supplied tenant. Every query embeds `tenantId: ctx.tenant.id`; id lookups use scoped `findFirst`, so a foreign id is a 404 instead of a 403 that confirms existence. `assertTenantMatch()` rejects a client slug/id that disagrees with the session (403 `TENANT_MISMATCH`).

### 3.2 RBAC + plan gating

`requireTenant(req, permission)` runs before any handler logic. The UI hides what a role cannot do, but the API is the enforcement point. Platform endpoints gate on `SUPER_ADMIN` / `SUPPORT` / `FINANCE`, plus host binding: platform APIs answer 403 `HOST_MISMATCH` off the admin host, tenant APIs off a workspace host.

Workflow checks layer on top: payroll approve/pay is OWNER/HR_ADMIN only, leave approval requires an approver role, employees may only touch their own requests, self-approval is blocked, and the last active OWNER (or last active `SUPER_ADMIN`) cannot be removed or demoted.

Plan gating is part of authorisation: `PERM_MODULE` binds a permission to a billable module, so a permission the tenant has not bought yields `402 PLAN_MODULE_REQUIRED`. A permission missing from that map fails **open** — the documented footgun, with a test locking the key list.

### 3.3 Row-level security

Beyond the app layer, PostgreSQL enforces tenant isolation. The tenant plane connects as `workzen_app` (non-owner, `NOBYPASSRLS`); every policy compares the row's `tenant_id` to `current_setting('app.tenant_id', true)`, which fails closed to zero rows. The platform plane uses `workzen_platform` (`BYPASSRLS`) for pre-auth and cross-tenant work. Terraform and `db.ts` both refuse a configuration where the two URLs are identical. See [POSTGRES_RLS.md](POSTGRES_RLS.md).

---

## 4. Request integrity

### 4.1 CSRF / same-origin

`assertSameOrigin()` runs inside `route()` for every mutating method. When `Origin` or `Referer` is present it must match the request host (403 `CSRF`). This matters more than usual here: `SameSite=Lax` does **not** stop a script on `tenant-a.workzenhr.in` from issuing credentialed writes to `tenant-b.workzenhr.in`, because those are same-site. Requests with neither header (mobile app, CLI, server-to-server) pass through and are protected by the `httpOnly` + `SameSite=Lax` cookie alone.

The explicit contract in the code: never relax `SameSite` to `none` without adding a token scheme.

### 4.2 Security headers

`next.config.ts` sets a CSP for every route: `default-src 'self'`, `object-src 'none'`, `base-uri 'self'`, `form-action 'self'`, `frame-ancestors 'self'`, `frame-src` limited to Razorpay checkout, plus `X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy: camera=(self), microphone=(), geolocation=(self)`, `X-XSS-Protection: 0` and (production only) HSTS with `includeSubDomains; preload`. `poweredByHeader` is off.

`script-src` still allows `'unsafe-inline'` and `https:`; a nonce-based policy is the next tightening step and is the main reason the header is `'self'`-first rather than strict.

### 4.3 Input validation

- Zod validates every write body; failures are `422 VALIDATION` with the first issue message. Unparseable JSON is `400`.
- All database access is parameterised Prisma. No SQL is built by string interpolation.
- CSV import has a 2 MB cap (`413`), header normalisation, required-column checks, per-row email/date/duplicate validation, and a row-level error report.
- CSV export quotes per RFC 4180. Formula-injection prefixes (`=`, `+`, `-`, `@`) are a known hardening gap.
- Uploaded filenames are metadata only; downloads force `Content-Disposition: attachment`, so an uploaded HTML/SVG cannot execute inline.

---

## 5. Data protection

### 5.1 Document storage

`src/lib/server/storage.ts` writes to **S3** (private bucket, no public access, SSE enabled) in production; the local directory is allowed only with `ALLOW_LOCAL_DOCUMENT_STORAGE=true`, which `instrumentation.ts` requires `S3_BUCKET_NAME` to replace otherwise. Local keys are path-resolved and rejected if they escape the storage root.

Downloads are authenticated and streamed by the app — never public or presigned URLs — after the tenant scope check and the `accessLevel` matrix:

| Role | ADMIN_ONLY | HR | MANAGER | SELF |
|---|---|---|---|---|
| OWNER, HR_ADMIN | yes | yes | yes | yes |
| HR_MANAGER, PAYROLL_ADMIN | no | yes | yes | yes |
| DEPT_MANAGER, TEAM_LEAD | no | no | yes | yes |
| EMPLOYEE, RECRUITER | no | no | no | own record only |

Missing records and missing objects both return 404 — no existence oracle.

### 5.2 Payments

Razorpay order creation and verification happen server-side. `/tenant/payments/verify` recomputes the HMAC with `RAZORPAY_KEY_SECRET`; `/platform/payments/webhook` verifies `RAZORPAY_WEBHOOK_SECRET`. Both are idempotent on `PaymentOrder.orderId` and reject already-settled orders (`409 ORDER_ALREADY_SETTLED`). Client-supplied amounts are ignored: the order amount is recomputed from plan × seats plus GST, and a mismatch is `AMOUNT_MISMATCH` / `AMOUNT_GST_MISMATCH`. `RAZORPAY_MOCK=true` is refused in production.

### 5.3 Secrets and boot validation

`src/instrumentation.ts` runs once per production server start and **throws** rather than serving a misconfigured process. Required: `DATABASE_URL`, `PLATFORM_DATABASE_URL`, `SESSION_SECRET`, `REDIS_URL`, plus `S3_BUCKET_NAME` (or an explicit local-storage opt-in), `RAZORPAY_KEY_ID`/`_KEY_SECRET`/`_WEBHOOK_SECRET` when mock is off, and `OTP_AWS_SES_REGION` (or `AWS_REGION`) when demo mode is off. It also refuses `RAZORPAY_MOCK=true`, `OTP_DEMO_MODE=true` and `ALLOW_VIRTUAL_HOST_HEADER=true`. Builds are skipped by design.

Secrets are environment-injected. AWS deployments read them from Secrets Manager through the ECS task definition; nothing secret is committed.

### 5.4 Audit logging

- `PlatformAuditLog` — tenant create/suspend/activate/restore/admin-reset, plan changes, subscription actions, payment recording, platform user changes, settings updates, logins.
- `TenantAuditLog` — employee lifecycle, attendance marking/corrections, leave decisions, payroll process/approve/pay/cancel, user invites/updates/password changes, documents, settings, provisioning.

Rows capture `actorEmail`, `actorRole`, `action`, `entityType`/`entityId` and a `meta` JSON blob — enough to reconstruct who did what to which record.

### 5.5 Payroll separation of duties

`payroll:manage` holders create rules and structures and process runs into `DRAFT`. Approve and pay require `OWNER` or `HR_ADMIN`, checked in the handler as well as in RBAC. The state machine cannot be skipped (`DRAFT → APPROVED → PAID`, cancel only before payment), every transition stamps actor and timestamp, and the other role group is notified in-app.

Every payslip keeps a `taxBreakup` recording each rate, ceiling, applicability decision and rule version used, so any statutory amount can be re-derived years later.

---

## 6. Security checklist (expected results)

| # | Test | Expected |
|---|---|---|
| 1 | Tenant A requests a tenant B employee id | 404 — lookup is tenant-scoped |
| 2 | Tenant A sends tenant B's slug/id in a request | 403 `TENANT_MISMATCH` |
| 3 | Platform login attempt for a tenant account | 401, no token |
| 4 | Tenant login with another workspace's slug | 401 `TENANT_MISMATCH` (legacy path) or generic 401 (host-scoped) |
| 5 | `EMPLOYEE` calls `POST /tenant/employees` | 403 `NO_PERMISSION` |
| 6 | `PAYROLL_ADMIN` approves a run | 403 — approve is OWNER/HR_ADMIN only |
| 7 | `EMPLOYEE` requests `?employeeId=<other>` | Only own rows returned |
| 8 | `EMPLOYEE` downloads an `ADMIN_ONLY` document | 403 `NO_PERMISSION` |
| 9 | Tenant token on `/platform/overview` | 403 `FORBIDDEN` |
| 10 | Platform token on `/tenant/dashboard` | 403 `FORBIDDEN` |
| 11 | Platform API called off the admin host | 403 `HOST_MISMATCH` |
| 12 | Cookie of a suspended user or suspended tenant | 401 — resolves to unauthenticated, sessions deleted |
| 13 | 11th failed login in the window | 429 `RATE_LIMITED` |
| 14 | Wrong OTP × 5 | 429 `OTP_MAX_ATTEMPTS`, key deleted |
| 15 | Same OTP consumed twice concurrently | Exactly one succeeds |
| 16 | Any API response containing `passwordHash` | Never returned |
| 17 | Signup with a reserved slug or `--` | 422 `INVALID_SLUG` |
| 18 | Concurrent signup with the same slug | One succeeds, other 409 `SLUG_TAKEN` |
| 19 | Payslip of another employee in the same tenant | 404/403 via scoped query; ESS lane is self-only |
| 20 | `Host` header spoofed to another tenant | No effect — tenant comes from the session |
| 21 | Mutating request with a foreign `Origin` | 403 `CSRF` |
| 22 | Malformed JSON / wrong types | 400 / 422, no partial write |
| 23 | Reused session token after logout | 401 — the row is deleted |
| 24 | Tenant without the `payroll` module hits a payroll route | 402 `PLAN_MODULE_REQUIRED` |
| 25 | Tenant module killed by a feature flag | 503 `MODULE_DISABLED` |
| 26 | Forged Razorpay webhook signature | 400 `INVALID_SIGNATURE`, nothing settled |
| 27 | Replayed payment verification | 409 `ORDER_ALREADY_SETTLED` |
| 28 | Production boot without `REDIS_URL` | Process refuses to start |
| 29 | `tenant_owned` model queried without `tenantId` | Throws before hitting the database |
| 30 | Out-of-context query under RLS | Zero rows |

---

## 7. Known gaps

| Gap | Impact | Mitigation / next step |
|---|---|---|
| No MFA | Password or OTP is a single factor | TOTP enrolment for OWNER and platform staff |
| CSP allows `'unsafe-inline'` / `https:` scripts | Weakens XSS defence | Nonce-based `script-src` |
| CSV export lacks formula-injection prefixes | Spreadsheet formula execution on open | Prefix `= + - @` cells |
| No antivirus scan on uploads | Malicious file storage | ClamAV/GuardDuty Malware Protection for S3 |
| No password history or breach check | Weak or reused passwords | Policy extension + k-anonymity check |
| `x-workzenhr-host` header | Accepted in non-production only | Already refused at boot in production |
| No MFA for payroll approve | Highest-value action is single-factor | TOTP gate on `payroll:approve` |
| Payroll figures not CA-certified | Statutory drift risk | Sign-off gate before live payroll; see [COMPLIANCE.md](COMPLIANCE.md) |

---

## 8. Reporting

- Security findings should be logged with audit context (actor, action, entity, meta) and fixed through [IMPLEMENTATION_ROADMAP.md](IMPLEMENTATION_ROADMAP.md).
- Payroll correctness issues go to the compliance sign-off gate before any production payroll run; `taxBreakup` exists to make every computed statutory amount auditable.
