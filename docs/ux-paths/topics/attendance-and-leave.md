# Topic: Attendance & Leave

Surface: `/app/attendance` (`AttendancePage`, tabs Today/Records/Shifts/Holidays/Corrections/Biometric/My attendance/Team calendar) and `/app/leave` (`LeavePage`, tabs My leave/Approvals/Calendar/Types/History). ESS punch card lives in My Workspace (`EssCheckInCard`: "Check in" / "Check out", elapsed timer).

## STORY-001: Employee punches in from the ESS card

**Type**: short
**Topic**: attendance-and-leave
**Persona**: Ankit, EMPLOYEE, starts his day from home.
**Goal**: Record his 9:00 check-in without hunting for a menu.
**Preconditions**: Linked employee record; shift with grace minutes; today not a holiday/weekly off.
**Ideal path**: 1 — one "Check in" button. It already exists on My Workspace.
**Alternate paths**: Attendance > My attendance tab shows the same day but no punch button there (verify) — so the ESS card is the only self-service entry.

### Steps
1. Open My Workspace -> "Check in" card shows today's date and status.
2. Click "Check in" -> POST `/api/v1/tenant/attendance/check-in`, card flips to "Checked in at 09:03 · working" with a live elapsed timer.
3. Later, click "Check out" -> record saved with worked minutes; card shows Worked today / In / Out.

### Variations
- Already punched in from a biometric device: the card shows the machine punch and the button must not create a second open punch.
- Early check-in before shift start: status becomes LATE only if past grace; the card itself shows "working".

### Edge Cases
- No employee profile linked: the card renders an empty state ("No employee profile linked").
- Punch while on approved leave: server should refuse or mark ON_LEAVE; UI must not show a confusing "Checked in".
- Double check-in: no second row; the open punch is returned.

---

## STORY-002: Manager scans today's board before standup

**Type**: short
**Topic**: attendance-and-leave
**Persona**: Vikram, TEAM_LEAD, at 9:30 wants to know who is late or absent.
**Goal**: One glance at today's punches.
**Preconditions**: Team members have punched or not.
**Ideal path**: 2 — Attendance, Today tab, read the chips.
**Alternate paths**: Dashboard "Attendance today" card shows the same counts (duplicate information, different depth).

### Steps
1. Attendance -> "Today" tab -> board with employee, check-in/out, status chips (Present/Late/Absent/On leave), auto-refresh every 60 s.
2. Filter by department/status; the first 100 rows render (documented cap — larger tenants see an understated board).
3. Click a row -> no drill-down wired today.

### Edge Cases
- >100 punches: board silently truncates; no "showing 100 of N" indicator (a known code comment in `AttendanceToday.tsx`).
- 60-second auto-refresh while the user is selecting rows can reset scroll/focus.

---

## STORY-003: HR corrects a missed punch

**Type**: medium
**Topic**: attendance-and-leave
**Persona**: Meera, HR_ADMIN; Ankit forgot to check out on Tuesday.
**Goal**: Fix the record with an auditable trail.
**Preconditions**: An open/absent record exists; correction request created by the employee or HR.
**Ideal path**: 4 — Corrections tab, review request, approve, record updated.
**Alternate paths**: The employee can raise it from My attendance ("Request a punch correction"); HR can raise it directly. Both land in the same queue.

### Steps
1. Attendance -> "Corrections" tab -> list of PENDING correction requests with reason.
2. Open the request -> see current vs requested check-in/out.
3. Approve (or Reject with note) -> the attendance record is rewritten and `correctionStatus` set.
4. My attendance reflects the new times; the ledger/audit keeps before/after.

### Variations
- Reject: record stays as captured; employee sees the rejection reason.
- Re-process a biometric event: "Reprocess" action exists on the Biometric tab.

### Edge Cases
- Correction for a date already locked by payroll: must be blocked with a clear reason (verify the lock is enforced in the correction service).
- Correction that changes LOP after payroll ran: no payroll impact preview is offered.

---

## STORY-004: HR assigns a night shift to a team

**Type**: medium
**Topic**: attendance-and-leave
**Persona**: Ravi, HR ops; the support team moves to a 22:00–06:00 shift.
**Goal**: Everyone on the team sees the new shift from Monday.
**Preconditions**: Shift created; employees exist.
**Ideal path**: 3 — Shifts tab, create shift, assign. Today assignment is per-employee (one `shiftId`), not per-team with effective dating.
**Alternate paths**: "Assign shift" also appears on the employee detail/records context (same port, different entry).

### Steps
1. Attendance -> "Shifts" tab -> create shift (name, start, end, break, grace, OT-after, default).
2. Open a shift -> "Assign shift" -> pick employee(s) -> save.
3. Verify in Records that Monday's classification uses the new shift.

### Edge Cases
- Overlapping effective dates: no history, so the previous assignment is simply overwritten — no rollback to last week's roster.
- Assigning to a soft-deleted or foreign-tenant employee: 404 from the port (tested).

---

## STORY-005: HR sets up the holiday calendar

**Type**: short
**Topic**: attendance-and-leave
**Persona**: Ravi; three state holidays announced for next quarter.
**Goal**: Days show as HOLIDAY in the board and payroll.
**Preconditions**: Attendance permission.
**Ideal path**: 3 — Holidays tab, add, save.
**Alternate paths**: None; holidays are not editable from Settings even though leave-year settings live there.

### Steps
1. Attendance -> "Holidays" tab -> list by date.
2. Add holiday (name, date, type) -> saved.
3. Today board and leave day-counting pick it up (note: leave working-day counting currently excludes weekly offs only — holiday exclusion is documented as deferred in `LeaveRequestServiceImpl`).

### Edge Cases
- Holiday on a weekly off: allowed; classification precedence (holiday wins) is server-side.
- Past-dated holiday: no recompute of already-locked attendance is triggered.

---

## STORY-006: Facilities connects a biometric device

**Type**: medium
**Topic**: attendance-and-leave
**Persona**: Ravi; a new fingerprint terminal arrives at the Pune plant.
**Goal**: Device registered, employees mapped, punches flowing.
**Preconditions**: Device supports ADMS/Hikvision/Matrix push or pull connector.
**Ideal path**: 4 — Biometric tab, register device, add connector, mint token, map employees.
**Alternate paths**: Device registration and connector creation are two dialogs on the same tab; no wizard joins them.

### Steps
1. Attendance -> "Biometric" tab -> "Register biometric device" (name, model, plant).
2. "Add connector" -> choose vendor -> configure host/credentials.
3. "Connector token" -> mint token, hand it to the device vendor.
4. "Map device employee" -> match device user ids to employees; unmapped events stay raw.
5. Events arrive via push/connector -> normalized -> deduped (hash) -> records appear in Today.

### Variations
- Reprocess a failed batch: "Reprocess" on the event row.
- Disable/revoke a device or connector token from the same tab.

### Edge Cases
- 30-day raw-payload purge job deletes `raw_payload` only; normalized events and dedup hashes survive.
- Machine belongs to another tenant: `MachineTenantContextHolder` binds it; foreign events are dropped.

---

## STORY-007: Employee applies for 3 days of casual leave

**Type**: medium
**Topic**: attendance-and-leave
**Persona**: Ankit; family trip Thursday–Saturday.
**Goal**: Request leave, see balance drop into pending.
**Preconditions**: Leave balance > 0; leave type requires approval.
**Ideal path**: 4 — Leave, My leave, Apply, choose dates, submit.
**Alternate paths**: Dashboard "Request leave" quick action opens the same dialog.

### Steps
1. Leave -> "My leave" -> "Apply" (apply dialog: type, from, to, reason).
2. Working days computed excluding weekly offs (holidays excluded only when the calendar is wired — a known deferred item).
3. Submit -> PENDING with reserved balance; ledger row RESERVE.
4. Status flips to APPROVED on decision; balance debited; attendance marked ON_LEAVE.

### Variations
- Half-day request: supported in the payroll LOP feed (HALF_DAY = 0.5) — verify the request UI offers half-day.
- Cross-leave-year request: segments are created per year; tenant setting "Allow cross-year leave requests" gates it.
- Zero working days in range (all weekly offs): rejected with "The selected range contains no working days".

### Edge Cases
- Overlapping existing request: rejected by the overlap guard.
- Self-approval: blocked; the requester is excluded from approvers.
- Balance insufficient: refused at creation with the available figure.

---

## STORY-008: Manager clears the leave approvals queue

**Type**: medium
**Topic**: attendance-and-leave
**Persona**: Vikram; 6 requests pending before a release freeze.
**Goal**: Decide each with context, fast.
**Preconditions**: `leave:approve` or team scope.
**Ideal path**: 3 — Leave > Approvals, review each, decide. Bulk actions exist for approve/reject.
**Alternate paths**: Dashboard "Pending leave requests" card and Approvals module inbox both surface the same queue — three entries to one decision.

### Steps
1. Leave -> "Approvals" tab -> list with employee, type, dates, days, balance after.
2. Open a request -> "Approve" or "Reject" with note (review dialog).
3. Bulk select -> bulk approve/reject.
4. Ledger: pending released to used; employee notified in-app.

### Edge Cases
- Request already cancelled by the employee while the manager was deciding: decision must be refused with a clear message.
- Team scope degrades to caller-only when the directory adapter is missing (documented) — the manager sees only their own request and may not realise it.

---

## STORY-009: Employee checks their leave calendar and balances

**Type**: short
**Topic**: attendance-and-leave
**Persona**: Ankit planning a vacation around a festival.
**Goal**: See team leave-out dates and his remaining balance.
**Preconditions**: None.
**Ideal path**: 2 — Leave > Calendar, then balances card.
**Alternate paths**: My Workspace shows balances too (duplicate information; calendar is leave-only).

### Steps
1. Leave -> "Calendar" -> month grid with holidays and team leaves; month arrows + "Today" jump.
2. My Workspace balances card shows entitled/used/pending per type.
3. Team calendar filter by department (if offered) to plan coverage.

### Edge Cases
- Pending requests appear on the calendar only after approval (verify) — managers may misread coverage.

---

## STORY-010: HR administers leave types and accrual

**Type**: medium
**Topic**: attendance-and-leave
**Persona**: Meera; new "Study leave" with 5 days, accrual monthly, carry-forward cap 2.
**Goal**: Type created, accrual job posts it, employees see balances.
**Preconditions**: `leave:manage_types`.
**Ideal path**: 4 — Types tab, create type, accrual runs nightly, balances appear.
**Alternate paths**: None; type creation is the only configuration surface (no policy-by-grade/location layer).

### Steps
1. Leave -> "Types" tab -> create type (name, code, annual quota, paid, requires approval, carry-forward + cap, accrual model, accrual amount, ceiling, colour).
2. Accrual job (daily-ops) posts monthly/anniversary accrual with ceiling and dedupe.
3. History tab shows ledger entries per employee (opening/accrual/reserve/debit/release).
4. Year-end: carry-forward applied up to cap.

### Edge Cases
- Type deleted while requests are PENDING: server must block or cascade visibly.
- Accrual ceiling reached: job skips silently — no employee-facing notice.
- Carry-forward expiry and encashment rules are not modelled (gap).
