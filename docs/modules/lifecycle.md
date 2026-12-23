# Lifecycle module (Java port)

Source (READ ONLY): `D:\hrms\src\modules\lifecycle` + thin stubs in
`D:\hrms\src\app\api\v1\tenant\{onboarding,lifecycle}` (stubs re-export the
module `api/` files; the module files are the real routes).
Target: `D:\workzenhr\backend\src\main\java\com\workzenhr\lifecycle`
(`api/`, `application/`, `domain/`, `infrastructure/`).

## Source files read

- `types.ts` — DTOs: `HrTaskTemplateDTO`, `HrTaskDTO`, `ProbationDTO`,
  `ExitSettlement`, `ExitRecordDTO` (incl. optional `taskCounts`).
- `api/onboarding/route.ts`, `api/lifecycle/{exits,exits/[id],exits/[id]/settle,probation,tasks,tasks/[id],templates,templates/[id]}/route.ts`
  — all routes require perm `lifecycle:manage` (onboarding: OWNER only);
  mutations also call `assertNotMaintenance(ctx, "lifecycle")`.
- `validators/{exit,probation,task,template}.schema.ts` — zod schemas
  mirrored as jakarta.validation constraints on the request records.
- `repositories/{exit,probation,task,template}.repository.server.ts`.
- `services/`: `exit.service.server.ts` (barrel) + `exit-query|exit-initiate|exit-cancel|exit-settle|exit-context.server.ts`,
  `exit-calculations.server.ts` (F&F numbers), `lifecycle-mappers.server.ts` (DTO mappers, labels, notifications),
  `onboarding.service.server.ts`, `probation.service.server.ts`,
  `task.service.server.ts`, `template.service.server.ts`.
- `ui/` call sites: `OnboardingTab.tsx` (TASKS_URL), `ProbationTab.tsx`,
  `ExitsTab.tsx` + `exit-constants.ts` (EXITS_URL), `TemplatesTab.tsx`,
  `SettlementPreviewDialog.tsx` (uses GET detail + its embedded preview),
  `exit-types.ts` (`ExitFnfPreview`, `ExitDetailResponse`).
- `prisma/schema.prisma`: `HrTaskTemplate`, `HrTask`, `ExitRecord`
  (and `Employee` fields read by probation/exit flows).

## Models -> entities

| Prisma model | Java entity | Table (`@Table`) | Notes |
|---|---|---|---|
| `HrTaskTemplate` | `domain/HrTaskTemplate.java` | `hr_task_template` | `@@index([tenantId,kind,active])` kept. id is cuid `String` -> `String` + `GenerationType.UUID`. |
| `HrTask` | `domain/HrTask.java` | `hr_task` | Indexes `([tenantId,kind,status])`, `([tenantId,employeeId])` kept. `employeeId`/`templateId`/`exitRecordId` scalar FKs (employees module boundary). `dueDate` stays `String` YYYY-MM-DD (Prisma type). |
| `ExitRecord` | `domain/ExitRecord.java` | `exit_record` | `@@unique([tenantId,employeeId,lastWorkingDate])` + `@@index([tenantId,status])` kept. `settlement` stays a JSON `String` (TEXT). `noticeDate`/`lastWorkingDate` stay `String`. |
| `Employee` (probation half) | — **no entity** | — | Probation is a read projection, not a table: `employmentStatus=PROBATION`, `probationMonths`, `joiningDate`, `confirmedAt` on the employees module's Employee. Surfaced as `ProbationDto`; confirm = employee status transition (cross-module, see TODOs). |
| (onboarding checklist) | — **no entity** | — | `getOnboardingChecklist` computes items from cross-module counts + tenant industry/about. Surfaced as `OnboardingChecklistDto`. |

All entities: `tenantId` column, no Lombok, explicit getters/setters,
`@PrePersist/@PreUpdate` timestamps. Status/kind/category/type are plain
`String` with the Prisma enum values documented (no Java enums — values are
DB strings in TS and extensible).

## Endpoints

Real paths are the stub paths under `/api/v1/tenant/...`. One controller
method per TS route handler; every method delegates to a service interface
and returns `ApiResponse<...>` (`com.workzenhr.common.ApiResponse`).

| Method & path | TS route | Java controller method | Returns (`ApiResponse<...>`) |
|---|---|---|---|
| GET `/api/v1/tenant/onboarding` | `api/onboarding/route.ts` GET | `OnboardingController.getOnboardingChecklist` | `OnboardingChecklistDto` |
| GET `/api/v1/tenant/lifecycle/exits` | `exits/route.ts` GET | `ExitController.listExits` | `ExitListResponseDto` (`{rows}`) |
| POST `/api/v1/tenant/lifecycle/exits` (201) | `exits/route.ts` POST | `ExitController.initiateExit` | `ExitResponseDto` (`{exit}`) |
| GET `/api/v1/tenant/lifecycle/exits/{id}` | `exits/[id]/route.ts` GET | `ExitController.getExitDetail` | `ExitDetailResponseDto` (`{exit,tasks,preview}`) |
| PATCH `/api/v1/tenant/lifecycle/exits/{id}` | `exits/[id]/route.ts` PATCH | `ExitController.cancelExit` | `ExitResponseDto` |
| POST `/api/v1/tenant/lifecycle/exits/{id}/settle` | `exits/[id]/settle/route.ts` POST | `ExitController.settleExit` | `ExitResponseDto` |
| GET `/api/v1/tenant/lifecycle/probation` | `probation/route.ts` GET | `ProbationController.listProbation` | `ProbationListResponseDto` (`{rows}`) |
| POST `/api/v1/tenant/lifecycle/probation` | `probation/route.ts` POST | `ProbationController.confirmProbation` | `ProbationConfirmResponseDto` (`{employee:{id}}`) |
| GET `/api/v1/tenant/lifecycle/tasks?kind&status&employeeId&page&pageSize` | `tasks/route.ts` GET | `TaskController.listTasks` | `TaskListResponseDto` (`{rows,total,page,pageSize}`) |
| POST `/api/v1/tenant/lifecycle/tasks` (201) | `tasks/route.ts` POST | `TaskController.createTask` | `TaskResponseDto` (`{task}`) |
| PATCH `/api/v1/tenant/lifecycle/tasks/{id}` | `tasks/[id]/route.ts` PATCH | `TaskController.patchTask` | `TaskResponseDto` |
| DELETE `/api/v1/tenant/lifecycle/tasks/{id}` | `tasks/[id]/route.ts` DELETE | `TaskController.deleteTask` | `OkDto` (`{ok:true}`) |
| GET `/api/v1/tenant/lifecycle/templates` | `templates/route.ts` GET | `TemplateController.listTemplates` | `TemplateListResponseDto` (`{rows}`) |
| POST `/api/v1/tenant/lifecycle/templates` (201) | `templates/route.ts` POST | `TemplateController.createTemplate` | `TemplateResponseDto` (`{template}`) |
| PATCH `/api/v1/tenant/lifecycle/templates/{id}` | `templates/[id]/route.ts` PATCH | `TemplateController.patchTemplate` | `TemplateResponseDto` |
| DELETE `/api/v1/tenant/lifecycle/templates/{id}` | `templates/[id]/route.ts` DELETE | `TemplateController.deleteTemplate` | `OkDto` (`{ok:true}`) |

Wrapper DTOs preserve the exact TS JSON shapes (`{rows}`, `{exit}`,
`{task}`, `{template}`, `{ok:true}`), so ported UI call sites keep working.

### Tenant/actor context (placeholder)

TS routes build the actor from the session (`requireTenantContext` +
permission `lifecycle:manage`, OWNER gate for onboarding,
`assertNotMaintenance`). The Java `tenant`/`auth` foundations are still
package-info only and cross-module imports are banned, so controllers read
`X-Tenant-Id` / `X-Actor-Email` / `X-Actor-Role` headers and build
`LifecycleActorContext` / `OnboardingContext`. **TODO(auth):** replace with
the tenant/auth resolver, re-add the `lifecycle:manage` permission check,
the OWNER gate, and the maintenance gate — none of that is enforced yet.

## Services (interfaces only, no impls)

| Java interface | TS source | Methods |
|---|---|---|
| `application/ExitService` | `exit.service.server.ts` (+ query/initiate/cancel/settle splits, `exit-calculations.server.ts`) | `listExits`, `initiateExit`, `getExitDetail`, `previewSettlement` (**interface method only** — the TS preview has no standalone route; it is embedded in GET detail), `cancelExit`, `settleExit` |
| `application/ProbationService` | `probation.service.server.ts` | `listProbation`, `confirmProbation` |
| `application/TaskService` | `task.service.server.ts` | `listTasks`, `createTask`, `patchTask`, `deleteTask` |
| `application/TemplateService` | `template.service.server.ts` | `listTemplates`, `createTemplate`, `patchTemplate`, `deleteTemplate` |
| `application/OnboardingService` | `onboarding.service.server.ts` | `getOnboardingChecklist` |

DTO records (one public type per file, `application/`): requests
`ExitInitiateRequestDto`, `ExitCancelRequestDto`, `ExitSettleRequestDto`,
`ProbationConfirmRequestDto`, `TaskCreateRequestDto`, `TaskPatchRequestDto`,
`TaskListQueryDto`, `TemplateCreateRequestDto`, `TemplatePatchRequestDto`;
responses `HrTaskTemplateDto`, `HrTaskDto`, `ProbationDto`,
`ExitSettlementDto`, `ExitTaskCountsDto`, `ExitRecordDto`, `ExitPreviewDto`,
`OnboardingChecklistItemDto`, `OnboardingChecklistDto`,
`ProbationConfirmedEmployeeDto`, `OkDto`, and wrappers `ExitListResponseDto`,
`ExitResponseDto`, `ExitDetailResponseDto`, `ProbationListResponseDto`,
`ProbationConfirmResponseDto`, `TaskListResponseDto`, `TaskResponseDto`,
`TemplateListResponseDto`, `TemplateResponseDto`.
Money fields are `BigDecimal` (TS `number`, INR); dates that are Prisma
`String` stay `String`; `Instant` fields serialize as ISO-8601.

Repositories (`infrastructure/`): `HrTaskTemplateRepository`,
`HrTaskRepository` (incl. the optional-filter paginated `search` mirroring
`listTasks`, and the per-exit progress query), `ExitRecordRepository`
(register capped via `Pageable.ofSize(100)` in the impl, active-exit probe,
tenant-scoped find).

## Cross-module TODOs

- **Payroll settlement links (the big one).** `computeExitNumbers`
  (exit-calculations.server.ts) reads: latest `SalaryStructure` for the
  employee (else `Employee.salaryMonthly`) for the salary base; tenant
  leave-year policy + paid `LeaveBalance`s (with carry-forward) for
  encashment; open `AssetAssignment` count. `settleExit` additionally has
  the PAY-N04 double-pay guard: it blocks with 409 `PAYSLIP_EXISTS_FOR_LWD_MONTH`
  if an APPROVED/PAID payslip exists for the LWD month. The Java impl must
  consume payroll/leave/assets contracts — none exist yet; do **not**
  import those modules (ArchUnit). Settlement amounts land as a
  JSON string in `ExitRecord.settlement` in TS; whether Java keeps that or
  writes a real payroll F&F payslip/run link is an open payroll-module
  decision (`ExitSettlementDto` is the wire shape either way).
- **Employees module:** employee lookups/joins (`employeeName/code`,
  designation/department titles, joiningDate), status transitions
  (PROBATION->ACTIVE on confirm; ->NOTICE_PERIOD on initiate;
  restore PROBATION/ACTIVE on cancel; ->EXITED + exitDate on settle),
  `EmployeeEvent` writes, probation list source.
- **Auth/tenant:** session revoke on settle (`TenantUser`/`Session`),
  tenant industry/about + counts for the onboarding checklist (departments,
  employees, leave types, payroll rules, office locations — organization /
  employees / leave / payroll / attendance(? locations) modules),
  notifications (`notifyEmployeeUser`), tenant audit writes, permission
  `lifecycle:manage`, maintenance gate, OWNER gate. Business failures in TS
  are `ApiError` with codes (404/409/422); Java impls should throw
  `com.workzenhr.common.BusinessException` until an HTTP error-mapping
  convention exists.
- **Tasks on exit finalise:** `assertExitTaskMutable` (409 EXIT_FINALISED)
  needs the exit status — available via `ExitRecordRepository` in-module.

## Risks / uncertainties

- **Table naming:** Prisma schema has no `@@map`, so Postgres tables are the
  quoted model names (`"HrTask"`, `"ExitRecord"`, …). Entities here use
  snake_case (`hr_task`, `exit_record`, `hr_task_template`) per the port
  brief. A migration/rename (or `ddl` alignment) is required before running
  against a TS-populated DB; column names likewise snake_cased.
- **ID generation:** Prisma ids are cuid strings; Java uses
  `GenerationType.UUID` string ids. Type-compatible (`String`, length 64)
  but generated values differ in form — fine for new rows, must not collide
  with existing cuid rows (they won't).
- **Header-based context** (see above) is a placeholder and trusts
  caller-supplied tenant/actor headers — must be replaced before any
  non-dev exposure.
- **PATCH null vs absent:** TS zod distinguishes absent (leave unchanged)
  from explicit `null` (clear) for nullable fields; Jackson records cannot,
  so both arrive as Java `null`. The impl must pick one convention
  (treat null as "clear nullable fields, ignore others" per TS field
  nullability) and document it.
- **Money/rounding:** TS rounds F&F components with `Math.round` on JS
  numbers; `BigDecimal` impl must reproduce rounding (HALF_UP to 0 dp for
  earned/encashment/net) or amounts will drift by 1 INR vs TS.
- **`Instant` JSON format:** TS returns `Date.toISOString()` (`...Z` with
  millis); Jackson's default Instant serialization is ISO-8601 — close, but
  exact formatting should be pinned by a shared Jackson config (common).
- **No service impls, no `@Service` beans:** the app will not start serving
  these routes until impls exist (controllers currently have no bean to
  inject). Compile verified: `mvn compile` reports zero lifecycle errors
  (pre-existing errors in the parallel `payroll` module only).
- **Unused TS surface:** `exit.service.server.ts` barrel, `EXIT_TYPE_LABELS`
  and `toExitDTO/toTaskDTO/toTemplateDTO` mappers, audit/notification
  side-effects and RLS transactions (`withRlsTransaction`) have no Java
  counterpart yet — they belong to the impl slice.

## Offer e-sign mirror (issue #116, V66)

Offers keep their own esign_status (NOT_REQUESTED | PENDING | SENT | SIGNED |
DECLINED | EXPIRED) plus esign_envelope_id and esign_signed_document_id.
The documents module owns the envelope (document_signature_request, subject
OFFER) and mirrors state through platform.tenant.OfferEsignPort, whose
adapter is OfferEsignPortAdapter in lifecycle infrastructure. The Offers tab
shows the status and opens the shared signature dialog; no lifecycle class
imports documents. A real DocuSign/Adobe/Zoho Sign adapter plugs into the
documents ESignatureProvider port without changing either module.

## Preboarding invitation mail (Phase 3)

`invite`/`reinvite` now also email the one-time preboarding link to the
candidate address on the record through the foundation `MailPort` (category
`INVITATION`). The link puts the token in the URL fragment
(`/preboarding/{id}#t={token}`), so it never reaches server logs; when no app
base URL is configured the mail carries the token only. The raw token is still
returned in the response exactly once, blank candidate email is skipped, and a
mail failure never fails the invite (it is logged without the token).
