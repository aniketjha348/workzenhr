# WorkZen Pure Payroll Core Modules

This document describes the additive payroll-core upgrade. It does not replace the existing tested monthly payroll engine.

## Scope

Five core modules are represented without removing HRMS, ESS, attendance or loans:

1. Salary Structure & Formula Engine
2. Monthly Pay Run Engine
3. Indian Statutory Engine
4. Payouts & Payslips
5. Statutory Exports & CA Vault

The existing engine remains authoritative for EPF, ESI, PT, TDS and payslip generation. New structures add formula metadata, employee-level run controls, lock state and filing evidence.

## New data models

- `SalaryTemplate`: reusable role/grade CTC templates with JSON formula metadata.
- `PayRunItem`: employee-level pay-run controls: `ACTIVE`, `SKIPPED`, `HELD`, paid days, LOP days, overtime, one-time adjustments, variance percentage and validation flags.
- `StatutoryFiling`: filing evidence attached to a locked run: EPF_ECR, ESIC, PT, TDS; status `PREPARED`, `FILED`, `ACKNOWLEDGED`; file reference, TRRN and acknowledgement number.
- `PayrollRunStatus`: adds `LOCKED` between final approval and payment.

All three new tables are tenant-owned, RLS-protected and included in `TENANT_OWNED_MODELS`. Migration `12_payroll_core_modules` adds them safely.

## Formula helpers

`src/lib/payroll-engine/formula.ts` provides deterministic pure functions:

- `daysInPeriod(period)` for 28/30/31-day months.
- `prorationFactor({ basis, period, paidDays })` supporting `CALENDAR_DAYS` and `FIXED_30`.
- `computeFormulaEarnings(formula, grossMonthly)` computing Basic, HRA and fixed/percent-based components.
- `statutoryFlags(component)` exposing `isTaxable`, `isPfEligible`, `isEsiEligible`.

These helpers are intentionally not wired into the old engine yet; they are the contract for the next calculation-service pass.

## APIs

| Endpoint | Purpose |
|---|---|
| `GET/POST /api/v1/tenant/payroll/templates` | Manage salary templates |
| `GET/PATCH /api/v1/tenant/payroll/runs/[id]/items` | Employee-level run controls |
| `GET/PATCH /api/v1/tenant/payroll/runs/[id]/filings` | Filing evidence and CA vault records |
| `GET/PUT /api/v1/tenant/payroll/settings` | Company proration basis (`CALENDAR_DAYS` / `FIXED_30`) |
| `GET /api/v1/tenant/payroll/runs/[id]/validate` | Pre-lock validation flags |

Filings can only be recorded after a run is `LOCKED` or `PAID`. Locked or paid runs cannot have pay-run items edited.

## State machine

`DRAFT` → `IN_REVIEW` → `APPROVED` → `LOCKED` → `PAID`.

`CANCELLED` remains available before payment. Final approval now sets `LOCKED`; payment requires `LOCKED`. Salary structures used by `APPROVED`, `LOCKED` or `PAID` payslips are frozen.

## Tests

`tests/payroll-formula.test.ts` covers calendar/fixed-30 proration, formula earnings and statutory flags.

Full gate: 364 passed, 0 failed; typecheck clean; lint 0 errors, 6 pre-existing warnings.

## Remaining gaps

- CSV import and inline grid UI for pay-run items are not built.
- Previous-month variance is not yet calculated automatically; the validator accepts `previousNetPay` when supplied by a future comparison service.
- Bank advice templates, password-protected PDF and bulk email are not implemented.
- Bank advice templates, password-protected PDF, bulk email, official filing formats and CA document upload storage are not implemented.
- New formula helpers are not yet connected to the existing payslip calculation path.
