# Phase 3a (WFH Attendance Marker + HR_EXECUTIVE Permissions) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make approved work-from-home days real attendance (a non-LOP marker a punch can still replace) and give HR_EXECUTIVE an explicit permission set instead of silently degrading to EMPLOYEE.

**Architecture:** A new foundation port `WfhAttendanceMarkingPort` (primitive payload, no module types) is implemented inside attendance infrastructure over the attendance-owned `attendance_record` table, exactly like the existing `LeaveAttendanceMarkingPort`/`LeaveAttendanceMarkingAdapter` pair. `WfhServiceImpl` calls it best-effort after a final approval, passing the working dates it already knows how to compute. Attendance gains a `WFH` status (additive CHECK widening in V80) that summaries count as present and the payroll LOP feed ignores automatically (it counts only ABSENT/HALF_DAY). HR_EXECUTIVE becomes an explicit entry in the backend and frontend role maps, pinned to HR_MANAGER's operational set minus `settings:manage` plus `reports:read` and `payroll:read_all`, with no payroll approval.

**Tech Stack:** Java 25 / Spring Boot / JPA / Flyway / PostgreSQL 16 (backend, Maven), Next.js 16 / React 19 / TypeScript (frontend, Bun tests).

**Spec:** `docs/superpowers/specs/2026-12-22-platform-completion-design.md` (Phase 3, builder-check resolutions 10–11)

## Global Constraints

- Backend check before every push: `cd backend && .\mvnw.cmd -o -B -ntp test` (must be `BUILD SUCCESS`).
- Frontend checks before every push: `bun run tsc --noEmit`, `bunx eslint .`, `bun test` (in `frontend/`; `npx` is broken in this worktree because bun did not install a `tsc` shim on PATH).
- Migrations are additive: V80 only widens the existing `attendance_record.status` CHECK; no data rewrite, no new table/RLS.
- `attendance_record` is attendance-owned: no other module may read/write it directly; cross-module needs go through a `platform.tenant` foundation port.
- Existing attendance facts are never overwritten: the WFH marker is create-only per `(tenant, employee, date)`, idempotent on replay.
- The payroll LOP feed stays fail-closed and unchanged in policy: only `ABSENT` (1.0) and `HALF_DAY` (0.5) count; `WFH` must count 0.
- HR_EXECUTIVE must NOT hold `payroll:approve`, `payroll:process` or `settings:manage`; it must hold `reports:read` and `payroll:read_all`.
- Commits: plain subject + body, no attribution trailers. Check `git status` for untracked files imported by changed files before committing.

## Review Focus

- Approving WFH on a day that already has a PRESENT, LATE, HALF_DAY or corrected row must leave that row untouched (only missing days are filled).
- A `WFH` attendance row must contribute zero LOP to payroll (the feed counts only ABSENT/HALF_DAY), and must count as present in attendance summaries/overview.
- An employee punching in on an approved WFH day must still be able to record the punch (WFH is a placeholder, like ON_LEAVE), and the stale system note must be cleared.
- HR_EXECUTIVE must not be able to approve payroll or change settings, but must be able to read payroll and reports.
- Replaying the same approval (chain callback or direct decision) must not create duplicate attendance rows, and a rejected/cancelled request must never mark attendance.

---

### Task 1: WFH attendance marker

**Files:**
- Create: `backend/src/main/resources/db/migration/V80__attendance_wfh_status.sql`
- Modify: `backend/src/main/java/com/workzenhr/modules/attendance/domain/AttendanceStatus.java`
- Create: `backend/src/main/java/com/workzenhr/platform/tenant/WfhAttendanceMarkingPort.java`
- Create: `backend/src/main/java/com/workzenhr/modules/attendance/infrastructure/WfhAttendanceMarkingAdapter.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/attendance/application/WfhServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/attendance/application/PunchServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/attendance/application/AttendanceRecordServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/reports/application/OverviewServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/reports/application/ReportQueryServiceImpl.java` (only if its status switch needs a WFH bucket)
- Test: `backend/src/test/java/com/workzenhr/modules/attendance/infrastructure/WfhAttendanceMarkingAdapterTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/attendance/application/WfhServiceImplTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/attendance/infrastructure/AttendanceLopPortAdapterTest.java`

**Interfaces:**
- `AttendanceStatus.WFH` (enum constant).
- `WfhAttendanceMarkingPort`:
  - `record WfhAttendanceNotice(String tenantId, String employeeId, List<String> dates, boolean halfDay, String requestId)`
  - `void markApprovedWfh(WfhAttendanceNotice notice)`; idempotent; existing rows are never modified.
- `WfhServiceImpl#setWfhAttendanceMarkingPort(WfhAttendanceMarkingPort)` as an optional (`@Autowired(required = false)`) setter, so existing constructors/tests keep compiling.
- `WfhAttendanceMarkingAdapter` writes `AttendanceRecord(status=WFH, source="WFH", note="Work from home approved" [+ " (half day)"], break/late/overtime=0)` for each missing date.

- [ ] **Step 1: Write failing adapter tests.** With a mocked `AttendanceRecordRepository` + fixed `Clock`: creates one WFH row per missing date with the exact status/source/note/counters; skips dates that already have any row (PRESENT and corrected rows untouched); a second call for the same dates saves nothing (idempotent); blank tenant/employee or unparseable dates are a no-op.
- [ ] **Step 2: Write failing WFH service test.** In `WfhServiceImplTest`, stub a mocked marking port, approve a pending request as an approver with `attendance:approve_wfh`, and assert the port received exactly the request's working dates (weekly off Sunday + holiday excluded) with `requestId`; a rejection calls it never; a second decision on the already-approved request is a 409 and does not mark again.
- [ ] **Step 3: Write failing LOP test.** With a mocked `JdbcTemplate` capture the SQL and assert the query filters `status in ('ABSENT', 'HALF_DAY')` (so WFH can never be LOP) and that a returned WFH-only day yields no entry.
- [ ] **Step 4: Run the three focused tests, confirm failures.**
- [ ] **Step 5: Add V80 + enum + port + adapter.**
  - V80: `alter table attendance_record drop constraint attendance_record_status_check;` then add `check (status in ('PRESENT','LATE','ABSENT','ON_LEAVE','HALF_DAY','HOLIDAY','WFH'))` (verify the existing constraint name in V1 first; use the same drop/re-add shape as V78).
  - Adapter follows `LeaveAttendanceMarkingAdapter`: fetch the range once, skip existing dates, save only missing ones.
- [ ] **Step 6: Wire the marker into `WfhServiceImpl#decideRequest`.** After the status claim succeeds and only when `approve` is true: compute working dates with the existing `holidaysInRange`/`weeklyOffDays`/`countWorkingDays` helpers, then call the port inside a try/catch (marking must never roll back an approved decision). Recompute the range from the entity (start/end).
- [ ] **Step 7: Update status consumers.** Add `case WFH -> present++` in `AttendanceRecordServiceImpl.Counts.add`; add `"WFH"` to the present bucket in `OverviewServiceImpl.perDay`; add WFH to the punch `clearNote` condition in `PunchServiceImpl`; check `ReportQueryServiceImpl` (count WFH as present, never absent). Compile to find every exhaustive switch.
- [ ] **Step 8: Run the focused tests, then the full backend suite; commit** `Mark approved WFH days on attendance`.

---

### Task 2: HR_EXECUTIVE explicit permissions

**Files:**
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/application/TenantPermissions.java`
- Modify: `frontend/src/shared/permissions/tenant-roles.ts`
- Test: `backend/src/test/java/com/workzenhr/modules/auth/application/TenantPermissionsTest.java`
- Modify: `backend/src/test/java/com/workzenhr/integration/HrWorkflowAcceptanceIntegrationTest.java`

**Interfaces:**
- Backend `ROLE_PERMISSIONS` entry `HR_EXECUTIVE` = `HR_CORE` + HR_MANAGER's operational grants **minus** `settings:manage`, **plus** `reports:read` and `payroll:read_all`. It must not contain `payroll:approve`, `payroll:process`, `settings:manage` or `*`.
- Frontend `ROLE_PERMISSIONS.HR_EXECUTIVE` mirrors the same list (UI only; the server enforces).

- [ ] **Step 1: Write failing backend test.** In `TenantPermissionsTest`: HR_EXECUTIVE contains `reports:read`, `payroll:read_all`, `leave:approve`, `approvals:manage`; does not contain `payroll:approve`, `payroll:process`, `settings:manage`, `*`; is not equal to the EMPLOYEE set.
- [ ] **Step 2: Run it, confirm failure (currently EMPLOYEE set).**
- [ ] **Step 3: Add the backend map entry and the frontend mirror.**
- [ ] **Step 4: Update `HrWorkflowAcceptanceIntegrationTest`** where it asserts HR_EXECUTIVE degrades to EMPLOYEE: replace with assertions on the explicit set and keep the direct-decision gate expectation (the role is not HR_ADMIN/OWNER, so the direct path still refuses even with `leave:approve`).
- [ ] **Step 5: Run focused tests + `bun run tsc --noEmit`; commit** `Give HR_EXECUTIVE explicit permissions`.

## Self-Review

- Spec coverage: WFH approval writes a present-day marker excluded from LOP (Task 1), HR_EXECUTIVE explicit set with no payroll approval/settings manage (Task 2).
- Type consistency: the foundation port payload uses only strings/booleans, so `platform.tenant` stays module-free; the adapter consumes `AttendanceStatus.WFH` defined in the same task.
- Review Focus lines each map to a test in Task 1 or 2.
- Proportion: two small subsystems, each with one shippable task; the plan stays close to the spec.
