# payroll — module port notes

Java: `backend/src/main/java/com/workzenhr/payroll/{api,application,domain,infrastructure}`
Source (read-only): `D:\hrms\src\modules\payroll` + thin stubs in `D:\hrms\src\app\api\v1\tenant\payroll`
(34 stub `route.ts` files re-export the module routes 1:1 — no extra paths).

This wave is **contracts only**: entities, repositories, service interfaces, DTO records, controllers.
No service implementations and **no calculator math** (see inventory below — that is the main follow-up workstream).

## Source files inventoried

| Area | Count | Notes |
|---|---|---|
| `api/payroll/**/route.ts` | 34 files, **52 handlers** | Real routes (see Endpoints). Permissions per route: `payroll:read_all` / `payroll:process` / `payroll:approve`, plus feature-flag + maintenance gates (not yet ported — see Risks). |
| `services/*.service.server.ts` (+ dto/helpers/query splits) | 42 files | Barrel `*.service.server.ts` files re-export split impls. Mapped to 11 Java service interfaces below. |
| `repositories/*.repository.server.ts` | 10 files | Prisma queries → 13 JpaRepository interfaces (adds `TemplateComponent`, `LoanInstallment`, `InvestmentProof` which TS reaches via joins). |
| `calculators/*.ts` | **31 files** | Pure statutory/engine math — inventoried below, **not ported** in this wave. |
| `validators/*.ts` | 10 files | Zod schemas mirrored into DTO record fields (bean-validation equivalence TBD). `RecordPaymentSchema` is inline in its TS route, mirrored as `RecordPaymentRequest`. |
| `ui/*.tsx` (+2 `.ts`) | 24 tsx | Frontend already copied; not touched. UI call sites use the `/api/v1/tenant/payroll/*` paths used here. |
| `types.ts` | DTOs | `PayrollRuleConfig`, `PayrollRuleDTO`, `SalaryStructureDTO`, `PayrollRunDTO`, `PayslipDTO`, `TaxCertificateDTO`, `StatutoryProfileDTO`, `EmployeeLoanDTO`, `LoanInstallmentDTO`, `PayrollComponentLine`, `EmployeeLoanDetailDTO` → mirrored as response records. |

## Models → entities (13)

Prisma (`D:\hrms\prisma\schema.prisma`) has **no `@@map`**; Java tables use snake_case names.
All ids are Prisma `cuid` Strings (`@Id @GeneratedValue(UUID)` — see Risks on id strategy).
Money = `BigDecimal(14,2)` (loans `interestRate` `Decimal(5,2)`), dates = `LocalDate`, timestamps = `LocalDateTime`.
Cross-module references (Employee, DocumentFile) are plain `String` ids — never entity relations to other modules.

| Prisma model | Java entity | Table | Unique (from `@@unique`) |
|---|---|---|---|
| `PayrollRule` | `PayrollRule` | `payroll_rules` | (tenantId, version) |
| `SalaryComponent` | `SalaryComponent` | `payroll_salary_components` | partial-unique on `key` where not deleted (migration-only in Prisma — not expressible with `@UniqueConstraint`) |
| `SalaryTemplate` | `SalaryTemplate` | `payroll_salary_templates` | — |
| `TemplateComponent` | `TemplateComponent` | `payroll_template_components` | (tenantId, templateId, componentId) |
| `SalaryStructure` | `SalaryStructure` | `payroll_salary_structures` | (tenantId, employeeId, effectiveFrom) |
| `PayrollRun` | `PayrollRun` | `payroll_runs` | (tenantId, periodMonth, periodYear) |
| `Payslip` | `Payslip` | `payroll_payslips` | (tenantId, payrollRunId, employeeId) |
| `EmployeeLoan` | `EmployeeLoan` | `payroll_loans` | — |
| `LoanInstallment` | `LoanInstallment` | `payroll_loan_installments` | (loanId, periodYear, periodMonth) |
| `EmployeeTaxProfile` | `EmployeeTaxProfile` | `payroll_tax_profiles` | (tenantId, employeeId, financialYear) |
| `InvestmentProof` | `InvestmentProof` | `payroll_investment_proofs` | — |
| `TaxCertificate` | `TaxCertificate` | `payroll_tax_certificates` | — |
| `TdsChallan` | `TdsChallan` | `payroll_tds_challans` | partial-unique on challanSerial (migration-only) |

There is **no Prisma `TdsReturn` model** — `tds-return.service.server.ts` computes Annexure-I reconciliation on the fly from payslips + challans; Java has only `TdsReturnResponse` DTO + `TdsReturnService`.

### Omitted heavy/complex fields (deliberate, do not guess)

- **`PayrollRule.config`** — kept as JSON `TEXT` String (Prisma `String`). The typed shape is `PayrollRuleConfig` in `types.ts` (pf, esi, professionalTax slabs + Feb/annual-cap, **tds**: standard deduction, NEW/OLD slabs, cess, 87A rebate + marginal relief, surcharge bands, senior exemptions, `chapterVIACaps`; gratuity, wages50, lwf, statutoryBonus). Typed records + JSON (de)serialisation belong to the calculator-port wave (import whitelist in this wave excludes a JSON library; Jackson ships with spring-web but needs an explicit decision).
- **`EmployeeTaxProfile.declarations`** — JSON `TEXT` (`{"80C":150000,...}`), mirrored as `String` in request/response DTOs.
- **Payslip component breakdown** (`PayrollComponentLine[]` from salary-components mode) is transient in TS too (no such column on `Payslip`) — computed at run time, not persisted. No entity field invented.
- **`TaxCertificate.storagePath`/file bytes** — path kept; binary storage/download streaming deferred (documents/storage module TBD). Import is multipart in TS; Java stub takes metadata JSON.
- **`StatutoryProfileDTO`** (legal name/PAN/TAN/address, PF/ESI/PT codes) lives in settings in TS — **no payroll entity**; TDS-return/export impls must read it cross-module later.
- Employee display/bank fields (name, code, bank account, IFSC, UAN, DOB, `pfExempt`, `epsEligible`, joining/exit dates) are referenced **by `employeeId` only**.

## Calculators inventory (31 files — NOT ported; main follow-up workstream)

`PayrollRunService.createPayrollRun/recalculatePayrollRun` are interface-only entry points. Port order is by dependency, earliest first. Nothing here may be re-derived from memory — port file-by-file with the TS unit tests (`tests/unit/*roll*, *tds*, *loan*, *form16*` in source repo) as the oracle.

| # | File | Role | Port phase |
|---|---|---|---|
| 1 | `financial-year.ts` | FY (Apr–Mar) labels, quarter, FY month index, remaining-months helpers | P0 — everything tax |
| 2 | `payroll-engine-shared.ts` | `SalaryInput`/`PayslipComputation` types, `round`/`nonNeg`, EDLI rate | P0 |
| 3 | `statutory-presets-fy.ts` | Per-FY PF/ESI/TDS/Chapter-VI-A preset data | P0 (data) |
| 4 | `statutory-presets-pt.ts` | State PT slab presets (CA-reviewed data, `PT_PRESETS_LAST_REVIEWED`) | P0 (data) |
| 5 | `statutory-presets-lwf.ts` | LWF presets — **intentionally empty**, `NEEDS-CA-VERIFICATION` | P0 (data, stays empty) |
| 6 | `statutory-presets.ts` | Barrel re-exporting 3–5 | P0 |
| 7 | `payroll-engine-config.ts` | `DEFAULT_PAYROLL_RULE_CONFIG` (FY26-27 vendor preset) + `normalizeRuleConfig` back-fills missing fields from FY preset | P0 |
| 8 | `payroll-engine-earnings.ts` | Earnings bases: legacy 4-bucket + salary-component mode; PF/ESI/bonus wage bases | P0 |
| 9 | `payroll-engine-tax.ts` | `progressiveTax`, surcharge, 87A rebate, PT slab lookup | P0 |
| 10 | `payroll-engine-core.ts` | `computePayslip` — pro-ration by paidDays, PF cap, ESI eligibility, gratuity/bonus/LWF | P0 |
| 11 | `payroll-engine-summary.ts` | Run totals + `workingDaysForMonth` calendar | P0 |
| 12 | `payroll-engine.ts` | Barrel for 7–11 | P0 |
| 13 | `chapter-vi-a-caps.ts` | VI-A caps **data** + result types (`ChapterVIACaps`, regime rules) | P1 (needed by 14) |
| 14 | `chapter-vi-a-age.ts` | Age bands (general/senior/very-senior), old-regime slabs by age | P1 |
| 15 | `chapter-vi-a-sections-80c.ts` | 80C aggregate, 80CCD(1B), 80CCD(2) employer NPS | P1 |
| 16 | `chapter-vi-a-sections-80d.ts` | 80D self/parents (age-based caps) | P1 |
| 17 | `chapter-vi-a-sections-80tt.ts` | 80TTA/80TTB (mutually exclusive, senior) | P1 |
| 18 | `chapter-vi-a-sections-80g.ts` | 80E, home-loan interest (§24b), 80G donations | P1 |
| 19 | `chapter-vi-a-deductions.ts` | Orchestrator: regime prohibition (NEW ⇒ 80CCD2 only), caps merge, audit lines | P1 |
| 20 | `chapter-vi-a.ts` | Barrel for 13–19 | P1 |
| 21 | `tax-declarations.ts` | Effective declarations: VERIFIED proofs override declared amount per section; lock rules | P1 |
| 22 | `payroll-engine-tds.ts` | Annualised TDS estimate + YTD true-up (uses 9, 13–21, HRA exemption) | P1 |
| 23 | `loan.ts` | EMI + amortisation schedule (paise rounding, last-row drift absorption), recovery allocation, locking run statuses | P1 (run computation allocates recoveries) |
| 24 | `salary-components.ts` | Component formula evaluation (FIXED / % of basic / % of gross), wage-base sums, default 4-bucket registry | P1 |
| 25 | `payroll-queue-policy.ts` | Async threshold policy (default ≥500 employees ⇒ queued compute) | P2 (with run impl) |
| 26 | `bank-advice.ts` | NEFT bank-advice CSV builder + skipped-row reporting | P2 |
| 27 | `statutory-export.ts` | ECR 2.0 (`#~#` delimiter — flagged UNCERTAIN in source), ESIC MC, PT statement builders | P2 |
| 28 | `form16.ts` | Form 16 Part B annual computation (HRA exemption, progressive tax) | P2 |
| 29 | `tax-certificate.ts` | FY-aware naming: ≤FY25-26 Form 16/24Q; ≥FY26-27 Form 130/138 (IT Act 2025) | P2 |
| 30 | `tds-annexure.ts` | Form 24Q/138 Annexure-I rows, challan reconciliation, CSV | P2 |
| 31 | `annexure-two.ts` | Annexure-II (Q4) data assembly from payslips + tax profiles (no final liability — CA config) | P2 |

Suggested sequence: **P0** engine skeleton (1–12) behind `createPayrollRun` for legacy-structure payslips → **P1** tax correctness (13–24) → **P2** exports/certificates/queue (25–31). Each phase needs CA/statutory sign-off on preset **data**, not just code.

> Updated 2026-12-12: the sign-off is now the **tenant's** (V43 acknowledgment on their rule
> version, see the sign-off section above), not a vendor prerequisite. Engineering ships and tests
> the engine and preset defaults; the tenant records that their adviser verified the values they
> run on.

## Endpoints (54 — complete)

Base `/api/v1/tenant/payroll`. TS permission/feature/maintenance gates noted in controller TODO comments.

| Verb + path | TS route → Java controller.method | Service method |
|---|---|---|
| GET `/runs` | `runs/route.ts` → `PayrollRunController.listRuns` | `listRuns` |
| POST `/runs` | `runs/route.ts` → `createPayrollRun` | `createPayrollRun` (engine entry, interface only) |
| GET `/runs/{id}` | `runs/[id]/route.ts` → `getPayrollRunDetail` | `getPayrollRunDetail` |
| POST `/runs/{id}/submit` | `runs/[id]/submit/route.ts` → `submitPayrollRun` | `submitPayrollRun` |
| POST `/runs/{id}/approve` | `runs/[id]/approve/route.ts` → `approvePayrollRun` | `approvePayrollRun` |
| POST `/runs/{id}/cancel` | `runs/[id]/cancel/route.ts` → `cancelPayrollRun` | `cancelPayrollRun` |
| POST `/runs/{id}/recalculate` | `runs/[id]/recalculate/route.ts` → `recalculatePayrollRun` | `recalculatePayrollRun` (engine entry, interface only) |
| POST `/runs/{id}/mark-paid` | `runs/[id]/mark-paid/route.ts` → `markPayrollRunPaid` | `markPayrollRunPaid` |
| GET `/runs/{id}/validation-report` | *(Java-only cockpit read)* → `getValidationReport` | `getValidationReport` |
| GET `/runs/{id}/variance` | *(Java-only cockpit read, issue #106)* → `getVarianceReport` | `getVarianceReport` |
| POST `/runs/{id}/record-payment` | `runs/[id]/record-payment/route.ts` → `recordBankPayment` | `recordBankPayment` |
| GET `/runs/{id}/export?format=&dryRun=` | `runs/[id]/export/route.ts` → `exportPayrollRun` | `exportPayrollRun` / `generateBankAdvice` (dry-run) — **TODO file download, returns `ApiResponse<String>`** |
| GET `/payslips?runId=&scope=&page=&pageSize=` | `payslips/route.ts` → `PayslipController.listPayslips` | `listPayslipsForActor` |
| GET `/payslips/{id}` | `payslips/[id]/route.ts` → `getPayslip` | `getPayslipForActor` |
| GET `/loans?status=&employeeId=` | `loans/route.ts` → `LoanController.listEmployeeLoans` | `listEmployeeLoans` |
| POST `/loans` | `loans/route.ts` → `createEmployeeLoan` | `createEmployeeLoan` — self-service: a non-`payroll:approve` caller files only for their own session employee (403 otherwise); `payroll:approve`/`*` may name any employee |
| GET `/loans/{id}` | `loans/[id]/route.ts` → `getEmployeeLoan` | `getEmployeeLoan` |
| DELETE `/loans/{id}` | `loans/[id]/route.ts` → `cancelEmployeeLoan` | `cancelEmployeeLoan` (TS DELETE = cancel) — same self-service ownership rule as create |
| POST `/loans/{id}/approve` | `loans/[id]/approve/route.ts` → `approveEmployeeLoan` | `approveEmployeeLoan` |
| POST `/loans/{id}/settle` | `loans/[id]/settle/route.ts` → `settleEmployeeLoan` | `settleEmployeeLoan` |
| GET `/rules` | `rules/route.ts` → `PayrollRuleController.listPayrollRules` | `listPayrollRules` |
| POST `/rules` | `rules/route.ts` → `createPayrollRule` | `createPayrollRule` |
| GET `/salary-components?category=` | `salary-components/route.ts` → `SalaryComponentController.listSalaryComponents` | `listSalaryComponentsForActor` |
| POST `/salary-components` | `salary-components/route.ts` → `createSalaryComponent` | `createSalaryComponentForActor` |
| GET `/salary-components/{id}` | `salary-components/[id]/route.ts` → `getSalaryComponent` | `getSalaryComponentForActor` |
| PATCH `/salary-components/{id}` | `salary-components/[id]/route.ts` → `updateSalaryComponent` | `updateSalaryComponentForActor` |
| DELETE `/salary-components/{id}` | `salary-components/[id]/route.ts` → `deleteSalaryComponent` | `deleteSalaryComponentForActor` (soft delete) |
| GET `/salary-templates` | `salary-templates/route.ts` → `SalaryTemplateController.listSalaryTemplates` | `listSalaryTemplatesForActor` |
| POST `/salary-templates` | `salary-templates/route.ts` → `createSalaryTemplate` | `createSalaryTemplateForActor` |
| GET `/salary-templates/{id}` | `salary-templates/[id]/route.ts` → `getSalaryTemplate` | `getSalaryTemplateForActor` |
| PATCH `/salary-templates/{id}` | `salary-templates/[id]/route.ts` → `updateSalaryTemplate` | `updateSalaryTemplateForActor` |
| DELETE `/salary-templates/{id}` | `salary-templates/[id]/route.ts` → `deleteSalaryTemplate` | `deleteSalaryTemplateForActor` (soft delete) |
| GET `/structures?employeeId=` | `structures/route.ts` → `SalaryStructureController.listSalaryStructures` | `listSalaryStructures` |
| POST `/structures` | `structures/route.ts` → `createSalaryStructure` | `createSalaryStructure` |
| GET `/tax-profiles?financialYear=&format=&scope=` | `tax-profiles/route.ts` → `TaxProfileController.getTaxProfiles` | `getTaxProfiles` (csv format collapsed to JSON — TODO) |
| PUT `/tax-profiles` | `tax-profiles/route.ts` → `upsertTaxProfile` | `upsertTaxProfileForActor` |
| POST `/tax-profiles/submit` | `tax-profiles/submit/route.ts` → `submitDeclaration` | `submitDeclaration` |
| POST `/tax-profiles/review` | `tax-profiles/review/route.ts` → `reviewDeclaration` | `reviewDeclaration` |
| GET `/tax-profiles/proofs` | `tax-profiles/proofs/route.ts` → `listInvestmentProofs` | `listInvestmentProofsForActor` |
| POST `/tax-profiles/proofs` | `tax-profiles/proofs/route.ts` → `createInvestmentProof` | `createInvestmentProofForActor` |
| PATCH `/tax-profiles/proofs` | `tax-profiles/proofs/route.ts` → `reviewInvestmentProof` | `reviewInvestmentProofForActor` |
| DELETE `/tax-profiles/proofs?id=` | `tax-profiles/proofs/route.ts` → `deleteInvestmentProof` | `deleteInvestmentProofForActor` (soft delete) |
| GET `/tax-certificates?financialYear=&employeeId=&status=` | `tax-certificates/route.ts` → `TaxCertificateController.listTaxCertificates` | `listTaxCertificates` |
| POST `/tax-certificates` | `tax-certificates/route.ts` → `importTaxCertificate` | `importTaxCertificate` (**TODO multipart PDF upload**) |
| GET `/tax-certificates/mine` | `tax-certificates/mine/route.ts` → `listMyTaxCertificates` | `listMyTaxCertificates` |
| POST `/tax-certificates/{id}/authenticate` | `tax-certificates/[id]/authenticate/route.ts` → `authenticateTaxCertificate` | `authenticateTaxCertificate` |
| POST `/tax-certificates/{id}/publish` | `tax-certificates/[id]/publish/route.ts` → `publishTaxCertificate` | `publishTaxCertificate` |
| POST `/tax-certificates/{id}/withdraw` | `tax-certificates/[id]/withdraw/route.ts` → `withdrawTaxCertificate` | `withdrawTaxCertificate` |
| GET `/tax-certificates/{id}/download` | `tax-certificates/[id]/download/route.ts` → `downloadTaxCertificate` | `downloadTaxCertificate` — **TODO file download, `ApiResponse<String>`** |
| GET `/tds-challans?financialYear=&quarter=` | `tds-challans/route.ts` → `TdsChallanController.listTdsChallans` | `listTdsChallans` |
| POST `/tds-challans` | `tds-challans/route.ts` → `createTdsChallan` | `createTdsChallan` |
| PATCH `/tds-challans/{id}` | `tds-challans/[id]/route.ts` → `patchTdsChallan` | `patchTdsChallan` |
| DELETE `/tds-challans/{id}` | `tds-challans/[id]/route.ts` → `deleteTdsChallan` | `deleteTdsChallan` (soft delete) |
| GET `/tds-return?financialYear=&quarter=&format=` | `tds-return/route.ts` → `TdsReturnController.getTdsReturn` | `getTdsReturn` (csv collapsed — TODO) |

## Services (TS → Java interface)

| Java interface | TS source services |
|---|---|
| `PayrollRunService` | `payroll-run.service.server` (+ `-create`, `-lifecycle`, `-query`, `-compute*` (5 files), `-recalculate`, `-mark-paid`, `-export`, `-bank`, `-helpers`, `-dto`, `payroll-compute.server`) |
| `PayslipService` | `payslip.service.server` |
| `LoanService` | `loan.service.server` (+ `-create`, `-lifecycle`, `-query`, `-recovery`, `-dto`) |
| `PayrollRuleService` | `payroll-rule.service.server` |
| `SalaryComponentService` | `salary-component.service.server` (+ `-crud`, `-dto`) |
| `SalaryTemplateService` | `salary-template-crud.service.server` |
| `SalaryStructureService` | `salary-structure.service.server` |
| `TaxProfileService` | `tax-profile.service.server` (+ `-query`, `-declaration`, `-proof`, `-dto`) |
| `TaxCertificateService` | `tax-certificate.service.server` (+ `-query`, `-lifecycle`, `-import`, `-dto`) |
| `TdsChallanService` | `tds-challan.service.server` |
| `TdsReturnService` | `tds-return.service.server` |

Repositories (10 TS files → 13 JPA): `payroll-run`, `payslip`, `loan`, `payroll-rule`, `salary-component` (also templates), `salary-structure`, `tax-profile` (also proofs), `tax-certificate`, `tds-challan`, `tds-return` (payslips+challans+statutory profile — no dedicated entity).

## Cross-module TODOs

- **Attendance inputs**: run computation needs workingDays/paidDays/LOP per employee (TS `payroll-run-computation*` gathers them from attendance/leave + joining/exit). Java impl must take these as inputs/ports — not stored on payroll entities beyond the payslip snapshot.
- **Employee refs by id only**: name/code/bank/IFSC/UAN/DOB/pfExempt/epsEligible/bank details are read from the employees module at compute/export time. Bank advice additionally needs the `employees:read_salary` gate (TS export route).
- **Settings/statutory profile**: PAN/TAN/establishment codes for ECR/ESI/PT/TDS exports come from `StatutoryProfileDTO` (settings module).
- **Documents**: investment-proof `documentId` and tax-certificate PDF storage/download need the documents module + a file-download convention.
- **Auth/tenant**: `X-Tenant-Id`/`X-Actor-Email`/`X-Employee-Id` headers in controllers are stubs for the authenticated principal; TS gates (`payroll:read_all|process|approve`, feature flag `settings.features.payroll`, maintenance mode, self-vs-all payslip scoping) must be reimplemented in the security layer.
- **Audit**: TS writes tenant audit on run lifecycle/export/payment — no audit port yet.
- **Async compute**: BullMQ queued compute (`computeStatus`, threshold policy #25) has no Java equivalent yet (worker module TBD).

## Risks

- **TDS/Form 16 statutory logic is the dominant risk.** Regime-dependent slabs/deductions (NEW vs OLD), 87A rebate + marginal relief, surcharge bands, senior age bands, Chapter VI-A caps **versioned per rule**, HRA exemption, prior-employer income/TDS, and the FY26-27 rename (Form 16→130, 24Q→138) are all data+code that needs CA verification per FY. Preset data files (`statutory-presets*`) carry `lastReviewed` markers; LWF presets are deliberately empty. Do not hardcode rates in the Java impl — they belong to `PayrollRule.config` + FY presets, exactly as in TS.
- **Money rounding divergence**: TS mixes `Math.round` to whole rupees (engine-shared `round`) with paise `round2` (loan, salary-components) and JS `number` arithmetic. DB columns are `Decimal(14,2)`. The port must reproduce TS rounding **per calculator** (incl. loan last-installment drift absorption and PT February/annual-cap true-up) and decide `BigDecimal` `RoundingMode.HALF_UP` equivalence explicitly — a single global rounding rule will silently break payslip totals vs the TS oracle tests.
- **Run locking / concurrency**: `computeStatus` READY|PENDING|FAILED gates submit/approve/cancel/mark-paid/export (`assertComputeReady`); recalculate atomically replaces payslips + loan recoveries and refuses negative net unless `allowNegativeNet`; unique (tenant, period) prevents duplicate runs; `record-payment` uses status-guarded updates so PAID payslips are terminal under concurrent recording. Java impl needs `@Transactional` boundaries + optimistic/status-guarded updates matching these semantics, plus the async-queue threshold decision.
- **Soft-delete partial uniques** (salary-component `key`, challan serial) exist in Prisma only as migration indexes — needs a DB migration, cannot be expressed by `@UniqueConstraint` alone.
- **Id strategy**: Prisma `cuid` Strings vs JPA `GenerationType.UUID` — decide app-assigned cuid-compatible ids vs switching to UUIDs before any data migration.
- **JSON config**: `PayrollRule.config` and `declarations` are opaque TEXT in this wave; shredding them into typed records needs a JSON-mapping decision (and the import whitelist revisited).
- **State machines are stringly-typed in TS** (run DRAFT→PENDING_APPROVAL→APPROVED→PAID, loan, payslip payment, certificate, proof statuses) and kept as `String` here; enum-ify only with the impl wave's transition tables.
- **Exports**: ECR delimiter is flagged UNCERTAIN in source (`#~#` vs `||`); bank-advice format is generic CSV, not bank-specific. File-download endpoints currently return `ApiResponse<String>` stubs. **Permission:** `GET /runs/{id}/export?format=bank-advice` requires `payroll:approve` (it is the bank payment instruction); all other formats need `payroll:read_all` (audit fix 2026-12-12).
## Run cockpit (issue #106)

The run detail is now a state-driven cockpit instead of a wall of equal actions:

| Piece | Behaviour |
|---|---|
| Primary action | Exactly one CTA per state: DRAFT → Submit, PENDING_APPROVAL → Approve, APPROVED → Record payment (or Mark paid for an approver without `payroll:process`), PAID → Lock. Everything else (recalculate, cancel draft, reverse, contractor generation, every export) lives in the overflow popover. |
| Why unavailable | The CTA is disabled with the reason when the caller lacks the permission or prepared the run. LOCKED/REVERSED/CANCELLED runs have no CTA and state why. |
| Pre-flight checks | `GET /runs/{id}/validation-report` auto-loads for DRAFT/PENDING_APPROVAL. Blockers are grouped per employee with jump-to-fix: missing profile/bank/IFSC/PAN/UAN → employee detail, negative net/zero gross → payslip or consent recalculation, plus the bulk LOP editor. |
| Approval consent | The approve dialog lists the blockers. Each negative-net employee needs an individual checkbox; remaining blockers need one review acknowledgment. The backend guards (maker-checker, statutory sign-off) still apply. |
| Variance | `GET /runs/{id}/variance` compares the run with the latest earlier run of the same type and pay-group scope (not CANCELLED/REVERSED): headcount, gross, deductions, net, TDS, employer cost, and per-employee NEW/LEFT/CHANGED rows sorted by absolute net delta. |
| Payment holds | `record-payment` accepts `holds: [{employeeId, reason}]` in addition to `failures`. A held payslip is `HELD` with `payment_hold_reason` (V57), stays out of the bank advice, and counts as settled when marking the run paid; a later `record-payment` without the hold pays it. |
| LOP | Entries are editable inline and importable from CSV/TXT/paste (`employeeCode, days`, also id/name), with per-line errors and no guessing. |
| Maker-checker UI | The preparer's Approve is disabled with an explanation (OWNER exempt), mirroring `PayrollMapper.requireNotSelfApproval`; the backend remains the authority. |

**Remaining gap:** an employee with no salary structure never receives a payslip, so the per-payslip
validation report cannot flag them. Covering that needs an employee-roster read in the report; it is
deliberately not guessed here.

## Implementation status (Wave G)

The 11 service interfaces now have implementations: run lifecycle/payments/export (`PayrollRunServiceImpl`),
payslip reads (`PayslipServiceImpl`), salary components/templates/structures (`SalaryComponentServiceImpl`,
`SalaryTemplateServiceImpl`, `SalaryStructureServiceImpl`), rule versioning (`PayrollRuleServiceImpl`), loans
(`LoanServiceImpl`, schedule from `LoanCalculator`), tax profiles/proofs (`TaxProfileServiceImpl`), TDS challans
(`TdsChallanServiceImpl`), quarterly TDS reconciliation (`TdsReturnServiceImpl`) and Form 16 lifecycle
(`TaxCertificateServiceImpl`).

**Compute is live** (2026-12-12 correction): the historical 501 refusal on `createPayrollRun`/
`recalculatePayrollRun` is gone — runs compute. Statutory rates are tenant-owned DATA: a
`PayrollRule` version overlays the shipped FY presets field by field, and the tenant edits values in
their own rule pack (or publishes a new version). Engineering ships the engine and defaults;
whether the numbers match the law is the tenant's adviser's call — that responsibility is now
recorded in the product, not assumed.

### Statutory sign-off (V43) — tenant-owned, not vendor-attested

The old design blocked everyone pending a vendor-side review. Instead, sign-off is a **per-tenant,
per-version record**:

| Piece | Behaviour |
|---|---|
| `POST /payroll/rules/{version}/acknowledge` | Workspace **OWNER** records their adviser's sign-off: `authority` (required, e.g. "CA R. Mehta, FRN 123456") + optional `reference` (their signed document). Stored on the rule row: `acknowledged_by_email`, `acknowledged_at`, `authority`, `reference`. |
| Immutability | A second acknowledgment for the same version is **409** — a changed sign-off is a new rule version, so history shows exactly which rates were signed. |
| `statutorilyAcknowledged` | On the rule response and on every `PayrollRunResponse`. Resolved against the rule **in force for that run's period**; with no pack in force it falls back to the tenant's most recent acknowledged version. |
| `workzenhr.payroll.statutory-acknowledgment-required` | Default **false**. When **true**, approving a run whose period has no signed-off rule is **409**. Compute is **never** blocked in either mode — a draft run is how the tenant produces the numbers their adviser reviews. |

**Residual risk (named, not hidden):** per-version acknowledgment does not diff date-sensitive preset
fields — e.g. the EPF ceiling ₹15,000→₹25,000 revision on 17 Sep 2026 changes an unedited pack mid-FY.
A signed version can therefore still compute differently after a preset revision. Tenant opt-in mode
reduces but does not eliminate this; closing it needs a period-aware effective-config hash.

**Gaps to surface to a tenant during onboarding** (do not present these as supported):
- PT presets cover **8 states** (MH, KA, GJ, AP, TS, DL, UP, HR). The other states have no PT slabs —
  a multi-state tenant must publish per-state `professionalTax` slabs or PT computes as zero/absent.
  Preset PT has no gender input, so Maharashtra's female exemption is not applied automatically.
- **LWF presets are intentionally empty**; tenants must supply their own amounts.
- Contractor TDS presets have no §206AA (no-PAN higher rate), surcharge or cess, and annualise
  monthly × 12 rather than on YTD.

Payroll entity no-arg constructors were made public (they were `protected`) so the service layer can
instantiate them; no mapping changed.

