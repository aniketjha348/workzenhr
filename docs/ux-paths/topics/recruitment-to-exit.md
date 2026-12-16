# Topic: Recruitment → Onboarding → Exit

Surface: `/app/recruitment` (tabs Openings / Pipeline / Interviews / Analytics), `/app/lifecycle` (tabs Onboarding / Probation / Exits / Templates).

## STORY-001: Recruiter posts a job opening

**Type**: short
**Topic**: recruitment-to-exit
**Persona**: Neha, RECRUITER, hiring two backend engineers.
**Goal**: Opening live with salary range and work mode.
**Preconditions**: `recruitment:read`/`recruitment:write`; department exists.
**Ideal path**: 3 — Recruitment, Openings, new opening, save.
**Alternate paths**: None.

### Steps
1. Recruitment -> "Openings" tab -> "Add" -> opening form (title, department, location, employment type, work mode, openings count, min/max salary, description).
2. Save -> opening listed with status OPEN and posted date.
3. Edit later -> "Edit opening"; close -> status CLOSED with closed date.

### Edge Cases
- Min salary > max salary: validation must refuse (verify inline).
- Editing an opening with candidates: no warning that pipeline data may become stale.

---

## STORY-002: Candidate applies via the public careers page

**Type**: short
**Topic**: recruitment-to-exit
**Persona**: Ankit applies from his phone.
**Goal**: Application lands in the tenant pipeline.
**Preconditions**: Opening published; careers page public.
**Ideal path**: 3 — careers page, pick job, apply.
**Alternate paths**: Recruiter adds the candidate manually ("Add candidate") — two entries into the same list.

### Steps
1. Open the tenant careers page -> openings listed.
2. Open the role -> description, range, work mode.
3. Apply (name, email, phone, source) -> candidate created as APPLIED.
4. Recruiter sees the new row in Pipeline.

### Edge Cases
- No résumé upload on the apply form (spec gap).
- Duplicate application by email: accepted as a new candidate (no dedupe).

---

## STORY-003: Recruiter moves a candidate through the pipeline

**Type**: medium
**Topic**: recruitment-to-exit
**Persona**: Neha screens 12 applicants for one role.
**Goal**: Stage each candidate with feedback and ratings.
**Preconditions**: Candidates exist.
**Ideal path**: 4 — Pipeline tab, open candidate, add feedback, advance stage.
**Alternate paths**: Interviews tab schedules the round; stage change also happens from the interview outcome.

### Steps
1. Recruitment -> "Pipeline" tab -> candidates grouped/filterable by stage (APPLIED → SCREENING → INTERVIEW → OFFER → HIRED / REJECTED).
2. Open candidate -> detail with summary, notes, rating.
3. "Add feedback" -> screening notes saved.
4. Advance stage -> candidate moves; the funnel counts update.

### Variations
- Reject with reason: stage REJECTED; candidate remains searchable.
- Hire: stage HIRED with hired date.

### Edge Cases
- Stage is a free string; there are no transition rules, so a candidate can jump APPLIED → HIRED with no interviews (spec gap: configurable pipeline).
- No scorecards: rating is a single number.

---

## STORY-004: Interview panel schedules a round

**Type**: medium
**Topic**: recruitment-to-exit
**Persona**: Neha scheduling a technical round with two interviewers.
**Goal**: Interview on the calendar with feedback collected afterwards.
**Preconditions**: Candidate in INTERVIEW stage.
**Ideal path**: 4 — Interviews tab, schedule (round, time, mode, interviewer), conduct, add feedback + outcome.
**Alternate paths**: Candidate detail also exposes interviews (verify).

### Steps
1. Recruitment -> "Interviews" tab -> schedule (candidate, round, date/time, mode, interviewer, location/link).
2. Interview happens (external calendar — no integration).
3. Open the interview -> "Add feedback" with rating and outcome.
4. Outcome moves the candidate's stage; analytics count time-in-stage (gap: not computed).

### Edge Cases
- Double-booking the same interviewer: no conflict detection.
- No reminders or candidate communication templates.

---

## STORY-005: Recruiter hires a candidate into the employee record

**Type**: medium
**Topic**: recruitment-to-exit
**Persona**: Neha; the offer is accepted verbally.
**Goal**: Candidate becomes an employee with a login, without retyping data.
**Preconditions**: Candidate stage HIRED; `CandidateHirePort` wired.
**Ideal path**: 3 — open candidate, "Also create employee record", confirm.
**Alternate paths**: Employees > Add employee manually (re-typing; the duplicate path).

### Steps
1. Pipeline -> open the hired candidate -> "Also create employee record".
2. Confirm mapping (name/email/phone carried; department/designation/manager chosen).
3. Employee created in the same transaction; candidate `hiredAt` set.
4. New employee appears in Employees and (with createLogin) gets a temporary login.

### Edge Cases
- Email already exists as an employee: create refused; the candidate must be linked manually.
- Seat limit reached: the hire is refused with `SEAT_LIMIT`.

---

## STORY-006: HR reviews the hiring funnel

**Type**: short
**Topic**: recruitment-to-exit
**Persona**: Priya, OWNER, checking hiring health.
**Goal**: Funnel, time-to-hire, hires this quarter.
**Preconditions**: Candidates in various stages.
**Ideal path**: 2 — Recruitment, Analytics tab.
**Alternate paths**: Dashboard recruitment report card shows a subset.

### Steps
1. Recruitment -> "Analytics" tab -> hiring funnel by stage, avg time-to-hire, hires this quarter, source split.
2. Compare months mentally (no saved views).

### Edge Cases
- Offers outstanding counts candidates with stage OFFER (no offer entity, so "offer accepted" is inferred from HIRED).

---

## STORY-007: HR runs onboarding for a new joiner

**Type**: medium
**Topic**: recruitment-to-exit
**Persona**: Meera; Kavya joins Monday.
**Goal**: Checklist of tasks with owners and due dates, tracked to completion.
**Preconditions**: Onboarding template exists (or tasks added manually).
**Ideal path**: 4 — Lifecycle > Onboarding, pick employee, tasks appear, complete them.
**Alternate paths**: Setup checklist component on the same page; templates tab for reusable checklists.

### Steps
1. Lifecycle -> "Onboarding" tab -> open the joiner's checklist.
2. Tasks grouped by category with assignee email and due date ("Add task" for ad-hoc items).
3. Complete tasks as evidence arrives; completion percentage updates.
4. "Dismiss setup checklist" when done.

### Variations
- Template applied: "Templates" tab holds reusable task templates by kind.
- Task overdue: due-date text turns negative (DueDateText component) — no reminder is sent.

### Edge Cases
- Mandatory tasks incomplete: onboarding can still be considered done — there is no completion gate (spec gap).
- No task dependencies, reminders, or escalation.

---

## STORY-008: Manager confirms probation

**Type**: short
**Topic**: recruitment-to-exit
**Persona**: Vikram; his report's 3-month probation ends Friday.
**Goal**: Confirm or extend with a recorded decision.
**Preconditions**: Employee in PROBATION status.
**Ideal path**: 3 — Lifecycle > Probation, open employee, confirm.
**Alternate paths**: Employee status action can also flip status; the probation flow records the decision properly.

### Steps
1. Lifecycle -> "Probation" tab -> list of employees in probation.
2. Open employee -> confirm with outcome and note.
3. Status becomes ACTIVE (confirmed date recorded); event logged on the timeline.

### Edge Cases
- Confirmation date passed: no reminder/alert list (gap).

---

## STORY-009: HR initiates an exit and previews the settlement

**Type**: long
**Topic**: recruitment-to-exit
**Persona**: Meera handling Ankit's resignation with a 30-day notice.
**Goal**: Exit record, clearance tasks, and a correct full-and-final preview before settlement.
**Preconditions**: Employee ACTIVE; exit types configured.
**Ideal path**: 5 — Lifecycle > Exits, initiate (type, reason, notice, LWD), tasks generated, preview settlement, settle.
**Alternate paths**: Employee detail status action can exit the employee; the exit flow owns the settlement math.

### Steps
1. Lifecycle -> "Exits" tab -> "Initiate exit" (employee, type, reason, notice date, last working date).
2. Exit tasks generated from the EXIT template (asset return, clearance) with assignees.
3. Open the exit -> "Preview settlement" dialog: earned till LWD (pro-rated), leave encashment, other credits, recoveries, statutory deductions, net payable.
4. Complete clearance tasks; asset returned via Assets.
5. "Settle" -> settlement recorded, status SETTLED; login disabled and sessions revoked.

### Variations
- "Cancel exit" while not settled -> employee reinstated, login re-enabled.
- Exit type changes the confidentiality of the record (target; today type is free text).

### Edge Cases
- Settlement preview after payroll ran: numbers are indicative only; no arrears engine.
- Notice pay, gratuity and LOP are not in the settlement DTO (spec gap).
- Rehire: no episode linking; the same person becomes a new employee row (spec gap).

---

## STORY-010: HR maintains exit/onboarding templates

**Type**: short
**Topic**: recruitment-to-exit
**Persona**: Ravi standardising checklists across departments.
**Goal**: Reusable task templates.
**Preconditions**: lifecycle:manage.
**Ideal path**: 3 — Lifecycle > Templates, add template, reuse.
**Alternate paths**: None.

### Steps
1. Lifecycle -> "Templates" tab -> list by kind (onboarding/exit).
2. "Add template" (title, description, category, offset days, active).
3. New exits/onboardings draw tasks from the template.

### Edge Cases
- Template edited after use: existing records are not pinned to a version (spec gap).
- Template deleted: historical tasks keep their copied titles.
