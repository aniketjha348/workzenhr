# Payroll golden cases — verification register

Track of record for who verified each golden case in `payroll-cases.json`.
A case counts as verified when `verification.status` is `HAND_VERIFIED`
(independent hand derivation) or `CA_VERIFIED` (signing CA). Both assert.

| Case | Regime | Profile | Status | Verified by | Date | Notes |
|---|---|---|---|---|---|---|
| G-NEW-01 | NEW | Mid: 12L CTC basic-only | HAND_VERIFIED | hand-computed S (Saffron) + statutory sources | 2026-12-19 | First live golden case. One drift caught on first run: gratuity basis (PF wages vs full basic); engine basis adopted after checking the Act's last-drawn formula; open question flagged for CA review. |
| G-NEW-02 | NEW | Rebate boundary: taxable exactly 12L | HAND_VERIFIED | hand-computed S (Saffron) + Sec 87A | 2026-12-19 | Engine matched hand derivation on every field first run; rebate limit is inclusive. Next: a case just above 12L for the marginal-relief band. |
| G-OLD-01 | OLD | 107.5k/mo, metro HRA 154k exemption | HAND_VERIFIED | hand-computed S (Saffron) + Sec 10(13A)/Rule 2A/16(iii) | 2026-12-19 | Drift caught: first derivation omitted PT from taxable (engine subtracts PT x12). Corrected hand TDS 11,924 = engine. OPEN: engine also subtracts PT in NEW regime; Sec 16(iii) is old-regime wording - CA review item. |
| G-NEW-04 | NEW | PF at 25,000 ceiling, basic 35,000 | HAND_VERIFIED | hand-computed S (Saffron) + EPF ceiling 2026-09-17 | 2026-12-19 | Engine matched hand derivation first compare. |
| G-NEW-05 | NEW | Half-day LOP 21.5/22, basic 30,000 | HAND_VERIFIED | hand-computed S (Saffron); per-line rounding semantics | 2026-12-19 | Engine matched: gross 29,318, PF capped at 25,000 -> 3,000. |
| G-NEW-06 | NEW | YTD true-up month 5, zero liability | HAND_VERIFIED | hand-computed S (Saffron) + Sec 87A | 2026-12-19 | Engine matched (tds 0, net 96,800). Needs a non-zero true-up variant next. |
| G-NEW-07 | NEW | ESI-eligible, gross exactly 21,000 | HAND_VERIFIED | hand-computed S (Saffron); ESI ceiling inclusive, ceil rounding | 2026-12-19 | Engine matched every field incl. statBonus 583. |
| G-NEW-08 | NEW | Below 12L limit, rebate applies | HAND_VERIFIED | hand-computed S (Saffron) + Sec 87A | 2026-12-19 | KEY FINDING: engine does NOT subtract PT in the NEW regime (ptAnnual=0 unless isOld) - matches Sec 16(iii) old-regime-only wording better than assumed. CA item #2 updated. |
| G-NEW-08b | NEW | Above 12L limit, marginal relief bites | HAND_VERIFIED | hand-computed S (Saffron); marginal relief cap pre-cess | 2026-12-19 | Engine matched (tds 780). First case where relief cap = income-above-limit actually binds. |
| G-OLD-03 | OLD | 80C 150,000 at cap + fixed otherDed | HAND_VERIFIED | hand-computed S (Saffron) + independent Python recompute | 2026-12-19 | DRIFT CLOSED: hand arithmetic slip (80C slice above 500k taxed 20%, not mixed). Corrected TDS 1,388 = engine. Harness declarations wiring fix confirmed. |
| G-OLD-02 | OLD | Senior citizen, taxable 447,604, rebate path | HAND_VERIFIED | hand-computed S (Saffron) + senior slab band | 2026-12-19 | Engine matched every field. CA item #5 stays open (senior exemption basis + old-regime has no marginal relief). |
| G-MFG-01 | NEW | Mfg floor worker: fixed + OT + shift | HAND_VERIFIED | hand-computed S (Saffron); component wage bases | 2026-12-19 | First component-mode case. OT out of all wage bases; ESI on inEsiWage lines (13,500). Engine matched every field first run. |
| G-MFG-02 | NEW | Night shift, 2 days LOP, ESI via 50% floor | HAND_VERIFIED | hand-computed S (Saffron); floored ESI base, pro-rata bonus | 2026-12-19 | Two findings: ESI eligibility rides the wages-50% floor (keeps ESI at gross > 21,000), statutory bonus accrues pro-rata on capped wage. CA items #6, #7. |
| G-CORP-01 | NEW | Corporate exec 150k/mo, HRA+LTA | HAND_VERIFIED | hand-computed S (Saffron) + new slabs + cess | 2026-12-19 | Engine matched first run (tds 12,567, net 134,233). |
| G-SVC-01 | NEW | BPO agent 18k, ESI eligible, zero tax | HAND_VERIFIED | hand-computed S (Saffron); ESI ceil, bonus cap 7,000 | 2026-12-19 | Engine matched first run. 26-day week persona. |
| G-NEW-03 | NEW | ESI cliff, monthly gross 23,000 | ENGINE_DRAFT | engine snapshot 2026-12-19 | — | Documents the ESI cliff; hand-derivation consistent with engine but not yet independently verified. Add an ESI-eligible case (G-NEW-07). |

## Rules

0. Two verifying statuses exist: `HAND_VERIFIED` (expected values derived
   independently of the engine, hand arithmetic checked against cited
   statutory sources) and `CA_VERIFIED` (a signing CA has reviewed). Both
   assert. `HAND_VERIFIED` is the default path; `CA_VERIFIED` is the upgrade
   for the January CA note.
1. Expected values in `payroll-cases.json` must be produced independently
   (hand arithmetic), never copied from an engine run without review.
   An `ENGINE_DRAFT` value is a snapshot of current behaviour and asserts
   nothing — it exists only so the diff tool has something to show.
   If a hand derivation and the engine disagree, investigate which is wrong
   before pinning either; the G-NEW-01 gratuity-basis drift and the G-OLD-01
   PT-in-taxable drift are worked examples of this rule in action. Dump mode
   (`-Dpayroll.golden.dump=true`) runs every case through the engine and
   prints computed payslips for comparison without pinning anything.

## Open questions for the January CA review

1. Gratuity provision basis: engine provisions 4.81% of full basic; Act's
   15/26 formula uses last drawn (basic+DA). Defensible, but confirm.
2. PT in taxable income: engine subtracts PT x 12 in the OLD regime only
   (ptAnnual = 0 unless isOld, PayrollEngineTds lines 84-87). Sec 16(iii)
   is old-regime wording, so this looks correct - but confirm the old-
   regime PT uses the YTD pt field consistently, and whether any state
   PT rules differ.
3. Statutory bonus eligibility threshold (21,000) and ESI wage definition
   (gross vs basic) against current notifications.
4. FY 2026-27 slab presets against the Finance Act 2026 text.
   STATUS (2026-12-19): `normalizeRuleConfig(config, fy)` now THROWS for an
   FY with no shipped preset instead of silently falling back to the current
   FY's rates. So when the FY 2027 Budget lands, the first payroll run for
   FY 2027-28 fails loudly until someone adds a source-cited preset to
   `StatutoryPresetsFy` — no customer can be silently mis-paid. The
   operational task is therefore: after every Budget/notification, add the
   FY preset (rates only, formula untouched) and re-run the golden suite.
5. Senior-citizen exemption basis: engine implements a 300,000 slab band
   (ChapterVIACalculator.slabsForAgeBand); the Act's old-regime senior
   exemption is 300,000 (basic exemption slab), with a further 50,000
   uplift for super-seniors (80+). Confirm the band and the super-senior
   handling (verySenior exemption 500,000) against the Act text.
6. ESI eligibility on the wages-50%-floored base (G-MFG-02): a worker with
   gross above 21,000 can KEEP ESI because the floor raises the esi base
   under the threshold. Defensible under the Labour Codes' unified wages
   definition, but confirm against the ESI Act's "wages" definition and
   the current threshold notification.
7. Statutory bonus pro-rata accrual on the capped wage (G-MFG-02): engine
   accrues min(bonus wage, 7,000) x ratio x 8.33% for partial months.
   Confirm the Payment of Wages Act / State PWE Rules reading for the
   half-month accrual formula.
2. Every `CA_VERIFIED` case must carry a `derivation` string with the full
   arithmetic and the statutory source for each rate (section + notification).
3. When a slab, ceiling or rate changes, the affected cases must be re-verified
   and their `derivation` updated before the fixture may be re-pinned.