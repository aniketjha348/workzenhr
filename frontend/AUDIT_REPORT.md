# WorkZenHR Frontend Audit Report

**Audit snapshot:** 19 December 2026  
**Audited baseline commit:** `6d140c59bd811c123ea1f4373e6de13762abbad0`  
**Repository:** aniketjha348/workzenhr  
**Scope:** `frontend/` — app routes, components, modules, design system, tests, E2E and frontend docs  
**Branch:** `ui-audit-enhancement`

## Executive summary

WorkZenHR is a substantial multi-surface HRMS product, not a small dashboard. Its frontend already has a credible enterprise foundation: semantic design tokens, light/dark themes, tenant branding, permission-aware navigation, route-level lazy loading, shared data/form primitives, accessible touch targets, a mobile employee command centre, a privacy-conscious PWA shell, and meaningful automated tests.

The strongest improvement opportunity is not a wholesale redesign. It is consistency at the edges: status-colour contrast, focus management when workflows change, reduced-motion-safe programmatic navigation, complete tab semantics, consistent dialog safeguards, and simpler task flows in dense areas such as payroll and recruitment.

This branch implements two merged audit passes of targeted fixes and documents a design-system baseline. Broad module redesign remains phased so payroll, permissions, tenant isolation, route contracts and business logic are not changed in one risky sweep.

## Scope and method

### Repository inventory

A recursive Git tree inspection of the exact audit baseline commit `6d140c59bd811c123ea1f4373e6de13762abbad0` found:

| Inventory | Count |
|---|---:|
| Tracked files under `frontend/` | 848 |
| Source files under `frontend/src/` | 710 |
| Product modules | 20 |
| Module UI files | 437 |
| TSX module UI files | 397 |
| Frontend test files/specs | 100 |
| Playwright E2E TypeScript files | 8 |

The 20 modules are approvals, assets, attendance, auth, billing, communications, documents, employees, expenses, leave, lifecycle, marketing, notifications, payroll, performance, platform-admin, recruitment, reports, settings and tenant-workspace.

### Review approach and limitations

The audit inventoried the tracked frontend tree, mapped application surfaces and navigation, inspected the shared shell/router/design tokens and representative high-risk flows, and rechecked previous frontend audits dated 16–17 December against the current source. Cross-cutting source searches covered warning colours, smooth scrolling, dialog patterns, route semantics and public-link token handling.

This is a repository-level static audit. It does **not** claim that every one of the 848 files was read line-by-line or that every screen was exercised in a live browser. The repository `main` branch advanced after this baseline was captured; review the current PR diff and re-run checks against the merged result before deployment. Findings distinguish source-verified observations from browser/runtime checks that remain outstanding.

## Stack and architecture

| Concern | Current implementation |
|---|---|
| Runtime/framework | Node 20–26 supported; Next.js 16.5.1; React 19.3.1 |
| Language | TypeScript 5.9.3 |
| Styling | Tailwind CSS 4.3.5, global CSS and CSS custom-property tokens |
| UI primitives | Radix UI, shadcn-style components and Lucide |
| Client data | TanStack Query 5; typed same-origin API client |
| Client state | Zustand 5 session store and local component state |
| Forms/validation | React Hook Form 7 + Zod 4, plus some module-local forms |
| Tables/charts | TanStack Table 8; Recharts |
| Motion | Framer Motion 12 and CSS transitions |
| Routing | Next App Router for public/server pages plus a History API router for SPA surfaces |
| Testing | Bun test, Testing Library, happy-dom, Playwright E2E and visual snapshots |
| PWA | Static/generic-shell caching; API responses and mutations are not cached or queued |

The product has three primary surfaces: marketing, tenant workspace and platform administration. Tenant and platform subdomains map public paths to internal `/app` and `/admin` route segments. Public pages such as `/`, `/pricing` and `/hrms-software` are server-rendered; authenticated modules are mainly client-rendered inside lazy-loaded shells.

## Information architecture

- **Public marketing:** Home; HRMS software; Payroll software; Pricing; About; Contact; Product evidence; Demo; Careers; Privacy; Terms; Security; DPA.
- **Authentication:** Tenant login; MFA; Verify email; Forgot password; Reset password; Signup (Workspace → Owner account → tenant login).
- **Tenant workspace — Overview:** Dashboard; My Workspace; Inbox.
- **Tenant workspace — People & Org:** Employees; Onboarding & Exit; Organization; Documents; Letters.
- **Tenant workspace — Time & Talent:** Attendance; Leave; Recruitment; Performance.
- **Tenant workspace — Operations & Pay:** Payroll; Expenses; Assets; Helpdesk; Approvals.
- **Tenant workspace — Workspace:** Announcements; Polls; Notifications; Integrations; Reports; Settings.
- **Platform administration:** Dashboard; Tenants; Tenant detail; Subscriptions; Billing; Plans; Platform users; Audit logs; Monitoring; Settings.

Navigation is filtered by permissions, feature flags and plan modules. This is presentation filtering only; server-side authorization remains authoritative.

## Dimension scores

Scores are qualitative static-review estimates, not automated benchmark results. They should be replaced or supplemented by runtime evidence after the browser matrix and performance runs.

| Dimension | Score / 10 | Assessment |
|---|---:|---|
| 1. Visual design & design system | 7.8 | Strong token/theme foundation; raw status-colour and one-off spacing/radius escape hatches still need gradual convergence. |
| 2. Layout & responsiveness | 8.0 | Desktop sidebar, mobile sheet, bottom navigation and mobile table fallbacks exist. Short screens, tablet, 320px and 200% zoom need measured verification. |
| 3. UX & user flows | 7.6 | Core employee, HR, manager and payroll tasks exist. Payroll density, inbox naming and form consistency need refinement. |
| 4. Component quality | 7.5 | Good shared primitives, but large workflow components and mixed dialog patterns raise maintenance cost. |
| 5. Accessibility | 7.6 | Skip links, focus rings, touch targets and reduced-motion CSS exist. Signup step focus and complete tab-panel relationships needed work. |
| 6. HTML quality | 8.2 | Server-rendered public pages, metadata, semantic regions and structured data are present. Tokenised public routes need browser verification. |
| 7. CSS quality | 7.8 | Central tokens and restrained elevation are good. Motion/layer tokens and wider token adoption were incomplete. |
| 8. JavaScript/TypeScript quality | 8.0 | Typed API layer, explicit permissions, lazy routes and tests are strong. Some UI modules remain large and form patterns vary. |
| 9. Performance / Core Web Vitals | 7.4 | Lazy loading, query reuse and server-rendered marketing routes are good. No fresh Lighthouse or RUM p75 baseline was available. |
| 10. Interaction & motion | 7.2 | Motion is restrained and CSS reduced-motion exists. Direct smooth-scroll calls still bypass the preference. |
| 11. Cross-browser / device | 7.0 | Modern CSS and browser APIs are used; no live Safari, Firefox, Edge or device matrix was run in this pass. |

## Findings register

| ID | Severity | Category | File:line | Problem / user impact | Recommended fix | Effort | Status |
|---|---|---|---|---|---|---|---|
| FE-001 | P1 | Visual / contrast | `frontend/src/styles/tokens.css:65` | Light-theme `--warning` was a bright amber with only about 3.2:1 contrast against white in the token-colour calculation. Warning text on pale surfaces becomes harder to read. | Darken the light warning token while retaining the dedicated warning foreground and brighter dark-mode value; add regression coverage. | S | Fixed in this branch |
| FE-002 | P1 | LCP / SSR visibility | `frontend/src/modules/marketing/ui/sections/Hero.tsx:34` | The hero parent began in the hidden variant. Because the homepage is server-rendered, the main heading could be invisible until hydration and animation start. | Render the hero visible in the server HTML; animate only supporting elements or avoid hiding the LCP heading. | S | Fixed in this branch |
| FE-003 | P1 | Accessibility / signup | `frontend/src/modules/auth/ui/SignupPage.tsx:9,168–219`; `frontend/src/modules/auth/ui/signup/WorkspaceStep.tsx:46`; `AccountStep.tsx:41` | Moving from Workspace to Account replaces the content without moving focus to the new step heading. Keyboard and screen-reader users can remain at a stale context. | Focus the new step heading after a step transition and cover this with a test. | S | Fixed in this branch |
| FE-004 | P2 | Reduced motion | `frontend/src/components/layout/router-core.client.ts:116–124`; `frontend/src/modules/marketing/ui/MarketingApp.tsx:54,119`; `frontend/src/modules/employees/ui/ProfileCompletenessCard.tsx:36` | Explicit `scrollIntoView({behavior:"smooth"})` calls bypass the CSS reduced-motion rule. | Centralise a reduced-motion-aware scroll helper and use it for all identified programmatic scrolls. | S | Fixed in this branch |
| FE-005 | P2 | Accessibility / tabs | `frontend/src/components/shared/SegmentedTabs.tsx:21–65` | SegmentedTabs exposes tablist/tab and keyboard roving, but has no paired tabpanel API or controlled panel relationship. | Add a panel contract/primitive and migrate consumers with tests; do not add dangling `aria-controls`. | M | Open |
| FE-006 | P2 | Interaction consistency | `frontend/src/components/shared/FormDialog.tsx`; `FormDialogFrame.tsx`; module dialog files | Shared FormDialog has submit and unsaved-change guards, while several modules compose Radix dialogs directly. Dismissal, focus restoration and error recovery can vary. | Inventory direct form dialogs; migrate high-risk/long forms incrementally, retaining specialised layouts where needed. | L | Open |
| FE-007 | P2 | Information architecture | `frontend/src/modules/tenant-workspace/services/navigation.ts`; `MobileTabBar.tsx`; `NotificationBell.tsx` | Inbox (action centre) and Notifications (notification history) are valid but distinct destinations; their labels do not fully explain the difference. | Use task-oriented names such as “Action inbox” and “All notifications” and align sidebar, mobile navigation, command palette and bell copy. | S | Open |
| FE-008 | P2 | Component architecture | `frontend/src/modules/payroll/ui/FbpTab.tsx`; `recruitment/ui/PipelineTab.tsx`; `employees/ui/organization/OrgChartSection.tsx`; `reports/ui/ReportBuilder.tsx` | Several workflow components combine presentation, interaction state and domain transformations, increasing review and test complexity. | Extract stable domain subflows and pure transforms without moving route/mutation ownership or changing API behaviour. | L | Open |
| FE-009 | P2 | Responsive verification | `frontend/e2e/mobile.e2e.ts`; `frontend/e2e/visual.e2e.ts`; `frontend/src/components/shared/DataTable.tsx` | Existing mobile coverage includes basic phone screens/overflow but does not establish a 320/375/768/1024/1440/1920 matrix, 200% zoom, landscape, short-height or virtual-keyboard coverage. | Extend the browser matrix around payroll, employee detail, long dialogs, leave calendar, reports, platform admin and ESS. | M | Open |
| FE-010 | P2 | Performance measurement | `frontend/src/components/shared/WebVitals.tsx`; `frontend/src/app/layout.tsx`; `frontend/package.json` | Web Vitals collection is mounted globally, but this pass had no access to production RUM storage or a fresh lab run. No verified current p75 metrics are available. | Confirm telemetry is retained and actionable; capture mobile/desktop p75 and Lighthouse on a production-like build. | M | Open |
| FE-011 | P3 | Cross-browser validation | `frontend/src/app/globals.css`; `frontend/src/styles/tokens.css`; `frontend/src/components/ui/*` | Modern CSS colour functions, masks, backdrop filters and browser APIs need runtime validation across supported browsers. | Maintain a browser support matrix and add real browser checks for representative screens. | M | Open |
| FE-012 | P3 | Design-system governance | `frontend/src/styles/tokens.css`; `frontend/src/app/globals.css`; `frontend/src/components/ui/*` | The token layer covered colour, type, radius and elevation but lacked documented motion-duration/easing and z-layer conventions. | Adopt the added motion/layer tokens for new/touched code; migrate old values gradually after overlay regression tests. | M | Partial |
| FE-013 | P1 | Semantics / accessibility | `frontend/src/components/ui/card.tsx:31` | `CardTitle` defaulted to `h3`, so cards directly under a page `h1` skipped a heading level (WCAG 1.3.1 / 2.4.6). | Default to `h2`; pass `as="h3"` for nested cards (47 call sites updated across employee, payroll, platform-admin, reports, account and ESS cards). | M | Fixed in this branch |
| FE-014 | P1 | SEO / crawl policy | `frontend/src/app/robots.ts:9` vs `frontend/src/app/spa/page.tsx:10` | `robots.txt` disallowed public pages that serve the `noindex` SPA shell (`/login`, `/signup`, `/resources`, legacy anchors). Google cannot read a noindex directive on a blocked URL. | Disallow only `/api/`, `/spa`, `/admin`, `/app`; keep public noindex routes crawlable. Add regression tests in `frontend/tests/seo/robots-policy.test.ts` and `site-origin.test.ts`. | S | Fixed in this branch |
| FE-015 | P1 | Routing / IA | `frontend/src/shared/constants/spa-routes.ts:40`; `frontend/src/components/layout/router-history.client.ts:23` | `TENANT_SEGMENTS` missed `feed`, `surveys` and `inbox`, so stripped subdomain URLs could 404 on refresh; tab titles missed the new sections. | Add the three segments to the allowlist and add `Section_TITLES` entries (`Team feed`, `Surveys`, `Inbox`, `Account`). Add allowlist test coverage. | S | Fixed in this branch |
| FE-016 | P2 | Metadata / privacy | `frontend/src/app/contractor/layout.tsx`; `frontend/src/app/offers/[id]/layout.tsx`; `frontend/src/app/preboarding/[id]/layout.tsx` | Client-only token-gated pages could not export metadata, inherited the site title and were indexable with candidate PII. | Add server `layout.tsx` files with route titles and `robots: { index: false, follow: false }`. | S | Fixed in this branch |
| FE-017 | P2 | Accessibility | `frontend/src/modules/marketing/ui/landing/LandingSections.tsx:72` | Shared landing/guide shell had no skip link and `<main>` had no `#main-content`. | Add first-focusable `Skip to content` link and `main#main-content`. | S | Fixed in this branch |
| FE-018 | P2 | Design tokens | `ShiftRosterBoard.tsx`, `EmployeeLifecycleStrip.tsx`, `AnnouncementCard.tsx`, `FeedPage.tsx`, `MobileTabBar.tsx`, `Integrations.tsx`, payroll/ESS/account/reports cards | Raw palette status chips and `text-[10px]`/`text-[11px]` one-offs bypassed the semantic status and type scales. | Map chips to `success`/`warning`/`info`/`danger`/`neutral`; move micro text to `text-2xs` (zero arbitrary micro sizes remain in `src`). | S | Fixed in this branch |
| FE-019 | P2 | ARIA / pricing | `frontend/src/modules/marketing/ui/sections/Pricing.tsx:74` | Billing-cycle `Tabs` rendered triggers without any `TabsContent`, so active triggers had `aria-controls` pointing at a missing id (axe `aria-valid-attr-value`, critical). | Replace the two-option tab control with a labelled button group using `aria-pressed`, matching the existing segmented visual. | S | Fixed in this branch |
| FE-020 | P2 | Heading order | `frontend/src/components/shared/EmptyState.tsx`, `RestrictedState.tsx`, `DataTable.tsx`, `SurveysPage.tsx` | Page-level empty and restricted states defaulted to `h3`, creating `h1 -> h3` skips on payroll, surveys and restricted routes (axe `heading-order`). | Default `RestrictedState` and `DataTable` empty states to `h2`; use `h2` for the surveys page empty state. Explicit `headingLevel` override remains available for nested contexts. | S | Fixed in this branch |
| FE-021 | P2 | Visual / contrast | `frontend/src/styles/tokens.css`; marketing preview/sidebar components | Light `--info` and `--danger` text on their subtle backgrounds, marketing preview text using `text-muted-foreground/80`, and sidebar active/avatar tints failed axe `color-contrast`. | Darken info/danger tokens; remove marketing opacity modifiers; use foreground-colour text for sidebar active labels and avatar initials. | S | Fixed in this branch |
| FE-022 | P2 | ARIA / naming | `CommandPalette.tsx`, `ProfileMenu.tsx`, `DashboardKpis.tsx` | Triggers and KPI tiles had `aria-label` values that did not include their visible text (axe `label-content-name-mismatch`). | Make accessible names include visible text, or rely on visible content where appropriate. | S | Fixed in this branch |
| FE-023 | P2 | Accessibility / tables | `frontend/src/components/shared/DataTable.tsx`; employee/asset/leave/etc. column files | Action columns with empty headers rendered `th` elements with no accessible name (axe `empty-table-header`). | DataTable now supplies an accessible header for empty headers, including action columns. | S | Fixed in this branch |
| FE-024 | P3 | Reduced motion | `frontend/src/modules/marketing/ui/sections/HeroPreview.tsx` | Hero preview always animated from opacity 0 and ignored reduced-motion preference. | Use `useReducedMotion` so reduced-motion users get a visible initial state. | S | Fixed in this branch |

## Verified clean / strengths

- The public homepage is server-rendered from `frontend/src/app/page.tsx`; metadata, FAQ structured data, pricing and sections are present in the server component tree.
- Public offer and preboarding links use URL fragments for new bearer tokens and scrub legacy query tokens through `frontend/src/shared/utils/public-token.ts`. Legacy query links can still expose a token on the first request; a future one-time exchange to a scoped HttpOnly cookie would close that residual gap.
- `NotificationBell` rejects protocol-relative targets before navigation; do not reintroduce the older open-redirect finding.
- Pricing fetch uses a five-second timeout, claim deep links are URL-encoded and offer/preboarding tokens are scrubbed; these older findings are already fixed and are not listed as open.
- Service worker policy avoids caching API payloads and does not queue mutations. Preserve this privacy-first behaviour.
- Existing E2E covers marketing → pricing → signup, tenant auth/MFA, HR admin, manager/employee ESS, platform admin, mobile and a small visual baseline set.
- Global CSS respects reduced-motion for CSS transitions/animations. Direct programmatic scroll was a separate gap and is fixed in this branch.

## Quick wins implemented

1. Increased light-mode warning-token contrast while retaining dark-mode warning.
2. Removed the hidden initial state from the server-rendered marketing hero.
3. Focus the newly active signup step heading after a Workspace/Account transition.
4. Centralised scroll behaviour so reduced-motion users receive immediate scrolling.
5. Made `CardTitle` default to `h2` and corrected 47 nested card headings.
6. Moved status chips and all remaining micro-text one-offs onto design tokens.
7. Added server metadata and `noindex` for contractor, offer and preboarding token pages.
8. Fixed the robots/noindex conflict for public SPA routes, with regression tests.
9. Added `feed`, `surveys` and `inbox` to the tenant SPA allowlist and tab titles.
10. Added a skip link and `#main-content` landmark to the shared landing/guide shell.

## Structural improvements still recommended

- Complete the shared tab/tabpanel contract.
- Standardise dialog safeguards and form error recovery across remaining direct Radix dialog callers.
- Decompose high-cost UI flows in payroll, recruitment and report builder by domain responsibility.
- Clarify action-inbox versus notification-history vocabulary.
- Expand visual testing across dense screens, themes, viewport sizes and short-height devices.
- Measure production Core Web Vitals and error telemetry before performance redesign.

## Prioritised roadmap

| Order | Batch | Work | Exit criteria |
|---|---|---|---|
| 1 | Foundation | Token contrast, focus/motion fixes | Token tests and signup/scroll tests pass |
| 2 | Shared interaction patterns | Tab-panel API, dialogs, forms, feedback states | Keyboard/axe and unit coverage for shared patterns |
| 3 | HR admin critical path | Dashboard, employees, attendance, leave | Role-specific workflows pass E2E and mobile checks |
| 4 | Payroll | Monthly process cockpit, setup/compliance navigation, payslip review | Existing payroll actions and deep links remain intact |
| 5 | Employee and manager | ESS home, inbox, approvals, mobile navigation | Employee/manager journeys pass on phone/tablet |
| 6 | Other modules | Recruitment, lifecycle, documents, expenses, reports, settings | Representative regression coverage per module |
| 7 | Platform administration | Tenants, billing, plans, audit and monitoring | Role/permission and responsive verification |
| 8 | Runtime validation | Browser matrix, Lighthouse, RUM p75 | Real reports recorded; no guessed scores |

## Assumptions and limitations

- Product/audience inferred from the repository: Indian HRMS SaaS for HR administrators, managers, employees, candidates, contractors and platform operators.
- Preserve the current stack, route model, API contracts, permissions, feature gates, tenant boundaries and plan entitlements.
- “Modern” means calm, consistent and operationally clear, not decorative redesign or generic card grids.
- No local browser, Lighthouse, axe-core, live screen-reader session or production account journey was available in this pass. Those results are explicitly outstanding.
- Scores are qualitative static-review estimates, not substitutes for runtime accessibility/performance evidence.
- Line references apply to the main-branch source snapshot used for this audit.
