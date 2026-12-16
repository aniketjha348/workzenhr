# UI Design System — actual frontend state

Status legend: **DONE (copied UI)** = code exists in `frontend/src` and the build passes (per `docs/reports/INTEGRATION_REPORT.md` / `docs/TASKS.md` Phase 0 evidence: "Frontend-only copy … DONE, build pass"). It does **not** mean the UI is wired to the Java backend — it is not (see §7). **PARTIAL** = present but incomplete/inconsistent. **TARGET** = required by master prompt §11, not observed in the inspected code.

This document cites only files actually inspected. Anything not listed was not verified — treat absence claims as "not observed in the files named", not proof of nonexistence everywhere.

Evidence inspected: `frontend/package.json`, `frontend/components.json`, `frontend/src/app/{layout,page,globals}.tsx|css`, `frontend/src/components/layout/AppRoot.tsx`, `frontend/src/components/ui/*` (24 files), `frontend/src/components/shared/*` (28 files listed), `frontend/src/modules/tenant-workspace/{ui/TenantApp.tsx,ui/RoleGate.tsx,ui/CommandPaletteBody.tsx,services/navigation.ts}`, `frontend/src/shared/middleware/client-api.client.ts`, `frontend/src/modules/payroll/ui/*` (grep for loading/error patterns), module `ui/` file listing under `frontend/src/modules/*/ui/*.tsx`.

---

## 1. Actual stack

From `frontend/package.json` (name `workzenhr-frontend`, version 0.2.1, Node `>=20 <27`):

| Layer | Actual |
|---|---|
| Framework | Next.js `^16.5.1`, React `^19.3.1` (+ React DOM), TypeScript `^5.9.3` |
| Styling | Tailwind CSS `^4.3.5` via `@tailwindcss/postcss`, `tw-animate-css` |
| Component system | shadcn/ui style `new-york`, base color `neutral`, CSS variables on (`frontend/components.json`); Radix primitives: accordion, alert-dialog, dialog, dropdown-menu, label, popover, progress, radio-group, select, slot, switch, tabs (package.json `@radix-ui/*`) |
| Icons | lucide-react (`components.json`: `"iconLibrary": "lucide"`) |
| Data/forms | TanStack Query `^5.108.6`, React Hook Form `^7.93.0` + `@hookform/resolvers`, Zod `^4.6.7` |
| Charts | Recharts `^2.15.4` |
| Toasts | Sonner `^2.0.8` (mounted in AppRoot; layout comment notes the old Radix toaster was removed as dead weight) |
| State/theme/motion | zustand `^5.1.0`, next-themes `^0.4.6`, framer-motion `^12.43.0`, date-fns, cmdk |

vs prompt §13 (Next.js + TypeScript + Tailwind + shadcn/ui, TanStack Query, React Hook Form, Zod, Recharts): the frontend list matches the copied code. The backend half of §13 (NestJS) was overridden by explicit stack decision: Java 25 + Spring Boot 3.5.16 (`docs/TASKS.md` header) — frontend expectations must target the Java `ApiResponse` envelope and `/api/v1/tenant/...` paths the Java controllers expose.

Routing architecture deviation (important): there is **one Next route** (`frontend/src/app/page.tsx` renders `AppRoot` for `/`), with an SPA hash router inside: `#/` marketing, `#/login`, `#/signup`, `#/admin/*` platform, `#/app/*` tenant (`frontend/src/components/layout/AppRoot.tsx` header comment). `frontend/src/app/` contains only `page.tsx`, `layout.tsx`, `error.tsx`, `global-error.tsx`, `not-found.tsx`, `opengraph-image.tsx`, `twitter-image.tsx` — **no per-module App Router routes and no `app/api/` handlers**. `layout.tsx` itself flags this: "revisit once the SPA is de-clientified into real routes". Code-splitting is manual: `lazy-pages.ts` loaders per surface in AppRoot + per-view `lazy()` imports in TenantApp, with `<Link>` intent-preload warming the same memoized chunks.

Scripts: `dev` (next dev -p 3000), `build` (`next build --webpack`), `start` (standalone server), `lint`, `typecheck`.

## 2. Tokens

All from `frontend/src/app/globals.css` (inspected in full):

- Tailwind v4 CSS-first config: `@import "tailwindcss"`, `@custom-variant dark (&:is(.dark *))`, `@theme inline` mapping semantic colors (`--color-background`, `--color-card`, `--color-primary`, `--color-sidebar-*`, `--color-chart-1..5`, `--color-ring`, `--color-border`, …) to CSS variables.
- Radius: `--radius: 0.625rem`, derived `sm/md/lg/xl` steps in `@theme inline`.
- Light (`:root`) and dark (`.dark`) OKLCH token sets for background/foreground/card/popover/primary/secondary/muted/accent/destructive/border/input/ring, chart palette (5 colors), and sidebar tokens. Base styling: all elements `border-border outline-ring/50`, body `bg-background text-foreground`, selection emerald tint.
- Brand: `--primary`/`--ring`/`--sidebar-primary` resolve through `--brand-primary` (light) / `--brand-primary-dark` (dark) with an emerald fallback, "overridable per tenant (see BrandTheme)" — `BrandTheme` is mounted in TenantApp with `session.tenant.brandColor`.
- Fonts: Geist Sans / Geist Mono via `next/font/google` in `app/layout.tsx`, exposed as `--font-geist-sans` / `--font-geist-mono`, wired to `--font-sans` / `--font-mono` in `@theme inline`. No custom type-scale tokens beyond Tailwind defaults were observed in globals.css — do not invent a type scale here; audit per page if needed.
- Print: `.print-root` / `.no-print` rules for payslips & invoices.

No token documentation/spec page was inspected; globals.css comments are the de-facto token docs.

## 3. Component inventory (actual)

shadcn/Radix primitives in `frontend/src/components/ui/` (24 files): accordion, alert, alert-dialog, badge, button, card, command, dialog, dropdown-menu, form, input, label, popover, progress, radio-group, select, sheet, skeleton, sonner, switch, table, tabs, textarea, tooltip.

Representative inspected implementations:

- `button.tsx`: `class-variance-authority` variants (default/destructive/outline/secondary/ghost/link) × sizes (default/sm/lg/icon), `size-4` svg rule, `max-sm:min-h-11`, `max-sm:size-11` on icon size, focus-visible ring, `aria-invalid` destructive ring, `asChild` via Radix Slot.
- `table.tsx`: thin semantic wrappers (`Table` with `overflow-x-auto` container, `TableHead scope="col"`, hover/selected row states) — no built-in sort/filter/pagination; those live in the shared DataTable/page layer (§5).
- `dialog.tsx`: Radix dialog; content `max-w-lg` default, `max-h-[calc(100dvh-2rem)] overflow-y-auto`, zoom/fade animations, sr-only close label; size overridden by callers via `className`.
- `form.tsx`: React Hook Form `FormProvider` + `Controller`-based field primitives (shadcn form pattern).

Shared components in `frontend/src/components/shared/` (28 files): `DataTable`, `FormDialog` (+ `FormDialogFrame`, `FormDialogParts`), `ConfirmDialog`, `ReviewNoteDialog`, `EmptyState`, `PageLoading`, `KpiSkeleton`, `InlineErrorMessage`, `ErrorPages` (NotFoundPage, WorkspaceNotFoundPage, ErrorFallback, AppErrorBoundary), `RestrictedState`, `PageHeader`, `StatCard`, `StatusBadge`, `FilterSelect`, `Field`, `SegmentedTabs`, `MutButton`, `ThemeToggle`, `UserAvatar`, `Logo`, `ColorDot`, `Charts`, `ChartCard`, `ChartBars`, `WebVitals`.

Module UI lives per-module under `frontend/src/modules/<module>/ui/*.tsx` (abbreviated from listing): tenant-workspace (TenantApp, RoleGate, CommandPalette(+Body), ProfileMenu, BrandTheme), payroll (PayrollPage/Runs/RunDetail, PayslipHistory, SalaryStructures, PayrollRules, LoansTab, LoanCreate/Detail dialogs, TaxCertificatesTab, TaxProofsDialog, EmployeeTaxProfiles, PayrollTds, Form16PartB, …), leave (LeavePage, MyLeaveRequests, LeaveApprovals, LeaveCalendar, LeaveTypes, ApplyLeaveDialog, LeaveReviewDialog, chips), attendance (AttendancePage/Records/Today/Me/Shifts/Holidays/Corrections + dialogs), employees (EmployeesPage, EmployeeFormDialog, EmployeeDetailPage, OrganizationPage, EssPage, SalaryRevisionDialog, ResetPasswordDialog, UploadDocumentDialog, column hooks), lifecycle, approvals, reports, settings (incl. StatutoryProfileSection), notifications, auth, billing, platform-admin, marketing, recruitment, performance, communications, documents, assets, expenses.

## 4. Shell structure (tenant workspace)

From `frontend/src/modules/tenant-workspace/ui/TenantApp.tsx` (inspected in full):

- **App surfaces** (`AppRoot.tsx`): `ThemeProvider attribute="class" defaultTheme="light" enableSystem disableTransitionOnChange` → `QueryClientProvider` → `AppErrorBoundary` → surface router + Sonner `Toaster` (top-right, richColors, closeButton). Splash fallback (logo tile + app name, `role="status"`) while session bootstraps or a lazy surface loads. Host-topology surface forcing via `parseHostTopology(hostname, NEXT_PUBLIC_BASE_DOMAIN)`: tenant host never mounts platform/marketing (`frontend/src/shared/tenant/host-topology.ts` — not read in full; behavior described by AppRoot comments), platform host locked to `#/admin`, cross-host admin redirects to `platform.<base>/login`. A `mhr:unauthorized` window listener logs out the matching surface on any non-auth 401.
- **Permission-aware navigation: EXISTS in the copied UI.** `TenantApp` filters `NAV` (`modules/tenant-workspace/services/navigation.ts`): item removed when `item.perm` fails `hasPerm(session.permissions, perm)` (`shared/permissions/permissions.ts`, not read in full) **or** feature fails (`features[feature] !== false && planModules.includes(feature)`). Empty groups dropped. `CommandPaletteBody` applies the same gating to nav and quick actions. Default landing: `employees:read` ⇒ `/app/dashboard`, else `/app/ess`.
  - Gaps in the data as inspected: NAV items for Attendance, Leave, Payroll, Performance, Documents carry `feature` but **no `perm`** — visibility is plan/feature-driven only; Approvals and Settings items carry neither `perm` nor `feature`. Route-level gating is inconsistent: `RoleGate` wraps only Organization (`org:read`), Lifecycle (`lifecycle:manage`), Recruitment (`recruitment:read`), Assets (`assets:read`), Reports (`reports:read`); Employees, Attendance, Leave, Payroll, Expenses, Performance and others render ungated (relying on nav hiding + page/API behavior). `RoleGate` shows `RestrictedState` when the permission is missing.
  - Caveat: this is UI-only filtering over a session object the (missing) backend must supply. It is **not** authorization; Java-side gates are TODO in every module doc.
- **Sidebar:** desktop sticky `h-screen`, `w-60` ↔ `w-[68px]` collapsed (persisted via session store `sidebarCollapsed`), brand tile (tenant `brandColor`/`logoText`/initials) + tenant name + plan/trial line, grouped nav with `aria-current="page"`, icon-only collapse with `sr-only` labels + `title`, collapse toggle with aria-label. Mobile: Radix `Sheet` from left (`w-64`) via topbar Menu button (`aria-label="Open navigation"`), closes on navigate.
- **Topbar:** sticky `h-14`, mobile menu trigger (lg:hidden), `CommandPaletteTrigger` (global search), right cluster: `NotificationBell`, `ThemeToggle`, `ProfileMenu` (name/email/role + logout). Maintenance banner under topbar when `session.tenant.maintenance.enabled`.
- **Content:** `main#main-content`, centered `max-w-7xl` column, `p-4 sm:p-6`, Suspense fallback `PageLoading`; footer with tenant name. Skip-to-content link (sr-only until focused) is present. **Breadcrumbs were not observed in TenantApp** — page-level `PageHeader` may provide titles/actions per page (not verified globally); entity/organization context switcher was not observed in the shell.
- **Forced password change:** `mustChangePassword` sessions get `ChangePasswordScreen` instead of the workspace.

Platform-admin and marketing shells exist as separate lazy surfaces (`PlatformApp`, `MarketingApp`) — not inspected in full; do not claim their internal patterns from this doc.

## 5. Patterns present in modules

- **Tables:** two layers. Primitives in `components/ui/table.tsx`; behavior in shared `DataTable.tsx` (inspected partially): desktop table vs mobile card branch via `useIsDesktop()` (`min-width: 768px`, `useSyncExternalStore`), `Column<T>` with optional `ariaSort`, memoized rows, keyboard-activatable rows (Enter/Space, focus-visible styling), `Skeleton` loading rows, `EmptyState` integration, pagination controls (ChevronLeft/Right imports). Per-module column hooks exist (`use-employee-columns.tsx`, `use-asset-columns.tsx`, `use-expense-columns.tsx`, `attendance-shift-columns.tsx`). Search/filter/sort/pagination/bulk-action/saved-view/export support varies by page — **not verified uniform**; prompt §11's full table checklist is PARTIAL at best and must be audited page by page.
- **Forms:** React Hook Form + Zod resolvers (deps present; `components/ui/form.tsx` inspected). Shared `FormDialog` shell: `Dialog > DialogContent > Header + children + Footer(Cancel+Submit)`, `submitting` guard in `FormDialogFrame` (direct `onOpenChange` calls bypass the guard — documented in code), custom footer/null-footer options. `Field`, `FilterSelect`, `FormDialogParts` provide field/footer atoms. Dirty-state handling, autosave, and inline/server-error conventions: **not verified** across modules — PARTIAL/TARGET (prompt §11 requires dirty-state handling + inline validation + server error display; presence of RHF/Zod does not prove adoption everywhere).
- **Dialogs:** Radix `Dialog` base, `AlertDialog` primitive available, `ConfirmDialog` + `ReviewNoteDialog` shared wrappers, and per-module dialogs (e.g. `ApplyLeaveDialog`, `LeaveTypeDialog`, `CorrectionDialog`, `SalaryRevisionDialog`, `LoanCreateDialog`, `SettlementPreviewDialog`, `ApprovalWorkflowDialog`). Destructive-action confirmation exists as a pattern (`ConfirmDialog`) but per-call-site adoption was not audited.
- **Tabs/cards/badges:** `Tabs`, `Card`, `Badge`, shared `StatCard`/`StatusBadge`/`SegmentedTabs` present.

## 6. States: empty / loading / error / permission-denied

Present as shared components and used in module UIs (evidence: grep over `modules/payroll/ui` found all four patterns in active use):

- **Loading:** `PageLoading` (layout-shaped pulse blocks, `role="status" aria-label="Loading page"`, used as TenantApp Suspense fallback), `KpiSkeleton`, ui `Skeleton`. Payroll examples: `EmployeeTaxProfiles` (`KpiSkeleton` → `InlineErrorMessage`), `PayrollTds`, `Form16PartB`.
- **Empty:** shared `EmptyState` (dashed border, icon in muted circle, title/description/action) — used e.g. in `SalaryStructures` via DataTable; per-page custom empties also exist (not audited).
- **Error:** `InlineErrorMessage` with retry (`onRetry` → TanStack `refetch`), used across payroll dialogs/tabs; `DataTable` takes `loading`/`error` props in payroll call sites (`PayrollRuns`, `PayslipHistory`, `LoansTab`); `AppErrorBoundary` + `ErrorFallback` + Next `error.tsx`/`global-error.tsx`/`not-found.tsx` for render/route failures; Sonner toasts for action results; `client-api` normalizes timeouts/network/non-JSON into `ApiClientError` with codes (`TIMEOUT`, `NETWORK_ERROR`, `HTTP_ERROR`, `INVALID_RESPONSE`).
- **Permission-denied:** `RestrictedState` via `RoleGate` (only on the gated routes listed in §4).

Coverage is real but uneven — some payroll files check only `isLoading` (e.g. `PayrollRunDetail`) without an error branch in the inspected grep. Per-module state coverage is an audit TODO, not a blanket DONE.

## 7. Backend wiring status (critical gap)

PARTIAL/TARGET — the frontend is **not wired to the Java backend**:

- API client (`frontend/src/shared/middleware/client-api.client.ts`) uses **relative same-origin URLs with cookie credentials** (`fetch(url, {credentials: "same-origin"})`, 30s timeout combining caller signal). No `NEXT_PUBLIC_API_*` base URL was found under `frontend/src/shared` (grep), and `frontend/src/app/` contains **no `api/` route handlers** to proxy or serve `/api/v1/...` in this copy.
- Therefore every module page that calls `/api/v1/tenant/...` will fail against the current frontend alone; a deployment decision is required (reverse proxy `/api` → Spring Boot, Next rewrites, or an env-configured base URL) before any vertical slice can be verified end-to-end. The Java controllers return the `ApiResponse` envelope the client expects (`{success,data,error}` family — confirm exact unwrap semantics in `client-api` when wiring).
- Session bootstrap (`useSessionStore.bootstrap`, `useTenantSession`) expects a backend auth/session API that does not exist yet (auth foundation IN_PROGRESS per TASKS Phase 1). Until then TenantApp renders with empty permissions/features (hide-all nav) or Splash.

## 8. Accessibility & responsive status (observed evidence only)

DONE (in code inspected):

- Global focus-visible system in `globals.css`: 2px `var(--ring)` outline + offset for links/buttons/tabs/menuitems/options/summary/tabindex targets, explicitly beating `outline-none` utilities; Button adds focus-visible ring/border.
- `prefers-reduced-motion: reduce` block collapsing animations/transitions/smooth scroll; press-nudge animation gated behind `no-preference`.
- Touch targets: `@media (max-width: 40rem)` forces 44px min height/width on buttons/menuitems; Button `max-sm:min-h-11` and icon `max-sm:size-11`; nav items `max-sm:min-h-11`.
- Semantic/ARIA present: skip-to-content link, `aria-label` on icon buttons (nav open, sidebar toggle), `aria-current="page"`, `role="navigation" aria-label="Workspace navigation"`, `role="status"` loading regions, sr-only labels in collapsed sidebar and dialog close, `TableHead scope="col"`, DataTable `ariaSort` + keyboard row activation, `aria-invalid` styling hooks in Button.
- Responsive shell: mobile Sheet nav, `sm:`/`lg:` breakpoints, DataTable mobile card branch, dialog `max-w-[calc(100%-2rem)]` + dvh max-height.

NOT verified (no evidence inspected — TARGET audit items): actual color-contrast ratios (light/dark/brand-override combinations), screen-reader passes, a keyboard-only walkthrough of each module dialog/table, dark-mode rendering of every module (tokens + `next-themes` + ThemeToggle exist; per-page dark QA unknown), reduced-motion behavior inside framer-motion/Recharts surfaces, focus trapping beyond Radix defaults. Do not claim WCAG conformance from this doc.

## 9. Gaps vs prompt §11 (honest TODOs)

| Prompt §11 requirement | Status |
|---|---|
| Light-first neutral system, dark mode | PARTIAL — tokens + class dark variant + ThemeToggle exist; per-page dark QA pending |
| Typography/spacing/semantic tokens, subtle borders, minimal shadows | PARTIAL — semantic OKLCH tokens + radius scale observed; no documented type/spacing scale beyond Tailwind defaults |
| Consistent tables/forms/cards/dialogs/tabs/badges/empty-loading-error | PARTIAL — shared components exist and are used; adoption uneven (see §5–6) |
| Accessibility: contrast, keyboard, focus, SR labels, reduced motion, responsive | PARTIAL — code evidence §8; conformance audit TODO |
| Collapsible sidebar, permission-aware nav | DONE (copied UI) — see §4 caveats; backend session/permissions TODO |
| Topbar: tenant identity, global search, quick actions, notifications, help, profile | PARTIAL — tenant brand, CommandPalette search + quick actions, NotificationBell, ProfileMenu present; dedicated Help entry not observed in topbar |
| Breadcrumbs, page title/contextual actions, org/entity context | PARTIAL — PageHeader exists per page (unverified coverage); breadcrumbs/entity switcher not observed in shell |
| Role-prioritized views (ESS vs manager vs admin) | PARTIAL — `/app/ess` vs `/app/dashboard` landing split + separate platform surface; manager/payroll-specific dashboards not verified as distinct shells |
| Forms: dirty state, inline validation, server errors, destructive confirmation, autosave | PARTIAL — RHF/Zod/FormDialog/ConfirmDialog present; dirty/autosave conventions unverified |
| Tables: search/filter/sort/pagination/bulk/saved views/export gating | PARTIAL — DataTable + per-page features; uniform coverage unverified |
| Every module: empty/loading/error/success/permission-denied | PARTIAL — components exist; per-module audit TODO (§6) |
| Every visible control behaves; disabled-with-explanation instead of fake buttons | NOT AUDITED — pages render against a missing backend, so many controls currently error rather than behave (§7) |
| Marketing sections without fabricated proof | NOT AUDITED in this pass — MarketingApp present in copy; content review is a separate task |

## 10. TODOs before claiming the design system "done"

1. Wire API base/proxy (§7) and verify one vertical slice (employees) end-to-end against Spring Boot, including `ApiResponse` unwrap and 401 handling.
2. Replace session-store fixture expectations with the real auth/tenant session contract; re-verify permission-aware nav + RoleGate coverage, and add `perm` to feature-only NAV items or document why feature-only is correct.
3. Audit every module page for empty/loading/error/permission-denied states, table features (search/filter/sort/paginate/bulk/export gates), and form conventions (dirty state, server-error display, destructive confirmation).
4. Run accessibility pass: contrast (both themes + tenant brand overrides), keyboard-only flows, screen-reader labels, reduced-motion with framer-motion/Recharts, 44px targets at 40rem and below.
5. Decide SPA-hash vs real Next routes (`layout.tsx` checkpoint comment) before deep-linking/SEO/print work expands; document the decision as an ADR.
6. Publish token/component usage guidance (this file + globals.css comments are currently the only docs); add Storybook-equivalent or docs page only if the team adopts one — do not invent tooling here.
