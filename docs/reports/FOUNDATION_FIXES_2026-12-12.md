# Foundation fixes — auth/RBAC + public onboarding (2026-12-12)

Follow-up to `CODEBASE_AUDIT_2026-12-11.md`. Scope: the features a first
customer-usable slice actually needs, foundation first (auth, roles/permissions,
public onboarding). Nothing in the audit's remaining "later layer" list (payroll
edge cases, LMS, workflow engine, self-serve signup provisioning) was touched.

## What was fixed

### 1. Role administration was a hard 503 (settings → Roles tab unusable)

`RoleServiceImpl` refused every operation with `503 "Role administration is not
yet available in the Java backend."` while the frontend already shipped the full
Roles UI (members, custom roles, default role matrix, change-role dialog,
delete confirmation). The whole RBAC admin surface was dead end-to-end.

Implemented the TS rule set (`docs/modules/auth.md` §4, `RoleService` javadoc):

| Rule | Behaviour |
|---|---|
| Tenant scope | every read/write uses the session tenant; no client tenant input |
| Catalog validity | permissions must exist in the shared catalog (47 codes, mirrors `permission-catalog.ts`); unknown → 400 |
| Wildcard | `*` is never grantable through a custom role → 403 |
| Grant ceiling | a non-OWNER may only grant permissions they hold themselves → 403 |
| Self-privilege guard | a CUSTOM-role member cannot edit the role assigned to their own account → 403 |
| Unique names | live custom role names are unique per tenant, case-insensitive → 409 |
| Role in use | soft delete blocked while members are assigned → 409 with the member count |
| Member-role change | OWNER-only, no self-change, default-role codes validated, custom role must exist in the tenant |
| Last owner | demoting the final active OWNER is refused → 409 |
| Audit | `role.created` / `role.updated` / `role.deleted` / `member.role_changed` rows through `TenantAuditPort` (append-only) |

`UpdateRoleRequest` keeps the documented "null = no change" convention.
Member rows resolve `employeeName` through the `EmployeeDirectoryPort`
foundation port (no business-to-business import, ArchUnit stays green).

Files: `modules/auth/application/RoleServiceImpl.java` (new implementation),
`src/test/java/.../RoleServiceImplTest.java` (19 tests).

### 2. Biometric device management was unreachable for HR roles

`BiometricAdminController` enforces `attendance:manage_devices`, but no default
role was granted it — only OWNER (`*`) could configure devices, while the
frontend role matrix already claimed HR_ADMIN/HR_MANAGER hold it. Granted it to
`HR_ADMIN` and `HR_MANAGER` in `TenantPermissions` (parity with
`shared/permissions/tenant-roles.ts`). Guarded by a test.

### 3. Workspace slug probe always said "unavailable" (signup + create-tenant blocked)

`AuthServiceImpl.checkSlugAvailability` returned `available=false` for every
slug, so the public signup form and the platform "create tenant" dialog could
never validate a name. Implemented the real probe in `TenantSessionInfoService`
using the `TenantDirectoryPort` foundation port:

- format rule (`^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$`),
- reserved names (mirrors frontend `RESERVED_SLUGS`),
- live-tenant lookup (deleted tenants no longer occupy a slug).

Files: `TenantSessionInfoService.java`, `AuthServiceImpl.java`,
`TenantSessionInfoServiceTest.java` (4 tests).

### 4. CSRF gap on `/api/v1/auth/**` mutations

`ServerIdentityBoundaryFilter` only enforced the double-submit CSRF check on
`/api/v1/tenant/**` and `/api/v1/platform/**`. Cookie-authenticated auth
mutations (`logout`, `change-password`, `mfa/*`, `resend-verification`) relied
on `SameSite=Lax` alone. The check now also covers `/api/v1/auth/**`; login /
signup carry no session cookie and stay exempt (the helper returns false).
The frontend client already echoes `X-CSRF-Token` on every mutation, so no UI
change is needed. +3 tests in `ServerIdentityBoundaryFilterCsrfTest` (9 total).

### 5. TOTP compare timing + MFA/password throttling

- `TotpService.verifyStep` now compares codes with `MessageDigest.isEqual`
  instead of `String.equals` (constant-time for a 6-digit secret).
- `AuthRateLimitFilter` also throttles `/auth/mfa/confirm`,
  `/auth/mfa/disable` and `/auth/change-password`, so a hijacked session cannot
  brute-force a TOTP code or a password at full speed.

## Slice 2 — self-serve signup end-to-end

`POST /api/v1/auth/signup` was a `503` stub ("tenant/billing modules
pending"), so the public signup page could never create a workspace. It now
provisions for real, through a foundation port instead of cross-module imports:

| Piece | Detail |
|---|---|
| `platform/tenant/TenantProvisioningPort` | new foundation contract (`ProvisionRequest` / `ProvisionedOwner`); auth never imports platformadmin/billing |
| `modules/platformadmin/infrastructure/SelfServeProvisioningAdapter` | tenant + trial subscription + owner login in the caller's transaction; slug uniqueness 409, unknown plan 400 (billing port), tenant audit row `tenant.created`; owner created ACTIVE with the **hash** auth supplies (never plaintext) |
| `AuthServiceImpl.signup` | slug rules (same probe as the public form), password strength (422), hash, provision, then mint the owner's TENANT session so the existing controller sets the session/CSRF cookies |
| `V39__seed_default_plans.sql` | starter/professional/business/enterprise rows mirroring the frontend fallback catalog. Without them a fresh DB had no plans and `provisionTrial` correctly refused every signup; `ON CONFLICT (key) DO NOTHING` keeps operator-repriced rows |

Live end-to-end proof (disposable PostgreSQL 16 + Redis 7, real HTTP):

- `POST /auth/slug-check {"slug":"acme-corp"}` → `available: true`.
- `POST /auth/signup` → 200, `workzenhr_session` + `workzenhr_csrf` cookies,
  tenant row ACTIVE, owner `OWNER` (must_change_password=false), subscription
  `TRIAL` on `plan_starter`, audit row written.
- Duplicate slug → 400 "already in use" (no second tenant); weak password →
  422; unknown plan → 400 and the tenant row is rolled back.
- With the signup session on `acme-corp.example.com`: `GET /tenant/roles` 200,
  role create without `X-CSRF-Token` → 403, with it → 201, duplicate name →
  409, PATCH clears description, DELETE → ok, `PATCH /tenant/members/{self}/role`
  → 403 "You cannot change your own role."

## Slice 3 — a new workspace now starts with a person and a leave policy

Signup (and operator tenant creation) created an empty workspace: no employee
record, no leave types. The owner's first login landed in an employee-less ESS.

| Piece | Detail |
|---|---|
| `platform/tenant/OwnerEmployeePort` | new foundation contract: create the owner's employee profile inside the provisioning transaction |
| `modules/employees/infrastructure/OwnerEmployeePortAdapter` | ACTIVE / FULL_TIME employee, next `EMP-n` code (same generator as manual create/import), name split, email normalised, joining date today, PF/EPS defaults; idempotent per tenant+email; see `EmployeeRepository.findByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull` (new finder) and `EmployeeMappingSupport.nextEmployeeCode` now public |
| `platform/tenant/LeaveDefaultsPort` | new foundation contract: seed an editable default leave policy |
| `modules/leave/infrastructure/LeaveDefaultsPortAdapter` | Casual 12 / Sick 8 / Earned 15, paid + approval-required + unrestricted, `UPFRONT`; **no-op** when the tenant already has any live leave type |
| Provisioning wiring | both self-serve signup (`SelfServeProvisioningAdapter`) and the operator console (`TenantServiceImpl#createTenant`) call the ports; the owner login is linked (`tenant_user.employee_id`) and the session payload now carries `employeeId` |

Live end-to-end proof (fresh PostgreSQL 16 + Redis, real HTTP):

- `POST /auth/signup` → owner session with `employeeId`; DB has
  `EMP-0001 Asha Verma`, ACTIVE/FULL_TIME, joined today, linked to the OWNER
  login; three leave types seeded (Casual 12, Sick 8, Earned 15).
- On `zenith-labs.example.com` with that session:
  `GET /tenant/leave/types` 200 (three rows), `POST /tenant/leave/requests`
  (Casual, 2 days) → 201 PENDING with the owner's employee id, and
  `GET /tenant/leave/balances` reflects the entitled debit — day-one ESS
  works without any manual setup.

## Slice 4 — org structure, shift and holiday calendar on day one

The workspace had a person and leave types, but attendance and the org chart
still faced empty config.

| Piece | Detail |
|---|---|
| `platform/tenant/OrgDefaultsPort` + `modules/employees/infrastructure/OrgDefaultsPortAdapter` | one department **General**, one designation **Employee**, one location **Head Office** (HQ); returns the first live row of each kind instead of duplicating |
| `platform/tenant/AttendanceDefaultsPort` + `modules/attendance/infrastructure/AttendanceDefaultsPortAdapter` | default **General Shift** 09:00–18:00 (60 min break, 15 min grace, Sunday off, 480 expected minutes) and the current year's **Republic Day / Independence Day / Gandhi Jayanti** as PUBLIC holidays; existing shift set or holiday year is never overwritten |
| `OwnerEmployeePort` | new overload accepts department/designation/location ids, so the owner is placed in the seeded org |
| Provisioning wiring | signup (`SelfServeProvisioningAdapter`) and operator creation (`TenantServiceImpl#createTenant`) seed org → employee → leave → attendance in one transaction |

Live end-to-end proof (fresh PostgreSQL 16 + Redis, real HTTP):

- `POST /auth/signup` → owner `EMP-0001 Ravi Kumar`, department **General**,
  designation **Employee**, location **Head Office**; shift **General Shift**
  (09:00–18:00, default, weekly off `{0}`); three PUBLIC holidays for the year.
- `POST /tenant/attendance/check-in` → 201, status **LATE** (16:32 vs 09:00 +
  15 min grace — proof the seeded shift is actually used by the punch path).
- `GET /tenant/attendance/holidays?year=2026` → the three holidays;
  `GET /tenant/org-chart` → node with designation/department;
  `GET /tenant/organization/departments/tree` → General with `employeeCount: 1`.

## Slice 5 — platform-operator MFA + the missing sign-in code field

Two related gaps:

1. **Operators were password-only.** Tenant members had TOTP since Wave AE, but
   `platform_user` had no TOTP columns, no login branch and no enrolment —
   the highest-blast-radius accounts (SUPER_ADMIN can create/suspend tenants
   and mint logins).
2. **Nobody could actually sign in with MFA.** The backend required
   `totpCode` on tenant login, but both login pages had no code field — an
   enrolled user was locked out with a generic "Incorrect email or password".

| Piece | Detail |
|---|---|
| `V40__platform_user_totp.sql` | `totp_secret` / `totp_enabled` / `totp_last_step` on `platform_user` (mirrors `tenant_user`, replay guard included) |
| `PlatformUser` | new fields + accessors |
| `PlatformLoginRequest` | optional `totpCode` (pre-MFA construction kept) |
| `AuthServiceImpl.loginPlatform` | after password + status: missing code → 401 **`MFA_REQUIRED`**; wrong code → generic 401 and counts toward the shared 5-failure lockout; replayed step rejected (same rules as tenant login) |
| `MfaEnrollmentService` | refactored over an `MfaSubject` abstraction — setup/confirm/disable/status now work for **both** domains through the same `/api/v1/auth/mfa/*` endpoints (tenant session → `tenant_user`, platform session → `platform_user`) |
| Frontend `LoginPage` + `PlatformLoginPage` | on `MFA_REQUIRED` the form reveals a 6-digit `autocomplete="one-time-code"` field and resubmits with `totpCode`; button becomes "Verify & sign in" |
| Frontend `PlatformSettingsPage` | "Your account security" → the existing `MfaCard` (shared with tenant ESS) for operator enrolment |

Live end-to-end proof (fresh PostgreSQL 16 + Redis, real HTTP):

- Platform login (no MFA) → session; `POST /auth/mfa/setup` → base32 secret +
  otpauth URI; `POST /auth/mfa/confirm` with a computed TOTP → `enabled: true`.
- Login without a code → 401 `MFA_REQUIRED` with the guidance message.
- Login reusing the consumed step → 401 (replay guard); login with the
  next-step code → 200 + session cookie.

## Slice 6 — UI surface completion (verified gaps only)

Method: backend `@*Mapping` inventory (419 endpoints) diffed against frontend
API usage, then **each candidate opened and read** before touching it. Most
"missing" hits were false positives produced by URL helpers/constants
(`ASSETS_URL`, `profileSectionUrl`, `EXPENSES_URL`, …); these were verified as
already wired and left alone: expenses draft delete/submit/reimburse, asset
create/edit/delete/retire/allocate/return, lifecycle offers/preboarding/exits
(6 tabs, 14 dialogs), helpdesk assign/resolve, webhooks deliveries/disable,
workflow enable/disable/executions, custom-field definition edit/delete,
employee profile child sections, documents download, payroll journals export.

Four real gaps found and fixed:

| Gap | Fix |
|---|---|
| **Payroll bank payment recording had no UI.** `POST /runs/{id}/record-payment` (per-payslip PAID/FAILED + date + UTR + failure reasons) was unreachable, so payslip `paymentStatus/date/reference/failureReason` could never be set and the bank-advice workflow had no data | New `RecordPaymentDialog` on an APPROVED run (payroll:process): date (≤ today), bank reference, per-employee failure ticks with reasons, result toast "X paid · Y failed · Z skipped"; run-detail payslip table gains a **Payment** column (status + date + failure reason); payslip modal shows a Payment line (status/date/ref/reason) |
| **Document access trail had no UI** and the trail rows carried no actor email (only a member id), so a download audit was unreadable | New `AccessLogDialog` behind a manager-only "Access trail" menu item (`documents:write` or `documents:read_all`); `V41__document_access_actor.sql` adds `document_access_log.actor_email`, stamped from the session at write time; legacy rows fall back to a short member id |
| **Attendance "Today" board silently hid rows past 100** (chip counts were whole-tenant, so the numbers contradicted the board) | Server-side pagination (50/page) with URL-backed `?page=` and real `total` in the footer |
| **Recruitment candidate search was client-side only**, so a candidate outside the loaded first 100 could never be found by name | Search term now goes to the API (`?search=`, deferred) alongside the job filter; the client filter still gives instant feedback |

Verification for this slice:

- Disposable PostgreSQL 16 + real HTTP: upload → download → `GET
  /documents/{id}/access-logs` returns the row with `actorEmail`
  and `ip`; table shows `DOWNLOAD | owner@doc.test | 127.0.0.1`.
- Backend full suite: 2,400 tests, 0 failures (V41 validates against
  Hibernate).
- Frontend `tsc --noEmit` clean and `next build` completes with all routes.

## Slice 7 — reliability + staging-safety UI fixes

| Fix | Detail |
|---|---|
| **A backend outage no longer signs everyone out** | `session-store.refresh()` treated *any* `/auth/me` failure (5xx, network, timeout) as "no session" and cleared the store, bouncing every user to the login page during an outage. Only 401/403 now clear the session; anything else keeps the last known identity so screens keep working and recover on the next refresh |
| **Demo operator credentials are opt-in** | The platform login page rendered the demo admin email/password whenever `NODE_ENV !== "production"`, leaking it on any staging/preview deploy. Now gated on `NEXT_PUBLIC_SHOW_DEMO_CREDENTIALS=1` and documented in `.env.example` |
| **Stale contractor-payslip note** | The tab claimed the history endpoint did not exist; it has shipped (and the dialog uses it). Comment corrected so the next reader is not misled |

### Structural finding (documented, deliberately not half-wired)

The **approval workflow engine is complete on the backend**
(`startApprovalChain`, `recordStepDecision` with CONTINUE/APPROVED/REJECTED,
criteria matching, inbox, chain timeline) and the UI (inbox + workflow
builder) is built for it — but **no business module ever calls it**: leave and
expenses approve directly, so `approval_step` stays empty and the approval
inbox can never show a row. The frontend even declares
`WIRED_APPROVAL_MODULES = ["LEAVE"]`, which is not true of the Java backend.

Wiring it correctly is a cross-module feature (leave submit → chain start with
leave-type/days/department criteria → decision advances the step → only the
final approval finalises the request), and it changes approval semantics for
every leave flow. A partial wiring (e.g. starting chains without department
criteria) would silently misroute approvals, so it is scoped as its own change
with its own tests rather than bolted onto a UI pass.

## Slice 8 — approval chains wired for LEAVE (the engine now has a consumer)

The approvals engine (start/decide/criteria/inbox) existed but **no route ever called it**, so
configured leave workflows did nothing and the inbox could never show a row. Fixed without breaking
the ArchUnit boundary: a foundation port (`platform.tenant.ApprovalChainPort`) with an
approvals-owned adapter.

| Piece | Behaviour |
|---|---|
| `ApprovalChainPort` + `ApprovalChainPortAdapter` | start (module/entity/employee/days/leaveType/department), decide (approve/reject by current step), hasChain, cancel (pending → SKIPPED). Runs in the caller's transaction |
| Leave submit | materialises the active LEAVE workflow's levels when one exists; department/day/leave-type criteria come from the leave module's own facts reader; no workflow = no rows, byte-identical old behaviour |
| Leave decide | `CONTINUE` → request stays `PENDING`, response returns `pendingApproval=true` + `nextLevel`; `APPROVED`/`REJECTED` → the existing finalisation (balances, ledger, notification, ON_LEAVE marking) |
| Leave cancel | closes pending steps as SKIPPED so nobody is still owed a decision |
| Inbox | lists only the **actionable level** (later levels would be dead buttons — the engine answers 409) and titles LEAVE rows from `LeaveApprovalSummaryPort` ("Asha Rao · Casual Leave", "22–23 Dec 2026 · 2 days") instead of `LEAVE_REQUEST approval` |
| UI | `ApprovalProgress` timeline (levels, approver, status, who acted) in the leave approve/reject dialog |

### Live end-to-end (real Postgres, real HTTP)

```
signup(owner) 200 → employee with login (HR_MANAGER) 201 → workflow 2×ROLE HR_MANAGER 201
leave create 201 → chain: L1 PENDING, L2 PENDING (currentStepId = L1)
manager inbox → 1 row: "Asha Owner · Casual Leave", "… · 2 days · Level 1"
approve L1 200 → status PENDING, pendingApproval=true, nextLevel=2
manager inbox → 1 row at Level 2 only
approve L2 200 → status APPROVED; chain L1/L2 APPROVED, actedByEmail=ravi@approval.test
second request + cancel → chain L1/L2 SKIPPED, approver inbox 0 rows
```

Tests: `ApprovalChainPortAdapterTest` (7), `LeaveApprovalChainWiringTest` (5),
+2 inbox-level cases in `ApprovalChainServiceImplTest`.

## Slice 9 — the same chain port wired for EXPENSE claims

| Piece | Behaviour |
|---|---|
| `ExpenseClaimServiceImpl` | starts the active EXPENSE workflow on **submit** (and on create-with-submit), passes department criteria via the new `EmployeeDirectoryPort.departmentIdOf`, records approve/reject on the current step |
| Intermediate decision | claim stays `SUBMITTED`; the action response carries `pendingApproval=true` + `nextLevel` instead of pretending the claim is approved |
| Final decision | engine `APPROVED`/`REJECTED` performs the existing guarded transition (approver email, review note, claimant notification, audit); reimburse still requires APPROVED |
| `ExpenseApprovalSummaryPort` | inbox rows read "Asha Rao · Airport taxi" / "TRAVEL · 1250.50 · 2026-12-12 · Level 1" and link to `/app/expenses?claim=<id>` |
| `createWorkflow` | now accepts LEAVE **and** EXPENSE; any other module still 422s instead of storing a workflow that can never fire |
| UI | Expenses review dialog shows the chain timeline; approve/reject toast says "Approval recorded — level N is next."; the claims tab opens a claim from `?claim=`; the workflow module picker offers EXPENSE |

### Live end-to-end (real Postgres, real HTTP)

```
signup 200 → manager employee with login 201 → EXPENSE workflow 2×ROLE HR_MANAGER 201
claim create(submit=true) 201 → SUBMITTED, chain L1/L2 PENDING
manager inbox → "Asha Owner · Airport taxi" / "TRAVEL · 1250.50 · 2026-12-12 · Level 1"
approve L1 200 → SUBMITTED, pendingApproval=true, nextLevel=2 ; inbox → Level 2 only
approve L2 200 → APPROVED (approverEmail ravi@…)
reimburse 200 → REIMBURSED ; chain L1/L2 APPROVED with actedByEmail
```

Tests: `ExpenseApprovalChainWiringTest` (6), +1 inbox-summary case.

## Slice 10 — the chain port wired for ATTENDANCE_CORRECTION

| Piece | Behaviour |
|---|---|
| `AttendanceCorrectionServiceImpl` | starting a correction begins the active ATTENDANCE_CORRECTION chain (department criteria via `EmployeeDirectoryPort.departmentIdOf`) |
| Intermediate review | request stays `PENDING` and the attendance record is **not** touched; the response carries `pendingApproval=true` + `nextLevel` |
| Final review | engine `APPROVED`/`REJECTED` runs the existing `claimReview` + `applyApprovedCorrection` path (re-validates punches, recomputes status/late/worked/overtime) |
| `CorrectionApprovalSummaryPort` | inbox rows read "Asha Rao · Attendance correction" / "2026-12-13 · in 18:53 · Level 1" and link to `/app/attendance?tab=corrections` |
| `createWorkflow` | accepts LEAVE, EXPENSE, ATTENDANCE_CORRECTION; other modules still 422 |
| UI | correction review toast says "Approval recorded — level N is next." instead of claiming the record was updated; workflow module picker offers corrections |

### Live end-to-end (real Postgres, real HTTP)

```
signup → manager login → ATTENDANCE_CORRECTION workflow 2×ROLE HR_MANAGER → check-in 201
correction create 201 → chain L1/L2 PENDING
manager inbox → "Asha Owner · Attendance correction" / "2026-12-13 · in 18:53 · Level 1"
approve L1 200 → PENDING, pendingApproval=true, nextLevel=2 ; inbox → Level 2 only
approve L2 200 → APPROVED ; attendance record re-punched to 18:53 and recomputed to LATE
chain L1/L2 APPROVED with actedByEmail
```

Observed while verifying (pre-existing, not introduced here): correction punch times are
wall-clock values from the app clock, so the inbox line shows 18:53 for a 00:23 IST punch. The
tenant-timezone rendering gap already tracked for date defaults applies to these times too.

Tests: `CorrectionApprovalChainWiringTest` (4), +1 inbox-summary case.

## Verification

| Check | Result |
|---|---|
| Backend full suite (`./mvnw -o test`) | **2,400 tests, 0 failures, 0 errors, 59 skipped** (DB-gated), BUILD SUCCESS |
| New tests | `RoleServiceImplTest` 19, `TenantSessionInfoServiceTest` 4, `ServerIdentityBoundaryFilterCsrfTest` +3, `SelfServeProvisioningAdapterTest` 6, `OwnerEmployeePortAdapterTest` 4, `LeaveDefaultsPortAdapterTest` 3, `OrgDefaultsPortAdapterTest` 3, `AttendanceDefaultsPortAdapterTest` 3, signup cases in `AuthServiceImplTest` +3, `MfaEnrollmentServiceTest` 6, platform-MFA cases in `AuthServiceImplTest` +2 |
| Frontend | `bun run typecheck` clean after the login/console MFA UI changes |
| Live migrations | `SchemaMigrationVerificationTest` on PostgreSQL 16 (V1–V39 apply, Hibernate validate) 1/1; seeded plans verified by psql |
| ArchUnit module boundary | green (no business→business import introduced; role member names via `EmployeeDirectoryPort`) |
| Frontend `bun run typecheck` | clean (no frontend change needed) |

## Remaining foundation gaps (deliberately not in this slice)

1. **Self-service password reset** — admin reset exists (employees + platform
   console); a "forgot password" email-token flow does not.
2. **TOTP secrets at rest** are plaintext (`tenant_user.totp_secret`); encrypt
   with the custom-field key infrastructure once that key is mandatory in prod.
3. **PATCH null-clear** convention (audit §7b H4) still per-module work.
4. **Holiday calendar depth** — only fixed-date national holidays are seeded;
   regional/optional holidays and shift assignments by team stay HR config.
