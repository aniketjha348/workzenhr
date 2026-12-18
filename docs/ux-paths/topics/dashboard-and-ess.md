# Topic: Dashboard & self-service

Surface: `/app/dashboard` (`DashboardPage`), `/app/ess` (`EssPage`), notification bell + page.

## STORY-001: HR head starts the day on the dashboard

**Type**: short
**Topic**: dashboard-and-ess
**Persona**: Meera, HR_ADMIN, opens the app at 9:02 with coffee.
**Goal**: Answer "who needs me today?" without opening five modules.
**Preconditions**: Seeded tenant; at least one pending leave request.
**Ideal path**: 2 — land on dashboard, click the pending request. Everything needed is in one scroll.
**Alternate paths**: The same pending requests are reachable from Leave > Approvals and Approvals > My approvals — three surfaces for one queue.

### Steps
1. Land on `/app/dashboard` -> greeting "Hello, {name}", date, then quick-action tiles (Add employee, Run payroll, Request leave, Add candidate, New announcement, permission-gated).
2. Read the KPI strip -> headcount/present/absent/on-leave style tiles with a momentum sparkline.
3. Scroll to "Pending leave requests" -> list with approve affordance (only if `leave:approve`).
4. Continue to "Who's out", "Upcoming celebrations", "Upcoming holidays", attendance trend and headcount charts, activity feed.

### Variations
- EMPLOYEE has no `employees:read` -> default route becomes My Workspace, dashboard is unreachable from the sidebar.
- Manager without payroll permission: "Run payroll" tile is absent (permission-gated).

### Edge Cases
- Zero employees: the setup checklist plus the empty-workspace card (add employee / import CSV / set up organization) replaces the zero-KPI grid, so a new tenant gets a next step instead of a wall of zeros.
- A section's query fails: cards render their own empty state; nothing indicates partial failure.

---

## STORY-002: Employee checks leave balance and applies from My Workspace

**Type**: medium
**Topic**: dashboard-and-ess
**Persona**: Ankit, EMPLOYEE, wants 2 days off next Thursday/Friday.
**Goal**: Confirm he has the balance, then apply, without visiting Leave in the sidebar.
**Preconditions**: Linked employee record with leave balances.
**Ideal path**: 4 — My Workspace, see balance, apply, submit. Today ESS shows balances but the apply action lives in Leave.
**Alternate paths**: Leave > My requests > "Apply" is the richer path; ESS is a read-only summary, so the two surfaces are not interchangeable.

### Steps
1. Open My Workspace -> profile header, attendance summary, leave balances, requests, holidays, payslips, announcements.
2. Read the balance card -> remaining days per leave type.
3. Leave is read-only here; navigate to Leave -> apply dialog (type, start, end, reason).
4. Submit -> request appears as PENDING with reserved balance.

### Edge Cases
- No employee profile linked: page shows "No employee profile linked" and an empty payload code `NO_EMPLOYEE_PROFILE`.
- Balance is stale after approval: both surfaces refetch on mount, so the numbers converge only after reload.

---

## STORY-003: Employee downloads last month's payslip

**Type**: short
**Topic**: dashboard-and-ess
**Persona**: Ankit needs the payslip for a home-loan application.
**Goal**: Download a PDF-equivalent payslip in under a minute.
**Preconditions**: A PAID payroll run that includes him.
**Ideal path**: 3 — My Workspace, payslips, download.
**Alternate paths**: Payroll > Payslips (admin view) also lists them, but the ESS card is the employee's canonical surface.

### Steps
1. My Workspace -> payslips card lists periods with net pay.
2. Click a period -> payslip detail fetches the actor-scoped payslip.
3. Download/print -> browser print or file download depending on the card action.

### Edge Cases
- Run still DRAFT: payslips are not published to ESS; the card shows the previous month without explanation.
- Two runs for a period (reversed + resubmitted): only the current run's payslip is listed.

---

## STORY-004: Manager checks who is out before scheduling a release

**Type**: short
**Topic**: dashboard-and-ess
**Persona**: Vikram, TEAM_LEAD, planning a Friday deploy.
**Goal**: See who is on leave in the next 7 days.
**Preconditions**: Team members have approved leave.
**Ideal path**: 2 — dashboard, read "Who's out".
**Alternate paths**: Leave > Calendar (month grid) shows the same data with a different shape; team scope depends on `scope=team`.

### Steps
1. Dashboard -> "Who's out" card lists name, leave type, dates.
2. Confirm coverage -> close the tab; no drill-down into the employee's other absences.

### Edge Cases
- Leave request pending (not approved): not shown, so a manager can mistake pending for absent-free.
- Team scope falls back to caller-only when the employee directory port is unavailable (documented degradation).

---

## STORY-005: Employee gets a live notification while working

**Type**: short
**Topic**: dashboard-and-ess
**Persona**: Ankit is on the Attendance page when HR approves his leave.
**Goal**: Know immediately without refreshing.
**Preconditions**: SSE stream connected; a notification produced for him.
**Ideal path**: 1 — bell badge updates. Clicking shows the notification.
**Alternate paths**: Notifications page lists the same items; the bell dropdown is the shortcut.

### Steps
1. Bell badge increments via the SSE stream -> visual cue.
2. Click the bell -> dropdown list of recent notifications with read state.
3. Click one -> navigates to the linked record (link field) or the Notifications page.

### Edge Cases
- Stream drops: no reconnect indicator; the badge silently stops updating until reload.
- Notification preference disabled for that kind: the row is not produced at all, so nothing appears.

---

## STORY-006: Employee turns off a noisy notification kind

**Type**: short
**Topic**: dashboard-and-ess
**Persona**: Ankit is tired of announcement notifications.
**Goal**: Keep in-app notifications for leave only.
**Preconditions**: Preferences JSON exists for the user.
**Ideal path**: 3 — Notifications, preferences, toggle.
**Alternate paths**: None; preferences are only on the Notifications page.

### Steps
1. Open Notifications -> list with mark-as-read and "Mark all read".
2. Open preferences -> toggles per notification kind.
3. Save -> JSON persisted; new rows respect it on the next delivery.

### Edge Cases
- Quiet hours and delivery logs are not offered (no such fields), so "no notifications at night" cannot be expressed.
- Toggle while offline: the save fails with a toast and the switch reverts.
