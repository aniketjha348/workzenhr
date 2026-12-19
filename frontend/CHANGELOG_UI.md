# WorkZenHR UI Changelog

**Branch:** `ui-audit-enhancement`  
**Date:** 19 December 2026  
**Base:** `main` @ `6d140c59bd811c123ea1f4373e6de13762abbad0`

## Documentation added

| File | Change |
|---|---|
| `frontend/AUDIT_REPORT.md` | Frontend inventory, architecture map, information architecture, 11-dimension scores, source-grounded findings, quick wins, structural recommendations and explicit limitations. |
| `frontend/DESIGN_SYSTEM.md` | Product design principles, current token model, typography, palette, layout patterns, component usage, accessibility, motion and governance rules. |
| `frontend/CHANGELOG_UI.md` | This implementation record. |

## Code changes

| File | Before | After | User impact |
|---|---|---|---|
| `frontend/src/styles/tokens.css` | Light `--warning` token was too bright for repeated text/icon use on pale surfaces. | Light warning token deepened; dark warning unchanged. Motion-duration, easing and layer tokens added. | Better legibility for pending/due/warning states and clearer shared design conventions. |
| `frontend/tests/styles/tokens.test.ts` | Token presence and mapping checks only. | Regression assertions for warning and motion/layer tokens. | Prevents accidental removal/drift of the new baseline. |
| `frontend/src/modules/marketing/ui/sections/Hero.tsx` | Hero parent started in hidden state and animated to visible. | Server render starts visible using `initial={false}`. | Main heading is no longer hidden while waiting for hydration. |
| `frontend/src/modules/auth/ui/SignupPage.tsx` | Signup step changes did not move focus to the new step context. | Focus moves to the new step heading after Workspace/Account transitions. | Better keyboard and screen-reader orientation. |
| `frontend/src/modules/auth/ui/signup/WorkspaceStep.tsx` | Step heading was not programmatically focusable. | Shared signup-step heading ID, `tabIndex={-1}` and visible focus styling added. | Provides a usable focus target. |
| `frontend/src/modules/auth/ui/signup/AccountStep.tsx` | Step heading was not programmatically focusable. | Shared signup-step heading ID, `tabIndex={-1}` and visible focus styling added. | Provides a usable focus target. |
| `frontend/src/shared/utils/scroll.ts` | No shared reduced-motion-aware JS scroll helper. | Added pure preference mapping plus browser-safe preferred behaviour. | Single policy for programmatic scrolling. |
| `frontend/src/components/layout/router-core.client.ts` | Section navigation always requested smooth scrolling. | Uses shared preference-aware scroll behaviour. | Respects reduced motion. |
| `frontend/src/modules/marketing/ui/MarketingApp.tsx` | Marketing anchor navigation always requested smooth scrolling. | Uses shared preference-aware scroll behaviour. | Respects reduced motion. |
| `frontend/src/modules/employees/ui/ProfileCompletenessCard.tsx` | Profile-section jumps always requested smooth scrolling. | Uses shared preference-aware scroll behaviour. | Respects reduced motion. |
| `frontend/tests/shared/utils/scroll.test.ts` | No test for scroll preference mapping. | Tests reduced-motion → auto and normal-motion → smooth. | Protects the accessibility behaviour. |
| `frontend/tests/modules/auth/signup-deferred-decisions.test.tsx` | Signup test did not verify focus after a step transition. | Test asserts that the Account heading receives focus after advancing. | Protects the focus hand-off. |

## Merged audit pass additions

A second audit pass was merged into this branch and then verified locally.

| File | Before | After |
|---|---|---|
| `frontend/src/app/robots.ts` | Disallowed public noindex routes (`/login`, `/signup`, `/resources` and legacy anchors). | Disallows only `/api/`, `/spa`, `/admin`, `/app`; public noindex shells stay crawlable so Google can read `noindex`. |
| `frontend/src/shared/constants/spa-routes.ts` | `TENANT_SEGMENTS` missed `feed`, `surveys`, `inbox`. | Added all three; SPA allowlist test now covers every sidebar destination. |
| `frontend/src/components/layout/router-history.client.ts` | Tab titles missing for new sections. | Added `Team feed`, `Surveys`, `Inbox`, `Account`. |
| `frontend/src/components/ui/card.tsx` + 32 card callers | `CardTitle` defaulted to `h3` (heading level skip). | Defaults to `h2`; 47 nested cards pass `as="h3"`. |
| `frontend/src/modules/marketing/ui/landing/LandingSections.tsx` | No skip link / `#main-content` in the shared landing shell. | Added first-focusable skip link and `main#main-content`. |
| `frontend/src/app/contractor/layout.tsx`, `offers/[id]/layout.tsx`, `preboarding/[id]/layout.tsx` (new) | Token-gated client pages had no metadata/noindex. | Server layouts with route titles and `noindex, nofollow`. |
| `ShiftRosterBoard.tsx`, `EmployeeLifecycleStrip.tsx`, `AnnouncementCard.tsx`, `FeedPage.tsx`, `MobileTabBar.tsx`, `Integrations.tsx`, payroll/ESS/account/reports cards | Raw palette chips and `text-[10px]`/`text-[11px]` one-offs. | Semantic status tokens and `text-2xs`; zero arbitrary micro sizes remain in `src`. |
| `frontend/tests/seo/robots-policy.test.ts` (new), `site-origin.test.ts` | Only `/resources` disallow was asserted. | Tests lock the private-only disallow policy, `/spa` noindex, and SPA allowlist coverage. |

## Browser verification pass

Ran Playwright smoke checks against the production build on Node 24 (public and signed-in routes with API fixtures):

- Public routes `/`, `/pricing`, `/login`, `/signup`, `/resources`, `/hrms-software` at 375/768/1024/1440 widths: no horizontal overflow.
- Signed-in routes `/app/dashboard`, `/app/employees`, `/app/payroll`, `/app/feed`, `/app/surveys`, `/app/inbox` at 375 and 1440 widths: no horizontal overflow and no heading-level skips after the fixes below.
- Pricing billing cycle now exposes a labelled `group` of `aria-pressed` buttons instead of tabs without panel content; the critical axe `aria-valid-attr-value` violation is gone (`/`, `/login`, `/resources`).
- Empty/restricted states use `h2` at page level (payroll, surveys, restricted routes).
- Axe follow-up: colour-contrast, `label-content-name-mismatch`, `svg-img-alt` and `empty-table-header` findings were then fixed. The production-build axe run now reports 0 violations on `/`, `/login`, `/resources`, `/pricing`, `/signup`, `/hrms-software` and `/app/dashboard`, `/app/employees`, `/app/payroll`, `/app/feed`, `/app/surveys`, `/app/inbox`.

## Verification status

Verified locally after both passes were merged:

- `bunx tsc --noEmit` — passed (exit 0)
- `npx eslint .` — passed (exit 0)
- `bun test` — 1279 passed, 1 skipped, 0 failed across 122 files
- `NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in NEXT_PUBLIC_SITE_ORIGIN=https://workzenhr.in bun run build` — passed; `verify-seo-build: OK (https://workzenhr.in, 24 sitemap URLs)`
- Rebuilt with the CI E2E env (`NEXT_PUBLIC_BASE_DOMAIN="" NEXT_PUBLIC_SITE_ORIGIN=https://workzenhr.in`) and ran Playwright on temporary portable Node 24: `e2e/auth.e2e.ts`, `e2e/hr-admin.e2e.ts`, `e2e/manager-employee.e2e.ts`, `e2e/platform-admin.e2e.ts`, `e2e/marketing.e2e.ts` — 16 passed, 0 failed
- Added regression tests for the pricing billing-cycle control and page-level DataTable/RestrictedState headings; `bun test` 1280 passed, 1 skipped, 0 failed across 123 files
- Full visual/mobile snapshot suite was not verified on this Windows host: committed baselines are Linux-named (`-linux.png`); `e2e/visual.e2e.ts` and `e2e/mobile.e2e.ts` need the Linux CI runner (or freshly generated platform baselines) for screenshot comparison

Still outstanding (not claimed as passed):

- Visual/mobile snapshot comparison on Linux CI and the 320–1920 responsive matrix
- Lighthouse / axe-core / real-browser light + dark checks — the local production server failed on the machine's default Node v27 alpha (`headers.hasOwnProperty is not a function` inside Next.js middleware); re-run on Node 24 with the CI E2E build
- Safari / Firefox / Edge manual checks

Recommended before merging to main: let the Linux CI E2E job confirm snapshots, then capture Lighthouse and axe on a production-like Node 24 build at mobile and desktop in light and dark themes.

## Axe follow-up pass

Ran axe-core against the Node 24 production build after the browser verification pass:

- `frontend/src/styles/tokens.css`: darkened light `--info` and `--danger` so their text clears AA on subtle backgrounds.
- `frontend/src/modules/marketing/ui/sections/DashboardPreview.tsx`, `Footer.tsx`, `HeroPreview.tsx`: removed `text-muted-foreground/80` opacity modifiers.
- `frontend/src/modules/marketing/ui/sections/Pricing.tsx`: removed `opacity-70` from the inactive billing-cycle option.
- `frontend/src/modules/marketing/ui/sections/HeroPreview.tsx`: changed the `bg-emerald-600` badge to `bg-emerald-700`; hero preview now respects `useReducedMotion`.
- `frontend/src/modules/tenant-workspace/ui/TenantApp.tsx`, `frontend/src/modules/platform-admin/ui/PlatformApp.tsx`: active sidebar label now uses `text-foreground` on the brand tint.
- `frontend/src/modules/tenant-workspace/ui/ProfileMenu.tsx`: avatar initials now use `text-foreground`; trigger is no longer labelled with a mismatched aria-label.
- `frontend/src/modules/tenant-workspace/ui/CommandPalette.tsx`: trigger accessible name now includes its visible text.
- `frontend/src/modules/reports/ui/DashboardKpis.tsx`: clickable KPI tiles rely on their visible content for the accessible name.
- `frontend/src/components/shared/DataTable.tsx`: empty column headers (including action columns) now get an accessible label.
- Verification: axe-core reports 0 violations across the 12 tested public and authenticated routes; `bunx tsc --noEmit`, `npx eslint .`, `bun test` (1280 passed, 1 skipped, 0 failed across 123 files) and the production build all pass.
