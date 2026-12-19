# Enterprise Frontend Foundation (Batches 0–2) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Land the uncommitted consistency pass as a clean base PR, then converge the shared foundation — tokens, shells/navigation, brand-derivative contrast, feedback headings, the tab/tabpanel contract, `DataTable` contract fixes, the dialog inventory + pilot migrations, and axe wiring — so module batches (3–9) start from one reviewed grammar.

**Architecture:** Foundation-first incremental (spec Approach A). Batch 0 rebases the programme onto a committed baseline. Batch 1 converges tokens/shells/feedback primitives. Batch 2 fixes shared interaction contracts (tabs, tables, dialogs) and produces the per-dialog disposition inventory that Batches 3–6 consume. No module redesign in this plan; module batches get their own plans at their gates (see Follow-on plans).

**Tech Stack:** Next.js 16.5, React 19, TypeScript 5.9, Tailwind CSS v4 (CSS-var tokens via `@theme inline`), Radix UI primitives, TanStack Table 8, Bun test + happy-dom, Playwright (Chromium), `@axe-core/playwright` (added in Task 10).

**Spec:** `docs/superpowers/specs/2026-12-19-enterprise-frontend-design.md`

## Global Constraints

- Preserve business logic, API contracts, routes, authentication, RBAC presentation filtering, tenant scoping, plan entitlements, and payroll behaviour exactly; presentation-only changes.
- No backend changes — including no server-pagination backend work and no vitals persistence. Server pagination flips only where endpoints already support it (endpoint survey is a Batch 2/3 task).
- No new styling framework, token file, or icon set. Single token source: `frontend/src/styles/tokens.css` → `globals.css` `@theme inline`; tenant brand only via `--brand-primary` / `--brand-primary-dark`.
- Next 16 breaking changes: read `frontend/node_modules/next/dist/docs/` before writing code (per `frontend/AGENTS.md`).
- Dirty tree (~108 files on `main`) lands as a separate PR first (Decision 1); no batch diffs against the dirty base.
- Before every push, whole-project gates pass: `cd frontend && npx tsc --noEmit`, `npx eslint .`, `bun test`. Never commit a file importing an untracked module; commit source + tests + new files together. Commit messages: plain subject + body, no attribution trailers; PR bodies: no "Generated with …" footer.
- Visual snapshots only with deterministic data/time/viewport; committed baselines are `*-chromium-linux.png` — never add `*-win32` baselines from a Windows workstation (re-baseline via CI/Linux).
- Every visible control functional; no interaction appears successful before the server confirms; status never by colour alone.
- FE-008 decomposition is on-touch only in later batches; this plan does not decompose module workflow components (only shared primitives move).

## Review Focus

1. **Inactive tab in a conditionally-rendered panel set** — a reasonable user/axe expects no `aria-controls` pointing at a missing id (`aria-valid-attr-value` clean). Pinned in Task 7 tests (`active` mode: only the active tab carries `aria-controls`).
2. **Sortable/filterable column on a server-paginated table** — a reasonable user expects sorting to affect the whole dataset, never silently one page. Pinned in Task 8 tests (server mode renders no sort/filter controls).
3. **Tenant brand colour exactly at the AA stepping threshold, used at opacity** (`bg-primary/90`, `/10`, `ring-ring/50`, selection tint) — expect text/focus contrast to remain ≥4.5:1 / ≥3:1. Pinned in Task 5 tests over extreme brand colours.
4. **Esc/overlay/X/Cancel while a dialog is submitting or dirty** — expect no silent close and no lost input (discard confirmation instead). Pinned in Task 9 pilot integration test + existing `FormDialogFrame` tests.
5. **ESS-only user (no `employees:read`, Dashboard hidden) and approvals visibility parity** — expect the breadcrumb Home crumb to land on ESS and Approvals to be visible on *no* surface (sidebar, palette, mobile) without permission. Pinned in Task 4 tests.

---

## File structure

**Batch 0:** the ~108 modified files (grouped commits, Task 1); possibly `frontend/e2e/*-snapshots/*` linux baselines via CI.

**Batch 1 — tokens/shells/feedback:**
- Modify: `frontend/src/styles/tokens.css` (destructive→danger alias, shell dimension tokens, `--primary-hover` vars), `frontend/src/app/globals.css` (`@theme` mapping, `text-3xs` removal, selection), `frontend/src/components/ui/dialog.tsx` / `sheet.tsx` / `alert-dialog.tsx` / `button.tsx` / `badge.tsx` (layer/motion/brand tokens), `frontend/src/components/shared/EmptyState.tsx`, `RestrictedState.tsx`, `PageHeader.tsx`, `Breadcrumbs.tsx`
- Modify: `frontend/src/modules/tenant-workspace/services/navigation.ts` (labels + `navItemVisible`), `.../ui/TenantApp.tsx`, `MobileTabBar.tsx`, `CommandPaletteBody.tsx`, `frontend/src/components/layout/router-history.client.ts` (titles), auth shells under `frontend/src/modules/auth/ui/` + `platform-admin` login + change-password screen
- Modify: `frontend/src/lib/theming/color-derivation.ts`, `frontend/src/shared/utils/brand-color.ts` (guaranteed hover derivation, safe fallback constant)
- Test: `frontend/tests/styles/tokens.test.ts`, `frontend/tests/lib/theming/theme-engine.test.ts`, `frontend/tests/components/feedback/feedback-components.test.tsx`, new `frontend/tests/modules/tenant-workspace/navigation-visibility.test.ts`

**Batch 2 — shared interactions:**
- Modify: `frontend/src/components/shared/SegmentedTabs.tsx` (panel modes + `SegmentedTabPanel`), its 9 consumers (listed in Task 7)
- Modify: `frontend/src/components/shared/DataTable.tsx` (`getSortValue`/`getFilterValue`, server-mode guard, `ariaLabel`, page clamping, coarse pager targets)
- Create: `frontend/docs/DIALOG_INVENTORY.md`; Modify: `frontend/src/components/shared/FormDialog.tsx` (error slot), 6 pilot dialog files (Task 9)
- Create: `frontend/e2e/axe.ts`, `frontend/e2e/a11y.e2e.ts`; Modify: `frontend/package.json`, `frontend/bun.lock` (`@axe-core/playwright`)
- Test: new `frontend/tests/components/shared/segmented-tabs.test.tsx`, DataTable tests (extend existing suite found by grep), module characterization tests for pilot dialogs

---

### Task 1: Batch 0 — land the dirty tree as a separate PR

**Files:**
- Modify: the ~108 files currently modified on `main` (list with `git status --porcelain`); no new pattern work
- Test: existing suites only, plus CI visual baselines if diffs require re-baselining

**Interfaces:**
- Consumes: nothing. Produces: merged base commit on `main` that Tasks 2–10 branch from; reviewed `SegmentedTabs` opt-in API and `FormDialogFrame` dirty-flow as starting contracts.

- [ ] **Step 1: Inventory and group the diff**

Run: `git diff --name-only` and `git status --porcelain` in `D:\workzenhr`.
Expected: the file list grouped for commits — (a) `frontend/src/components/**`, (b) payroll, (c) attendance/lifecycle/documents dialogs, (d) employees/ESS, (e) tenant-workspace/notifications/misc. Record any `??` untracked files; the PR must include every module the modified files import (CLAUDE.md rule) or exclude the importers.

- [ ] **Step 2: Run the three gates on the dirty tree**

Run: `cd frontend && npx tsc --noEmit`, `npx eslint .`, `bun test`.
Expected: all pass. Fix failures **only inside the dirty diff** (no new features, no pattern changes); if a failure requires behaviour change, stop and report — that belongs in a later batch, not this PR.

- [ ] **Step 3: Contract spot-checks forced by the audits**

Run: `rg -n "panelIdPrefix" frontend/src` — Expected: matches only in `SegmentedTabs.tsx` (definition, no consumers, so no dangling `aria-controls`). Run targeted `bun test tests/components/feedback/feedback-components.test.tsx` — Expected: PASS (covers the dirty `FormDialogFrame` discard flow).

- [ ] **Step 4: Re-baseline visuals if needed, Linux only**

If `bun run build && bun run e2e` (or CI e2e job) shows snapshot diffs from the dirty changes: update baselines from the CI/Linux run and commit only `*-chromium-linux.png` changes. Never commit `*-win32.png`.

- [ ] **Step 5: Commit in the Step 1 groups, push, open PR**

Branch `enterprise-ui-batch0-dirty-tree`. One commit per group, plain subject + body, no trailers. Re-run the three gates after the final commit (whole project), then push and open the PR (body: what the pass does + gate results; no generated-with footer). Merge is the owner's/CI's call — Tasks 2+ start only once it lands on `main`.

### Task 2: Token convergence in primitives — motion/layer/danger

**Files:**
- Modify: `frontend/src/styles/tokens.css` (`--destructive`/`--destructive-foreground` become aliases of `--danger`/`--danger-foreground` in `:root` and `.dark`)
- Modify: `frontend/src/components/ui/dialog.tsx`, `sheet.tsx` (check `alert-dialog.tsx`), `sonner.tsx` wrapper usage in `src/components/layout/AppRoot.tsx` if a `zIndex` style slot exists
- Test: `frontend/tests/styles/tokens.test.ts`

**Interfaces:**
- Consumes: Task 1 base. Produces: consumption of `--motion-duration-standard` and `--layer-modal`/`--layer-toast` in primitives (tests grep for `var(--motion-` / `var(--layer-` in `src/components/ui`), and one red system (`--danger` values behind both token names). Later shell tasks reuse the same `duration-[var(--motion-duration-standard)]` / `z-[var(--layer-*)]` idiom.

- [ ] **Step 1: Write failing token tests**

Add to `tokens.test.ts`: (a) `--destructive` defined as `var(--danger)` alias in both themes (line-anchored contains), (b) `dialog.tsx`/`sheet.tsx` contain `z-[var(--layer-modal)]` and `duration-[var(--motion-duration-standard)]` and do **not** contain `z-50` / `duration-200`. Use the file's existing `readFileSync` helpers; read the two component files the same way (`join(frontendRoot, "src/components/ui/dialog.tsx")`).

- [ ] **Step 2: Run tests, verify FAIL**

Run: `cd frontend && bun test tests/styles/tokens.test.ts`. Expected: FAIL (aliases/consumption absent today).

- [ ] **Step 3: Implement**

In `tokens.css`: `--destructive: var(--danger);` and `--destructive-foreground: var(--danger-foreground);` in both `:root` and `.dark` (delete the raw oklch values). In `dialog.tsx`/`sheet.tsx` (and `alert-dialog.tsx` if present with the same classes): replace `z-50` → `z-[var(--layer-modal)]`, the overlay/content `duration-200` → `duration-[var(--motion-duration-standard)]`. In `AppRoot.tsx` Sonner mount: add `style={{ zIndex: "var(--layer-toast)" }}` if the installed Sonner accepts a style prop without type errors; otherwise record why not in the PR body (do not force it).

- [ ] **Step 4: Run tests + gates**

Run: `bun test tests/styles/tokens.test.ts`, then the three whole-project gates. Expected: PASS. Commit: `feat(tokens): consume motion/layer tokens in overlay primitives, converge destructive on danger` + body.

### Task 3: Remove `text-3xs` from the type scale

**Files:**
- Modify: `frontend/src/app/globals.css:79-80` (delete `--text-3xs` + `--text-3xs--line-height`)
- Modify: `frontend/src/modules/marketing/ui/sections/HeroPreview.tsx` (9 uses), `DashboardPreview.tsx` (1 use) — replace `text-3xs` with `text-2xs`
- Test: `frontend/tests/styles/tokens.test.ts` (add assertion)

**Interfaces:**
- Consumes: Task 2. Produces: no `text-3xs` anywhere in `src/`; minimum text size programme-wide is `text-2xs` (11px).

- [ ] **Step 1: Failing test** — add: `expect(combinedCss).not.toContain("--text-3xs")` and a source grep test is impractical in bun test; instead assert via `tokens.test.ts` a `rg`-equivalent: read `HeroPreview.tsx`/`DashboardPreview.tsx` and expect no `text-3xs`. Run: FAIL today.
- [ ] **Step 2: Implement** the deletions/replacements above. Run: `rg -n "text-3xs|--text-3xs" frontend/src` → 0 hits. Run token tests + `bun run build` (Tailwind must not error on removed utility). Commit.

### Task 4: Shell parity, FE-007 naming, auth landmarks, breadcrumbs/titles

**Files:**
- Modify: `frontend/src/modules/tenant-workspace/services/navigation.ts` (labels: `Inbox`→`Action inbox`, `Notifications`→`All notifications`; add `navItemVisible`)
- Modify: `frontend/src/modules/tenant-workspace/ui/TenantApp.tsx` (filter via `navItemVisible`, breadcrumb `homeTo`, shell widths via tokens), `MobileTabBar.tsx` (same filter; label `Action inbox`), `CommandPaletteBody.tsx` (same filter — labels inherited from `NAV`)
- Modify: `frontend/src/modules/notifications/ui/NotificationBell.tsx` (aria/header "All notifications"), `NotificationBadgeLink.tsx` (aria matches destination label), `InboxPage.tsx` / `NotificationsPage.tsx` (PageHeader titles; inbox feed tab label no longer collides with the notifications route name)
- Modify: `frontend/src/components/layout/router-history.client.ts` (`SECTION_TITLES`: add `approvals`, `integrations`; align `tenants`→`Organizations`, `billing`, `users`→`Platform users`, `audit-logs`→`Audit logs`, `account`→`My account` — executor verifies exact PageHeader strings by grep before editing)
- Modify: `frontend/src/components/shared/Breadcrumbs.tsx` (`text-2xs`→`text-compact`; crumb links `inline-flex min-h-11 items-center`)
- Modify: auth shells — add skip link + `<main id="main-content">` in `src/modules/auth/ui/LoginPage.tsx`, `PasswordResetShell.tsx`, `SignupPage.tsx` (main id), `VerifyEmailPage.tsx` (main id), platform login and change-password screen under `src/modules/platform-admin/ui/` (executor locates by component name; skip-link markup copied from `TenantApp.tsx`)
- Modify: `frontend/src/styles/tokens.css` (add `--shell-rail-collapsed: 4rem; --shell-rail-expanded: 13.75rem; --shell-header-height: 3.75rem;`), `TenantApp.tsx`, `PlatformApp.tsx` (replace `w-[220px]`/`w-[256px]`/`w-16`/`w-[72px]`/`h-[60px]` with `w-[var(--shell-rail-expanded)]` etc. — tenant dimensions win; platform keeps no-bottom-nav as a recorded comment exception)
- Test: create `frontend/tests/modules/tenant-workspace/navigation-visibility.test.ts`

**Interfaces:**
- Consumes: Task 3. Produces: `navItemVisible(item: NavItem, ctx: { hasPerm: (perm: string) => boolean; canApproveAny: boolean }): boolean` exported from `services/navigation.ts` — the single visibility predicate for sidebar, palette, and mobile bar. Approvals item: visible iff `ctx.hasPerm("approvals:manage") || ctx.canApproveAny` (take the exact current `canApproveAny` derivation from `MobileTabBar.tsx` and move it, do not reinvent it). Also produces labels `Action inbox` / `All notifications` everywhere and `SECTION_TITLES` keys for every tenant segment.

- [ ] **Step 1: Failing tests** — `navigation-visibility.test.ts`: (a) Approvals item hidden when `hasPerm` false + `canApproveAny` false, visible when either true; (b) `employees:read` Dashboard item respects `perm`; (c) every `NAV` label for `/app/inbox` is `Action inbox` and `/app/notifications` is `All notifications`. Run: FAIL (helper absent, labels old).
- [ ] **Step 2: Implement** per Files above. Mobile badge decision: the mobile `Action inbox` badge must count *actionable approvals*, not unread notifications — reuse the count source `InboxPage` already uses if it is reachable from the shell without a new query; otherwise remove the mobile badge entirely in this task (no new queries in Batch 1). Record which in the commit body.
- [ ] **Step 3: Verify** — targeted test PASS; `rg -n '"Inbox"|label: "Notifications"' frontend/src/modules/tenant-workspace frontend/src/modules/notifications` shows no stale primary labels (secondary copy like "in one inbox" descriptions updated where they name the destination); three gates PASS; visual shell snapshots updated via CI/Linux only. Commit per coherent slice (navigation+labels, landmarks, shell widths).

### Task 5: Guaranteed brand derivatives + safe fallbacks

**Files:**
- Modify: `frontend/src/lib/theming/color-derivation.ts` (derive `--brand-primary-hover` / `--brand-primary-hover-dark` by stepping lightness *away* from the foreground colour until `contrastRatio >= 4.5`, reusing the existing stepping approach), `frontend/src/styles/tokens.css` (`--primary-hover: var(--brand-primary-hover, var(--primary))` light, dark uses `-dark`), `frontend/src/app/globals.css` (`--color-primary-hover: var(--primary-hover)`)
- Modify: `frontend/src/components/ui/button.tsx`, `badge.tsx` (`hover:bg-primary/90` → `hover:bg-primary-hover`), `TenantApp.tsx` ring classes (`focus-visible:ring-ring` solid, drop `/50`/`/60`), `globals.css` `::selection` (`bg-primary text-primary-foreground`)
- Modify: fallbacks — `src/modules/auth/ui/LoginPage.tsx:206`, `src/modules/platform-admin/ui/TenantLogoChip.tsx`, `src/modules/settings/ui/sections/BrandingSection.tsx`: replace `brandOnLight(x) ?? x` with `brandOnLight(x) ?? BRAND_FALLBACK_ON_LIGHT` (new export in `src/shared/utils/brand-color.ts`, the light-variant derivation of the default emerald)
- Test: `frontend/tests/lib/theming/theme-engine.test.ts` (extend)

**Interfaces:**
- Consumes: Task 4. Produces: CSS vars `--brand-primary-hover[-dark]` guaranteed ≥4.5:1 against their foregrounds; Tailwind `bg-primary-hover`; `BRAND_FALLBACK_ON_LIGHT: string` from `brand-color.ts`. Sidebar active tint (`bg-sidebar-primary/10` + `text-foreground`) stays only if the new test proves ≥4.5:1 for extreme brands; otherwise executor replaces it with `bg-sidebar-accent`-family token and notes it.

- [ ] **Step 1: Failing tests** — for extreme brand inputs (pure red `#ff0000`, pure blue `#0000ff`, the AA-threshold colour your existing tests use): hover pair (`--brand-primary-hover` vs its foreground via existing `contrastRatio`) ≥ 4.5; sidebar-active pairing ≥ 4.5; `BRAND_FALLBACK_ON_LIGHT` parses and pairs ≥3:1 with white text. Run: FAIL.
- [ ] **Step 2: Implement** per Files. Login page: also apply the tenant brand vars on `LoginPage` (same `BrandTheme` mechanism the workspace chip already uses) so the sign-in button is not default emerald beside a tenant-coloured chip — if the tenant brand is only available after workspace resolution, apply via the same effect and record the flash as accepted in the commit body.
- [ ] **Step 3: Verify** — theming tests PASS; three gates PASS. Commit.

### Task 6: Feedback heading contract + `RestrictedState` action

**Files:**
- Modify: `frontend/src/components/shared/EmptyState.tsx` (`headingLevel` default `3`→`2`, comment updated; delete `EmptyStateFrame` after grep confirms 0 consumers)
- Modify: `frontend/src/components/shared/RestrictedState.tsx` (add optional `action?: ReactNode`, rendered under the description; keep `headingLevel` prop)
- Test: `frontend/tests/components/feedback/feedback-components.test.tsx` (extend)

**Interfaces:**
- Consumes: Task 5. Produces: page-level empty/error/restricted surfaces render `h2` by default (no consumer changes needed — `DataTable` already passes `headingLevel={2}` explicitly and may drop it later; nested contexts pass `headingLevel={3}` explicitly when touched in Batches 3–6).

- [ ] **Step 1: Failing tests** — render `EmptyState` without `headingLevel` → heading element is `H2`; render `RestrictedState` with `action` → action node present. Run: FAIL.
- [ ] **Step 2: Implement** per Files. Before deleting `EmptyStateFrame`: `rg -n "EmptyStateFrame" frontend/src frontend/tests` must show only its definition; if a consumer exists, keep the export and note it instead.
- [ ] **Step 3: Verify** — feedback tests + affected characterization suites (`bun test tests/components tests/modules/payroll`) PASS; three gates PASS. Commit.

### Task 7: Tab/tabpanel contract (`SegmentedTabs`) + migrate 9 consumers

**Files:**
- Modify: `frontend/src/components/shared/SegmentedTabs.tsx` — new API (below); remove `panelIdPrefix` prop (internal API, all consumers migrated in this task)
- Modify consumers: `src/modules/settings/ui/SettingsPage.tsx` (mount-all), `src/modules/attendance/ui/AttendancePage.tsx`, `src/modules/notifications/ui/InboxPage.tsx`, `src/modules/tenant-workspace/ui/account/AccountPage.tsx` (orphan-panel three → `active` wrapper), `src/modules/reports/ui/ReportsPage.tsx`, `src/modules/recruitment/ui/RecruitmentPage.tsx`, `src/modules/employees/ui/EssPage.tsx`, `src/modules/performance/ui/PerformancePage.tsx`, `src/modules/notifications/ui/NotificationsPage.tsx` (conditional six → `active` wrapper)
- Test: create `frontend/tests/components/shared/segmented-tabs.test.tsx`

**Interfaces:**
- Consumes: Task 6. Produces (exact):
  - `SegmentedTabs({ tabs, active, onChange, idPrefix, panelMode = "none", "aria-label" })` where `panelMode: "none" | "active" | "all"`; tab `id` is always `${idPrefix}-tab-${key}` (`idPrefix` required when `panelMode !== "none"` — consumer supplies `useId()` result); `aria-controls` set on **all** tabs in `all` mode, **only the active** tab in `active` mode, never in `none` mode. Keyboard roving/automatic activation unchanged.
  - `SegmentedTabPanel({ idPrefix, tabKey, activeKey, keepMounted, className, children })` → `<section role="tabpanel" id={`${idPrefix}-panel-${tabKey}`} aria-labelledby={`${idPrefix}-tab-${tabKey}`}>`; renders children when `tabKey === activeKey` or `keepMounted`; when `keepMounted` and inactive, render with `hidden` (Settings pattern).
  - Recorded decision (code comment): `SegmentedTabs` = URL-backed workspace section tabs; Radix `Tabs` (paired panels) = in-page grouped tabs (payroll, organization). Two patterns intentional; no consumer migrates between them in this programme.

- [ ] **Step 1: Failing tests** — render harness (pattern from `tests/components/feedback/feedback-components.test.tsx`): `all` mode → every tab has `aria-controls` resolving to an existing panel id and each panel `aria-labelledby` resolves back; `active` mode → only active tab has `aria-controls`, panel follows `activeKey` change on rerender; `none` mode → no `aria-controls` anywhere; ArrowRight/Home/End still activate+focus. Run: FAIL.
- [ ] **Step 2: Implement** the API above (ids via consumer `useId()`; delete `panelIdPrefix`).
- [ ] **Step 3: Migrate consumers** — Settings: `panelMode="all"` + one `keepMounted` panel per tab (preserve its `<Activity hidden>` behaviour). Orphan-three: replace lone `role="tabpanel"` divs with `active` wrapper (delete the hand-rolled tabpanel). Conditional-six: wrap the conditional content block in one `active` panel (`tabKey={active}`), preserving lazy/conditional mounting and all URL params. Every consumer passes an `aria-label` to the tablist.
- [ ] **Step 4: Verify** — new tab tests PASS; targeted module suites (`settings`, `attendance`, `notifications`, `reports`, `recruitment`, `employees`, `performance`, `tenant-workspace`) PASS; `rg -n "panelIdPrefix" frontend/src` → 0; three gates PASS. Commit (API+tests, then consumers — or single commit if bisectability is not needed; prefer two).

### Task 8: `DataTable` contract fixes

**Files:**
- Modify: `frontend/src/components/shared/DataTable.tsx` — `Column<T>` gains `getSortValue?: (row: T) => string | number` and `getFilterValue?: (row: T) => string` (fallbacks: `String(row[key] ?? "")`); `DataTableProps<T>` gains `ariaLabel?: string` (passed to the desktop `<Table aria-label>`); server-mode guard `const serverPaged = total !== undefined && onPageChange != null` disables sort buttons and filter inputs (render plain header text) when true; clamp `page`/`Showing x–y` when `page > totalPages`; reset client page to 0 when `pageSize` prop changes; pager buttons gain `max-sm:min-h-11 max-sm:min-w-11`
- Test: extend the existing DataTable test file found by `rg -l "DataTable" frontend/tests` (create `frontend/tests/components/shared/data-table-contract.test.tsx` only if none exists)

**Interfaces:**
- Consumes: Task 7. Produces: `Column.getSortValue/getFilterValue` used by Batches 3–6 migrations; server-paged tables can never silently page-local-sort. No consumer changes in this task.

- [ ] **Step 1: Failing tests** — (a) column with `getSortValue` returning numeric minutes sorts `90` after `30` even though rendered labels are `"1h 30m"`/`"30m"`; filter matches `getFilterValue`; (b) with `total`+`onPageChange` set, a `sortable`+`filterable` column renders no button/input; (c) `ariaLabel` lands on the table element; (d) shrinking `total` below current `page` renders a sane range (no inverted `Showing 21–10`). Run: FAIL.
- [ ] **Step 2: Implement** per Files (sorting/filtering currently read raw `row[key]` around `DataTable.tsx:391,409` — route both through the new getters).
- [ ] **Step 3: Verify** — DataTable tests PASS; dashboard widget suites PASS (`bun test tests/components/dashboard`); three gates PASS. Commit.

### Task 9: Dialog inventory, `FormDialog` error slot, pilot migrations

**Files:**
- Create: `frontend/docs/DIALOG_INVENTORY.md` — one row per file importing `@/components/ui/dialog` with a `<DialogContent` that is not already a `FormDialog` root: `File | Contents | Disposition (migrate: Batch N / allowlist: reason) | dirty required?` (baseline expectation ≈75 files / 85 contents; reconcile counts, don't copy them blindly). Pre-decided allowlist reasons: print documents (`PayslipModal`, `Form16PartB`), show-once token reveal, read-only detail/result/preview dialogs (e.g. letter preview, saved-report results). Everything else defaults to migrate in its module batch.
- Modify: `frontend/src/components/shared/FormDialog.tsx` — flat `FormDialog` gains optional `error?: ReactNode` rendered as `<div role="alert">` between children and footer (Frame untouched)
- Modify pilots: `src/modules/billing/ui/PlanEditorDialog.tsx`, `src/modules/communications/ui/SurveyComposer.tsx`, `src/modules/documents/ui/SignatureDialog.tsx`, `src/modules/settings/ui/sections/RoleDialog.tsx`, `src/modules/employees/ui/EmployeeImportDialog.tsx`, `src/modules/approvals/ui/ApprovalWorkflowDialog.tsx` — migrate to `FormDialog` (`onSubmit`, `submitting`, `dirty` from RHF `formState.isDirty` where present, else minimal watch-based flag), preserving mutation payloads byte-for-byte
- Test: existing module suites + one new integration test in the pilot owner's suite (use RoleDialog: pending submit → Esc does not close; dirty → Esc shows discard confirm)

**Interfaces:**
- Consumes: Task 8. Produces: inventory consumed by Batches 3–6 plans; `FormDialog` flat props gain `error?: ReactNode`. Pilot migrations are the reference pattern (guard wiring) copied by later batches — payloads must not change.

- [ ] **Step 1: Inventory** — generate with `rg -l "@/components/ui/dialog"` + per-file `DialogContent` count; write `DIALOG_INVENTORY.md`; sanity-check totals against the audit (≈75/85) and explain any delta in the file header.
- [ ] **Step 2: Failing pilot test** — RoleDialog integration: submit-pending Esc keeps dialog open; dirty Esc routes to discard confirmation. Run: FAIL on current raw-Radix implementation.
- [ ] **Step 3: Error slot + migrate pilots** per Files. SignatureDialog keeps its legal-flow behaviour (canvas/signature state, submit payload) — only the shell/guard changes.
- [ ] **Step 4: Verify** — pilot test PASS; suites for billing/communications/documents/settings/employees/approvals PASS; inventory counts in PR body; three gates PASS. Commit (inventory+slot, then pilots).

### Task 10: Axe wiring + a11y/visual E2E shell journeys

**Files:**
- Modify: `frontend/package.json`, `frontend/bun.lock` — add devDependency `@axe-core/playwright` (`bun add -d @axe-core/playwright`)
- Create: `frontend/e2e/axe.ts` — `export async function expectNoSeriousA11yViolations(page: Page)` using `AxeBuilder` from `@axe-core/playwright`, asserting zero `critical`/`serious` violations
- Create: `frontend/e2e/a11y.e2e.ts` — journeys on existing fixtures: `/` (marketing home), `/login`, `/signup`, `/app/dashboard`; plus skip-link test: first Tab focuses the skip link, Enter moves focus to `#main-content`, on `/login` and `/app/dashboard`
- Test: the spec itself (Playwright, Chromium project)

**Interfaces:**
- Consumes: Tasks 4–9 merged in the branch. Produces: `expectNoSeriousA11yViolations` helper reused by every later batch's plan when it adds its route; initial route list above (later batches append theirs — dashboard/employees/payroll/ESS routes are added by Batches 3–5, not here).

- [ ] **Step 1: Install + helper + spec** per Files (copy fixture/auth patterns from `e2e/visual.e2e.ts` / `e2e/fixtures.ts`; do not invent new fixture shapes).
- [ ] **Step 2: Run** `bun run build && bun run e2e e2e/a11y.e2e.ts` (production standalone via existing `scripts/e2e-server.mjs` pattern). Expected: PASS. If a serious violation fires on a Batch-1 shell surface, fix the shell markup in this task; if it fires inside a not-yet-migrated module surface, exclude that route by not listing it (initial list is deliberately shell-only) and note it in the spec comment.
- [ ] **Step 3: Verify** `bunx tsc --noEmit` sees the new e2e files (tsconfig includes `e2e/`); three gates PASS (e2e run is additional). Commit (dep+lockfile together with spec).

---

## Follow-on plans (Batches 3–9 — one plan per batch gate, not this plan)

Each batch starts by invoking writing-plans again, consuming `frontend/docs/DIALOG_INVENTORY.md`, the audit counts in the spec, and the contracts above. Entry criteria and first deliverables:

| Batch | Entry criteria | First deliverable of its plan |
|---|---|---|
| 3 HR critical path | Batch 2 merged | Characterization pass for touched queues; `mobile:"primary"` + `getSortValue` adoption per table; dialog migrations for employees/attendance/leave/lifecycle/documents/expenses; ≥44px coarse targets in touched surfaces |
| 4 Payroll | Batch 3 merged | Payroll constraint checklist (spec §Payroll) turned into tests before any restyle; raw-table migrations (tax certificates row-expansion design first) |
| 5 ESS/manager | Batch 3 merged | ESS route added to `a11y.e2e.ts`; mobile command-centre pass |
| 6 Remaining modules | Batches 3–5 merged | Characterization baselines for assets/billing/documents/expenses (currently 0 tests); FE-006 zero-leftover verified against inventory |
| 7 Platform admin | Batch 6 (or parallel after Batch 2 — plan decides) | Platform shell depth in E2E (tenant detail, billing, plans, audit, monitoring) |
| 8 Marketing | Any time after Batch 1 | Landing mobile menu parity; header grammar convergence; snapshot refresh |
| 9 Runtime validation | Batches 3–8 merged | Playwright viewport projects (320/375/768/1024/1920, landscape, short-height, zoom-emulation where feasible), browser spot-matrix, lab CWV recording for named routes, sampled manual SR pass (named combos/journeys recorded in the batch report) |

## Spec coverage check

- Goals 1–2 (tokens/shell/labels): Tasks 2–5. Goal 3 (tables): Task 8 + Batches 3–4 adoption. Goal 4 (forms/dialogs): Task 9 + inventory-driven Batches 3–6. Goal 5 (feedback): Task 6 + module batches. Goal 6 (responsive/a11y verified): Task 10 now, Batch 9 matrix+SR.
- Decisions 1–5: Tasks 1, 10/Batch 9, 9+Batches 3–6, follow-on rule, Task 10/Batch 9 respectively.
- Payroll constraints, shell parity exceptions, brand/print pairing: Batch 4 plan (pairing tokens in Task 5 here).
