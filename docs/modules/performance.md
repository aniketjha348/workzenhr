# Performance module — port notes

Java: `backend/src/main/java/com/workzenhr/performance/{api,application,domain,infrastructure}`
(per `api/`, `application/`, `domain/`, `infrastructure/` layers; no service
implementations in this wave — interfaces, DTOs, entities, repositories and
controllers only).

## Source files

Read-only TS source in `D:\hrms`:

| TS file | Java counterpart |
|---|---|
| `src/modules/performance/types.ts` (`GoalDTO`, `PerformanceReviewDTO`) | `application/GoalDTO.java`, `application/PerformanceReviewDTO.java` |
| `src/modules/performance/validators/goal.schema.ts` (`GoalListQuerySchema`, `GoalCreateSchema`, `GoalPatchSchema`) | `application/GoalListQueryDTO.java`, `GoalCreateRequestDTO.java`, `GoalPatchRequestDTO.java` (jakarta validation mirrors zod) |
| `src/modules/performance/validators/review.schema.ts` (`ReviewListQuerySchema`, `ReviewCreateSchema`, `ReviewPatchSchema`) | `application/PerformanceReviewListQueryDTO.java`, `PerformanceReviewCreateRequestDTO.java`, `PerformanceReviewPatchRequestDTO.java` (+ `ReviewRatingsDTO.java` for the `ratings` object) |
| `src/modules/performance/api/performance/overview/route.ts` | `api/PerformanceOverviewController.java` |
| `src/modules/performance/api/performance/goals/route.ts`, `goals/[id]/route.ts` | `api/GoalController.java` |
| `src/modules/performance/api/performance/reviews/route.ts`, `reviews/[id]/route.ts` | `api/PerformanceReviewController.java` |
| `src/modules/performance/services/overview.service.server.ts` | `application/PerformanceOverviewService.java` (`getPerformanceOverview`) |
| `src/modules/performance/services/goal.service.server.ts` (`listGoals`/`createGoal`/`patchGoal`, `GoalActorContext`) | `application/GoalService.java`, `GoalActorContext.java` |
| `src/modules/performance/services/review.service.server.ts` (barrel) + `review-query.service.server.ts` (`listReviews`), `review-create.service.server.ts` (`createReview`), `review-patch.service.server.ts` (`patchReview`), `review-dto.server.ts` (`ReviewActorContext`, `toReviewDTO`) | `application/PerformanceReviewService.java`, `ReviewActorContext.java` |
| `src/modules/performance/repositories/goal.repository.server.ts` | `infrastructure/GoalRepository.java` |
| `src/modules/performance/repositories/review.repository.server.ts` | `infrastructure/PerformanceReviewRepository.java` |
| `src/modules/performance/ui/*` (`GoalsTab`, `ReviewsTab`, `CyclesTab`, `CreateGoalDialog`, `UpdateGoalDialog`, `CreateReviewDialog`, `ReviewDialog`, `performance-constants.ts`) | call sites / payload shapes only (no Java port) |
| `src/app/api/v1/tenant/performance/{overview,goals,goals/[id],reviews,reviews/[id]}/route.ts` | thin re-export stubs confirming the real paths below |
| `prisma/schema.prisma` — `PerformanceReview` (l.1280), `Goal` (l.1306) | `domain/PerformanceReview.java`, `domain/Goal.java` |

## Models → entities

Prisma models have no `@@map`, so table names are the snake_case forms
`performance_review` / `goal`.

| Prisma model | Entity | Table | Notes |
|---|---|---|---|
| `Goal` | `domain/Goal.java` | `goal` | `tenantId`/`employeeId` scalar columns (no `@ManyToOne` — employees module is off-limits). `targetValue`/`currentValue` → `Double`, `progress` → `Integer`, `status` stays `String` (`ON_TRACK\|AT_RISK\|BEHIND\|COMPLETED`), `dueDate` stays `String` (`YYYY-MM-DD`). Indexes: `(tenant_id, employee_id)`, `(tenant_id, quarter)`. |
| `PerformanceReview` | `domain/PerformanceReview.java` | `performance_review` | `employeeId`/`reviewerId` scalar columns. `periodStart`/`periodEnd`/`dueDate` stay `String` (`YYYY-MM-DD`), `status` stays `String` (`DRAFT\|IN_PROGRESS\|SUBMITTED\|ACKNOWLEDGED`, Prisma default `DRAFT`), `ratings` stays JSON `TEXT`, `overallRating` → `Double`, `submittedAt`/`acknowledgedAt` → `Instant`. Indexes: `(tenant_id, status)`, `(tenant_id, employee_id)`. |

Both: `@Id` is `String` (Prisma `cuid()`), generated with
`GenerationType.UUID`; `createdAt`/`updatedAt` are `Instant` maintained by
`@PrePersist`/`@PreUpdate`. DTOs keep the Prisma string-date / ISO-timestamp
wire shapes (`dueDate`, `periodStart`, `submittedAt` … are `String` in the
DTO records, matching `types.ts`).

Repositories mirror the TS repository functions as derived Spring Data
queries, including the paged scope combinations (tenant × optional
quarter/cycle × employee-or-reviewer × status/`statusIn`), `findByIdAndTenantId`,
the duplicate-cycle lookup, overview "my goals"/"my reviews" (`…OrderByCreatedAtDesc`)
and the cycle-facts list (`findAllByTenantId`, aggregated in the service).

## Endpoints

Real paths (confirmed by the `src/app/api/v1/tenant/performance/**` stubs and
UI call sites). All return `ApiResponse<…>`; list/overview bodies are the
unwrapped TS shapes, POST/PATCH keep the TS `{ goal }` / `{ review }` wrappers.

| Method | Path | TS handler | Java controller method | Returns | Notes |
|---|---|---|---|---|---|
| GET | `/api/v1/tenant/performance/overview` | `overview/route.ts` `GET` | `PerformanceOverviewController#getOverview` | `ApiResponse<PerformanceOverviewDTO>` | `{cycles, myGoals, myReviews}` |
| GET | `/api/v1/tenant/performance/goals` | `goals/route.ts` `GET` | `GoalController#listGoals` | `ApiResponse<GoalListResponseDTO>` | `?scope=mine\|all&quarter=Q1 2026&page=1&pageSize=50` |
| POST | `/api/v1/tenant/performance/goals` | `goals/route.ts` `POST` (201) | `GoalController#createGoal` | `ApiResponse<GoalEnvelopeDTO>` (201) | progress derived from current/target in service |
| PATCH | `/api/v1/tenant/performance/goals/{id}` | `goals/[id]/route.ts` `PATCH` | `GoalController#patchGoal` | `ApiResponse<GoalEnvelopeDTO>` | `currentValue` recomputes progress; 100% auto-completes |
| GET | `/api/v1/tenant/performance/reviews` | `reviews/route.ts` `GET` | `PerformanceReviewController#listReviews` | `ApiResponse<PerformanceReviewListResponseDTO>` | `?scope=mine\|pending\|all&cycle=&status=&page=1&pageSize=50` |
| POST | `/api/v1/tenant/performance/reviews` | `reviews/route.ts` `POST` (201; `performance:manage_cycles`) | `PerformanceReviewController#createReview` | `ApiResponse<PerformanceReviewEnvelopeDTO>` (201) | one review per employee per cycle (409 guard in service) |
| PATCH | `/api/v1/tenant/performance/reviews/{id}` | `reviews/[id]/route.ts` `PATCH` | `PerformanceReviewController#patchReview` | `ApiResponse<PerformanceReviewEnvelopeDTO>` | reviewer draft/submit, employee comment (SUBMITTED window) / acknowledge |

## Services

Interfaces only (implementations are a later wave), mirroring the TS service
functions and their actor contexts:

| Java interface | TS operations | Behaviour the implementation must preserve |
|---|---|---|
| `application/PerformanceOverviewService.java` | `getPerformanceOverview(ctx)` | Cycle rollups only for `performance:read_all`/`performance:manage_cycles`; own goals + submitted/acknowledged reviews for everyone; cycles sorted by latest `createdAt` desc. |
| `application/GoalService.java` | `listGoals`, `createGoal`, `patchGoal` | `scope=all` needs `performance:read_all`; assignee ownership + privileged override; progress = clamp(round(current/target×100)); status follows progress (auto-complete, reopen-on-drop unless status set in same patch); empty patch → error; tenant audit `performance.goal_created/goal_updated`. |
| `application/PerformanceReviewService.java` | `listReviews` (query), `createReview`, `patchReview` | Scope visibility (`mine` hides DRAFT/IN_PROGRESS from reviewee; `pending` needs `performance:write`, draft-like only; `all` needs `performance:read_all`); reviewer ≠ employee; duplicate employee+cycle → 409; submit requires overall or ≥1 category rating (EMPTY_REVIEW); employee comment only while SUBMITTED; acknowledge only from SUBMITTED by the employee; ratings merge into stored JSON; notifications on create; audits `performance.review_created/submitted/acknowledged/updated` (field names only). |

Actor contexts (`OverviewActorContext`, `GoalActorContext`,
`ReviewActorContext`) are local records mirroring the TS `*ActorContext`
interfaces — this module may not import the auth/tenant foundations, so the
controllers currently pass placeholder contexts (marked TODO) until session
resolution exists.

## Cross-module TODOs

- **tenant/auth foundations**: resolve `tenantId`, actor email/role/user id,
  linked `employeeId` and `permissions` from the session (replacing the
  controller placeholders); enforce the `performance:manage_cycles`
  permission on review creation at the security layer.
- **platform-admin settings**: the TS routes' feature gate
  (`settings.features.performance === false` → 403 `FEATURE_DISABLED`) and
  the maintenance gate (`assertNotMaintenance(ctx, "performance")` on
  POST/PATCH) have no Java counterpart yet.
- **employees module**: employee existence checks (`id` + `tenantId` +
  `deletedAt is null`) on goal/review creation and reviewer validation;
  DTO enrichment — `employeeName`/`employeeCode`/`reviewerName` are not
  columns here, so the service implementation must fetch them from the
  employees contract (or an event/lookup stub) instead of the Prisma
  `include` the TS services relied on.
- **notifications module**: `createReview` notifies the reviewee (and the
  reviewer when set) — `notifyEmployeeUser(..., kind: "PERFORMANCE", link: "#/app/performance")`.
- **audit/settings**: `writeTenantAudit` calls (`performance.goal_created`,
  `goal_updated`, `review_created`, `review_submitted`, `review_acknowledged`,
  `review_updated`) need the shared audit writer.
- **error mapping**: TS `ApiError(status, code, message)` variants
  (`FORBIDDEN`, `EMPLOYEE_NOT_FOUND`, `REVIEWER_NOT_FOUND`,
  `REVIEWER_SAME_AS_EMPLOYEE`, `DUPLICATE_REVIEW`, `GOAL_NOT_FOUND`,
  `REVIEW_NOT_FOUND`, `NO_EMPLOYEE_PROFILE`, `EMPTY_REVIEW`,
  `INVALID_STATE`, `NO_CHANGES`, `FEATURE_DISABLED`) must map onto
  `BusinessException` + the HTTP status layer when implementations land;
  only the message text survives in `BusinessException(String)`.
- **validation refine**: zod's `periodEnd >= periodStart` refine on review
  create (string compare of `YYYY-MM-DD`) must be enforced in the service
  implementation; bean validation on the request records covers the rest.

## Risks / uncertainties

- **ID generation**: Prisma uses `cuid()` strings; JPA here uses
  `GenerationType.UUID` on a `String` id. Existing rows with cuid ids must
  keep working (ids are only ever read/passed through), but new rows will
  get UUIDs until a cuid-compatible generator is chosen.
- **No service implementations**: controllers depend on the three service
  interfaces, so the app context will not start until implementations (or
  stubs) exist; permission checks, audits, notifications and DTO enrichment
  are all still TODO (above).
- **`ratings` JSON**: stored as `TEXT` and exposed as the typed
  `ReviewRatingsDTO`. Unknown/legacy keys beyond the five categories in
  stored JSON would be dropped by the typed record — the TS DTO used a free
  `Record<string, number>`, though the patch validator only ever wrote the
  five known keys.
- **Ordering/pagination**: TS lists order by `createdAt desc`; the
  repositories rely on the implementation supplying that sort via
  `Pageable` (overview list methods bake it into the derived name).
- **`status` values are plain strings**, matching Prisma; nothing prevents
  invalid values at the DB level (validators constrain the API surface).
- **Float precision**: Prisma `Float` → `Double` here; progress rounding
  (`Math.round(current/target*100)`, clamped 0–100) must be reproduced
  exactly in the implementation to match TS behaviour.

## Review cycle engine (issue #113)

Adds the enterprise appraisal depth on top of the ported goal/review CRUD:
templates, stage-based cycles, 360 feedback, calibration/9-box, forced
distribution, hike recommendations and a PIP tracker. Migration
`V65__performance_cycle_engine.sql` (additive; `goal` gains
`parent_goal_id`, `weight`, `alignment_level`).

### Tables

| Table | Entity | Purpose |
|---|---|---|
| `performance_appraisal_template` | `domain/AppraisalTemplate.java` | Question set (`questions_json`), rating scale, per-question weights, ACTIVE/ARCHIVED |
| `performance_review_cycle` | `domain/ReviewCycle.java` | Period, template, stage (`SELF→MANAGER→CALIBRATION→SHARE→ACKNOWLEDGE→CLOSED`), per-stage due dates |
| `performance_cycle_participant` | `domain/CycleParticipant.java` | Employee + reviewer inside a cycle; self/manager/calibrated/final ratings, potential rating, share/ack stamps |
| `performance_feedback_360` | `domain/Feedback360.java` | One rater per participant: relation, anonymity flag, PENDING/SUBMITTED, ratings JSON + comment |
| `performance_pip_plan` | `domain/PipPlan.java` | Objectives, check-in schedule, outcome state |

### Endpoints

| Method | Path | Rules |
|---|---|---|
| GET/POST/PATCH | `/api/v1/tenant/performance/templates[/{id}]` | Read with any performance permission; writes need `performance:manage_cycles` |
| GET/POST | `/api/v1/tenant/performance/cycles` | Launch from an ACTIVE template; unique participants; reviewer ≠ employee |
| GET | `/api/v1/tenant/performance/cycles/{id}` | Participant masking (below) |
| POST | `/api/v1/tenant/performance/cycles/{id}/participants` | HR only, SELF stage only |
| POST | `/api/v1/tenant/performance/cycles/{id}/advance` | HR only; blocked until the stage's submissions are complete |
| PATCH | `/api/v1/tenant/performance/cycles/{id}/stage` | `submit_self`, `submit_manager`, `calibrate`, `share`, `acknowledge` |
| GET | `/api/v1/tenant/performance/cycles/{id}/calibration` | HR only (`manage_cycles`): rows + distribution + 9-box |
| POST | `/api/v1/tenant/performance/cycles/{id}/calibration/preview` | HR only; forced-distribution preview (never persisted) |
| GET | `/api/v1/tenant/performance/cycles/{id}/hike-recommendations` | HR only; rating → hike band |
| GET | `/api/v1/tenant/performance/feedback/mine` | Pending 360 requests for the caller (with template RATING questions) |
| PATCH | `/api/v1/tenant/performance/feedback/{id}` | Assigned rater only, PENDING only |
| POST | `/api/v1/tenant/performance/cycles/{cycleId}/participants/{participantId}/feedback-requests` | Reviewer or HR; anonymous defaults true |
| GET | `/api/v1/tenant/performance/cycles/{cycleId}/participants/{participantId}/feedback-aggregate` | HR, or reviewee after sharing |
| GET/POST/PATCH | `/api/v1/tenant/performance/pips[/{id}]` | Own/manager rows; outcome HR-only |

### Rules

- **Stage lock (acceptance 1).** The cycle stage gates every action: self
  assessment in SELF, manager review in MANAGER, calibration in CALIBRATION,
  sharing in SHARE, acknowledgement in ACKNOWLEDGE. Advancing requires the
  stage to be complete (all self ratings, all manager ratings, all shared,
  all acknowledged). Entering SHARE stamps `finalRating = calibratedRating ??
  managerRating`.
- **Masking (acceptance 3).** The employee sees their self assessment, but
  the manager rating/comment and the final rating only after `sharedAt` is
  stamped; calibrated and potential ratings stay HR-only. Reviewers see
  their own rows; HR sees everything.
- **360 anonymity (acceptance 2).** Aggregates are returned only from
  `ANONYMITY_THRESHOLD = 3` submitted responses; below it, only counts.
  Per-relation averages need two responses in that relation. Anonymous
  responses never carry a rater identity, even to HR.
- **Calibration/9-box.** Performance box from the effective rating
  (final → calibrated → manager → self), potential box from the HR 1–3
  rating. Forced distribution ranks by effective rating and assigns band
  quotas with largest remainders; HR applies each suggestion through the
  calibrate action.
- **Hike routing.** The band (`15/10/7/4/0%`) is computed here; the UI
  prefills the Payroll salary-structure revision when the user holds
  `payroll:process`, otherwise it is an explicit routing stub. The
  performance module never writes compensation.

### Honest limits

Supplied employee/reviewer/rater ids are re-validated through the tenant
`EmployeeDirectoryPort` on create (live, non-deleted employee; reviewer/rater
active, i.e. not EXITED; cross-tenant ids rejected with
`EMPLOYEE_NOT_FOUND`/`REVIEWER_NOT_FOUND` 404). Reporting-line checks are not
re-validated; notifications and tenant audit writes remain deferred as in the
base module;
cycle listing loads participants per cycle (fine for tens, not thousands);
there is no scheduled stage reminder job.

