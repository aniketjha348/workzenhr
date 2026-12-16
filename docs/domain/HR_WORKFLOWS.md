# HR Workflows — employee lifecycle, onboarding/offboarding, attendance, leave, approvals

Status legend:

- **DONE (contracts)** — Java entity/repository/service interface/controller exists and compiles. Per `docs/reports/INTEGRATION_REPORT.md` (904 module files, 237 endpoints, `mvn test` BUILD SUCCESS) service implementations were **not** part of that wave.
- **PARTIAL** — contract/model exists; behavior, gate, calculator, or cross-module wiring missing.
- **TARGET** — required by master prompt §3.1–§3.6, not present in current contracts.
- At time of writing, a glob for `*Impl.java` under `backend/src/main/java/com/workzenhr/**` found **no implementations**. `docs/TASKS.md` lists employees/leave/attendance impl slices as IN_PROGRESS in the current wave — re-check before relying on either statement.

Evidence: `docs/reports/INTEGRATION_REPORT.md`, `docs/TASKS.md`, `docs/modules/employees.md`, `docs/modules/attendance.md`, `docs/modules/leave.md`, `docs/modules/lifecycle.md`, `docs/modules/approvals.md`, and the Java packages named in each workflow below. Cross-cutting placeholders in all of these modules: controllers read `X-Tenant-Id` / `X-Actor-*` / `X-Permissions` headers instead of a session principal; TS permission/feature/maintenance gates are noted but not enforced; tenant audit/notification wiring is TODO. Every workflow below inherits those gaps.

---

## 1. Employee lifecycle (prompt §3.1, §3.2)

### States (actual)

`Employee.employmentStatus` is a `String` (Prisma-style, not a Java enum): **`PROBATION | ACTIVE | NOTICE_PERIOD | EXITED`**, default `ACTIVE` (`backend/.../employees/domain/Employee.java:93-95`; `EmployeeListQuery` documents `ALL | PROBATION | ACTIVE | NOTICE_PERIOD | EXITED`).

Prompt §3.1 target vocabulary is wider: draft, invited, onboarding, active, probation, confirmed, leave of absence, suspended, notice period, exited, terminated, deceased, archived. **TARGET gaps:** no `DRAFT`/`INVITED`/`ONBOARDING`/`SUSPENDED`/`ON_LEAVE`/`TERMINATED`/`DECEASED`/`ARCHIVED` states in current contracts; soft-delete (`deletedAt`) + `loginStatusBeforeDelete` snapshot is the current archive-like mechanism. Worker types (employee, fixed-term, intern, apprentice, consultant, contractor, tenant-configurable) are **TARGET** — no worker-type field was found in the employees inventory; do not assume every worker is eligible for every benefit/statutory program (prompt §3.1) once added.

### Transitions and contracts

| Transition | Java contract | Notes / guards |
|---|---|---|
| Create employee | `EmployeeService.createEmployee` (`POST /api/v1/tenant/employees`, 201) | Auto employee code (`EMP-00XX` per tenant under lock in TS; impl responsibility); EXITED/probation start-status rules; seat gate is billing TODO |
| Patch employee | `EmployeeService.patchEmployee` (`PATCH /{id}`) | TS distinguishes absent vs explicit `null` (clear field); Java records collapse both to null — presence-tracking is an impl decision, critical for bank/IFSC clearing |
| Status action | `EmployeeLifecycleService.updateEmployeeStatus` (`POST /{id}/status`): activate \| deactivate \| exit \| reinstate | Self/rank/OWNER guards, login disable + session revocation on exit/deactivate are auth-owned impl responsibilities |
| Soft delete | `EmployeeLifecycleService.deleteEmployee` (`DELETE /{id}`) | Row retained; login disabled; `loginStatusBeforeDelete` snapshot taken |
| Restore | `EmployeeLifecycleService.restoreEmployee` (`POST /{id}/restore`) | Restores the pre-delete login-status snapshot — must never resurrect a DISABLED login blindly; seat re-consumption check |
| Reset password | `EmployeeLifecycleService.resetEmployeePassword` (`POST /{id}/reset-password`) | Temp password issuance/hashing auth-owned; keeps DISABLED logins disabled |
| Probation confirm | `lifecycle.application.ProbationService.confirmProbation` (`POST /api/v1/tenant/lifecycle/probation`) | Cross-module transition PROBATION → ACTIVE on Employee (see §3) |
| Exit initiate | `lifecycle.application.ExitService.initiateExit` | Cross-module transition → NOTICE_PERIOD (see §4) |
| Exit settle | `ExitService.settleExit` | Cross-module transition → EXITED + exit date; session revoke auth TODO |
| Import / export | `EmployeeImportExportService` (CSV export raw `text/csv`; import ≤2 MB, ≤500 rows in TS) | Salary column only under `employees:read_salary`; audit before returning bytes; per-row error report `{row,error}` |

**Allowed-transition enforcement is TARGET impl work:** current contracts carry the status `String` and the action endpoints, but no transition table/guards exist in Java yet. Invalid transitions (e.g. EXITED → ACTIVE except via reinstate/restore paths) must be refused by the impl.

### Permissions and sensitivity

TS gates (not enforced in Java controllers yet): `employees:read`, `employees:write`, `employees:read_salary`, `org:read`, `org:write`, maintenance gates. Salary/bank/PAN/`SALARY_REVISION` event details must be masked unless the caller has `employees:read_salary`; self-salary changes are forbidden; options/ESS payloads must never include them (`docs/modules/employees.md` Risks).

### Organization structure (prompt §3.2)

Entities DONE (contracts): `Department` (unique tenant+name, `headEmployeeId` by id), `Designation` (unique tenant+title), `Team` (unique tenant+name), `OfficeLocation` (unique tenant+name; department `location` is free text, not an FK) — via `OrganizationService` and `OrgChartService.getOrgChart` (all non-EXITED employees, unpaged in TS). **TARGET:** multiple legal entities, branches, cost centres, positions/headcount planning, effective-dated org chart, circular-manager prevention, and transfer/promotion history — none are in the inventoried contracts. Manager/department changes today are current-value columns on `Employee`, not effective-dated history (compensation is the exception: `SalaryStructure.effectiveFrom` in payroll — see `PAYROLL_ENGINE.md` §3).

### Audit events

`EmployeeEvent` entity exists; TS writes events on create/patch/lifecycle/import, with `SALARY_REVISION.detail` embedding amounts (salary-gated). Tenant audit (`writeTenantAudit` on every mutation/export/import) has **no Java port yet** — audit owner TBD, impls must emit. Dictionary of event names beyond `SALARY_REVISION` was not inventoried in the employees doc; pin during impl.

## 2. Recruitment → preboarding → onboarding (prompt §3.3)

Two connected but distinct flows per prompt §3.3. Current contract coverage is asymmetric:

| Flow piece | Status | Evidence |
|---|---|---|
| Candidate preboarding record (ATS conversion without employee access) | TARGET in lifecycle contracts | No preboarding entity in `docs/modules/lifecycle.md` inventory; recruitment module exists as contracts (48 files / 12 endpoints per integration report) but conversion flow not inventoried there |
| Secure expiring invitation for personal/bank/tax/identity data | TARGET | Not in lifecycle contracts inventoried |
| Offer/appointment letters with versioned templates, e-sign, expiry | TARGET here; documents/letters UI exists in frontend copy | No offer entity in lifecycle inventory |
| Background verification consent/status | TARGET | — |
| Employee onboarding checklist | PARTIAL | `OnboardingService.getOnboardingChecklist` → `OnboardingChecklistDto` computed from cross-module counts + tenant industry/about. **No onboarding instance/checklist entity** — completion state is computed, not stored |
| Onboarding/exit tasks | PARTIAL (contracts) | `HrTask` (`kind` default `ONBOARDING`, `status` default `PENDING`, `dueDate` String) + `TaskService` list/create/patch/delete; `HrTaskTemplate` + `TemplateService` CRUD |
| Checklist/template versioning on a completed record | TARGET | Prompt §3.3: completed record must retain which template/policy version applied — templates have no version field in inventory |
| Mandatory-task override with reason/approval | TARGET | No override fields in `HrTask` inventory |
| Probation seeding on employee create | PARTIAL | Employees doc cross-module TODO: "probation onboarding `HrTask` seeding on create" — lifecycle-owned, not wired |

Permissions (TS, not enforced in Java): all lifecycle routes require `lifecycle:manage`; onboarding GET is OWNER-only; mutations assert not-maintenance. Controller header bridge (`X-Tenant-Id`/`X-Actor-Email`/`X-Actor-Role`) replaces all of it for now.

Audit: tenant audit writes TODO (owner TBD). Notifications (`notifyEmployeeUser`) TODO.

## 3. Probation

- **State source:** projection, not a table — `employmentStatus=PROBATION`, `probationMonths`, `joiningDate`, `confirmedAt` on the employees-module `Employee` (`docs/modules/lifecycle.md`).
- **Contracts:** `ProbationService.listProbation`, `ProbationService.confirmProbation` (`POST /api/v1/tenant/lifecycle/probation` → `{employee:{id}}`).
- **Transition:** confirm → employee status ACTIVE (cross-module employees impl must perform it; lifecycle module must not import employees).
- **TODO impl:** list filters/paging semantics, confirm guards (already confirmed? exited?), `EmployeeEvent` write, notifications. Permission `lifecycle:manage` (TS) unenforced in Java.

## 4. Offboarding, exit, rehire (prompt §3.4)

### States (actual)

`ExitRecord.status`: **`INITIATED | IN_PROGRESS | SETTLED | CANCELLED`** (default `INITIATED`; unique `(tenantId, employeeId, lastWorkingDate)`). Task mutation guard: `assertExitTaskMutable` → 409 `EXIT_FINALISED` once finalised (available via `ExitRecordRepository` in-module).

### Flow and contracts

| Step | Contract | Behavior notes |
|---|---|---|
| Initiate exit | `ExitService.initiateExit` (`POST /api/v1/tenant/lifecycle/exits`, 201) | Employee → NOTICE_PERIOD (cross-module); exit tasks created from template kinds |
| Detail + settlement preview | `ExitService.getExitDetail` (`GET /exits/{id}` → `{exit,tasks,preview}`); `previewSettlement` is interface-only (embedded in detail, no standalone route) | TS `computeExitNumbers` reads latest `SalaryStructure` (else `Employee.salaryMonthly`), leave-year policy + paid balances with carry-forward for encashment, open asset count — **payroll/leave/assets contracts do not exist yet for Java to consume**; settlement stored as JSON string in TS (`ExitRecord.settlement`) vs real payroll F&F run link is an open payroll decision |
| Cancel exit | `ExitService.cancelExit` (`PATCH /exits/{id}`) | Restores PROBATION/ACTIVE on employee (cross-module) |
| Settle | `ExitService.settleExit` (`POST /exits/{id}/settle`) | Employee → EXITED + exitDate; session revoke (auth TODO); **PAY-N04 double-pay guard:** 409 `PAYSLIP_EXISTS_FOR_LWD_MONTH` if an APPROVED/PAID payslip exists for the last-working-day month |

Exit types (resignation, termination, retirement, death, contract end, abandonment — prompt §3.4) are **TARGET** taxonomy; no exit-type enum/field was inventoried on `ExitRecord` beyond the status above. Handover, exit interview, asset return, access-revocation timing, clearance checklist, and emergency revocation are represented only as `HrTask` rows (kinds) today — workflow semantics are TARGET.

**Rehire is TARGET:** no employment-episode/person-link entity in current contracts. Prompt §3.4 requires a new episode linked to the same person without erasing prior employment/payroll history, and exit reversal only before irreversible financial/legal finalization via an audited, permissioned workflow. F&F calculation ownership (lifecycle JSON vs payroll run) must be decided before either impl is written — see `PAYROLL_ENGINE.md` §11 PAY-24.

Permissions: `lifecycle:manage` on all routes (TS), unenforced in Java. Audit/notification wiring TODO. Money rounding in TS F&F uses whole-rupee `Math.round`; Java must pin `HALF_UP` 0dp equivalence or amounts drift (lifecycle Risks).

## 5. Attendance and shifts (prompt §3.5)

### Concepts in current contracts

Entities (DONE as contracts): `Shift` (`startTime`/`endTime` String "HH:MM", breaks/grace/overtime-after minute fields, `isDefault`, soft-delete), `Holiday` (`LocalDate`, `HolidayType` PUBLIC/OPTIONAL/COMPANY), `AttendanceRecord` (unique `(tenantId, employeeId, date)`; `AttendanceStatus` PRESENT/LATE/ABSENT/ON_LEAVE/HALF_DAY/HOLIDAY; nullable `CorrectionStatus`; `source` extensible String: WEB\|BIOMETRIC\|GPS\|API per Prisma comment), `AttendanceCorrection` (`CorrectionStatus` PENDING/APPROVED/REJECTED, reviewer fields).

Service interfaces: `AttendanceRecordService` (list/me/summary), `PunchService` (checkIn/checkOut), `ShiftService` (list/create/patch/delete/assignShift), `HolidayService` (list/create/patch/delete), `AttendanceCorrectionService` (list/create/review). 17 endpoints under `/api/v1/tenant/attendance`.

Actor contexts mirror TS verbatim (`AttendanceRecordActorContext`, `PunchActorContext` incl. tenant timezone, `ShiftActorContext`, `HolidayActorContext`, `CorrectionActorContext`) — supplied today by spoofable `X-*` headers.

### State machines implied by contracts

- Punch: no record → check-in creates today's record (overnight attribution, conditional atomic claims `checkIn/checkOut IS NULL`, unique-conflict backstop — all impl-phase porting from TS `punch.service`); check-out completes it. Future-punch rejection and duplicate/out-of-order handling are service-side TS logic, **not ported**.
- Correction: `PENDING → APPROVED | REJECTED` via `reviewCorrection` (wire `action` stays lowercase `"approve"|"reject"`). Effective-pair validation + overnight checkout normalization + transactional review claims are impl TODO. Approving a correction whose period has a payroll run fails `PAYROLL_LOCKED` (409) — payroll existence check is cross-module TODO.
- Shift default: single-default transactions + promote-on-delete are impl TODO; partial unique indexes (shift tenant+name, holiday tenant+date+name, single-default) are migration DDL, not JPA annotations.

Pure calculators **not ported** (interfaces only): `attendanceFromShift`, `shiftDateForPunch`, `normalizeOvernightCheckOut`, month/window helpers, `isSelfReview`, `firstDefaultCandidate`, static fallback shift (attendance.md Risks). Port these with TS tests as oracle.

### Gaps vs prompt §3.5 (TARGET)

- Pluggable sources beyond the `source` String (mobile/biometric/GPS-geofence with opt-in, disclosure, minimization) — no source-adapter contracts exist.
- Shift templates beyond fixed single shift (flexible/rotating/split/weekly roster, custom working days, multiple sessions/breaks, half/full-day thresholds as height-of-policy config) — current `Shift` is one start/end pair; **policy versioning of attendance rules** (rounding, grace windows, overtime eligibility) is TARGET config, not fields on today's entity beyond break/grace/overtime-after minutes.
- Shift assignment history/effective-dating, swaps with approval: `assignShift` writes `Employee.shiftId` (current value only); history is TARGET.
- **Nightly sync owner unknown:** ABSENT/ON_LEAVE/HOLIDAY rows are read but created by no inventoried route except punches and leave final-approval marking. Whoever owns daily derivation (worker) must be decided in impl wave.
- Period lock / controlled reopen with payroll-impact checks: only the correction-side `PAYROLL_LOCKED` guard is inventoried; a full lock workflow is TARGET.
- Manual adjustments with maker–checker: correction review is single-step today; maker–checker adjustment workflow is TARGET.

### Permissions, audit

TS gates (unenforced in Java): `attendance:read_all`, `attendance:manage_shifts`, `attendance:manage_holidays`, `attendance:approve_corrections`, `attendance` feature flag, maintenance gate. Audit names: `attendance.shift.*`, `attendance.holiday.*`, `attendance.correction.*` (tenant audit port does not exist yet). Notifications: permission-holder fan-out on correction creation (`attendance:approve_corrections`) — TODO. Self-review prevention (`isSelfReview`) is a calculator to port.

Timezone warning (load-bearing): TS punch math is in tenant timezone; Java mapped instants to `LocalDateTime` (zone dropped) and the correction dialog sends offset instants — wall-clock conversion must be verified in impl. Never use server-zone `LocalDate.now()`.

## 6. Leave policy engine (prompt §3.6)

### Current model (contracts DONE, calculators/jobs NOT ported)

Entities: `LeaveType`, `LeaveRequest` (+ `LeaveRequestSegment` per leave-year), `LeaveLedgerEntry` (append-only), `LeaveBalance`. Service interfaces: `LeaveTypeService`, `LeaveRequestService` (list mine\|team\|all, create, decide approve/reject/cancel), `LeaveBalanceService`, `LeaveCalendarService`, `LeaveAccrualService`. 9 endpoints under `/api/v1/tenant/leave`.

`LeaveType` fields (actual): `annualQuota` (entity default 12 — a code default from TS, not a statutory value), `isPaid` (default true), `carryForward` (default false), `carryForwardCap`, `accrualModel` (default `UPFRONT`), accrual amount/ceiling, `code`, `colorKey`, soft-delete. Unique `(tenantId, name)`.

### Accrual models

Ported-as-design from TS calculators (`leave-accrual.ts`, daily-ops job) — **concepts present, Java posting not implemented**:

| Model | Behavior (TS truth, preserve or consciously fix — never silently "rationalize") |
|---|---|
| UPFRONT | Quota credited once at lazy balance creation; no separate posting |
| MONTHLY | `amount × employedDays/totalDays` in period ∩ employment window; posted by daily-ops job only for MONTHLY/ANNIVERSARY |
| ANNIVERSARY | `amount` per anniversary strictly after joining (Feb 29 → Feb 28 non-leap); no joining date ⇒ 0 |
| Ceiling | `min(credit, max(0, ceiling − alreadyAccruedInCycle))`; null/non-finite = uncapped |
| Rounding | 2dp clamp in TS (`Math.round((n+EPSILON)*100)/100`); pin exact `BigDecimal` equivalence at .005 boundaries |

Job quirks that must survive or be explicitly redesigned: dedupe stamp `ACCRUAL:YYYY-MM` in ledger `note` (no period column) rechecked under balance row lock; lazy-create sets `entitled = annualQuota` **then adds the credit** (full quota at first posting for MONTHLY/ANNIVERSARY types — stacks on top). Employment window = `[joiningDate ?? periodStart, leavingDate ?? periodEnd]`.

**TARGET accrual models not in current contracts:** weekly, per-pay-period, calendar-year/financial-year cycle anchors beyond the leave-year policy (CALENDAR / FINANCIAL=Apr / CUSTOM month + `allowCrossYearLeave`), attendance/worked-hours-based accrual, manual credit as a first-class entry type. No `LeavePolicy`/`LeavePolicyVersion` entity exists — policy today is fields on `LeaveType` + tenant policy fields riding on `LeaveActorContext` (`weeklyOffDays`, `timezone`, `leaveYearType`, `leaveYearStartMonth`, `allowCrossYearLeave`).

### Ledger and balances

- Append-only `LeaveLedgerEntry` (`days`/`balanceAfter` Decimal(14,2)): REQUESTED reservation rows on create, ACCRUAL postings by job, approve/reject/cancel deltas via `releasePending`/`movePendingToUsed` clamping (pending clamped at 0; drift cases may create the balance row with **no** ledger row on reject/cancel).
- `available = max(0, entitled + CF − used − pending)`; balances lazy-created with `entitled = annualQuota` (current quota even for prior years); changing quota later does not rewrite existing rows.
- **Carry-forward is computed, never stored:** `CF(Y) = min(cap, max(0, entitled(Y-1)+CF(Y-1)−used(Y-1)))` folded over a contiguous ≤10-year chain (gap ends chain); **pending is not deducted** in CF (unlike `available`); stored column stays 0 in TS — impls must not read it as the allowance, and `carryForwardDays` precondition is the computed chain value (also for ESS/F&F/encashment consumers).
- Request integrity (impl must keep): one tx with per-employee serialization (`pg_advisory_xact_lock` in TS ⇒ Java native advisory lock or equivalent), balance rows `SELECT … FOR UPDATE` ascending year, authoritative overlap re-check inside tx, per-segment balance validation (paid types enforced per segment-year; unpaid skip balance check but still reserve pending), zero-working-day segments dropped before counting (total 0 ⇒ 422 `NO_WORKING_DAYS`), cross-year disallowed ⇒ 422.

**Sandwich rule: TARGET and explicitly absent.** No sandwich/holiday-inclusion field exists on `LeaveType` or in the leave inventory. Prompt §3.6 requires sandwich and holiday/weekend inclusion to be explicitly configurable per policy — design the config (e.g. on the future leave-policy version) during impl; do not impose a universal rule and do not claim current support. Same TARGET bucket: half-day/hourly leave, retrospective/advance-notice/blackout/min-max-consecutive rules, document-after-duration requirements, team staffing constraints, clubbing/conversion, comp-off earn/expiry as first-class flows, encashment/min-retained/max-balance/expiry/year-end reset behaviors beyond carry-forward cap + accrual ceiling.

### Request state machine and approvals

`LeaveRequest` status is a String (PENDING/APPROVED/REJECTED/CANCELLED family in TS decision service; exact enum set to pin in impl). Decide flow: status-guarded `PENDING → …` claim inside tx; final approval step recorded **inside** the finalization tx; reject cascade (step REJECTED + rest SKIPPED) atomic with the claim; cancel closes steps after commit. Error codes TS ⇒ Java mapping TODO: 404 NOT_FOUND, 403, 409 OVERLAP/NOT_PENDING/NOT_CURRENT_APPROVER/LEAVE_TYPE_IN_USE, 422 INSUFFICIENT_BALANCE/NO_WORKING_DAYS/CROSS_YEAR_NOT_ALLOWED/INVALID_RANGE, 400 NO_EMPLOYEE_PROFILE.

Final approval side effects: create missing ON_LEAVE attendance rows for elapsed working days, never clobber PRESENT/LATE/HALF_DAY (attendance cross-module TODO).

Permissions (TS, unenforced): `leave` feature flag, `leave:read_all` (calendar, cross-user balances, team/all lists), `leave:request` (create), `leave:manage_types`, maintenance on writes. Audit names: `leave.type.*`, `leave.request.*`, `leave.request.step_approved`. Notifications: approver fan-out on create (permission holders or current chain level), requester on approve/reject (log-only after commit in TS).

**Payroll LOP feed:** unpaid-leave LOP is promised by UI copy but no leave→payroll call exists in inventoried leave services — TARGET integration, must distinguish paid/unpaid/attendance-LOP without double deduction (see `PAYROLL_ENGINE.md` §4.2).

## 7. Approval routing (prompt §3.6 multi-level, §4 workflow engine)

### Current contracts (approvals module)

Entities: `ApprovalWorkflow` (`levels` JSON `TEXT`, soft-delete; module+name partial-unique is migration-only), `ApprovalStep`. Enums: `ApprovalModule` = LEAVE, ATTENDANCE_CORRECTION, EXPENSE, LETTER, EXIT; `ApproverType` = MANAGER, ROLE, USER; `ApprovalStepStatus` = PENDING, APPROVED, REJECTED, SKIPPED.

Interfaces: `ApprovalWorkflowService` (workflow CRUD, approver picker, `assertLevelsResolvable`, `resolveApprover`, `roleHolderIds`) and `ApprovalChainService` (`listInbox`, `getChain`, `startApprovalChain`, `recordStepDecision`, plus pure primitives `parseLevels`/`normalizeLevels`/`levelMatches`/`currentStep`/`actorCanAct` and guards). TS semantics to reimplement exactly: max 5 levels, ROLE requires role, USER requires user, managerDepth clamped 1–5, malformed JSON ⇒ no chain, criteria ranges (`minDays<=maxDays`, `minAmount<=maxAmount`) were zod refinements ⇒ impl-enforced.

**Only LEAVE is wired** (`WIRED_APPROVAL_MODULES = ["LEAVE"]` in TS): workflow create for other modules must still reject 422 until those modules consume chains. Leave is the only inventoried consumer of `startApprovalChain`/`getChain`/`recordStepDecision`; attendance corrections today use single-step review, payroll approval is run-level (§6 of PAYROLL_ENGINE), expenses/letters/exits are TARGET consumers.

Highest-risk behavioral item: TS `recordStepDecision` joins the caller's finalization transaction (decision + parent terminal claim commit atomically); the Java input record drops the tx — impl must join the calling module's transaction (e.g. leave finalize). Intermediate steps and the log-only `surfaceNoEligibleRoleApprovers` failure isolation (uses global non-tx client for requester notification) must be preserved.

Permissions (TS, unenforced): `approvals:manage`, maintenance gate. Audit names: `approval.workflow.created/updated/deleted`, `approval.chain.level_skipped`, `approval.chain.no_eligible_approvers`. Notifications/email on chain start (LEAVE approval-pending email, log-only failure) — communications port TODO. Inbox enrichment (per-entity title/detail/link summaries) is TODO behind step rows; fallback `title=entityType, link=#/app/dashboard` in TS.

**TARGET vs prompt:** criteria-based routing beyond the current level criteria (duration/amount/department/location/leave-type as inventoried), delegation/out-of-office, auto-approval rules, escalation timers, and a general workflow engine (§4) are not in current contracts. Self-approval exclusion exists as guards (`excludeRequesterFromRecipients`, `isSelfAssignedApprover`) — pin in impl tests.

## 8. ESS / MSS scopes

`EssService.getEss` (employees module) aggregates self-scoped data (cross-module summary DTO copies until shared contracts exist). Leave list scopes: `mine | team | all` (team needs employees `managerId` reads). Default landing route in the copied frontend: `employees:read` ⇒ dashboard, else ESS (`frontend/src/modules/tenant-workspace/ui/TenantApp.tsx`) — UI behavior only; backend scoping is impl work.

## 9. Workflow test obligations (prompt §15, tailored)

| ID | Case | Status |
|---|---|---|
| HR-01 | Employee status machine: every legal transition succeeds, illegal transitions refused; soft-delete/restore preserves login snapshot; reset-password never enables DISABLED login | TODO (impl) |
| HR-02 | Salary masking: `employees:read_salary` absent ⇒ masked/absent salary, bank, PAN in detail, options, ESS, export | TODO |
| HR-03 | Import: per-row errors, duplicate-email, seat limit, header variants, ≤ limits; export formula-injection escaping | TODO |
| HR-04 | Attendance punch: overnight attribution, duplicate/out-of-order events, grace/late boundaries, cross-midnight checkout normalization | TODO (calculator port) |
| HR-05 | Correction: self-review refused, effective-pair validation, payroll-locked period refusal, before/after audit | TODO |
| HR-06 | Leave accrual: UPFRONT/MONTHLY/ANNIVERSARY golden cases incl. joiner/leaver proration, Feb-29, ceiling, dedupe stamp under row lock | TODO (oracle: TS calculators) |
| HR-07 | Carry-forward chain: ≤10y fold, gap termination, pending excluded from CF but deducted in available, cap | TODO |
| HR-08 | Leave request tx invariants: overlap re-checked in tx, cross-year segments, zero-working-day drop, paid vs unpaid pending reservation, reject/cancel ledger equality | TODO |
| HR-09 | Sandwich rule: once configurable (TARGET), inclusion/exclusion per policy version produces documented divergent results | TARGET design |
| HR-10 | Approval chain: level normalization/clamps, criteria matching (days/amount/department/leave-type), manager-chain resolution, requester exclusion, reject cascade SKIPPED, final-step atomicity with leave finalize | TODO |
| HR-11 | Exit: initiate→notice, cancel restores prior status, settle→EXITED + session revoke, PAY-N04 double-pay guard, task immutability after finalise | TODO |
| HR-12 | Probation confirm: PROBATION→ACTIVE exactly once; exited employees excluded | TODO |
| HR-13 | Payroll input integration: approved leave + attendance ⇒ working/paid/LOP days; no double deduction between unpaid leave and attendance LOP | PARTIAL→DONE-pending-leave-feed (Wave AA: tax-profile + verified-proof + YTD + request-level `employeeLopDays` + loan recovery wired into `computeRun`, 21 service tests green; attendance/leave auto-feed into LOP and the no-double-deduction check remains TODO (Wave AC: attendance ABSENT feed now fills LOP under manual `employeeLopDays` via `AttendanceLopPort`; unpaid-leave/attendance double deduction closed in Wave AD: the feed counts ABSENT=1/HALF_DAY=0.5 and ON_LEAVE (paid leave) = 0, manual employeeLopDays replaces (never adds to) the feed per employee — see `docs/TASKS.md` and `docs/reports/WAVE_I_REPORT.md` Wave AC) — see `docs/TASKS.md` and `docs/reports/WAVE_I_REPORT.md` Wave AA) |
| HR-14 | Cross-tenant: every workflow above denied cross-tenant at API and DB layers (prompt §15 E2E #11) | TODO (foundation) |

## 10. Open decisions for the impl wave

1. Status vocabularies: employee lifecycle expansion (draft/invited/suspended/on-leave/terminated/archived) and enum-ification vs String; leave-request and payroll-run vocabularies (§1, `PAYROLL_ENGINE.md` §2).
2. Effective-dated employment history (`EmploymentChange`-style) vs current-value columns + `SalaryStructure.effectiveFrom` only.
3. Leave policy entity/versioning (where sandwich, accrual-cycle, expiry/encashment config lives) vs fields on `LeaveType`.
4. Daily attendance derivation owner (worker) and period-lock workflow.
5. F&F ownership: lifecycle JSON settlement vs payroll F&F run (§4).
6. Approval-chain transaction joining strategy per consumer module; which modules beyond LEAVE consume chains first.
7. Audit/notification ports (owners, event-name dictionaries) — every module above lists these as TODO.
8. Header actor bridge → session principal replacement (foundation wave) before any non-dev exposure.
