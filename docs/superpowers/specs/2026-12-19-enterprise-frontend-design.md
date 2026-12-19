# Enterprise Frontend Design — WorkZenHR

**Status:** Revised after builder-check + owner decisions (2026-12-19) — awaiting approval
**Date:** 2026-12-19
**Chosen approach:** A — Foundation-first incremental (see Approaches)

## Intent and why

Transform the existing WorkZenHR frontend into a mature, production-grade
enterprise SaaS experience: cohesive design system, strong hierarchy,
consistent spacing, professional typography, restrained colour,
information-dense data tables, polished navigation/forms/dialogs, and
meaningful loading/empty/error/success states — responsive and WCAG 2.2 AA —
without changing business logic, API contracts, routes, or permission
behaviour. Reference quality (Linear, Stripe, Ramp, Atlassian, Zoho, Keka)
means interaction clarity and restraint, not copying their interfaces.

Why foundation-first, why now: a credible token/component foundation and a
Dec 19 audit already exist (`frontend/DESIGN_SYSTEM.md`,
`frontend/AUDIT_REPORT.md`, PRs #134/#136). The remaining gap is consistency
at the edges, not a missing foundation. A big-bang restyle would put payroll
correctness, RBAC presentation filtering, tenant scoping and deep links at
risk for visual gain that incremental convergence reaches more safely.

## Goals

1. One converged design system in practice: every surface uses the semantic
   tokens (`frontend/src/styles/tokens.css` → `globals.css` `@theme inline`),
   the type scale, and shared primitives — no raw-palette status colours,
   arbitrary micro type sizes, one-off radii/shadows/z-indexes in touched code.
2. Consistent shell: sidebar/topbar/mobile navigation, breadcrumbs, command
   palette and `PageHeader` agree on labels, hierarchy and actions.
3. Functional dense tables (`DataTable` + TanStack Table): sorting/filtering,
   server pagination for large collections, stable row keys, accessible
   headers, mobile summaries exposing decision fields first.
4. Polished, safe interactions: forms with persistent labels/helper/inline
   announced errors; dialogs with submit/dirty guards, focus trap/restore;
   dropdowns/menus/command palette with visible focus and full keyboard use;
   every visible control functional (no dead buttons, no fake success).
   Programme end-state for dialogs: **zero-leftover** — every direct-Radix
   form dialog is migrated to `FormDialog` or explicitly allowlisted with a
   reason (see FE-006 decision below).
5. Complete feedback states everywhere: shape-matched skeletons, empty
   states that explain and offer the next permitted action, errors that
   preserve input with a safe retry, success confirmed by the server.
6. Verified responsive + accessible behaviour at 320/375/768/1024/1440/1920,
   200% zoom, landscape/short-height, keyboard-only and reduced-motion,
   across light/dark/tenant-brand themes. Enforcement: axe + keyboard checks
   gate every batch; one sampled manual screen-reader pass closes Batch 9
   (see SR decision below).

## Non-goals

- No route, API-contract, auth, RBAC, tenant-boundary, plan-entitlement or
  payroll-calculation changes. Presentation filtering stays presentation-only.
  In particular **no backend exception for server pagination or vitals
  persistence** (see builder-call and CWV decision below).
- No new UI framework, styling system, icon set or token file. No new
  dependencies unless a batch plan proves an existing dep cannot do the job
  (wiring axe into Playwright is the anticipated, justified exception).
- No marketing copy/SEO restructuring beyond visual/interaction convergence
  (public pages stay server-rendered with existing metadata/structured data).
- No backend work (presence, scheduled reports, server PDF, vitals
  persistence) — documented deferred items in
  `frontend/docs/ENTERPRISE_UI_REFERENCE.md` stay deferred.
- No Hindi/i18n rollout (product decision: English-only; fallback stays).

## Anti-goals (failure even if it "looks new")

- Generic card-grids replacing task-appropriate layouts (payroll workbench,
  calendars, approval queues keep their shapes).
- State communicated by colour alone; decorative charts; fake logos, metrics
  or testimonials; animation that hides/delays primary content or ignores
  `prefers-reduced-motion`.
- Interaction that appears successful before the server confirms it.
- A fresh visual shell over inconsistent module internals (split-brain UI).

## Constraints

- Stack preserved: Next.js 16.5 + React 19 + TypeScript, Tailwind CSS v4,
  Radix/shadcn primitives in `src/components/ui`, product primitives in
  `src/components/shared`, domain UI in `src/modules/<module>/ui`.
  Next 16 has breaking changes vs training data — read
  `frontend/node_modules/next/dist/docs/` before writing code (per
  `frontend/AGENTS.md`).
- Single token source of truth; tenant brand colour only via `--brand-primary`
  / `--brand-primary-dark` (`BrandTheme`, contrast-aware derivation).
- Working tree on `main` carries an uncommitted ~108-file consistency pass.
  **Decision: it lands as a separate PR first** (see Decision log). The
  programme rebases onto that PR; no batch plan is written against the dirty
  base. Batch 0 is dispositioning that PR, not absorbing it silently.
- Repo gates before any push (`CLAUDE.md`): `npx tsc --noEmit`,
  `npx eslint .`, `bun test` — all whole-project, all passing. Never commit a
  file importing an untracked module; commit source + tests + new files together.
- Visual snapshots update only with deterministic data/time/viewport.

## Current state (grounding)

Dec 19 audit baseline: 848 tracked frontend files, 710 source files, 20
modules, ~100 test files, 8 Playwright TS files. Audit scores (static
review): visual 7.8, layout 8.0, UX 7.6, components 7.5, accessibility 7.6,
JS/TS 8.0, performance 7.4.

Fresh parallel audit (2026-12-19, 5 agents, current tree incl. uncommitted
pass) — verified evidence this design must answer:

- **FE-005 tabs:** `SegmentedTabs` gained an opt-in `panelIdPrefix`/
  `aria-controls` in the dirty tree, but **zero of 9 consumers pass it**;
  3 render an orphan `role="tabpanel"` with no id/linkage, 6 render no panel
  at all. Trap: passing the prefix to conditional-render consumers creates
  dangling `aria-controls` (the FE-019 axe failure). Radix `Tabs` (paired
  panels) coexists in 13 roots — split-brain tab idioms, plus 3 overflow
  behaviours across pages.
- **FE-006 dialogs:** ~75 files / 85 `DialogContent`s still compose Radix
  directly (≈59 form-like, only 6 with a literal `<form>`) vs ~50 `FormDialog`
  files (only 35 pass `dirty=`). Unguarded close mid-mutation in the worst
  cases (billing plan editor, survey composer, signature, RBAC role dialog —
  Cancel not even pending-disabled). Attendance is the exemplar; leave is clean.
- **FE-007 naming — worse than reported:** three surfaces, four names. Sidebar
  has adjacent unqualified Inbox + Notifications; mobile bell tab labelled
  "Inbox" badges *notification* counts and routes to `/app/inbox`, while the
  topbar bell goes to `/app/notifications`; `/app/inbox` embeds the feed as
  "Updates", `/app/notifications` calls its tab "Inbox". `document.title` map
  diverges from every nav label and lacks `approvals`/`integrations` keys.
  Approvals visibility also diverges: sidebar/palette show it to everyone,
  dirty-tree mobile bar hides it without permission.
- **DataTable activation:** component contract exists; consumers barely use
  it — `filterable` in 0 module files, `sortable` in 2, `mobile:"primary"`
  in 2 column files (29 other table files bury decision fields on mobile),
  server pagination in 16/54, client pagination in 2. Latent traps: sort/
  filter run on raw `row[key]` not rendered text, and are *not* disabled in
  server-paginated mode (would silently sort one page). Raw `<table>`
  bypasses remain (payroll tax certificates/variance, pipeline list, loan
  detail, leave calendar `min-w-[640px]`, roster board).
- **Feedback/heading:** `EmptyState` still defaults to `h3` — page-level
  empty/error states still skip h1→h3 in documents/approvals/polls (FE-020
  only partially landed; 1 of 46 files passes `headingLevel={2}`).
  `RestrictedState` has no action slot; `EmptyStateFrame` has 0 consumers.
  Reports render "Loading…" as `EmptyState` instead of skeletons.
- **Shell/tokens:** motion/layer tokens have **0 consumers** (not even mapped
  in `@theme inline`); shells hardcode `duration-200/300`, `z-50`, width
  transitions. Tenant vs platform shells drift (rail/drawer widths ×4, toggle
  placement + `aria-expanded`, theme-toggle visibility; platform has no
  mobile bottom nav). Auth shells have **no skip link / `main#main-content`**
  (login, password reset, platform login, change-password; signup/verify
  lack the id so router focus silently no-ops). Two marketing headers with
  different IA; landing header has no mobile menu. Parallel destructive
  systems: `--danger` vs `--destructive`.
- **BrandTheme risk is in derivatives, not the core:** solid `--primary` math
  is AA-verified, but opacities actually used in shells (`bg-primary/90`,
  `/10`, `/5`, `ring-ring/50`) are unguaranteed and untested. Payslip chip
  pairs light-variant bg with dark-mode `text-primary-foreground`, and print
  forces white paper while dark-mode lightened `text-primary` net-pay prints
  pale. `BrandTheme` is effect-only (first-paint emerald flash; login never
  sets `--brand-*`); `brandOnLight(x) ?? x` fallbacks render white on raw
  unchecked colours in 3 places.
- **Touch targets:** 35× `h-8 w-8` (32px) icon controls + 61 sub-44px
  occurrences concentrated on employee-facing surfaces (announcements, polls,
  surveys, feed, leave types/calendar, roster, org-chart zoom).
- **Status systems:** 17 local Badge/Chip/Pill definitions beside
  `StatusBadge`, mostly semantic but divergent radius/tint/opacity; 148
  opacity-modified semantic tints bypass `-subtle` tokens. One undocumented
  token in use: `text-3xs` (9px, marketing previews).
- **Verification infrastructure:** Playwright = 2 Chromium projects only
  (1440×900, Pixel 7 390×844); CI installs Chromium only; 6 visual baselines
  (light, reduced-motion forced, viewport-top, all *-chromium-linux).
  **No axe/pa11y wired anywhere** (past 0-violation claims were ad-hoc, not
  reproducible); sole keyboard E2E presses Tab once. No 320/375/768/1024/1920,
  zoom, landscape, short-height, tablet or virtual-keyboard coverage (FE-009
  open). Modules `assets`, `billing`, `documents`, `expenses` have **zero**
  dedicated tests; approvals 1 file/5 tests; reports characterization = 5.
  E2E never visits employee detail, reports, leave calendar, ESS beyond
  home, or platform-admin depth; sparse fixtures mask dense-screen risk.
- **Performance (FE-010):** `WebVitals` beacons to `POST /api/v1/public/vitals`,
  whose controller accepts and **discards** all samples — no RUM storage, no
  p75, no Lighthouse in repo. Lazy `recharts`/`exceljs`/route shells exist;
  no bundle budget.

## Approaches considered

**A. Foundation-first incremental — CHOSEN.** (1) Converge tokens + shared
shell/table/dialog/tabs/form/feedback patterns. (2) Re-roll modules in
batches: HR critical path → payroll → ESS/manager → remaining modules →
platform admin → marketing polish. Trade-off: the app does not look "all
new" at once; in exchange each batch is reviewable, reversible, and gated by
existing characterization/E2E tests. Exit criteria per batch below.

**B. Shell + critical path first — rejected.** Faster visible transformation,
but leaves a split-brain product (new shell, old internals) and defers the
shared-pattern debt that makes later batches expensive.

**C. Full visual overhaul / big-bang restyle — rejected.** Most coherent only
if flawless; highest risk to payroll, routes, RBAC, tenant themes and the
uncommitted tree; unreviewable as one change.

## Decision log (owner decisions, 2026-12-19, via builder-check)

1. **Dirty tree → separate PR first.** Review/repair/land the ~108-file pass
   as its own PR; programme batches rebase onto it. Batch 0 = dispositioning
   that PR (incl. its `SegmentedTabs`/`DataTable` contracts becoming the
   reviewed starting point, or amended there).
2. **CWV → lab-recorded at Batch 9, no backend exception.** No vitals
   persistence built. Batch 9 records Lighthouse lab evidence for named
   routes (mobile + desktop separately) against DESIGN_SYSTEM thresholds
   (LCP ≤2.5s, INP ≤200ms, CLS ≤0.1) as recorded targets, **not** per-batch
   pass/fail gates. "RUM p75" exit wording is withdrawn.
3. **FE-006 → zero-leftover with explicit allowlist.** Every direct-Radix form
   dialog ends migrated to `FormDialog` or allowlisted with a recorded reason
   (anticipated specialists: payslip/Form-16 print docs, show-once token
   reveal, read-only detail/result/preview dialogs). Auth surfaces assigned
   to Batch 1 (shells) + Batch 2 (forms/dialogs); performance module to
   Batch 6. Inventory artifact (per-dialog disposition) is Batch 2 work.
4. **FE-008 → on-touch only.** Decomposition happens only where a batch
   already touches the component, extraction seams keep query/mutation/route
   ownership in the parent (see payroll constraints), characterization tests
   first where coverage is thin (none import `FbpTab`/`ReportBuilder` today).
   Not a programme exit criterion.
5. **Screen readers → sampled manual pass at Batch 9.** Axe + keyboard-only
   checks gate every batch; one sampled manual SR pass (named SR/browser
   combos over key journeys: login/MFA, dashboard, employee detail, payroll
   run, approvals, ESS home) closes Batch 9. Per-batch specialist gating
   rejected as disproportionate.

### Builder calls (recorded for owner check while reading)

- **Server pagination vs "no API changes" (answered by mandate, clarified
  here):** no backend exception. Flip to server mode only collections whose
  endpoints already support pagination/sort/filter with totals; client-
  paginate the rest; export-all keeps the complete-dataset rule
  (`ENTERPRISE_UI_REFERENCE.md`: never export the rendered page slice). The
  per-collection "large" threshold and flip inventory are settled in the
  Batch 2 plan from an endpoint survey — builder's call, not a gate change.
- **Batch 4 "tests unchanged" means behaviour unchanged:** payroll actions,
  deep links and calculations byte-for-behaviour identical; files and their
  tests may move together under FE-008-on-touch.

## Design decisions (the how, as agreed)

### Visual identity

Calm enterprise SaaS, continuing the existing direction: deep emerald brand
accent (not decoration on every element), neutral surfaces/borders carrying
the interface, semantic status colours for state, border-led separation with
three elevation levels only (card, popover, modal). Quality bar is
Linear/Stripe/Vercel restraint; identity stays WorkZenHR's own.

### Tokens and type

- Colour roles per `DESIGN_SYSTEM.md` §3 (`--primary`, `--canvas`,
  `--surface-raised/sunken`, `--success/warning/info/danger/neutral` ±
  `-subtle`/`-foreground`). Status always pairs colour with label/icon.
  Converge the parallel `--danger`/`--destructive` pair in touched code.
- Brand derivatives used in shells (opacities, rings, selection, active-nav
  tints) must be either contrast-guaranteed by test or replaced with
  guaranteed pairings; payslip dark/print pairing fixed in Batch 4 (or 1 if
  tokenised earlier). `?? raw-colour` fallbacks eliminated in touched code.
- Type scale only: `text-display` (marketing hero, sparingly), `text-title`
  (one h1/page via `PageHeader`), `text-body`, `text-sm` default UI,
  `text-compact`, `text-xs`, `text-2xs` metadata-only, `text-mono` IDs/codes.
  `text-3xs` disposition (adopt into the scale or remove) decided in Batch 1.
- 4px spacing base, 8px-aligned common gaps; control heights 36–44px,
  ≥44px for coarse pointers (applies to breadcrumb links and icon buttons,
  not only `button` elements); radius token `0.5rem` + semantic aliases.
- Motion tokens actually mapped + consumed in touched primitives:
  120/180/240ms, `cubic-bezier(0.2,0,0,1)`; animate opacity/transform (no
  sidebar width animation); JS smooth-scroll only via the reduced-motion-aware
  helper. Z-layers: sticky 30, navigation 40, overlay 50, modal 60, toast 70,
  system 100 — adopted in touched code, migrated incrementally.

### Component rules (shared contracts)

| Family | Contract |
|---|---|
| Buttons | One primary per area; quieter secondary/tertiary; pending mutations disable + expose loading (`Button loading`, width-stable, `aria-busy`); icon buttons ≥44px on coarse pointers |
| Inputs/forms | Persistent labels, helper text, inline validation, field-associated announced errors (composite controls must keep `aria-describedby`/`aria-invalid` wiring); RHF+Zod where present; no dead submit paths |
| Dialogs | `FormDialog` for form submission/dirty-protection (submit guard, focus trap/restore, no dismiss-while-submitting); `dirty=` required for editable forms or recorded exception; specialist Radix shells only where allowlisted (see Decision 3) |
| Dropdowns/menus/command | Visible focus, full keyboard paths, accessible name includes visible text; destructive actions confirmed via `ConfirmDialog` pattern; payroll run-actions popover becomes a real menu pattern |
| Tables | `DataTable`: server pagination where the endpoint supports it (Decision-log builder call), clear sort/filter on *rendered* values with server-mode guard, stable keys, accessible/empty-action headers, `mobile:"primary"` decision columns on every queue table |
| Tabs | Complete `tablist/tab/tabpanel` with roving tabindex; `aria-controls` only when every linked panel exists (mount-all or dynamic-single-panel model — Batch 2 chooses per consumer, never dangling); value-toggles use `aria-pressed` groups; one overflow behaviour chosen programme-wide |
| Feedback | Skeleton matches destination shape; `EmptyState`/`InlineErrorMessage` page-level headings at h2 (nested override only); errors preserve input + visible retry (`error={q.error}` object, not boolean); success only after server confirmation, single signalling path (no toast+inline duplicates) |
| Badges/status | Semantic variants (`StatusBadge`) with text labels; local chip systems converge onto it in touched modules; never raw palette classes or opacity tints for workflow state |
| Charts | Text alternative or adjacent data summary; AA series colours from chart tokens |
| Navigation | Sidebar, mobile drawer/bottom bar, command palette, breadcrumbs, `document.title` and PageHeader use identical labels + identical permission filtering on every surface (FE-007: one name per destination — "Action inbox"/"All notifications" or equivalent, applied everywhere incl. bells and titles) |

### Layout by surface

- **Tenant workspace:** collapsible rail/sidebar + sticky topbar + max-width
  content; `PageHeader` (title, description, breadcrumb, action hierarchy);
  mobile drawer + permission-aware bottom nav.
- **ESS (employee self-service):** mobile-first command centre (workday
  status, top actions, leave/payslip, announcements); no HR-only actions.
- **Platform admin:** separate, more operational hierarchy; high-risk actions
  explicitly confirmed with traceable feedback.
- **Marketing/auth/public:** server-rendered, one primary CTA + one secondary
  path, real product visuals, no fabricated proof; token pages stay
  `noindex` with metadata (FE-016 pattern). Every auth shell gets skip link +
  `main#main-content` (Batch 1).
- **Tenant/platform shell parity:** shared shell dimensions tokenised
  (rail/drawer widths, header height); remaining deliberate differences
  (platform has no bottom nav) recorded as exceptions, not drift.

### Payroll presentation constraints (Batch 4 must not break)

Verified in current source; presentation work here is guilty until proven
innocent:

- `?tab=<leaf>` deep links (14 leaves/4 areas), `runs` tab `forceMount`,
  non-`payroll:read_all` users see only "mine" payslips. No flatten/rename.
- Maker-checker mirror (`processedBy` vs session, `OWNER` exception) and
  `payrollRunGuidance` single-primary-action logic; backend approve takes
  **no body** — negative-net consent stays a UI gate, no invented field.
- Salary line order/kind mapping (FIXED / PERCENT_OF_* / BALANCE_OF_CTC /
  FORMULA) and recalculate payload (`toLopMap`, `allowNegativeNet`) are live
  compute inputs — restyles must not reorder, remap, or change state ownership.
  `RecordPaymentDialog` must keep waiting for **all** infinite-query pages.
- Print portals + `body.*-printing` stylesheets (payslip, Form-16) stay;
  Form-16 failure keeps showing an error with Print disabled (no "friendly"
  default rates).
- Journal: no `isReversed` in DTO — never infer reversal/timing from
  date/narration; session-bridged reversal until refetch stays.
- Visual permission gates preserved exactly (`payroll:process/approve`,
  reports double-gate, recruitment offers query gated on `lifecycle:manage`,
  org-chart `canOpenProfile`) — no more, no fewer.

### Phasing and exit criteria

| Batch | Work | Exit criteria |
|---|---|---|
| 0 | Land dirty tree as separate PR (Decision 1); re-verify open-item list against rebased base | PR merged; FE-005/006/007 starting contracts are the reviewed ones (or amended in that PR) |
| 1 | Foundation convergence: tokens (motion/layer mapping + primitive adoption, `text-3xs` disposition, danger/destructive convergence), shell/nav parity + labels (FE-007 incl. `document.title`), auth-shell skip/main landmarks, brand-derivative pairings, feedback heading contract | Token/contrast tests pass; axe + keyboard checks clean on shells; one name + one permission filter per destination |
| 2 | Shared interactions: tab/tabpanel contract for all 9 `SegmentedTabs` consumers + Radix split-brain decision (FE-005), dialog inventory + classification of all ~75 direct files (FE-006), `DataTable` activation (mobile-primary, rendered-value sort/filter, server-mode guard, error-object + retry), endpoint survey for server-pagination flips | Keyboard/axe + unit coverage for shared patterns; no dangling `aria-controls`; every dialog has a recorded disposition (migrate-in-batch-N or allowlisted) |
| 3 | HR critical path: dashboard, employees, attendance, leave (+ lifecycle/documents/expenses/notifications/communications dialog + table migration per inventory) | Role workflows pass E2E + mobile checks; mobile decision fields first; ≥44px coarse targets in touched surfaces |
| 4 | Payroll presentation-only pass under the payroll constraints above | Payroll actions/deep-links/behaviour unchanged (files/tests may move, FE-008-on-touch); print docs intact |
| 5 | ESS + manager: ESS home, inbox/approvals, mobile nav | Employee/manager journeys pass phone/tablet |
| 6 | Remaining modules: recruitment, performance, lifecycle remainder, documents remainder, expenses, communications, reports, settings, notifications, assets, billing | Representative regression coverage per module (characterization baseline first for assets/billing/documents/expenses — currently zero tests); FE-006 zero-leftover reached: migrated or allowlisted everywhere |
| 7 | Platform admin: tenants, subscriptions/billing/plans, users, audit, monitoring | Permission + responsive verification |
| 8 | Marketing polish within existing content/SEO structure | Visual/E2E snapshots reviewed; no metadata regressions; one header grammar (mobile menu parity on landing shell) |
| 9 | Runtime validation: responsive matrix build-out (320/375/768/1024/1440/1920, zoom, landscape, short-height) + browser spot-matrix, axe wired into Playwright, lab CWV recording, sampled manual SR pass | Real reports recorded for named routes/journeys; no guessed scores; SR combos + journeys named in the report |

Batches land as separate reviewable changes (branch/PR per batch or coherent
slice), each gated by `tsc` + `eslint` + `bun test`, axe + keyboard checks,
plus Playwright for high-risk flows and visual snapshots only after
deterministic fixtures.

## Accessibility baseline (WCAG 2.2 AA)

Semantic landmarks, one h1 per route (`CardTitle` h2 default, nested h3;
page-level `EmptyState` h2), skip link + `main#main-content` in every shell
incl. auth, associated labels/errors, visible focus that moves to new
context on route/step change, dialog trap/restore, complete tab semantics,
AA contrast in light/dark/tenant themes incl. brand derivatives and print,
≥44px touch targets where practical (links included), 200%-zoom operability,
reduced-motion across CSS/Framer/JS scroll, chart text alternatives.
Verification split per Decision 5: automated axe + keyboard per batch,
sampled manual SR pass at Batch 9.

## Risks and mitigations

- **Dirty-tree PR slips:** everything rebases on it; Batch 0 must not become
  a shadow redesign — review/repair only, new pattern work waits for batches.
- **Next 16 surprises:** read installed Next docs before coding each batch.
- **Oversized components (FE-008-on-touch):** extraction seams keep
  mutations/query keys/route state in parents; extract column builders, pure
  transforms, presentational pieces. Characterization tests precede touching
  untested giants (`FbpTab`, `ReportBuilder`, `PipelineTab`, `OrgChartSection`).
- **Tenant brand contrast:** any colour touch re-run through `BrandTheme`
  derivation tests and derivative-pairing coverage (`tests/lib/theming`,
  `brand-color`); payslip print pairing explicitly re-checked.
- **Snapshot churn:** update baselines per batch with deterministic fixtures;
  never batch-update to make red disappear. Note current baselines predate
  the dirty tree — first visual re-baseline happens on the Batch 0 PR.

## Left to the builder (settled in the plan, not here)

- Per-batch file inventories and migration order within the zero-leftover
  rule (which dialogs migrate in Batch 2 vs their module batch).
- Tab model per `SegmentedTabs` consumer (mount-all vs dynamic single panel)
  and the Radix-vs-SegmentedTabs convergence choice.
- Server-pagination flip list + "large" threshold from the Batch 2 endpoint
  survey; export-all wiring for flipped tables.
- Exact FE-008 extraction seams per touched component.
- Browser spot-matrix mechanics (Playwright projects vs manual lab) and
  where Batch 9 evidence (lab CWV, SR pass) is recorded.
- Shell dimension token values and the tenant/platform parity exception list.

## Success looks like

A user moving between marketing, tenant workspace, ESS and platform admin
meets one visual language and one interaction grammar; dense screens stay
faster to scan than today; keyboard/screen-reader/200%-zoom paths are
verified, not assumed; every dialog is guarded or explicitly allowlisted;
and every batch still passes the repo's three gates with payroll/RBAC
behaviour demonstrably unchanged.
