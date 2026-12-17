# UI Code-Level Enrichment Audit — WorkZen HR frontend

Date: 2026-12-17 · Scope: `frontend/` (Next.js 16, React 19, Tailwind 4, 432 tsx, ~86k lines)

## Shipped (top P0 batch, 2026-12-17)

- Per-page chunk preload: `modules/tenant-workspace/ui/page-loaders.ts`, wired into `TenantApp.tsx` sidebar hover/focus; `PageLoading.tsx` now has route-shaped variants (dashboard/table/detail/form).
- Add/Edit employee is a 3-step wizard: `components/shared/FormWizard.tsx` + `EmployeeFormDialog.tsx` (Personal → Job → Salary & access, per-step validation, Back/step-jump, focus management).
- Theme fixes: light `--chart-2` deepened to `oklch(0.52 0.11 186)` (5.09:1 on white, was 3.94:1); `ApprovalProgress.tsx` status icons now use `text-success` / `text-warning`.
- Verified: `tsc --noEmit` clean, `eslint .` clean, `bun test` 895 pass / 1 skip / 0 fail, `next build --webpack` exit 0.

### Leave module data layer (P0 #5, first module end-to-end)

- New `modules/leave/services/`: `leave-keys.ts` (key factory + cross-module keys), `leave-api.ts` (typed endpoints + DTOs), `leave-queries.ts` (query/mutation hooks with toasts + `leaveKeys.all` invalidation).
- Refactored all 7 leave UI files (`MyLeaveRequests`, `LeaveApprovals`, `LeaveCalendar`, `LeaveBlackouts`, `LeaveTypes`, `LeaveTypeDialog`, `ApplyLeaveDialog`) plus the cross-module `reports/ui/PendingLeavesCard.tsx`, which previously patched the leave endpoint inline and invalidated a non-matching `["tenant","leave"]` key (stale Leave tab after a dashboard decision).
- New tests: `tests/modules/leave/leave-services.test.ts` (keys, URL building, response normalisation, hook cache/invalidation).
- Verified after: 904 pass / 1 skip / 0 fail (63 files).
- Not done here: i18n key extraction; optimistic updates for approvals (multi-level chains keep a row pending, so removal would be incorrect until the server replies).

### Attendance module data layer (P0 #5, second module end-to-end)

- New `modules/attendance/services/`: `att-keys.ts` (all caches under `["att"]` + family roots + shared `["tenant-settings"]`), `att-api.ts` (records/boards/corrections/holidays/shifts/assignments/swaps endpoints + write bodies), `att-queries.ts` (18 query/mutation hooks), `att-biometric-api.ts` + `att-biometric-queries.ts` (biometric devices, connectors, tokens, mappings, events).
- Refactored all 12 API-touching UI files: `AttendanceToday`, `AttendanceMe`, `AttendanceRecords`, `AttendanceCorrections`, `AttendanceHolidays`, `AttendanceShifts`, `CorrectionDialog`, `ShiftAssignments`, `ShiftAssignmentDialog`, `ShiftSwaps`, `ShiftSwapDialog`, `BiometricTab`. UI now holds one invalidation (`attendanceKeys.all`) for the bulk-corrections action and calls service functions everywhere else.
- New tests: `tests/modules/attendance/attendance-services.test.ts` (key factory, URL/body contracts incl. read_all scoping + abort signal forwarding, hook cache/invalidation).
- Verified after: 919 pass / 1 skip / 0 fail (65 files), `tsc` + `eslint` clean, `next build --webpack` exit 0.

### Employees module data layer (P0 #5, third module end-to-end)

- New `modules/employees/services/`: `employee-keys.ts` (one key factory for directory, detail, profile sections, custom fields, organization and every ESS card; values byte-identical to the old inline literals so cross-module invalidations keep landing), `employee-api.ts` (typed CRUD, status/rehire/reset, CSV import/export, profile sections, custom fields, org entities, salary revision + document upload/download), `employee-queries.ts` (queries + mutations with toasts and the module's invalidation sets).
- New `employee-ess-api.ts` + `employee-ess-queries.ts`: ESS summary, punch in/out, quick leave request (server `INSUFFICIENT_BALANCE` / `OVERLAP` mapped to friendlier copy), FBP allocations/proofs/catalog, tax declarations/proofs/certificates. Reuses payroll's `normalizeFbpList` / `normalizeFbpProofList` / `FBP_PLANS_QUERY_KEY` so ESS and payroll share one cache and the same wire tolerance.
- Refactored all 26 API-touching employees files: `EmployeesPage`, `EmployeeDetailPage`, `EmployeeDetailTabs`, `EmployeeFormDialog`, `EmployeeStatusDialog`, `RehireDialog`, `ResetPasswordDialog`, `SalaryRevisionDialog`, `UploadDocumentDialog`, `EmployeeImportDialog`, `EmployeeHistorySection`, `EmployeeProfileSections`, `EmployeeProfileSectionDialogs`, `EmployeeCustomFieldsSection`, `CustomFieldsDefsAdmin`, `OrganizationPage`, `OrgChartSection`, `DeleteEntityDialog`, `organization-bits`, `EssPage`, `EssCheckInCard`, `EssMyRequestsCard`, `EssTaxCertificatesCard`, `EssTaxDeclarationsCard`, `EssFbpCard`, `ess/useFbpCatalog`. Only `use-employee-options.ts` (the shared cross-module employee picker, `["tm","employees","options"]`) still calls the API directly by design.
- New test: `tests/modules/employees/employee-services.test.ts` (19 tests — key literals, list/status/profile/custom-field/org URL + body contracts, ESS endpoints, hook cache + invalidation, overlap-copy mapping).
- Verified after: `tsc --noEmit` clean, `eslint .` clean, `bun test` 927 pass / 1 skip / 0 fail (63 files), `next build --webpack` exit 0.

## Baseline health (measured)

| Check | Result |
|---|---|
| `npx tsc --noEmit` | pass |
| `npx eslint .` | pass (but 26 rules disabled in `eslint.config.mjs`) |
| `bun test` | 876 pass, 1 skip, 0 fail — 3,885 expect() across 57 files (16.5s) |
| Copy/paste (`artifacts/jscpd`) | 3.96% duplicated lines, 299 clones |
| TODO/FIXME/HACK | 0 |
| `any` usage | 4 |
| `console.*` | 6 |
| Raw `fetch(` outside api client | 9 (public portals + WebVitals; acceptable) |

Foundation is clean. The items below are enrichment (depth/consistency/scale), not repair.

## P0 — highest leverage

### 1. i18n is wired but not adopted
- Only 3 files import `@/shared/i18n` (`EssPage`, `AccountPreferencesSection`, `account-preferences.client`).
- Catalogue: ~69 keys in `src/shared/i18n/messages/en.ts` / `hi.ts`; 325 module tsx files hold hardcoded English.
- Fix: extract keys per module starting with nav (`tenant-workspace/services/navigation.ts`), page headers, common actions, empty states. `translate()` already has en fallback + `{var}` interpolation. Add a lint guard / test that fails on new hardcoded UI literals in `src/modules/*/ui` where a key exists.

### 2. Per-page chunks are not preloaded; skeletons are generic
- `TenantApp.tsx:36-53` uses `lazy(() => import(...))` per page; `preload-surfaces.ts` only warms the 10 top-level surfaces, so hover/focus on sidebar items warms nothing.
- Live cold route paint measured 2.3–3.2 s.
- `PageLoading.tsx` is one dashboard-shaped skeleton for every route.
- Fix: export a `PAGE_LOADERS` map from `TenantApp` (same memoized promise as `lazy`), call it on sidebar `onMouseEnter`/`onFocus`, and prefetch the page's primary query key with `queryClient.prefetchQuery`. Add route-shaped skeletons or a generic table skeleton variant.

### 3. No E2E, no automated a11y
- No Playwright/Cypress, no axe, no Storybook. Tests are happy-dom characterization (layout/contrast not verifiable — noted in test comments).
- Fix: Playwright smoke for 6 flows (login → dashboard, add employee, apply leave, approve request, payroll run read, signup step 1-2); add `axe-core` assertions to `/tests/setup.ts` or a `tests/a11y.spec.tsx` wrapper around key primitives (Dialog, DataTable, Field, Tabs).

### 4. Add-employee is a single 31-input dialog
- `EmployeeFormDialog` + `EmployeeFormSections` + `EmployeeFormSalaryLoginSections` render identity, employment, salary and login in one scrollable dialog (verified live).
- No shared wizard primitive: stepper logic is inline in `ExitFlowFormDialog.tsx` and `PayrollRunSummary.tsx`.
- Fix: create `components/shared/FormWizard.tsx` (step state, `aria-current="step"`, back/next, per-step validation) and split Add employee into 3 steps; reuse for exit flow and payroll run.

### 5. Query keys + service hooks are ad hoc
- `src/modules/*/services` exists in only 6 of 20 modules; 155 files call `api.get/post` inline in components.
- Query keys are inline arrays with duplicates (`["approvals-inbox"]` x3, `["assets"]` x4).
- Fix: add `*queryKeys` factory per module and extract hooks (`useEmployees`, `usePayrollRuns`, …). Central invalidation becomes one call; pages get testable and cache-friendly.

## P1 — consistency and depth

### 6. Optimistic updates almost absent
- 6 of 109 mutation files use `onMutate`/`setQueryData`.
- Add for approvals approve/reject, leave approve, status toggles, notification read, checklist ticks.

### 7. DataTable depth (`components/shared/DataTable.tsx`, 645 lines)
Has: sorting + `aria-sort`, per-column text filters, client/server pagination, row selection + bulk bar, mobile card branch.
Missing: column visibility picker, density control, sticky header, row expansion, virtualization (>200 rows), saved views (persist filters+sort).
`use-url-state.client.ts` exists and is used in 33 files — extend for saved views.

### 8. Tokens: motion, z-index, colour escape hatches
- No motion tokens in `tokens.css`; only 4 framer-motion files (all marketing). Reduced-motion is handled in `globals.css:202`.
- Arbitrary z-index: `z-[60]` (2), `z-[100]` (3). Add `--z-sticky/dropdown/overlay/modal/toast`.
- 91 arbitrary `[Npx]`/`[Nrem]`/`[#hex]` values.
- Raw palette classes: `modules/approvals/ui/ApprovalProgress.tsx:31,33` (`text-emerald-600`, `text-amber-600`) → use `text-success` / `text-warning`; 18 marketing files use raw `emerald-*` instead of tokens (same hue, so visually consistent, but blocks per-tenant theming on public pages).
- Measured contrast: light mode `--chart-2` legend text 3.94:1 at 12px (below AA 4.5). Darken `chart-2` for light or use `text-muted-foreground` for chart legends.

### 9. Six modules have no tests
`assets`, `expenses`, `approvals`, `documents`, `communications`, `billing` (notifications has 1 file).
Add characterization tests following `tests/modules/payroll/payroll-characterization.test.tsx`.

### 10. ESLint config disables 26 rules
`no-explicit-any`, `no-unused-vars`, `prefer-const`, `no-console`, `react-hooks/exhaustive-deps` (warn) etc.
With 4 `any` and 6 `console` calls in the tree, re-enabling these is nearly free and will prevent drift.

### 11. No client error/usage monitoring
Only custom `WebVitals.tsx` POST + `AppErrorBoundary`. Wire Sentry (or OpenTelemetry) into `ErrorPages.tsx` boundary and the vitals endpoint.

### 12. Formatting helpers only partially adopted
`src/shared/utils/format.ts` (`inr`, `fmtDate`, `formatNumber`, `timeAgo`) exists, but there are 35 raw `Intl`/`toLocale*` calls and 39 hardcoded `₹` in modules. Route all through `format.ts` with the i18n locale tag (`LOCALE_TAGS`).

## P2 — nice-to-have
- Component catalogue (Storybook or a `/design` internal route) for the 26 UI primitives + 35 shared components.
- Command palette: add quick actions (currently nav + quick-actions service) and recent items.
- Expand keyboard map beyond Ctrl/⌘+K (help dialog only lists 5 shortcuts).
- Dependency audit (`knip`/`depcheck`) — 26 UI primitives, some likely unused.
- `DialogContent` (`components/ui/dialog.tsx:53`) does not pass `aria-describedby={undefined}` when no description, which triggers Radix dev warnings from ad-hoc dialogs.

## GitHub issues #17–#68 — shipped and closed decisions (2026-12-17)

All 13 open GitHub issues were triaged and resolved in the working tree; the two Hindi localization issues were closed as won't-do on the product owner's explicit decision (English-only UI for now).

| Issue | Outcome |
| --- | --- |
| #17 / #18 | Deploy hardening: `gate` job (merged-PR check into `main`), `ci-gate` single required check, OIDC-only AWS deploy (`infra/iam/setup-github-oidc.sh`, role ARN fail-fast, static keys removed), `infra/github/protect-main.sh` + docs. Free private repo caveat documented (branch protection API 403; gate lives in workflow). |
| #23 | Nonce-based CSP (`src/shared/security/csp.ts`, per-request nonce in `proxy.ts`, `NonceProvider`, layout JSON-LD nonce), `'unsafe-inline'` script removed, `connect-src 'self'`, Caddyfile comment updated, tests added. |
| #67 | PWA: `public/sw.js` (same-origin static/app-shell only, never `/api` or cross-origin), `ServiceWorkerManager` update toast + reload, cache clearing through `clearClientCache()`, manifest `lang/dir`, `tests/shared/pwa/service-worker.test.ts`, `frontend/docs/PWA.md` (Web Push deferred). |
| #66 | Shift + schedule: backend `GET /attendance/my-schedule` (`MyScheduleService`, holiday/weekly-off/assigned-shift resolution, 9 JUnit tests), frontend `attendanceKeys.mySchedule*`, `useMySchedule`, `TodayShiftBlock` on ESS and `My schedule` attendance tab, 9 tests. |
| #61 | ESS Home mobile command centre: mobile-first `EssPage` header/chips, permission/feature/plan-aware quick actions (`essQuickActionsFor`, includes Request WFH), `?action=new` deep links wired in leave/helpdesk/expenses/attendance corrections/WFH, manager cards, `MobileBottomNav` (Home, Attendance, Inbox badge, Me), tests. |
| #62 | Mobile Me/Profile hub: `AccountProfileSection` identity header, "Editable by you" one-tap cards (security, preferences, notifications), HR-managed detail rows with request-to-HR Helpdesk path, documents/tax shortcuts gated by module access, no fake upload or completeness score, tests. |
| #63 | Unified Inbox (`/app/inbox`): Needs action (approvals) + Updates (notifications) tabs, actionable leave and WFH rows, offline notice pausing feed fetch, mark-all-read, error retry, employee without approver permissions never calls the approvals inbox, tests. |
| #64 | Work From Home end to end: Flyway `V52__wfh_requests.sql` (`wfh_policy`, `wfh_request`, RLS + grants), `WfhRequest/WfhPolicy` entities, `WfhServiceImpl` (tenant policy limits, holiday/weekly-off-aware working days, per-request/month caps, notice, half-day rules, WFH and leave overlap via new `EmployeeLeaveOverlapPort`, audit + notifications), `WfhController` (`/attendance/wfh/requests|policy`), approval chain `WFH` module + inbox summary port, new permissions `attendance:request_wfh` / `attendance:approve_wfh` in backend + frontend catalog, WFH attendance tab + request/policy dialogs + deep link, quick actions, Inbox decisions, backend 11 tests and frontend 7 tests. |
| #68 | Brand entity: `/about`, `/contact`, `/evidence` pages backed by `modules/marketing/brand-entity.ts` with verified facts only (no invented ratings/customers/awards), Organization JSON-LD extended (`alternateName`, `contactPoint`, `areaServed`), page-level AboutPage/ContactPage/WebPage JSON-LD, footer/nav/sitemap links, updated `llms.txt` brand disambiguation (not affiliated with workzenhr.com), 6 tests. |
| #45 | Playwright E2E + visual regression: `playwright.config.ts` (desktop 1440×900 + mobile Pixel 7 projects, frozen clock, deterministic API fixtures in `e2e/fixtures.ts`, production standalone server via `scripts/e2e-server.mjs`), 7 spec files covering marketing→signup, tenant auth/MFA/expiry, HR admin wizard/attendance/payroll, ESS + manager inbox approve/reject (leave + WFH), platform admin tenant creation, visual snapshots (shell, table, dialog, mobile marketing/ESS/tenant dashboard) and keyboard/accessible-name checks; Linux baselines committed; CI `e2e` job uploads report + failure traces. 22/22 passing on Linux (Playwright v1.66.0-noble container). |
| #43 / #48 | **Closed as won't-do** — product decision: English-only UI. Lightweight locale provider and Devanagari font fallback stay in place; no Hindi translation rollout. |

### Verification gate (after these batches)

- `npx tsc --noEmit` — clean
- `npx eslint .` — clean
- `bun test` — 980 pass / 1 skip / 0 fail (71 files, 4329 expect calls)
- `npx next build --webpack` — exit 0
- `npx playwright test` (Linux container, CI=1) — 22 pass / 0 fail
- Backend `bash ./mvnw -B -ntp test` — 2634 tests, 0 failures, 0 errors (59 DB-backed integration tests skipped locally without `WORKZENHR_VERIFY_DB_URL`)
