# Payroll Engine — calculation lifecycle, components, statutory rule packs

Status legend used in this document:

- **DONE (contracts)** — Java entity / repository / service interface / controller exists and compiles. This does **not** mean behavior works: per `docs/reports/INTEGRATION_REPORT.md` there are no service implementations yet (controllers have no impl beans; compile/test are green).
- **PARTIAL** — contract or partial model exists, but behavior, enum/state machine, gate, or calculator is missing.
- **TARGET** — designed here from master prompt `C:\Users\anike\Downloads\HRMS_Master_Project_Prompt_Enhanced.md` §3.8 (and §15 for tests). Not present in current code.
- **NOT PORTED** — exists in TS source (`D:\hrms\src\modules\payroll\calculators`, 31 files) and is inventoried in `docs/modules/payroll.md`, but no Java equivalent exists.

Evidence base inspected for this doc: `docs/reports/INTEGRATION_REPORT.md`, `docs/TASKS.md`, `docs/modules/payroll.md` (full), payroll Java under `backend/src/main/java/com/workzenhr/payroll/{domain,application,api,infrastructure}` (13 entities, 11 service interfaces, 52 endpoints, 94 files per integration report). A glob for `*Impl.java` under the backend found **no service implementations** at time of writing.

> **Statutory guardrail (prompt §3.8H — applies to this whole document):** no statutory rate, slab, wage ceiling, exemption amount, or due date is stated as fact anywhere below. Where a value belongs in calculation code paths, it is written as a placeholder such as `<rule-pack PF rate>`. Every rule pack needs jurisdiction, effective dates, source reference, approver, and test cases, and a qualified payroll/legal professional must verify and sign off before production payroll is enabled. Displaying "configuration requires professional verification" is the correct state until then — never advertise compliance without evidence.

---

## 1. Current state (honest summary)

| Area | Status | Evidence |
|---|---|---|
| Entities, repositories, DTO records, controllers (52 endpoints) | DONE (contracts) | `docs/modules/payroll.md` endpoint/service tables; `payroll/api`, `payroll/application`, `payroll/domain`, `payroll/infrastructure` |
| Service implementations | **Not done** | `docs/reports/INTEGRATION_REPORT.md` §"Har module me kya hai"; no `*Impl.java` found |
| Calculators (31 TS files) | **NOT PORTED** | `docs/modules/payroll.md` "Calculators inventory"; `PayrollRunService.java` Javadoc: "The compute itself … is NOT ported yet" |
| Run lifecycle endpoints (submit/approve/cancel/recalculate/mark-paid/record-payment/export) | PARTIAL — interface-only | `payroll/application/PayrollRunService.java` |
| Maker–checker / permission gates (`payroll:read_all`, `payroll:process`, `payroll:approve`, feature flag, maintenance) | PARTIAL — TS gates noted in controller TODOs, not enforced in Java | `docs/modules/payroll.md` Cross-module TODOs |
| Actor/tenant context | PARTIAL — controllers read `X-Tenant-Id`/`X-Actor-*` header placeholders (spoofable bridge) | `docs/modules/payroll.md`; needs auth foundation (`docs/TASKS.md` Phase 1) |
| File downloads (bank advice export, tax-certificate download) | PARTIAL — `ApiResponse<String>` stubs | `docs/modules/payroll.md` endpoint rows for export/download |
| Statutory rule packs (verified data) | TARGET / blocked on professional verification | TASKS Phase 5: "requires rule-pack design + tests; do not enable production payroll before review" |
| Payroll journal entries | TARGET — no entity/interface found in payroll inventory | Prompt §3.8G; see §9 below |
| FBP (flexible benefit plan) basket/selection | TARGET — no entity/interface in current payroll contracts | Prompt §3.8D; see §7 |

Money types in current contracts: `BigDecimal(14,2)` for amounts, loan `interestRate` `Decimal(5,2)`, dates `LocalDate`, timestamps `LocalDateTime` (`docs/modules/payroll.md` Models section). Never use floating point for money in the port (prompt §12).

## 2. Calculation lifecycle

### 2.1 What exists today (TS behavior carried into Java contracts)

TS run statuses are stringly-typed: `DRAFT → PENDING_APPROVAL → APPROVED → PAID`, plus a separate `computeStatus` of `READY | PENDING | FAILED` that gates submit/approve/cancel/mark-paid/export (`assertComputeReady`) (`docs/modules/payroll.md` Risks). The Java `PayrollRun` entity mirrors this shape with plain `String status` and `String computeStatus`, plus `lastComputeError`, `computedAt`, `workingDays`, `processedBy/processedAt`, `approvedBy/approvedAt`, `paidAt`, and totals (`totalGross`, `totalDeductions`, `totalTds`, `totalNet`, `employerCost`, `employeeCount`) — see `backend/src/main/java/com/workzenhr/payroll/domain/PayrollRun.java`.

`PayrollRunService` (interface only) exposes: `listRuns`, `createPayrollRun` (engine entry), `getPayrollRunDetail`, `submitPayrollRun`, `approvePayrollRun`, `cancelPayrollRun`, `recalculatePayrollRun` (engine entry), `markPayrollRunPaid`, `recordBankPayment`, `generateBankAdvice`, `exportPayrollRun`, `listRunPayslipsForExport`. Javadoc explicitly requires implementations to call the future engine port and "never recompute inline here".

Uniqueness: `(tenantId, periodMonth, periodYear)` on `payroll_runs` — one regular run per tenant-period in the current model. Off-cycle/bonus/F&F run types (prompt §3.8F) need a run-type dimension: **TARGET** schema decision, not present today.

### 2.2 Target lifecycle (prompt §3.8F) and reconciliation

Target flow: `draft → inputs_validated → calculated → review_pending → approved → finalized → payment_pending → partially_paid / paid → closed`, plus exceptions `rejected`, `withheld`, `reopened_by_authorized_exception`, `cancelled_before_finalization`.

Reconciliation to current contracts (impl-wave work, not yet done):

| Target state | Current nearest equivalent | Gap / decision needed |
|---|---|---|
| `draft` | `DRAFT`; created by `createPayrollRun` | Draft edits allowed; inputs not yet frozen |
| `inputs_validated` | — (no distinct state; validation is part of TS compute) | **TARGET**: explicit validation report state/step before calculation (see §2.3). Decide whether this is a persisted status or a compute-phase marker alongside `computeStatus` |
| `calculated` | `computeStatus = READY` with payslips written | Async compute (`computeStatus = PENDING`, threshold policy calculator #25) has no Java worker yet |
| `review_pending` | `PENDING_APPROVAL` (reached via `submitPayrollRun`) | Rename or map; keep one canonical vocabulary in impl wave |
| `approved` | `APPROVED` via `approvePayrollRun` | Maker–checker rule not enforced yet (§6) |
| `finalized` | — (TS has no separate finalized state in the inventoried statuses) | **TARGET**: freeze/versioning point (§5). Payslips publishable only from finalized payroll (prompt §3.8F) |
| `payment_pending` | Payslip-level `payment_status` (see §9) | No run-level payment-pending state today |
| `partially_paid` / `paid` | `PAID` via `markPayrollRunPaid`; per-payslip payment recording via `recordBankPayment` | Partial-payment semantics at run level are **TARGET** |
| `closed` | — | **TARGET**: terminal state after payment reconciliation |
| `rejected` | — | **TARGET**: return from review with reason; must not destroy draft calculations/audit |
| `withheld` | — | **TARGET**: hold/release/skip per employee or run, with reason + approval |
| `reopened_by_authorized_exception` | — | **TARGET**: formal reopen + reapproval with immutable audit; never silent edit of finalized/paid payroll |
| `cancelled_before_finalization` | `cancelPayrollRun` endpoint exists | Guard must refuse cancellation after finalization |

Enum-ification of these `String` statuses belongs to the impl wave with an explicit transition table (`docs/modules/payroll.md` Risks). Until then, do not treat the strings as a safe state machine.

### 2.3 Validation before and during calculation (TARGET report, PARTIAL today)

Per prompt §3.8F, the validation report must flag: missing bank/tax data, unresolved attendance, unapproved leave, duplicate employees, inactive employees, out-of-range amounts, negative net pay, statutory configuration gaps, and unusual month-over-month variance. Current contract supports one piece directly: `PayrollRunCreateRequest(month, year, allowNegativeNet)` — recalculation/creation refuses negative net unless `allowNegativeNet` is set (`docs/modules/payroll.md` Risks). The rest of the validation report is **TARGET** impl work; assemble it from employees/attendance/leave ports (ports, not entity relations — payroll references employees by `employeeId` String only).

### 2.4 Recalculation semantics (from TS, must be preserved)

`recalculatePayrollRun` atomically replaces payslips + loan recoveries and refuses negative net unless allowed; `record-payment` uses status-guarded updates so PAID payslips are terminal under concurrent recording (`docs/modules/payroll.md` Risks). Java impl needs `@Transactional` boundaries + optimistic/status-guarded updates matching these semantics, plus the async-queue threshold decision (calculator #25, P2 with run impl).

## 3. Component model

### 3.1 What exists today

`SalaryComponent` (`payroll_salary_components`, partial-unique on `key` where not deleted — migration-only) fields, from `backend/.../payroll/domain/SalaryComponent.java`:

- `key`, `name`
- `category` (free `String` — values are TS-defined, not a Java enum)
- Tax/wage-base flags: `isTaxable`, `inPfWage`, `inEsiWage`, `inBonusWage`
- `defaultKind`, `sortOrder`, soft-delete `deletedAt`

`TemplateComponent` (`payroll_template_components`, unique `(tenantId, templateId, componentId)`): `kind`, `value` (`BigDecimal`), `sortOrder`. `SalaryTemplate` groups components; `SalaryStructure` assigns a structure to an employee with unique `(tenantId, employeeId, effectiveFrom)` — this is the effective-dated compensation record.

Legacy payslip shape: `Payslip` persists fixed buckets — `basic`, `hra`, `allowances`, `variablePay`, `gross`, deductions (`pfEmployee`, `esiEmployee`, `tds`, `professionalTax`, `lwf`, `otherDeductions`, `totalDeductions`), `net`, employer/statutory wage bases (`employerPf`, `employerEsi`, `lwfEmployer`, `pfWages`, `epsWages`, `esiWages`, `edli`, `gratuityProvision`, `statutoryBonus`), `ruleVersion`, and payment fields. The salary-component breakdown (`PayrollComponentLine[]`) is **transient in TS too** — computed at run time, not persisted (`docs/modules/payroll.md`). Do not invent a persisted component-line column without an impl-wave decision.

Component categories/kinds in TS (to be pinned during port, not guessed here): earnings bases come in a legacy 4-bucket mode and a salary-component mode (calculator #8); component formulas evaluate as FIXED / % of basic / % of gross (calculator #24, "salary-components.ts").

### 3.2 Target component definition (prompt §3.8A) — configuration, not code

Each component must define, as versioned configuration:

- **Classification:** earning, deduction, employer contribution, benefit/perquisite, reimbursement, loan recovery, or informational/statutory.
- **Formula/type:** fixed, percentage (with named base), variable, one-time, scheduled.
- **Frequency and effective dates**; eligibility (worker type, payroll group, entity).
- **Taxable treatment** and **wage-base inclusion per statute** (current flags cover PF/ESI/bonus wages only; PT/LWF/TDS wage-base treatment is **TARGET** extension).
- **Proration behavior** and **arrears behavior**.
- **Rounding scale and mode per component** — configuration, with the porting caveat in §3.3.
- **Display label** and **general-ledger mapping** (TARGET; journal in §9).

Present in current entity: classification only as free-text `category` + taxable/wage flags + `defaultKind`. Missing (**TARGET** schema work): formula type/parameters, frequency, proration/arrears flags, per-component rounding, GL mapping, effective-date range on the component itself (versioning currently lives on `PayrollRule.version` + `SalaryStructure.effectiveFrom`).

Supported shapes per prompt §3.8A (CTC / gross / net / employer cost views; basic, HRA-type allowances, DA-type allowances, special allowance, conveyance, bonuses, commission, overtime, shift allowance, incentives, employer benefits, tenant-defined components) are naming examples for the component catalogue — amounts and formulas are tenant/rule-pack data, never hardcoded.

Component changes after assignment must be versioned and must not retroactively rewrite existing payroll unless an explicitly approved retroactive adjustment is initiated (prompt §3.8A).

### 3.3 Rounding — per-calculator, not global

Load-bearing porting risk (`docs/modules/payroll.md` Risks): TS mixes whole-rupee `Math.round` (engine-shared `round`) with paise-level `round2` (loan, salary-components) and JS `number` arithmetic, while DB columns are `Decimal(14,2)`. The port must reproduce TS rounding **per calculator** — including loan last-installment drift absorption (calculator #23) and PT February/annual-cap true-up behavior (shape only; values come from rule packs) — and decide `BigDecimal` `RoundingMode` equivalence explicitly. A single global rounding rule will silently break payslip totals against the TS oracle tests.

## 4. Inputs: attendance, leave, LOP, arrears, revisions

### 4.1 Attendance/leave inputs (PARTIAL — ports needed)

Run computation needs `workingDays` / `paidDays` / `LOP` per employee, gathered in TS from attendance/leave + joining/exit dates. Java impl must take these as inputs/ports — they are not stored on payroll entities beyond the payslip snapshot (`docs/modules/payroll.md` Cross-module TODOs). `Payslip` carries the snapshot: `workingDays`, `paidDays`, `lopDays` (Integers). `PayrollRun.workingDays` is the run-level calendar basis (`workingDaysForMonth` calendar helper, calculator #11).

Cross-module notes:

- Employee display/bank/statutory fields (name, code, bank account, IFSC, UAN, DOB, `pfExempt`, `epsEligible`, joining/exit dates) are referenced **by `employeeId` only** and read from the employees module at compute/export time. Bank advice additionally needs the `employees:read_salary` gate (TS export route).
- Attendance corrections on approve check payroll-run existence for the period (`PAYROLL_LOCKED` 409 in TS) — the payroll side of that lock is part of this port (see `docs/modules/attendance.md`).
- Approved leave marks attendance `ON_LEAVE` (never clobbering PRESENT/LATE/HALF_DAY) — leave→attendance→payroll chain owner decision pending (`docs/modules/leave.md`).

### 4.2 LOP divisor (TARGET configuration)

Prompt §3.8B: LOP and reversal must be calculated from approved attendance/leave inputs with a **configured divisor** — calendar days, working days, fixed divisor, or tenant-defined method — plus pay-period boundaries, joiner/leaver proration, and policy version, with a visible calculation breakdown.

Current state: the TS engine prorates by `paidDays` (`computePayslip`, calculator #10) and `Payslip` stores the resulting day counts, but no divisor-method field exists on current payroll entities. The divisor method therefore belongs in the typed `PayrollRule.config` shape (or a payroll-policy config) decided in the calculator-port wave. **Do not hardcode a divisor in Java code.** LOP must distinguish paid leave, unpaid leave, and attendance LOP without double deduction (prompt §3.6) — the leave→payroll feed does not exist yet in either TS services inventory beyond dialog copy (`docs/modules/leave.md` item 9) and is **TARGET**.

### 4.3 Salary revisions and arrears (TARGET workflow, PARTIAL data)

- `SalaryStructure.effectiveFrom` gives effective-dated entitlement as the base fact. Backdated revisions prompt §3.8B arrears: compare previously finalized payroll to the corrected entitlement and produce a **delta** with source changes, affected periods, tax/statutory impact, and approvals. **Never overwrite closed payroll** — arrears are a new adjustment (or an authorized reopen per §2.2), recorded immutably.
- Employee salary revisions also surface in employees module as `SALARY_REVISION` events (salary-gated detail) — see `docs/modules/employees.md`.
- One-time earnings/deductions, scheduled earnings, variable pay, bonus, commission, leave encashment, notice pay, reimbursements, loans/advances, and manual adjustments are input categories (prompt §3.8B). Current contracts cover loans (§5 of loans below) and payslip buckets; a generic versioned payroll-input import (template mapping, validation, duplicate detection, preview, row-level errors, idempotency keys) is **TARGET** — no input-batch entity exists in the current 13 entities.

## 5. Loans and advances

Current contracts (DONE as contracts): `EmployeeLoan` (`payroll_loans`: `kind`, `principal`, `interestRate`, `emiAmount`, `tenureMonths`, `startDate`, `outstandingPrincipal`, `status`, `reason`, `createdByEmail`, `approvedByEmail`, `approvedAt`, `closedAt`) and `LoanInstallment` (`payroll_loan_installments`, unique `(loanId, periodYear, periodMonth)`). `LoanService` interface: list/get/create/approve/cancel (`DELETE` in TS = cancel)/settle. 6 endpoints under `/loans`.

Calculator #23 (`loan.ts`, P1): EMI + amortisation schedule with paise rounding and last-row drift absorption, recovery allocation during run computation, and locking run statuses. Repayment deductions must be visible in payroll preview, require authorization for overrides, and reconcile the repayment ledger with each finalized payroll (prompt §3.8E). Manual repayments, pauses, early closure, partial repayment, opening balances for migration, and exit recovery are **TARGET** behaviors beyond the current create/approve/cancel/settle surface; salary advances as a distinct type from loans are also TARGET if tenant policy needs different accounting/tax treatment (prompt §3.8E). Interest/perquisite treatment, when applicable, comes from rule packs — `<rule-pack loan interest/perquisite treatment>` — never code constants.

## 6. Maker–checker, freeze, and versioning

### 6.1 Maker–checker (PARTIAL)

Target (prompt §3.8F): the payroll preparer cannot approve their own run where segregation of duties is enabled; the approval matrix may require HR, finance, controller, or owner. Current support: `PayrollRun.processedBy/processedAt` vs `approvedBy/approvedAt`, and TS route permissions `payroll:process` / `payroll:approve`. Enforcement (self-approval refusal, matrix routing, feature/maintenance gates) is **not implemented** in Java controllers — gates are TODO comments (`docs/modules/payroll.md`). Self-scoping for payslips (own payslip vs `payroll:read_all`) is likewise security-layer work.

### 6.2 Freeze and versioning (PARTIAL data, TARGET freeze semantics)

Present today:

- `PayrollRule`: unique `(tenantId, version)`, `version`, `name`, `config` (JSON `TEXT`), `effectiveFrom`, `isActive`. The typed shape (`PayrollRuleConfig`: pf, esi, professionalTax slabs + Feb/annual-cap behavior, tds standard deduction / NEW/OLD regimes / cess / 87A rebate + marginal relief / surcharge bands / senior exemptions / `chapterVIACaps`, gratuity, wages50, lwf, statutoryBonus) is documented in `docs/modules/payroll.md` as the TS shape — **values are rule-pack data, not stated here**.
- `Payslip.ruleVersion` records which rule version produced the payslip.
- `SalaryStructure.effectiveFrom` versions employee compensation.

Target freeze (prompt §3.8F): when a run is finalized, freeze all relevant input versions — ruleset versions, component versions, attendance/leave snapshots, calculation engine version, approvals, and a calculation hash. None of the snapshot/hash fields exist on current entities; adding them is impl-wave schema work. **No silent editing of finalized/paid payroll**: corrections use reversal, adjustment, arrears, resettlement, or a formally reopened and reapproved run with immutable audit history.

Audit: TS writes tenant audit on run lifecycle/export/payment; there is **no audit port yet** in Java (`docs/modules/payroll.md`). Every lifecycle transition in §2.2 must emit an audit event in the impl wave.

## 7. FBP, declarations, and proofs

### 7.1 Declarations and proofs (PARTIAL — contracts exist, calculators not ported)

`EmployeeTaxProfile` (`payroll_tax_profiles`, unique `(tenantId, employeeId, financialYear)`): `regime`, `rentPaidAnnual`, `metroCity`, `priorEmployerIncome`, `priorEmployerTds`, `otherIncome`, `housePropertyLoss`, `declarations` (JSON `TEXT`, e.g. section-keyed amounts — amounts are employee-supplied data, not asserted here), `declarationStatus`, `submittedAt/By`, `reviewedBy/At`, `reviewNote`. `InvestmentProof` is a separate entity; proof `documentId` needs the documents module.

`TaxProfileService` interface: `getTaxProfiles`, `upsertTaxProfileForActor`, `submitDeclaration`, `reviewDeclaration`, `listInvestmentProofsForActor`, `createInvestmentProofForActor`, `reviewInvestmentProofForActor`, `deleteInvestmentProofForActor` (soft delete). Endpoints also include CSV `format=` on tax-profiles GET — currently collapsed to JSON in Java (**TODO** in `docs/modules/payroll.md`).

Concepts to implement (prompt §3.8D + calculator #21 `tax-declarations.ts`, P1):

- **Declarations ≠ proofs ≠ payroll deductions.** Store employee declarations separately from verified proofs and from actual deductions; track which source each calculation used.
- Effective declarations: a **VERIFIED** proof overrides the declared amount per section; lock rules apply after verification/deadline (exact lock semantics ported from TS, values from rule packs).
- Regime choice follows the rules applicable to the financial year and payroll state; never permit an invalid post-lock change. Regime comparison uses the applicable versioned ruleset only.
- Proof review: approve/reject with approved amount, reason, resubmission; deadline reminders and tax recalculation are TARGET workflow pieces (notifications/worker have no Java port yet).

### 7.2 FBP (TARGET — absent from current contracts)

Prompt §3.8D requires a tenant-defined FBP basket: eligible components, employee allocation choices, annual/monthly limits, choice windows, prorating, lock dates, change rules, evidence, approval, and payroll impact preview. **No FBP entity, service, or endpoint exists** in the inventoried payroll contracts (13 entities listed in §1/`docs/modules/payroll.md`). This is a design gap to close in the impl wave, not a porting task. Do not treat reimbursements (prompt §3.8C, expenses module contracts) as FBP.

## 8. India statutory framework — versioned rule packs (design)

### 8.1 Rule-pack record (TARGET design, PARTIAL data carrier)

Current carrier: `PayrollRule.config` JSON `TEXT` + `version` + `effectiveFrom` + `isActive`. Shredding it into typed records needs a JSON-mapping decision (Jackson ships with spring-web; whitelist revisit required — `docs/modules/payroll.md` Risks). Every rule pack must carry, per prompt §3.8H:

| Field | Meaning |
|---|---|
| Jurisdiction | Country/state scope (e.g. state-specific PT/LWF applicability is data, selected by employee work state/location from the employees/statutory profile) |
| Authority / source reference | The professional source the pack was taken from |
| Effective-from / effective-to | Inclusive validity window; selection is by payroll period / financial year |
| Version | Monotonic per tenant (current unique `(tenantId, version)`), plus pack identity |
| Status | `draft → reviewed → approved → retired` (values are workflow labels, not law) |
| Approver | Named qualified payroll/legal approver + approval timestamp |
| `lastReviewed` marker | TS presets carry this (`PT_PRESETS_LAST_REVIEWED`); a stale marker must surface as "requires professional verification" |
| Test cases | Golden cases bound to the pack version (see §11) |

Workflow: draft → impact preview (which employees/periods change) → test suite → professional review/approval → deployment/versioning → audit trail. Retroactive rule corrections are supported as new pack versions with controlled recalculation; prior payroll snapshots are never destroyed (prompt §3.8H.3–4).

### 8.2 Statutory areas as rule-pack consumers (no values asserted)

| Area | Rule-pack content (all values = `<rule-pack …>` placeholders) | Current TS calculator(s) | Phase |
|---|---|---|---|
| PF/EPF | employee/employer rates `<rule-pack PF employee rate>`, `<rule-pack PF employer rate>`, wage-base definition, caps, eligibility/exemption flags, voluntary contribution handling | #2 (EDLI rate in shared types), #7, #8 (PF wage base), #10 (PF cap in core) | P0 |
| ESI | eligibility threshold `<rule-pack ESI wage threshold>`, contribution rates `<rule-pack ESI employee rate>` / `<rule-pack ESI employer rate>`, wage base | #8 (ESI wage base), #10 (ESI eligibility) | P0 |
| Professional Tax | state-wise slabs `<rule-pack PT slab set for jurisdiction>`, periodicity, February/annual-cap true-up shape | #4 (state presets, CA-reviewed data), #9 (PT slab lookup) | P0 data |
| LWF | state applicability/frequency/contribution `<rule-pack LWF per jurisdiction>` — **TS presets are intentionally empty with `NEEDS-CA-VERIFICATION`**; Java must keep it empty/unverified until a professional supplies data | #5 (empty by design), #10 | P0 (stays empty) |
| Income tax / TDS on salary | regime slabs `<rule-pack TDS slabs per regime>`, standard deduction `<rule-pack standard deduction>`, cess `<rule-pack cess>`, rebate/marginal-relief `<rule-pack 87A parameters>`, surcharge bands `<rule-pack surcharge bands>`, age-band exemptions `<rule-pack senior bands>`, Chapter VI-A caps `<rule-pack chapter VI-A caps per section>`, HRA exemption parameters, prior-employer income/TDS, annualized projection + monthly withholding + year-end true-up | #9, #13–22 | P0–P1 |
| Statutory bonus / gratuity | eligibility and formula rules `<rule-pack statutory bonus parameters>`, `<rule-pack gratuity parameters>` — provision fields exist on `Payslip` (`gratuityProvision`, `statutoryBonus`) | #7, #8 (bonus wage base), #10 | P0 |
| Contractor/vendor TDS | classifications and rule packs `<rule-pack vendor TDS classification>` — no dedicated entity/interface in current inventory | — | TARGET |
| Filings & forms | challan/return formats and form names are **versioned data**; TS encodes FY-aware certificate naming (calculator #29) and Annexure-I/II assembly (#30, #31) — treat every form name/schema/due date as professional-verification-required data | #26–31 | P2 |

Employee-level applicability inputs (PF/ESI/PT applicability flags with reason + effective dates, tax regime choice, work state) are employee/payroll-profile data read by id from employees/settings (`StatutoryProfileDTO`: legal name/PAN/TAN/address, PF/ESI/PT codes — settings-owned in TS, **no payroll entity**; TDS-return/export impls must read it cross-module later).

Exports flagged uncertain in source: ECR delimiter is flagged UNCERTAIN in TS (`#~#` vs `||`); bank-advice format is generic CSV, not bank-specific (`docs/modules/payroll.md` Risks). Resolve with professional/bank confirmation during P2, not by guessing.

## 9. Payments, bank advice, and journal (target)

Current contracts:

- `Payslip.paymentStatus`, `paymentDate`, `paymentReference`, `paymentFailureReason`.
- `PayrollRunService.markPayrollRunPaid`, `recordBankPayment` (`RecordPaymentRequest`/`RecordPaymentResponse`, `PaymentFailureRequest`), `generateBankAdvice(tenantId, actorEmail, runId, dryRun)` returning `BankAdviceSummaryResponse`, `exportPayrollRun(...)` returning `String` (**TODO file download**).
- Calculator #26 (`bank-advice.ts`, P2): NEFT bank-advice CSV builder + skipped-row reporting. Calculator #25 (`payroll-queue-policy.ts`, P2): async compute threshold policy (TS default is an operational threshold — an operations policy value in config, not a statutory value).

Target (prompt §3.8G):

- Payment modes: bank transfer, payment-provider/direct deposit, cheque, cash, manual recording where tenant policy permits. Payment-provider abstraction — Razorpay/Indian banking integrations behind interfaces, configurable; **never couple calculation to one provider**. No provider adapter exists in current contracts (billing has a Razorpay adapter interface per TASKS Phase 2, also TODO).
- Bank advice/payment files: configurable bank formats, encryption where supported, approval, checksum, reconciliation. Record payment date, reference, bank status, failure reason, retry, partial payment, reversal, employee notification. Bank-account data access is salary-gated (`employees:read_salary`).
- **Payroll journal**: debit/credit mappings by entity, department, location, cost centre, project, and salary component, with export/integration to accounting systems. **No journal entity, service, or mapping in current contracts — TARGET.** Component GL mapping is part of the §3.2 target component definition.
- Payslips generate only from finalized payroll, are securely published/downloaded, and notify employees (prompt §3.8F). Payslip self-vs-all scoping exists as TS gate; Java enforcement pending.

Tax documents/challans (contracts exist): `TaxCertificate` + `TaxCertificateService` (list/import/**TODO multipart PDF upload**/mine/authenticate/publish/withdraw/download-**TODO file download**), `TdsChallan` (partial-unique challan serial — migration-only), `TdsReturnService` (no `TdsReturn` entity in TS either; Annexure-I reconciliation computed on the fly from payslips + challans; CSV format currently collapsed to JSON — **TODO**).

## 10. Calculator porting plan (P0 → P2)

Source of truth: `docs/modules/payroll.md` inventory of 31 TS files in `D:\hrms\src\modules\payroll\calculators`. Port file-by-file with TS unit tests (`tests/unit/*roll*, *tds*, *loan*, *form16*` in source repo) as the oracle. Nothing may be re-derived from memory. Each phase needs CA/statutory sign-off on preset **data**, not just code.

### P0 — engine skeleton (files 1–12)

`financial-year.ts` (FY labels/helpers) → `payroll-engine-shared.ts` (types, rounding helpers) → preset **data** files `statutory-presets-fy.ts`, `statutory-presets-pt.ts`, `statutory-presets-lwf.ts` (intentionally empty, `NEEDS-CA-VERIFICATION`) + barrel `statutory-presets.ts` → `payroll-engine-config.ts` (default rule config + normalize/back-fill) → `payroll-engine-earnings.ts` (legacy 4-bucket + salary-component earnings bases; PF/ESI/bonus wage bases) → `payroll-engine-tax.ts` (progressive tax, surcharge, rebate, PT lookup — parameters from rule packs) → `payroll-engine-core.ts` (`computePayslip`: proration by paidDays, PF cap, ESI eligibility, gratuity/bonus/LWF shapes) → `payroll-engine-summary.ts` (run totals, working-days calendar) → barrel `payroll-engine.ts`.

Exit criteria for P0: `createPayrollRun`/`recalculatePayrollRun` impls compute legacy-structure payslips matching TS oracle tests; rule-pack placeholders wired so no rate is hardcoded in Java; LWF remains unverified/empty.

### P1 — tax correctness (files 13–24)

`chapter-vi-a-caps.ts` (caps data/types) → age bands `chapter-vi-a-age.ts` → section calculators `chapter-vi-a-sections-80c.ts` (incl. employer NPS shaping), `-80d.ts`, `-80tt.ts`, `-80g.ts` (80E, home-loan interest, donations — section labels only; caps are rule-pack data) → orchestrator `chapter-vi-a-deductions.ts` (regime prohibition: NEW regime ⇒ only the employer-NPS deduction shape allowed, per TS; caps merge; audit lines) → barrel `chapter-vi-a.ts` → `tax-declarations.ts` (verified-proof override, lock rules) → `payroll-engine-tds.ts` (annualized TDS estimate + YTD true-up, HRA exemption) → `loan.ts` (EMI/amortisation/recovery allocation) → `salary-components.ts` (component formula evaluation FIXED / % of basic / % of gross; wage-base sums; default 4-bucket registry).

### P2 — exports, certificates, queue (files 25–31)

`payroll-queue-policy.ts` (async threshold, with run impl) → `bank-advice.ts` (CSV + skipped rows) → `statutory-export.ts` (ECR 2.0 — delimiter UNCERTAIN in source, ESIC MC, PT statement builders) → `form16.ts` (Part B annual computation) → `tax-certificate.ts` (FY-aware naming) → `tds-annexure.ts` (Annexure-I rows, challan reconciliation, CSV) → `annexure-two.ts` (Annexure-II Q4 assembly; no final liability — CA config).

Entry points stay behind `PayrollRunService.createPayrollRun` / `recalculatePayrollRun` (interface Javadoc forbids inline recompute in the service).

## 11. Payroll test matrix (prompt §15 tailored)

All rows are **TODO** until the calculator/impl wave lands them. "Oracle" = TS unit tests in source repo unless stated. No test may assert a statutory value that is not bound to an approved rule-pack version.

| ID | Area | Case | Oracle / source | Phase |
|---|---|---|---|---|
| PAY-01 | Component formulas | FIXED, % of basic, % of gross; wage-base sums (PF/ESI/bonus flags) | `salary-components.ts`, `payroll-engine-earnings.ts` | P0–P1 |
| PAY-02 | Proration | Joiner/leaver mid-period; paidDays-based proration; zero-employee period | `payroll-engine-core.ts` | P0 |
| PAY-03 | LOP | Divisor methods (calendar / working / fixed / tenant-defined) produce distinct, documented results; reversal of LOP | Prompt §3.8B design tests (new) | P0 design |
| PAY-04 | Rounding | Whole-rupee vs paise rounding reproduced per calculator incl. .005 boundaries; loan last-row drift absorption | TS oracle tests; `docs/modules/payroll.md` Risks | P0–P1 |
| PAY-05 | Negative/zero net | Negative net refused unless `allowNegativeNet`; zero-net payslip renders and pays correctly | `PayrollRunCreateRequest`, TS oracle | P0 |
| PAY-06 | Salary revision / arrears | Backdated revision produces delta vs finalized period; finalized payslip unchanged; approval required | New design tests (prompt §3.8B) | P1 |
| PAY-07 | Rule version selection | Payslip computed under rule version effective for its period; retroactive pack version does not rewrite snapshots | `PayrollRule.version`, `Payslip.ruleVersion` | P0 |
| PAY-08 | PF/ESI | Eligibility/exemption flags, wage-base inclusion per component, caps from `<rule-pack …>` | TS oracle + approved pack golden cases | P0 |
| PAY-09 | PT | State slab lookup by jurisdiction; February/annual-cap true-up shape | `statutory-presets-pt.ts` (CA-reviewed data) | P0 |
| PAY-10 | LWF | Unverified/empty pack ⇒ no LWF computed and UI/API surfaces verification-required state (never a guessed value) | `statutory-presets-lwf.ts` empty-by-design | P0 |
| PAY-11 | TDS projection | Annualized estimate + YTD true-up across months; prior-employer income/TDS inputs | `payroll-engine-tds.ts`, TS `*tds*` tests | P1 |
| PAY-12 | TDS regimes | NEW vs OLD prohibition rules (only permitted deduction shapes under NEW); regime lock after deadline/finalization | `chapter-vi-a-deductions.ts` | P1 |
| PAY-13 | Rebate/surcharge/cess | Parameters bound from approved pack version; marginal-relief boundary cases from TS oracle | `payroll-engine-tax.ts`, TS tests | P0–P1 |
| PAY-14 | Chapter VI-A | Per-section caps from `<rule-pack chapter VI-A caps>`; VERIFIED proof overrides declaration; audit lines emitted | Calculators #13–21, TS tests | P1 |
| PAY-15 | HRA exemption shape | Exemption computation inputs (rent, metro flag) flow from `EmployeeTaxProfile` fields | `payroll-engine-tds.ts`, `form16.ts` | P1–P2 |
| PAY-16 | Loans | EMI schedule, paise rounding, recovery allocation in run, settle/early-close, outstanding reconciliation with finalized runs | `loan.ts`, TS `*loan*` tests | P1 |
| PAY-17 | Run lifecycle | draft → validated → calculated → review → approve → finalize → paid → closed; invalid transitions refused; duplicate period run refused (unique constraint) | Integration test (new); prompt §15 E2E #8 | P0–P1 impl |
| PAY-18 | Maker–checker | Preparer cannot approve own run when SoD enabled; `payroll:approve` required; self-payslip scoping | New security tests (prompt §15) | Impl wave |
| PAY-19 | Freeze | Finalized run inputs/rule/component versions + hash immutable; correction only via arrears/reversal/reopen | New integration tests | Impl wave |
| PAY-20 | Async compute | Large run queued (threshold policy), `computeStatus` PENDING→READY/FAILED gates submit/approve/export | `payroll-queue-policy.ts` | P2 |
| PAY-21 | Payments | Bank advice CSV incl. skipped-row reporting; record-payment idempotency; failed-payment reason/retry; partial payment | `bank-advice.ts`, TS tests | P2 |
| PAY-22 | Statutory exports | ECR/ESIC/PT builders match confirmed formats (delimiter resolved professionally, not guessed) | `statutory-export.ts` | P2 |
| PAY-23 | Tax documents | Form 16 Part B annual computation; certificate naming by FY; Annexure-I reconciliation vs challans; Annexure-II assembly | `form16.ts`, `tax-certificate.ts`, `tds-annexure.ts`, `annexure-two.ts`; TS `*form16*` tests | P2 |
| PAY-24 | F&F settlement | Exit settlement run: payable/LOP days, encashment shape, loan recovery, notice-pay shapes — amounts from approved packs; double-pay guard vs payslip for LWD month | Lifecycle `PAY-N04` guard (`docs/modules/lifecycle.md`) | P1–P2 |
| PAY-25 | Off-cycle/bonus runs | Run-type separation; duplicate employee-period refused unless explicitly authorized | New design tests (prompt §3.8F) | TARGET design |
| PAY-26 | Cross-tenant | Tenant A cannot read/compute/export tenant B payroll at API, DB (RLS), export, and job layers | Prompt §15 security tests | Foundation wave |
| PAY-27 | Idempotency/concurrency | Concurrent recalculate + record-payment leave PAID payslips terminal; status-guarded updates hold | TS semantics (`docs/modules/payroll.md` Risks) | P0 impl |

Quality gates per phase (prompt §15): format/lint, typecheck/compile, unit tests, relevant integration/E2E/security tests, production build, migration validation. Do not weaken a failing oracle test to pass — fix the port or document a genuine blocker.

## 12. Open decisions blocking the impl wave

1. **JSON config shredding:** typed records for `PayrollRule.config` and `EmployeeTaxProfile.declarations` (currently opaque `TEXT`) — Jackson decision + import whitelist revisit.
2. **Run state vocabulary:** reconcile TS `DRAFT→PENDING_APPROVAL→APPROVED→PAID` + `computeStatus` with target §2.2 states; add run-type (regular/off-cycle/bonus/F&F) and freeze snapshot/hash fields.
3. **Divisor & component-config schema:** where LOP divisor method, per-component formula/proration/rounding/GL live (§3.2, §4.2).
4. **ID strategy:** Prisma cuid Strings vs JPA `GenerationType.UUID` — decide before data migration (all modules).
5. **Table naming:** Prisma PascalCase (no `@@map`) vs Java snake_case `@Table` — migration/rename decision (all modules).
6. **Soft-delete partial uniques** (salary-component `key`, challan serial): migration DDL, not expressible via `@UniqueConstraint`.
7. **File-download convention:** export/tax-certificate download currently `ApiResponse<String>` stubs; multipart import for tax certificates is TODO.
8. **Workers/queues:** BullMQ queued compute has no Java equivalent yet; threshold policy port is P2.
9. **Professional verification:** no production payroll until rule packs are approved per §8 — LWF stays empty until supplied by a professional.
