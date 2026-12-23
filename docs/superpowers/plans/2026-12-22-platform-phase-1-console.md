# Platform Completion Phase 1 (Operator Console) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the platform console a trustworthy operator control room: every visible action works and is role-gated to match its backend, tenant records can be edited/domain-verified/admin-reset/override-managed from the console, failed-payment recovery uses the real renewal-order flow, mail delivery is observable and testable (deployment-managed, never fake-saved), background queues/worker runs are visible, and dead settings/toggles are removed.

**Architecture:** Backend changes are additive DTO/mapping exposure (tenant `about`/`domainVerified`), a foundation-level mail diagnostics recorder wired by `MailPortConfiguration` and read through a platformadmin service/controller, additive monitoring fields fed by optional setters for `JobQueueExecution`/`WorkerScheduler`, and removal of dead settings slices (`email`, `notifications`) from the settings patch/response. Frontend changes add dialogs in `platform-admin/ui`, replace the dead payment-retry call with `useCreateRenewalOrder`, add role gates across billing pages/dialogs via `hasPlatformRank`, add edit flows for access bundles/role templates/global holidays, replace fake email/notification settings with a read-only mail-status card, and render queue/worker monitoring.

**Tech Stack:** Next.js 16 / React 19 / Tailwind v4 + shadcn/ui (frontend, Bun tests, Vitest-style bun test), Java 25 / Spring Boot / JPA / Flyway / PostgreSQL 16 (backend, Maven), Playwright e2e (WSL only).

**Spec:** `docs/superpowers/specs/2026-12-22-platform-completion-design.md` (Phase 1 scope + Builder-check resolutions)

## Global Constraints

- Frontend checks before every push: `cd frontend && npx tsc --noEmit` (whole project), `cd frontend && npx eslint .` (whole project), `cd frontend && bun test`.
- Backend check before every push: `cd backend && bash ./mvnw -B -ntp test` (unit suite; DB tests opt-in via `WORKZENHR_VERIFY_DB_URL`).
- Styling: `rounded-lg` / `shadow-xs`, semantic status tokens only, no raw palette colours; keep existing component patterns.
- Visual judgement stays human in CI: do not add screenshot/snapshot assertions; keep existing functional e2e green.
- No secrets in code/commits: SMTP password/Razorpay keys remain env/Secrets Manager only; diagnostics never return passwords.
- Keep existing routes/APIs backwards compatible where they stay in use; role gates must mirror backend authorities exactly:
  - Tenant: list/detail/feature-overrides GET SUPPORT+; create/update/activate/suspend/verify-domain/reset-admin (non-OWNER)/feature-overrides PATCH OPERATIONS+; delete/restore SUPER_ADMIN; reset OWNER user requires SUPER_ADMIN.
  - Billing: Plan GET SUPPORT+, Plan POST/PATCH SUPER_ADMIN; Subscription GET/snapshots SUPPORT+, PATCH/renew/renew-order/renew-confirm/reprice OPERATIONS+; Payment GET SUPPORT+, retry OPERATIONS+.
  - Access bundles / role templates / global holidays: GET SUPPORT+, POST/PUT/DELETE OPERATIONS+.
  - Mail status GET SUPPORT+, test-email POST OPERATIONS+.
- Billing honesty: signup remains free-plan-only; paid purchase lives on tenant Billing page (Phase 2); operator plan assignment is manual/comped and never presented as a paid invoice; settlement only after gateway confirmation; never fabricate PAID.
- Monotonic/dead-code rule: no UI control that saves a value with no consumer; no visible button whose handler is dead or guaranteed 403 for the viewing role (disable + tooltip/notice instead).
- ArchUnit: `platform.admin` code may depend only on `common`, `modules.auth`, `platform.tenant`, `platform.infrastructure`, `platform.worker` foundations; foundation packages must not import business modules.
- Commits: plain subject + body, no attribution trailers. Open PR body has no generated footer. Check `git status` for untracked files imported by changed files before committing.
- Do not touch Terraform/AWS state in this phase, and do not run destructive Terraform commands.

## Review Focus

- An OPERATIONS user can edit tenant profile, set custom domain, verify domain, reset a non-OWNER admin, edit feature overrides, renew/retry subscriptions, and add/update catalog/holiday records; SUPPORT sees read-only controls disabled/hidden.
- A SUPER_ADMIN-only control (Plans new/edit/toggle, tenant delete/restore, OWNER reset) is unreachable for lower roles and fails cleanly at the backend if attempted.
- Tenant detail failed-payment recovery calls `POST /api/v1/platform/subscriptions/{id}/renew/order` (never the dead `POST /payments/{id}/retry`) and shows truthful pending/order messaging; only gateway-confirmed payments become PAID.
- Reset-admin shows the one-time temporary password only in the response dialog with a copy action, and never logs it.
- Mail delivery card reports the real effective adapter from `MailPortConfiguration` (`SMTP` vs `LOG_ONLY`), sends a test through the real `MailPort`, returns honest `NOT_CONFIGURED` when log-only, never exposes the SMTP password, and shows recent attempt outcomes (bounded ring buffer).
- Platform settings no longer expose or accept `email`/`notifications` slices; deployment-managed email configuration is read-only; no Save button writes an unconsumed value.
- Monitoring shows queue depths (`pending`/`processing`/`dead`), bounded dead-letter sample, last worker run and last queued job run when beans are present, and degrades to zeros/empty when absent without failing the page.
- Existing pinned frontend characterization and backend unit suites stay green; new tests cover every gate/flow added.
- `docs/modules/platform-admin.md` documents the intentional gaps: no platform-admin session list/revoke API in Phase 1, mail settings deployment-managed via env, manual plan assignment semantics.

---

### Task 1: Expose tenant `about` and `domainVerified` in backend DTO

**Files:**
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/TenantDto.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/PlatformAdminDtos.java`
- Test: `backend/src/test/java/com/workzenhr/modules/platformadmin/application/TenantDtoMappingTest.java` (create if absent) plus run existing tenant service tests.

**Interfaces:**
- Produces: `TenantDto(..., String about, boolean domainVerified)` fields; JSON keys `about`, `domainVerified`.
- Consumes: `Tenant#getAbout()`, `Tenant#isDomainVerified()`.

- [x] **Step 1: Write failing mapping test.** Assert both `PlatformAdminDtos.toTenantDto(tenant)` and the enriched overload produce `about` and `domainVerified` from the entity (verified true/false cases, null about).
- [x] **Step 2: Run test, confirm compile failure.**
- [x] **Step 3: Extend `TenantDto` record** by adding `String about` and `boolean domainVerified` (place after `customDomain` to align with entity/frontend ordering) and update both `PlatformAdminDtos.toTenantDto` paths (the 6-arg one builds the record; the subscription overload delegates to it).
- [x] **Step 4: Fix any record-constructor callers** (grep `new TenantDto(`) and rerun backend tests for platformadmin.
- [x] **Step 5: Commit** `Expose tenant about and domain verification in DTO`.

---

### Task 2: Tenant detail console actions (profile, domain, reset admin, feature overrides, renewal)

**Files:**
- Modify: `frontend/src/modules/platform-admin/types.ts` (`TenantDTO` add `about: string | null; domainVerified: boolean;`)
- Modify: `frontend/src/modules/platform-admin/ui/TenantDetailPage.tsx`
- Modify: `frontend/src/modules/platform-admin/ui/TenantDetailDialogs.tsx`
- Modify: `frontend/src/modules/platform-admin/ui/TenantDetailTabs.tsx` (if action bar lives here)
- Reuse: `frontend/src/modules/platform-admin/ui/TenantModulesModal.tsx`
- Test: `frontend/tests/modules/platform-admin/tenant-detail-actions.test.tsx`; extend `platform-characterization.test.tsx` only if payload type requires it.

**Interfaces:**
- `PATCH /api/v1/platform/tenants/{id}` body subset `{ name?, ownerName?, ownerEmail?, industry?, companySize?, about?, customDomain? }` (clearing `about`/`industry`/`companySize`/customDomain by sending `""` or `null`; `TenantUpdateSupport` treats explicit null as clear for those fields, blank about -> null).
- `POST /api/v1/platform/tenants/{id}/verify-domain` -> `{ tenant }` updated `domainVerified`.
- `POST /api/v1/platform/tenants/{id}/reset-admin` body `{ userId }` -> `{ tempPassword }`; OWNER reset backend requires SUPER_ADMIN.
- `GET/PATCH /api/v1/platform/tenants/{id}/feature-overrides` via existing `TenantModulesModal` (`authEnabled` + `modules`/overrides shape as already implemented there).
- Billing retry: `useCreateRenewalOrder()` from billing module (`renewal.ts`) using `subscription.id` from `TenantDetailPayload`.

- [x] **Step 1: Add failing frontend test** covering: profile edit opens prefilled, submits trimmed PATCH and invalidates detail query; domain dialog saves domain then Verify button POSTs verify-domain and shows verified badge; reset-admin selects a user, POSTs `{userId}` and renders returned `tempPassword`; feature overrides button opens `TenantModulesModal` and hidden/disabled for non-OPERATIONS; SUPPORT sees edit/domain/reset/overrides controls disabled or hidden (match existing role-gate convention); failed-payment Retry triggers renewal-order call (not `/payments/.../retry`).
- [x] **Step 2: Run test, confirm failures.**
- [x] **Step 3: Implement profile edit dialog** (`TenantProfileDialog`) with fields name/ownerName/ownerEmail/industry/companySize/about; prefill from `tenant`; PATCH only tenant fields; success toast + `queryClient.invalidateQueries(["platform","tenant",id])`; gate `hasPlatformRank(role,"OPERATIONS")`.
- [x] **Step 4: Implement custom domain dialog** (`TenantDomainDialog`) showing current domain + verified status; input normalizing hint (`host[:port]`, backend normalizes/rejects platform domain); Save calls PATCH `{ customDomain }`; Verify calls verify-domain endpoint; after domain change verification resets (reflect response); gate OPERATIONS.
- [x] **Step 5: Implement reset-admin dialog** (`TenantResetAdminDialog`) using `tenantUsers` list; user select shows name/email/role; disable OWNER selection with hint "Owner reset requires Super Admin" when role !== SUPER_ADMIN; on success show `tempPassword` in a one-time panel with copy button and warning to share securely; never persist password in query cache/toast; gate OPERATIONS.
- [x] **Step 6: Add feature overrides entry** button ("Feature access") on detail header (OPERATIONS+) toggling existing `TenantModulesModal` with `{tenant, canEdit, onClose}`; invalidate detail after close/save.
- [x] **Step 7: Replace dead payment retry** in `TenantDetailPage.tsx`: remove `POST /api/v1/platform/payments/{paymentId}/retry` mutation; wire failed-payment action to renewal order creation for `subscription.id` (OPERATIONS+ only; SUPPORT hidden/disabled). Reuse `paymentRetryHint`/`renewalOrderMessage` from `billing/ui/renewal.ts`; invalidate tenant detail + payments queries; show honest pending state (order created, awaits gateway confirmation ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€šÃ‚Â never shows PAID).
- [x] **Step 8: Run frontend gates** `npx tsc --noEmit`, `npx eslint .`, `bun test`; commit `Wire tenant detail operator actions and renewal retry`.

---

### Task 3: Role-gate billing console and label manual plan assignment

**Files:**
- Modify: `frontend/src/modules/billing/ui/SubscriptionsPage.tsx`
- Modify: `frontend/src/modules/billing/ui/PlansPage.tsx`
- Modify: `frontend/src/modules/billing/ui/ManageSubscriptionDialog.tsx`
- Modify: `frontend/src/modules/billing/ui/PlanEditorDialog.tsx`
- Test: `frontend/tests/modules/billing/billing-role-gates.test.tsx` (new dir/file); keep `frontend/src/modules/billing/ui/renewal.test.ts` green.

**Interfaces:**
- `hasPlatformRank(usePlatformSession()?.user.role, "OPERATIONS" | "SUPER_ADMIN")`.
- Subscription mutations (`PATCH`, renew, reprice, renew-order, renew-confirm) require OPERATIONS+; Plan mutations (create, patch/toggle) require SUPER_ADMIN.
- `ManageSubscriptionDialog` props may add `canManage: boolean` (default derived from session inside if props are unstable; prefer explicit prop for testability while keeping existing callers compiling); `PlanEditorDialog` adds `canEdit: boolean`.

- [x] **Step 1: Add failing role-gate tests** rendering `SubscriptionsPage` and `PlansPage` with mocked session roles SUPPORT/OPERATIONS/SUPER_ADMIN and mocked query data: assert Manage/Renew/Reprice buttons and inline confirm actions disabled or hidden for SUPPORT; visible+enabled for OPERATIONS; Plans New (including empty-state New), Edit, and active Switch disabled/hidden for OPERATIONS and SUPPORT, visible+enabled for SUPER_ADMIN; dialog save buttons respect the same gates.
- [x] **Step 2: Implement gates in `SubscriptionsPage`**: compute `canManage = hasPlatformRank(role,"OPERATIONS")`; disable/hide inline Renew/Reprice/Retry/Hint actions and pass `canManage` to `ManageSubscriptionDialog`; disable confirm buttons in inline confirm dialogs when false.
- [x] **Step 3: Gate `ManageSubscriptionDialog`**: disable plan select/save/reprice/confirm actions unless `canManage`; add clear note that changing a tenant's plan here is a **manual/comped assignment recorded on the subscription, not a paid invoice**; settlement of a renewal remains gateway-confirmed.
- [x] **Step 4: Gate `PlansPage` + `PlanEditorDialog`**: compute `canEdit = hasPlatformRank(role,"SUPER_ADMIN")`; disable/hide header New, empty-state New, edit buttons, active switch; pass `canEdit` and disable save/inputs in editor dialog for non-SUPER_ADMIN. Keep `InvoiceDialog` retry gating untouched.
- [x] **Step 5: Run gates; commit** `Gate billing console actions by platform role`.

---

### Task 4: Edit dialogs for access bundles, role templates, global holidays

**Files:**
- Modify: `frontend/src/modules/platform-admin/ui/AccessBundlesPage.tsx`
- Modify: `frontend/src/modules/platform-admin/ui/RoleTemplatesPage.tsx`
- Modify: `frontend/src/modules/platform-admin/ui/GlobalHolidaysPage.tsx`
- Test: `frontend/tests/modules/platform-admin/catalog-edit-dialogs.test.tsx`.

**Interfaces:**
- `PUT /api/v1/platform/access-bundles/{id}` body `BundleRequest{name,slug?,description,category,modules,isActive}` (backend does not change slug on PUT but accepts field).
- `PUT /api/v1/platform/role-templates/{id}` body `RoleTemplateRequest{name,slug?,description,roleType,permissions,isActive}`; DELETE rejects `isSystem` with 409; preserve system-template delete guard already present.
- `PUT /api/v1/platform/global-holidays/{id}` body `HolidayRequest{name,date,countryCode,type,description,holidayKey}`; date must be `YYYY-MM-DD` (`<input type="date">`).

- [x] **Step 1: Add failing tests** per page: Edit button opens prefilled dialog, submitting calls PUT with the entity id and body matching the create payload shape, refreshes list, success toast; non-OPERATIONS (`canEdit=false`) cannot see/enable Edit and save is disabled.
- [x] **Step 2: Refactor each page's create dialog state** to support `editing: T | null`; title/button/action label switch between Create/Edit; submit chooses POST vs PUT; reset state on close; keep validation identical to create (required fields, date format).
- [x] **Step 3: Ensure `RoleTemplatesPage` preserves `isSystem` delete restriction and disables deleting/managing system rows per existing behavior; allow edit save through PUT as backend permits.**
- [x] **Step 4: Run gates; commit** `Add edit dialogs for bundles, role templates and holidays`.

---

### Task 5: Mail delivery diagnostics + test-send (backend + console UI)

**Files (backend):**
- Create: `backend/src/main/java/com/workzenhr/platform/tenant/MailDiagnosticsRecorder.java` (plain class, bounded ring buffer + config snapshot; no Spring annotations)
- Modify: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/MailPortConfiguration.java` (expose recorder bean; pass to adapters; record effective config; never record password)
- Modify: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/SmtpMailPortAdapter.java` (optional recorder; record result, no body)
- Modify: `backend/src/main/java/com/workzenhr/platform/infrastructure/mail/LogOnlyMailPortAdapter.java` (optional recorder; record NOT_CONFIGURED)
- Create: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/MailStatusService.java` (+ `MailStatusDto`, `MailTestEmailRequestDto`, `MailTestResultDto`, `MailAttemptDto` records inside application package)
- Create: `backend/src/main/java/com/workzenhr/modules/platformadmin/api/PlatformMailController.java`
- Test: `backend/src/test/java/com/workzenhr/platform/infrastructure/mail/MailPortAdaptersTest.java` (extend), `MailDiagnosticsRecorderTest.java`, `PlatformMailControllerTest.java` (mock service + auth resolver if pattern exists).

**Files (frontend):**
- Create: `frontend/src/modules/platform-admin/ui/MailDeliveryCard.tsx` (read status + test send form)
- Modify: `frontend/src/modules/platform-admin/ui/PlatformSettingsPage.tsx` (replace email section content with mail delivery card; remove notifications tab in Task 6)
- Modify: `frontend/src/modules/platform-admin/ui/PlatformSettingsGeneralSections.tsx`
- Test: `frontend/tests/modules/platform-admin/mail-delivery.test.tsx`.

**Interfaces:**
- `MailDiagnosticsRecorder`:
  - `void configure(String adapter, boolean enabled, String fromAddress, String smtpHost, Integer smtpPort)` (adapter `"SMTP"`/`"LOG_ONLY"`).
  - `void record(MailPort.MailRequest request, MailPort.MailResult result)` stores `at`, `status` (`SENT|NOT_CONFIGURED|FAILED|INVALID`), `category`, `to`, `subject`, `detail`; cap 20 newest-first; thread-safe (`ConcurrentLinkedDeque`/synchronized ArrayDeque).
  - `MailDiagnosticsRecorder.Snapshot snapshot()` returns adapter/enabled/from/smtpHost/smtpPort + recent attempts.
- `MailPortConfiguration`: add `@Bean MailDiagnosticsRecorder mailDiagnosticsRecorder()` and inject into `mailPort(...)`. Keep static `selectMailPort(...)` signatures compatible (add overload accepting recorder; old overload delegates with `null`), existing adapter constructors keep working (add overloads with recorder). Compute adapter label via `instanceof`; resolve host/port display fallback `spring.mail.host`/`spring.mail.port` from `Environment` when `workzenhr.mail.smtp.*` blank. **Never pass/store password in recorder.**
- `MailStatusService`:
  - `MailStatusDto status()` -> `{adapter, enabled, fromAddress, smtpHost, smtpPort, recentAttempts:[...]}` (fromAddress present when configured, else null).
  - `MailTestResultDto sendTest(PlatformActorContextDto actor, MailTestEmailRequestDto body, String ip)` -> validates to, calls `mailPort.send(new MailRequest(null, to, "WorkZen HR mail delivery test", html, text, "MAIL_TEST"))`, writes platform audit log `platform.mail_test_email` with masked/detail result (no password), returns `{status, detail}` truthfully from `MailResult`.
- `PlatformMailController` (`/api/v1/platform/mail`): `GET /status` SUPPORT+, `POST /test-email` OPERATIONS+ with `@Valid` body `{@NotBlank @Email @Size(max=120) String to}`.
- Frontend `MailDeliveryCard`: loads `/api/v1/platform/mail/status`; shows deployment-managed notice ("Outbound mail is configured via deployment environment variables (`workzenhr.mail.*`); values here are read-only."), effective adapter badge, From, SMTP host/port, recent attempts table/list (time, status, category, recipient, detail); test-send form (email input + Send test email button) enabled only for OPERATIONS+ and disabled/short-circuited when adapter `LOG_ONLY` with honest hint (still allowed to call? better disable with hint "Log-only: configure deployment SMTP and workzenhr.mail.enabled=true"); on click POST `/test-email`, toast + refresh status; errors via `InlineErrorMessage`.
- ArchUnit check: recorder lives in `platform.tenant`; adapters/config in `platform.infrastructure`; controller/service in `modules.platformadmin` importing only foundation classes.

- [x] **Step 1: Write failing backend tests** for recorder ring buffer bound/order, recorder configured snapshot (no password field exists), adapters recording SENT/FAILED/NOT_CONFIGURED, controller role gates (SUPPORT GET ok, POST requires OPERATIONS), test-email returns MailPort result verbatim (including NOT_CONFIGURED) and audits without password.
- [x] **Step 2: Implement recorder + adapter/config wiring.** Ensure `MailPortAdaptersTest` existing assertions remain green.
- [x] **Step 3: Implement `MailStatusService` + `PlatformMailController`.** Use existing controller/actor-resolver patterns and `PlatformAuditLogs`.
- [x] **Step 4: Run backend tests.**
- [x] **Step 5: Write failing frontend test** for MailDeliveryCard rendering status, deployment-managed copy, recent attempts, test-send POST and disabled states by role/adapter.
- [x] **Step 6: Implement `MailDeliveryCard` and embed in settings email tab.** Use `Card`/`Badge`/`Button`/`Input` with `rounded-lg`/`shadow-xs`, semantic tokens only.
- [x] **Step 7: Run frontend gates; commit** `Add mail delivery diagnostics and test send`.

---

### Task 6: Settings honesty ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€šÃ‚Â remove dead email/notification settings

**Files (backend):**
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/PlatformSettingsDto.java` (drop `email`, `notifications` and nested records)
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/PlatformSettingsPatchDto.java` (drop `email`, `notifications` and nested patch records)
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/PlatformSettingsServiceImpl.java` (remove defaults/parse/upsert for email & notifications; stored legacy rows ignored on read)
- Test: `backend/src/test/java/com/workzenhr/modules/platformadmin/application/PlatformSettingsServiceImplTest.java` (update constructor/default expectations and assertions; add test that response no longer contains `email`/`notifications` and that a patch with only removed slices is rejected with "At least one settings slice must be provided." where applicable).

**Files (frontend):**
- Modify: `frontend/src/modules/platform-admin/ui/PlatformSettingsPage.tsx` (remove notifications tab/trigger/importer; replace email tab with task 5 `MailDeliveryCard`; drop `email`/`notifications` from save handlers and shape)
- Modify: `frontend/src/modules/platform-admin/ui/PlatformSettingsGeneralSections.tsx` (delete `EmailSettingsSection` and `NotificationsSettingsSection`; update exported `PlatformSettingsShape` by removing `email`/`notifications`; keep `BrandingSettingsSection`)
- Test: `frontend/tests/modules/platform-admin/platform-settings-honesty.test.tsx`.

**Interfaces:**
- `PlatformSettingsDto(platformName, supportEmail, baseDomain, features, maintenance, demoRetention)`.
- `PlatformSettingsPatchDto(platformName, supportEmail, baseDomain, features, maintenance, demoRetention)`.
- Settings page tabs: Branding & general, Email delivery (read-only mail card), Features (existing modules tab as present), Maintenance, Data retention.

- [x] **Step 1: Update/extend failing backend tests** to assert new DTO shape and removed-slice handling; run and confirm failures.
- [x] **Step 2: Implement backend DTO/service cleanup; run backend platformadmin tests.**
- [x] **Step 3: Write failing frontend test** asserting no Notifications tab, no Save email/notifications buttons, no editable email driver/from/host/port inputs, email tab shows read-only deployment-managed mail card.
- [x] **Step 4: Implement frontend cleanup** (shape, tabs, imports); ensure no other component imports removed types/sections.
- [x] **Step 5: Run gates; commit** `Remove inert email and notification settings`.

---

### Task 7: Monitoring queue depths, dead letters, worker/queued run status

**Files (backend):**
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/MonitoringDto.java` (add `QueueDto queue`, `WorkerRunDto lastWorkerRun`, `QueuedRunDto lastQueuedRun`, nested records `DeadLetterDto`)
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/application/MonitoringServiceImpl.java` (optional setters `setJobQueueExecution(JobQueueExecution)`, `setWorkerScheduler(WorkerScheduler)` with `@Autowired(required=false)`; compute queue/dead letters/last runs guarded against exceptions; zero/empty/null when beans absent)
- Test: `backend/src/test/java/com/workzenhr/modules/platformadmin/application/PlatformCompletionInsightsTest.java` (update constructor expectations + add queue/worker presence/absence tests using fake `JobQueuePort`/`JobQueueExecution`/`WorkerScheduler` or mocked beans).

**Files (frontend):**
- Modify: `frontend/src/modules/platform-admin/ui/MonitoringPage.tsx` (extend `MonitoringPayload` with optional `queue`, `lastWorkerRun`, `lastQueuedRun`; add "Background jobs" card)
- Test: `frontend/tests/modules/platform-admin/monitoring-jobs.test.tsx`.

**Interfaces:**
- `MonitoringDto.QueueDto(boolean available, long pending, long processing, long dead, List<DeadLetterDto> deadLetters)`; `DeadLetterDto(String id, String jobName, String trigger, String tenantId, int attempts, Instant enqueuedAt)`.
- `WorkerRunDto(String jobName, boolean success, String message, Instant finishedAt, Instant startedAt, String trigger)` mapped from `WorkerScheduler.LastWorkerRun(summary, result, startedAt, trigger)` + `result.jobName()/success()/message()/finishedAt()`.
- `QueuedRunDto(String jobName, String trigger, String tenantId, boolean success, String message, Instant finishedAt)` mapped from `JobQueueExecution.LastQueuedRun(job, result, finishedAt)`.
- `MonitoringServiceImpl` reads `JobQueueExecution.queue().depths()` keys `pending`/`processing`/`dead` (missing -> 0), `deadLetters(5)`, `getLastRun()` (`Optional`); `WorkerScheduler.getLastRun()`; any exception -> `available=false`/empty/null rather than failing `/monitoring`.
- Frontend card shows counts as StatCards/inline tiles for Pending/Processing/Dead, a dead-letter sample list/table (job, trigger, tenant, attempts, enqueued time), last worker run (status badge success/failed, finished time, message, trigger), last queued run (job, success/failed, finished time, tenant, message); graceful "No worker run recorded yet" / "Queue telemetry unavailable" states.

- [x] **Step 1: Write failing backend monitoring test** with fake queue + worker scheduler wired via optional setters; assert counts/dead letters/last runs serialize; assert null beans yield `queue.available=false`, counts 0, null runs.
- [x] **Step 2: Implement `MonitoringDto` + `MonitoringServiceImpl` changes; keep existing `MonitoringServiceImpl` 4-arg constructor and optional setter pattern so existing tests compile with additive assertions.**
- [x] **Step 3: Run backend tests.**
- [x] **Step 4: Write failing frontend monitoring test** with payload containing queue/runs and with absent fields: assert card content and graceful fallbacks.
- [x] **Step 5: Implement MonitoringPage card** using existing Card/StatCard/StatusBadge/DataTable patterns; keep demo-request triage gate unchanged.
- [x] **Step 6: Run gates; commit** `Surface queue and worker telemetry in monitoring`.

---

### Task 8: Docs, gap documentation, full verification

**Files:**
- Modify: `docs/modules/platform-admin.md` (document Phase 1 console capabilities, role gates, mail diagnostics/test-send, monitoring queue/worker fields, deployment-managed mail env config, manual/comped plan assignment semantics, gateway-confirmed settlement, known gap: no platform-admin session list/revoke API ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€šÃ‚Â sessions only revoked via suspend/delete/reset flows).
- Optionally modify `docs/docs.md` if it indexes platform-admin behavior (keep minimal).

- [ ] **Step 1: Update documentation** accurately reflecting implemented routes/UI.
- [ ] **Step 2: Run full backend gate** `cd backend && bash ./mvnw -B -ntp test`.
- [ ] **Step 3: Run full frontend gates** `cd frontend && npx tsc --noEmit` then `npx eslint .` then `bun test`.
- [ ] **Step 4: Check `git status`** for untracked files imported by changes, then commit docs and any fixes (`Document phase 1 operator console and known gaps`).
- [ ] **Step 5: Push branch `feat/platform-phase-1`, open PR** with summary + test evidence, no generated footer; merge when CI green (per repo workflow, only after all checks pass).

## Self-Review

- **Spec coverage:** Tenant detail profile/domain/verify/reset/overrides (Task 1ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã¢â‚¬Å“2); dead payment retry replaced with renewal-order (Task 2); billing role gates + manual/comped labeling (Task 3); bundle/template/holiday edit dialogs (Task 4); mail health + send-test + deployment-managed email honesty (Task 5); remove notification settings + email/patch honesty (Task 6); monitoring queue/dead letters/worker depth (Task 7); sessions list/revoke documented gap + final gates (Task 8). Signup stays free-plan-only because no signup/checkout UI is touched; Phase 2 Billing purchase remains open; no settlement fabrication introduced.
- **Architecture compliance:** New foundation `MailDiagnosticsRecorder` in `platform.tenant`; platformadmin depends only on allowed foundations; `platform.infrastructure`/`platform.tenant` do not import business modules. MonitoringServiceImpl already lives in platformadmin and imports `platform.worker` foundation classes (allowed).
- **Constructor/test stability:** Existing 4-arg `MonitoringServiceImpl` constructor kept; optional setters follow existing pattern. Adapter constructors keep old signatures via delegating overloads; `MailPortConfiguration.selectMailPort` keeps old overload. `PlatformSettingsDto`/`TenantDto`/`MonitoringDto` record-shape changes are compiled and tests updated in same commits.
- **Unknowns to verify during execution:** exact existing `ManageSubscriptionDialog`/`PlanEditorDialog` prop wiring and inline dialog JSX in Subscriptions/Plans pages; `PlatformAccessBundleController`/`PlatformRoleTemplateController`/`PlatformGlobalHolidayController` PUT field requirements (slug ignored on PUT) and frontend payload builders; exact `WorkerJobResult`/`DailyOpsSummary` accessor names; `PlatformSettingsServiceImplTest` constructor call updates; whether `MailPortAdaptersTest` asserts constructor visibility; whether `TenantDetailPage` defines `TenantDetailPayload` inline or in types file. Verify with grep/read before editing each file.
