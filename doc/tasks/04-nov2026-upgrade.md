
User ask: all features working, dashboard UI bugs found+fixed, Nov 2026
(latest) Indian payroll compliance with nothing left, business logic must not
break, complete .env, PostgreSQL + RLS isolation, reasonable pricing.

### Business logic (payroll engine — src/lib/payroll-engine.ts rewrite)
- TDS fixed & completed: regime-aware (NEW/OLD), standard deduction ₹75k,
  §87A rebate (₹60k up to ₹12L taxable), surcharge slabs 10/15/25% WITH
  marginal relief, 4% cess. Removed wrong EPF deduction from NEW-regime
  taxable income (was inflating take-home).
- EPF employer split surfaced: EPS 8.33% + EPF 3.67% + EDLI 0.5% + admin 0.5%
  on capped wage → employer cost box (CTC) on payslips.
- ESI: eligibility on full monthly wage (₹21k / ₹25k disability), contribution
  on earned wages, employer 3.25%.
- PT: state slabs (Karnataka default per 1 Apr 2023; Maharashtra reference in
  config), February override, ₹2,500 Art. 276 annual cap documented.
- LWF + GRATUITY (4.81% provisioning) added as rule keys; LWF ships disabled.
- LOP proration: ABSENT=1d, HALF_DAY=0.5d → gross/components/statutory wages
  prorate by payable days; joining/exit proration via unworkedDaysForPeriod;
  not-yet-joined excluded from run.
- pickEffectiveRules(): rule set in force per period (latest effectiveFrom ≤
  period start, ties → higher version). Runs API + seed use it; payslips
  stamp applied versions (taxBreakup.rules).
- Statutory defaults centralized in src/lib/statutory-defaults.ts (FY 2025-26
  v1 + FY 2026-27 v2) — shared by seed + tenant provisioning (signup verified:
  new tenants get the in-force set).
- rules API: saving no longer deactivates history versions (effective-dated
  coexistence); key enum + GRATUITY/LWF.
- Engine math verified against hand computations (₹2.4L CEO → ₹36,530/mo TDS;
  ₹52k → zero TDS via 87A; ₹18.5k → ESI 139/601; LOP 2/30 → ₹41,067).

### DB / env / RLS kit
- src/lib/db.ts: Prisma client extension — app-layer tenant isolation; bulk
  ops on the 27 tenant-owned models without tenantId scope throw; groupBy by
  tenantId allowed for platform aggregates. Nav sweep (9 sections) +
  platform console ran with zero guard hits and zero non-200s.
- prisma/schema.postgres.prisma: production PostgreSQL schema — native enums
  for every vocabulary + snake_case @@map names; camelCase fields identical →
  app code runs unchanged on either provider.
- db/rls-policies.sql: ENABLE+FORCE RLS + tenant_isolation policy on all 27
  tenant tables keyed on current_setting('app.tenant_id', true); non-superuser
  app role + BYPASSRLS platform role documented.
- .env completed + .env.example (DATABASE_URL incl. PG format, root domain,
  session TTL, cookie secure, login rate limits) — all wired & read:
  src/lib/server/env.ts, auth.ts TTL, login/signup cookies, host.ts domain.
- DATABASE_DESIGN.md §4 rewritten as concrete runbook; COMPLIANCE.md added
  (statutory matrix + annual FY review checklist + documented simplifications).

### UI fixes (bugs found via agent-browser + VLM audit)
- Statutory rules panel was UNREACHABLE (setRuleEdit never called) — added
  full rules section: cards per key, version chips, effective-dated history,
  edit → new version (flow verified end-to-end, v3 created correctly).
- Payslip statutory breakup redesigned from raw JSON → designed panels
  (payable days/gross/rule-set; EPF employer split; ESI; PT; TDS with rebate/
  surcharge/cess rows; employer CTC box). Fixed gratuity label baseline wrap.
- Run detail: rule-stamp banner + Days column (27/30 amber for LOP) +
  LOP/joining count in the banner.
- Mobile 390px: topbar tenant block overflow (405→390) fixed via min-w-0 +
  truncation; ESS payslip + dashboard no overflow.
- Landing: compliance section rebuilt with real engine-computed payslip
  artifact (Ananya, Nov 2026, v2 rules; corrected ₹46,000 net / ₹3,104 CTC).
  Column-gap spacing fix in artifact header grid.

### Pricing (cloud-bill friendly)
- Professional ₹99/emp/mo (₹990 yr), Business ₹179 (₹1,790), Enterprise ₹299
  (₹2,990), Starter free ≤10 — aligned across seed plans, payments (16-seat
  Acme invoices), landing pricing, signup labels; MRR ₹1.6k on platform
  console verified.

### Demo data
- 4 runs: Mar 2026 (v1 rules — effective-dating proof), Sep/Oct PAID,
  Nov DRAFT (16 emp, 10 prorated for LOP/joining); Ravi Teja ₹18,500 ESI demo
  employee; payments re-priced; reseeded clean at the end.

### Verification
| Check | Result |
| --- | --- |
| lint (eslint) | clean |
| Approve → Mark paid flow (owner) | pass (Nov DRAFT→PAID verified, then reseeded back) |
| Rule editor save → new version | pass (v3 effective today) |
| Signup provisioning + statutory defaults | pass (zenlabs-qa, then reseeded) |
| ESS payslip incl. LOP 29/30 + §87A zero-TDS note | pass |
| Platform overview/plans MRR + new pricing | pass |
| 9-section nav sweep as owner: 0 errors, 0 non-200 | pass |
| VLM audits: dashboard, payroll runs, rules, payslip statutory, landing | pass (all flagged items fixed) |
| Mobile 390: landing + payslip + ESS dash | no overflow |
