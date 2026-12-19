# approvals module — port notes

Java package: `com.workzenhr.approvals` (`backend/src/main/java/com/workzenhr/approvals/`)
TS source: `D:\hrms\src\modules\approvals` (read-only)

## Source files read

- `D:\hrms\src\modules\approvals\types.ts` — `WorkflowLevel`, `WorkflowRow`, `ApproverOptions`, `InboxRow`
- `D:\hrms\src\modules\approvals\index.ts` — barrel exports
- `D:\hrms\src\modules\approvals\api\approvals\workflows\route.ts` — GET, POST
- `D:\hrms\src\modules\approvals\api\approvals\workflows\[id]\route.ts` — PATCH, DELETE
- `D:\hrms\src\modules\approvals\api\approvals\approvers\route.ts` — GET
- `D:\hrms\src\modules\approvals\api\approvals\chain\route.ts` — GET
- `D:\hrms\src\modules\approvals\api\approvals\inbox\route.ts` — GET (+ cross-module summary enrichment)
- `D:\hrms\src\app\api\v1\tenant\approvals\{workflows,workflows/[id],approvers,chain,inbox}` — thin re-export stubs confirming the real paths
- `D:\hrms\src\modules\approvals\repositories\approval.repository.server.ts` — workflow CRUD, approver picker, inbox step list
- `D:\hrms\src\modules\approvals\validators\workflow.schema.ts` — zod: level/create/patch schemas, criteria ranges, chain query
- `D:\hrms\src\modules\approvals\services\approval-chain.ts` — `APPROVAL_MODULES`, `MODULE_LABELS`, `WIRED_APPROVAL_MODULES` (only `LEAVE`), `parseLevels`, `normalizeLevels`, `levelMatches`, `currentStep`, `actorCanAct`, types `ApprovalLevel`/`ApprovalContext`/`ApprovalLevelCriteria`
- `D:\hrms\src\modules\approvals\services\approval-workflow.server.ts` — barrel re-export
- `D:\hrms\src\modules\approvals\services\approval-workflow-start.server.ts` — `resolveApprover`, `startApprovalChain`
- `D:\hrms\src\modules\approvals\services\approval-workflow-decision.server.ts` — `recordStepDecision`, `getChain`, `ChainOutcome`
- `D:\hrms\src\modules\approvals\services\approval-workflow-guards.server.ts` — `excludeRequesterFromRecipients`, `isSelfAssignedApprover`, `hasNoEligibleRoleApprovers`, `unknownCriteriaIds`, `ResolvedApprover`
- `D:\hrms\src\modules\approvals\services\approval-workflow-notify.server.ts` — `roleHolderIds`, `surfaceNoEligibleRoleApprovers`
- `D:\hrms\src\modules\approvals\services\approval-workflow-validation.server.ts` — `assertLevelsResolvable`
- `D:\hrms\src\modules\approvals\ui\ApprovalsPage.tsx`, `ApprovalWorkflowCard.tsx`, `ApprovalWorkflowDialog.tsx`, `ApprovalsInbox.tsx` — frontend call paths / methods (`api.get/post/patch/del` on `/api/v1/tenant/approvals/...`)
- `D:\hrms\prisma\schema.prisma` lines 1566-1606 — `ApprovalWorkflow`, `ApprovalStep` (no `@@map`, so snake_case table names)

## Prisma models -> Java entities

| Prisma model | Java entity | Table | Id | Notes |
|---|---|---|---|---|
| `ApprovalWorkflow` | `domain/ApprovalWorkflow.java` | `approval_workflow` | `String` (cuid) | Tenant-scoped (`tenant_id`). `module` -> `@Enumerated(STRING) ApprovalModule`; `levels` stays a JSON `String` (`TEXT` column) as in Prisma; `deletedAt` soft-delete kept. Partial unique index (tenant+module+name where `deletedAt IS NULL`) is migration-only in Prisma — not represented in JPA. |
| `ApprovalStep` | `domain/ApprovalStep.java` | `approval_step` | `String` (cuid) | Tenant-scoped. `module` -> `ApprovalModule`, `approverType` -> `ApproverType`, `status` -> `ApprovalStepStatus` (all `@Enumerated(STRING)`). `workflowId` kept as plain `String` column (Prisma relation `ApprovalWorkflow?` not mapped as JPA association, per simple-types rule). |
| (const list, not a model) | `domain/ApprovalModule.java` | — | — | `LEAVE, WFH, ATTENDANCE_CORRECTION, EXPENSE, LETTER, EXIT, EMPLOYEE_PROFILE` from `APPROVAL_MODULES`. |
| (const list, not a model) | `domain/ApproverType.java` | — | — | `MANAGER, ROLE, USER` from `APPROVER_TYPES`. |
| (string default, not a model) | `domain/ApprovalStepStatus.java` | — | — | `PENDING, APPROVED, REJECTED, SKIPPED`. |

Repositories (`infrastructure/`): `ApprovalWorkflowRepository extends JpaRepository<ApprovalWorkflow, String>`,
`ApprovalStepRepository extends JpaRepository<ApprovalStep, String>`, with derived finders matching the
repository/engine queries (list by tenant excluding soft-deleted, find by id+tenant, active-by-module,
chain by entity ordered by level, first pending step, inbox by approver user / approver role).

## Endpoints

Base path (real frontend path): `/api/v1/tenant/approvals`. Controller: `api/ApprovalsController.java`.
All methods return `ApiResponse<...>` from `com.workzenhr.common`.

| Verb + path | TS route | Java method |
|---|---|---|
| `GET /api/v1/tenant/approvals/workflows` | `approvals/workflows/route.ts` GET | `ApprovalsController.listWorkflows` -> `ApprovalWorkflowService.listWorkflows` |
| `POST /api/v1/tenant/approvals/workflows` (201) | `approvals/workflows/route.ts` POST | `ApprovalsController.createWorkflow` -> `ApprovalWorkflowService.createWorkflow` |
| `PATCH /api/v1/tenant/approvals/workflows/{id}` | `approvals/workflows/[id]/route.ts` PATCH | `ApprovalsController.updateWorkflow` -> `ApprovalWorkflowService.updateWorkflow` |
| `DELETE /api/v1/tenant/approvals/workflows/{id}` | `approvals/workflows/[id]/route.ts` DELETE | `ApprovalsController.deleteWorkflow` -> `ApprovalWorkflowService.deleteWorkflow` |
| `GET /api/v1/tenant/approvals/approvers` | `approvals/approvers/route.ts` GET | `ApprovalsController.listApprovers` -> `ApprovalWorkflowService.listApprovers` |
| `GET /api/v1/tenant/approvals/inbox` | `approvals/inbox/route.ts` GET | `ApprovalsController.listInbox` -> `ApprovalChainService.listInbox` |
| `GET /api/v1/tenant/approvals/chain?entityType=&entityId=` | `approvals/chain/route.ts` GET | `ApprovalsController.getChain` -> `ApprovalChainService.getChain`; step details (approver/actor emails, notes) only for `approvals:manage`/`*` holders or chain participants (named approver/actor, or a role a PENDING step targets), else 403 |
| `GET /api/v1/tenant/approvals/delegations` | (new, #111) | `ApprovalsController.listDelegations` -> `ApprovalDelegationService.listDelegations` |
| `GET /api/v1/tenant/approvals/delegations/options` | (new, #111) | `ApprovalsController.delegationOptions` -> `ApprovalDelegationService.delegationOptions` |
| `POST /api/v1/tenant/approvals/delegations` (201) | (new, #111) | `ApprovalsController.createDelegation` -> `ApprovalDelegationService.createDelegation` |
| `DELETE /api/v1/tenant/approvals/delegations/{id}` | (new, #111) | `ApprovalsController.revokeDelegation` -> `ApprovalDelegationService.revokeDelegation` |

11 endpoints total. There is no TS `GET /workflows/{id}` route, so none was invented.
`{id}`, `entityId`, `workflowId` are `String` (cuid per Prisma).
Chain query shape mirrors `ApprovalChainQuerySchema` (`entityType` 2-40 chars, `entityId` 2-60 chars) — validation is the service impl's job.

## Service interfaces + methods

### `application/ApprovalWorkflowService.java` (workflow-definition aggregate)

- `ApprovalWorkflowListResponse listWorkflows(String tenantId)`
- `ApprovalWorkflowCreatedResponse createWorkflow(String tenantId, CreateApprovalWorkflowRequest, String actorEmail, String actorRole)`
- `ApprovalWorkflowUpdatedResponse updateWorkflow(String tenantId, String workflowId, UpdateApprovalWorkflowRequest, String actorEmail, String actorRole)`
- `ApprovalWorkflowDeleteResponse deleteWorkflow(String tenantId, String workflowId, String actorEmail, String actorRole)`
- `ApproverOptions listApprovers(String tenantId)`
- `void assertLevelsResolvable(String tenantId, List<ApprovalWorkflowLevel>)` — TS `assertLevelsResolvable`
- `ResolvedApprover resolveApprover(String tenantId, String employeeId, ApprovalWorkflowLevel)` — TS `resolveApprover`; nullable result
- `List<String> roleHolderIds(String tenantId, String role)` — TS `roleHolderIds`

### `application/ApprovalChainService.java` (step/chain aggregate + engine)

- `InboxResponse listInbox(String tenantId, String userId, String role)`
- `ApprovalChainResponse getChain(String tenantId, String entityType, String entityId)` — TS `getChain` + `currentStep` folded into the response
- `StartChainResult startApprovalChain(StartChainInput)` — TS `startApprovalChain`
- `RecordStepDecisionResult recordStepDecision(RecordStepDecisionInput)` — TS `recordStepDecision`
- `List<ApprovalWorkflowLevel> parseLevels(String levelsJson)`, `NormalizeLevelsResult normalizeLevels(List<ApprovalWorkflowLevel>)`, `boolean levelMatches(ApprovalWorkflowLevel, ApprovalContext)` — pure primitives from `approval-chain.ts`
- `ApprovalStep currentStep(List<ApprovalStep>)`, `boolean actorCanAct(ApprovalStep, String userId, String role)` — pure primitives
- `List<String> excludeRequesterFromRecipients(List<String>, String)`, `boolean isSelfAssignedApprover(String, String)`, `boolean hasNoEligibleRoleApprovers(ApprovalStep, List<String>, String)`, `UnknownCriteriaIds unknownCriteriaIds(List<ApprovalWorkflowLevel>, Set<String>, Set<String>)` — pure guards

DTOs are records in `application/` (one public type per file): request/response records for the routes
(`CreateApprovalWorkflowRequest`, `UpdateApprovalWorkflowRequest`, `ApprovalWorkflowListResponse`,
`ApprovalWorkflowCreatedResponse`, `ApprovalWorkflowUpdatedResponse`, `ApprovalWorkflowDeleteResponse`,
`WorkflowRow`, `ModuleOption`, `ApproverOptions`, `ApproverOptionUser`, `InboxResponse`, `InboxRow`,
`ApprovalChainResponse`, `ApprovalChainStep`), engine records (`StartChainInput`, `StartChainResult`,
`RecordStepDecisionInput`, `RecordStepDecisionResult`, `ApprovalContext`, `ResolvedApprover`,
`NormalizeLevelsResult`, `UnknownCriteriaIds`), level records (`ApprovalWorkflowLevel`,
`ApprovalWorkflowLevelCriteria`), and enums `ChainOutcome`, `ApprovalDecisionAction`.
`ApprovalWorkflowServiceImpl` and `ApprovalChainServiceImpl` implement the definitions and the chain engine (Wave G):
level normalisation (max 5, ROLE needs a role, USER must exist, MANAGER depth 1..5, criteria range checks),
leave-type/department existence validation, MANAGER -> ROLE -> USER approver resolution, chain start with
SKIPPED steps when no approver resolves, decision guards (assignee-only, PENDING-only, 409 otherwise, rejection
skips the remaining steps), inbox from PENDING steps, and the pure helpers (`parseLevels`, `normalizeLevels`,
`levelMatches`, `currentStep`, `actorCanAct`, `excludeRequesterFromRecipients`, `isSelfAssignedApprover`,
`hasNoEligibleRoleApprovers`, `unknownCriteriaIds`). Borrowed employee/user/leave-type/department data is read
through `infrastructure/ApprovalsDirectoryReadModel` (SQL only — no cross-module import). Still deferred: notification
writes and email fan-out (leave's own decision notification still fires).

**LEAVE, EXPENSE and ATTENDANCE_CORRECTION are now wired end to end** (2026-12-12): `platform.tenant.ApprovalChainPort`
(`modules/approvals/infrastructure/ApprovalChainPortAdapter`) lets the leave module start a chain
on submit and record decisions without importing this module. Leave only finalises when the engine
reports `APPROVED`/`REJECTED`; a `CONTINUE` answer leaves the request `PENDING` and returns
`pendingApproval=true` + `nextLevel`; cancel closes pending steps as `SKIPPED`. The inbox now lists
**only the actionable level** (later levels would be dead buttons — the engine answers 409) and
LEAVE/EXPENSE rows are titled from `LeaveApprovalSummaryPort` / `ExpenseApprovalSummaryPort`
("Asha Rao · Casual Leave", "22 – 23 Dec 2026 · 2 days"; "Asha Rao · Airport taxi",
"TRAVEL · 1250.50 · 2026-12-12"), falling back to the generic row when a summary is unavailable.
Expense claims start the chain on submit (and on create-with-submit), stay `SUBMITTED` through
intermediate levels, and transition only on the engine's final answer; expense rows link to
`/app/expenses?claim=<id>`, which the claims tab opens directly. Attendance corrections start the
chain on request and keep the request `PENDING` (attendance record untouched) until the last level
approves; correction rows read "Asha Rao · Attendance correction", "2026-12-13 · in 18:53 · Level 1"
and link to `/app/attendance?tab=corrections`. Punch times in that line come from the record's
wall-clock values — the tenant-timezone rendering gap is tracked separately.

**EMPLOYEE_PROFILE (issue #108, 2026-12-19)**: ESS profile change requests start a chain with
entity type `EMPLOYEE_PROFILE_CHANGE_REQUEST`. HR decisions are recorded from the employee record
(`PATCH /employees/{id}/profile-change-requests/{requestId}`) through `ApprovalChainPort`; only a
final `APPROVED` answer applies the proposed edits, and an intermediate level keeps the request
`PENDING`. Inbox rows are enriched by `EmployeeProfileApprovalSummaryPort` ("Asha Rao · Profile
change", "Phone, Address · Level 1") and link to the employee's profile tab. Without a configured
workflow the request still waits for an explicit HR decision, so a profile edit is never a direct
write.

`createWorkflow` now accepts LEAVE, WFH, EXPENSE, ATTENDANCE_CORRECTION and EMPLOYEE_PROFILE and
still refuses modules with no consumer (422) instead of accepting a workflow that would never fire.

## Decision cockpit: delegation, TAT and rejection reasons (#111)

**Out-of-office delegation** (`ApprovalDelegationService` + `ApprovalDelegationServiceImpl`,
`domain/ApprovalDelegation`, `infrastructure/ApprovalDelegationRepository`, migration
`V58__approval_delegations.sql`):

- A delegator hands their approval queue to another active tenant user for a window
  (start/end, optional module scope, optional note). Rules: no self-delegation, known
  active delegate, end after start, end in the future, at most 90 days, no overlapping
  handover for the same module scope. Revocation is a soft `revokedAt` stamp, idempotent,
  and only the delegator can do it.
- `GET /inbox` now returns `incomingDelegations` / `outgoingDelegations` alongside `rows`;
  delegated rows carry `delegatedFromEmail` so the UI never silently impersonates the
  original approver. Both sides get a banner in the Inbox and a panel on
  Approvals → Delegation.
- `recordStepDecision` authorises a delegate when an active delegation covers the step's
  module. **Honest limit:** the owning module's own approver gate runs before the chain
  (leave still requires `leave:approve` + HR/owner role, per its deferred manager branch),
  so delegation widens *whose inbox* a step appears in, not what the delegate is allowed
  to do. Role-based steps (`approverUserId` null) are not delegated.

**TAT visibility**: every Inbox row shows its age from `createdAt` with a green/amber/red
badge (`frontend/src/modules/approvals/services/approval-tat.ts`, thresholds 24h/48h).
This is display only; an SLA policy with breach actions/escalation belongs to the
backend workflow engine tracked in #80.

**Rejection reasons**: a rejection now requires a non-blank note in the chain engine,
leave and WFH. The leave decision notification already carries the note in its body, so
the requester sees the reason in Inbox → Updates; the Inbox reject dialog and bulk bar
enforce the note before calling the API.

## Cross-module needs (TODO — intentionally NOT imported)

- TODO(auth/session): `requireTenantContext({ permission: "approvals:manage" })`, maintenance-mode
  `assertNotMaintenance(ctx, "approvals")`, and the `TENANT_ROLES` catalogue live in the auth/shared
  modules. The controller currently stubs identity with headers (`X-Tenant-Id`, `X-Actor-Email`,
  `X-Actor-Role`, `X-User-Id`, `X-User-Role`) — replace with the security context when that port lands.
- TODO(identity/users): `TenantUser` reads — approver picker (`listApproverUsers`), `resolveApprover`
  (USER/ROLE/MANAGER resolution), `roleHolderIds`, requester-login lookup in `startApprovalChain`.
  Kept as ids/emails/roles only.
- TODO(employees/org): `Employee.managerId` chain walk in `resolveApprover`; `Department` existence check
  in `assertLevelsResolvable` (criteria `departmentIds`).
- DONE(leave, expenses, corrections): chains start on leave submit (leave-type/days/department
  criteria from the leave module's own facts), on expense submit and on correction requests
  (department criteria via `EmployeeDirectoryPort.departmentIdOf`); decisions go through the port.
  `createWorkflow` accepts only the modules that consume chains — letter/exit remain TODO.
- DONE(inbox summaries): `LeaveApprovalSummaryPort`, `ExpenseApprovalSummaryPort` and
  `CorrectionApprovalSummaryPort` (module-owned adapters) enrich LEAVE, EXPENSE_CLAIM and
  ATTENDANCE_CORRECTION rows. Still TODO for `LetterRequest`, `ExitRecord`; those keep the generic
  `entityType`/`Level N` row and the `/app/dashboard` fallback link.
- TODO(notifications): `Notification` creation in `startApprovalChain` / `recordStepDecision` /
  `surfaceNoEligibleRoleApprovers` (communications module or a notification port).
- TODO(audit): `writeTenantAudit` (`approval.workflow.created/updated/deleted`,
  `approval.chain.level_skipped`, `approval.chain.no_eligible_approvers`) — `TenantAuditLog` is not
  owned by this module; actor email/role params on the service methods exist for this.
- TODO(platform/email): `getSettings` + `emailEnabledForKind(settings, "LEAVE")` + `sendEmail` mirror
  in `startApprovalChain` (LEAVE approval-pending email). Log-only failure semantics must be preserved.
- DONE(transactions): `ApprovalChainPortAdapter` runs inside the caller's transaction
  (`@Transactional` joining the leave create/decide transaction), so a step decision and the
  request's status/balance write commit or roll back together.

## Porting risks / TODOs

- `ApprovalWorkflow.levels` is JSON text. `parseLevels`/`normalizeLevels` semantics (max 5 levels,
  ROLE requires role, USER requires user, managerDepth clamped 1-5, criteria kept as-is, malformed
  JSON -> no chain) must be reimplemented exactly in the service impl; criteria ranges
  (`minDays<=maxDays`, `minAmount<=maxAmount`) were zod refinements — enforce in impl.
- Prisma string columns became enums (`module`, `approverType`, `status`). Legacy/unknown DB values
  would fail deserialisation; confirm DB CHECK/constraint parity at migration time, or fall back to `String`.
- `String` ids use `GenerationType.UUID`; Prisma used `cuid()`. Generated ids will differ in format
  from legacy rows — acceptable only if no client parses cuid shape (frontend treats ids as opaque strings).
- TS create/update responses nest the payload (`{ workflow: { id } }`, `{ workflow: { id, isActive } }`);
  the Java DTOs flatten it (`ApprovalWorkflowCreatedResponse(id)`, `ApprovalWorkflowUpdatedResponse(id, isActive)`).
  Frontend port must adjust, or the impl/controller must re-nest.
- TS `PATCH` distinguishes absent key vs `description: null` (clearable); the Java record collapses
  both to `null` = unchanged. Impl cannot clear `description` — revisit with Jackson `JsonNode`/optional if needed.
- TS timestamps serialise as ISO strings; Java DTOs use `LocalDateTime` (Jackson ISO-8601). Verify
  the ported frontend's date handling.
- TS `recordStepDecision` tx atomicity (above) is the highest-risk behavioural item; intermediate
  approve-without-tx behaviour also matters.
- No `GET /workflows/{id}` exists upstream; UI edits from the list row state. Do not add without a TS route.
- `surfaceNoEligibleRoleApprovers` is log-only (never fails the chain) — the impl must keep that
  failure isolation, including using the global (non-tx) client for the requester notification.
