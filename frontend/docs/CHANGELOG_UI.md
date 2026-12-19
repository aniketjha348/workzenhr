# UI Change Log — `ui-audit-enhancement`

Baseline at branch creation: `main@5b616f6`. All gates were green before and after
(`bunx tsc --noEmit`, `eslint .`, `bun test` → 1272 pass / 1 skip, `next build` +
SEO gate).

---

## Commit 1 — `fix(a11y): correct card heading hierarchy (h1 to h2/h3, no skips)`

**Why:** `CardTitle` defaulted to `h3`. Cards placed directly under a page `h1`
produced `h1 → h3`, a level skip that breaks the outline screen-reader users
navigate by (WCAG 1.3.1, 2.4.6). 65 in-app `CardTitle` sites existed; only 10
were explicit, so most pages had the skip.

**Files (32):**

| File | Before | After |
|---|---|---|
| `src/components/ui/card.tsx` | `Tag = "h3"` | `Tag = "h2"` + rationale comment |
| `auth/ui/MfaCard.tsx` (1 title) | `<CardTitle>` | `<CardTitle as="h3">` |
| `employees/ui/EmployeeDetailJobTab.tsx` (4) | `<CardTitle>` | `<CardTitle as="h3">` |
| `employees/ui/EmployeeDetailTabs.tsx` (3) | `<CardTitle>` | `<CardTitle as="h3">` |
| `employees/ui/EmployeeHistorySection.tsx` (1) | `<CardTitle>` | `<CardTitle as="h3">` |
| `employees/ui/ProfileChangeRequestsCard.tsx` (1) | `<CardTitle>` | `<CardTitle as="h3">` |
| `employees/ui/ess/Ess*Card.tsx` (8 files, 8 titles) | `<CardTitle>` | `<CardTitle as="h3">` |
| `payroll/ui/PayrollRules.tsx` (2) | `<CardTitle>` | `<CardTitle as="h3">` |
| `payroll/ui/PayrollRunValidation.tsx` (1) | `<CardTitle>` | `<CardTitle as="h3">` |
| `payroll/ui/PayrollRunVariance.tsx` (1) | `<CardTitle>` | `<CardTitle as="h3">` |
| `platform-admin/ui/MonitoringPage.tsx` (2) | `<CardTitle>` | `<CardTitle as="h3">` |
| `platform-admin/ui/PlatformSettings*Sections.tsx` (6) | `<CardTitle>` | `<CardTitle as="h3">` |
| `platform-admin/ui/TenantDetailTabs.tsx` (2) | `<CardTitle>` | `<CardTitle as="h3">` |
| `reports/ui/{Attrition,Headcount}Report.tsx`, `{Celebrations,DashboardActivity,LeaveSummary,PendingLeaves,WhosOut}*` (7 files, 8 titles) | `<CardTitle>` | `<CardTitle as="h3">` |
| `tenant-workspace/ui/account/Account{Preferences,Profile,Security}Section.tsx` (6) | `<CardTitle>` | `<CardTitle as="h3">` |

47 explicit `h3` conversions. Cards that are *sections* (an `h1` page with titled
regions) now read `h1 → h2` with their inner cards at `h3`; cards sitting directly
under the page title read `h1 → h2`.

**Verification:** `tsc` clean, `eslint` clean, `bun test` 1272 pass / 1 skip,
`next build` OK. No existing test asserted the old `h3` default.

---

## Commit 2 — `fix(ui): move status colours and micro text onto design tokens`

| File:line | Before | After |
|---|---|---|
| `attendance/ui/ShiftRosterBoard.tsx:64` | `border-violet-500/30 bg-violet-500/10 text-violet-600 dark:text-violet-400` | `border-danger/25 bg-danger-subtle text-danger` |
| `attendance/ui/ShiftRosterBoard.tsx:65` | `border-rose-500/30 bg-rose-500/10 text-rose-600 dark:text-rose-400` | `border-neutral/25 bg-neutral-subtle text-muted-foreground` |
| `employees/ui/EmployeeLifecycleStrip.tsx:72` | `border-emerald-600/30 bg-emerald-50 text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-400` | `border-success/25 bg-success-subtle text-success` |
| `employees/ui/ProfileCompletenessCard.tsx:83` | `text-emerald-600` | `text-success` |
| `attendance/ui/AttendanceToday.tsx:242` | `text-[11px]` | `text-2xs` |
| `attendance/ui/ShiftRosterBoard.tsx:197` | `text-[11px]` | `text-2xs` |
| `attendance/ui/ShiftRosterBoard.tsx:251` | `text-[10px]` | `text-2xs` |
| `attendance/ui/ShiftRosterBoard.tsx:272` | `text-[11px]` | `text-2xs` |
| `attendance/ui/ShiftRosterBoard.tsx:315` | `text-[11px]` | `text-2xs` |
| `attendance/ui/ShiftRosterBoard.tsx:317` | `text-[10px]` | `text-2xs` |
| `payroll/ui/PayrollRunActions.tsx:154` | `text-[11px]` | `text-2xs` |
| `communications/ui/SurveyResponseDialog.tsx:166` | `text-[11px]` | `text-2xs` |
| `communications/ui/AnnouncementCard.tsx:360` | `text-[10px]` | `text-2xs` |

**Effect:** chips follow dark mode and tenant branding with no per-hue `dark:`
twins; status colour has one source (`STATUS_TONES`); micro-text uses the
documented 11 px step. A 10 px badge gains 1 px — the intended functional floor.

**Deliberately not changed:** marketing section preview colours (illustration
palette, see DESIGN_SYSTEM §6). The `MobileTabBar` count bubble was later moved
to `text-2xs` in Commit 4 (`leading-none` inside the 16 px dot keeps it fitting).

---

## Commit 3 — `feat(seo): add metadata and noindex for token-gated public pages`

**New files:**

- `src/app/contractor/layout.tsx` — title "Contractor portal", `noindex, nofollow`
- `src/app/offers/[id]/layout.tsx` — title "Your offer", `noindex, nofollow`
- `src/app/preboarding/[id]/layout.tsx` — title "Preboarding details", `noindex, nofollow`

**Why layouts:** the three pages are `"use client"` and cannot export `metadata`.
They previously inherited the site-wide "HRMS Software in India" title. Two open
candidate links with the same favicon and tab title also made browser-tab
identification ambiguous for HR staff. All three are token-gated and carry
candidate PII, so they must never be indexed; `noindex, nofollow` is now explicit
rather than relying on `robots.txt` discovery.

**Verification:** `next build` output lists `◐ /offers/[id]` and
`◐ /preboarding/[id]`; `verify-seo-build: OK (https://workzenhr.in, 24 sitemap URLs)`.

---

## Commit 4 — `fix(seo): align robots policy with noindex and tenant deep links`

| File | Before | After |
|---|---|---|
| `src/app/robots.ts` | Disallowed `/login`, `/signup`, `/features`, `/product`, `/faq`, `/resources`, `/solutions`, hiding their `noindex` shell from crawlers. | Disallows only `/api/`, `/spa`, `/admin`, `/app`; public noindex routes are crawlable so Google can read `noindex`. Same policy is repeated for the AI user-agent groups. |
| `src/shared/constants/spa-routes.ts` | `TENANT_SEGMENTS` missed `feed`, `surveys`, `inbox`. | Added all three; comment kept in sync with `TenantRoutes`. |
| `src/components/layout/router-history.client.ts` | `SECTION_TITLES` had no Team feed, Surveys, Inbox, Account. | Added titles (`Team feed`, `Surveys`, `Inbox`, `Account`). |
| `src/modules/marketing/ui/landing/LandingSections.tsx` | Shared landing/guide shell had no skip link and no `main#main-content`. | Added first-focusable `Skip to content` link and `main#main-content` with `tabIndex={-1}`. |
| `src/modules/communications/ui/FeedPage.tsx` | `text-[10px]` Today badge. | `text-2xs`. |
| `src/modules/tenant-workspace/ui/MobileTabBar.tsx` | `text-[10px]` badge count. | `text-2xs` (keeps `leading-none` inside the 16 px dot). |
| `src/modules/marketing/ui/sections/Integrations.tsx` | `text-[10px]` + raw emerald status pill. | `text-2xs` + `success`/`success-subtle` semantic pill. |
| `src/components/ui/card.tsx` | Stray extra spacing in `CardContent` `cn(...)`. | Clean `cn("px-5", className)`. |
| `tests/seo/site-origin.test.ts` | Asserted `/resources` was disallowed. | Asserts private paths are disallowed and public noindex routes (`/login`, `/signup`, `/resources`) are not. |
| `tests/seo/robots-policy.test.ts` (new) | — | Regression tests for robots policy, `/spa` noindex metadata, and SPA allowlist coverage of every sidebar `/app/*` destination. |

**Verification:** `bunx tsc --noEmit` clean, `npx eslint .` clean, `bun test`
1275 pass / 1 skip / 0 fail (121 files), `next build` OK and
`verify-seo-build: OK (https://workzenhr.in, 24 sitemap URLs)`.

---

## Docs

- `docs/AUDIT_REPORT.md` — scored audit, findings table, roadmap, assumptions.
- `docs/DESIGN_SYSTEM.md` — tokens, component contracts, usage rules, anti-patterns.
- `docs/CHANGELOG_UI.md` — this file-by-file record.

---

## Not changed (and why)

| Item | Reason |
|---|---|
| Marketing section colours | Illustration palette; intentional (DESIGN_SYSTEM §6). |
| `!important` in 3 print stylesheets | Scoped to `@media print` + a body flag; the correct mechanism for print isolation. |
| 114 raw `<button>` elements | Most are chips, drag handles and inline text actions where `Button` would add wrong semantics; spot checks found labels and states present. |
| `publicFetch` / `Field` duplication in public pages | Real cleanup, but touches security-sensitive token handling; left for a dedicated PR (roadmap item 3). |
| Dialog grid responsiveness | Enumerated in the report and roadmap; each change is local but needs eyeball verification on a device, which this environment cannot provide. |
| Lighthouse / axe run | Not captured in this environment. The production build passed, but the local server failed on the machine's Node v27 alpha (`headers.hasOwnProperty is not a function` inside Next.js middleware). Re-run on a supported Node 20–24 runtime. |

---

## Final verification summary

- `bunx tsc --noEmit` — passed (exit 0).
- `npx eslint .` — passed (exit 0).
- `bun test` — 1275 passed, 1 skipped, 0 failed across 121 files.
- `NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in NEXT_PUBLIC_SITE_ORIGIN=https://workzenhr.in bun run build` — passed; SEO build verification reported 24 sitemap URLs.
- Browser, Lighthouse and axe checks — not run because the local Next server could not start under Node v27 alpha; see the table row above.
