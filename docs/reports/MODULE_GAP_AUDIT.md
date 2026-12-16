# Module & Feature Gap Audit — WorkZenHR

**Date:** 2026-12-10 · **Scope:** every functional area of the master spec (`HRMS_Master_Project_Prompt_Enhanced.md` §3.1–§9)
**Method:** code-first, not comment-first. Evidence = entity fields (67 tables), service-impl method inventory,
endpoint inventory (241 mapped paths), migration contents (V1–V10), test classes. Nothing here is copied
from a TODO list; where the repo's own docs claim something, it is marked *(claimed)* and verified separately.

**Legend:** ✅ present and usable · ◐ partial (works, spec asks for more) · ✗ missing

## How the audit was produced

| Source | What it gave |
|---|---|
| `*/domain/*.java` field dump (67 entities, `.audit/entity-fields.txt`) | ground truth for every stored attribute |
| `grep "public …("` on all 79 `*ServiceImpl` classes | what behaviour actually exists |
| 241 `@*Mapping` endpoints across 74 controllers | API surface |
| `V1__baseline.sql` (67 tables) + V2–V10 | schema reality (V2–V10 add no business tables except biometric) |
| `requireTenantUser("<perm>")` audit | 115 / 241 endpoints (47 %) carry an explicit permission gate |
| `grep` probes per spec bullet | absence proofs (e.g. no `timesheet`, `course`, `offer`, `sla`, `webhook` code) |

## Scoreboard (bullet-level coverage of the spec)

| § | Area | Owner module | Coverage | Verdict |
|---|---|---|---|---|
| 3.1 | Employee master & lifecycle | employees | ~45 % | ◐ core record only |
| 3.2 | Organization & workforce planning | employees | ~35 % | ◐ flat org, no entities/grades/positions |
| 3.3 | Preboarding / onboarding / offers | lifecycle + documents | ~20 % | ◐ tasks only |
| 3.4 | Offboarding, exit, rehire, FnF | lifecycle + payroll | ~50 % | ◐ settlement is a stub FnF |
| 3.5 | Attendance, shifts, time capture | attendance | ~45 % | ◐ one punch pair/day, no policy engine |
| 3.6 | Leave policy engine | leave | ~50 % | ◐ ledger good, policy layer missing |
| 3.7 | Timesheets, projects, work logs | — | **0 %** | ✗ module does not exist |
| 3.8 | Payroll engine | payroll | ~60 % | ◐ strong engine, no arrears/FBP/pay groups |
| 3.9 | Recruitment / ATS | recruitment | ~30 % | ◐ CRUD, no pipeline/offers/requisitions |
| 3.10 | Performance / OKR | performance | ~30 % | ◐ goals+reviews, no 360/calibration/PIP |
| 3.11 | LMS | — | **0 %** | ✗ module does not exist |
| 3.12 | Help desk / cases | communications | ~25 % | ◐ tickets only, no SLA/KB/confidentiality |
| 3.13 | Engagement & communications | communications | ~40 % | ◐ announcements/polls, no surveys/email |
| 3.14 | Documents & e-signature | documents | ~40 % | ◐ storage good, no versioning/e-sign |
| 3.15 | ESS / MSS | employees | ~55 % / ~20 % | ◐ ESS decent, manager portal thin |
| 3.16 | Reports & analytics | reports | ~35 % | ◐ 6 fixed reports, no builder/scheduling |
| 4 | Workflow automation engine | approvals | **~15 %** | ✗ approval chains only |
| 5 | Multi-tenancy isolation | platform/tenant | ~85 % | ✅ strongest area |
| 6 | Provisioning, trial, billing | platformadmin + billing | ~50 % | ◐ no invoices/dunning/wizard |
| 7 | Platform super-admin | platformadmin | ~50 % | ◐ no MFA, no support access |
| 8 | RBAC / ABAC | auth | ~40 % | ◐ 8/12 roles, no ABAC |
| 9 | Auth & app security | auth | ~70 % | ◐ no self-service reset/SSO |

---

# §3.1 Employee master and workforce lifecycle — ◐ 45 %

**Stored today (`employees/domain/Employee.java`, 40 fields):** employeeCode, firstName, lastName, email, phone,
dateOfBirth, gender, address/city/state/country/pincode, departmentId, designationId, managerId, locationId,
employmentStatus, employmentType, joiningDate, exitDate, probationMonths, confirmedAt, workLocation,
salaryMonthly, bonusNote, emergencyContactName/Phone, bankName/bankAccountNumber/ifscCode/bankAccountLast4,
panLast4/pan, uan, esiNumber, pfNumber, epsEligible, pfExempt, shiftId, loginStatusBeforeDelete.

| Spec bullet | Status | Evidence / gap |
|---|---|---|
| Identity: code, names, email, phone, DOB, address, emergency contact | ✅ | entity fields above |
| Education, experience, skills, certifications, dependants/nominees, custom fields | ✗ | zero matches for `education|skill|certification|nominee|dependant|customField` in the module |
| Photo/avatar, preferred name, separate personal + work email | ✗ | single `email` column, no image field |
| Employment block: entity, branch, location, dept, team, designation, grade/band, worker type, manager, dotted manager, joining, probation, confirmation, notice period, contract dates, work calendar, cost centre, pay group | ◐ | dept/designation/location/team/manager/joining/probation/confirmation exist; **legal entity, branch, grade, worker type taxonomy, dotted-line manager, notice period, contract dates, work calendar, cost centre, pay group do not** |
| Worker types (intern/apprentice/consultant/contractor + benefit ineligibility) | ✗ | `employmentType` is a free string; no benefit/statutory eligibility derived from it |
| Lifecycle states (draft, invited, onboarding, active, probation, confirmed, notice, suspended, exited, terminated, deceased, archived) | ◐ | only `ACTIVE`, `PROBATION`, `EXITED` are produced (`EmployeeLifecycleServiceImpl`) |
| Effective-dated history for manager/comp/dept/title/location/pay group | ✗ | `EmployeeEvent` stores only `type/detail/actorEmail` and is written for STATUS_CHANGE/CUSTOM — no effective-dated version table, so historical payroll/reporting cannot use as-of values |
| Duplicate detection | ◐ | employee-code uniqueness only (`existsByTenantIdAndEmployeeCode`); no name/email/phone duplicate detection |
| Rehire handling | ✗ | exit sets EXITED; restore re-activates the same record — no second employment episode linked to one person |
| Employee-number sequencing | ✅ | `EmployeeMappingSupport.nextEmployeeCode` + collision guard |
| Bulk import/export, field mapping, validation preview, row-level errors, rollback/retry, idempotency, import audit | ◐ | `EmployeeImportExportServiceImpl` has `importEmployees` + `exportEmployeesCsv` and per-row errors (`ImportRowErrorDTO`); **no preview/dry-run, no rollback, no idempotency key, no import audit row** |
| Sensitive-field permissions & masking (bank/identity/tax/medical/salary) | ◐ | PAN/bank last-4 columns exist for display masking, but full `pan`, `bankAccountNumber`, `uan`, `esiNumber` sit in the same entity with no field-level permission check |
| Tags, custom fields, configurable profile sections, profile completeness | ✗ | none |
| Employee data change requests with approval | ✗ | no request/approval path for profile edits (HR edits directly) |

---

# §3.2 Organization structure and workforce planning — ◐ 35 %

| Spec bullet | Status | Evidence |
|---|---|---|
| Departments, designations, locations, teams | ✅ | `Department`, `Designation`, `OfficeLocation`, `Team` entities + `OrganizationController` / `OrgChartController` |
| Multiple legal entities under one tenant | ✗ | no LegalEntity entity/table; tenant is the only legal container |
| Sub-departments / department hierarchy | ✗ | `Department` has `name, description, headEmployeeId, location` — **no parentId** |
| Grades/bands | ✗ | none (`Designation.level` is an int, not a grade/band) |
| Cost centres | ✗ | zero matches |
| Projects | ✗ | zero matches |
| Reporting relationships + org chart | ✅ | `managerId`, circular guard (`EmployeeServiceImpl:655`), `/org-chart` response |
| Effective-dated org chart, vacancies/headcount positions | ✗ | no position table, no as-of view |
| Transfers, promotions, manager/location changes preserving history | ◐ | `patchEmployee` can change manager/dept/designation but writes no history row and triggers no downstream updates |
| Position/headcount request, approval, budget check (advanced) | ✗ | none |
| Prevent circular manager relationships | ✅ | explicit guard + test |

---

# §3.3 Candidate preboarding, onboarding, offer management — ◐ 20 %

**What exists:** `HrTaskTemplate (kind,title,description,category,offsetDays,active)`, `HrTask (kind,status,dueDate,assigneeEmail,evidence? no)`,
`OnboardingServiceImpl.getOnboardingChecklist`, task CRUD, `ProbationServiceImpl.confirmProbation`, generic
`LetterTemplate`/`LetterRequest` (approval, serial number), asset allocation, and login creation via employee create.

| Spec bullet | Status | Evidence |
|---|---|---|
| Convert selected ATS candidate into a preboarding record (no access yet) | ◐ | `CandidateHirePort` creates the **employee** directly on hire; no separate preboarding record |
| Secure expiring invitation to collect personal/bank/tax/ID data | ✗ | no invite token, no preboarding form; owner/admin gets a temp password instead |
| Offer/appointment letters from versioned templates with merge fields, comp summary, expiry, accept/reject, e-sign, document trail | ◐ | letter templates + request/approve/issue/serial exist; **no merge-field resolution, no offer entity, no accept/reject, no expiry, no e-sign** |
| Background verification consent/status | ✗ | zero matches for background verification |
| Pre-joining tasks, uploads, form validation, offer revisions, withdrawn/expired, joining-date changes | ✗ | only generic tasks |
| Onboarding templates by entity/location/department/designation/worker type | ✗ | template has `kind` + `offsetDays` only |
| Task assignees (HR/manager/IT/facilities/payroll/finance), dependencies, reminders, escalation, evidence, completion checks | ◐ | assigneeEmail + dueDate; **no dependencies, reminders, escalation, evidence capture** |
| Collect documents, policy acknowledgements, signatures, asset assignment, account provisioning, induction, mandatory courses, payroll setup | ◐ | asset assignment + login creation; the rest absent |
| Reusable/versioned checklists; completed record keeps the applied version | ✗ | no version column on `HrTaskTemplate`, no snapshot on completion |
| Controlled exceptions; cannot complete with mandatory tasks open unless authorized override | ✗ | `getOnboardingChecklist` is read-only; no completion gate at all |

---

# §3.4 Offboarding, exit, rehire — ◐ 50 %

**Entity:** `ExitRecord (type, reason, noticeDate, lastWorkingDate, status, settlement, initiatedBy, settledAt, settledBy, notes)`.
**Settlement DTO:** `earnedTillLwd, leaveEncashment, encashedDays, otherCredits, recoveries, statutoryDeductions, netPayable, currency`.

| Spec bullet | Status | Evidence |
|---|---|---|
| Resignation submission, acknowledgement, exit reason, last working day | ✅ | `ExitServiceImpl.initiateExit` (employee or HR initiated) |
| Notice-period calculation & waiver | ✗ | `noticeDate` stored as-is; no computation, no waiver |
| Handover / knowledge transfer | ✗ | none |
| Exit interview | ✗ | none |
| Asset return | ✅ | assets module `returnAsset` + `AssetCustodyPort` |
| Access revocation (sessions, tokens, SSO) at the right transition | ✅ | exit/delete disables login and revokes sessions (Wave I) |
| Emergency immediate revocation | ◐ | covered by suspend/deactivate; no dedicated "revoke now" audit flow |
| Document checklist / department clearances | ◐ | generic `HrTask` rows of kind EXIT; no per-department clearance sign-off |
| Final expense/reimbursement review | ✗ | settlement has `otherCredits` only; expense claims are not pulled in |
| Loan recovery in settlement | ✅ | loan recovery via payroll port during final run |
| Exit types taxonomy (termination/retirement/death/contract end/abandonment) | ◐ | free-text `type` + `reason`; no configured taxonomy or per-type permissions/confidentiality |
| Final payroll & FnF: payable days, LOP, unpaid salary, notice pay, leave encashment, gratuity, reimbursements, advances, statutory deductions, approvals | ◐ | encashment + earned + recoveries + statutory exist; **notice pay, gratuity, LOP, reimbursements, advances, and an approval matrix are missing** |
| Exit reversal only before financial finalization, audited | ◐ | `cancelExit` exists; the financial-finalization guard is not enforced in code |
| Rehire as a new episode linked to the same person | ✗ | no episode/person split |

---

# §3.5 Attendance, shifts, schedules, time capture — ◐ 45 %

**Entities:** `AttendanceRecord (date, checkIn, checkOut, workedMinutes, breakMinutes, status, lateMinutes, overtimeMinutes, source, note, correctionStatus)`,
`Shift (name, startTime, endTime, breakMinutes, graceMinutes, overtimeAfterMinutes, isDefault)`,
`AttendanceCorrection`, `Holiday`, plus a full biometric subsystem (devices, connectors, models, mappings, raw events, sync checkpoints, dedup hashes, ADMS/Hikvision/Matrix push, `PunchPolicy`).

| Spec bullet | Status | Evidence |
|---|---|---|
| Pluggable sources: web, mobile, admin, biometric, API, GPS later | ◐ | web punch + 3 biometric push protocols + connector; no admin entry, no GPS |
| Shift templates: fixed/flexible/rotating/split/overnight/weekly roster, breaks, grace, min/max/expected hours, half/full-day thresholds, holiday/weekend handling | ◐ | start/end/break/grace/overtime-after/default only; **no shift type, roster pattern, split/overnight flag, min/max hours, or half-day threshold** |
| Assignment by employee/group/team/location + effective date; swaps with approval & history | ◐ | `EmployeeShiftAssignmentPort` sets one `shiftId` per employee; no group/team/location assignment, no effective dating, no swap workflow |
| Clock in/out, multiple sessions/day, breaks, missed punch, duplicate/out-of-order, late, early, deficit, overtime, night shift, weekly rest, cross-midnight | ◐ | one checkIn/checkOut pair per day; late/overtime computed; biometric dedup hashes handle duplicates; **no multiple sessions, no missed-punch detection, no deficit/weekly-rest logic** |
| Attendance policies (strict/lenient, rounding, grace windows, tolerances, max payable hours, OT eligibility, source restrictions) | ✗ | `PunchPolicy` is biometric-ingest policy only; no attendance policy entity |
| Location/IP restrictions, privacy-aware GPS/geofence, capture reason/source/policy version | ✗ | `source` string exists; no IP/geo rule, no policy version |
| Regularization: request, reason, evidence, approval, rejection, resubmission, cutoff, audit, payroll impact preview | ◐ | `AttendanceCorrection` request/review with reason and review note; **no evidence upload, no resubmission, no cutoff, no payroll impact preview** |
| Payable/paid/unpaid/LOP/OT/night allowance/comp-off/deviation from versioned policies; raw punches immutable | ◐ | payable/LOP feed works (ABSENT=1, HALF_DAY=0.5); no night allowance, comp-off, deviations, or policy versioning |
| Manual adjustment with maker-checker, provenance, before/after | ◐ | reviewerEmail/reviewNote; before/after values not stored |
| Attendance period lock + controlled reopen | ✗ | zero matches for period lock |
| Reports: daily register, missing punches, late/early, OT, deviations, shift coverage, work hours, source reconciliation, payroll-ready | ◐ | only `/attendance` list, `/my`, `/summary` + reports-module attendance report |

---

# §3.6 Leave and time-off policy engine — ◐ 50 %

**Entities:** `LeaveType (name, code, annualQuota, isPaid, requiresApproval, carryForward, carryForwardCap, accrualModel, accrualAmount, accrualCeiling, colorKey)`,
`LeaveRequest (+segments)`, `LeaveBalance (entitled, used, pending, carriedForward)`, `LeaveLedgerEntry (bucket, days, type, balanceAfter, note)`.
Services: accrual (monthly/anniversary + ceiling + dedupe), balance, calendar, request create/decide/cancel, types.

| Spec bullet | Status | Evidence |
|---|---|---|
| Leave types incl. maternity/paternity/adoption/bereavement/unpaid/comp-off/floating, jurisdiction + category applicability | ◐ | free-named types with quota/paid/approval flags; no statutory type catalogue, no eligibility by jurisdiction/category |
| Policies by entity, location/state, worker type, grade, department, tenure, probation, effective date | ✗ | no policy entity; type-level config only |
| Accrual models (upfront, monthly, weekly, per pay period, anniversary, calendar/FY, joining cycle, attendance-based, manual credit) | ◐ | `accrualModel` + monthly/anniversary accrual job; no weekly/per-pay-period/attendance-based/manual-credit |
| Proration for joiners/leavers, mid-period changes, part-time, unpaid absence | ◐ | accrual proration exists for partial periods; no part-time/absence-aware proration |
| Opening balance, carry-forward, expiry, encashment eligibility/cap, min retained, max balance, ceiling, negative balances, future accrual, year-end reset | ◐ | carry-forward cap + accrual ceiling + year boundaries + reset; **no expiry, encashment rules, min/max balance, negative balance or future-accrual usage** |
| Half-day, hourly, partial shift, multi-day, retrospective, advance notice, blackout/restricted dates, min/max consecutive, document after N days, team staffing | ◐ | multi-day only; "no working days" guard; everything else missing (no half-day request, no blackout, no document rule) |
| Sandwich rules, holiday/weekend inclusion configurable | ✗ | hardcoded weekly-off exclusion; holiday exclusion explicitly deferred in the service Javadoc |
| Clubbing, overlap prevention, substitute holidays, comp-off earn/expiry, conversions | ◐ | overlap check + weekly-off counting; no clubbing/comp-off/conversion |
| Multi-level approval by hierarchy/type/duration/dept/location/delegate, auto-approve, escalation, OOO delegation, rejection reason, cancellation, recall, amendment | ◐ | single approver decision + cancel + reason + no self-approval; leave does **not** route through the approvals module's chains; no escalation/delegation/amendment |
| Double-entry ledger: opening/accrual/adjustment/reserve/debit/reversal/expiry/encashment/LOP conversion, attributable & reversible | ✅ | `LeaveLedgerEntry` append-only with typed buckets and reversals (release ≥0 clamp) |
| Team calendar, holiday calendar by jurisdiction/location, balance statement, eligibility preview, downloadable reports | ◐ | team calendar + tenant holidays; no eligibility preview, no downloadable statement |
| Payroll integration distinguishing paid/unpaid/attendance LOP without double deduction | ✅ | attendance LOP port (ABSENT/HALF_DAY) + `employeeLopDays` override that replaces the feed (Wave AD) |

---

# §3.7 Timesheets, projects, tasks, work logs — ✗ 0 %

Nothing exists: no `timesheet`/`project`/`client`/`worklog` table in V1–V10, no module package, no endpoint, no
UI. `reports` has no utilization/billability projection. This is a **whole-module gap**, not a missing field.
Consequences: overtime and leave/attendance reconciliation cannot reference logged hours; no project cost or
client billing boundary (which the spec allows to stay an integration boundary — but the timesheet side is required).

---

# §3.8 Payroll and compensation engine — ◐ 60 %

**Implemented surface:** 11 controllers, 54 endpoints, 14 entities.
`PayrollRule (version, config JSON, effectiveFrom, isActive)` + FY presets (PF/ESI/PT/LWF/TDS/bonus/gratuity),
`SalaryTemplate` + `TemplateComponent (formula, kind, sortOrder)`, `SalaryStructure (basic/hra/other/variable/ctc/divisor/templateId)`,
`SalaryComponent (category, isTaxable, inPfWage, inEsiWage, inBonusWage)`, `PayrollRun` lifecycle
(draft→submit→approve→paid→lock→reverse + cancel + recalculate), `Payslip` (paidDays/lopDays, PF/ESI/TDS/PT/LWF,
pfWages/epsWages/esiWages/edli, gratuityProvision, statutoryBonus, calculationSnapshot, ruleVersion, paymentStatus),
`EmployeeLoan` + `LoanInstallment` recovery, `EmployeeTaxProfile` + `InvestmentProof` + `TaxCertificate` (Form 16) + `TdsChallan` + `TdsReturn`,
bank advice + payment recording, CSV export, duplicate-period guard, formula DSL (component references, no cycles).

| Sub-area | Status | Gaps found |
|---|---|---|
| A. Multiple legal entities, **pay groups**, pay frequencies (weekly/fortnightly), FY config, cut-off/payment dates, bank-holiday calendars | ✗ 80 % | only monthly runs (`periodMonth/periodYear`), one implicit group, one currency; no pay-frequency, cut-off, or payment-date config |
| A. Employee payroll profiles (PAN, state, bank, regime, PF/ESI/PT/LWF flags with reason + effective dates) | ◐ | identifiers/bank/regime/PF-exempt/eps-eligible live on `Employee`; no per-statute applicability reason/effective dating, no work-state field for PT |
| A. Versioned structures/templates, employee overrides | ✅ | template→structure with `effectiveFrom`, `divisorWorkingDays`, snapshot on payslip |
| A. Component definitions: formula type (fixed/percentage/variable/one-time/scheduled), frequency, taxable treatment, per-statute wage base, prorating, arrears, rounding, eligibility, effective dates, GL mapping | ◐ | basis/formula/wage-bases/taxability/sort exist; **no frequency, one-time/scheduled kinds, proration policy, rounding scale/mode, eligibility rules, or GL mapping** |
| A. Component change versioning without retro rewrite | ◐ | payslip snapshot protects history; component rows are edited in place (no component version history) |
| B. Revisions, increments, backdated changes, **arrears**, retro recalculation, one-time earnings, variable pay, bonus, commission, encashment, notice pay, reimbursements | ◐ | variable pay + loans + encashment (exit) exist; **zero `arrear`/`retro` code — no arrears engine, no one-time/bonus run type, no reimbursement→payroll path** |
| B. LOP from attendance with divisor methods + breakdown | ✅ | attendance feed (ABSENT 1 / HALF_DAY 0.5) + divisor override + per-employee manual override (replaces, never adds) |
| B. Payroll input import/export with mapping, validation, duplicates, preview, idempotency | ◐ | CSV export exists; **no import pipeline** |
| C. Reimbursement claims: categories, policy limits by grade/role/location/period, receipt, multi-level approval, finance verification, payroll inclusion, taxable classification | ◐ | `ExpenseClaim (category, amount, receiptName, status, single approver)`; **no category config, no limits, no receipt file, no multi-level chain, no payroll inclusion flag, no tax classification** |
| D. FBP basket/allocation/limits/windows/lock/proof/approval/preview | ✗ | zero `fbp|flexibleBenefit` code |
| D. Tax declarations + proofs + reviewer flow + regime comparison + source tracking | ✅ (regime comparison ◐) | declarations/proofs/approve/reject/amount/source exist; regime **comparison** computation is not exposed |
| E. Loans: types, eligibility, interest/perquisite, schedule, opening balances, manual repayments, pauses, early closure, partial repayment, exit recovery, ledger reconciliation, salary advances separately | ◐ | principal/interest/emi/tenure/approve/settle/installments/recovery/exit port exist; **no pause, partial/early closure path, no opening-balance import, no separate salary-advance product** |
| F. Run lifecycle beyond spec (validation report, preview, maker-checker, input freeze/version snapshot, calculation hash, hold/withhold/skip per employee, off-cycle/bonus/final/resettlement runs) | ◐ | core lifecycle + lock/reverse + reversal reason + payslip snapshot exist; **no validation report (missing bank/tax/attendance gaps), no variance report, no separation-of-duties check (preparer can approve), no per-employee hold/withhold, no run types (off-cycle/bonus/final settlement), no engine-version hash** |
| G. Payments: modes, provider abstraction, configurable bank formats, checksum, partial payment, reversal, notification, **journal entries + GL export** | ◐ | manual/bank payment recording + advice + failure reason + retry exist; **no cheque/cash modes, no provider abstraction beyond Razorpay (auth signup only), single fixed advice layout, no journal/GL mapping, no reversal** |
| H. Statutory: PF/ESI/PT/LWF engines, TDS with prior-employer/other income/projection, bonus/gratuity/encashment, contractor TDS, statutory returns, Form 16 + 12BA, versioned rule packs with status/approver/test cases, tenant sign-off gate | ◐ | India engines + presets + TDS annualisation + Form 16 (TRACES flow) + challans exist; **no contractor/vendor TDS, no PF/ESI/PT/LWF return generation (only TDS), no 12BA, no rule status/approver/test-case columns, no professional sign-off gate (deliberately removed), no LWF/PT filing artifacts** |
| I. Branded versioned payslip templates, YTD, tax worksheets, loan schedule, reimbursement history, register/variance/cost/component/arrears/LOP/TDS/PF/ESI/PT/LWF reports, custom report builder, CSV/XLSX/PDF with watermark + export audit + async generation | ◐ | payslip content + YTD figures + CSV run export; **`templateId` points at nothing (no payslip template entity), no PDF/XLSX, no watermark, no export audit row, no async generation, most listed reports absent** |

---

# §3.9 Recruitment and ATS — ◐ 30 %

**Entities:** `JobOpening (title, dept, location, employmentType, workMode, openings, min/max salary, description, status)`,
`Candidate (jobOpeningId, name, email, phone, source, stage, rating, summary, notes, appliedAt, hiredAt)`,
`Interview (round, scheduledAt, mode, interviewer, locationOrLink, feedback, rating, outcome)`.

| Spec bullet | Status | Gap |
|---|---|---|
| Manpower requisitions with headcount/budget approval | ✗ | no requisition entity or approval |
| Job openings, JD templates, careers publishing, referral source | ◐ | openings + public careers API; no JD templates, no referral tracking (free-text `source`) |
| Candidate profiles, resume storage, consent/retention, duplicate detection, tags, talent pools | ◐ | profile text + `source`; **no resume file, no consent/retention/deletion, no duplicate detection, no tags, no talent pool** |
| Configurable pipelines & stage transitions | ✗ | `stage` is a free string (conventions APPLIED/INTERVIEW/OFFER/HIRED/CLOSED in services) with no transition rules |
| Screening scorecards | ✗ | `rating` int only |
| Interview panel scheduling, calendar integration, feedback forms, interviewer permissions, reminders, comms templates | ◐ | one interviewer string + schedule + feedback + outcome; no panel, no calendar, no reminders, no templates |
| Offer approval, package selection, generation, expiry, negotiation, accept/reject/withdraw, convert to preboarding | ✗ | only `hiredAt`/`CandidateHirePort`; no offer object |
| Analytics: source effectiveness, time to hire, time in stage, offer acceptance, recruiter workload, cost per hire | ◐ | funnel + source + time-to-hire + offers outstanding; no time-in-stage, acceptance rate, workload, cost |
| Candidate PII separation from employee data + retention | ◐ | separate tables, but hired candidate row keeps PII with no retention policy |

---

# §3.10 Performance, goals, OKRs — ◐ 30 %

| Spec bullet | Status | Gap |
|---|---|---|
| SMART goals/KPIs/KRAs, weights, targets, progress, due dates, dependencies, company→dept→team→employee alignment | ◐ | `Goal (title, metric, target, current, unit, progress, quarter, dueDate, status)`; **no parent/alignment link, no weights, no dependencies, no KRA/competency model** |
| Continuous reviews (monthly/quarterly/half-yearly/annual), self, manager, peer/360, anonymous multi-rater, reminders, calibration | ◐ | single reviewer review with cycle name + period + self comment + acknowledge; **no cadence engine, no peer/360, no anonymity, no reminders, no calibration** |
| Appraisal templates with configurable questions, rating scales, evidence, normalization, manager/HR review, finalization, acknowledgement | ◐ | fixed `ratings` payload + overall + strengths/improvements + acknowledge; no template/question config, no normalization, no HR review stage |
| PIP with objectives, support actions, review dates, restricted access | ✗ | none |
| Development plans, training recommendations | ✗ | none |
| Hike/promotion recommendations routed to compensation approval | ✗ | none |
| Reports: goals, skill gaps, appraisal status, rating distribution, development, completion | ✗ | only the overview aggregate |

---

# §3.11 LMS — ✗ 0 %

Verified absent: no `course`, `enrollment`, `learning` table (V1–V10), no module package, no endpoint, no UI, no
`docs/modules/lms.md`. The repo's own tracker already declares this open; this audit confirms it at data level.
Knock-on gaps: onboarding "assign mandatory learning" and performance "training recommendations" (above) cannot exist.

---

# §3.12 HR help desk, cases, grievances — ◐ 25 %

**Entity:** `HelpdeskTicket (code, subject, body, category, priority, status, requesterEmployeeId, assigneeUserId, assigneeEmail, resolution, resolvedAt, closedAt)`.

| Spec bullet | Status | Gap |
|---|---|---|
| Case portal for payroll/leave/attendance/benefits/policy/documents/facilities/IT with configured categories, routing | ◐ | single free-text `category`, single assignee; no routing rules or sub-queues |
| Queues, assignment, priority, tags, SLA policies + timers, reminders, escalation | ✗ | no SLA fields, no tags, no queue entity, zero `sla`/`escalat` code in the module |
| Internal notes vs employee-visible replies, attachments | ✗ | one `body` + one `resolution`; no thread, no attachment |
| Satisfaction feedback | ✗ | none |
| Knowledge base / FAQ with versioning and access control | ✗ | none |
| Confidential grievance/harassment/disciplinary category with need-to-know access, restricted notifications, retention, designated officers | ✗ | zero `grievance`/`confidential` matches; any `helpdesk:manage` holder sees every ticket |
| Case analytics: volume, SLA compliance, category trends, workload | ✗ | none |

---

# §3.13 Engagement, announcements, communication — ◐ 40 %

| Spec bullet | Status | Gap |
|---|---|---|
| Targeted announcements (company/entity/location/department/team/role), scheduling, expiry, attachments, acknowledgement, read tracking, comments/reactions, moderation | ◐ | `Announcement (audience, departmentId, priority, pinned, publishedAt, expiresAt)` + idempotent ack; no entity/location/role targeting, no attachments, no read-vs-ack tracking, no comments/reactions, no moderation, no explicit scheduling (publish now) |
| Employee feed / activity stream with privacy settings | ✗ | only `OverviewActivityDto` in reports (derived), no feed |
| Surveys, pulse, onboarding/exit feedback, engagement questionnaires, anonymity rules, minimum aggregation thresholds | ◐ | `Poll (question, options, audience, departmentId, anonymous, closesAt)` + votes; no survey/questionnaire types, no thresholds, no pulse cadence |
| Email + in-app notifications; SMS/WhatsApp/push behind adapters | ◐ | in-app + SSE stream + `NotificationPreference` JSON; **email delivery explicitly out of scope, no SMS/WhatsApp/push adapter** |
| Notification preferences, quiet hours, delivery logs, retry, opt-out, template versioning | ◐ | preferences only; no quiet hours, no delivery log table, no retry, no templates |

---

# §3.14 Documents and e-signature — ◐ 40 %

**Entities:** `Document (employeeId, name, category, storagePath, sizeBytes, mimeType, visibility, expiresAt, uploadedBy)`,
`DocumentAccessLog (documentId, userId, action, ip)`, `LetterTemplate`, `LetterRequest (status, letterBody, serialNumber, issuedAt)`.

| Spec bullet | Status | Gap |
|---|---|---|
| Employee/company/policy/recruitment/onboarding/payroll/legal categories | ◐ | `category` string per document; no category taxonomy or per-category retention |
| Private storage, no public URLs, signed access only after server-side checks, short expiry, content-disposition, encryption at rest | ✅ | local driver streams bytes with attachment/nosniff/CSP; presigned only on signing drivers; storage path never exposed |
| Malware scanning, file type/size validation | ◐ | size/mime validation; **no malware scanning** |
| Versioning, metadata, expiry dates, reminders, retention class, legal hold, signature status, access grants | ◐ | expiry date + access log exist; **no version chain, no expiry reminder job, no retention class, no legal hold, no per-document grants, no signature status** |
| Template engine for offer/appointment/salary/experience/policy letters with merge fields | ✅ | `{{placeholder}}` rendering with dash fallback, approval gate, serial numbers, immutable body snapshot |
| E-sign provider adapter: signer identity, timestamps, envelope id, document hash, final artifact | ✗ | no e-sign anywhere (the `esign` grep hits are `requireSignedInTenantUser`) |

---

# §3.15 ESS and MSS — ◐ ESS 55 % / MSS 20 %

| Area | Status | Evidence / gap |
|---|---|---|
| ESS: own profile, documents, onboarding tasks, attendance, leave, holidays, payslips, announcements, notifications, expenses, tax declarations, loans, letters | ◐ | `GET /ess` aggregates profile, attendance, leave, holidays, payslips, announcements (`EssServiceImpl.getEss`); payroll ESS covers declarations/proofs/loans/letters |
| ESS: regularization, timesheets, goals/reviews, learning, cases/support, FBP, data change requests | ✗ | no ESS route for any of these (helpdesk/tax/loans only through their own tenant endpoints with employee permissions) |
| Employee can only see own sensitive data | ✅ | self-scope checks in services (payslip actor, ESS, document visibility) |
| MSS: direct/indirect reportee list by permission, team attendance/leave calendar, pending approvals, timesheet approvals, onboarding tasks, goals/reviews, team announcements, limited employee info | ◐ | team leave scope, approvals inbox, team calendar; **no team attendance view, no reportee roster endpoint, no team goals/reviews, no MSS dashboard** |
| Salary/bank/tax/medical/grievance/private docs hidden unless separately granted | ◐ | payslip self-scope + document visibility; no explicit field-level grant model (`employees:read_salary` is the only split) |

---

# §3.16 Reports and HR analytics — ◐ 35 %

| Spec bullet | Status | Gap |
|---|---|---|
| Headcount, attrition, attendance, leave, payroll, recruitment reports | ✅ | `ReportQueryServiceImpl` (6 reports) + `OverviewServiceImpl` + `GlobalSearchServiceImpl` |
| Tenure, diversity, org distribution, span of control, vacancies, overtime, timesheets, learning, performance, cost, reimbursements, loans, compliance, help desk | ✗ | none of these projections exist |
| Metric formula/date range/timezone/population documented per report | ◐ | formulas live in code; no stored definition or UI disclosure |
| Permission- and tenant-scoped | ✅ | tenant from session + `reports:read` gate; SQL projections filtered by tenant |
| Custom report builder: safe field allowlist, aggregation, grouping, saved reports, scheduled delivery, export audit | ✗ | no `savedReport`/`reportBuilder`/`cohort` code; `exportReport` returns CSV text only, no audit row, no attachment |
| Minimum cohort thresholds for small-group aggregates | ✗ | none |

---

# §4 Workflow automation and approval builder — ✗ ~15 %

**What exists:** `ApprovalWorkflow (module, name, description, levels, isActive)`, `ApprovalStep (entityType, entityId, workflowId, level, approverType, approverRole, approverUserId, status, actedAt)`,
with criteria matching (leave type/department/days), sequential levels, requester exclusion, skip when no approver, inbox, decide.

| Spec bullet | Status | Gap |
|---|---|---|
| Triggers (record created/updated, status transition, dates, joining/confirmation/birthday, payroll milestone, missing punch, balance threshold, webhook) | ✗ | no trigger engine, no event bus; approvals start only when a service calls it |
| Conditions on tenant-defined fields with safe operators | ◐ | fixed criteria (module/leaveType/department/days/amount) inside `ApprovalChainServiceImpl`, not configurable |
| Actions (assign task, create checklist, update fields, notify, request approval, escalate, create case, generate document, webhook) | ◐ | only "request approval" + notification |
| Approval matrices: sequential/parallel, any/all, amount-, hierarchy-, role-based, delegation, fallback, SLA, escalation, rejection, cancellation, resubmission | ◐ | sequential role/user levels only; **no parallel/any-all, no delegation, no fallback, no SLA/escalation** |
| Version workflows; new versions apply to new records; instances keep original version | ✗ | `ApprovalWorkflow` has no version; steps reference workflow by id and would change under existing instances |
| No arbitrary code execution; webhook domain validation/signature/retry/idempotency | ✗ | `webhook` appears only in comments/plans; no outbox, no emitter |
| Idempotent, observable, retryable, auditable execution with DLQ + replay | ◐ | job queue has retry + dead-letter + replay (`JobQueueExecution`), but workflows do not run on it |

---

# §5 Multi-tenancy and tenant isolation — ✅ ~85 % (strongest area)

| Spec bullet | Status | Evidence |
|---|---|---|
| Hostname → tenant resolution, normalized, unknown/unverified/suspended rejected, admin-host guard | ✅ | `HostnameNormalizer`, `HostTenantResolver`, `TenantResolutionFilter`, `TenantRegistryAdapter.findByHost` verified-domain gate |
| Never trust client tenant hints | ✅ | `ServerIdentityBoundaryFilter` rewrites the three legacy actor headers from the session |
| tenant_id on every tenant table, tenant-scoped uniques/indexes | ✅ | V1 + V2/V3 |
| Composite FKs to prevent cross-tenant references | ✅ | 63 composite FKs verified (V2/V3) |
| RLS as defense in depth with transaction-local context and no pool leak | ✅ | 75 tables with RLS, 67 policies, transaction binder, `RlsTenantIsolationIntegrationTest` |
| Least-privileged DB roles, migrations separated from app role | ✅ | app/platform role split in V2 |
| Raw SQL/workers/exports/search/cache/queues preserve tenant scope | ◐ | SQL read-models + exports are tenant-filtered; **Redis job keys are global (`pending`/`processing:*`/`dead`) and job payloads carry no tenant** |
| Worker revalidates tenant status before side effects | ◐ | daily-ops jobs iterate tenants, but no explicit ACTIVE re-check per side effect |
| Tenant identity in cache/object-storage/logs without leaking data | ◐ | storage paths and logs are tenant-scoped; no cache layer exists yet |
| No IDOR: ownership re-checked on read/write/download/approve/export | ✅ | service-level tenant-scoped lookups; cross-tenant 404 proven by tests (18 host-binding + 8 RLS + 8 flows + 4 payroll authz) |
| Separate platform vs tenant identity/session, host-only cookies, CSRF, rotation/revocation | ✅ | `AuthSessionFilter`, cookie support, CSRF tests, session purge job |

---

# §6 Provisioning, trial, subscription, billing — ◐ 50 %

| Spec bullet | Status | Evidence / gap |
|---|---|---|
| Idempotent tenant provisioning (replay-safe, conflict 409) | ◐ | `createTenant` idempotent on slug+owner+plan; **no provisioning state machine, no retries/compensation, no operator-visible failure reasons, no provisioning history rows** |
| Slug normalize/validate, reserved names, profanity, availability, expiry/recovery reservation | ◐ | format + uniqueness + availability endpoint; no reserved-name list, no profanity check, no expiring reservation |
| Create tenant, default entity/org, settings, roles, policies, owner membership | ◐ | tenant + owner `TenantUser` + role; **no default legal entity, no seeded policies/leave types/shifts, no settings defaults beyond columns** |
| Single-use expiring owner invitation/verification | ✗ | temp password returned once instead; no invitation token/email (no mail sender) |
| Setup wizard (branding, company, locations, departments, work week, holidays, leave policies, shifts, payroll, statutory, import) | ✗ | no wizard endpoints/state |
| Activation only after checks | ◐ | status flag only |
| Suspension, scheduled suspension, cancellation, deletion request, retention/legal hold, soft delete, restore, purge | ◐ | activate/suspend/restore/delete(soft)/demo-request legal hold; **no scheduled suspension, deletion-request workflow, retention check, purge job** |
| Plans with modules, limits (seats/storage/automation/API), support levels, feature flags | ◐ | plans carry modules, seats, pricing model, tiers; **no storage/automation/API limits, no support-level field** |
| Monthly/annual, per-seat/tiered, trial, grace, add-ons, coupons, proration, renewal, pause, cancellation, reactivation, seat overage | ◐ | monthly/annual, per-seat + tiers, trial days, snapshots, reprice, renew; **no add-ons, coupons, grace period, pause, proration invoice, overage policy** |
| Entitlement enforcement on APIs, jobs, and UI | ◐ | seat limit enforced (403 `SEAT_LIMIT`) + module gating by path/nav; no storage/automation limits, no job-level entitlement |
| Invoices with numbering/GST, payment history, refunds/credits, failed payments, dunning, webhook verification/idempotency, reconciliation | ◐ | `Payment (invoiceNumber, amount, status, provider, providerRef, failureReason, paidAt)`, retry, Razorpay signature + webhook verify; **no invoice entity/document, no tax/GST fields, no refunds/credits, no dunning sequence, no reconciliation report** |
| Payment-provider abstraction, Razorpay optional | ◐ | `RazorpayService` behind a small interface; only one provider, only signup orders |

---

# §7 Platform super-admin console — ◐ 50 %

| Spec bullet | Status | Gap |
|---|---|---|
| Dashboard: tenants by state, employees, plan distribution, MRR/ARR, churn, failed payments, signups, provisioning failures, usage trends, queue health, audit | ◐ | `DashboardServiceImpl` + `MonitoringServiceImpl`; no MRR/ARR from real billing snapshots, no churn, no provisioning-failure metric |
| Tenant CRUD, search, activate/suspend/restore/archive/delete, slug/domain, owner, plan, trial, limits, flags, timezone/locale, billing state, usage, history, domain verification | ◐ | all main operations + domain verify; **no archive, no feature-flag editing per tenant, no provisioning history, no usage view** |
| Secure admin password reset/invitation, never reveal passwords | ✅ | `resetPlatformUserPassword` / `resetTenantAdmin` mint temp passwords |
| Support access/impersonation with purpose, ticket, approval, duration, tenant notice, audit, read-only | ✗ | zero `impersonat` code |
| Plan builder, entitlement matrix, pricing versions, invoices, credits, refunds, failed-payment retries, dunning | ◐ | plan create/patch + pricing model + snapshots; no builder matrix UI contract, no invoices/credits/refunds/dunning |
| Platform users, roles, permissions, **MFA enforcement**, sessions, invitation, deactivation, access reviews | ◐ | users CRUD + role string + reset + lockout; **`PlatformUser` has no TOTP fields and there is no platform permission map (`PlatformPermissions` does not exist)** |
| Append-only platform audit with actor/target/reason/correlation id/before-after | ◐ | `PlatformAuditLog (actorEmail, action, entityType, entityId, summary, metadata, ip)`; no reason field, no correlation id, no before/after diff |
| Branding, domains, providers, templates, payment adapters, storage, feature flags, maintenance mode, global limits, retention, default tenant templates | ◐ | `PlatformSetting` key/value + `TenantSettings.currentMaintenance`; free-form settings only, no typed adapters or tenant templates |
| Usage metering, storage/API/jobs, queue failures, error monitoring, uptime, DB health, suspicious-access alerts | ◐ | monitoring endpoint + queue depths + last worker run; no storage metering, no uptime/DB health probe, no security alerting |

---

# §8 RBAC, ABAC and data-level authorization — ◐ 40 %

| Spec bullet | Status | Evidence / gap |
|---|---|---|
| 12 default tenant roles | ◐ | 8 defined in `TenantPermissions`: OWNER, HR_ADMIN, HR_MANAGER, DEPT_MANAGER, TEAM_LEAD, PAYROLL_ADMIN, RECRUITER, EMPLOYEE — **missing Finance/Payroll Approver, Learning Admin, HR Help Desk Agent, Auditor (read-only)** |
| Fine-grained permissions (`employee.read_sensitive`, `payroll.finalize`, `case.read_confidential`, `platform.tenant.suspend`…) | ◐ | ~60 permissions exist in module constants (e.g. `payroll:read_all/process/approve`, `employees:read_salary`, `audit:read`); no `_sensitive` field-level split, no `case.read_confidential`, no `platform.tenant.suspend` |
| Module/action/field/record/scopes: entity, department, location, hierarchy, self | ◐ | module+action+self/team scopes; **no department/location/hierarchy scope filters, no field-level policy** |
| Custom roles, templates, delegated/temporary grants with expiry, access review | ◐ | `TenantRole (permissions)` + `customRoleId` + role CRUD; no role templates, no temporary grants, no expiry, no access review |
| Deny by default; checks in services and DB access paths, never UI-only | ◐ | 115/241 endpoints carry an explicit permission gate; the rest rely on session + service checks — **126 endpoints have no permission argument at the controller boundary** (largest: PlatformTenantController 0/10, PlatformUserController 0/4, NotificationsController 0/6, SubscriptionController 0/5, Letter*Controller 0/8) |
| Separate permissions + field masking for payroll/bank/tax/medical/grievance/document | ◐ | `employees:read_salary`, `documents:read_all`, payslip self-scope; no masking engine, medical/grievance absent |
| Data-access policy tests for high-risk endpoints | ◐ | payroll authz (4), assets (2), documents, products; no per-module matrix |
| Prevent privilege escalation (mass assignment, role edit, self-approval, manager reassignment, custom-field, workflow config) | ◐ | self-approval blocked in leave/approvals; rank/OWNER guards on employee lifecycle; no global mass-assignment filter, no role-escalation guard on `customRoleId` edits |
| Record access/export of highly sensitive records | ◐ | document access log only; no payroll/tax export access log |

---

# §9 Authentication and application security — ◐ 70 %

| Spec bullet | Status | Evidence / gap |
|---|---|---|
| Email/password sign-in, activation/deactivation, session list/revocation, password change, secure logout | ✅ | bcrypt-12, hashed DB sessions, revoke on exit/suspend/password reset, `SessionPurgeWorkerJob` |
| **Self-service password reset** | ✗ | no `forgot-password`/`reset-password` endpoint for a signed-out user; only authenticated change + HR/admin temp password |
| Email verification | ✅ | token hash + 24 h TTL + resend (delivery out-of-band — honest limit) |
| Optional/mandatory MFA, enforcement policy | ◐ | TOTP setup/confirm/disable/status + login gate; no policy toggle (per-tenant "require MFA") |
| Invitation acceptance flow | ✗ | temp password + `mustChangePassword` instead |
| Account lockout | ✅ | 5 failures → 15 min, tenant + platform |
| SSO / OIDC / SAML | ✗ | none |
| Secure password hashing, no plaintext | ✅ | BCrypt-12 (legacy scrypt hashes require reset) |
| Rate limiting | ✅ | login limiter (Redis-backed) + public endpoint limiter with `Retry-After` |
| API tokens / connected-app revocation | ✗ | none |
| Session list per user (all devices) | ✗ | only current session + logout |

---

# Ranked gaps (business impact first)

| # | Gap | Area | Impact | Effort |
|---|---|---|---|---|
| 1 | **Timesheets / projects module does not exist** | §3.7 | Blocks consulting/services customers, project cost, billability; attendance reconciliation has no hour source | L |
| 2 | **LMS module does not exist** | §3.11 | Compliance training (POSH, safety, code of conduct) is a sale blocker and a legal exposure | L |
| 3 | **No arrears / retroactive engine** (zero `arrear`/`retro` code) | §3.8B | Salary revisions, backdated increments, promotions all need a delta run; today a revision can only apply forward, and closed payroll cannot be corrected except by reverse+recompute of the same period | L |
| 4 | **No pay groups, frequencies or run types** (monthly only, no off-cycle/bonus/final) | §3.8A/F | Multi-entity clients, weekly/fortnightly labour, bonus and FnF runs are impossible in-model | M |
| 5 | **Payroll has no validation report, variance report or maker-checker** | §3.8F | Missing bank/tax/attendance data reaches approval silently; preparer can approve own run — audit failure | M |
| 6 | **Workflow engine is approval chains only** (no triggers, actions, parallel, versioning, escalation, webhooks) | §4 | Every other module hardcodes its process; leave, onboarding, exit, helpdesk cannot be tenant-configured | L |
| 7 | **Leave policy layer missing** (eligibility by entity/location/grade/tenure, half-day, blackout, sandwich, encashment rules, delegation/escalation, holiday exclusion) | §3.6 | Daily HR friction + wrong balances; holiday exclusion already deferred in code | M |
| 8 | **Attendance policy layer missing** (policies, multiple sessions, missed punch, period lock, geo/IP, OT eligibility, reports) | §3.5 | Payroll accuracy depends on manual correction; no lock means retroactive edits after payroll | M |
| 9 | **Expense claims have no policy limits, categories, receipts or payroll inclusion** | §3.8C | Uncontrolled reimbursements, tax misclassification, manual payroll entry | M |
| 10 | **No FBP (flexible benefit plans)** | §3.8D | Indian CTC structuring/tax optimisation is a core buying reason | M |
| 11 | **No journal/GL export or cost-centre mapping** | §3.8G | Finance cannot post payroll; blocks mid-market deals | M |
| 12 | **Statutory outputs incomplete** (PF/ESI/PT/LWF returns, 12BA, contractor TDS, rule status/approver/sign-off) | §3.8H | Compliance filings done outside the product | M |
| 13 | **No effective-dated employee history, rehire episodes or custom fields** | §3.1 | Historical reporting, arrears computation and payroll as-of values are impossible; contracts/cost centre/pay group absent | M |
| 14 | **No legal entities, grades, dept hierarchy, cost centres, positions/vacancies** | §3.2 | Enterprise org design and headcount planning unsupported | M |
| 15 | **ATS is CRUD**: no requisitions, pipeline config, scorecards, offers, talent pools, retention | §3.9 | Hiring workflow ends at "hired" with no offer trail | M |
| 16 | **Helpdesk has no SLA, KB, thread, satisfaction, or confidential grievance path** | §3.12 | POSH/disciplinary cases are visible to any `helpdesk:manage` holder — a legal risk, not a nicety | M |
| 17 | **Performance lacks 360, calibration, templates, PIP, alignment** | §3.10 | Enterprise appraisal cycles cannot be modelled | M |
| 18 | **126/241 endpoints have no permission argument**; 4 of 12 roles missing; no ABAC scopes | §8 | Deny-by-default is only partially true at the boundary; field-level masking absent for bank/tax/medical | M |
| 19 | **Billing has no invoice entity, GST, refunds/credits, dunning, add-ons, coupons; platform has no MFA and no support-access/impersonation** | §6, §7 | Money trail and platform-side security review both block go-live | M |
| 20 | **Auth has no self-service password reset, no SSO, no per-user session list, no MFA policy** | §9 | Support burden + enterprise SSO requirement | S–M |
| 21 | **Preboarding/offer flow absent** (no invitation, no BGV, no offer object, no checklist versioning) | §3.3 | Hiring compliance and candidate experience | M |
| 22 | **Documents: no versioning, malware scan, retention/legal hold, e-sign; no expiry reminders** | §3.14 | Legal defensibility of signed documents | M |
| 23 | **Reports: no custom builder, saved/scheduled delivery, cohort thresholds; only 6 fixed reports** | §3.16 | Analytics is a headline feature of the product | L |
| 24 | **Redis job keys and payloads are not tenant-scoped; workers do not re-check tenant ACTIVE** | §5 | Single remaining isolation weak spot (spec §5.2 explicitly lists queues) | S |
| 25 | **No provisioning state machine/retries/compensation, slug reservation, setup wizard, purge; owner gets a temp password instead of an invitation** | §6 | Onboarding is manual/operator-driven today | M |

## Quick wins (small effort, visible value)

1. Self-service forgot/reset password (token hash table + endpoint + TTL) — mirrors the existing email-verification pattern.
2. Platform MFA by reusing `TotpService` + two `platform_user` columns.
3. Add the four missing roles (FINANCE_APPROVER, LEARNING_ADMIN, HELPDESK_AGENT, AUDITOR) to `TenantPermissions`.
4. Notice pay + gratuity + LOP in `ExitSettlementDto` (engine pieces already exist in `payroll/calculators`).
5. Tenant-scope Redis queue keys (`pending:{tenant}` etc.) and re-check tenant ACTIVE in `DailyOpsJob`.
6. Expense receipt → reuse `documents` upload and store `documentId` on `ExpenseClaim`.
7. Document `version`/`supersedesId` columns + retention class (mirrors `TaxCertificate.supersedesId`).
8. Notification delivery log table + quiet hours from existing `NotificationPreference` JSON.
9. Poll/survey anonymity threshold + survey question types (extends `Poll`).
10. Report export as a real attachment with an export-audit row (upload path already exists).

## Where the product is already strong (do not rebuild)

- **Tenant isolation** (§5): RLS on 75 tables, 67 policies, 63 composite FKs, host → tenant resolution, session binding, 38 cross-tenant HTTP/DB tests.
- **Payroll calculation core** (§3.8 D/E/H parts): formula DSL with component references, FY statutory presets, PF/ESI/PT/LWF/TDS/gratuity/bonus, LOP feed with divisor overrides, loan scheduling and recovery, payslip snapshots, lock/reverse.
- **Leave ledger** (§3.6): append-only double-entry-style ledger with reservation, release, accrual dedupe, year split, team scope.
- **Documents delivery** (§3.14): no public URLs, byte streaming, access logs, template rendering with `{{placeholders}}`.
- **Employee lifecycle auth coupling** (§3.1/§3.4): exit disables login, revokes sessions, re-enable on reinstate; rank/OWNER guards.
- **Test base**: 1242 tests / 0 failures / 6 skipped across 152 classes, plus 45 opt-in PostgreSQL integration checks.

## Suggested sequencing

| Wave | Content | Why now |
|---|---|---|
| 1 | Quick wins 1–8 above + docs/offers minimal (offer entity with expiry/accept) | Cheap, removes support and audit pain |
| 2 | §3.8B arrears + validation/variance + maker-checker + pay groups | Payroll is the money module; each gap blocks real customers |
| 3 | §4 workflow engine (triggers/conditions/actions on the existing job queue) | Unblocks leave, onboarding, exit, helpdesk config |
| 4 | §3.5/§3.6 policy layers (attendance policies, period lock, leave eligibility/half-day/blackout/encashment) | Direct HR daily use + payroll accuracy |
| 5 | §3.12 SLA/KB/confidential cases, §3.14 versioning/e-sign, §3.1 history/custom fields | Compliance and legal defensibility |
| 6 | §3.7 timesheets, §3.11 LMS, §3.16 report builder | New revenue segments |
| 7 | §6 invoices/GST/dunning, §7 support access, §8 ABAC, §9 reset/SSO | Commercial go-live readiness |

## Reproducing this audit

```bash
# entity ground truth (67 tables)
python .audit/scripts/entity-fields.py   # or: grep -h "private " <module>/domain/*.java
# service behaviour
grep -oP "public \w[\w<>, ]* \K\w+(?=\()" backend/src/main/java/com/workzenhr/modules/*/application/*Impl.java
# endpoint + permission inventory
grep -rn "@\(Get\|Post\|Put\|Patch\|Delete\)Mapping" backend/src/main/java/com/workzenhr/modules/*/api
grep -rn "requireTenantUser(\"\|requirePlatformUser(\"" backend/src/main/java/com/workzenhr/modules/*/api | wc -l
# absence proofs
grep -ri "timesheet\|course\|arrear\|webhook\|esign\|sla\|impersonat" backend/src/main/java | grep -v Test
```
