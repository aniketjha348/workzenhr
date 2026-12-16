# Topic: Workplace services (expenses, assets, documents, letters)

Surface: `/app/expenses`, `/app/assets`, `/app/documents`, `/app/letters`.

## STORY-001: Employee files a travel expense claim

**Type**: medium
**Topic**: workplace-services
**Persona**: Ankit; ₹4,200 of train tickets to claim.
**Goal**: Claim submitted with receipt, tracked to reimbursement.
**Preconditions**: Linked employee record.
**Ideal path**: 4 — Expenses, New claim, amount + category + date + receipt, submit.
**Alternate paths**: None; there is no mobile capture screen.

### Steps
1. Expenses -> "My claims" -> "New claim" (title, category, expense date, amount, description).
2. Attach receipt (receipt name stored; a file upload through Documents is the workaround today).
3. Submit -> status PENDING with the approver shown.
4. Manager approves -> finance marks reimbursed -> claim shows reimbursed date.

### Variations
- Rejection with note: claim returns with the reason; resubmit creates a new claim (no resubmit-on-same-claim path).
- "All claims" tab for approvers with category/status filters.

### Edge Cases
- Amount over an implicit limit: no policy limits exist, so nothing is enforced (spec gap).
- Duplicate claim: no duplicate receipt detection (spec gap).
- Currency: single currency; no multi-currency field.

---

## STORY-002: Manager approves a batch of claims

**Type**: short
**Topic**: workplace-services
**Persona**: Vikram with 5 pending claims.
**Goal**: Approve the legitimate ones in one pass.
**Preconditions**: `expenses:approve`.
**Ideal path**: 3 — Expenses, All claims, filter pending, approve.
**Alternate paths**: Approvals module inbox lists the same decisions (duplicate path).

### Steps
1. Expenses -> "All claims" -> filter status PENDING.
2. Open a claim -> see employee, category, amount, receipt name.
3. "Approve" (or reject with note) -> status decided with actor and timestamp.

### Edge Cases
- Claim already decided: the action is disabled server-side with a 409.
- Approver is the requester: self-approval blocked.

---

## STORY-003: IT allocates a laptop to a new joiner

**Type**: medium
**Topic**: workplace-services
**Persona**: Ravi provisioning Kavya's equipment.
**Goal**: Asset leaves AVAILABLE, becomes ASSIGNED to her, and can be returned later.
**Preconditions**: Asset created; employee exists.
**Ideal path**: 4 — Assets, add asset, allocate, choose employee, confirm.
**Alternate paths**: Employee detail shows "Currently held by" (read-only duplicate of the allocation).

### Steps
1. Assets -> "Add asset" (name, category, serial, make, model, purchase date, value).
2. Save -> asset AVAILABLE with the serial unique per tenant.
3. "Allocate" -> choose employee, date, condition -> asset ASSIGNED with assignment row.
4. Later: return with condition + note -> AVAILABLE again, `returnedAt` set.

### Variations
- "Allocations to date" history on the asset row.
- Retire an unassigned asset; delete blocked while assigned.

### Edge Cases
- Duplicate serial: 409 within the tenant.
- Return without an open assignment: guarded.
- Allocating to an EXITED employee: refused by the port.

---

## STORY-004: Employee uploads a policy acknowledgement

**Type**: short
**Topic**: workplace-services
**Persona**: Kavya uploading her ID proof.
**Goal**: File stored privately, visible to authorised roles only.
**Preconditions**: Documents module available (plan feature).
**Ideal path**: 3 — Documents, upload, choose category, save.
**Alternate paths**: Employee detail > Documents area > "Upload document" (contextual duplicate path to the same upload).

### Steps
1. Documents -> drag a file or browse -> upload with name/category/visibility.
2. Validation on type/size -> stored.
3. Row shows uploader, date, expiry; download streams bytes behind an access check and writes an access log.

### Edge Cases
- Storage not configured: explicit error, never a fake URL.
- Expiry passed: no reminder is generated (spec gap).
- Replacing a file: creates a second document; no version chain (spec gap).

---

## STORY-005: Employee requests an experience letter

**Type**: medium
**Topic**: workplace-services
**Persona**: Ankit needs an experience letter for a visa application.
**Goal**: Letter generated from a template, approved, issued with a serial.
**Preconditions**: Letter template of the right kind exists and is active.
**Ideal path**: 4 — Letters, request, pick template, submit; HR approves and issues.
**Alternate paths**: HR can create the request on the employee's behalf from the same page.

### Steps
1. Letters -> "All requests" -> new request (choose a letter template, note).
2. Template's `{{placeholders}}` resolve into an immutable letter body snapshot.
3. HR reviews -> Approve/Reject with note.
4. Issue -> serial number assigned, issued date set, download available.

### Edge Cases
- Template inactive: not offered for new requests.
- Unknown placeholder: left untouched (documented TS parity).
- Request while the template requires approval: cannot skip the approval step.

---

## STORY-006: HR maintains letter templates

**Type**: short
**Topic**: workplace-services
**Persona**: Meera creating a new internship offer letter template.
**Goal**: Reusable template with merge fields and a signatory.
**Preconditions**: letters:manage.
**Ideal path**: 3 — Letters, add template, save.
**Alternate paths**: None.

### Steps
1. Letters -> "Add template" (name, kind, body with `{{placeholders}}`, authorised signatory, requires approval, active).
2. Body must be 10–8000 chars with at least one placeholder.
3. Save -> available in new requests; "Active for requests" toggle controls availability.

### Edge Cases
- Deleting a template with pending requests: requests keep their snapshot.
- No preview render before saving (the first preview is the issued letter).

---

## STORY-007: Auditor reviews who downloaded a document

**Type**: short
**Topic**: workplace-services
**Persona**: Priya checking access to a confidential policy.
**Goal**: See downloads with user and IP.
**Preconditions**: Documents uploaded and downloaded at least once.
**Ideal path**: 3 — Documents, open document, access logs.
**Alternate paths**: Tenant audit log records the action too (duplicate information, different depth).

### Steps
1. Documents -> open a document -> "Document actions" -> access logs.
2. Rows show user, action (view/download), IP, timestamp.
3. Cross-check with Settings > Audit log for the same event.

### Edge Cases
- Logs are tenant-scoped; a foreign-tenant document id returns 404.

---

## STORY-008: Finance marks a reimbursed claim and exports nothing

**Type**: short
**Topic**: workplace-services
**Persona**: Sana closing the month's claims.
**Goal**: Claims marked reimbursed; a list for payroll.
**Preconditions**: Approved claims awaiting reimbursement.
**Ideal path**: 3 — All claims, filter approved, mark reimbursed.
**Alternate paths**: None; there is no payroll inclusion flag, so payroll entry is manual (spec gap).

### Steps
1. Expenses -> "All claims" -> status APPROVED.
2. Select rows -> "Mark reimbursed" with date.
3. Claims show reimbursed date; no export/payroll handoff exists.

### Edge Cases
- Marking reimbursed twice: idempotent or refused (verify the action guard).
