# Attendance module (`com.workzenhr.attendance`)

Skeleton port of the TypeScript attendance module: JPA entities, Spring Data
repository interfaces, application service **interfaces** + DTO records, and
REST controllers delegating to those services. No service implementations yet
(by design — integrator/impl phase ports the logic).

Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok.
Imports in this module are only `java.*`, `jakarta.*`, `org.springframework.*`,
`com.workzenhr.common.*`, `com.workzenhr.modules.attendance.*`.

## Source files read

TypeScript module `D:\hrms\src\modules\attendance`:

- `types.ts`, `index.ts`
- `api/attendance/route.ts`, `api/attendance/check-in/route.ts`,
  `api/attendance/check-out/route.ts`, `api/attendance/me/route.ts`,
  `api/attendance/summary/route.ts`
- `api/attendance/shifts/route.ts`, `api/attendance/shifts/[id]/route.ts`,
  `api/attendance/shifts/assign/route.ts`
- `api/attendance/holidays/route.ts`, `api/attendance/holidays/[id]/route.ts`
- `api/attendance/corrections/route.ts`, `api/attendance/corrections/[id]/route.ts`
- `services/attendance-record.service.server.ts`, `services/punch.service.server.ts`,
  `services/shift.service.server.ts`, `services/holiday.service.server.ts`,
  `services/correction.service.server.ts` (entry re-export),
  `services/correction-list.service.server.ts`,
  `services/correction-create.service.server.ts`,
  `services/correction-review.service.server.ts`,
  `services/correction-dto.server.ts`, `services/shift-resolution.server.ts`
- `repositories/attendance.repository.server.ts`,
  `repositories/shift.repository.server.ts`,
  `repositories/holiday.repository.server.ts`,
  `repositories/correction.repository.server.ts`
- `validators/attendance-record.schema.ts`, `validators/shift.schema.ts`,
  `validators/holiday.schema.ts`, `validators/correction.schema.ts`
- `calculators/attendance-window.ts`, `calculators/correction-policy.ts`,
  `calculators/shift-default.ts`
- `ui/` call sites: `AttendanceRecords.tsx`, `AttendanceToday.tsx`,
  `AttendanceMe.tsx`, `AttendanceShifts.tsx`, `attendance-shifts-shared.ts`,
  `AttendanceHolidays.tsx`, `AttendanceCorrections.tsx`,
  `correction-payload.ts`

App-router stubs and schema:

- `D:\hrms\src\app\api\v1\tenant\attendance\**\route.ts` (thin re-exports of
  the module `api/` files above; confirms the `/api/v1/tenant/attendance`
  base path)
- `D:\hrms\src\shared\utils\date-utils.ts` (`isoFromDateTime` — the correction
  dialog sends `toISOString()` instants)
- `D:\hrms\prisma\schema.prisma` — `Shift` (~line 560), `Holiday` (~652),
  `AttendanceRecord` (~665), `AttendanceCorrection` (~691). None of the four
  models has `@@map`, and there are no Prisma `enum`s for this module
  (status/type are Strings with value comments).

## Models -> entities

All four Prisma models use `String @id @default(cuid())`, so the Java `id` is
`String` with `@GeneratedValue(strategy = GenerationType.UUID)` (see risks).
All four are tenant-scoped (`tenantId String`), so every entity carries
`tenantId` mapped to column `tenant_id`. Relations are **not** mapped as JPA
associations (simple scalar columns only); cross-module relations are TODOs.

| Prisma model | Table (`@Table`) | Entity | Scalar FK columns kept | Notes |
|---|---|---|---|---|
| `Shift` | `shift` | `domain/Shift.java` | — (inverse `employees[]`/`Employee.shiftId` is the employees side) | `startTime`/`endTime` stay `String` "HH:MM"; defaults break 60, grace 15, overtime-after 45, `isDefault=false`; `deletedAt` soft-delete |
| `Holiday` | `holiday` | `domain/Holiday.java` | — | `date` String "YYYY-MM-DD" -> `LocalDate`; `type` -> `@Enumerated(STRING) HolidayType` (PUBLIC default); `deletedAt` |
| `AttendanceRecord` | `attendance_record` | `domain/AttendanceRecord.java` | `employeeId` | `date` -> `LocalDate`; `checkIn`/`checkOut` -> `LocalDateTime`; `status` -> `@Enumerated(STRING) AttendanceStatus`; `correctionStatus` -> `@Enumerated(STRING) CorrectionStatus` (nullable); `source` stays `String` (Prisma: extensible WEB\|BIOMETRIC\|GPS\|API); `@@unique([tenantId, employeeId, date])` expressed as a JPA unique constraint; no `deletedAt` in Prisma |
| `AttendanceCorrection` | `attendance_correction` | `domain/AttendanceCorrection.java` | `attendanceId`, `employeeId` | `requestedCheckIn`/`requestedCheckOut` -> `LocalDateTime`; `status` -> `CorrectionStatus` (PENDING default); has `reviewerEmail`/`reviewNote`/`reviewedAt`; **no** `updatedAt`/`deletedAt` in Prisma |

Enums (one per file, `domain/`): `AttendanceStatus`
(PRESENT, LATE, ABSENT, ON_LEAVE, HALF_DAY, HOLIDAY), `CorrectionStatus`
(PENDING, APPROVED, REJECTED), `HolidayType` (PUBLIC, OPTIONAL, COMPANY) —
value sets taken from the Prisma field comments and the zod validators.

Repositories (`infrastructure/`, one per entity, plain
`JpaRepository<X, String>`; TS repository query logic — paginated lists,
roster group-by, conditional claims — is impl-phase work):

- `ShiftRepository`, `HolidayRepository`, `AttendanceRecordRepository`,
  `AttendanceCorrectionRepository`

## Endpoints

Base path `/api/v1/tenant/attendance` (verified in module `api/` route
comments, the `src/app/api/v1/tenant/attendance/**` stubs, and frontend call
sites). Every method returns `ApiResponse<...>`
(`com.workzenhr.common.ApiResponse`) and delegates to a service interface.
TS wraps single-object results as `{ shift }`, `{ holiday }`, `{ correction }`,
`{ record }`, `{ assignment }`, `{ ok: true }` — preserved via the
`*Response` wrapper records, so `ApiResponse.data` matches the TS `ok(...)`
payload exactly. Creates that returned 201 in TS use
`@ResponseStatus(HttpStatus.CREATED)`.

| # | Verb + path | TS route | Java controller method | Service method | Success payload (`data`) |
|---|---|---|---|---|---|
| 1 | `GET /` | `api/attendance/route.ts` GET | `AttendanceController.listAttendanceRecords` | `AttendanceRecordService.listAttendanceRecords` | `AttendanceRecordListResponse {rows,total,page,pageSize}` |
| 2 | `POST /check-in` (201) | `api/attendance/check-in/route.ts` | `PunchController.checkIn` | `PunchService.checkIn` | `PunchResponse {record}` |
| 3 | `POST /check-out` | `api/attendance/check-out/route.ts` | `PunchController.checkOut` | `PunchService.checkOut` | `PunchResponse {record}` |
| 4 | `GET /me` | `api/attendance/me/route.ts` | `AttendanceController.getMyAttendance` | `AttendanceRecordService.getMyAttendance` | `MyAttendanceResponse {month,records,summary}` |
| 5 | `GET /summary` | `api/attendance/summary/route.ts` | `AttendanceController.getAttendanceSummary` | `AttendanceRecordService.getAttendanceSummary` | `AttendanceSummaryResponse {from,to,perDay,perEmployee,totals}`; tenant-wide aggregates only with `attendance:read_all` (or `*`), otherwise self-scoped like the register list |
| 6 | `GET /shifts` | `api/attendance/shifts/route.ts` GET | `ShiftController.listShifts` | `ShiftService.listShifts` | `ShiftListResponse {rows,roster}`; the employee roster block (names/codes/departments) is only disclosed with `attendance:read_all` or `attendance:manage_shifts` - ESS pickers still get shift definitions |
| 7 | `POST /shifts` (201) | same, POST | `ShiftController.createShift` | `ShiftService.createShift` | `ShiftResponse {shift}` |
| 8 | `PATCH /shifts/{id}` | `shifts/[id]/route.ts` PATCH | `ShiftController.patchShift` | `ShiftService.patchShift` | `ShiftResponse {shift}` |
| 9 | `DELETE /shifts/{id}` | `shifts/[id]/route.ts` DELETE | `ShiftController.deleteShift` | `ShiftService.deleteShift` | `DeleteResponse {ok:true}` |
| 10 | `POST /shifts/assign` | `shifts/assign/route.ts` | `ShiftController.assignShift` | `ShiftService.assignShift` | `ShiftAssignResponse {assignment}` |
| 11 | `GET /holidays` | `api/attendance/holidays/route.ts` GET | `HolidayController.listHolidays` | `HolidayService.listHolidays` | `HolidayListResponse {rows,year}` |
| 12 | `POST /holidays` (201) | same, POST | `HolidayController.createHoliday` | `HolidayService.createHoliday` | `HolidayResponse {holiday}` |
| 13 | `PATCH /holidays/{id}` | `holidays/[id]/route.ts` PATCH | `HolidayController.patchHoliday` | `HolidayService.patchHoliday` | `HolidayResponse {holiday}` |
| 14 | `DELETE /holidays/{id}` | `holidays/[id]/route.ts` DELETE | `HolidayController.deleteHoliday` | `HolidayService.deleteHoliday` | `DeleteResponse {ok:true}` |
| 15 | `GET /corrections` | `api/attendance/corrections/route.ts` GET | `AttendanceCorrectionController.listCorrections` | `AttendanceCorrectionService.listCorrections` | `CorrectionListResponse {rows,total,page,pageSize}` |
| 16 | `POST /corrections` (201) | same, POST | `AttendanceCorrectionController.createCorrection` | `AttendanceCorrectionService.createCorrection` | `CorrectionResponse {correction}` |
| 17 | `PATCH /corrections/{id}` | `corrections/[id]/route.ts` PATCH | `AttendanceCorrectionController.reviewCorrection` | `AttendanceCorrectionService.reviewCorrection` | `CorrectionResponse {correction}` |

Query params mirror the zod schemas: list records
(`date,from,to,employeeId,status,page,pageSize`), me (`month`), summary
(`from,to`), holidays (`year`), corrections (`status,page,pageSize`).
Request bodies mirror the create/patch/assign/review zod schemas as
`*Request` records with `jakarta.validation` constraints and `@Valid` in the
controllers. Permission gates from TS (`attendance:read_all`,
`attendance:manage_shifts`, `attendance:manage_holidays`,
`attendance:approve_corrections`) and the `attendance` feature gate /
maintenance gate are **not** enforced in these skeleton controllers — see
TODOs below.

## Service interfaces + methods

Application layer (`application/`). Context records mirror the TS actor
contexts verbatim so the impl phase can port service logic 1:1.

| Interface | Methods (TS origin) | Context record |
|---|---|---|
| `AttendanceRecordService` | `listAttendanceRecords(ctx, AttendanceRecordListQuery)`, `getMyAttendance(ctx, AttendanceMeQuery)`, `getAttendanceSummary(ctx, AttendanceSummaryQuery)` | `AttendanceRecordActorContext(tenantId, employeeId, permissions)` |
| `PunchService` | `checkIn(ctx)`, `checkOut(ctx)` | `PunchActorContext(tenantId, employeeId, timezone)` |
| `ShiftService` | `listShifts(ctx)`, `createShift(ctx, ShiftCreateRequest)`, `patchShift(ctx, id, ShiftPatchRequest)`, `deleteShift(ctx, id) -> boolean`, `assignShift(ctx, ShiftAssignRequest)` | `ShiftActorContext(tenantId, actorEmail, actorRole)` |
| `HolidayService` | `listHolidays(ctx, HolidayListQuery)`, `createHoliday(ctx, HolidayCreateRequest)`, `patchHoliday(ctx, id, HolidayPatchRequest)`, `deleteHoliday(ctx, id) -> boolean` | `HolidayActorContext(tenantId, actorEmail, actorRole)` |
| `AttendanceCorrectionService` | `listCorrections(ctx, CorrectionListQuery)`, `createCorrection(ctx, CorrectionCreateRequest)`, `reviewCorrection(ctx, id, CorrectionReviewRequest)` | `CorrectionActorContext(tenantId, actorEmail, actorRole, actorUserId, employeeId, permissions)` |

DTO records (one public type per file): responses `AttendanceRecordDTO`,
`ShiftDTO` (incl. `ShiftRow` superset fields + list-only `assignedCount`),
`HolidayDTO` (incl. `HolidayRow` superset), `AttendanceCorrectionDTO`, list
responses, `MyAttendanceResponse`/`MyAttendanceSummary`,
`AttendanceSummaryResponse`/`AttendanceDaySummary`/`AttendanceEmployeeSummary`/
`AttendanceTotals`, `ShiftListResponse`/`ShiftRoster`/`RosterEmployeeDTO`,
`ShiftAssignmentDTO`, and the `{shift}`/`{holiday}`/`{correction}`/
`{record}`/`{assignment}`/`{ok}` wrappers; requests `ShiftCreateRequest`,
`ShiftPatchRequest`, `ShiftAssignRequest`, `HolidayCreateRequest`,
`HolidayPatchRequest`, `CorrectionCreateRequest`, `CorrectionReviewRequest`
(`action` stays the lowercase wire String `"approve"|"reject"`, as in TS);
queries `AttendanceRecordListQuery`, `AttendanceMeQuery`,
`AttendanceSummaryQuery`, `HolidayListQuery`, `CorrectionListQuery`.

## Cross-module needs (TODO only — no imports from this module)

- **employees module**: employee name/code/department for
  `AttendanceRecordDTO`/`AttendanceCorrectionDTO`/`RosterEmployeeDTO`/
  summary `perEmployee.name`; live-employee checks (not soft-deleted, not
  EXITED) in `assignShift` and shift resolution; `Employee.shiftId` writes in
  `assignShift` and reads in `resolveEmployeeShift` / roster headcounts.
  Join/lookup mechanism (service call vs. read model) is an integrator call.
- **auth / tenantworkspace modules**: authenticated tenant context supplying
  every actor-context field (tenant id, employee id, actor user id/email/
  role, permissions) plus permission enforcement
  (`attendance:read_all|manage_shifts|manage_holidays|approve_corrections`),
  the `attendance` feature-flag gate, and the maintenance gate. Until then
  controllers read interim `X-Tenant-Id`, `X-Employee-Id`, `X-Actor-Email`,
  `X-Actor-Role`, `X-Actor-User-Id`, `X-Permissions` (comma-separated) and
  `X-Timezone` headers — **placeholder only, not a security boundary**.
  Tenant timezone lookup (`Tenant.timezone`, `tenantToday`) also belongs here.
- **platform-admin module**: `features.attendance` settings gate
  (`assertAttendanceFeature` in every TS route).
- **notifications module**: `notifyPermissionHolders(permission =
  "attendance:approve_corrections", ...)` on correction creation.
- **payroll module**: payroll-run existence check for the correction record's
  period on approve (`PAYROLL_LOCKED` 409 in TS review flow).
- **audit (common/platform)**: tenant audit writes on shift/holiday/correction
  mutations (`attendance.shift.*`, `attendance.holiday.*`,
  `attendance.correction.*`).
- **leave / nightly sync (unknown owner)**: who creates ABSENT / ON_LEAVE /
  HOLIDAY rows (UI copy references a nightly sync). Rows are read here but
  never created by these routes except via punches.

## Porting risks / TODOs

- **No implementations yet**: service interfaces and plain repositories only.
  Impl phase must port: punch overnight attribution + conditional atomic
  claims (`updateMany ... checkIn/checkOut IS NULL`, unique-conflict
  backstop), correction effective-pair validation + overnight checkout
  normalization + transactional review claims, single-default-shift
  transactions + promote-on-delete, roster cap (200) + headcounts, summary
  92-day bound and default 14-day window, self-scoping without `read_all`.
  Pure calculators to port: `attendanceFromShift`, `shiftDateForPunch`,
  `normalizeOvernightCheckOut`, `monthWindow`/`resolveSummaryWindow`/
  `inclusiveSpanDays`, `isSelfReview`, `firstDefaultCandidate`, static
  fallback shift (09:00-18:00, 60/15/45).
- **Auth headers are a placeholder** (see above): controllers currently trust
  `X-Tenant-Id` etc. Must be replaced by the real tenant context before any
  deployment; permission/feature/maintenance gates from the TS routes are
  not yet enforced anywhere.
- **Timezone handling**: Prisma `checkIn`/`checkOut` are instants; mapped to
  `LocalDateTime` (zone dropped) per the allowed-type list. TS does all
  punch math in the tenant timezone. The correction dialog sends
  `toISOString()` values (with `Z`) into `LocalDateTime` request fields —
  Jackson accepts an offset, but wall-clock conversion must be verified and
  handled in the impl. Response timestamps serialize without offset, unlike
  TS ISO strings.
- **Date-as-string -> `LocalDate`**: `Holiday.date` and
  `AttendanceRecord.date` were Prisma Strings; if the target schema keeps
  `varchar(10)` columns, JPA/Hibernate will need the column type checked
  (LocalDate maps to `date` by default). Same for enum columns: DB values
  must be the uppercase enum names (`PRESENT`, `PENDING`, `PUBLIC`, ...).
  `AttendanceRecord.source` deliberately remains `String` (extensible in TS).
- **Partial unique indexes not expressible in JPA annotations**: TS relies on
  migration-only partial indexes — shift `(tenantId, name) WHERE deletedAt
  IS NULL`, holiday `(tenantId, date, name) WHERE deletedAt IS NULL`, and the
  single-default-shift index. These need DDL in the migration phase; only
  `attendance_record (tenant_id, employee_id, date)` is expressed here.
  Soft deletes are manual (`deletedAt` set by service code; every query must
  filter it, as the TS repositories do).
- **ID generation**: Prisma `cuid()` strings vs. JPA `GenerationType.UUID`
  (36-char UUIDs). If the DB is shared with TS data or cuid format matters to
  the frontend/tests, align the generator centrally in the impl phase.
- **Timestamps**: `createdAt`/`updatedAt` are plain columns (no
  `@CreatedDate`/`@LastModifiedDate` yet) — auditing listeners/config are an
  integrator decision. Field defaults (shift minutes, status `PRESENT`,
  correction `PENDING`, source `WEB`) are Java field initializers, matching
  Prisma `@default`s at object creation; DB defaults should mirror them.
- **Cross-field validation** (shift start != end incl. merged patch values,
  real calendar dates, correction "at least one punch", effective-pair and
  window checks, future-punch rejection) is service-side logic in TS and
  remains TODO for the impl; bean-validation annotations cover only the
  per-field zod rules.
- **Error contract**: TS throws typed `ApiError`s (404/409/422 with codes).
  Impl phase should map these to `BusinessException` /
  `ApiResponse.fail(...)` consistently with the common kernel; the skeleton
  controllers do not catch exceptions.
- **Roster cap/total semantics**: `ShiftRoster.total` is the full live-employee
  count while `rows` is capped at 200 (TS `ROSTER_PAGE_SIZE`) — preserve in
  the impl.

Verified locally: `mvn clean compile` (JDK 25) — BUILD SUCCESS.

## UI depth additions (issue #109)

Implemented in this slice:

- **Roster board** — `GET /api/v1/tenant/attendance/shifts/assignments/roster?from=&to=`
  (`ShiftRosterBoardService`) returns employees × days with the resolved
  effective shift, holiday and weekly-off overlays, capped at 200 employees
  (62-day window). The Shifts tab renders it as a week/month grid with
  drag-to-assign (one-day EMPLOYEE row) and checkbox + bulk assignment.
- **Assignment history** — the assignments list now forwards the existing
  `sourceType` / `sourceId` / `shiftId` server filters from the UI, and
  employee rows display names instead of raw ids.
- **Correction payroll preview** — `POST /attendance/corrections/preview`
  dry-runs the same effective-pair validation as create and returns the
  resulting status/worked/late/overtime plus the LOP delta
  (ABSENT 1.0, HALF_DAY 0.5, else 0). The dialog shows it before submission.
- **Correction evidence** — V60 adds `attendance_correction.evidence_url`
  (http(s)-only, 500 chars). The dialog accepts an optional evidence link,
  reviewers see it on the request card, and a rejected request can be
  re-opened pre-filled ("Request again").
- **Period-lock indicator** — `GET /attendance/period-locks?from=&to=` reads
  finalized payroll runs (APPROVED/PAID/LOCKED) through
  `PayrollPeriodLockPort` (adapter in payroll infrastructure). Records/Today
  show a banner and the correction dialog blocks submission for a locked
  month with the run status as the reason.
- **Missed-punch exceptions** — the Today board lists open check-ins and
  check-outs without a check-in with an HR auto check-out action.

Still open (explicitly deferred, not faked):

- **Binary evidence upload** — only a URL is stored; there is no shared
  attachment/storage service for attendance yet (documents owns its own
  storage). A file upload needs that service first.
- **Overtime approval routing** — OT minutes are computed and shown, but no
  approval entity/flow exists yet.
- **Holiday calendar by location** — `holiday` has no location column; a
  location-scoped calendar is a schema change plus backfill.
- **Server-side period-lock enforcement** on correction create/approve — the
  UI blocks visibly; the payroll-owned lock check on the write path stays
  with the separately tracked payroll-lock work.
- **Deficit detection** (worked &lt; expected beyond missed punches) and a
  server-side exception filter — the current list is page-scoped over the
  Today board.
- **Team memberships** in resolution — still unmodelled on Employee, so the
  TEAM tier stays skipped (see `EmployeeShiftContextPort`).
