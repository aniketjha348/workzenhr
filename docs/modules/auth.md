# auth module — Java port contract

Foundation module: login / session / identity. Every other module will
resolve the signed-in user through the contract in §4 — treat it as stable.

Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok.
Packages: `com.workzenhr.modules.auth.{api,application,domain,infrastructure}`.
Imports are limited to `java.*`, `jakarta.*`, `org.springframework.*`,
`com.workzenhr.common.*`, `com.workzenhr.modules.auth.*` (no other module packages).

## 1. Source files read (D:\hrms, read-only)

Routes / API (thin stubs in `src/app/api/v1/auth/*` re-export these):
- `src/modules/auth/api/auth/{login,logout,me,signup,slug-check,workspace,change-password,platform-login,razorpay-order}/route.ts`
- `src/modules/auth/api/roles/route.ts`, `src/modules/auth/api/roles/[id]/route.ts`,
  `src/modules/auth/api/members/[userId]/role/route.ts` (real paths under
  `/api/v1/tenant/*`, see §3)
- App stubs verified: `src/app/api/v1/auth/*/route.ts`,
  `src/app/api/v1/tenant/roles/{route,[id]/route}.ts`,
  `src/app/api/v1/tenant/members/[userId]/role/route.ts`

Services:
- `services/session-context.server.ts` (TenantContext/PlatformContext,
  require* gates), `session.service.server.ts` (getMePayloads),
  `session-lifecycle.server.ts` (DB sessions, cookies, revoke),
  `session-token.server.ts` (HMAC token), `session-password.server.ts`
  (scrypt hash/verify, strength, temp password), `session-payload.server.ts`
- `services/tenant-login.service.server.ts`, `platform-login.service.server.ts`,
  `signup.service.server.ts`, `change-password.service.server.ts`,
  `workspace.service.server.ts`, `razorpay-order.service.server.ts`,
  `member-role.service.server.ts`
- `services/tenant-provisioning.server.ts` + `tenant-provision-create.service.server.ts`
  + `tenant-provisioning-helpers.server.ts` + `tenant-slug.server.ts`
  (slug rules, provisioning transaction — implementation scope, not ported)
- `services/session-store.client.ts` (CLIENT part: Zustand store — stays
  frontend; its `/auth/me` + `/auth/logout` calls define the consumer contract)
- `repositories/member.repository.server.ts`
- `validators/auth.schema.ts`, `validators/member.schema.ts`
- `types.ts` (TenantSessionPayload / PlatformSessionPayload / MePayload / TenantInfo),
  `index.ts`

UI call sites (frontend contract check):
- `ui/LoginPage.tsx` (`POST /auth/login`, `GET /auth/workspace?slug=`),
  `ui/PlatformLoginPage.tsx` (`POST /auth/platform-login`),
  `ui/SignupPage.tsx` (`POST /auth/signup`, `POST /auth/slug-check`),
  `ui/ChangePasswordScreen.tsx` (`POST /auth/change-password`),
  `settings/ui/sections/ChangeRoleDialog.tsx` (`PATCH /tenant/members/{id}/role`)

Prisma models (`prisma/schema.prisma`): `TenantUser`, `PlatformUser`,
`TenantRole`, `Session` (auth-owned). `Tenant`, `Plan`, `Subscription`/
`SubscriptionSnapshot`, `Employee`, audit/payment models are owned by other
modules and are NOT entities here (see §5).

## 2. Models → entities

Prisma ids are `String @id @default(cuid())` → Java `String` +
`@GeneratedValue(UUID)` (cuid format is not reproduced; id generation is a
migration decision, see §6). Prisma has no `@@map`, so `@Table` names are the
snake_case port convention (`tenant_user` …), not the current Postgres table
names (`TenantUser` …) — the schema migration must reconcile this.
Dates are `LocalDateTime` (Prisma `DateTime`); booleans are `Boolean`.
Role/status/userType stayed plain `String` codes (verbatim TS values).

| Prisma model | Entity | Table | Key fields / notes |
|---|---|---|---|
| `TenantUser` | `domain/TenantUser` | `tenant_user` | `tenantId` (plain column, no Tenant relation), `email`, `passwordHash`, `role` (OWNER\|HR_ADMIN\|…\|CUSTOM), `customRoleId`, `status` (INVITED\|ACTIVE\|DISABLED), `mustChangePassword`, `emailVerified`, `emailVerificationDelivered` (DB column `email_verification_delivered`; monotonic: the transport accepted a verification mail), `employeeId` unique plain ref to employees module (no JPA relation), `lastLoginAt`, soft delete. Unique `(tenant_id, email)`. |
| `PlatformUser` | `domain/PlatformUser` | `platform_user` | no `tenantId`; `role` (SUPER_ADMIN\|OPERATIONS\|SUPPORT), `status` (ACTIVE\|DISABLED), unique `email`. |
| `TenantRole` | `domain/TenantRole` | `tenant_role` | `tenantId`, `name`, `description`, `permissions` = JSON string[] as TEXT (TS parses at use site). Prisma uniqueness of name is a partial index `WHERE deletedAt IS NULL` — migration-level only. |
| `Session` | `domain/Session` | `session` | `userType` PLATFORM\|TENANT, `userId`, nullable `tenantId`/`role`, `expiresAt`, `revokedAt`, `userAgent`, `ip`. Indexes mirror Prisma `@@index`es. |

Repositories (`infrastructure/`, one per entity, soft-delete-aware derived
queries): `TenantUserRepository` (login lookup, member reads, employeeId
lookup, members-by-tenant, custom-role-in-use count, last-owner count),
`PlatformUserRepository` (by email), `TenantRoleRepository` (by tenant
ordered by name, by id+tenant), `SessionRepository` (live-by-id,
live-by-id+userType, live sessions of a user for the password-change sweep).

## 3. Endpoints (14)

Controllers delegate to application interfaces and return
`ApiResponse<T>`. No implementations yet.

| # | Method & path | TS route | Java controller method | Returns (`data`) |
|---|---|---|---|---|
| 1 | `POST /api/v1/auth/login` | `auth/api/auth/login` | `AuthController.loginTenant` | `TenantSessionResponse`; optional second factors: `totpCode` (enrolled authenticator, always wins) or `emailOtpCode` when the platform admin enabled `emailOtpLogin` - the first code-less call returns 401 `EMAIL_OTP_REQUIRED` after mailing a 6-digit code |
| 2 | `POST /api/v1/auth/platform-login` | `auth/api/auth/platform-login` | `AuthController.loginPlatform` | `PlatformSessionResponse` |
| 3 | `POST /api/v1/auth/signup` | `auth/api/auth/signup` | `AuthController.signup` | `TenantSessionResponse` |
| 4 | `POST /api/v1/auth/logout` | `auth/api/auth/logout` | `AuthController.logout` | `LogoutResponse` |
| 5 | `GET /api/v1/auth/me` | `auth/api/auth/me` | `AuthController.me` | `MeResponse` |
| 6 | `POST /api/v1/auth/slug-check` | `auth/api/auth/slug-check` | `AuthController.slugCheck` | `SlugCheckResponse` |
| 7 | `GET /api/v1/auth/workspace?slug=` | `auth/api/auth/workspace` | `AuthController.workspace` | `WorkspaceResponse` |
| 8 | `POST /api/v1/auth/change-password` | `auth/api/auth/change-password` | `AuthController.changePassword` | `ChangePasswordResponse` |
| 9 | `POST /api/v1/auth/razorpay-order` | `auth/api/auth/razorpay-order` | `RazorpayOrderController#createRazorpaySignupOrder` (billing module; the auth controller's duplicate mapping was removed in Wave F — the route must stay single-owner) | `RazorpaySignupOrderResponseDTO` |
| 10 | `GET /api/v1/tenant/roles` | `auth/api/roles` GET | `TenantRoleController.listRoles` | `RolesResponse` |
| 11 | `POST /api/v1/tenant/roles` | `auth/api/roles` POST | `TenantRoleController.createRole` | `RoleResponse` (201) |
| 12 | `PATCH /api/v1/tenant/roles/{id}` | `auth/api/roles/[id]` PATCH | `TenantRoleController.updateRole` | `RoleResponse` |
| 13 | `DELETE /api/v1/tenant/roles/{id}` | `auth/api/roles/[id]` DELETE | `TenantRoleController.deleteRole` | `DeleteRoleResponse` |
| 14 | `PATCH /api/v1/tenant/members/{userId}/role` | `auth/api/members/[userId]/role` PATCH | `MemberRoleController.changeMemberRole` | `MemberRoleChangeResponse` |

Rows 10–14 keep their real `/api/v1/tenant/*` paths even though the module
is auth (TS stubs place them there; the settings UI calls them there).

## 4. Service interfaces — the session / current-user contract ★

### `CurrentUserProvider` (`application/CurrentUserProvider.java`) — consume this

This is the foundation contract other modules build on. It ports TS
`getTenantContext` / `getPlatformContext` / `requireTenantContext` /
`requirePlatformContext` / `requireEmployeeId` from
`session-context.server.ts`:

```java
Optional<CurrentUser> currentTenantUser();
Optional<CurrentUser> currentPlatformUser();
CurrentUser requireTenantUser();                 // + requireTenantUser(String permission)
CurrentUser requirePlatformUser();               // + requirePlatformUser(String minRole)
Optional<String> currentTenantId();              // session-bound, never from request
List<String> currentPermissions();               // tenant permissions, empty when signed out
boolean hasPermission(String permission);       // "*" counts as holding everything
String requireEmployeeId();                      // ESS: linked employee profile required
```

`CurrentUser` record: `userId, tenantId (null for platform), email, name
(display-only, nullable), role, status, employeeId (nullable), 
mustChangePassword, permissions (resolved codes, empty for platform), 
scope (SessionScope TENANT|PLATFORM)`.

Semantics implementations must preserve: only ACTIVE non-deleted accounts
resolve; tenant logins linked to EXITED/soft-deleted employees resolve to
nothing; `require*` throws `BusinessException` when unauthenticated, when
`mustChangePassword` is set, or when permission/min-role is missing. The TS
subscription-expiry / tenant-suspended / plan-module gates inside
`requireTenantContext` are NOT on this interface (they need billing/tenant
data — impl TODO, §6) — modules must not assume they are enforced here yet.

### Other application interfaces

- `SessionService` — `getMe()` (both domains), `logout(SessionScope)`,
  `currentSessionId(SessionScope)`. Port of `session.service.server.ts` +
  lifecycle helpers. A browser may hold tenant + platform sessions at once;
  domains never mix; logging out of one keeps the other.
- `AuthService` — `loginTenant/loginPlatform(request, AuthAttemptContext)`,
  `signup(request, AuthAttemptContext)`, `changePassword(request)`,
  `checkSlugAvailability(request)`, `resolveWorkspace(slug)`,
  `createRazorpayOrder(request)`. `AuthAttemptContext(host, ip, userAgent)`
  carries the TS route-derived facts (host drives slug/surface binding;
  ip/userAgent feed rate-limit/lockout and the session row).
- `RoleService` — `listRoles/createRole/updateRole/deleteRole(actor, …)` and
  `changeMemberRole(actor, userId, request)`. Actor is the resolved caller
  (controllers call `requireTenantUser("roles:manage")`), mirroring TS
  `MemberRoleActorContext`. **Implemented 2026-12-12** (`RoleServiceImpl`):
  catalog validity, grant ceiling, wildcard rejection, self-role edit guard,
  unique names, role-in-use delete block, OWNER-only member changes with
  self-change/last-owner guards, tenant-audit writes; member employee names via
  `EmployeeDirectoryPort`. See `docs/reports/FOUNDATION_FIXES_2026-12-12.md`.
- `checkSlugAvailability` — **implemented 2026-12-12**: format + reserved-name
  rules mirrored from the frontend constants and a `TenantDirectoryPort`
  lookup, in `TenantSessionInfoService.slugAvailabilityError`.
- `signup` — **implemented 2026-12-12**: validates slug/password, hashes the
  password, provisions through the foundation `TenantProvisioningPort`
  (platformadmin adapter: tenant + trial subscription + owner login + audit),
  then mints the owner's tenant session. Default plan rows ship in
  `V39__seed_default_plans.sql`. The same provisioning transaction calls
  `OrgDefaultsPort` (General department / Employee designation / Head Office
  location), `OwnerEmployeePort` (owner employee profile, placed in those
  defaults), `LeaveDefaultsPort` (Casual/Sick/Earned leave types) and
  `AttendanceDefaultsPort` (General 09:00–18:00 shift + current-year national
  holidays), so the owner's session carries an `employeeId` and the workspace
  is usable on first login. See
  `docs/reports/FOUNDATION_FIXES_2026-12-12.md`.
- MFA — **platform operators included (V40)**: `platform_user` carries the same
  `totp_*` columns as `tenant_user`; `MfaEnrollmentService` enrols whichever
  domain owns the session, and `platform-login` answers `MFA_REQUIRED` when a
  code is missing (wrong/replayed codes count toward the shared lockout). Both
  login pages reveal the code field on that error.

DTO records (one public type per file, package `application`): requests
`TenantLoginRequest`, `PlatformLoginRequest`, `SignupRequest`,
`LogoutRequest`, `SlugCheckRequest`, `ChangePasswordRequest`,
`RazorpayOrderRequest`, `CreateRoleRequest`, `UpdateRoleRequest`,
`MemberRoleChangeRequest`; responses `TenantSessionResponse` (+
`TenantSessionUser`, `TenantInfoResponse`, `MaintenanceInfo`),
`PlatformSessionResponse` (+ `PlatformSessionUser`), `MeResponse`,
`SlugCheckResponse`, `WorkspaceResponse`, `ChangePasswordResponse`,
`LogoutResponse`, `RazorpayOrderResponse` (+ `RazorpayPlanInfo`),
`RolesResponse` (+ `DefaultRoleResponse`, `CustomRoleResponse`,
`MemberResponse`), `RoleResponse`, `DeleteRoleResponse`,
`MemberRoleChangeResponse`, plus `CurrentUser` and `AuthAttemptContext`.
Session DTO field-for-field mirrors `modules/auth/types.ts` (including
literal `userType` discriminators `"tenant"|"platform"|"none"`); date fields
in DTOs stay ISO strings as in TS. Request validation mirrors the Zod
schemas (`jakarta.validation`); password-strength and cross-field rules stay
service-side, as in TS.

## 5. Cross-module needs (TODO only — nothing imported)

- **tenant**: `Tenant` lookup by slug/id (login resolution, workspace
  branding, session tenant block), host-topology parsing (subdomain →
  slug/surface; custom-domain verification), RLS tenant binding, tenant
  suspension + maintenance settings, `TenantInfo` fields beyond the Tenant
  row (`planName/planKey/trialEndsAt` via subscription, `features`/
  `maintenance` via platform settings).
- **billing**: `Plan` pricing/paid-plan gate, `Subscription` +
  `SubscriptionSnapshot` entitlement (`planModules`, module gate), Razorpay
  client (`createOrder`, `publicKeyId`, configured-check). Signup also
  depends on full tenant provisioning (tenant + subscription + snapshot +
  owner employee + defaults/audit) — a multi-module transaction in TS.
- **employees**: linked `Employee` existence/status (EXITED/soft-deleted
  gates) and first/last name for session/member DTOs; `employeeId` is a
  plain String here.
- **platformadmin**: platform settings (`baseDomain`, `features`,
  `maintenance`) and platform audit writes; tenant audit writes on
  role/member changes.
- **common/infrastructure** (later waves): rate limiting + lockout,
  permission catalog + default-role definitions (TS `shared/permissions`,
  `shared/constants`), password/token/cookie mechanism (§6).
- **settings UI note**: rows 10–14 are called from the settings module UI
  (`/api/v1/tenant/roles`, `/api/v1/tenant/members/{id}/role`) but are
  implemented by auth, matching TS placement.

## 6. Risks / TODOs (decisions needed — no security logic invented here)

1. **Password hashing format.** TS uses scrypt `salt:hash` (hex) with a
   dummy-hash timing defence and a strength rule (≥8 chars, letter+digit).
   Java options (Spring Security BCrypt/Argon2) are incompatible with
   existing stored hashes — decide: custom scrypt verifier, or re-hash on
   first login / forced reset. Not decided here; `passwordHash` columns keep
   the raw TS format.
2. **Token/cookie mechanism.** TS: HMAC-signed stateless token referencing
   a revocable `Session` row, in separate httpOnly `mhr_tenant_session` /
   `mhr_platform_session` cookies (7-day, `sameSite=lax`). Java choice is
   open: Spring Security session cookies, JWT + DB-session hybrid, or other.
   Login/signup responses therefore carry no token field yet — cookie
   attach/clear on auth responses is controller/filter work once decided.
   `Session` entity + `SessionRepository` already model the revocable-row
   half either way.
3. **Host-surface binding.** TS binds tenant login/APIs to the tenant's own
   subdomain (or verified custom domain) and platform APIs to the operator
   subdomain, failing closed in production. Ports needs the tenant module's
   topology/settings before this can be enforced; `AuthAttemptContext.host`
   is the seam.
4. **Rate limit / lockout.** TS route layer: per-IP+email limits with
   source-scoped lockout keys (slug+IP+email tenant, platform:IP+email),
   dummy verification on unknown accounts — port with the infrastructure
   module; failure accounting order in TS login flows must be preserved.
5. **requireTenantContext gates.** Subscription-active, tenant-ACTIVE and
   plan-module gates from TS are deliberately absent from
   `CurrentUserProvider` until billing/tenant contracts exist — flagging so
   no module assumes them.
6. **UpdateRoleRequest null semantics.** TS PATCH distinguishes absent
   `description` (keep) from explicit `null` (clear); a Java record over
   JSON cannot distinguish them after binding. Convention chosen for roles:
   {@code name}/{@code permissions} absent = no change; {@code description}
   absent or blank = clear (the settings UI sends the full body on save, so
   the audit §7b H4 "null-clear silently keeps the old value" bug does not
   apply there).
7. **Id generation.** Prisma `cuid()` vs JPA `GenerationType.UUID` string
   ids: existing cuid rows stay valid IDs, but new-id format changes unless
   a cuid-compatible generator is adopted. Migration must also map
   PascalCase Prisma tables to the snake_case `@Table` names used here.
8. **Slug rules/constants.** Reserved slugs, `SLUG_REGEX`, default-role
   labels/permissions and `ROLE_LABELS` live in TS shared kernel. The Java
   side now mirrors them where they are enforced server-side
   (`TenantSessionInfoService` slug rules, `RoleServiceImpl` catalog + default
   role labels) — keep both lists in sync when a permission or reserved name
   is added.
9. **EXISTED/employee gates** in session resolution and login depend on the
   employees module contract (employmentStatus, deletedAt) — plain
   cross-module reads at implementation time.

## 7. Files written

- `domain/`: `TenantUser`, `PlatformUser`, `TenantRole`, `Session`, `SessionScope`
- `infrastructure/`: `TenantUserRepository`, `PlatformUserRepository`,
  `TenantRoleRepository`, `SessionRepository`
- `application/`: `CurrentUserProvider`, `SessionService`, `AuthService`,
  `RoleService` + 32 DTO records listed in §4
- `api/`: `AuthController` (9 methods), `TenantRoleController` (4),
  `MemberRoleController` (1)
- `docs/modules/auth.md` (this file)

## Mail outbox and invitation mail (Phase 3)

- `MailPort` stays synchronous: the application-facing bean is an
  `OutboxMailPort` wrapping the real `mailTransport` (SMTP or log-only). Only a
  transport `FAILED` result for non-credential mail is persisted to
  `mail_outbox` (V81) and retried by the `mail-outbox` worker with exponential
  backoff (5m doubling to a 6h cap, 8 attempts total). Each due row is claimed
  atomically (a 15-minute lease on `next_attempt_at`, same pattern as the
  webhook delivery outbox) before the SMTP call, so overlapping triggers or
  app replicas cannot double-send; a crashed worker's lease expires and the
  row is retried (at-least-once delivery). Email-verification and
  password-reset mail are never queued: their callers set delivery-aware flags
  only on a real `SENT`, and a bounce never sets them.
- `NOT_CONFIGURED`/`INVALID` sends are not retried (nothing to deliver until the
  deployment is fixed), and a failed enqueue never changes the transport result.
- Operator-created owners receive an `INVITATION` mail with the workspace login
  URL and the one-time temporary password; the password is never logged and a
  mail failure never fails workspace creation (the operator still gets it once
  in the response).
- Known gap: SES bounce/complaint handling needs a production SES identity and
  an SNS subscription; it is not wired yet.

## Session/device management

- `GET /api/v1/auth/sessions?scope=TENANT|PLATFORM` - the caller's own live
  sessions (current first, expired hidden, token hash never exposed).
- `DELETE /api/v1/auth/sessions/{id}?scope=...` - revoke one of the caller's
  sessions; another user's or another domain's session is a 404. Revoking the
  current session clears the request identity.
- `POST /api/v1/auth/sessions/revoke-others?scope=...` - revoke every other
  live session of the caller in that domain.
- The requested scope must match the caller's current session scope (403
  otherwise). The UI lives in My account > Sign-in & security > Sessions &
  devices.
