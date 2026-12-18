# UX Flow Critique — WorkZen HR

Date: 2026-12-10 · Journeys: 8 · Catalog: `docs/ux-paths/catalog.md`

## Run Summary

| Metric | Value |
|--------|-------|
| Journeys critiqued | 8 core journeys |
| Evidence source | **Code-grounded** (components, dialogs, gates, route table). Live screenshot pass was attempted and **blocked** — see "Environment blockers". |
| Verdicts | 0 minimal, 5 acceptable, 3 convoluted (2026-12-10 pass; journey 5 re-verified 2026-12-18) |
| Screenshots | none (no running build) |

**Honesty note:** every step count below is derived from the actual component tree and page structure, not from a
rendered page. Claims that a live pass would confirm or refute are marked **(live check)**.

## Environment blockers and fixes

| # | Blocker | Status |
|---|---|---|
| 1 | Corrupted `next` install (1,727 NUL bytes in `helpers.js`, modules missing) | **Fixed** — reinstalled `next@16.5.1` + `nanoid` |
| 2 | Dev server 500s on every page under Node 27 (`rawHeaders.hasOwnProperty`) — app declares `node >=20 <27` | **Fixed** — portable Node 22.24.0 in `.audit/tools/`, no system change; `next dev` now serves 200 |
| 3 | `POST /api/v1/auth/signup` refuses (`Self-serve signup provisioning is not yet available`) | Open — tenants still created platform-side |
| 4 | `SessionPayloads.tenantInfo()` returned all-null workspace block | **Fixed** — `TenantSessionInfoService` + `TenantDirectoryPort.status`; `/auth/me` now returns name, slug, brand, status, plan, trial, features |
| 5 | `planModules` hardcoded `List.of()`, hiding 7 top-level modules for every tenant | **Fixed** — `TenantEntitlementPort.planModules` + billing adapter; `/auth/me` returns 21 modules incl. attendance/leave/payroll/recruitment/performance/documents/reports |
| 6 | `GET /api/v1/auth/workspace?slug=` refused (`Workspace lookup is not yet available`) — the tenant login page could never identify its workspace | **Fixed** — `TenantDirectoryPort.findBySlug` + real 200 with name/brand |
| 7 | Client crash on the login page: `parseHex(undefined).trim()` when a workspace has no brand colour | **Fixed** — null-safe `parseHex`; the login form now renders |
| 8 | Two clean-build compile breaks (ambiguous `null` overloads in `ExitServiceImpl`, `PayrollEngineConfig` path) | **Fixed** — explicit casts |

**Still blocking the screenshot pass:** the tenant login form does not issue its `POST /api/v1/auth/login` when driven
by synthetic input (React-controlled fields keep empty state), so the browser walk cannot get past `/login`, and
`/dashboard` bounces back to `/login`. The API itself is proven end-to-end from inside the page (`fetch` login
returns 200 and sets the session cookie). Also note the branch is being edited concurrently: migrations V11–V16
(approval step mode, webhook outbox, shift management, lifecycle offers, employee org core, leave policy) and
`OfferServiceImpl` appeared during this session, so the tree moves under a live run.

Verified after the fixes (live backend, seeded tenant `acme` / OWNER session):

```
name: Acme Industries Pvt. Ltd. | slug: acme | plan: Business | status: ACTIVE | brand: #10b981
features: [attendance, leave, payroll, recruitment, performance, documents, reports]
planModules: 21 -> [attendance, leave, payroll, recruitment, performance, documents, reports]
```

Targeted tests: 59 run / 0 failures (`AuthServiceImplTest` 30, `SessionServiceImplTest` 6,
`BillingDirectorySearchTest` 7, `ModuleCatalogAndPolicyTest` 11, `TenantDirectoryAdapterTest` 5).

## Friction Scorecard

| # | Journey | Steps (actual / ideal) | Needless decisions | Re-entry | Dead ends | Verdict |
|---|---|---|---|---|---|---|
| 1 | Owner creates a workspace and starts | 8 / 5 | 2 (plan card, industry/size before value is shown) | 1 (slug re-typed after a collision) | 1 (empty dashboard, no next step) | **convoluted** → re-verified 5/5, see below |
| 2 | Employee punches in, then applies for leave | 6 / 4 | 0 | 2 (dates re-entered in Leave; employee picked again if HR acts) | 1 (ESS is read-only for leave) | acceptable |
| 3 | Manager clears the approvals queue | 4 / 2 | 1 (which of three queues) | 0 | 0 | acceptable |
| 4 | HR adds a joiner with a login | 7 / 4 | 3 (employment type, create-login toggle, salary section) | 2 (name/email duplicated in the login section) | 0 | **convoluted** |
| 5 | HR runs and pays payroll | 9 / 7 → **7 / 7** (re-verified 2026-12-18) | 0 | 0 | 0 | **acceptable** (was convoluted) |
| 6 | Recruiter hires a candidate into onboarding | 6 / 4 | 1 (hire from pipeline vs employee form) | 2 (name/email carried but department/manager re-chosen) | 1 (no offer record between "hired" and "employee") | acceptable |
| 7 | Employee gets a payslip and files tax proofs | 5 / 3 | 1 (which payslip surface) | 0 | 1 (ESS has no proofs entry; must go to Payroll) | acceptable |
| 8 | Operator creates and later suspends a tenant | 5 / 4 | 0 | 1 (owner details typed, then temp password copied by hand) | 1 (no provisioning history after a partial failure) | acceptable |

## Take-away pass (per journey, what could go)

1. **Signup**: the plan card and industry/size block are decisions taken before the user has seen the product
   do anything. Slug auto-derivation already works — the collision case is what makes it feel long.
2. **Punch + leave**: the ESS card is genuinely minimal (one button). The friction is the *hand-off*: after
   seeing a balance in ESS the user must navigate to Leave; nothing on the card opens the apply dialog.
3. **Approvals**: the decision itself is two clicks. The cost is choosing among three queues
   (dashboard card, module tab, Approvals module) — see Redundancy.
4. **Add employee**: one dialog carries identity, employment, salary and login. Required fields are not
   staged, so a user adding "just a person" meets payroll fields they cannot answer.
5. **Payroll**: the run detail is a wall of actions (submit / approve / recalculate / cancel / mark paid / lock /
   reverse / five export formats) with no state-driven affordance showing *the next* action.
   **Re-verified 2026-12-18 (issue #106):** one primary CTA per state, secondary actions in an overflow,
   pre-flight checks auto-open before submit/approve, and LOP is bulk-editable/importable.
6. **Hire → onboarding**: "Also create employee record" is a checkbox-shaped decision hiding a second
   creation flow with different validation.
7. **Payslip + proofs**: payslips are reachable from two places, tax proofs from one; an employee looking for
   "my tax documents" has to know Payroll is where that lives.
8. **Platform console**: operator-driven tenant creation ends with a temp password that must be copied by
   hand — there is no invite, and no provisioning record to check afterwards.

## Redundancy Map

### Duplicate paths (same goal, several routes)
| Goal | Routes | Recommendation |
|---|---|---|
| Decide a leave request | Dashboard pending card · Leave → Approvals · Approvals → My approvals | Keep Approvals as canonical; make the other two deep-link into it |
| Decide an expense | Expenses → All claims · Approvals → My approvals | Same treatment |
| Create an employee | Employees → Add · CSV import · Recruitment → "Also create employee record" | Keep all three, but share one form/validation contract |
| View a payslip | Payroll → My payslips · My Workspace payslips card | One component, two mount points |
| Upload a document | Documents page · employee detail → Upload document | Keep both; employee detail should prefill the employee |
| Search | Command palette · `/app/search` | Palette for navigation, page for results — say so in the UI |
| Correct a punch | Employee request · HR-created correction | One queue (already true); expose the employee route in ESS |
| Exit an employee | Employee status action · Onboarding & Exit → initiate exit | Status action should hand off to the exit flow |

### Duplicate information
Headcount (dashboard KPI + dashboard chart + Reports), leave balance (ESS card + Leave tab + apply dialog),
attendance today (ESS card + Today board + My attendance + payroll LOP input), net pay (payslip modal + ESS card
+ payroll report), tenant identity (sidebar header + Settings branding + platform tenant detail),
pending approval counts (dashboard card vs Approvals module).

### Overlapping features
Announcement vs Poll (both audience-targeted broadcasts), Lifecycle tasks vs Approvals steps (two "assigned work"
models), Documents vs Letters (both store employee files), Expenses vs payroll reimbursements (one money flow,
no link).

### Hierarchy & IA
"Workplace" holds seven unrelated items (announcements, documents, assets, letters, helpdesk, polls,
notifications) — the least coherent group and the largest. Payroll mixes company configuration (rules,
structures) with employee data (tax profiles, payslips). One concept, three names: Lifecycle / Onboarding & Exit /
Exits.

## Simplification Proposals (ranked)

### 1. Make the sidebar honest about plan modules
- **Now**: `planModules` is always empty, so seven feature-gated destinations never render — the product looks
  like it has no attendance, leave, payroll, recruitment, performance, documents or reports.
- **Proposed**: resolve entitled modules from the subscription snapshot in the session payload; hide an item only
  when the tenant is genuinely not entitled, and show an upsell affordance when it is.
- **Saves**: not a step — it restores seven journeys that are currently dead ends.
- **Effort**: S (one port already exists; the call is stubbed with a comment).
- **Evidence**: `AuthServiceImpl:159`, `SessionServiceImpl:73`, `TenantApp.tsx` nav filter.

### 2. Replace the post-signup empty dashboard with a setup checklist
- **Now**: after the forced password change, the owner lands on a dashboard of zeros with no next step
  (journey 1, dead end).
- **Proposed**: a dismissible checklist: org units → shifts/holidays → leave types → import employees →
  salary structures. Each row links to the existing screen and ticks itself from data.
- **Saves**: ~3 dead-end detours and the "what now?" support ticket in journey 1.
- **Effort**: M. **Evidence**: `DashboardPage.tsx` (no onboarding branch), STORY-095.

### 3. One approvals surface
- **Now**: three queues to the same decisions; dashboard and module tabs each render their own list
  (journeys 3, and the leave/expense halves of 2 and 5).
- **Proposed**: Approvals owns the queue; dashboard shows a count that navigates there; module tabs render the
  same component filtered by module.
- **Saves**: 1 decision per session ("where do I go?") and two list implementations.
- **Effort**: M. **Evidence**: `PendingLeavesCard`, `LeaveApprovals`, `ApprovalsPage`, `ExpenseClaimController` gates.

### 4. Stage the person form: identity first, payroll later
- **Now**: one dialog asks identity, employment, salary and login at once; employment type / create-login /
  salary are decisions an HR user cannot always answer at that moment (journey 4).
- **Proposed**: two-step dialog (Who → Employment), with salary/login deferred to the employee detail as tasks.
- **Saves**: 3 needless decisions and 2 re-entries at creation time.
- **Evidence**: `EmployeeFormDialog.tsx`, `EmployeeFormSections.tsx`, `EmployeeFormSalaryLoginSections.tsx`.

### 5. Add a payroll pre-flight panel and a state-driven primary action
- **Now**: nine action buttons always visible; missing bank/PAN/attendance is discovered at payment time
  (journey 5, two dead ends).
- **Proposed**: one primary button reflecting the run state (Submit → Approve → Record payment → Lock) plus a
  "Checks" panel listing blocked employees before approval.
- **Saves**: the reverse-and-redo loop (≈6 steps) when a run is approved with bad data.
- **Effort**: M. **Evidence**: `PayrollRunDetail.tsx` action set, `PayrollRunServiceImpl` (no validation report).
- **Shipped (2026-12-18, issue #106)**: `PayrollRunActions` (one primary CTA + overflow), auto-opening
  pre-flight checks with jump-to-fix, variance panel, per-employee hold at payment and negative-net consent in
  the approval dialog. Still open: the validation report does not flag employees with **no salary structure**
  (they never receive a payslip, so they cannot appear in a per-payslip report).

### 6. Put self-service links where the data already is
- **Now**: ESS shows balances, payslips and attendance but offers no action to apply, correct or download
  documents (journey 2 and 7).
- **Proposed**: each ESS card gets its primary action inline (Apply leave, Request correction, Open payslip).
- **Saves**: 1 navigation per task, and removes the "where do I do this?" pause.
- **Effort**: S. **Evidence**: `EssPage.tsx`, `EssBalancesCard`, `EssCheckInCard`, `EssPayslipsCard`.

### 7. Say why something is missing
- **Now**: a permission-hidden item and a plan-hidden item are indistinguishable; the employee probing
  permissions sees an empty/404 page (STORY-097).
- **Proposed**: an access-denied state naming the missing permission or plan, with "ask your admin".
- **Saves**: support load; makes blockers 4–5 diagnosable by the user instead of the developer.
- **Effort**: S. **Evidence**: `RoleGate.tsx`, `TenantApp` nav filter, `NotFoundPage` fallback.

## Already Minimal

- **Punch in/out** (`EssCheckInCard`): one button, live timer, no confirmation. Do not add steps.
- **Document download**: one action, server-checked, streamed. Nothing to simplify.
- **Leave decision dialog**: approve/reject + note. Keep it.
- **Command palette**: single input, permission-filtered. Leave as is.

## What a screenshot pass would add

1. Whether the seven hidden modules are the *only* reason the shell looks empty (blockers 4–5).
2. Visual weight of the payroll action row (my proposal 5 assumes all actions look equally prominent).
3. Whether the empty-state copy on new-tenant screens reads as help or as noise.
4. Real timings for the 60-second attendance refresh interrupting a selection.

To unblock: install Node 22 LTS (the frontend requires `>=20 <27`) and re-run `next dev`; the backend, PostgreSQL
and Redis stacks are already up and a tenant + owner session is seeded.

## Re-verification 2026-12-18 — journey 5 (issue #106)

Journey 5 was re-walked against the component tree after the payroll cockpit change
(`PayrollRunDetail`, `PayrollRunActions`, `PayrollRunValidation`, `PayrollRunVariance`,
`PayrollApproveDialog`, `PayrollLopInputs`, `RecordPaymentDialog`):

| # | Step |
|---|---|
| 1 | Payroll → Runs → open the run |
| 2 | Review the auto-opened pre-flight checks (per-employee blockers with jump-to-fix) |
| 3 | Submit for approval (the one primary CTA) |
| 4 | Approver reviews the variance panel + checks and approves (negative net needs per-employee consent) |
| 5 | Record bank payment (per row: Pay / Hold / Failed) |
| 6 | Mark run paid (primary CTA) |
| 7 | Lock run (primary CTA; every export lives in the overflow) |

**7 steps vs 7 ideal** (was 9 actual). The "which export before which step" decision is gone
(exports are secondary in every state), and LOP re-entry is replaced by inline edit + bulk import.
Not re-verified with a live screenshot pass: the same login-automation blocker as the original run applies.
Residual gap: employees with no salary structure never get a payslip, so the validation report cannot flag
them (documented in `docs/modules/payroll.md`).
## Re-verification (2026-12-18, issue #107)

Code-grounded re-run of journey 1 after the first-run changes below. It is still **not** a live screenshot pass
(the same environment blocker applies), so every claim is derived from the component tree.

| # | Journey | Steps (actual / ideal) | Needless decisions | Re-entry | Dead ends | Verdict |
|---|---|---|---|---|---|---|
| 1 | Owner creates a workspace and starts | **5 / 5** | **0** (was 2) | **0** (was 1) | **0** (was 1) | **acceptable** (was convoluted) |

Steps now:

1. Open `/signup` from the pricing page or the login page.
2. Name the workspace: organization name + auto-derived slug (availability shown inline).
3. Create the owner account: full name, work email, password, confirm → submit.
4. Sign in on the workspace's own login page (email verification is the same hand-off as before, with a working
   verify/resend page).
5. Land on the dashboard: the setup checklist and the empty-workspace card name the next action; the first
   employee (or the first leave request) starts from there.

What changed:

- **Plan question removed from signup.** Self-serve signup can only provision the free Starter plan, so the plan
  card was a decision with one real answer. It now lives in Billing after the workspace exists; a `?plan=` deep link
  is explained on the account step instead of being silently ignored.
- **Industry / company size moved out of signup.** Both are optional and editable under Settings → Organization, so
  they are now asked after the product has shown something (the profile checklist row links there).
- **Dashboard dead end closed.** `SetupChecklist` (dismissible, ticks from real counts) and `EmptyWorkspaceCard`
  give a new tenant an explicit next step instead of a grid of zeros.
- **Checklist follows the first-run order** (org units → shift/holiday calendar → leave types → employees →
  salary structures → statutory rules) and every row links to its screen. Seeded defaults (department, location,
  leave types, shift, holidays) tick their rows on day one, so the list shrinks to what the owner actually has to do.
- **Salary structure revision is a two-step wizard** (Pay → Effective date + review), the same `FormWizard`
  pattern as employee add, with the write only on the last step.
- **First-run empty states now carry one primary action** in the checklist path: organization units, shifts,
  holidays, leave types, salary structures and payroll runs.

Still open / honest limits: the live screenshot pass is still blocked; email verification remains a separate
hand-off step (not a dead end, but a step); payroll still needs a run before the first payslip exists, which the
documented path reaches through the salary-structure and payroll-run empty states.
