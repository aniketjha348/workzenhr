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

## Verification status

Verified locally after both passes were merged:

- `bunx tsc --noEmit` — passed (exit 0)
- `npx eslint .` — passed (exit 0)
- `bun test` — 1279 passed, 1 skipped, 0 failed across 122 files
- `NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in NEXT_PUBLIC_SITE_ORIGIN=https://workzenhr.in bun run build` — passed; `verify-seo-build: OK (https://workzenhr.in, 24 sitemap URLs)`

Still outstanding (not claimed as passed):

- Playwright E2E / visual snapshots and the 320–1920 responsive matrix
- Lighthouse / axe-core / real-browser light + dark checks — the local production server failed on this machine's Node v27 alpha (`headers.hasOwnProperty is not a function` inside Next.js middleware) before pages rendered; re-run on a supported Node 20–24 runtime
- Safari / Firefox / Edge manual checks

Recommended before merging to main: run `bun run e2e` on supported Node, then capture Lighthouse and axe on a production-like build at mobile and desktop in light and dark themes.
