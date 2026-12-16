# Zoho People + Zoho Payroll (Dec 2026) vs WorkZenHR — Deep Gap Analysis

**Date:** 2026-12-10 · **Sources:** Zoho official feature/pricing/whats-new pages (fetched live, URLs in §10) +
WorkZenHR code/docs ground truth (`docs/reports/MODULE_GAP_AUDIT.md` 2026-12-10, `docs/TASKS.md` Waves A–BI +
2026-12-10 audit pass, entity/controller/migration inspection).
**Method:** feature *name* nahi — feature ke **logic/depth** ki comparison: policy layer, formulas, state machines,
statutory outputs, approval topology, integrations. Jahan Zoho page par depth visible nahi, wahin "claimed" likha hai.

Legend: ✅ ours present & deep · ◐ partial (core hai, depth kam) · ✗ missing · ⭐ hamara Zoho se aage

---

## 1. Executive verdict

| Area | Zoho (Dec 2026) | WorkZenHR | Verdict |
|---|---|---|---|
| Core HR / employee DB | Custom forms engine | Fixed 40-field record | Zoho aage (platform depth) |
| Onboarding / offer | Candidate portal + offer mgmt + e-sign (2026) | Tasks only | Zoho bahut aage |
| Attendance capture | Web/mobile/geo/IP/facial/kiosk/biometric | Web + biometric protocols ⭐ | **Mixed** |
| Leave | Policy gallery + grant/encash/sandwich/LOP-reversal | Ledger strong, policy layer kamzor | Zoho aage logic mein |
| Timesheets | Projects/jobs/billable | **Module absent (0%)** | Zoho — hum ✗ |
| Performance/OKR | 360, calibration, 9-box, OKR service (May 2026) | Goals + single review | Zoho aage |
| LMS | Full LMS (Enterprise) | **Module absent (0%)** | Zoho — hum ✗ |
| Payroll engine core | Formula/unit/time/scheduled components | Formula DSL + CTC/BALANCE ⭐ | **Barabar / mixed-strong** |
| Payroll runs | Arrears, bonus/off-cycle, pay groups, FNF runs | Monthly regular only | Zoho bahut aage |
| Statutory (India) | Calculations + **filing-format reports** + PF ₹25k (Sep 2026) | Calculations + TDS challan/return; PF ceiling ₹15k stale | Zoho aage outputs mein |
| FBP / reimbursements | Full FBP + policy reimbursements | FBP zero code; expenses basic | Zoho — hum ✗/◐ |
| Loans | Pause, portal request, journals | EMI schedule + in-run recovery ⭐ | Mixed |
| Journals/GL, bank payout | Books sync, HSBC/ICICI/Axis/Zoho Payments | Manual recording + CSV advice | Zoho aage |
| Contractor payroll | Unified runs, 194C/194J (Dec 2025) | Absent | Zoho — hum ✗ |
| Workflow/automation | Triggers+actions+webhooks+custom functions | Approval chains only (~15%) | Zoho bahut aage |
| Reports/analytics | 40+ payroll reports, custom reports, Analytics + Ask Zia | 6 fixed HR reports | Zoho aage |
| WhatsApp / mobile / AI | WhatsApp payroll bot, native apps, Zia agentic AI (2026) | No email sender, no app, no AI | Zoho — hum ✗ |
| Multi-tenancy/security base | Mature SaaS, SSO ecosystem | RLS + host-binding + tests ⭐, no SSO | Mixed — isolation mein hum ⭐ |

**One-line summary:** Hamara payroll *calculation core* aur tenant-isolation/biometric depths Zoho-level (kuch jagah aage) hain,
lekin Zoho 2026 mein **platform depth** (custom forms/workflows), **payroll run variety** (arrears/off-cycle/pay-groups/FBP),
**policy layers** (leave/attendance), aur **distribution** (WhatsApp/mobile/AI/email) mein humse ek generation aage hai.
Feature *names* hamare paas ~60% areas mein hain; feature *depth* sirf ~35–40% mein barabar hai.

---

## 2. Zoho People — Dec 2026 inventory (official)

Plans (India, per user/month annual): **Free** (5 users: employee DB + leave) → **Essential HR ₹48**
(onboarding, documents, basic shifts, Zia bot) → **Professional ₹96** (+ attendance, timesheets, roster/advanced shifts,
biometric, geo/IP) → **Premium ₹144** (+ performance, 360, compensation, engagement/eNPS, advanced analytics) →
**Enterprise ₹192** (+ HR help desk SLA, LMS, sandbox). Payroll kisi People tier mein nahi — alag product.
Recruit add-on (~$60/recruiter/mo), LMS add-on bhi tiers mein gated.

Core depth (official pages + What's New 2026):
- **Employee DB/forms:** custom forms, sections, field types, data masking (phone masking Sep 2026, partial masking
  ≤8 chars visible Oct 2026), recycle bin restore (Jun 2026), HR processes with checklist follow-ups.
- **Onboarding:** candidate portal, field-level review + correction requests + audit (Oct 2026), onboarding timeline,
  offer & appointment letter management (Apr 2026: templates, mail-merge, pay schedule annual/monthly/daily/hourly,
  approvals, withdraw/regenerate any stage, e-signature to multiple recipients with deadlines — May/Oct 2026),
  physical-signature upload option.
- **Offboarding:** multiple exit flows (resignation / termination / deceased — configurable approvals, clearances,
  documents, permission), reopen completed clearances, LWD visibility control, auto status update on resignation
  approval, TAT settings with breach actions, transfer pending approvals of exiting employee, reassign HR-partner duties.
- **Attendance/shifts:** web+mobile check-in, IP + geo-fence, facial recognition + People Kiosk, biometric integrations,
  regularization (incl. future-date Jun 2026), on-duty/remote-work requests, **auto check-out** (fixed time / after
  duration / at shift end — Sep 2026), core working hours, designation-based policies (Mar 2026), AND/OR shift-eligibility
  (Oct 2026), OT approval + scheduler auto-submit (Mar 2026), division-based geo/OT policy (Jul 2026), prorated shift
  allowance (Sep 2026), mobile GPS location tracking between punches (Mar 2026), leave+attendance data inside performance review.
- **Leave:** policy gallery (country templates incl. IT/FR/CL/BR/MY May 2026), fixed/experience/grant/attendance-based
  entitlement, leave grants with auto-reset after N days (Oct 2026), minimum balance for encashment (Oct 2026),
  extra payable days on worked-days threshold (Oct 2026), sandwich auto-reverse (Apr 2026), **LOP reversal for past pay
  periods** (Apr 2026), cancel leave in past pay periods (Mar 2026), Bradford-score report, comp-off, holiday applicability
  by location *and* shift (Sep 2026), Google/Office365 calendar sync.
- **Timesheets:** projects/jobs, billable vs non-billable, employee rate-per-hour show/hide permission (Sep 2026),
  minimum rest between consecutive-day logs (Aug 2026), approval preferences (comments/edit/re-submit), manager/employee exports.
- **Performance:** SMART goals + KRAs aligned org→dept→employee, 360 feedback, continuous reviews (monthly/quarterly/
  half-yearly), customizable appraisal templates, **normalization with reviewer acknowledgement** (Jun 2026), 9-box matrix,
  skill/competency matrix with weightages, supporting-document evidence per stage, salary-hike cycles pushed from appraisal
  (rating/DOJ/experience rules; revision letters carry appraisal fields Aug 2026), outcome-visibility control.
- **OKR (new May 2026):** objectives→key results aligned across org/department/location/employee, check-ins,
  milestones as KR progress type (Aug 2026), KRs usable as appraisal parameter.
- **LMS:** self-paced + blended courses, sessions with Outlook calendar sync, online tests (question bank, random
  generator, **AI question generation Jul 2026, negative marking Jul 2026**), certificates for learning plans (Aug 2026),
  course requests by employees, learning-plan completion *outcomes* that auto-update designation/dept/skills (Apr 2026).
- **Help desk:** dedicated agents, SLA capabilities, knowledge base.
- **Engagement:** eNPS + engagement surveys, pulse surveys with **mandatory participation window blocking app access**
  (Sep 2026), recurrence comparison report (Apr 2026), announcements to custom groups (Jun 2026), engagement-module admins.
- **Documents:** central repository, mail-merge templates (clone Jun 2026), e-signature (Zoho Sign / Adobe Sign),
  document generation from templates.
- **Compensation:** salary structures, hike cycles, multi-currency (base currency changeable Jun 2026), sandbox config.
- **Automation/platform:** workflow automation (triggers = record events, pay-period condition Apr 2026; actions =
  alerts, field updates, checklists, custom functions/Deluge, webhooks), custom buttons + schedulers with execution logs
  (May 2026), approvals, HR-process follow-up actions, Developer Space (widgets/webtabs), API + webhooks.
- **AI (Zia, May–Jul 2026):** agentic — chat/voice/multilingual; onboarding operations via chat (initiate/complete,
  resend invites, reopen portal), shared-file retrieval by NL, regularization/on-duty/shift-change creation & approval via
  prompts, leave-balance/policy Q&A, NL report/chart generation, role-based access + action audit.
- **Integrations/mobile:** Zoho Recruit, Payroll, Expense, Books, Analytics (Ask Zia), Cliq/Connect, Microsoft Teams/Slack,
  Xero (UK/AU), Outlook/Google calendar; native iOS/Android apps (screenshot-restriction option Sep 2026).

## 3. Zoho Payroll India — Dec 2026 inventory (official)

Plans: **Free** (≤10 employees: auto calculation, payslips, HSBC online payment, IT/EPF/ESI/state PT/LWF compliance,
TDS worksheet, pre-defined components, payslip templates, **salary revision + arrears**, LOP + LOP reversal, ESS,
reimbursement/POI approval, 40+ reports) → **Standard ₹1,000/org/yr incl. 25** (+₹40 ea: salary templates, loans/advances,
ICICI payments, **custom components**, new-joinee arrears, Form 130 digital-signed, Form 138 + TDS challan recording,
statutory bonus, WhatsApp, audit trail, **contractor payroll**) → **Professional ₹3,000 incl. 50** (+**bonus & off-cycle
runs**, reporting tags, pay-run/salary-revision approvals, advanced components = scheduled + formula-based, **salary hold**,
custom roles/fields/reminders, Giving module) → **Premium ₹4,000 incl. 50** (+ leave & attendance in payroll, advanced
approvals, workflow rules, custom functions, webhooks, schedulers, custom views/modules, validation rules, record locking).

Logic depth (official help/whats-new):
- **Components:** pre-defined + custom; fixed, % of basic/gross/CTC/other-earnings, **basic from gross** (Oct 2025),
  custom formula incl. GROSS in formula (Jun 2024), **unit-based** formulas (Apr 2024, units-sold commission) and
  time-based; **scheduled recurring** earnings quarterly/half-yearly/annual/custom (Nov 2025) + **biennial** (Jan 2026),
  org- or employee-level; one-time earnings; variable % of CTC (Apr 2025); pre-tax (NPS/VPF/mediclaim/superannuation)
  and post-tax deductions; **FBP** — employee distributes CTC across HRA/LTA/conveyance/fuel/driver within preset limits,
  override restriction (Aug 2020).
- **Runs:** regular, **arrears** (backdated revision delta; new-joinee arrears when joining after run processed),
  **bonus + off-cycle** (Professional), **resettlement/F&F** (bulk CSV import Apr 2024; formula components inside
  resettlement Oct 2025; draft F&F payslip download Jul 2026), **pay groups** (Mar 2026 early access: separate runs per
  location/dept/type/tag, own approvers & timelines, multiple runs/month), skip-salary, salary-hold, negative-net
  **per-employee consent** before approval (Feb 2026), run-type filters (Jul 2025).
- **Statutory:** EPF — **wage ceiling revised ₹15,000 → ₹25,000 (Sep 2026; Oct 2026 payrolls auto-reflect, migration
  tool recomputes)**, EPS on actual wages (post-SC ruling), restricted-PF inclusion of variable earnings when PF wage <
  ceiling (Jul 2024), PF-with-LOP-wage option; ESI; PT state-wise with monthly/half-yearly/annual cycles and
  **effective-date choice for revised slabs** (Jan 2025); LWF incl. **Kerala IT/ITES special rates** (Dec 2024);
  statutory bonus; gratuity payout automation; TDS auto-worksheet, liabilities + challan recording, Form 138;
  **Form 16 (+12BA as page 3, May 2025)**, Form 130 digital signature; filing-format EPF/ESIC reports (customer-cited).
- **Tax/ESS:** IT declarations + proof-of-investment approvals (mandatory attachments, remarks-over-limit, ZIP uploads),
  regime switching gated by admin, declaration→POI actual-amount prefill, employee income-tax projection, one-time-payment
  **tax-spread choice** (pay now / spread / part — May 2025), full-exemption regions (Schedule III/10(26), Mar 2025),
  differently-abled transport allowance ₹3,200, conveyance in new regime, IT-declaration lock/release e-mail alerts (Jul 2025).
- **Reimbursements:** policy categories (fuel/telephone/medical/**EV charging with per-unit rate org→template→employee,
  Jul 2026**), unclaimed carry-forward + quarterly encashment (May 2025), group-by type/bill-date, comments, payroll inclusion.
- **Loans:** types, EMI automation, **pause instalment**, manual repayments, loan journals post/delete (Jan 2025),
  **employee self-request from portal** (Jan 2026), custom fields.
- **Payslips/documents:** customizable PDF templates (logo, header/footer, shown fields), **signature image** (Jul 2026),
  benefits-contribution summary on payslip (Feb 2025), customized resettlement payslips, bulk download, password-protected PDFs.
- **Payments:** direct deposit **HSBC (Free) / ICICI (Standard) / Axis (Jul 2026 early)** / Zoho Payments any-bank
  (Oct 2025 early), cheque/cash/manual modes, contractor payouts.
- **Journals/accounting:** Zoho Books auto-journals; **separate GL accounts for employee vs employer benefit
  contributions** (Aug 2026); COGS option; petty-cash account; Zoho Practice accountant room (Jan 2026).
- **Contractors (Dec 2025):** profiles + People sync, contract-end reminders, **auto TDS 194C/194J**, optional EPF/ESI,
  unified employee+contractor runs, off-cycle contractor payouts, portal payslips, Books journals.
- **Reporting tags:** multi-level advanced tags (Dec 2025: region→BU→department), filters by dept/location/role/run status,
  40+ built-in reports, Zoho Analytics advanced analytics tab.
- **Platform:** custom functions (compute via API + update records), webhooks, custom schedulers, field updates,
  multi-level approval flows, custom employee views/fields, validation rules, record locking (Premium).
- **WhatsApp/AI:** WhatsApp Business (Feb 2025): payslips & salary letters as password-protected PDFs, templates with
  placeholders, delivery monitoring, **WhatsApp bot recent-payslip download** (Jan 2026); **Ask Zia in employee portal**
  (Jan 2026 early access); SalesIQ chat support; mobile ESS apps.

## 4. WorkZenHR — kya hai aaj (code-verified)

20 modules, 73 controllers, **280 endpoint mappings (241 core + 39 biometric)**, 85 `*Impl`, **75 tables (V1 67 + V7 biometric 8)**, Java 25/Spring Boot 3.5.16 + Next.js 16. (Code-audit verified counts.)
Pehle se verified audit (`MODULE_GAP_AUDIT.md`) + TASKS waves ka honest status:

- **Strong cores:** double-entry leave ledger (reserve→used, accrual monthly/anniversary + ceiling + dedupe);
  payroll calculators ported (PF/ESI/PT/LWF/TDS slabs, Chapter VI-A 80C/80D/80G/80TT/80E…, gratuity, statutory bonus,
  loans EMI+drift absorption); **formula DSL** with MIN/MAX/IF + earlier-component references (cycles impossible);
  template lines FIXED/%BASIC/%GROSS/%CTC/**BALANCE_OF_CTC**; per-employee template + effective-dated + snapshot JSON on
  payslip; fractional LOP (ABSENT=1, HALF_DAY=0.5) + per-employee divisor override (1..31) + run divisor modes
  ACTUAL/FIXED_26/FIXED_30; run lifecycle draft→submit→approve→paid→**lock→reverse** (loan recoveries reverted);
  TDS annualisation_actual+projection+prior-employer/other-income/HP-loss, senior slabs, special-rate income;
  verified-proof overrides declaration per section; loan recovery in due-order within payslip budget;
  attendance auto-LOP feed (manual override *replaces*, never adds → no double deduction); statutory **vendor-preset
  data model** (FY presets + tenant pack overlay, Zoho-style, no CA gate).
- **Approvals:** criteria matching (module/leave-type/dept/days/amount), requester exclusion, skip-unresolvable —
  aur Dec audit ke baad **ANY_ONE / ALL parallel levels** bhi closed (TASKS Wave AE, V11 `approval_step.mode`).
- **Biometric ⭐:** vendor-independent platform — ZKTeco/eSSL **ADMS** push, **Matrix** HTTP push, **Hikvision ISAPI**
  (JSON+XML), Python connector (SQLite outbox, backoff, heartbeat), device-token auth, dedup, mapping, conflict-never-
  overwrite. Physical verification abhi PENDING (honest), par protocol surface Zoho ke generic "biometric integration"
  claim se zyada deep dikhta hai.
- **Multi-tenancy ⭐:** hostname→tenant, unknown/unverified/suspended reject, admin-host guard, server-derived identity
  (header spoofing band), **Postgres RLS FORCE** on tenant tables + app/platform role split + 63 composite FKs +
  append-only triggers + transaction binder; cross-tenant tests (host-binding 18, RLS 8, flows 8, payroll-authz 4).
- **Auth/security base:** BCrypt-12, DB sessions (SHA-256), CSRF double-submit, login rate-limit (Redis), per-account
  lockout (5→15min), TOTP MFA setup/confirm/disable + UI card, e-mail verification token (hash, 24h) — par **mail
  sender hi nahi hai** isliye delivery out-of-band.
- **Confidential helpdesk** (audit ke baad closed): `CONFIDENTIAL` category + `helpdesk:confidential` permission —
  POSH/grievance cases need-to-know.

---

## 5. Head-to-head gaps — feature depth & logic depth

### 5.1 People / HR side

| # | Area | Zoho depth (logic) | Ours | Gap severity |
|---|---|---|---|---|
| P1 | Employee DB & custom forms | Tenant-defined forms/sections/field-types, masking (phone, partial), data-sharing rules, profile completeness | Fixed 40-field entity; education/skills/nominee/dependants/custom fields **zero**; sensitive fields same table, field-mask engine nahi (sirf last-4 display) | **High** — platform moat |
| P2 | Org structure | Divisions, locations, dept hierarchy, costing | Flat dept (no parentId), no legal entity/grade/band/cost-centre/positions, no effective-dated history (transfers history nahi likhte) | High |
| P3 | Preboarding/offer | Candidate portal invite, field-review corrections, offer letters (merge, pay-schedule types, approvals, withdraw/regenerate, e-sign multi-recipient) | Candidate→employee direct hire; letter templates hain par offer entity/portal/accept-expiry/e-sign nahi | **High** |
| P4 | Onboarding tasks | Checklists by entity/location/dept/type, dependencies, reminders/escalation, evidence, versioned templates, completion gate | Generic `HrTask` (assignee+dueDate); no dependencies/reminders/evidence/version/completion-gate | High |
| P5 | Offboarding/F&F | Configurable flows per exit-type, clearances (reopenable), LWD rules, TAT escalation, exit interview, docs tab | ExitRecord + generic EXIT tasks; notice-pay/gratuity-in-settlement/LOP/approvals missing in FnF preview (preview ab payroll-port se compute hota hai, 422 honest refusal jab base na ho) | Medium-High |
| P6 | Attendance capture | Web/mobile + IP/geo + facial/kiosk + GPS tracking + on-duty/remote-work | Web punch (1 pair/day) + biometric protocols ⭐; **geo/IP/facial/kiosk/mobile-GPS absent**; auto-checkout absent (missed punch → correction par nirbhar) | High (capture breadth) |
| P7 | Shifts/roster | Roster patterns, AND/OR eligibility, core hours, prorated shift allowance, auto-checkout modes, swap workflows | Ek shift/employee; start/end/break/grace/OT-after sirf; no roster/split/overnight/effective-date/swap | High |
| P8 | Attendance policy | Designation/division policies, deviation penalties (no double-penalty option), OT approval+scheduler, period lock | Policy entity hi nahi; OT sirf minutes compute; period-lock absent → payroll ke baad bhi retro edit possible | High |
| P9 | Leave policy layer | Eligibility matrix, gallery templates, grant-reset, encash min-balance, sandwich auto-reverse, LOP reversal past period, half-day/hourly, blackout, documentation-after-N-days, delegation/escalation | Ledger ⭐ par policy kamzor: monthly/anniversary accrual sirf; **half-day request, sandwich/holiday-exclusion (weekly-off hardcoded), blackout, encash rules, clubbing/comp-off earn-expire, multi-level chain routing sab missing**; leave approvals chain se route nahi hote | **High** — daily friction |
| P10 | Timesheets | Projects/jobs, billable, approvals, rest rules, exports | **0% — module/table/endpoint/UI kuch nahi** | **Critical (whole module)** |
| P11 | Performance | Templates, 360 anonymous multi-rater, continuous cadence, normalization+ack, 9-box, skill matrix, evidence docs, hike-push to compensation | Goal (no alignment/weights/KRA model) + single-reviewer review (fixed payload); no 360/calibration/PIP/development-plan/hike-routing | High |
| P12 | OKR | Dedicated OKR service (May 2026) org→employee alignment, milestones, appraisal link | Absent (quarterly Goal ≠ OKR) | Medium (new Zoho surface) |
| P13 | Compensation (People) | Hike cycles by rating/experience, revision letters with appraisal fields, multi-currency, sandbox | Salary structures payroll side strong ◐; performance→hike linkage absent, single currency | Medium |
| P14 | LMS | Courses, blended sessions, tests+AI questions, certificates, completion outcomes | **0% absent** (tracker honestly open). POSH/safety compliance training sale-blocker | **Critical (whole module)** |
| P15 | Helpdesk | Agents, SLA timers, KB, routing queues, satisfaction | Tickets only; SLA/KB/thread/attachments/analytics absent; confidential path ab **closed** ◐ (Zoho se is ek point par specific permission model hamara implemented hai) | Medium-High |
| P16 | Engagement | eNPS/pulse surveys, mandatory windows, recurrence reports, custom-group targeting | Announcements + polls; survey/eNPS/thresholds absent; targeting dept-tak | Medium |
| P17 | Documents/e-sign | Repository + templates + **e-sign adapter** (Zoho Sign/Adobe) | Storage security strong ✅ (private, signed access, access-log) + letter merge/serial ✅; **versioning/retention/legal-hold/malware-scan/e-sign zero** | Medium-High |
| P18 | Recruitment/ATS | Zoho Recruit full pipeline (separate add-on): requisitions, pipelines, scorecards, offers, talent pools | Job/Candidate/Interview + **hardcoded legal stage machine** `APPLIED→SCREENING→INTERVIEW→OFFER→HIRED/REJECTED` (tenant-configurable pipeline nahi); no requisition/scorecard/offer-object/resume-file/consent-retention/talent-pool/tags | High |
| P19 | ESS/MSS | Website+mobile ESS/MSS integrated | ESS aggregate present ◐ (~55%); MSS patla (team attendance/goals MSS absent), mobile app nahi | Medium |
| P20 | Reports/analytics | Module reports + custom reports (Premium) + Advanced Analytics + Ask Zia NL | 6 fixed reports + overview/search, CSV; **builder/saved/scheduled/cohort-thresholds absent** | High |

### 5.2 Payroll side (deep logic)

| # | Area | Zoho depth (logic) | Ours | Gap severity |
|---|---|---|---|---|
| Y1 | Components | Fixed/%-basic/%-gross/%CTC/%other, basic-from-gross, formula (incl. unit/time inputs), **scheduled recurring** (Q/H/Y/custom/biennial), one-time, variable %CTC, pre/post-tax | FIXED/%BASIC/%GROSS/%CTC/BALANCE_OF_CTC/FORMULA-DSL ⭐; **scheduled/one-time/unit-time-inputs absent (zero code)**; per-component rounding/proration/eligibility/GL-mapping absent | **High** |
| Y2 | Salary revision & **arrears** | Revision arrears **automatic** (effective-from < payout month ⇒ delta payout month mein; ≥1 completed run chahiye, regular run ke baad hi bhejo; postpone/revert/bulk approve; history import Mar 2026), new-joinee arrears (Standard+) | Structure effective-from hai, revision UI/event hai par **arrears/retro delta engine zero code** — backdated increment sirf forward apply hoga | **Critical** |
| Y3 | Run types & pay groups | Regular/bonus/off-cycle/resettlement(F&F bulk) + **pay groups** (multi-run/month, own approvers); **salary withhold**: statutory deductions calculate hote hain, sirf net rokta hai, baad ke run mein release | Monthly regular sirf; unique(tenant,month,year) actually blocks second run; lock/reverse hai ✅ par hold/skip/variance-validation absent; preparer khud approve kar sakta hai (SoD check nahi) | **Critical** |
| Y4 | FBP | Full basket: allocation by employee within limits, windows, lock, proof, restrict-override | **Zero code** (`fbp` grep = 0) | **High** (India CTC buying reason) |
| Y5 | Reimbursements→payroll | Policy categories+limits, receipts, multi-approval, payroll inclusion, tax classification, EV-charging per-unit rates, unclaimed carry-forward quarterly encash | ExpenseClaim basic (single approver, receipt file nahi, category-config/limits/payroll-flag/tax-class absent) | High |
| Y6 | Statutory calc | PF/ESI/PT/LWF/bonus/gratuity auto, state cycles, Kerala special LWF | PF 12/12, ESI 0.75/3.25@21000, PT slabs, bonus/gratuity provision ◐ keen — engine hai. **LWF: code comment khud kehta hai "NO proration, no statutory preset ships, NEEDS-CA-VERIFICATION"** (`PayrollEngineCore.java:102-103`) — Wave-Z doc claim se code alag hai; code jeetta hai | Medium |
| Y6a | **Labour Codes "Wages" ≥50% engine** (Codes in force 21 Nov 2025) | Per-component treatment: **Always Include** / **Conditionally Excluded** (add-back spread karke exactly 50% of *total remuneration* = fixed earnings + employer EPF + employer NPS hit karo) / **Do not include**. PF **aur ESI dono** isi Wages figure par | Sirf ek blunt toggle: `pfBaseWages = max(pfBase, round(0.5 × gross))` (`PayrollEngineCore.java:48-53`), **default preset mein OFF** (`PayrollEngineConfig:96` `Wages50Config(FALSE)`), **ESI par apply hi nahi hota** (line 76-79), per-component conditional classification absent, denominator mein employer EPF/NPS nahi | **High — naya Dec-2026 compliance logic gap** |
| Y6b | **Income Tax Act 2025 renumbering** (from 1 Apr 2026 / TY 2026-27) | Form 16→**130**, 24Q→**138**, 12BB→124, §80C→123, §80D→126, employer NPS §124(2) 14% (new) / 10% (old), rebate §156(2)(a); FY25-26 slabs = TY26-27 (new regime: nil ≤₹4L, std deduction ₹75k, rebate ₹60k ⇒ ≤₹12L zero tax) | Hamare forms/sections abhi purane naam par (Form 16, 24Q, Annexure, Chapter VI-A 80C-style) — FY25-26 ke liye sahi, TY26-27 outputs ke liye rename + slab/section mapping update chahiye | Medium-High (time-bound) |
| Y7 | Statutory **outputs** | Filing-format EPF-ECR/ESIC-return/PT-summary reports, challans (138), Form 130+16+12BA (Part-B TRACES merge + digital sign), deadline reminders | TDS **challan register + reconciliation summary** hai — par **FVU/NSDL filing file generation explicitly not implemented** (`TdsReturnServiceImpl` javadoc); Form 16 backend sirf lifecycle (import→authenticate→publish), **Part-B computation sirf frontend TS mein hai, backend persist nahi karta**, download path-string hai; **PF ECR/ESIC/PT/LWF returns absent, 12BA absent, contractor TDS absent** | **High** (compliance filings product ke bahar) |
| Y8 | PF ceiling currency | **₹25,000 ceiling effective 17 Sep 2026** (Oct 2026 payrolls auto-reflect, migration tool recomputes) | Preset abhi **₹15,000** (`PayrollEngineConfig:52`, `StatutoryPresetsFy:42`) — data hai isliye fix chhota, par Oct-2026 ke baad galat default par chalega | Medium (time-sensitive) |
| Y9 | TDS/declarations | Auto worksheet, POI approvals with attachments mandate, tax-spread choice for bonus, region exemption, projection portal | Annualisation + VI-A engine + verified-proof override ⭐ deep; regime-comparison exposed nahi, POI reminders email nahi (sender absent) | Medium |
| Y10 | Loans/advances | **Record-only model:** disbursement Zoho ke bahar; fixed instalment auto-deduct; interest amortisation nahi — sirf perquisite rate % (₹2L se kam/medical exempt). Pause/resume (scheduled month bhi), manual repay, opening balance import, loan journals, portal self-request (Jan 2026) | **EMI amortisation + interest schedule + in-run recovery allocation hamara Zoho se zyada deep hai ⭐** (Zoho ke paas interest logic evidenced nahi); pause/partial/early-close/opening-import (opening balance Zoho ke paas hai)/salary-advance-alag absent | Medium |
| Y11 | Payslips | Branded PDF templates, signature image, benefit summary, draft-F&F download, WhatsApp delivery | Content/YTD/snapshot hai; `templateId` dead pointer — **branded template entity/PDF/XLSX/watermark absent** | Medium |
| Y12 | Disbursement | Direct deposit **HSBC (Free) / ICICI (Standard) / YES Bank / Axis (Jul 2026 early) / Zoho Payments any-bank (batch ≤200, Oct 2025 early)**, cheque/cash, multi-mode. Named HDFC/SBI file formats official help mein *not evidenced* | Payment sirf **manual record** (paid/failed/skipped per payslip); bank-advice endpoint **JSON summary deta hai (total/count/skipped) — koi bank-format file generator nahi**; run CSV export hai par wo bank file nahi; provider abstraction absent (Razorpay bhi 503 stub, X11 dekho) | High |
| Y13 | Journals/GL | Books sync auto-journals, split benefit accounts, loan journals, COGS/petty-cash | **Zero GL mapping/journal code** — finance posting manual | High (mid-market blocker) |
| Y14 | Contractors | Unified runs (Dec 2025); auto-TDS **§393/194J: 2% Technical / 10% Professional** (None ≤₹50k/yr), optional EPF/ESI, contract-end reminders, People sync (24h/instant), portal payslips | Absent — contractor = employee hack hi rahega | Medium-High (new Zoho moat) |
| Y15 | Payroll reports/tags | 40+ reports free tier se, multi-level reporting tags, Analytics tab | Run ka CSV export hai; register/variance/cost/component/LOP/statutory report set absent, tags absent | High |
| Y16 | Platform extensibility | Custom functions, webhooks, schedulers, validation rules, record locking, custom modules/views | **Webhook outbox emitter hi nahi**, custom functions/schedulers (job queue hai par tenant-configurable nahi) | High |
| Y17 | ESS payroll portal | Payslip/TDS/Form16, declarations, loans, reimbursements, banner, dashboard privacy | ESS me payslips/declarations/loans hain ◐; WhatsApp bot, Zia chat, projection portal absent | Medium |
| Y18 | F&F settlement | Bulk F&F runs, formula in resettlement, customized resettlement payslip, draft download | Exit settlement preview compute karta hai (Wave V closed) ◐; bulk run/payslip-custom absent | Medium |

### 5.3 Platform / cross-cutting

| # | Area | Zoho | Ours | Gap |
|---|---|---|---|---|
| X1 | Workflow engine | Triggers (record/pay-period/date) + actions (alert/field-update/task/webhook/custom-function) + versioning + logs | Approval chains only; trigger engine/event bus absent; conditions fixed criteria; **workflow versioning absent** (existing instances badal sakte hain); ANY_ONE/ALL ab hai ✅ | **Critical (foundation)** |
| X2 | E-mail delivery | SPF/DKIM-authenticated mail, templates, reminders (POI, deadlines) | **Mail sender in-tree exist hi nahi** — invites, password-reset, POI-reminders, notifications sab blocked. (Verify-token delivery isliye out-of-band documented hai) | **Critical** |
| X3 | WhatsApp/SMS/push | Payroll WhatsApp bot (2025-26), People WhatsApp by-department senders | Adapters absent; in-app + SSE notifications sirf | High (India adoption) |
| X4 | Mobile apps | Native iOS/Android (People + Payroll ESS), kiosk, GPS | Responsive web only; GPS/facial/kiosk absent | High |
| X5 | AI | Zia agentic (People: actions via chat; Payroll: Ask Zia portal), Ask Zia analytics, AI questions in LMS | Zero AI surface | Medium-High (2026 table-stakes ban raha hai) |
| X6 | SSO/API tokens | **SAML SSO** Zoho Accounts/Directory se (custom IdP SAML, **AD/LDAP sync**, YubiKey MFA, IP/geo sign-in restrictions), API Essential+ (OAuth, tier-wise daily limits), connected apps | **SSO/OIDC/SAML absent**, API-token management absent, public API keys nahi (internal session API hai) | High (enterprise) |
| X7 | RBAC depth | Role-based + field-level security, masking, custom roles | 8/12 roles (Finance Approver, Learning Admin, Helpdesk Agent, Auditor missing — audit time); ~60 permissions; dept/location/hierarchy scopes absent; **126/241 endpoints par controller-boundary permission argument audit-time absent tha** (baad ke waves ne kaafi controllers gate kiye hain — recount zaroori) | Medium-High |
| X8 | Self-service auth | Forgot-password, invite acceptance | Forgot-password endpoint absent (admin temp-password), invite = temp password + must-change; **TOTP MFA + lockout hamare paas hai** ✅ | Medium |
| X9 | Integrations | 50+ Zoho apps + Slack/Teams/Adobe/Xero/Outlook/Google, People↔Payroll sync with field mapping + error export | Internal ports strong; external sirf Razorpay (billing) + biometric vendor receivers ⭐; accounting/calendar/sign integrations absent | High |
| X10 | Multi-entity/orgs | Har legal entity = alag license/org, clone org | Tenant = ek hi container; legal-entity entity absent (payroll/reporting entity-wise split impossible) | High |
| X11 | Billing/platform-admin | Mature | Plans/subscriptions admin real hai par **Razorpay gateway har method par 503 `PAYMENTS_NOT_CONFIGURED` throw karta hai (fail-closed stub)** — asal payment collection nahi hota; 7-day grace (`SubscriptionPolicyServiceImpl`) aur seat-limit ✅ hain; invoices-with-GST/refunds/dunning/coupons/add-ons/provisioning-history/impersonation absent | Medium-High |
| X12 | Tenant isolation | (internal, unverifiable externally) | RLS FORCE + composite FKs + host-binding tests ⭐ evidence-backed depth | **Hamari strength** |

### 5.4 Jahan hum Zoho se aage / barabar hain (honest strengths)

1. **Biometric protocol depth ⭐ (nuanced)** — ADMS (ZKTeco/eSSL), Matrix, Hikvision ISAPI direct-push receivers vendor formats
   mein + connector tooling. Zoho ka tareeka vendor-agnostic hai: **(a) API-push** (`attendance-bulkimport`, OAuth) ya
   **(b) Tomcat DB-plugin** jo device ki local SQL DB poll karta hai + ID mapping — brand-specific drivers Zoho native nahi,
   partner-built hote hain. Matlab direct-push vendor-protocol par hum aage, "koi bhi device jiska data DB mein aaye" breadth par Zoho ka generic plugin bhi valid hai.
   (Caveat: hamara hardware-verified claim bhi nahi hai — `PROTOCOL_DOCUMENTED` hi sahi status hai.)
2. **Payroll calculation internals ⭐/barabar** — fractional LOP, per-employee divisor override, BALANCE_OF_CTC sequential
   evaluator, component-reference formula DSL (acyclic by construction), immutable calculation snapshot, lock/reverse with
   loan-recovery revert, in-due-order loan allocation within payslip budget. Zoho ke paas bhi formulas hain lekin
   unit/time/scheduled breadth unke paas zyada; core determinism hamari documented-oracle (43800/67800 nets) par hai.
3. **Tenant isolation evidence** — RLS + composite FK + host-binding + spoof-proof identity boundary, tested on live PG16.
4. **Approval topology (new)** — ANY_ONE/ALL parallel levels with "siblings cannot outrun earlier level" rule.
   Zoho **People** approvals mein parallel any/all branches *confirm nahi hue* (sequential multi-level ≤10 levels hi evidenced hai) — is ek axis par hum aage hain. (Zoho Payroll ke custom approvals mein Auto-Approve/Reject branches hain, wo alag surface hai.)
5. **Confidential-case permission** — need-to-know helpdesk path implemented & tested.
6. **Statutory data model** — FY/vendor presets as data + tenant overlay (Zoho-model verified), effective-dated rule
   resolution, no hard-coded rates in engine path; senior + special-rate income wired.

---

## 6. Ranked gaps (business impact × effort)

| Rank | Gap | Kyun critical | Effort |
|---|---|---|---|
| 1 | **Arrears/retro engine + run types (off-cycle/bonus/F&F) + pay groups** | Bina iske salary revision, bonus, F&F alag run, multi-location staggered payroll — sab impossible. Zero code aaj. | L |
| 2 | **Workflow trigger/action engine + webhook outbox + e-mail sender** | Har module hardcoded hai; bina mail ke invite/reset/reminders/advisories dead. Ye foundation hai jiske bina Zoho-platform parity impossible. | L |
| 3 | **Custom fields/forms builder (+ field masking)** | Zoho ka sabse bada platform moat; enterprise buyers tenant-defined fields maangte hain. Hamara schema fixed hai. | L |
| 4 | **Timesheets module (0%)** | Consulting/services customers, billability, OT reconciliation block. | M–L |
| 5 | **LMS module (0%)** | Compliance training (POSH/safety) legal requirement; Enterprise-tier parity. | L |
| 6 | **FBP + reimbursement policy/payroll-inclusion + GL journals** | Indian CTC structuring + finance posting = mid-market buying reasons. Teeno zero/patle. | M each |
| 7 | **Statutory filing outputs** (PF ECR/ESIC/PT/LWF returns, 12BA, contractor 194C/J) + **PF ceiling ₹25k preset** | Filings abhi bhi product ke bahar; ceiling purana default Oct-2026 se galat deduction dega. | M (ceiling: S) |
| 8 | **Leave/attendance policy layers** (eligibility, sandwich, encash rules, half-day, auto-checkout, geo/IP, roster patterns, period lock) | Daily HR friction + payroll accuracy retro-edits par nirbhar. | M |
| 9 | **Performance depth** (360, calibration/normalization, templates, PIP) + **OKR service** + hike→compensation linkage | Enterprise appraisal cycles model hi nahi hote. | M–L |
| 10 | **Offer/onboarding portal + e-sign** & **ATS pipeline/offers** | Hiring trail "hiredAt" par khatam ho jata hai; Zoho 2026 ka active surface yahi hai. | M |
| 11 | **Reports builder + payroll report set + reporting tags** | Decisions data par hote hain; 6 fixed reports se enterprise nahi bachta. | M |
| 12 | **WhatsApp channel + native mobile + SSO/API-tokens** | India mein WhatsApp-first expectations; enterprise SSO gate. | M |
| 13 | **AI assistant (Zia-class)** | 2026 mein Zoho ka headline surface; abhi early-access stage par hai isliye urgency medium, direction clear. | L |
| 14 | **Legal entities / grades / cost centres / effective-dated history / rehire episodes** | Enterprise org-design aur as-of reporting ka base. | M |

## 7. Pricing positioning (Dec 2026, for context)

- **Zoho People (India):** Free ≤5 users (**Free mein bhi webhooks + Zia bot + EE basic forms** — webhook outbox hamare paas zero hai); Essential ₹48, Professional ₹96, Premium ₹144, Enterprise ₹192 per user/month
  (annual billing, +GST). Attendance Professional se, performance Premium se, helpdesk/LMS Enterprise se — **tier-gating
  hi Zoho ka upgrade pressure hai**, aur wahi hamara opening hai: agar hum attendance+performance+helpdesk base tier mein
  dein (depth ke saath), to mid-market pitch strong hai. **API:** Essential+ se 5,000 calls/day → 10k/15k/25k tiers par;
  **custom forms quota** 1/2/3/5 per 10 users tier-wise. US lineup alag hai (Workforce/Talent) — India pricing upar wali hai.
- **Zoho Payroll (India):** Free ≤10 employees (arrears + payslip templates + 40+ reports Free mein — generous);
  Standard ₹1,000/org/yr (25 incl.), Professional ₹3,000 (50 incl., bonus/off-cycle yahan se), Premium ₹4,000
  (50 incl., custom functions/webhooks yahan se). **Custom components Standard se, scheduled/formula-advanced
  Professional se** — matlab hamara formula-DSL depth agar hum included dein to Standard/Professional buyers ke liye
  wedge hai, par run-types/FBP unke paas hain jo hamare paas nahi.
- WorkZenHR ki taraf se koi published per-seat list is repo mein nahi mili — pricing parity ka claim maine nahi banaya.

## 8. Suggested sequence (agar roadmap banana hai)

**Phase A (payroll sellable banane ke liye):** PF ₹25k preset + filing outputs (ECR/ESIC/PT/LWF) + arrears engine +
off-cycle/bonus/F&F run types + salary-hold/skip + FBP lite + GL journal mapping + branded payslip PDF templates.
**Phase B (platform foundation):** e-mail sender (real SMTP adapter) → webhook outbox → workflow triggers/actions →
custom fields/forms engine → SSO (OIDC) + API tokens.
**Phase C (People depth):** leave/attendance policy layers → timesheets → performance 360/calibration/OKR →
offer portal + e-sign → LMS → reports builder → WhatsApp → mobile → AI assistant.

## 8A. Small → Enterprise design principle (product direction, Dec 2026)

**Rule: zero-config defaults chhoti company ke liye, additive depth enterprise ke liye.**
Koi bhi feature aisa nahi hona chahiye jo chhoti company ko heavy configuration par majboor kare, aur koi bhi small-default
enterprise ki depth ko block nahi karna chahiye. Har module mein do layers hain:

| Area | Small (≤50 employees, zero/minimal config) | Enterprise (multi-entity, staggered, audited) |
|---|---|---|
| Setup | Seeded defaults par turant start: 1 default shift, standard leave types, pre-defined salary components, FY preset auto | Setup wizard, custom entities/locations/policies import, prior-payroll import |
| Shifts/attendance | Ek default shift, web punch, single approver correction | Roster patterns, group assignment, eligibility rules, geo/IP, period lock, auto-checkout policies |
| Leave | 3-4 standard types seed, simple approve | Eligibility matrix, sandwich/blackout/encash rules, multi-level chains, delegation |
| Lifecycle | Ek simple onboarding checklist + ek exit flow | Preboarding portal, offer approvals/e-sign, per-type exit flows, clearances, TAT/SLA |
| Payroll | Ek monthly run, preset statutory, basic components, CSV advice | Pay groups, arrears, off-cycle/bonus runs, maker-checker, salary hold, FBP, GL journals, multiple bank payouts, filing files |
| Approvals | Single approver (manager) | Multi-level criteria routing, ANY_ONE/ALL, escalation/TAT, audit |
| Permissions | 3-4 ready roles (Owner/HR/Employee) | Custom roles, field-level masking, department/entity scopes, SSO/SAML, API tokens |
| Reports | Built-in fixed reports + CSV | Custom builder, scheduled delivery, tags, analytics |
| Scale | Synchronous compute fine (≤500 employees) | Async queue compute, multi-run/month, reporting-tag consolidation |

**Plan-tier mapping (suggestion — existing billing plans/modules/seats par map hoga, pricing user decide karega):**
- **Starter:** core HR CRUD + org + basic attendance/shift + leave ledger + monthly payroll + statutory presets + payslips. Abhi ke code ka zyada hissa yahin aata hai.
- **Growth:** + policy layers (leave/attendance), lifecycle offers/preboarding, performance basic, maker-checker, run-types (off-cycle/bonus), statutory filing outputs, notifications/email.
- **Enterprise:** + custom fields/forms + workflow triggers/webhooks, FBP + GL journals, pay groups, arrears depth, SSO/SAML + API tokens/limits, custom reports/analytics, SLA support, async large-run compute.

**Is principle ke do non-negotiables jo aaj gap hain:**
1. *Small ke liye:* **setup wizard + seeded defaults abhi nahi hain** (provisioning tenant banata hai, policies/shifts/leave-types seed nahi karta) —
   chhoti company ko pehla din khaali system milega. Ye onboarding friction hai, feature se pehle fix hona chahiye.
2. *Enterprise ke liye:* SSO/SAML, maker-checker (SoD), async payroll compute (500+ employees ke liye queue policy kabhi port nahi hui),
   complete audit trail — ye deals gate karte hain chahe chhoti company ko kabhi na chahiye hon.

Har naye feature ki acceptance is principle par hogi: **default behavior bina config ke sahi ho (small), depth config se mile (enterprise),
aur depth kabhi basic flow ko slow/block na kare.**

## 9. Caveats

- Zoho ki kuch depths (internal isolation, exact report list, Deluge limits) official public pages par fully visible
  nahi — unpar maine "claimed" behavior ko fact nahi likha. Plan-gating secondary sources (Nov–Dec 2026 checked) +
  official pricing/features/whats-new pages se cross-verified hai; People pricing official URL is session mein fetch
  par 404 aaya, isliye ₹ amounts ko "checked Nov 2026 secondary" samajhna.
- Hamari taraf ka audit 2026-12-10 ka hai; uske baad TASKS mein closed items (ANY_ONE/ALL approvals, confidential
  helpdesk, seat-limit, fractional LOP, divisor override, lock/reverse, F&F preview, CSV exports) ko maine audit ke
  purane ✗ se upar update kiya hai jahan TASKS evidence tha. LWF discrepancy **resolve**: live code comment
  (`PayrollEngineCore.java:102-103`) kehta hai no preset ships / NEEDS-CA-VERIFICATION — code jeetta hai, Wave-Z doc claim over-stated tha.
- Features jo code mein hain par UI wiring incomplete hai (kuch Wave AC/AD fields) unhe ✅ nahi, ◐ rakha hai.

## 10A. Deep-logic addendum — subagent-verified details (Dec 2026)

### Payroll (India) — naye confirmed points
- **Labour Codes transition (3 overlapping regime changes):** (1) 4 Labour Codes in force 21 Nov 2025 (uniform wages ≥50%),
  (2) Income Tax Act 2025 from 1 Apr 2026 (renumbering — Y6b dekho), (3) EPF ceiling ₹25k from 17 Sep 2026.
  Zoho teeno ke liye product logic update kar chuka hai; hum teeno par partially peeche hain (wages50 default OFF, forms purane naam, ceiling ₹15k).
- **Component taxonomy:** Earnings / Benefits (pre-tax) / Deductions (post-tax) / Reimbursements + one-time **Correction**
  components (associated component edit sirf Name/Amount — naye employees par apply). Same-type caps (Basic/HRA/Conveyance ≤5).
- **Pay schedule basis:** actual days-in-month *ya* fixed days (e.g. 28) — hamare divisor modes (ACTUAL/FIXED_26/FIXED_30 + per-employee override)
  is axis par **barabar/strong** hain. India edition monthly-centric hai; weekly/biweekly India mein *not evidenced* (US edition mein hai).
- **Approvals (payroll):** Simple (1 approver) / Multi-Level (unlimited sequential) / Custom criteria routing (payroll type,
  pay date, period, working days, created-by; revisions ke liye CTC/% change) + **Auto-Approve/Auto-Reject branches** + priority.
  Hamare paas run approval single permission gate hai — criteria-routing absent.
- **People→Payroll sync one-way hai** (People master, Payroll subscriber; sync on = Payroll mein employee add band; built-in
  Leave&Attendance (Premium) ke saath **mutually exclusive**). LOP push pay-period match par hi hota hai.
- **API (Payroll):** OAuth, plan-wise daily limits Free 1,000 / Standard 2,000 / Professional 5,000 / Premium 10,000; 100/min.
  Hamare paas public API keys/token management absent (X6).
- **Gratuity discrepancy flag:** product help = 5 years service; Academy (Nov 2026) = fixed-term 1 year post-Code. Zoho product
  law se peeche ho sakta hai — quote karne se pehle confirm. Hamari gratuity provision bhi 5-yr model par hi hai isliye ye gap shared hai, Zoho-favouring nahi.
- **ESI base discrepancy:** Zoho help mein Gross vs Basic+DA vs Wages — newest note (Wages) govern karta hai. Hamara ESI abhi bhi
  `esiBase` (component-flag sum) par hai, wages50 ESI par apply nahi (Y6a).

### People — naye confirmed deep points
- **Users vs Employee Profiles:** bina-login records (temp/contract/security staff) — biometric/kiosk punch kar sakte hain,
  web/mobile check-in nahi. Paid add-on. Hamare paas aisa non-login worker concept evidenced nahi.
- **Dual reporting** (do managers) + **time-boxed delegation** (approval responsibility handover timeframe ke liye) —
  hamari `managerId` single hai; dotted/dual/delegation audit mein bhi missing the.
- **Multi-entity Free plan se hi:** entities → business units → divisions → departments/designations/locations/streams;
  Employee ID auto-generation entity/location/dept/prefix parameters se.
- **HR Process (transfers):** dept/designation/location/type/manager transitions configured process se; approval par record
  **effective-dated auto-update + career history** mein reflect; follow-up email (Jun 2026) + checklist (Sep 2026).
  Hamara `patchEmployee` history nahi likhta (audit §3.2) — ye P2 gap ko aur concrete karta hai.
- **Attendance engine depth (P6/P8 ko deepen karta hai):** Strict mode (fixed half/full hours; 7h worked of 8h = ½ present +
  ½ absent + 1h deviation; 10h = full + 2h OT), Lenient mode, total-hours = first→last *ya* every-pair sum, round-off buffer
  (7h55m → 8h), max-hours cap, shift margin, **specific-policy priority: User > Employment Type > Department > Designation >
  Shift > General**, grace breach par **0.25/0.5/1 day leave-type deduction** (deviation count per week/month/pay-period,
  multiples par), Office-In vs Remote-In classification, Present-by-Default, hourly permission. Hamara engine ek punch-pair
  + late/OT minutes tak hai — policy *engine* hi dusri cheez hai.
- **Biometric (P6 nuance):** Zoho = API bulkimport (OAuth, throttle 10/min) *ya* Tomcat plugin local SQL DB poll + ID mapping;
  native eSSL/ZKTeco drivers nahi. Hamara direct-push (ADMS/Matrix/Hikvision) iske opposite direction mein deep hai — dono valid,
  alag coverage shapes (strength #1 updated).
- **Leave exceed-balance behaviours:** block / allow-negative / future-credit adjust (capped at annual entitlement) / LOP;
  deductible-holidays option; per-employee policy override + Rerun Policy; clubbing restrictions; document-mandatory beyond N days.
  Hamare paas inme se zyada absent (P9).
- **Forms Builder depth (P1/X3 ko deepen):** drag-drop, **tabular sections** (repeating rows — education/dependants ke liye),
  multi-page layouts, **Lookup fields** (cross-form references), **Formula fields** (numeric/date, recalc on change),
  form rules (condition → show/hide/mandatory), Deluge submit-validation, custom buttons (field-update/mail/checklist/widget).
  **Masking defaults:** PAN/Aadhaar/UAN/SSN masking *disable nahi hoti*; custom fields par optional masking + **AES-256 field
  encryption**; partial masking ≤8 chars. Hamare paas forms engine hi nahi.
- **Security model (X6/X7 ko deepen):** per-service record scopes (**No/My/Reportee(s)/My+Reportees/All**), per-field +
  tabular-section permissions, import/export permissions, **Service Administrators (Settings vs Data split per service)**,
  SAML via Zoho Directory + AD/LDAP sync, MFA modes incl. YubiKey, AES-256 at rest (KMS-wrapped DEK), documents encrypted by default.
  Hamara model module-level permissions + self/team scopes tak hai.
- **Approvals (People):** sequential ≤10 levels evidenced; criteria-scoped routing (e.g. Casual ≥3 days specific designation ⇒ escalate),
  approver sources (Reporting-To/Dept-Head/Role/specific/Form-Field/employee-chosen), Auto-Approve/Reject, TAT + breach action,
  reminders, forwarding (default OFF system forms par). **Parallel any/all People mein confirm nahi** (§5.4 #4 updated).
- **Workflows:** triggers = record create/edit/delete/approve/reject + date-based (DOB/DOJ/confirmation/relieving);
  actions = email/field-update (cross-form bhi)/checklist/webhook/custom-function/e-sign; **webhooks Free plan mein bhi hain**
  (delivery logs + redo). Hamare paas onset: trigger engine zero (X1 critical aur solid hota hai).
- **Exit access-revocation nuance:** Zoho mein revocation clearance/checklist task hai — native IdP deprovision connector
  *confirm nahi* hua. Hamara session-revoke-on-exit is ek point par **zyada native** hai. (Strength list mein note karne layak.)
- **Offline mobile check-in NOT confirmed** Zoho ke liye bhi (Kiosk ko internet chahiye) — mobile gap claim sirf native app/
  GPS/facial breadth par hai, offline par nahi.
- **Timesheet billing push:** approved timesheets → Books/Invoice/QuickBooks invoices; job scheduling bulk import/export;
  scheduler auto-send. P10 gap aur concrete.
- **Performance normalization:** forced distribution (e.g. Outstanding 10/Excellent 20/Satisfactory 40/NI 20/Unsatisfactory 10)
  + mandatory reason + **reviewer acknowledgement** (accept/reject normalized rating, Jun 2026); appraisal cycle = multiple
  dated windows (self/review/normalization) reminders ke saath. P11 deepen.

### Code-audit verified corrections (3rd subagent, code-first counts)

- **Maker-checker absent — file evidence:** `PayrollRunServiceImpl.approvePayrollRun` processedBy vs approver compare hi nahi karta;
  `PAYROLL_ADMIN` role ke paas `payroll:process` **aur** `payroll:approve` dono hain (`TenantPermissions.java:56-58`) — preparer apna run approve kar sakta hai. Y3 gap confirmed.
- **Overtime pay = zero:** attendance `overtimeMinutes` compute karta hai par payroll module mein `overtime` grep = **0 matches** —
  OT kabhi salary mein enter nahi hota. Zoho ke paas hour-based formula OT earnings hain. (Meri pehli report mein ye miss tha.)
- **Statutory bonus = minimum-rate monthly accrual only:** eligible wage ≤₹21,000 ⇒ `min(wage, ₹7,000) × paidRatio × 8.33%`;
  config ka 20% max rate core kabhi use nahi karta; yearly bonus payout logic absent.
- **Gratuity = provision only:** `round(basic × 4.81%)` provision; 15-days-per-year **payout formula kahin nahi**, F&F mein gratuity line absent.
- **PT state selection per-employee nahi:** presets sirf 8 states (MH/KA/GJ/AP/TS/DL/UP/HR); Employee par **work-state field hi nahi** —
  PT slab rule-pack data se tenant choose karta hai, employee ki work-location state se auto nahi hota jaisa Zoho mein hota hai.
- **ACTUAL divisor holidays feed nahi hota:** `PayrollRunServiceImpl` working-days calc ko `List.of()` holidays pass karta hai aur
  weekly-off Sunday-only default hai — tenant ki configured holidays/weekly-off divisor mein reflect nahi hote. (Logic-depth bug class.)
- **`BENEFIT/REIMBURSEMENT/INFO` component categories payroll engine mein no-op hain** (`PayrollEngineEarnings.java:98`) —
  FBP/reimbursement engine integration ka zero hona code level par bhi confirmed.
- **Contract-only modules:** `marketing/` (3 interfaces, 0 impl, 0 controllers — live surfaces billing/recruitment/platformadmin
  mein hain) aur `tenantworkspace` backend (`WorkspaceNavigationService` interface only; nav frontend TS + role-gate).
  "20 modules" mein 2 package-level shells hain — module count claim karte waqt ye note zaroor.
- **Honest-stub discipline (strength):** `UnsupportedOperationException` backend mein **zero**; asal 501 refusals sirf 4 sites par
  (malformed rule JSON, 2× tenant-name port absent, local-storage presigned). Purane "not yet implemented" throws (shift assign,
  leave team scope, F&F preview, candidate hire, §3.8H gate) saare closed hain. Matlab hamari gaps *chhupayi hui* nahi hain — documented hain.
- **Doc-staleness warning (important):** `PRD.md`, `PAYROLL_ENGINE.md` §1-2, `HR_WORKFLOWS.md`, `INTEGRATIONS.md`, `payroll.md` Wave-G
  status aur `README` abhi bhi contract-only/501-gate era describe karte hain — ye superseded hain. Live truth = TASKS Waves H–BI + code.
  Isi liye is report ne un docs ke DONE/501 claims ko evidence nahi mana.
- **Absent tables = gaps ki list:** koi `timesheet/project`, `lms/course/enrollment`, `offer`, `custom_field`,
  `legal_entity/cost_centre/grade`, `document_version`, `invoice`, `webhook/outbox`, `payslip_template`, `journal_entry` table nahi hai (75 tables verified).
- **Permissions recount:** ~192 controller gate calls hain ab; audit ka 115/241 wala number Wave-J–Q sweeps se pehle ka tha —
  phir bhi core endpoints ka ek hissa session+service checks par nirbhar hai, controller-boundary permission argument nahi rakhta (X7).
- **Documents storage depth:** sirf `LocalDocumentStorageService` hai — **S3 driver/AWS SDK pom mein absent**; presigned URLs local driver par 501 by design.

## 10. Sources

Zoho (live fetched Dec 2026): zoho.com/people/features.html · zoho.com/people/whats-new.html ·
zoho.com/people/attendance-management-system.html · zoho.com/people/leave-management-system.html ·
zoho.com/people/performance-management-system.html · zoho.com/people/zia.html ·
zoho.com/in/payroll/features/ · zoho.com/in/payroll/pricing/ · zoho.com/in/payroll/features/statutory-compliance/ ·
zoho.com/in/payroll/whats-new/ · help.zoho.com community "Payroll Product Updates H1 2026 / Q3 FY2026" ·
blog: Pay Groups (Jul 2026), Contractor Payroll (Dec 2025).
WorkZenHR: `docs/TASKS.md` · `docs/reports/MODULE_GAP_AUDIT.md` · `docs/domain/PAYROLL_ENGINE.md` ·
`backend/.../payroll/calculators/StatutoryPresetsFy.java` · `PayrollEngineConfig.java` · backend grep
(`arrear|fbp|payGroup` = 0 matches in `backend/src/main/java`).
