# Topic: Employees & organization

Surface: `/app/employees`, `/app/employees/:id`, `/app/organization` (Departments, Designations, Teams, Locations, Org chart).

## STORY-001: HR adds a new joiner with a login

**Type**: medium
**Topic**: employees-and-organization
**Persona**: Meera, HR_ADMIN, adding Kavya (designer, joining Monday) while the offer is still warm.
**Goal**: One employee record that payroll and attendance can use, with a working login.
**Preconditions**: Department "Design", designation "Designer", location "Pune HQ" exist.
**Ideal path**: 4 — open the form, fill identity + employment, pick manager, submit. Payroll fields would default from a pay group, which does not exist.
**Alternate paths**: CSV import for bulk; ATS "Also create employee record" from a hired candidate. All three create via different services.

### Steps
1. Employees -> click "Add employee" -> form dialog opens.
2. Fill Personal (first/last name, email, phone, DOB, gender) -> required-field validation.
3. Fill Employment (department, designation, manager, location, employment type, joining date, probation) -> dependent selects by department.
4. Salary + Login sections -> monthly salary, PAN/bank/PF/ESI identifiers, "create login" toggle.
5. Submit -> row appears at the top of the list; a duplicate employee code is prevented server-side.

### Variations
- `createLogin=true`: a tenant user is minted in the same transaction; seat limit can refuse the whole create with `SEAT_LIMIT`.
- Employment type left as the default: stored as free text, so no benefit eligibility is derived.

### Edge Cases
- Manager selected from another department: allowed (no rule), which can create a cross-team reporting line.
- Circular manager attempt: blocked with "This manager would create a circular reporting line."

---

## STORY-002: HR gives a raise via salary revision

**Type**: medium
**Topic**: employees-and-organization
**Persona**: Meera approves a 12 % raise for Ankit effective next month.
**Goal**: Record the new salary with a reason, without rewriting past payroll.
**Preconditions**: Employee has a salary; user has `employees:write` + salary permission.
**Ideal path**: 3 — open employee, New salary revision, submit. Revision history should then be visible in one click.
**Alternate paths**: Payroll > Salary structures also carries effective-dated amounts; the two are not linked in the UI.

### Steps
1. Employees -> open employee -> Salary card.
2. Click "New salary revision" -> dialog with amount, effective date, reason.
3. Submit -> "Revision history" list gains a row; the current salary card shows the newest amount.
4. Next payroll run picks the structure in effect for the period.

### Edge Cases
- Revision backdated into a PAID month: accepted and recorded, but no arrears run is produced (no arrears engine), so the money is never paid.
- Two revisions with the same effective date: both stored; the UI shows both without a conflict marker.

---

## STORY-003: HR imports 40 employees from a spreadsheet

**Type**: medium
**Topic**: employees-and-organization
**Persona**: Ravi, HR ops, migrating the previous HRMS export before go-live.
**Goal**: Load 40 rows, fixing only the broken ones.
**Preconditions**: CSV exported from the old system; expected headers known.
**Ideal path**: 4 — upload, review row errors, fix, re-upload. There is no in-place row editor or preview diff.
**Alternate paths**: One-by-one "Add employee" for the small remainder.

### Steps
1. Employees -> open the import dialog ("Import employees from CSV") -> "Template" download and "Expected headers" list.
2. Choose file -> uploaded, parsed, rows processed.
3. Read the result -> imported count plus row-level errors (row number + message).
4. Fix the source file and re-upload -> only the fixed rows succeed; already-imported rows are not skipped automatically (no idempotency key), so duplicates are the user's problem.

### Edge Cases
- Duplicate employee codes: row rejected with a message; the rest still import.
- Rollback after a bad batch: not offered; the user must delete rows manually.

---

## STORY-004: Manager resets a locked-out reportee's password

**Type**: short
**Topic**: employees-and-organization
**Persona**: Vikram, TEAM_LEAD, on the phone with Ankit who is locked out before payroll cut-off.
**Goal**: Restore access in under a minute.
**Preconditions**: `employees:write`-equivalent permission (TEAM_LEAD does not hold it, so this escalates to HR).
**Ideal path**: 3 — employee, row menu, reset password.
**Alternate paths**: Member roles screen cannot reset passwords; only the employee record can.

### Steps
1. Employees -> search by name -> open the row menu.
2. Click "Reset password" -> confirmation dialog.
3. Confirm -> a temporary password is produced and shown once; the user signs in and is forced to change it.

### Edge Cases
- TEAM_LEAD cannot see the action (permission), so the story ends with a hand-off to HR — the UI gives no "ask your HR admin" hint.
- The reset does not clear TOTP, so a locked-out user with MFA still cannot get in.

---

## STORY-005: HR attaches a signed offer to the employee file

**Type**: short
**Topic**: employees-and-organization
**Persona**: Meera files Kavya's signed offer and ID proof.
**Goal**: Two documents on the employee record, visible only to authorised roles.
**Preconditions**: Employee exists; storage driver configured.
**Ideal path**: 3 — employee, Documents area, upload.
**Alternate paths**: Documents module can upload with an employee association; the employee detail upload is the contextual path.

### Steps
1. Employee detail -> Documents area -> "Upload document".
2. Choose category + file -> uploaded with size/mime validation.
3. Confirm -> listed with uploader and date; download streams bytes behind an access check (logged).

### Edge Cases
- Storage not configured: explicit `STORAGE_NOT_CONFIGURED` error rather than a fake URL.
- Replacing a document: no versioning — the new file is a second row, and the old one stays unless deleted.

---

## STORY-006: HR sets up departments, designations, teams and locations

**Type**: medium
**Topic**: employees-and-organization
**Persona**: Ravi builds the org skeleton before importing employees.
**Goal**: A structure that reports and approvals can use.
**Preconditions**: Fresh tenant.
**Ideal path**: 5 — create one department, one designation, one location, one team, then see the chart. That is the minimum to import employees with valid references.
**Alternate paths**: The chart tab is read-only; there is no create from the chart.

### Steps
1. Organization -> "Departments" tab -> create department with head employee and location.
2. "Designations" tab -> create title + level, optionally bound to a department.
3. "Teams" tab -> create team with a lead inside a department.
4. "Locations" tab -> create office location, mark HQ.
5. "Org chart" tab -> tree of employees by manager; drag/zoom interactions only.

### Variations
- No employees yet: each tab shows an empty state that explains the purpose (e.g. "Departments structure your org chart, reports and approvals").

### Edge Cases
- Deleting a department that employees reference: delete dialog warns; the server blocks or nulls the reference (behaviour differs per entity).
- No legal entity, grade or cost centre exists, so "organization structure" here is flat: department → team only, no sub-departments.

---

## STORY-007: HR opens the org chart to explain a reporting line

**Type**: short
**Topic**: employees-and-organization
**Persona**: Priya, OWNER, in a leadership meeting.
**Goal**: Show the engineering tree on screen.
**Preconditions**: Managers set on employees.
**Ideal path**: 2 — Organization, Org chart tab.
**Alternate paths**: Employees list grouped by manager is the closest alternative; no export of the chart.

### Steps
1. Organization -> "Org chart" -> nodes render by managerId.
2. Pan/zoom -> read the tree; sibling order is not meaningful.
3. Click a node -> no detail navigation is wired from the chart.

### Edge Cases
- Employee with a manager outside the tenant (data bug): node renders detached.
- Empty managers: everyone appears as a root.

---

## STORY-008: HR retires a designation

**Type**: short
**Topic**: employees-and-organization
**Persona**: Ravi cleans up a duplicate "Sr. Designer" designation.
**Goal**: Remove it without breaking employees.
**Preconditions**: One employee still holds it.
**Ideal path**: 3 — Organization, Designations, delete, confirm.
**Alternate paths**: None.

### Steps
1. Designations tab -> row menu -> Delete.
2. Confirm ("Delete entity" dialog) -> soft delete.
3. Employee list still shows the old designation text for that employee -> reference is not cleaned up in the UI.

### Edge Cases
- Deleting a designation in use: allowed; reports that join designations show a blank for affected rows.

---

## STORY-009: New employee lands in a workspace with no profile

**Type**: short
**Topic**: employees-and-organization
**Persona**: Kavya, just given a login before her employee record was finished.
**Goal**: See her own details.
**Preconditions**: TenantUser exists with `employeeId = null`.
**Ideal path**: 2 — sign in, read profile. Today the ESS page refuses with "No employee profile linked".
**Alternate paths**: None; only HR can fix the linkage.

### Steps
1. Sign in -> default route `/app/ess`.
2. My Workspace shows "No employee profile linked" and no attendance/leave/payslip data.
3. Contact HR -> HR must edit the employee record to attach the login.

### Edge Cases
- Employee exists but the login is attached to a deleted record: same empty state with no hint which record is wrong.
