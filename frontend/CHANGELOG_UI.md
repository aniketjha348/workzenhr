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

## Verification status

Changes were authored through the connected GitHub repository API. A local Bun/Node runtime, browser session, production environment and Lighthouse process were not available in this execution.

Therefore the following are **not claimed as passed**:
- `bun test`
- `bun run typecheck`
- `bun run lint`
- `bun run build` / SEO build verifier
- Playwright E2E / visual snapshots
- Lighthouse
- axe-core
- Safari / Firefox / Edge manual checks

Run these from `frontend/` before merging:

1. `bun test`
2. `bun run typecheck`
3. `bun run lint`
4. `bun run build`
5. `bun run e2e`

Resolve any failures before merging. Then capture Lighthouse on a production-like build at mobile and desktop sizes, in light and dark themes.
