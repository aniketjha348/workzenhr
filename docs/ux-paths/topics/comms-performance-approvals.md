# Topic: Communication, performance & approvals

Surface: `/app/announcements`, `/app/polls`, `/app/helpdesk`, `/app/performance`, `/app/approvals`.

## STORY-001: HR publishes a policy announcement

**Type**: short
**Topic**: comms-performance-approvals
**Persona**: Meera announcing the new expense policy.
**Goal**: Everyone in two departments sees it and acknowledges.
**Preconditions**: announcements:write.
**Ideal path**: 3 — Announcements, new announcement, publish.
**Alternate paths**: Dashboard quick action "New announcement" opens the same form.

### Steps
1. Announcements -> "New announcement" (title, body, audience, department, priority, pinned, expiry).
2. Publish -> appears in the list and on the ESS announcements card.
3. Employees acknowledge -> ack count grows; acknowledgement is idempotent.

### Edge Cases
- Audience limited to a department: employees outside it must not see the body (server-side visibility).
- Expiry passed: announcement hidden from lists.
- No scheduling (publish is immediate), no comments/reactions, no read-vs-ack distinction.

---

## STORY-002: Team votes in an anonymous poll

**Type**: short
**Topic**: comms-performance-approvals
**Persona**: Vikram running a team health poll.
**Goal**: Anonymous votes, one per employee, results after closing.
**Preconditions**: Poll created with options.
**Ideal path**: 4 — Polls, create poll, add options, vote, close.
**Alternate paths**: None.

### Steps
1. Polls -> "Create poll" (question, description, audience, department, anonymous, closes at).
2. "Add option" rows -> save.
3. Employee votes -> can "Change vote" until close.
4. HR closes the poll -> "Anonymous responses" aggregated; anonymous polls hide per-voter identity.

### Edge Cases
- Voting after close: refused.
- No minimum-cohort threshold: a 2-person anonymous poll exposes individuals (spec gap).
- No survey types (matrix, NPS) — single question + options only.

---

## STORY-003: Employee raises a helpdesk ticket

**Type**: medium
**Topic**: comms-performance-approvals
**Persona**: Ankit's laptop is dead; he files a facilities ticket.
**Goal**: Ticket tracked to resolution with a clear status.
**Preconditions**: helpdesk:request.
**Ideal path**: 4 — Helpdesk, new ticket, category, submit, get resolution.
**Alternate paths**: None (no announcements/email channel).

### Steps
1. Helpdesk -> "New ticket" (subject, body, category, priority).
2. Submit -> code generated (e.g. HD-…), status OPEN.
3. HR assigns an assignee -> status IN_PROGRESS.
4. Resolution entered -> RESOLVED -> closed after employee confirmation (or auto-close).

### Edge Cases
- No internal notes vs public reply separation (single body + resolution).
- No attachments, no SLA timers, no satisfaction feedback.
- No confidential/grievance category with restricted visibility — any helpdesk manager sees all tickets (spec gap, legal risk).

---

## STORY-004: Manager sets a quarterly goal for a report

**Type**: short
**Topic**: comms-performance-approvals
**Persona**: Vikram setting a revenue target for his report.
**Goal**: Goal with metric, target and due date; progress updatable.
**Preconditions**: performance:write.
**Ideal path**: 3 — Performance, create goal, save, update progress.
**Alternate paths**: None.

### Steps
1. Performance -> "Create goal" (title, description, metric, target value, unit, quarter, due date).
2. Assign to employee (or "Assign later").
3. Progress updated -> `currentValue` and derived % move; status changes with the quarter.

### Edge Cases
- No parent/alignment link: company → department → employee cascading is not modelled.
- No weights, dependencies, or competencies.

---

## STORY-005: Review cycle: self-review, manager review, acknowledgement

**Type**: long
**Topic**: comms-performance-approvals
**Persona**: Meera running the half-yearly cycle for 12 people.
**Goal**: Each review has ratings, narrative, manager comments and employee acknowledgement.
**Preconditions**: Cycle name and period chosen; reviewers assigned.
**Ideal path**: 6 — create review, employee self-submits, manager rates + comments, HR finalizes, employee acknowledges.
**Alternate paths**: "Create review" from the list or from the employee's row; "Assign later" defers the reviewer.

### Steps
1. Performance -> "Create review" (employee, cycle name, period, due date, reviewer).
2. Employee opens it -> writes self comment -> submits (status SUBMITTED).
3. Manager opens -> category ratings + overall + strengths/areas to improve -> submits.
4. HR finalizes -> status FINALIZED.
5. Employee acknowledges -> ACKNOWLEDGED.
6. Overview aggregates active cycles and ratings.

### Edge Cases
- No 360/peer input, no anonymity, no calibration session, no rating normalization.
- No appraisal template with configurable questions; the rating payload is fixed.
- No PIP or development plan objects.
- Overdue review: due date shows, but no reminders are sent.

---

## STORY-006: HR configures a leave approval chain

**Type**: medium
**Topic**: comms-performance-approvals
**Persona**: Meera; leave over 5 days must go to department head then HR.
**Goal**: A versioned, criteria-matched chain used by new requests.
**Preconditions**: approvals:manage; roles exist.
**Ideal path**: 4 — Approvals, active workflows, new workflow with levels, save.
**Alternate paths**: None; leave requests not matching a chain go to the single reviewer on the leave type.

### Steps
1. Approvals -> "Active workflows" -> add workflow (module, name, description).
2. "Add level" per tier: approver by role or by member ("Choose a role" / "Choose a member"), with optional label.
3. Set criteria (leave type, department, days, amount) and "Applies to".
4. Save -> new leave requests route through the chain; unresolvable approver skips the level.

### Variations
- Inactive workflow: excluded from new chains.
- "Configured chains" view lists what exists; "Delete this workflow?" confirms.

### Edge Cases
- Requester excluded from recipients; self-approval blocked.
- No parallel/any-all, no delegation, no fallback approver, no SLA/escalation, no workflow versioning (spec gaps).

---

## STORY-007: Manager works the approvals inbox

**Type**: short
**Topic**: comms-performance-approvals
**Persona**: Vikram with 4 pending items (leave, expense, letter).
**Goal**: Decide each with context.
**Preconditions**: Items routed to him.
**Ideal path**: 3 — Approvals, My approvals, decide.
**Alternate paths**: Each module's own approvals tab (Leave > Approvals, Expenses > All claims) shows the same items — a duplicate path per module.

### Steps
1. Approvals -> "My approvals" -> list with module, entity, requested by, waiting duration.
2. Open item -> see the payload (dates, amount, letter body).
3. Approve/Reject with note -> step recorded with actor and timestamp; requester notified in-app.

### Edge Cases
- Item already decided by another approver: 409 with a clear message.
- No escalation when an item sits beyond an SLA (no SLA concept).

---

## STORY-008: Employee tracks their own review

**Type**: short
**Topic**: comms-performance-approvals
**Persona**: Ankit checking whether his review is done.
**Goal**: See status and acknowledge when finalized.
**Preconditions**: A review exists for him.
**Ideal path**: 3 — Performance, my reviews, acknowledge.
**Alternate paths**: My Workspace does not surface reviews (ESS gap), so the module page is the only route.

### Steps
1. Performance -> list filtered to his reviews.
2. Status chip shows DRAFT/SUBMITTED/FINALIZED.
3. When finalized -> "Acknowledge review" -> acknowledged timestamp recorded.

### Edge Cases
- Employee without a review: empty state only.

---

## STORY-009: HR publishes a poll and reads raw responses

**Type**: short
**Topic**: comms-performance-approvals
**Persona**: Meera measuring return-to-office sentiment.
**Goal**: Create, close, read counts.
**Preconditions**: polls:manage.
**Ideal path**: 4 — create, options, close, results.
**Alternate paths**: None.

### Steps
1. Polls -> create with audience and closing time.
2. Employees vote/change vote.
3. Close poll -> status CLOSED; results show per-option counts ("Anonymous responses" when anonymous).

### Edge Cases
- Non-anonymous poll: voter identity visible to the creator (privacy consideration).
- No export of responses.
