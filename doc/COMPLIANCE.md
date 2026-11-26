# Indian Payroll Compliance — WorkZenHR Statutory Matrix

Last reviewed: **November 2026** (FY 2026-27). Defaults ship in
`src/lib/statutory-defaults.ts` and are stored per tenant as **versioned,
effective-dated configuration** (`PayrollRule`) — never hardcoded rates.
Every payroll run resolves the rule set in force for its month
(`pickEffectiveRules`), and payslips stamp the applied versions
(`taxBreakup.rules`).

## Statutory positions (seeded defaults, effective 1 Apr 2026 — FY 2026-27)

| Head | Employee | Employer | Wage base / ceiling | Notes |
| --- | --- | --- | --- | --- |
| **EPF** (EPF & MP Act) | 12% | 12% (EPS 8.33% + EPF 3.67%) + EDLI 0.5% + admin 0.5% | Basic + DA capped at ₹15,000/mo (₹25,000 from 17 Sep 2026 — shipped as EPF v3 effective 1 Oct 2026; wage month Sep 2026 is split per the EPFO FAQ) | Employer split shown in payslip employer-cost box. Opting above-ceiling wages is a per-tenant config change. |
| **ESI** (ESI Act) | 0.75% | 3.25% | Gross wages ≤ ₹21,000/mo (₹25,000 for persons with disability) | Eligibility tested on full monthly wage; contribution on earned wages. Contribution periods Apr–Sep / Oct–Mar. |
| **PT** (state acts) | slab-based | — | Earned gross for the month | Default: Karnataka (≤ ₹25,000 nil; > ₹25,000 ₹200 — 1 Apr 2023). Maharashtra reference kept in config (≤ ₹7,999 nil; ₹8–12k ₹160; > ₹12k ₹200, Feb ₹300). Annual cap ₹2,500 (Art. 276 of the Constitution). |
| **TDS** (Income Tax Act) | slab tax on annual projection | — | New regime default | Standard deduction ₹75,000; slabs 0–4L nil, 4–8L 5%, 8–12L 10%, 12–16L 15%, 16–20L 20%, 20–24L 25%, >24L 30% (Finance Act 2025 positions); **§87A rebate ₹60,000 up to ₹12L taxable**; surcharge 10/15/25% (above ₹50L/₹1Cr/₹2Cr) with marginal relief; cess 4%. OLD regime supported via config (80C cap ₹1.5L incl. employee EPF, std deduction ₹50k). |
| **Gratuity** (Payment of Gratuity Act) | — | provision 4.81% of basic | 15/26 of basic per completed year of service | Monthly provisioning shown as employer cost. Payout on exit is a settlement flow (out of monthly run scope). |
| **LWF** (state acts) | flat | flat | State schedule | **Not enabled by default** — state-specific amounts and half-yearly (Jun/Dec) cycles. Configure before enabling. |

## Engine behaviours implementing the compliance intent

- **No hardcoded statutory rates** — every rate/ceiling/slab lives in tenant
  `PayrollRule` rows; annual changes are a new version with `effectiveFrom`,
  and historical runs keep the rules that were in force for their month.
- **Versioned + effective-dated**: multiple versions coexist; payroll picks
  latest `effectiveFrom ≤ period start` (ties → higher version).
- **LOP proration**: ABSENT (1 day) and HALF_DAY (½ day) attendance records
  reduce the month's pay; all components prorate by payable days; statutory
  wages follow the prorated (earned) amounts; ESI eligibility still tested on
  the full monthly wage.
- **Joining proration**: mid-month joiners prorate from the joining day
  (joining day counts as worked); not-yet-joined employees are excluded from
  the period's run entirely.
- **TDS projection**: annualises the current monthly run-rate, applies
  standard deduction → slabs → §87A rebate → surcharge with marginal relief →
  4% cess → ÷12. Mid-year joining/exit proration of TDS by remaining months
  and declared-deductions capture (80C proofs, HRA exemption) are flagged as
  the production extension path below.
- **Rounding**: all statutory amounts round to whole rupees (monthly).
- **PT February override** supported (`februaryAmount`, e.g. Maharashtra ₹300)
  keeping annual totals inside the ₹2,500 constitutional cap.

## Annual compliance review checklist (before production go-live / every FY)

1. **EPF**: the shipped defaults track the notified ceiling (₹15,000 → ₹25,000 from 17 Sep 2026, shipped as a versioned rule effective 1 Oct 2026). Verify each FY against EPFO circulars; the member rows of the ECR preview already follow the official 11-field `#~#` layout (UAN, name, gross, EPF/EPS/EDLI wages, EE share, EPS, EPF−EPS diff, NCP days, refund of advance) — strip the PREVIEW banner line and validate on the portal before uploading.
2. **ESI**: confirm contribution rates and the wage ceiling against the ESIC
   notification effective each contribution period (1 Apr / 1 Oct).
3. **TDS**: load the Finance Act tables for the new FY (slabs, standard
   deduction, §87A limits, surcharge thresholds) as a **new rule version**
   effective 1 Apr — the engine picks them up automatically.
4. **PT**: verify each operating state's schedule (slab changes are frequent;
   annual cap ₹2,500) and update the `PT` rule config.
5. **LWF**: confirm state amounts and cycles (typically Jun/Dec).
6. **Minimum wages / Code on Wages**: verify notified floors per state where
   applicable — out of current engine scope, tracked below.
7. Sign-off from payroll compliance before the first production run of the FY
   (the rule editor surfaces this reminder to admins).

## Known simplifications (documented, on the roadmap)

- TDS on projected annual income without declared-exemption proofs (80C, HRA,
  NPS 80CCD(2), home-loan interest) — capture declarations per employee
  before March and switch runs to cumulative "tax-to-date" mode.
- Gratuity provisioning is a monthly provision; final settlement (7-year cap
  computation, rounding per act) is a separate exit-settlement flow.
- Full-and-final settlement payslips (leave encashment, recovery, notice
  buy-out) are not generated by the monthly run — they belong to the exit flow.
- Minimum wages floor checks per state/category are not enforced in the engine.
- Statutory reports/challans (ECR file for EPF, ESI return, Form 24Q for TDS)
  are exportable **preview worksheets** today, not the official file formats.
  Every preview file is labelled honestly: its first line reads
  `# WORKZENHR PREVIEW — … NOT an official statutory filing`, the filename
  carries a `-preview` suffix, and the run dialog titles the section
  "Preview worksheets — internal exports, not official statutory filings".
  A preview must never be uploaded to a government portal as-is; official
  format writers (EPFO ECR with establishment metadata, ESIC monthly return,
  Form 24Q, Form 16 Part B, challans, NEFT/SBT-advice bank files) remain the
  production extension path below.
