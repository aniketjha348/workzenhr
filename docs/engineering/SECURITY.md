# SECURITY — WorkZenHR

> Status legend used in every section: **CURRENT** = verified in code/docs at
> grounding time (2026-12-09, Wave C); **TARGET** = master-prompt design
> (§5, §8, §9, §16) not yet implemented; **TODO** = decision or work still
> open. Nothing in this file claims a control works until its service
> implementation exists. **Wave C delivery check (2026-12-09, re-verified
> after concurrent Wave C agents landed):** 20 `@Service` implementations
> now exist (auth 4, employees 6, leave 5, attendance 5) plus an auth
> security filter chain and BCrypt hashing (§2/§3) — but the other 16
> business modules are still contract-only, most controllers still use
> header placeholders (§0), and the wave is still in flight. Re-verify
> counts/status in `docs/TASKS.md` before quoting this file.
>
> Grounding: `docs/reports/INTEGRATION_REPORT.md`, `docs/modules/auth.md`,
> `docs/modules/payroll.md`, `docs/modules/billing.md`,
> `docs/modules/documents.md`, `docs/modules/platform-admin.md`,
> `backend/pom.xml`, `backend/src/main/resources/application.yml`,
> `frontend/src/shared/permissions/*`. Companion docs: `API_SPECIFICATION.md`,
> `DEPLOYMENT.md`, `INTEGRATIONS.md`; tenant mechanics live in
> `MULTI_TENANCY.md` (Wave C, another agent).

---

## 0. ⚠ Read first — current exposure (honest state)

1. **Actor/tenant context in most controllers is still header placeholders**
   (`X-Tenant-Id`, `X-Actor-Email`, `X-Actor-Role`, `X-User-Id`,
   `X-Employee-Id`, `X-Permissions`) — explicitly documented as stubs in
   `docs/reports/INTEGRATION_REPORT.md` and per-module docs (e.g. `documents.md`,
   `settings.md` TODO 1: *"never trust them in production"*). They are
   **spoofable by any caller**. Delivery check: `X-Tenant-Id` still appears
   in controllers of payroll, attendance, lifecycle, recruitment, documents,
   communications, approvals, notifications, assets, settings, expenses
   (auth/employees/leave/billing/platformadmin no longer take it).
   The backend must **not** be deployed on any reachable network until those
   controllers are rewired to `CurrentUserProvider` (§2) and host-derived
   tenant context (§5). Note `AuthSessionFilter` itself never trusts headers
   for tenant identity — the placeholder controllers bypass it.
2. **Auth foundation landed during Wave C, enforcement is still partial.**
   `auth/api/AuthSecurityConfiguration.java` now defines a stateless
   `SecurityFilterChain` (CSRF disabled for the token transport,
   `anyRequest().permitAll()` at the edge) with `AuthSessionFilter`
   resolving opaque DB-session tokens into the session holder; enforcement
   is delegated to `CurrentUserProvider.require*` **in services**. There is
   still no `@PreAuthorize` and no CORS configuration (grep-verified), and
   modules whose services/annotations don't call `require*` are ungated.
3. The application is **not yet runnable as a whole**: 20 `@Service` impls
   exist (auth/employees/leave/attendance) but the other 16 modules'
   controllers still delegate to bean-less interfaces, so the full context
   will fail at startup. Security tests needing the full app + DB are
   therefore still **TODO** (§9); unit tests for landed impls now exist.
4. ~~Duplicate public routes~~ **Resolved during Wave C**: the 4 duplicated
   public mappings (marketing facade vs domain owner) were retired —
   68 controllers / 233 mappings at delivery check (see
   `API_SPECIFICATION.md` §6). Re-verify with a startup/route-inventory
   test once the context can boot.

---

## 1. Threat model

### 1.1 Assets (in priority order)

| Asset | Why it is sensitive | Main modules |
|---|---|---|
| Payroll runs, payslips, salary structures/components | Salary is the highest-value tenant data; disclosure = privacy + extortion/breach risk; tampering = fraud (wrong payouts) | `payroll` |
| Bank account / IFSC, PAN, tax declarations & proofs, statutory codes (PF/ESI/PT/TAN), loan balances | Identity-theft and financial-fraud enablers; statutory filings depend on integrity | `payroll`, `settings` (statutory profile), `employees` |
| Employee PII (identity, employment history, documents, medical/grievance-adjacent data where collected) | Regulated personal data; store only what is legally necessary (master §3.1) | `employees`, `documents`, `lifecycle`, `communications` (helpdesk) |
| Tenant isolation itself (cross-tenant reads) | One tenant reading another tenant's HR/payroll data is a platform-defining breach | all tenant modules, `tenant` |
| Platform billing state (plans, subscriptions, payments, Razorpay orders) | Revenue integrity; fake PAID states corrupt MRR and unlock unpaid tenants | `billing`, `platformadmin` |
| Credentials & sessions (tenant users, platform users, temp passwords) | Account takeover = all of the above | `auth` |
| Documents in object storage (offer letters, tax certificates, proofs) | Private files; raw URLs must never be public | `documents`, `payroll` (certificates/proofs) |
| Audit logs (tenant + platform) | Evidence for disputes, payroll corrections, incident response; must be append-only in effect | `settings`, `platformadmin` |
| Availability (payroll cut-offs, attendance capture) | Missed payroll run is a business-critical outage | `payroll`, `attendance`, `worker` |

### 1.2 Actors

| Actor | Capability / motivation | Primary defences (TARGET) |
|---|---|---|
| Anonymous internet attacker | Credential stuffing, slug/tenant enumeration, public-form abuse (demo-request, careers apply), host-header probing | Rate limiting + lockout, dummy-hash timing defence (TS pattern, §3), unknown-host reject, public-endpoint throttling/honeypot |
| Malicious tenant insider (employee) | IDOR on payslips/colleagues, mass-assignment of own salary/role, self-approval | Deny-by-default RBAC/ABAC, ESS own-record scoping (`requireEmployeeId`), field masking, maker-checker |
| Malicious tenant insider (HR/payroll admin) | Reading/exporting all salaries without need, approving own payroll run, resetting OWNER password | Separate sensitive permissions (`payroll:*`, `employees:read_salary`), role-rank guards (§4.3), segregation of duties, audit on export/access |
| Compromised tenant admin account | Full tenant data exfiltration | MFA by policy (TARGET), session revocation, export audit, anomaly alerts |
| Platform SUPPORT / OPERATIONS insider | Browsing tenant data without mandate; tenant suspend/delete abuse | Platform role ranks, reason-coded audited actions, **no automatic tenant access** from platform login (master §1.2), support access time-limited + approval-gated if ever built |
| Platform SUPER_ADMIN insider | Plan/pricing tampering, tenant deletion | Append-only platform audit, last-super-admin + self-lockout guards (contracted in `platformadmin`), MFA enforcement target |
| External attacker with a valid session for Tenant A | Replaying that session/IDs against Tenant B (`{tenant}.example.com`) | Host-only tenant-bound sessions (§2), server-derived tenant from host (§5), unguessable IDs **never** treated as authorization |
| Webhook spoofers / payment fraudsters | Forged Razorpay callbacks marking subscriptions PAID | Raw-body HMAC verification (constant-time), server-side amount checks, `fetchPayment` confirmation, idempotent recording — all TODO (§8, `INTEGRATIONS.md`) |
| Malicious file uploader (candidate/employee) | Malicious PDF/resume/proof uploads, stored XSS via filenames/content | Magic-byte sniffing (never trust client MIME), size caps, private storage, `Content-Disposition: attachment` + `nosniff` + CSP sandbox on download (TS behaviour to reimplement) |
| Malicious/compromised integration provider or outbound-URL attacker | SSRF via webhook/configured callback URLs, poisoned sync payloads | URL allowlists, private-IP/metadata blocking, signature verification, timeouts (see `INTEGRATIONS.md` cross-cutting rules) |

### 1.3 Trust boundaries

```
internet ──► Caddy (TLS/host routing TARGET; :80 only CURRENT)
               ├── apex/marketing host ──► frontend (Next.js) ──► /api/v1/public
               ├── admin host ───────────► /api/v1/platform   (platform session only)
               └── {tenant} host ────────► /api/v1/tenant, /api/v1/auth (tenant session)
backend ──► PostgreSQL (tenant_id + RLS TARGET; ddl=validate CURRENT)
        ──► Redis (cache/queue keys must be tenant-prefixed TARGET)
        ──► S3-compatible storage (private bucket TARGET)
        ──► worker (jobs must revalidate tenant+actor TARGET)
        ──► Razorpay / SMTP / future providers (outbound, signed where applicable)
```

Rules that follow from the boundaries (master §5, all **TARGET** unless noted):

- Tenant identity is resolved **only** from validated hostname → server-side
  domain registry. Browser-supplied tenant id/slug/header/query/cookie/path
  is never authoritative. (Wave C tenant foundation — `TenantContext`,
  `HostTenantResolver`, `TenantContextHolder` under
  `backend/.../com/workzenhr/tenant/` — is landing this wave; controllers
  still using `X-Tenant-Id` placeholders contradict it and must be rewired.)
- Forwarded host/proto headers are trusted **only** from the known reverse
  proxy; unknown/malformed hosts are rejected.
- Every repository query for tenant data must carry the server-derived
  tenant context; "find by id" without tenant scope is forbidden by design.
- Workers/jobs re-validate tenant status + actor + ownership before any
  sensitive side effect; job payloads carry tenant id + correlation id +
  idempotency key, never secrets.

### 1.4 Payroll-specific threats (highest scrutiny)

| Threat | Control (TARGET) | CURRENT |
|---|---|---|
| Payroll preparer approves own run (self-approval) | Maker-checker: `payroll:process` ≠ `payroll:approve` holders (§4); segregation-of-duties policy per tenant | TS gates (`payroll:read_all/process/approve`) recorded in `payroll.md` controller TODOs; **not enforced** in Java yet |
| Silent edit of finalized payroll | Freeze input/version snapshots at finalize; corrections only via reversal/arrears/reopen-with-approval; calculation hash recorded | State machine (DRAFT→…→PAID) contracted; compute locking/status guards are impl TODOs (`payroll.md` Risks) |
| Payslip IDOR (employee reads colleague's payslip) | ESS scoping: own payslips only unless `payroll:read_all`; negative tests in matrix (§9) | `PayslipService.listPayslipsForActor/getPayslipForActor` signatures contracted; impl TODO |
| Bank-advice export leaks account numbers / is sent to wrong bank file | `employees:read_salary` gate on export (TS behaviour), dry-run mode, checksum (TARGET), audit on export | Export endpoint is an `ApiResponse<String>` stub with TODO file download |
| Statutory/tax data tampering | Versioned rule packs with review state; no hardcoded rates; CA verification flag before production payroll (master §3.8H) | Calculators (31 TS files) **not ported**; presets carry `lastReviewed` markers; LWF presets deliberately empty |
| Salary/bank/tax fields shown to managers by default | Separate `employees:read_salary` + field masking; documents visibility tiers PAYROLL/HR (§4.2) | Catalog permission exists frontend-side; server masking TODO |

---

## 2. Authentication & session model

### 2.1 TARGET design (master §1, §5.3, §9)

- **Two separate identity realms, never merged:**
  - *Platform* — `PlatformUser` (roles `SUPER_ADMIN|OPERATIONS|SUPPORT`), login
    only on the admin host (`admin.{baseDomain}`), platform session only.
  - *Tenant* — `TenantUser` (built-in roles §4 + `CUSTOM`), login only on the
    tenant's own host (`{slug}.{baseDomain}` or verified custom domain).
  - A browser may hold both sessions at once; logging out of one keeps the
    other (`SessionService.logout(SessionScope)` contract). Domains never mix.
  - Platform admins do **not** inherit tenant access. Any future support
    access to a tenant must be time-limited, reason-coded, approval-gated,
    tenant-visible where appropriate, and fully audited (master §1.2) — not
    built; do not shortcut it.
- **Host-only cookies by default:** `HttpOnly`, `Secure`, suitable
  `SameSite`, **no parent-domain `Domain` attribute** (a cookie valid across
  every tenant subdomain would let Tenant A's session be replayed on Tenant
  B's host). Rotation on privilege change, expiry, server-side revocation.
  CSRF defence is mandatory for cookie-authenticated mutations.
- **Multi-tenant users** (same person in several tenants) must explicitly
  switch through a secure tenant-selection flow and receive a fresh
  tenant-bound session; sessions are never replayable across tenant hosts.
- **Revocation must be prompt** for: suspended/deleted tenant, terminated/
  exited employee, password reset/change, platform-user disable. (TS
  semantics: suspend/delete/reset revoke tenant sessions — contracted as
  cross-module TODO in `platformadmin.md`.)
- Login hardening (TARGET): rate limiting by IP+account+tenant, lockout
  with source-scoped keys, credential-stuffing resistance, **no account
  enumeration** (dummy verification on unknown accounts — TS pattern),
  email verification, invitation acceptance, secure password reset,
  `mustChangePassword` gate on temp-password accounts.

### 2.2 CURRENT contracts (what actually exists in code)

Foundation contracts were ported as **interfaces + entities only** in
Wave B. **Wave C delivery update:** the auth agent has since landed
implementations — `CurrentUserProviderImpl`, `SessionServiceImpl`,
`AuthServiceImpl`, `RoleServiceImpl` (`@Service`), `BcryptPasswordHasher`,
`SecureSessionTokenFactory`, `AuthSessionFilter` +
`AuthSecurityConfiguration`, `SessionContextHolder`, `TenantPermissions`
— with unit tests present (§9). Canonical contract source remains
`docs/modules/auth.md` §4 and
`backend/src/main/java/com/workzenhr/auth/application/`.

| Contract | Location | Semantics that implementations must preserve |
|---|---|---|
| `CurrentUserProvider` ★ | `auth/application/CurrentUserProvider.java` | `currentTenantUser()/currentPlatformUser()` → `Optional<CurrentUser>`; `requireTenantUser()` / `requireTenantUser(permission)`; `requirePlatformUser()` / `requirePlatformUser(minRole)` throw `BusinessException` when unauthenticated, `mustChangePassword`, or missing permission/role; `currentTenantId()` is **session-bound, never from request**; `currentPermissions()`; `hasPermission` treats `"*"` as wildcard; `requireEmployeeId()` for ESS |
| `CurrentUser` record | `auth/application/CurrentUser.java` | `userId, tenantId (null for platform), email, name (display-only), role, status, employeeId (nullable), mustChangePassword, permissions (empty for platform), scope (TENANT\|PLATFORM)` |
| `SessionService` | `auth/application/SessionService.java` | `getMe()` both domains, `logout(scope)`, `currentSessionId(scope)` |
| `AuthService` | `auth/application/AuthService.java` | `loginTenant/loginPlatform/signup(request, AuthAttemptContext)`, `changePassword`, slug check, workspace resolve, Razorpay order |
| `AuthAttemptContext(host, ip, userAgent)` | `auth/application/AuthAttemptContext.java` | Host drives slug/surface binding; ip/userAgent feed rate-limit/lockout and the session row — the seam for host-surface binding (§2.3) |
| `RoleService` | `auth/application/RoleService.java` | Role/member administration; controllers call `requireTenantUser("roles:manage")` |
| `Session` entity + `SessionRepository` | `auth/domain`, `auth/infrastructure` | Revocable DB session row: `userType PLATFORM\|TENANT`, `userId`, nullable `tenantId/role`, `expiresAt`, `revokedAt`, `userAgent`, `ip` — models the revocable-row half regardless of token mechanism chosen |
| `TenantUser` / `PlatformUser` entities | `auth/domain` | Tenant: `(tenant_id,email)` unique, `status INVITED\|ACTIVE\|DISABLED`, `mustChangePassword`, `employeeId` plain ref. Platform: unique email, `SUPER_ADMIN\|OPERATIONS\|SUPPORT` |

Preserved resolution semantics (from TS, documented on the interface):
only ACTIVE non-deleted accounts resolve; a tenant login linked to an
EXITED/soft-deleted employee resolves to **nothing**; `require*` fails on
`mustChangePassword` (except the password-change path itself).

**Explicitly absent from the contract (impl TODO, `auth.md` §6.5):**
subscription-expiry, tenant-suspended and plan-module gates from TS
`requireTenantContext`. No module may assume they are enforced until
billing/tenant contracts land. Likewise `tenant` module gates (suspension,
maintenance) are not yet wired into `CurrentUserProvider`.

### 2.3 Auth endpoints (contracted, 14 — see `docs/modules/auth.md` §3)

`POST /api/v1/auth/login`, `POST /api/v1/auth/platform-login`,
`POST /api/v1/auth/signup`, `POST /api/v1/auth/logout`,
`GET /api/v1/auth/me`, `POST /api/v1/auth/slug-check`,
`GET /api/v1/auth/workspace?slug=`, `POST /api/v1/auth/change-password`,
`POST /api/v1/auth/razorpay-order`, plus auth-owned tenant-admin routes
`GET|POST /api/v1/tenant/roles`, `PATCH|DELETE /api/v1/tenant/roles/{id}`,
`PATCH /api/v1/tenant/members/{userId}/role`.

Open decisions recorded in `auth.md` §6 (do not invent answers here):

1. **Cookie/token mechanism — interim decided, cookie wave pending.**
   TS legacy: HMAC-signed stateless token referencing a revocable `Session`
   row, in separate httpOnly `mhr_tenant_session` / `mhr_platform_session`
   cookies (7-day, `sameSite=lax`). **Wave C auth impl interim:** opaque
   DB-backed session tokens (`SecureSessionTokenFactory`) resolved by
   `AuthSessionFilter`, transported **temporarily** via `X-Session-Token`
   header / `Authorization: Bearer` ("until the cookie wiring wave", per
   the filter javadoc). Login cookie attach/clear and the separate
   host-only tenant/platform cookies (§2.1 TARGET) are still **TODO** —
   do not treat the bearer interim as the final design.
2. **Host-surface binding** (tenant login/APIs only on tenant host,
   platform APIs only on admin host, fail-closed in production) needs the
   tenant module topology — `AuthAttemptContext.host` is the seam.
3. Legacy `GET /auth/workspace?slug=` takes a slug parameter (TS consumer
   contract). TARGET: slug is a *lookup hint for the public login page
   only*, never an authorization source; tenant resolution for APIs comes
   from the validated host (§5). Reconcile when tenant foundation lands.
4. Rate-limit/lockout port (per-IP+email, source-scoped keys,
   dummy verification, TS failure-accounting order preserved) — infra TODO.

---

## 3. Password hashing — BCrypt strength 12 decided in code (legacy scrypt = reset) ⚠

| | TS legacy (source of truth today) | Java TARGET candidates |
|---|---|---|
| Algorithm | **scrypt**, stored as `salt:hash` hex, with dummy-hash timing defence (`session-password.server.ts`) | `spring-boot-starter-security` is already on the classpath; untaken options: **BCrypt** (password encoder), Argon2, or a **custom scrypt verifier** |
| Strength rule | ≥8 chars, letter+digit (TS) | Re-confirm policy when algorithm is decided (master §9: modern adaptive algorithm, secure parameters; never plaintext/reversible) |
| Compatibility | Existing stored hashes are scrypt | BCrypt/Argon2 **cannot verify scrypt hashes** — migration path required |

`docs/TASKS.md` Phase 1 phrases the work as *"password hashing (BCrypt)"*.
**Delivery update (Wave C auth agent): the code has now decided BCrypt**
— `auth/infrastructure/BcryptPasswordHasher.java` (adaptive strength 12,
`PasswordHasher` port) with unit tests, and entity javadoc records
*"Decision (foundation auth wave): BCrypt strength 12. Legacy scrypt
values do not verify against BCrypt; affected accounts need a password
reset / admin reset flow re-hashes a new password"* (`TenantUser`,
`PlatformUser`, `PasswordHasher`). I.e. option (c)-style migration for
legacy rows: **no scrypt verifier and no rehash-on-first-login path is
implemented** — pre-existing TS accounts cannot sign in until reset.
`TASKS.md` still tracks this IN_PROGRESS (auth agent), so treat the
decision as implemented-in-code but not yet formally closed.

Historical options considered (`auth.md` §6.1): (a) custom scrypt verifier,
(b) re-hash-on-first-login upgrade, (c) forced reset. The Wave C auth impl
effectively chose **BCrypt for all new hashes with reset-based migration
for legacy scrypt rows** — options (a)/(b) are *not* implemented, so do
not promise existing TS users a seamless sign-in.

Remaining requirements regardless: temp passwords (platform create-tenant/user
contracts return a one-time `tempPassword`) must be hashed immediately,
forced to change at first login (`mustChangePassword`), never logged, and
never reusable. Record the decision as an ADR before auth impls land.

---

## 4. RBAC / ABAC design

Design sources: master §8 (default roles + fine-grained permission intent),
tailored to what this codebase actually has —
`frontend/src/shared/permissions/permission-catalog.ts` (44 permission
codes, client-safe mirror), `tenant-roles.ts` (built-in role map +
`ROLE_RANK`), `platform-roles.ts` (platform ranks + wildcard resolution).
**Client mirrors are UX only; server enforcement is the control** and is
currently TODO (§0).

### 4.1 Roles — actual vs master §8

| Master §8 default role | This codebase | Notes |
|---|---|---|
| Organization Owner | `OWNER` = `["*"]` wildcard | CURRENT (catalog) |
| HR Admin | `HR_ADMIN` | CURRENT — broadest built-in set incl. payroll approve |
| HR Manager | `HR_MANAGER` | CURRENT |
| Department Manager | `DEPT_MANAGER` | CURRENT — hierarchy-scoped in intent; record scoping is impl TODO |
| Team Lead | `TEAM_LEAD` | CURRENT |
| Payroll Administrator | `PAYROLL_ADMIN` | CURRENT — includes `payroll:approve` (see segregation note §4.4) |
| Finance/Payroll Approver | *No built-in role* | TARGET: narrow custom role holding only `payroll:approve` (+ read) — buildable today via `CUSTOM` |
| Recruiter | `RECRUITER` | CURRENT |
| Learning Administrator | *No LMS module yet* | TODO — LMS is not among the 20 modules (`TASKS.md` Phase 6) |
| HR Help Desk Agent | `helpdesk:manage` holders (e.g. HR roles) | Partial — no dedicated role; confidential-case permission missing (§4.4) |
| Employee | `EMPLOYEE` (ESS set) | CURRENT |
| Auditor / Read-only Reviewer | *No built-in role* | TARGET custom role: `audit:read` + `reports:read` only |
| *(custom roles)* | `CUSTOM` + `TenantRole` entity (permissions as JSON `TEXT`) | CURRENT contract (`auth` module) |
| Platform: Super Admin / Operations / Support | `SUPER_ADMIN(3) > OPERATIONS(2) > SUPPORT(1)` | CURRENT contract (`platformadmin`, rank helpers) |

### 4.2 Permission catalog (44 codes, grouped as in the catalog) + sensitivity

| Group | Permissions | Sensitivity |
|---|---|---|
| People | `employees:read`, `employees:write`, **`employees:read_salary`**, `lifecycle:manage`, `org:read`, `org:write` | `read_salary` is a *separate* sensitive grant — salary fields must be masked without it |
| Time | `attendance:read_all`, `attendance:write_all`, `attendance:manage_shifts`, `attendance:manage_holidays`, `attendance:approve_corrections`, `leave:request`, `leave:read_all`, `leave:approve`, `leave:manage_types` | Approvals must not be self-approvals (TARGET) |
| Finance | **`payroll:read_all`**, **`payroll:process`**, **`payroll:approve`**, `expenses:request`, `expenses:approve`, `expenses:read_all` | Payroll trio is the core segregation boundary (§4.4) |
| Talent | `recruitment:read`, `recruitment:write`, `performance:read_all`, `performance:write`, `performance:manage_cycles` | Candidate PII is pre-employment data — retention rules TARGET |
| Workplace | `announcements:read/write`, `documents:read_all`, `documents:write`, `assets:read/manage`, `letters:request/manage`, `helpdesk:request/manage`, `polls:vote/manage` | Document visibility tiers add a second axis (§4.3) |
| Governance | `reports:read`, `approvals:manage`, `settings:manage`, `roles:manage`, `audit:read`, `ess:access` | `roles:manage` + `settings:manage` are privilege-escalation-sensitive |

Master §8 example codes map onto this catalog imperfectly — gaps to close
deliberately (TARGET, do not silently rename): §8's
`payroll.view_sensitive / payroll.prepare / payroll.finalize / payroll.pay`
have **no equivalents** yet (current trio cannot express maker-checker
finalize/pay separation); `document.download` collapses into visibility
tiers; `case.read_confidential` does not exist (confidential grievances
currently ride on `helpdesk:manage` — flagged risk); `platform.tenant.suspend`
is expressed as platform role rank, not a permission code.

### 4.3 ABAC / scoping rules (TARGET; contracts carry the seams)

1. **Self scope (ESS):** an employee sees own records only — enforced via
   `requireEmployeeId()` and `*ForActor` service signatures (e.g.
   `PayslipService`, `TaxCertificateService.listMyTaxCertificates`).
2. **Hierarchy scope (MSS):** `DEPT_MANAGER`/`TEAM_LEAD` act on direct/
   indirect reportees; salary/bank/tax/medical/grievance/private documents
   stay hidden unless separately granted.
3. **Org scope:** legal entity / department / location filters on queries,
   always *and*-ed with `tenant_id`.
4. **Field-level protection:** `employees:read_salary` gates salary/bank
   fields (incl. bank-advice export); payroll-sensitive reads need
   `payroll:read_all`; statutory profile in settings reads is DTO-internal
   (`settings:manage` inside service per `settings.md`).
5. **Document visibility tiers** (`documents.md`, TARGET to reimplement in
   services): `ALL | HR | PAYROLL | MANAGERS` + own-documents, mapped from
   permission sets (`employees:write`, `org:write`, `payroll:read_all`,
   `employees:read_salary`, `attendance:read_all`, `leave:approve`,
   `performance:read_all`); download access-logged.
6. **Feature/maintenance gates:** plan-module entitlements (subscription
   lifecycle + plan modules), global platform feature switches, per-tenant
   feature overrides (`tenant.feature_overrides`) and platform maintenance
   mode are enforced server-side at the `/api/v1/tenant/**` boundary
   (`ServerIdentityBoundaryFilter` → `TenantApiEntitlementPort`, billing
   adapter; maintenance in the filter itself), and cross-module sections in
   `/overview` and `/search` gate the embedded feature-gated modules through
   `denialForModule`; the tenant route inventory is pinned by
   `TenantApiRouteEntitlementInventoryTest`. Maintenance bypass is limited to
   `*` holders (TS parity) and platform/auth APIs. Remaining under SEC-02:
   keep the per-endpoint permission/ownership audit current as routes are
   added.
7. **Deny by default.** Checks live in services + repository scoping,
   never in hidden UI buttons. `OWNER`/`SUPER_ADMIN` wildcard `"*"` is the
   only implicit grant.

### 4.4 Privilege-escalation guards

- **Role-rank rule (frontend mirror exists; server TARGET):**
  `ROLE_RANK` (OWNER 7 > HR_ADMIN 6 > PAYROLL_ADMIN 5 > HR_MANAGER 4 >
  DEPT_MANAGER 3 > TEAM_LEAD/RECRUITER/CUSTOM 2 > EMPLOYEE 1);
  `canActOnRole` — an actor may reset passwords / change status / create
  logins only for roles **strictly below** their own (OWNER exempt). This
  closes the audited takeover path *"HR_MANAGER with `employees:write`
  resets OWNER's password"* (`tenant-roles.ts` comment, audit C1/C2).
  CUSTOM resolves to rank 2 with starter perms, `"*"` stripped
  (`platform-roles.ts` `resolvePermissions`) — preserve server-side.
- **Platform self-protection guards** (contracted in `platformadmin`):
  last-super-admin count, self-lockout prevention on platform-user update;
  tenant delete/restore and OWNER reset-admin need SUPER_ADMIN.
- **Forbidden patterns** (TARGET tests, §9): mass assignment of
  role/status/tenant fields, self-approval (leave/expense/payroll/
  corrections), manager-reassignment to widen hierarchy scope,
  workflow-configuration edits that grant oneself approvals.
- **Segregation of duties:** today `PAYROLL_ADMIN` and `HR_ADMIN` hold both
  `payroll:process` and `payroll:approve` in the catalog mirror — a tenant
  that enables maker-checker needs a narrower custom approver role (§4.1)
  and/or the §8 split permissions. Until decided, implementations must at
  minimum refuse *same-actor* prepare→approve on a run when tenant policy
  enables it (payroll state machine contracts support this).

---

## 5. Tenant isolation (security summary; detail in `MULTI_TENANCY.md`)

- **CURRENT:** 67 JPA entities contracted, tenant-owned tables carry
  `tenantId`; composite uniques include tenant (e.g. payroll
  `(tenantId, periodMonth, periodYear)`, `(tenantId, email)`). Hibernate
  `ddl-auto: validate` only. **No RLS policies, no tenant filter/interceptor
  wired yet.**
- **TARGET (master §5):** host→tenant resolution (Wave C foundation landing,
  §1.3); PostgreSQL **RLS as defence-in-depth** with transaction-local
  `SET LOCAL` context and least-privilege app role (separate migration
  role); composite FKs `(tenant_id, …)` where practical; tenant-prefixed
  Redis keys, storage keys (`{tenantId}/{uuid}-{name}` — already the
  contracted key format in `DocumentStorageService`), queue payloads and
  search ids; raw SQL/export/worker paths preserve scope.
- **Suspended/deleted tenants:** no authentication, no writes; platform
  billing/audit access retained. Tested per §9.
- IDs are opaque strings (Prisma `cuid` vs JPA UUID generation is an open
  migration decision) — **unguessability is never the authorization check**;
  ownership + permission + tenant are verified on every read/write/download/
  export/approval/transition.

---

## 6. Secrets handling

| Topic | CURRENT | TARGET |
|---|---|---|
| Source of secrets | Environment only: `application.yml` placeholders (`DB_PASSWORD` default empty **in yml**), `docker-compose.yml` `${DB_USERNAME:-workzenhr}` / `${DB_PASSWORD:-workzenhr}` (weak defaults are **local-dev only** — never ship them) | Secrets manager / platform secret injection (compose `env_file` locally, manager URI in prod); DB app role ≠ migration role |
| `.env.example` | **Exists at repo root** (landed Wave C): placeholders labelled `[CONSUMED]`/`[PLANNED]`; deliberately omits provider/storage/mail vars until adapters land | Placeholders only, never real values; ⚠ `.gitignore` still ignores `.env.*` **without** a `!.env.example` exception (verified at delivery) and no git repo exists yet — add the exception at repo init |
| Provider secrets | Razorpay (`RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`) env-only per `billing.md`; key id is public | Rotate on schedule + on incident; constant-time comparisons; never logged (§8) |
| Storage creds | No S3 impl/SDK yet | `S3_ACCESS_KEY_ID/SECRET` env-only, least-privilege bucket policy (see `INTEGRATIONS.md`) |
| In git | `.gitignore` covers `.env`, `.env.*`, `node_modules/`, `target/` | Secret-scanning gate in CI (TARGET, `DEPLOYMENT.md`); **no git repo exists in this root yet** (`git` reports not-a-repository) — initialise before collaborative work |
| Temp passwords | Contracts return `tempPassword` once (create tenant/platform user) | Hash immediately, one-time display, `mustChangePassword`, never in logs/audit metadata (§3) |
| Encryption | TLS termination is future Caddy config (CURRENT is `:80` HTTP) | TLS everywhere in prod; encryption at rest for DB/storage; KMS-compatible key management + rotation (master §9); sensitive-field encryption where appropriate (decision TODO) |

---

## 7. OWASP / API security checklist — with CURRENT status

Status key: ✅ done · 🟡 partial/contract-only · ❌ not implemented · ⚠ placeholder-dangerous.

| # | Risk (OWASP Top-10 / API Top-10) | CURRENT (verified) | TARGET control |
|---|---|---|---|
| 1 | Broken access control / BOLA / IDOR | 🟡 `AuthSessionFilter` + `CurrentUserProvider.require*` landed (auth/employees/leave rewired); attendance impls exist but its controllers still take headers, and 11 modules' controllers still accept spoofable `X-Tenant-Id`/`X-Actor-*` headers; no `@PreAuthorize`/CORS config | Server-derived principal via `CurrentUserProvider` everywhere; tenant+owner+permission check on every object access; deny-by-default; cross-tenant test matrix (§9) |
| 2 | Cryptographic failures | 🟡 BCrypt strength-12 hashing implemented (Wave C auth, §3); opaque DB-session tokens; still **no TLS** locally (Caddy `:80` incl. compose service); money uses `BigDecimal` ✅ but rounding equivalence per-calculator is impl TODO | TLS + wildcard certs (prod), at-rest encryption, HMAC constant-time compares for webhooks |
| 3 | Injection (SQL/XSS/cmd) | 🟡 Spring Data JPA everywhere contracted (no string-concat SQL seen); DTO bean-validation mirrors zod; frontend React escapes by default | Parameterised queries only (incl. raw-SQL audit), output encoding review, CSP/security headers, no user-authored scripts/SQL in workflows (master §4) |
| 4 | Insecure design (mass assignment, self-approval, state-machine bypass) | 🟡 State machines + guarded transitions contracted (payroll run/lock rules, letter issue guards, billing atomic retry claim); PATCH absent-vs-null semantics **unresolved** (records collapse null — mass-assignment-adjacent risk) | Explicit transition tables in impls, allowlisted patch fields, presence-aware binding, maker-checker (§4.4) |
| 5 | Security misconfiguration | 🟡 Stateless chain exists but CSRF is **off by design for the interim bearer transport** (must be revisited when cookies land — cookie mutations then need CSRF); no CORS/security-headers config yet; compose defaults are weak-but-local (`workzenhr`) with DB/Redis ports loopback-bound, frontend/backend ports still published | Locked CORS allowlist (per-surface origins), security headers/CSP, CSRF for cookie mutations, prod compose without host ports (see `DEPLOYMENT.md`) |
| 6 | Vulnerable components | 🟡 Boot 3.5.16 pinned; deps minimal (web/validation/JPA/security/redis/postgres) — small surface ✅; no SCA/CI scanning yet; `npm install` (no lockfile pin in Docker deps stage) | Dependency scanning + update cadence in CI; lockfiles committed; image scanning |
| 7 | Identification & authentication failures | 🟡 Auth impls landed (login/session/provider/filter + unit tests, §2) but rate-limit/lockout/enumeration defences remain **controller-layer seams only** (grep: javadoc references, no impl); EXITED-employee gate in filter still TODO; cookie transport pending (§2.3) | §2.1/§2.3 target: throttling, lockout, dummy-verify, revocation, MFA by policy |
| 8 | Software & data integrity failures | 🟡 Billing: server-side-only order amounts, console gateway fails closed in prod (`PAYMENTS_NOT_CONFIGURED`), atomic status-guarded updates contracted. ❌ No webhook route/signature verification running; no outbox | Razorpay decision (checkout-verify vs webhook) implemented with raw-body HMAC + idempotent inbox (`INTEGRATIONS.md`); transactional outbox for events |
| 9 | Logging & monitoring failures | 🟡 `GlobalExceptionHandler` (Wave C) logs unhandled exceptions server-side, returns fixed client message; audit entities contracted. ❌ No structured/trace logging config, no alerting | §8 rules: structured JSON + correlation ids, redaction, audit completeness tests, alerts (master §16) |
| 10 | SSRF | 🟡 No outbound user-configured URL features exist yet (no webhook subscriptions) — small current surface | Allowlist + private-IP blocking + DNS-rebinding-safe fetching for *any* future outbound URL/webhook/biometric callback (`INTEGRATIONS.md`) |
| 11 | API: unrestricted file upload | 🟡 Upload caps contracted (documents 5 MB; magic-byte sniff *spec* in `DocumentService` javadoc) but impl absent; payroll tax-cert upload is metadata-only stub (multipart TODO); **claimed MIME must never be trusted** | Sniff magic bytes server-side, size/type allowlist, private storage, malware-scan hook, orphan cleanup (contracted semantics) |
| 12 | API: improper inventory / duplicate surface | ✅ Wave-B duplicates **resolved in Wave C**: marketing facade controllers retired → 233 mappings, sole owner per public route | Route-uniqueness/startup test in CI so duplicates fail loudly |
| 13 | API: excessive data exposure | 🟡 DTO records are explicit per endpoint (good); but `TenantUser.passwordHash` etc. exist on entities — DTO stitching must never serialize entities directly | DTO-only responses (ArchUnit already forbids layer leaks), field masking for salary/bank/tax (§4.3) |
| 14 | API: lack of resources/rate limiting | ❌ Public endpoints (demo-request TS: 5/hr/IP + honeypot; careers apply; slug-check; razorpay-order) have **no Java throttling wired** — do not expose publicly yet (`platformadmin.md` warning) | Redis-backed rate limits per IP/account/tenant (infra module), export/storage quotas |

---

## 8. Logging, audit & redaction rules

### 8.1 CURRENT

- `application.yml` has **no logging configuration**; Boot defaults apply.
- Wave C `GlobalExceptionHandler` (`common/api`): unhandled exceptions are
  logged server-side (`log.error`) and clients receive only
  `500 INTERNAL_ERROR / "Internal server error"` — stack traces never leak
  in bodies. Validation failures return field messages only.
- **Audit entities are contracted, writers are not:** `TenantAuditLog`
  (settings) + `PlatformAuditLog` (platformadmin) + `DocumentAccessLog`
  (documents). Module docs list the TS `writeTenantAudit` call sites that
  impls must reproduce (e.g. `document.uploaded/deleted`, `letters.*`,
  `settings.updated`, `plan.created/updated`, `subscription.*`,
  `payment.retried`, payroll lifecycle/export/payment). The shared audit
  writer (RLS-rebound, post-response, log-only-on-failure in TS) is a
  foundation TODO.

### 8.2 TARGET rules (master §9, §16 — enforce in impls + review)

- **Structured JSON logs** with correlation/request id, actor id, tenant id,
  module, operation, outcome. Tenant context in logs is an *id*, never PII.
- **Never log:** passwords or password hashes, session tokens/cookies,
  temp passwords, `RAZORPAY_KEY_SECRET`/`RAZORPAY_WEBHOOK_SECRET` or
  signatures, full bank account numbers / IFSC+account pairs, PAN/tax ids,
  salary amounts in bulk payloads, document contents or storage keys with
  filenames, webhook raw bodies beyond ids (“log gateway failures without
  secrets — path/status only”, `billing.md`).
- **Mask when operationally necessary:** emails (local-part masking in
  support views), account numbers (last-4 only), tokens (prefix-only,
  truncated). Audit `metadata` JSON must be secret-free by construction
  (platform audit spec: before/after diffs with secrets redacted).
- **Audit completeness is a feature requirement**, not logging garnish:
  every sensitive mutation (payroll lifecycle/export/payment, document
  upload/delete/download, settings/statutory changes, role/member changes,
  tenant lifecycle, plan/subscription/payment changes, platform-user
  changes) writes its audit row in the same transaction wherever the
  contracted semantics say so; access to highly sensitive records is
  recorded “where proportionate and lawful” (master §8).
- **Retention:** audit logs append-only in application behaviour (no update/
  delete endpoints exist — keep it that way); retention periods, legal
  holds and data-subject deletion/export workflows are policy TODOs
  (master §9) — deletion must respect payroll/audit immutability (§1.4).

---

## 9. Security test matrix (with statuses)

Executed evidence (documentation agent's verification run, 2026-12-09,
`JAVA_HOME=jdk-25.0.5.10002-hotspot`, `.\mvnw.cmd test` in `backend/`):
**BUILD SUCCESS — Tests run: 215, Failures: 0, Errors: 0, Skipped: 0**
(949 source files, 32 test files: architecture, common kernel, auth
filter/provider/BCrypt/token/permissions, tenant resolver, and
employees/leave/attendance service-impl tests). Caveat: ArchUnit's ASM
emitted `Unsupported class file major version 69` warnings for some
Java-25 classes during the run even though the boundary test passed —
treat S1 as passed-with-caveat until ArchUnit is verified/upgraded for
Java 25 bytecode. **Everything requiring a running app + DB is still
TODO** for the 16 contract-only modules (§9 rows S4+).

| # | Test area | Layer | Status |
|---|---|---|---|
| S1 | Module import boundaries (no business→business imports) | ArchUnit unit | ✅ PASSED in delivery run (215-test BUILD SUCCESS) — ⚠ with ASM `major version 69` warnings on some Java-25 classes; verify ArchUnit/Java25 coverage |
| S2 | Error envelope: stable codes, no internals leaked, legacy compat | Unit (`GlobalExceptionHandlerTest` etc., 18 tests) | ✅ PASSED in delivery run |
| S3 | Tenant hostname resolution (unknown/malformed/rejected, forwarded-host spoof) | Unit (43 tenant tests) ✅ passed in delivery run → API integration still TODO | 🟡 unit DONE / API TODO |
| S4 | Cross-tenant read/write/export/download/count/search denied (manipulating ids, slugs, query, body, headers, cookies, host, forwarded headers, cursors, file/export ids, job args) | API + service + DB/RLS + storage + queue | ❌ TODO (master §5.4) |
| S5 | IDOR / BOLA per sensitive endpoint (payslip, tax certificate, loan, document, letter, case) | API integration | ❌ TODO |
| S6 | Mass assignment (role/status/tenantId/salary fields in PATCH bodies; absent-vs-null abuse) | API integration | ❌ TODO (depends on presence-aware binding decision) |
| S7 | Privilege escalation: role-rank reset attacks (§4.4), self-lockout/last-super-admin guards, CUSTOM `"*"` stripping | Service unit + API | ❌ TODO (frontend mirror exists; server tests absent) |
| S8 | Self-approval forbidden (leave, expenses, attendance corrections, payroll prepare→approve, loan approve/settle) | Service unit | ❌ TODO |
| S9 | Platform↔tenant session crossover & replay (tenant cookie on admin/apex/other-tenant host; host-only cookie attributes asserted) | API/e2e | ❌ TODO (needs session impl) |
| S10 | Suspended/deleted tenant cannot authenticate or write; sessions revoked on suspend/delete/reset; EXITED-employee login resolves to nothing | API integration | ❌ TODO |
| S11 | `mustChangePassword` gate (temp-password account blocked from all but change-password) | API integration | ❌ TODO |
| S12 | CSRF on cookie mutations; CORS allowlist rejection; security headers present | API/e2e | ❌ TODO |
| S13 | Auth abuse: rate-limit/lockout, enumeration resistance (unknown-user dummy verify path), credential stuffing throttles | API integration | ❌ TODO |
| S14 | Injection: JPQL/raw-SQL parameters, sort-field allowlists in list endpoints, report-builder field allowlist (when built) | API integration | ❌ TODO |
| S15 | XSS/output encoding, upload sniffing (polyglot/renamed files), download headers (`attachment`, `nosniff`, CSP sandbox), signed-URL expiry + traversal-key rejection | API + storage | ❌ TODO (sniff spec contracted in documents impl) |
| S16 | SSRF guards on any outbound fetch/webhook (private-IP/metadata blocked) | Unit/integration | ❌ TODO (no outbound features yet) |
| S17 | Razorpay: checkout signature, webhook raw-body HMAC (constant-time), tampered amount/order, duplicate & out-of-order events, console-gateway prod fail-closed | Integration | ❌ TODO (no webhook route exists — decision pending, `INTEGRATIONS.md`) |
| S18 | Payroll integrity: finalized run immutable, recalculate atomicity, negative-net guard, duplicate-run uniqueness, payment-recording race (status-guarded) | Service unit (TS oracle tests) | ❌ TODO (calculators not ported) |
| S19 | Audit completeness: each sensitive mutation writes tenant/platform audit; metadata secret-free; download access-log written | Integration | ❌ TODO (writer not built) |
| S20 | Cache/queue/search isolation: tenant-prefixed Redis keys, job tenant revalidation, worker replay across tenants | Integration | ❌ TODO (no queue impl) |

**Exit rule:** a security row may flip to DONE only with executed evidence
(test output) attached in `TASKS.md` — never by inspection (master §0/§22).

---

## 10. Incident response, rotation & vulnerability management (TARGET outlines)

No runbooks exist yet beyond these outlines — write them during Phase 8
hardening (`TASKS.md`); do not treat this section as an existing capability.

- **Suspected cross-tenant access:** alerts on cross-tenant denial spikes
  (master §16); preserve audit logs + request ids; revoke implicated
  sessions; rotate provider/storage credentials if implicated.
- **Credential/key rotation:** DB creds, Razorpay secrets, storage keys,
  session-signing keys (once mechanism chosen) — env-injected rotation
  without redeploys where the platform allows; document per-secret steps.
- **Dependency vulnerabilities:** CI SCA gate (TARGET pipeline in
  `DEPLOYMENT.md`); Boot/frontend patch cadence; lockfiles.
- **Backup/restore & rollback:** see `DEPLOYMENT.md` runbook outlines
  (encrypted backups, restore drills are TODO).
- **Data-subject rights:** export/correction/deletion/retention/legal-hold
  workflows are policy + feature TODOs (master §9); payroll/audit records
  follow statutory retention, never hard-deleted by user action.

---

*Cross-references: auth contracts `docs/modules/auth.md` §4/§6 · payroll
gates/risks `docs/modules/payroll.md` · Razorpay `docs/modules/billing.md` +
`INTEGRATIONS.md` · documents/storage `docs/modules/documents.md` ·
platform roles/guards `docs/modules/platform-admin.md` · status tracker
`docs/TASKS.md` (Phase 1).*
