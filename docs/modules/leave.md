# Leave module — TS → Java port map

Java package: `com.workzenhr.leave` (`api/`, `application/`, `domain/`, `infrastructure/`).
Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok.
Deliverable scope this wave: entities + repositories + service **interfaces** + DTO records +
controllers that delegate. **No service implementations** (by design).

## Source files (read, D:\hrms — read-only)

| Area | TS files |
|---|---|
| Route stubs (public paths) | `src/app/api/v1/tenant/leave/{balances,calendar}/route.ts`, `requests/route.ts`, `requests/[id]/route.ts`, `types/route.ts`, `types/[id]/route.ts` (each re-exports the module route below) |
| HTTP handlers | `src/modules/leave/api/leave/{balances,calendar}/route.ts`, `requests/route.ts`, `requests/[id]/route.ts`, `types/route.ts`, `types/[id]/route.ts` |
| Services | `src/modules/leave/services/leave-{type,balance,calendar,request,request-query,request-create,decision,decision-decide,decision-approve,decision-reject,decision-release,dto}.server.ts` |
| Repositories | `src/modules/leave/repositories/leave-{type,request,balance}.repository.server.ts` |
| Validators | `src/modules/leave/validators/leave-{type,request,balance,calendar}.schema.ts` |
| Calculators (pure) | `src/modules/leave/calculators/leave-{accrual,balance,year}.ts` |
| Types/UI call sites | `src/modules/leave/types.ts`, `index.ts`, `ui/{LeavePage,MyLeaveRequests,LeaveApprovals,LeaveCalendar,LeaveTypes,LeaveTypeDialog,ApplyLeaveDialog,LeaveReviewDialog}.tsx`, `ui/leave-{working-days,colors}.ts` |
| Accrual posting job | `src/infrastructure/queue/jobs/daily-ops-leave-accrual.server.ts` (daily-ops step 6) — outside the module, found via grep for `accruedDaysForPeriod` |
| Shared utils used | `src/shared/utils/hr-logic.ts` (`carryForwardDays`, `countLeaveDays`, `normalizeWeeklyOffDays`, `monthDates`), `date-utils.ts`, `timezone.ts` |
| Prisma models | `prisma/schema.prisma` lines 710–818: `LeaveType`, `LeaveRequest`, `LeaveRequestSegment`, `LeaveLedgerEntry`, `LeaveBalance` |

## Models → entities (`leave/domain/`)

Prisma has **no `@@map`** on these models, so per instructions `@Table` uses snake_case
(singular model name): `leave_type`, `leave_request`, `leave_request_segment`,
`leave_ledger_entry`, `leave_balance`; every column is explicitly snake_case.
See Risks for the (real) mismatch with the existing Prisma-created Postgres tables.

| Prisma model | Java entity | Table | Key mapping notes |
|---|---|---|---|
| `LeaveType` (l.710) | `LeaveType` | `leave_type` | `@@unique([tenantId,name])` → unique constraint. Defaults: quota 12, paid/approval true, carryForward false, accrualModel `UPFRONT`, amount 0, colorKey `emerald`. `deletedAt` soft-delete. |
| `LeaveRequest` (l.735) | `LeaveRequest` | `leave_request` | All 5 Prisma indexes → `@Index`. `employee` relation **not mapped** (employees module) — `employeeId` plain column. `leaveType` @ManyToOne. `startDate/endDate` stay `String` YYYY-MM-DD (Prisma type). `@OneToMany segments` with cascade ALL + orphanRemoval (Prisma `onDelete: Cascade`). |
| `LeaveRequestSegment` (l.765) | `LeaveRequestSegment` | `leave_request_segment` | `@@unique([leaveRequestId,year])`, `@@index([tenantId,year])`. Per-leave-year split of one request. |
| `LeaveLedgerEntry` (l.783) | `LeaveLedgerEntry` | `leave_ledger_entry` | Append-only ledger. Plain `employeeId/leaveTypeId/leaveRequestId` columns (no Prisma relations). `days/balanceAfter` Decimal(14,2) → `BigDecimal`. Both Prisma indexes carried over. |
| `LeaveBalance` (l.802) | `LeaveBalance` | `leave_balance` | `@@unique([tenantId,employeeId,leaveTypeId,year])`. `entitled` Decimal(14,2) → `BigDecimal`; `used/pending/carriedForward` Int. `employee` relation not mapped. |

Common: `id String @id @default(cuid())` → `@Id @GeneratedValue(UUID)` on a `String`
(new ids will be UUIDs, not cuids — see Risks). `tenantId` on every entity.
`DateTime` → `Instant` with `@PrePersist/@PreUpdate` timestamps. Fields are plain
getters/setters (no Lombok). `LeaveRequest.leaveTypeId` / `LeaveBalance.leaveTypeId` /
`LeaveRequestSegment.leaveRequestId` are read-only (`insertable=false, updatable=false`)
columns paired with the owning `@ManyToOne`.
Repositories (`leave/infrastructure/`, all `JpaRepository<Entity,String>`):
`LeaveTypeRepository`, `LeaveRequestRepository` (paged scope queries, overlap + calendar
`@Query`s, `countByTenantIdAndLeaveTypeId`, `findStatusById`),
`LeaveBalanceRepository`, `LeaveRequestSegmentRepository`, `LeaveLedgerEntryRepository`.

## Endpoints (`leave/api/` → controllers, all return `ApiResponse<...>`)

Real paths are `/api/v1/tenant/leave/...` (module routes re-exported by the app stubs).
One controller method per TS route delegate; params validated with `jakarta.validation`
(mirrors the Zod schemas).

| # | Method & path | TS route | Java | Request → Response (`data`) |
|---|---|---|---|---|
| 1 | `GET /api/v1/tenant/leave/balances?year=&employeeId=` | GET balances | `LeaveBalanceController.getBalances` | `LeaveBalanceQuery` → `LeaveBalancesResponse{rows[],year}` |
| 2 | `GET /api/v1/tenant/leave/calendar?month=YYYY-MM` | GET calendar | `LeaveCalendarController.getCalendar` | `LeaveCalendarQuery` → `LeaveCalendarResponse{month,days[{date,holidays[{name}],leaves[{employeeName,leaveTypeName,colorKey}]}]}` |
| 3 | `GET /api/v1/tenant/leave/requests?scope=&status=&page=&pageSize=` | GET requests | `LeaveRequestController.list` | `LeaveRequestListQuery` → `LeaveRequestListResponse{rows[],total,page,pageSize}` (defaults scope=mine,page=1,pageSize=15) |
| 4 | `POST /api/v1/tenant/leave/requests` (201) | POST requests | `LeaveRequestController.create` | `CreateLeaveRequestRequest{leaveTypeId,startDate,endDate,reason}` → `CreateLeaveRequestResponse{request}` |
| 5 | `PATCH /api/v1/tenant/leave/requests/{id}` | PATCH requests/[id] | `LeaveRequestController.decide` | `LeaveRequestActionRequest{action:approve\|reject\|cancel,note}` → `LeaveRequestDecisionResponse{request,pendingApproval?,nextLevel?}` |
| 6 | `GET /api/v1/tenant/leave/types` | GET types | `LeaveTypeController.list` | → `LeaveTypeListResponse{rows[]}` |
| 7 | `POST /api/v1/tenant/leave/types` (201) | POST types | `LeaveTypeController.create` | `CreateLeaveTypeRequest` → `LeaveTypeResponse{leaveType}` |
| 8 | `PATCH /api/v1/tenant/leave/types/{id}` | PATCH types/[id] | `LeaveTypeController.patch` | `PatchLeaveTypeRequest` → `LeaveTypeResponse{leaveType}` |
| 9 | `DELETE /api/v1/tenant/leave/types/{id}` | DELETE types/[id] | `LeaveTypeController.delete` | → `DeleteLeaveTypeResponse{ok:true}` (TS 409 `LEAVE_TYPE_IN_USE` when requests exist; soft delete) |

UI call sites confirmed against these shapes: `MyLeaveRequests.tsx` (balances + mine list +
cancel PATCH), `LeaveApprovals.tsx` (scope=all/status=PENDING queue + history + approve/reject
PATCH reading optional `pendingApproval`), `LeaveCalendar.tsx` (calendar `month` param),
`LeaveTypes.tsx`/`LeaveTypeDialog.tsx` (types CRUD incl. accrual fields),
`ApplyLeaveDialog.tsx` (POST requests; reads `INSUFFICIENT_BALANCE`/`OVERLAP` error codes).

TS per-route gates **not yet enforced** in Java (no auth/tenant layer this wave):
feature flag `leave` (settings-first), `leave:read_all` (calendar, balances cross-user, list
team/all), `leave:request` (create), `leave:manage_types` (type writes), maintenance gate on
writes, session tenant context. `LeaveActorContext` (application record mirroring TS
`LeaveActorContext`: tenant/actor/permissions + `weeklyOffDays`, `timezone`, `leaveYearType`,
`leaveYearStartMonth`, `allowCrossYearLeave`) is currently built from `X-*` headers by
`api/ActorContextSupport` as a **temporary, spoofable bridge** — replace with the tenant/auth
resolver. Controller-side, only the TS route's `requireEmployeeId` (scope=mine list + create)
is mirrored via `BusinessException`.

## Services (`leave/application/` — interfaces only, no impls)

| Java interface | TS source | Methods |
|---|---|---|
| `LeaveTypeService` | `leave-type.service.server.ts` | list / create (TS defaults) / patch (present-fields only) / soft-delete (409 when in use) |
| `LeaveRequestService` | `leave-request.service.server.ts` + `-query` + `-create` + `leave-decision*.server.ts` + `leave-dto.server.ts` | list (mine\|team\|all), create (see Risks: tx invariants), decide (approve/reject/cancel) |
| `LeaveBalanceService` | `leave-balance.service.server.ts` | get balances + read-time carry-forward chain (≤10y, pending excluded) |
| `LeaveCalendarService` | `leave-calendar.service.server.ts` | per-day holidays + approved leave clipped to month |
| `LeaveAccrualService` | `calculators/leave-{accrual,balance,year}.ts` + daily-ops accrual job + shared `hr-logic` helpers | `accruedDaysForPeriod`, leave-year policy/splitting (`leaveYearOf/Bounds/Split…`), `carriedForwardFromChain` (+`CARRY_FORWARD_MAX_YEARS_BACK=10`), `carryForwardDays`, `releasePending`, `movePendingToUsed`, `countWorkingDays`, `postLeaveAccruals(tenantId,today)` |

DTO records (one public type per file, `leave/application/`): `LeaveTypeDTO`, `LeaveBalanceDTO`,
`LeaveRequestDTO`, `WhosOutEntryDTO` (no leave endpoint — ESS/overview consumer, kept for contract),
response wrappers `LeaveTypeListResponse/LeaveTypeResponse/DeleteLeaveTypeResponse`,
`LeaveBalancesResponse`, `LeaveCalendarResponse`+`CalendarDayDTO/CalendarHolidayDTO/CalendarLeaveDTO`,
`LeaveRequestListResponse/CreateLeaveRequestResponse/LeaveRequestDecisionResponse`;
request records `CreateLeaveTypeRequest/PatchLeaveTypeRequest` (Zod constraints as annotations),
`CreateLeaveRequestRequest` (incl. real-calendar-date + ordering `@AssertTrue`, mirroring the Zod
refines), `LeaveRequestActionRequest`, query records `LeaveRequestListQuery/LeaveBalanceQuery/
LeaveCalendarQuery`; calculator records `LeaveAccrualInput`, `CarryForwardChainRow`,
`LeaveYearSegmentRange`, `LeaveYearBounds`, `PendingRelease`, `PendingToUsedMove`.

## Cross-module TODOs (hard rule: leave imports only `java.*`, `jakarta.*`,
`org.springframework.*`, `com.workzenhr.common.*`, `com.workzenhr.modules.leave.*`)

1. **auth / tenant (foundation)** — session-bound tenant context, permissions
   (`leave:read_all/approve/request/manage_types`), feature flag gate, maintenance gate,
   RLS tenant binding for transactions; replace `ActorContextSupport` header bridge.
2. **employees** — `Employee` joins for DTO names/codes (`employeeName/employeeCode`),
   balance/calendar display names, team scope (`managerId` reports), employee existence check
   (balances read_all target), joining/exit dates for accrual posting; eventually map the
   `Employee` relations on `LeaveRequest`/`LeaveBalance` (currently plain `employeeId`).
3. **attendance** — `Holiday` lookups (calendar payload, create working-day count, approve
   ON_LEAVE marking); `AttendanceRecord` writes on final approval (create missing ON_LEAVE rows
   for elapsed working days, never clobber PRESENT/LATE/HALF_DAY).
4. **approvals** — DONE via `platform.tenant.ApprovalChainPort` (foundation port, approvals-owned
   adapter): `start` on create with days/leaveTypeId/departmentId criteria, `decide` in
   `decideLeaveRequest` (`CONTINUE` → request stays PENDING and returns
   `pendingApproval/nextLevel`; `APPROVED`/`REJECTED` → existing finalisation), `cancel` closes
   pending steps (SKIPPED). No configured workflow = no chain rows and pre-engine behaviour.
5. **notifications** — approver fan-out on create (permission holders, or chain's current level),
   requester notification on approve/reject (log-only after commit in TS).
6. **settings / platform-admin** — tenant audit writes (`leave.type.*`, `leave.request.*`,
   `leave.request.step_approved`); tenant policy fields already ride on `LeaveActorContext`.
7. **worker** — daily-ops accrual posting (`postLeaveAccruals`) scheduling; TS dedupe stamp lives
   in ledger `note` (`ACCRUAL:YYYY-MM`) — keep or add a real key column (schema decision).
8. **common** — TS `ApiError` codes/statuses (404 NOT_FOUND, 403, 409 OVERLAP/NOT_PENDING/
   NOT_CURRENT_APPROVER/LEAVE_TYPE_IN_USE, 422 INSUFFICIENT_BALANCE/NO_WORKING_DAYS/
   CROSS_YEAR_NOT_ALLOWED/INVALID_RANGE, 400 NO_EMPLOYEE_PROFILE) collapse to
   `BusinessException(String)` under the shared-kernel contract; HTTP status + error-code mapping
   needs one common decision (frontend reads `code` on some paths). Also decide whether shared
   TS helpers (`carryForwardDays`, `countLeaveDays`) become `common` or stay per-module.
9. **payroll / ESS / F&F (consumers)** — unpaid-leave LOP feed (dialog copy promises it; no
   leave→payroll call exists in the leave services — verify in impl phase); `WhosOutEntryDTO`
   and multi-year balance consumers in employee detail/ESS/F&F encashment rely on
   `carryForwardDays` with the **computed** (chain-folded) CF precondition.

## Apply depth (#110) — preview, document rule, half-day session

Java-only additions on top of the TS port (the TS module has no counterpart;
the UI gap audit §3.6 asked for policy transparency before submit).

- **Eligibility preview**: `POST /api/v1/tenant/leave/requests/preview`
  (`LeaveRequestController.preview` → `LeaveRequestService.previewLeaveRequest`,
  DTOs `LeavePreviewRequest/Response/SegmentDTO/BlackoutDTO/StaffingDTO`).
  Read-only mirror of the create gates: sandwich-aware day count + base working
  days, per-leave-year balance context (lazy row projected with the type quota,
  computed carry-forward), `exceedBalance` (`WITHIN | NEGATIVE_ALLOWED |
  UNPAID_LOP | BLOCKED`), blocking reasons vs warnings, blackout rows, overlap,
  weekly-off/holiday days in range, document rule, eligibility and department
  staffing. Caller-scoped by default; previewing another employee (approval
  staffing) requires `leave:read_all` or `leave:approve`. Create stays
  authoritative; the preview reserves nothing.
- **Supporting-document rule** (`V64__leave_apply_depth.sql`):
  `leave_type.document_required_after_days` (null = no rule) and
  `leave_request.document_note`. Create rejects a request longer than the
  threshold without a reference (`LeaveRequestValidator.requireDocumentForLongRequest`);
  the type dialog configures the threshold and the apply dialog prompts for the
  reference. A real file attachment is deferred until the documents module
  exposes leave-linked uploads (documents are employee-scoped with a category
  today) — the note is the honest reference field, not a fake upload.
- **Half-day session**: `leave_request.half_day_session` (AM/PM, descriptive;
  the debit stays 0.5). Optional on the wire for backwards compatibility, only
  allowed on a half-day request. The apply dialog offers the session picker.
- **Team staffing**: the preview's `staffing` block counts APPROVED overlapping
  leave of same-department colleagues (`LeaveEmployeeFacts.departmentId`,
  target employee excluded). The approval card loads it on demand
  ("Check team availability").
- **ESS inline apply**: the ESS leave-balances card deep-links to
  `/app/leave?action=new&type=<leaveTypeId>`; `MyLeaveTab` passes the type to
  the apply dialog. The ESS requests card keeps its own lighter dialog.

Still open from #110 (documented, not faked): comp-off earn/expiry/apply,
a real encashment *request* flow (only the eligibility preview exists; the
legacy FNF port is unchanged), hourly leave and per-day half-day ranges
(AM/PM single-day only here), and a true document upload linkage.

## Risks (balance accrual rules port notes)

**Table/column naming vs existing DB (load-bearing).** Prisma tables are PascalCase
(`"LeaveType"`, …) with camelCase columns (`"tenantId"`, …) — there is no `@@map`. This port
follows the task instruction (snake_case `@Table/@Column`), which will **not** validate
(`ddl-auto: validate`) against a Prisma-created database. Before impl: either rename DB
objects (migration) or flip names back to Prisma's. Column *types* otherwise match Prisma
(PG `TEXT` for unbounded `String` → `columnDefinition="text"` on reason/reviewNote/description/note).

**IDs.** TS ids are cuids (app/journal generated, `String`). `@GeneratedValue(UUID)` produces
UUID strings for new rows — valid `String` ids, but not cuids; mixed-format id sets are
harmless here (no ordering by id), just don't assume cuid shape anywhere.

**Where accrual actually posts (easy to get wrong).**
`calculators/leave-accrual.ts` only *computes* a credit. Posting lives in the daily-ops job:
MONTHLY/ANNIVERSARY only (UPFRONT no-op), current calendar month ∩ [joiningDate, exitDate],
ceiling vs sum of `ACCRUAL` ledger rows already posted this leave-year cycle, dedupe stamp in
ledger `note` = `ACCRUAL:YYYY-MM` (no period column!) rechecked inside the tx under the balance
row lock. It lazy-creates the balance with `entitled = annualQuota` **then adds the credit** —
so for MONTHLY/ANNIVERSARY types the full quota is granted at first posting and accrual credits
stack on top. Preserve verbatim or consciously fix; do not "rationalize" silently.
Also: ledger `type=ACCRUAL`/`bucket=ENTITLED` are used by the job but the Prisma comment on
`LeaveLedgerEntry.type` doesn't list `ACCRUAL` — treat the job as truth.

**Accrual formula details** (`accruedDaysForPeriod`, pure port target): UPFRONT credits `amount`
once in the period containing the cycle anchor (default periodStart) **only if the anchor is
inside period ∩ employment**; MONTHLY = amount × employedDays/totalDays in period (joining/leaving
days count); ANNIVERSARY = amount per anniversary strictly after joining date (29-Feb → 28-Feb in
non-leap years; no joining date → 0; multi-anniversary periods sum). Employment window =
[joiningDate ?? periodStart, leavingDate ?? periodEnd], invalid date strings = absent.
Ceiling: `min(credit, max(0, ceiling − alreadyAccruedInCycle))`, null/non-finite = uncapped.
Guards: amount ≤ 0/non-finite, reversed/invalid period, no overlap → 0; result clamped ≥ 0 and
rounded **2dp** (`Math.round((n+EPSILON)*100)/100` — matches `BigDecimal` scale-2 posting, but the
impl should pin the exact rounding mode vs TS float behaviour at .005 boundaries).

**Balance creation is lazy and quota-based.** Balances are not seeded per employee; create/accrual/
drift paths create the row with `entitled = leaveType.annualQuota` (the *current* quota, even for
the previous year). Changing `annualQuota` later does not rewrite existing rows. UPFRONT gets the
quota exactly once at lazy-create; there is no separate UPFRONT posting.

**Carry-forward is computed, never stored.** Response `carriedForward` folds the contiguous
prior-year chain (≤10 years back, gap ends chain; single row = legacy single-year result):
`CF(Y) = min(cap, max(0, entitled(Y-1)+CF(Y-1)−used(Y-1)))`; **pending is not deducted** (unlike
`available`, which does subtract pending). Stored column stays 0 in TS — impls must not read it
as the allowance. `carryForwardDays` precondition: the `carriedForward` arg must be the computed
CF *into* that year, not the raw column. `available = max(0, entitled + CF − used − pending)`.

**Transactional invariants the impl must keep** (TS comments are explicit): create = one tx with
per-employee serialization (TS: `pg_advisory_xact_lock`; Java equivalent landed in the 2026-12-12
audit fix: `LeaveBalanceRepository#findForUpdate` takes `PESSIMISTIC_WRITE` on the balance row,
which serializes two requests for the same employee+type+year — balance rows locked in ascending
year order), authoritative
overlap re-check inside the tx, per-segment balance validation, pending increments, request +
segments + ledger `REQUESTED` rows atomic. Decide = status-guarded `PENDING → …` claim inside the
tx; final chain step recorded **inside** the finalization tx (intermediate steps on the global
client — preserve ordering), reject cascade (step REJECTED + rest SKIPPED) atomic with the claim,
cancel closes steps after commit. Ledger deltas must equal *applied* deltas — use
`releasePending`/`movePendingToUsed` clamping semantics (`pending` clamped at 0; drift cases
create the balance row on approve but write **no** ledger row on reject/cancel when no balance
row exists).

**Cross-year requests.** One request row + segments per leave year (tenant policy CALENDAR /
FINANCIAL=Apr / CUSTOM month; `allowCrossYearLeave=false` → 422). Zero-working-day segments are
dropped before counting (`days=0` total → 422 `NO_WORKING_DAYS`). Legacy requests without segments
fall back to the start-date leave year (policy-aware, BE-N10). Paid types enforce balance per
segment-year; unpaid (`isPaid=false`) skip the check but still reserve pending.

**Serialization drifts to expect.** TS returns Prisma `Decimal` for entitled/accrual amounts
(serializes as string in some paths); Java `BigDecimal` serializes as JSON number — frontend
compares/prints numerically (`used/entitled` progress), both work, but pin snapshot expectations.
`Instant` fields serialize ISO-8601 under Boot defaults vs TS `toISOString()` — compatible.
Patch DTOs can't distinguish absent vs explicit null (see `PatchLeaveTypeRequest`) — TS clears
`accrualCeiling/code/description/carryForwardCap` on explicit null; Java record needs an impl
convention (or `JsonNode`/presence-tracking) to match.

**Dates are strings.** `startDate/endDate` (and calculator dates) are YYYY-MM-DD strings in
Prisma and compared lexicographically everywhere (overlap, calendar clipping, range windows
[-365d, +730d] in tenant zone). Keep `String` in entities/repos; parsing to `LocalDate` only
inside calculators/day-counting, always in tenant timezone semantics (TS `todayInTimezone`) —
do not use server-zone `LocalDate.now()`.

## Verification

`mvnw.cmd compile` → BUILD SUCCESS (JDK 25). `ModularArchitectureTest` → Tests run: 1, 0 failures.
Import audit: all `leave` imports are within `java.*`, `jakarta.*`, `org.springframework.*`,
`com.workzenhr.common.*`, `com.workzenhr.modules.leave.*`.
