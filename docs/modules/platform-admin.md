# platform-admin module (Java port)

Java package: `com.workzenhr.platformadmin` (no hyphen). Layers: `api/`,
`application/` (services, implementations, DTO records), `domain/` (JPA entities),
`infrastructure/` (Spring Data repositories). The sections below preserve the original
TS→Java porting map; see "Phase 1 operator console (as implemented)" at the end for
what the running console currently exposes and its known gaps.
Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok.
Envelope: every controller returns `com.workzenhr.common.ApiResponse<T>` (`ok`/`fail`);
business-rule failures in the future impls use `com.workzenhr.common.BusinessException`.
Import boundary (hard rule): only `java.*`, `jakarta.*`, `org.springframework.*`,
`com.workzenhr.common.*`, `com.workzenhr.modules.platformadmin.*` — never other modules.

## Source files (TS, read-only in `D:\hrms`)

- Module: `src/modules/platform-admin/types.ts`, `index.ts`
- Routes: `src/modules/platform-admin/api/platform/{dashboard,monitoring,settings,audit-logs}/route.ts`,
  `.../tenants/route.ts`, `.../tenants/[id]/{route,activate,suspend,delete,restore,reset-admin}.ts`,
  `.../users/{route,[id]/route,[id]/reset-password/route}.ts`,
  `.../demo-requests/[id]/route.ts`, and public `api/public/demo-request/route.ts`
  (re-exported by the thin stubs under `src/app/api/v1/platform/**` and
  `src/app/api/v1/public/demo-request/route.ts`, which is how the real
  `/api/v1/platform/...` + `/api/v1/public/demo-request` paths are mounted).
- Services: `services/tenant.service.server.ts` (barrel) + `tenant-{dto,query,create,update,lifecycle,reset-admin}.service.server.ts`,
  `platform-user.service.server.ts`, `platform-settings.service.server.ts`,
  `platform-settings.server.ts` (settings cache/defaults),
  `platform-audit-log.service.server.ts`, `demo-request.service.server.ts`,
  `demo-request-retention.server.ts` (background job, not HTTP),
  `dashboard.service.server.ts`, `monitoring.service.server.ts`.
- Repositories: `repositories/{tenant,platform-user,platform-audit-log,demo-request}.repository.server.ts`.
- Validators: `validators/{tenant,platform-user,platform-settings,demo-request,audit-log}.schema.ts` (zod → jakarta.validation annotations on request DTOs; pagination defaults/clamps mirrored in controllers).
- UI call sites (contract check): `ui/{DashboardPage,MonitoringPage,TenantsPage,TenantDetailPage,TenantDetailTabs,TenantDetailDialogs,CreateTenantDialog,PlatformUsersPage,PlatformUserDialogs,PlatformSettingsPage,PlatformSettingsGeneralSections,PlatformSettingsAdvancedSections,AuditLogsPage,PlatformApp}.tsx`;
  marketing public form posts to `/api/v1/public/demo-request` (`src/modules/marketing/ui/DemoRequestPage.tsx`).
- Prisma models: `prisma/schema.prisma` — `Tenant`, `PlatformUser`, `PlatformSetting`,
  `PlatformAuditLog`, `DemoRequest` (this module) vs billing/auth/tenant-owned models below.

## Models → entities + ownership

Platform-owned (entities created in `domain/`):

| Prisma model | Entity | Table (`@Table`) | Notes |
|---|---|---|---|
| `Tenant` | `Tenant` | `tenant` | `slug` unique, `status` ACTIVE\|SUSPENDED\|DELETED, `brandColor` default `#059669`, `timezone` default `Asia/Kolkata`, `leaveYearType`/`allowCrossYearLeave`/`leaveYearStartMonth`, `weeklyOffDays Int[]` → `Integer[]` (`integer[]`), `suspendedAt`/`deletedAt`. Index on `status`. |
| `PlatformUser` | `PlatformUser` | `platform_user` | Console operator; `email` unique; role SUPER_ADMIN\|OPERATIONS\|SUPPORT; status ACTIVE\|DISABLED; `mustChangePassword`; soft-delete `deletedAt`. Password hashing/login itself is auth-owned. |
| `PlatformSetting` | `PlatformSetting` | `platform_setting` | `key` unique; `value` JSON string (`TEXT`), merged over defaults by the future settings service; `updatedById` = PlatformUser id. Feature map keys include module flags plus `emailOtpLogin` (default off; tenant sign-in email OTP). |
| `PlatformAuditLog` | `PlatformAuditLog` | `platform_audit_log` | Append-only; indexes on `created_at`, `(entity_type, entity_id)`, `actor_email`; `metadata` JSON, `ip`. |
| `DemoRequest` | `DemoRequest` | `demo_request` | status NEW\|CONTACTED\|CLOSED; `legalHold`; `anonymisedAt` (retention); indexes on `(status, created_at)`, `anonymised_at`. |

All ids are Prisma `String @id @default(cuid())` → Java `String` with
`@Id @GeneratedValue(IDENTITY)` (see Risks — cuid generation needs a decision).

**Billing-owned — NOT duplicated here (reference by id / summary projection only):**
`Plan`, `Subscription`, `SubscriptionSnapshot`, `Payment` belong to the billing module.
This module never declares those entities or their canonical DTOs. The only traces are:
`TenantDto.{planName,planKey,subscriptionStatus,currentPeriodEnd}`, `TenantListQueryDto.planKey`
filter (resolved to tenant ids via billing subscriptions in the future impl),
and the summary projections `TenantSubscriptionSummaryDto` (`planId`/`tenantId` are foreign ids)
and `TenantPaymentSummaryDto` embedded in tenant detail. Dashboard KPI/MRR/plan-mix in TS reads
billing rows (including deprecated rupee fields `priceMonthly`/`priceYearly`) — the Java impl
must obtain those via billing's contract, not via entities here.

**Other modules' models touched by TS services — also not entities here:**
`TenantUser`, `Employee`, `TenantRole` (custom roles), `TenantAuditLog`, `Session`
(auth/tenant/employee-owned). They appear only as ids/projection fields in
`TenantUserDto` (`employeeId`, `customRoleId`) and in docs/TODOs. Session revocation on
suspend/delete/reset/disable is an auth-session operation the future impl must call across modules.

## Endpoints

All under `/api/v1/platform/...` except the public intake. Minimum platform role is the TS
`requirePlatformContext(...)` gate — it must be enforced by auth/Spring Security config
(it is **not** re-implemented in controllers, and no other module may be imported to do so).

| Method & path | Controller method | Service | Min role | TS return shape |
|---|---|---|---|---|
| `GET /api/v1/platform/tenants` | `PlatformTenantController.listTenants` | `TenantService.listTenants` | SUPPORT+ | `ListResponseDto<TenantDto>` |
| `POST /api/v1/platform/tenants` | `createTenant` | `TenantService.createTenant` | OPERATIONS+ | `{tenant, tempPassword}` → `CreateTenantResponseDto` |
| `GET /api/v1/platform/tenants/{id}` | `getTenantDetail` | `TenantService.getTenantDetail` | SUPPORT+ | `TenantDetailDto` (tenant, subscription?, stats, payments, users{rows}, auditLogs) |
| `PATCH /api/v1/platform/tenants/{id}` | `updateTenant` | `TenantService.updateTenant` | OPERATIONS+ | `{tenant}` |
| `POST /api/v1/platform/tenants/{id}/activate` | `activateTenant` | `TenantService.activateTenant` | OPERATIONS+ | `{tenant}` |
| `POST /api/v1/platform/tenants/{id}/suspend` | `suspendTenant` | `TenantService.suspendTenant` | OPERATIONS+ | `{tenant}` (+ revoke tenant sessions) |
| `POST /api/v1/platform/tenants/{id}/delete` | `deleteTenant` | `TenantService.deleteTenant` | SUPER_ADMIN | `{tenant}` (soft-delete + revoke sessions) |
| `POST /api/v1/platform/tenants/{id}/restore` | `restoreTenant` | `TenantService.restoreTenant` | SUPER_ADMIN | `{tenant}` |
| `POST /api/v1/platform/tenants/{id}/reset-admin` | `resetTenantAdmin` | `TenantService.resetTenantAdmin` | OPERATIONS+ (OWNER users: SUPER_ADMIN only, in service) | `{tempPassword}` |
| `GET /api/v1/platform/tenants/{id}/feature-overrides` | (SEC-02 addition) | `TenantService.getTenantFeatureOverrides` | SUPPORT+ | `{features}` (per-tenant module overrides) |
| `PATCH /api/v1/platform/tenants/{id}/feature-overrides` | (SEC-02 addition) | `TenantService.updateTenantFeatureOverrides` | OPERATIONS+ | `{features}` (replaces overrides, audited; narrow-only on top of global switches) |
| `GET /api/v1/platform/users` | `PlatformUserController.listPlatformUsers` | `PlatformUserService.listPlatformUsers` | SUPER_ADMIN | `ListResponseDto<PlatformUserDto>` (un-paged in TS: page/pageSize = row count) |
| `POST /api/v1/platform/users` | `createPlatformUser` | `PlatformUserService.createPlatformUser` | SUPER_ADMIN | `{user, tempPassword}` (invite; role OPERATIONS\|SUPPORT) |
| `PATCH /api/v1/platform/users/{id}` | `updatePlatformUser` | `PlatformUserService.updatePlatformUser` | SUPER_ADMIN | `{user}` (self-lockout + last-super-admin guards in service) |
| `POST /api/v1/platform/users/{id}/reset-password` | `resetPlatformUserPassword` | `PlatformUserService.resetPlatformUserPassword` | SUPER_ADMIN | `{tempPassword}` |
| `GET /api/v1/platform/dashboard` | `PlatformDashboardController.getDashboard` | `DashboardService.getDashboard` | SUPPORT+ | `DashboardDto` |
| `GET /api/v1/platform/settings` | `PlatformSettingsController.getPlatformSettings` | `PlatformSettingsService.getPlatformSettings` | SUPPORT+ | `{settings}` sanitized |
| `PATCH /api/v1/platform/settings` | `updatePlatformSettings` | `PlatformSettingsService.updatePlatformSettings` | SUPER_ADMIN | `{settings}` (body `{settings:{...}}`) |
| `GET /api/v1/platform/audit-logs` | `PlatformAuditLogController.listPlatformAuditLogs` | `PlatformAuditLogService.listPlatformAuditLogs` | SUPPORT+ | `ListResponseDto<AuditLogDto>` |
| `PATCH /api/v1/platform/demo-requests/{id}` | `PlatformDemoRequestController.updateDemoRequest` | `DemoRequestService.updateDemoRequest` | OPERATIONS+ | `{demoRequest}` (no-op patches skip write+audit) |
| `GET /api/v1/platform/monitoring` | `PlatformMonitoringController.getMonitoring` | `MonitoringService.getMonitoring` | SUPPORT+ | `MonitoringDto` |
| `POST /api/v1/public/demo-request` | `PublicDemoRequestController.submitDemoRequest` | `DemoRequestService.submitDemoRequest` | public (no auth) | `{ok:true}` / `{ok:true,throttled:true}` |

**Explicitly NOT in this module** (mounted under the same `/api/v1/platform/...` prefix in TS but
owned by billing — do not add here): `GET|POST /api/v1/platform/plans`,
`PATCH /api/v1/platform/plans/{id}`, `GET /api/v1/platform/subscriptions`,
`PATCH /api/v1/platform/subscriptions/{id}`, `POST .../subscriptions/{id}/renew`,
`POST .../subscriptions/{id}/reprice`, `GET .../subscriptions/{id}/snapshots`,
`GET /api/v1/platform/payments`, `GET /api/v1/platform/payments/{id}`,
`POST /api/v1/platform/payments/{id}/retry`. Note the platform UI itself calls the payments-retry
and plans endpoints from tenant/billing pages — those calls stay billing's contract.

## Services (interfaces only — `application/`)

- `TenantService` — list/detail/create/update + lifecycle (`activate/suspend/delete/restore`) + `resetTenantAdmin`. Mirrors `tenant.service.server.ts` split services; actor+ip params mirror `PlatformActorContext`/`clientIp`.
- `PlatformUserService` — list/create/update/resetPassword (TS guards documented on the interface).
- `PlatformSettingsService` — get/update (sanitized pick; `baseDomain` hostname rule is load-bearing).
- `PlatformAuditLogService` — paged list.
- `DemoRequestService` — `submitDemoRequest` (domain write) + `updateDemoRequest`.
- `DashboardService.getDashboard()`, `MonitoringService.getMonitoring()` — read-only aggregations.

DTO records (one public type per file): `TenantDto`, `PlatformUserDto`, `AuditLogDto`,
`TenantUserDto`, `DemoRequestDto`, `DemoRequestSummaryDto`, `PlatformSettingsDto` (+ nested
email/notifications/maintenance/demoRetention), `PlatformSettingsPatchDto` (+ nested patch records),
query records `TenantListQueryDto`/`PlatformAuditLogListQueryDto`, request records
`CreateTenantRequestDto`, `UpdateTenantRequestDto`, `ResetTenantAdminRequestDto`,
`CreatePlatformUserRequestDto`, `UpdatePlatformUserRequestDto`, `UpdatePlatformSettingsRequestDto`,
`DemoRequestPatchDto`, `PublicDemoRequestDto`, wrappers `TenantResponseDto`,
`CreateTenantResponseDto`, `TempPasswordDto`, `PlatformUserResponseDto`,
`CreatePlatformUserResponseDto`, `DemoRequestResponseDto`, `PlatformSettingsResponseDto`,
`PublicDemoRequestResponseDto`, `ListResponseDto<T>`, `TenantDetailDto` (+ `TenantStatsDto`,
`TenantUsersDto`, `TenantSubscriptionSummaryDto`, `TenantPaymentSummaryDto`), `DashboardDto`,
`MonitoringDto`, and `PlatformActorContextDto`.

Repositories (`infrastructure/`, `JpaRepository<Entity,String>`): `TenantRepository`,
`PlatformUserRepository`, `PlatformSettingRepository`, `PlatformAuditLogRepository`,
`DemoRequestRepository` — derived finders cover the TS repository queries (slug/status/custom-domain
clash, live platform users, last-super-admin count, settings by key, audit paging/top-8,
demo inbox top-5/50 and retention candidates).

## Cross-module TODOs

- **auth (platform login / platform context):** TS routes call `requirePlatformContext(role)` from
  `@/modules/auth/services/session-context.server` (also `generateTempPassword`/`hashPassword`).
  Java controllers currently bridge via `PlatformActorResolver` (Spring Security context only,
  with a `system` fallback that MUST be removed once auth populates the context) — role gates
  (SUPPORT+ / OPERATIONS+ / SUPER_ADMIN, incl. the reset-OWNER-needs-SUPER_ADMIN service rule's
  role source), platform login/session issuance, password hashing/temp-password generation,
  `mustChangePassword` enforcement, and session revocation (tenant suspend/delete/reset,
  platform-user disable/reset) are all auth-owned and must be wired before go-live.
- **auth (tenant provisioning):** `POST /platform/tenants` delegates in TS to auth's
  `provisionTenant` (creates tenant + owner TenantUser with temp password, verified-payment attested).
  The Java `TenantService.createTenant` impl needs that auth provisioning contract — see Risks.
- **billing:** plans/subscriptions/payments CRUD + retry/reprice/renew/snapshots (routes listed
  above); subscription/payment/plan projections feeding tenant list/detail, dashboard MRR/plan-mix/
  monthly revenue, and tenant-detail payments; initial subscription creation during provisioning.
  Replace `TenantSubscriptionSummaryDto`/`TenantPaymentSummaryDto` projections with billing's
  published contract when it exists (ids only until then).
- **tenant/employees/documents/attendance (aggregations):** dashboard/monitoring/tenant-detail
  counts (employees, tenant users, attendance rows, document storage bytes, last tenant activity,
  custom-role and employee names) currently read other modules' tables directly in TS.
  Java impls need cross-module read contracts — this skeleton intentionally creates no such entities.
- **infrastructure:** per-IP rate limiting for the public demo endpoint (TS: 5/hour/IP, indistinguishable
  throttled success) — not wired here; client-IP proxy handling; `recentApiErrors()` source for
  monitoring; `pg_database_size` for DB size; process uptime. Settings cache (15s TTL + in-flight
  coalescing) and demo-retention job (`demo-request-retention.server.ts`: anonymize vs delete,
  legal-hold/active-lead exemptions, audit per row) have no HTTP surface and still need impls elsewhere.

## Risks

- **HIGH — tenant provisioning / RLS setup:** TS `createTenant` → auth `provisionTenant` runs under
  the privileged platform client and must atomically create the `Tenant`, the billing
  `Subscription` (+snapshot), and the owner `TenantUser`, set RLS context/policies for the new
  tenant, and return a one-time temp password. A partial Java port risks orphan tenants without
  subscriptions/owners, wrong RLS role (`mhr_app` runtime vs owner migrations), or leaked temp
  passwords. Treat provisioning as a single cross-module transaction design task, not a CRUD create.
  Related high-care TS rules: suspend/delete revoke **all** tenant sessions; reset-admin must refuse
  deleted tenants/users, deleted/EXITED linked employees, and non-SUPER_ADMIN actors for OWNER users;
  custom-domain patch must reject platform-domain subdomains and another workspace's domain.
- **Physical naming:** the Prisma schema has **no `@@map`**, so Postgres tables/columns are
  PascalCase quoted (`"Tenant"`, `"ownerEmail"`). This port uses snake_case `@Table`/`@Column`
  names per the port convention (no Hibernate-specific imports are allowed) — pointing JPA at the
  existing schema will not match without a naming/migration decision. Decide before enabling `ddl` checks.
- **Cuid ids:** `@GeneratedValue(IDENTITY)` on a `String` cuid column does not generate cuids.
  The impl phase must pick the generation strategy (e.g. app-side cuid/ULID assignment in
  provisioning services, with DB defaults) and align it across modules.
- **Settings `baseDomain`:** feeds host-topology/tenant routing for every request; a malformed
  value silently breaks routing (TS comment). Keep the hostname pattern + the custom-domain guards.
- **Absent-vs-null patches:** TS distinguishes omitted vs explicit-null (clearable fields) and ignores
  no-op changes (no write, no audit) for tenant/demo updates; plain Java records cannot. The impl
  must define JSON merge semantics explicitly (e.g. `JsonNode`/presence-aware binding) before wiring.
- **Dashboard MRR** in TS is computed from deprecated rupee price fields × seats; porting it forward
  without billing's paise pricing model will drift from billing totals.
- **Public endpoint abuse:** without the rate limiter, `POST /api/v1/public/demo-request` is an open
  write; do not expose it publicly until infra rate-limiting + honeypot (already in controller) are live.
- **`updatedAt` maintenance:** entities carry the fields but no `@EntityListeners`/auditing is wired
  in this wave (audit infra import rules); impl phase must maintain them (TS `@updatedAt` semantics).

## Phase 1 operator console (as implemented)

### Endpoints and role gates

Platform roles are ordered `SUPPORT` < `OPERATIONS` < `SUPER_ADMIN`. Backend gates
are enforced by `PlatformActorResolver` (platformadmin) and `CurrentUserProvider`
(billing); the console mirrors them with `hasPlatformRank` so lower roles never see
buttons that would return 403.

| Surface | Read | Write / actions |
|---|---|---|
| Tenants (`/api/v1/platform/tenants`) | list, detail, feature-overrides: `SUPPORT+` | create, update profile/domain, activate, suspend, verify-domain, reset-admin, feature-overrides PATCH: `OPERATIONS+` (resetting an `OWNER` user additionally requires `SUPER_ADMIN` in the service); delete, restore: `SUPER_ADMIN` |
| Access bundles, role templates, global holidays (`/access-bundles`, `/role-templates`, `/global-holidays`) | `SUPPORT+` | POST/PUT/DELETE/duplicate: `OPERATIONS+`; system role templates cannot be deleted (409) but remain editable |
| Mail diagnostics (`/api/v1/platform/mail`) | `GET /status`: `SUPPORT+` | `POST /test-email`: `OPERATIONS+` |
| Monitoring (`GET /api/v1/platform/monitoring`) | `SUPPORT+` | — |
| Platform settings (`/api/v1/platform/settings`) | `SUPPORT+` | `PATCH`: `SUPER_ADMIN` |
| Demo requests (`PATCH /api/v1/platform/demo-requests/{id}`) | — | `OPERATIONS+` |
| Platform users (`/api/v1/platform/users/**`) | `SUPER_ADMIN` | `SUPER_ADMIN` |
| Plans (`/api/v1/platform/plans`) | `SUPPORT+` | create/patch: `SUPER_ADMIN` |
| Subscriptions (`/api/v1/platform/subscriptions`) | list, snapshots: `SUPPORT+` | patch, renew, renew/order, renew/confirm, reprice: `OPERATIONS+` |
| Payments (`/api/v1/platform/payments`) | list, detail: `SUPPORT+` | retry: `OPERATIONS+` |

### Console capabilities

- **Tenant detail:** lifecycle actions (activate/suspend/restore/delete with confirmation),
  workspace profile edit (`PATCH /tenants/{id}` for name, owner name/email, industry,
  company size, about; blank strings clear nullable fields), custom domain edit plus
  DNS TXT verification (`POST /tenants/{id}/verify-domain`; changing the domain clears
  `domainVerified`, and the verification TXT record must contain the tenant id),
  one-time admin password reset (`POST /tenants/{id}/reset-admin` returns
  `tempPassword`), and the per-tenant feature-overrides editor. `TenantDto` exposes
  `about` and `domainVerified` so the detail page reflects saved state.
- **Catalog edit dialogs:** access bundles, role templates and global holidays can be
  edited via `PUT` with the same validation as create. Bundle edits preserve
  `isActive`, holiday edits preserve `holidayKey`, and edit buttons are hidden below
  `OPERATIONS+`.
- **Settings:** tabs are Branding & general, Email, Modules, Data retention and
  Maintenance. The settings payload contains only live fields:
  `platformName`, `supportEmail`, `baseDomain`, `features`, `maintenance`,
  `demoRetention`. Legacy stored `email`/`notifications` rows are ignored on read;
  a patch carrying only retired/unknown keys is rejected with 400
  (`At least one settings slice must be provided.`). Notification toggles
  (`leaveEmails`, `payrollEmails`, `weeklyDigest`) were removed because they had no
  backend consumers; there are no saved-but-inert settings controls.
- **Mail delivery:** the Email tab embeds a read-only status card plus an
  `OPERATIONS+` test-send form. `GET /api/v1/platform/mail/status` returns the
  effective adapter (`SMTP` or `LOG_ONLY`), enabled flag, from address, SMTP host/port
  and the last 20 in-memory attempts (no passwords or message bodies).
  `POST /api/v1/platform/mail/test-email` accepts `{to}` (validated email, max 120),
  rejects blank recipients with 400 before sending or auditing, and returns the
  `MailPort` result verbatim: `SENT`, `NOT_CONFIGURED`, `FAILED` or `INVALID`. The UI
  shows success only for `SENT`; test sends are audited as
  `platform.mail_test_email` on entity type `PLATFORM_MAIL` with the recipient masked
  (`u***@domain`).
- **Monitoring:** the Background jobs card surfaces queue depth (pending / processing /
  dead), up to 5 dead letters (job, trigger, tenant, attempts, enqueued time), the last
  worker run (job, success/failed, trigger, message, finished time) and the last queued
  run (job, trigger, tenant, success/failed, message, finished time). When worker beans
  are absent or reads fail, the API returns `queue.available=false` with zero counts
  and `null` runs rather than failing `/monitoring`; the UI shows "Queue telemetry
  unavailable.", "No worker run recorded yet." and "No queued job has run yet."
- **Demo-request triage** remains read-only for `SUPPORT` and editable only for
  `OPERATIONS+`.

### Mail deployment configuration

Outbound mail is configured exclusively through deployment environment variables:
`workzenhr.mail.enabled`, `workzenhr.mail.from`, `workzenhr.mail.from-name`,
`workzenhr.mail.smtp.host`, `workzenhr.mail.smtp.port`, `workzenhr.mail.smtp.username`,
`workzenhr.mail.smtp.password`, `workzenhr.mail.smtp.auth`,
`workzenhr.mail.smtp.start-tls` (with `spring.mail.host` / `spring.mail.port` /
`spring.mail.username` as fallbacks for non-`workzenhr.mail.smtp.*` setups). Secrets
(SMTP password, provider keys) belong only in environment variables / Secrets Manager
and are never committed or editable from platform settings. The effective adapter is
`SMTP` only when mail is enabled, a sender exists, and a `From` address resolves;
otherwise `LOG_ONLY` is selected and every send honestly returns `NOT_CONFIGURED`.
The in-memory `MailDiagnosticsRecorder` ring buffer keeps the latest 20 attempts plus
effective config for the status endpoint.

### Billing and settlement semantics

- Signup remains free-plan only. Paid purchase/checkout belongs to the tenant-facing
  Billing page (Phase 2); the operator console never presents a manual plan change as
  a paid invoice.
- Operator plan changes through `ManageSubscriptionDialog` are **manual/comped**
  assignments: they update the subscription record directly and show a prominent
  "Manual/comped assignment — not a paid invoice" notice. Existing paid tenants are
  grandfathered as-is, and there are no auto-charge mandates; renewals are
  customer-initiated with reminders.
- Renewal orders: `POST /api/v1/platform/subscriptions/{id}/renew/order` prices the
  renewal server-side from the plan row, creates a gateway order and records a
  `PENDING` invoice. Nothing is marked paid at order creation.
  `POST .../renew/confirm` (and the Razorpay webhook) verifies the gateway
  signature/payment and settles the `PENDING` invoice at most once (status-guarded
  update + unique gateway payment id), extending the subscription period only after
  confirmation. The direct `POST .../renew` path fails closed when no verified renewal
  invoice exists, and failed gateway payments mark the `PENDING` invoice `FAILED`.
  The console's tenant-detail payment row retries by creating a fresh renewal order
  rather than fabricating a `PAID` payment.
- `SubscriptionsPage` hides Manage/Renew/Reprice for roles below `OPERATIONS` and
  disables confirmation buttons accordingly; `PlansPage` edits are gated to
  `SUPER_ADMIN`.

### Monitoring telemetry shape

`MonitoringDto` extends the health/tenant-usage/error/demo-request payload with
optional worker telemetry populated from `JobQueueExecution` / `JobQueuePort` and
`WorkerScheduler` via optional setters (keeping the 4-argument service constructor):

- `queue`: `{available, pending, processing, dead, deadLetters[]}` — depths read from
  the queue map keys `pending`/`processing`/`dead` (missing keys are 0), dead letters
  capped at 5.
- `lastWorkerRun`: `{jobName, success, message, finishedAt, startedAt, trigger}` from
  `WorkerScheduler.getLastRun()`.
- `lastQueuedRun`: `{jobName, trigger, tenantId, success, message, finishedAt}` from
  `JobQueueExecution.getLastRun()`.

### Known gaps

- **No platform-admin session list or revoke API.** Monitoring exposes only the count
  of active sessions. Sessions are revoked indirectly through tenant
  suspend/delete/reset-admin and platform-user disable/reset-password flows; there is
  no console endpoint or UI to list individual sessions or revoke a specific one.
- Tenant-facing Billing purchase/checkout UI is Phase 2; Razorpay production keys and
  webhook registration are pending, and SES production access is still in sandbox
  (only verified recipients receive mail).
