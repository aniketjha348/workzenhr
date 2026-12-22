# Topic: Payroll

Surface: `/app/payroll` (`PayrollPage`, tabs Runs / Structures / Rules / Tax profiles / TDS / TDS certificates / Loans / All payslips / My payslips).

## STORY-001: Payroll admin runs the monthly payroll

**Type**: long
**Topic**: payroll
**Persona**: Sana, PAYROLL_ADMIN, running the December run for 40 employees on the 1st.
**Goal**: A correct, approved, paid run with payslips published.
**Preconditions**: Salary structures assigned; tax profiles submitted; attendance LOP feed available; rules published.
**Ideal path**: 7 — new run (period, working days, LOP overrides) → preview validation → submit → approve → mark paid → lock → publish payslips. Today the validation preview and payslip publish are implicit.
**Alternate paths**: Recalculate draft re-opens computation; the same run can be cancelled while DRAFT.

### Steps
1. Payroll -> "Runs" -> "New payroll run" -> pick period month/year, working days, LOP inputs per employee (manual map replaces the attendance feed).
2. Run created in DRAFT with computation applied -> review the summary (gross, deductions, TDS, net, employer cost).
3. "Recalculate draft run" after fixing an input -> figures refresh; the run stays DRAFT.
4. "Submit" -> status moves to SUBMITTED/approval pending.
5. "Approve run" -> approved (maker-checker is a permission gate, not a different-person check in code).
6. "Mark paid" with payment date/reference -> payslips visible to employees.
7. "Lock run" -> frozen; "Reverse run" with reason -> reversal for corrections.

### Variations
- Bank payment split: record payment reports paid/failed/skipped per employee; failed rows can be retried.
- Export before paying: CSV, bank advice, ECR, ESI, PT files from the run detail.

### Edge Cases
- Duplicate period: server refuses with "A payroll run already exists for this period."
- Attendance feed failure: fail-closed by default (loud 400) unless the deployment opts out, in which case it fails open silently.
- Negative net pay: allowed only when the run explicitly allows it.
- Reverse after lock: LOCKED runs offer reverse, never a silent edit.

---

## STORY-002: HR assigns a salary structure to a new joiner

**Type**: medium
**Topic**: payroll
**Persona**: Meera, HR_ADMIN; Kavya joins with a CTC of ₹9,00,000.
**Goal**: Her payslips compute from the right structure next run.
**Preconditions**: A template with components exists.
**Ideal path**: 3 — Structures tab, assign template/structure with effective date, done.
**Alternate paths**: Salary revision on the employee record also writes structure-effective data; the two surfaces are not unified.

### Steps
1. Payroll -> "Structures" tab -> list of employee structures.
2. Assign template (basic/HRA/other/variable) or enter values directly, with effective-from date.
3. Save -> next run computes from this structure; divisor working days override optional.

### Edge Cases
- Structure effective after the period start: the run falls back to the tenant default/legacy mode (documented).
- Template line referencing a deleted component: fails loudly with the offending key.

---

## STORY-003: Payroll admin publishes a new statutory rule version

**Type**: medium
**Topic**: payroll
**Persona**: Sana; the FY rule pack changes (PT slab, LWF rate).
**Goal**: New runs use the new pack; past runs keep the old one.
**Preconditions**: Rules tab access.
**Ideal path**: 3 — Rules tab, publish version, toggle active.
**Alternate paths**: None; presets are data, tenant-published packs overlay them field-by-field.

### Steps
1. Payroll -> "Rules" tab -> "Publish a new rule version" with the config JSON.
2. Set the new version active -> future runs use it.
3. "Version history" shows prior packs; a payslip stores the `ruleVersion` it was computed with.

### Edge Cases
- No pack published: presets apply as-is (never a refusal).
- Editing a live version: versions are immutable by design; publish a new one instead.

---

## STORY-004: Employee submits tax declarations and proofs

**Type**: medium
**Topic**: payroll
**Persona**: Ankit, EMPLOYEE; he declares 80C investments and uploads rent receipts.
**Goal**: His TDS reflects the declaration after HR review.
**Preconditions**: Tax declaration lock date not passed; FY configured.
**Ideal path**: 5 — Tax profiles tab (self), submit declaration, upload proofs, HR reviews, TDS recomputes.
**Alternate paths**: ESS "Tax declarations" card and "Investment proofs" card are the employee's entries; the payroll module is the reviewer's.

### Steps
1. My Workspace (or Payroll > Tax profiles) -> open tax profile -> enter regime, rent, prior-employer income/TDS, other income, HP loss, declarations.
2. Submit declaration -> status SUBMITTED.
3. Upload investment proofs per section (80C, 80D, HRA) -> PENDING review.
4. HR opens the proof, approves with the verified amount or rejects with a reason.
5. Next recalculation annualises actuals + projections; the payslip TDS changes.

### Variations
- Senior/special-rate income flags exist on the profile.
- Regime change after the lock date: refused (tenant setting `taxDeclarationLockDayMonth`).

### Edge Cases
- Proof rejected: declaration amount stays the source until resubmitted.
- Prior-employer TDS entered: TDS annualisation includes it.

---

## STORY-005: HR records a TDS challan and files the return

**Type**: medium
**Topic**: payroll
**Persona**: Sana; quarterly TDS must be deposited and reconciled.
**Goal**: Challan recorded against the quarter; return view reconciled.
**Preconditions**: Runs paid for the quarter.
**Ideal path**: 4 — TDS tab, add challan, enter BSR/deposit, view return, reconcile.
**Alternate paths**: None.

### Steps
1. Payroll -> "TDS" tab -> "Record TDS challan" (FY, quarter, section, serial, BSR, deposit date, amounts).
2. Save -> challan listed; duplicate serial refused within the tenant.
3. Open the TDS return view -> per-employee TDS vs challan reconciliation.
4. Mark reconciled / note shortfall.

### Edge Cases
- Challan for another tenant's serial: tenant-scoped uniqueness only.
- Interest/fee amounts: captured on the challan.

---

## STORY-006: Employee downloads Form 16

**Type**: short
**Topic**: payroll
**Persona**: Ankit filing his ITR.
**Goal**: His authenticated Form 16 PDF.
**Preconditions**: HR imported/published the certificate from TRACES.
**Ideal path**: 3 — My Workspace tax certificates card, open, download.
**Alternate paths**: Payroll > "TDS certificates" tab (admin view of the same documents).

### Steps
1. My Workspace -> tax certificates card -> list by FY.
2. Open -> Part A/Part B details with authentication method and control number.
3. Download -> the stored artifact streams with access checks.

### Edge Cases
- Certificate not yet published: empty state; no fake PDF.
- Superseded certificate: the list keeps the chain (`supersedesId`).

---

## STORY-007: HR sets up a loan and watches it recover

**Type**: medium
**Topic**: payroll
**Persona**: Meera; an employee takes a ₹1,00,000 advance over 12 months.
**Goal**: Schedule created, deductions visible, closure correct.
**Preconditions**: Employee active; approval permission.
**Ideal path**: 4 — Loans tab, create, approve, watch installments recover per run.
**Alternate paths**: None.

### Steps
1. Payroll -> "Loans" tab -> create (kind, principal, interest, EMI, tenure, start date).
2. Approve -> 12 installments generated (principal/interest split).
3. Each payroll run recovers the due installment inside the payslip budget; insufficient installments stay PENDING.
4. Settle early -> outstanding closed; exit recovery via the exit settlement port.

### Edge Cases
- Loan approved mid-year: schedule starts from the configured date.
- Recalculate run: the run's own recoveries revert first, preventing double deduction.

---

## STORY-008: Finance exports the bank advice

**Type**: short
**Topic**: payroll
**Persona**: Sana handing the bank file to the finance team.
**Goal**: One file with totals matching the run.
**Preconditions**: Run PAID or payment recorded.
**Ideal path**: 3 — run detail, exports, download.
**Alternate paths**: CSV export for the register; both live on the same run detail.

### Steps
1. Payroll -> Runs -> open the run -> exports section.
2. Choose format: CSV / bank advice / ECR / ESI / PT.
3. Download -> file with per-employee rows and run totals.

### Edge Cases
- Export before approval: allowed today; there is no export audit row (spec gap).
- Failed payments: the advice excludes failed rows; the CSV includes status.

---

## STORY-009: Employee views their own payslip

**Type**: short
**Topic**: payroll
**Persona**: Ankit checking his December net.
**Goal**: Understand earnings vs deductions.
**Preconditions**: Run PAID; payslip published.
**Ideal path**: 3 — My payslips tab, open period, read breakdown.
**Alternate paths**: My Workspace payslips card lists the same periods.

### Steps
1. Payroll -> "My payslips" -> list of periods with net pay.
2. Open -> earnings (basic/HRA/allowances/variable), deductions (PF/ESI/TDS/PT/LWF/loan), employer contributions, LOP days.
3. Compare with last month mentally — no in-app variance flag exists.

### Edge Cases
- Run reversed: the payslip shows the reversal reason.
- Employee without a structure: excluded from the run; no payslip row.

---

## STORY-010: Payroll admin fixes a wrong LOP day count

**Type**: short
**Topic**: payroll
**Persona**: Sana; attendance marked one employee absent but he was on approved leave.
**Goal**: Correct LOP before approving.
**Preconditions**: Run in DRAFT.
**Ideal path**: 3 — open run, LOP inputs, recalculate.
**Alternate paths**: Fix the attendance record instead (correction) — two routes to the same number.

### Steps
1. Runs -> open DRAFT run -> LOP inputs panel.
2. Override the employee's LOP days (replaces the attendance feed for that employee).
3. "Recalculate draft run" -> net pay updates; the override map is stored on the run.

### Edge Cases
- Override after approval: refused (run no longer DRAFT).
- Both an attendance correction and a manual override: the manual map wins for that employee.
