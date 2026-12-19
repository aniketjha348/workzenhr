# Frontend UI Audit — WorkZen HR

**Date:** 2026-12-19
**Branch:** `ui-audit-enhancement`
**Scope:** `frontend/` — Next.js 16.5 · React 19.3 · Tailwind CSS 4.3 · Radix + shadcn
primitives · TanStack Query/Table · zustand · react-hook-form · recharts · framer-motion
**Method:** full source read of the design layer, shells and representative module pages;
scripted AST/pattern sweeps over `src/modules/**`, `src/components/**`, `src/app/**`;
baseline gates (`bunx tsc`, `eslint .`, `bun test`, `next build` + SEO gate).

---

## Executive summary

This frontend is **not a greenfield audit target** — it is a mature, deliberately
systematised product. A token layer, semantic status colours, a type scale, two
elevation tokens, dark mode, focus-visible fallbacks, 44 px coarse-pointer targets
and `prefers-reduced-motion` are already in place, and 433 toast call sites mean
mutation feedback is broadly present. The work that mattered here was **closing
drift and fixing one systemic accessibility defect**, not rebuilding the system.

**What was wrong, and is now fixed**

1. **Systemic heading-level skip (WCAG 1.3.1 / 2.4.6).** `CardTitle` defaulted to
   `h3`. Every card placed directly under a page `h1` produced `h1 → h3`, which is
   a level skip in the outline screen-reader users navigate by. 65 in-app
   `CardTitle` sites; only 10 were explicit. Fixed by making `h2` the default and
   marking the 47 true subsections `as="h3"`.
2. **Raw palette colours with per-hue dark-mode twins** in the shift roster
   (`violet`, `rose`) and emerald literals in the lifecycle strip and profile
   completeness card. These now use the semantic tone ladder.
3. **Missing per-route metadata and crawl policy** on three token-gated public
   pages (`/contractor`, `/offers/[id]`, `/preboarding/[id]`) — client components
   that could not export `metadata`, inheriting the site-wide title and leaving
   candidate-PII pages indexable. Fixed with server `layout.tsx` files carrying
   titles plus `noindex, nofollow`.
4. **All remaining ad-hoc `text-[10px]`/`text-[11px]` sizes** folded onto the `text-2xs` step; zero arbitrary micro-text sizes remain in `src`.
5. **Conflict between robots.txt and noindex (SEO).** Public noindex routes
   (`/login`, `/signup`, `/resources` and legacy marketing anchors) were
   disallowed, which stops Google from reading their `noindex` directive.
   `robots.ts` now disallows only genuinely private/internal paths, and a test
   (`tests/seo/robots-policy.test.ts`) locks the policy.
6. **Tenant subdomain deep-link gap.** `TENANT_SEGMENTS` omitted `feed`,
   `surveys` and `inbox`, so stripped subdomain refresh URLs could 404. Added,
   with matching browser tab titles (`Team feed`, `Surveys`, `Inbox`, `Account`).
7. **Shared landing/guide shell skip link.** `LandingShell` lacked a skip link and
   `main#main-content`, unlike the home, workspace and platform shells. Added.

**What was checked and found sound** is listed under *Verified, not an issue*.

### Scores

| # | Dimension | Score | Basis |
|---|---|---|---|
| 1 | Visual design & design system | **8.5** | Tokens for colour/type/shadow/radius; semantic status layer; brand overrides. Drift limited to decorative marketing previews. |
| 2 | Layout & responsiveness | **8.5** | `Container` sizes, mobile-first grids, bottom-sheet dialogs below `sm`, dedicated mobile tab bar, table→card mobile rendering. |
| 3 | UX & flows | **8.5** | Empty/error/loading states everywhere sampled; optimistic-safe URL state; command palette; skip links; session-expiry UX. |
| 4 | Component quality | **8.5** | Complete primitive set with loading/error/disabled states; Radix-owned focus traps. ~114 hand-rolled `<button>` remain for icon/chip cases. |
| 5 | Accessibility (WCAG 2.2 AA) | **8.5** (was 7.5) | Focus, labels, live regions and touch targets are strong; heading hierarchy was the systemic gap — now fixed. |
| 6 | HTML quality | **8.5** (was 8) | JSON-LD, OG/Twitter, canonical, sitemap/robots gate. Three public pages lacked titles (fixed). |
| 7 | CSS quality | **7.5** | Token-driven; `!important` confined to 3 print stylesheets; marketing section uses intentional design-tool values. |
| 8 | JavaScript quality | **7.5** | Clean effect cleanup, no swallowed catches, no `window.confirm`, 0 `img` without alt. Duplicated `publicFetch`/form-field shells in public pages. |
| 9 | Performance | **7.5** | Surface + per-page lazy loading, memoised row components, deferred search, `optimizePackageImports`. No byte budget enforced in CI. |
| 10 | Interaction & motion | **8.5** | 150–200 ms state transitions, global press feedback, reduced-motion honoured; `MotionConfig reducedMotion="user"` on marketing. |
| 11 | Cross-browser / device | **8.5** | No unsupported CSS/JS found; logical use of `dvh`, `color-mix`, `:has`. |

### Findings

Severity: **P0** blocker · **P1** high · **P2** medium · **P3** polish.
Status column reflects this branch.

| ID | Sev | Category | File:line | Problem | Why it matters | Recommended fix | Effort | Status |
|---|---|---|---|---|---|---|---|---|
| A11Y-01 | P1 | Semantics | `src/components/ui/card.tsx:35` | `CardTitle` defaulted to `h3`; 47 top-level cards skips `h1 → h3` | Invalid heading outline for AT users; WCAG 1.3.1/2.4.6 | Default `h2`, explicit `h3` for subsections | M | **Fixed** |
| SEO-01 | P1 | SEO/privacy | `src/app/contractor/page.tsx:1`, `offers/[id]/page.tsx:1`, `preboarding/[id]/page.tsx:1` | Client pages cannot export `metadata`; inherited site title, indexable with PII | Wrong tab/social titles; candidate PII eligible for indexing | Server `layout.tsx` with title + `robots: noindex` | S | **Fixed** |
| SEO-02 | P1 | SEO | `src/app/robots.ts:9` vs `src/app/spa/page.tsx:10` | `robots.txt` disallowed public pages that serve the `noindex` SPA shell (`/login`, `/signup`, `/resources`, legacy anchors) | Google cannot read a noindex directive on a blocked URL; URLs can still be indexed | Disallow only `/api/`, `/spa`, `/admin`, `/app`; let public noindex shells be crawled | S | **Fixed** |
| ROUTE-01 | P1 | Routing/IA | `src/shared/constants/spa-routes.ts:40`, `src/components/layout/router-history.client.ts:23` | `TENANT_SEGMENTS` missed `feed`, `surveys`, `inbox`; tab title map missed the new sections | Direct refresh of stripped tenant URLs could 404; tabs lacked meaningful titles | Add the three segments and `SECTION_TITLES` entries | S | **Fixed** |
| DS-01 | P2 | Design system | `attendance/ui/ShiftRosterBoard.tsx:64` | Raw `violet-500`/`rose-500` chips with `dark:` twins | Breaks tenant branding + dark-mode token discipline | Map to semantic tone ladder | S | **Fixed** |
| DS-02 | P2 | Design system | `employees/ui/EmployeeLifecycleStrip.tsx:72`, `ProfileCompletenessCard.tsx:83` | Emerald literals for "done"/"complete" | Same green as `--success`, two sources of truth | Use `success`/`success-subtle` | S | **Fixed** |
| DS-03 | P2 | Type scale | attendance, communications, payroll, MobileTabBar, Integrations | `text-[10px]` / `text-[11px]` one-offs | Violates the documented scale; drifts silently | `text-2xs` (11 px); zero arbitrary micro sizes remain in `src` | S | **Fixed** |
| A11Y-03 | P2 | Accessibility | `src/modules/marketing/ui/landing/LandingSections.tsx:72` | `LandingShell` had no skip link and `<main>` had no `#main-content` id | Keyboard users had to tab through full header/footer on every landing and guide page | Add first-focusable `Skip to content` link and `main#main-content` | S | **Fixed** |
| DS-04 | P3 | Type scale | `marketing/ui/sections/*` | Raw `emerald/teal/amber` utilities and design-tool px values in preview mock-ups | Decorative preview must show a *plausible* product; binding it to `--success` would render darker than the real accent | Document as an intentional illustration palette (see DESIGN_SYSTEM §6) | — | Accepted |
| UX-01 | P2 | Responsive | `leave/ui/LeaveTypeDialog.tsx:286,330,371,402`, `attendance/ui/ShiftDialog.tsx:221`, `ApplyLeaveDialog.tsx:206` | `grid-cols-2/3` without a `sm:` prefix inside dialogs | At 375 px, fields compress to ~95 px each; date/time/number inputs become cramped but remain usable | `grid-cols-1 sm:grid-cols-2/3` | S | Open |
| UX-02 | P2 | Responsive | `leave/ui/ApplyLeaveDialog.tsx:233` | Start/end date pair rendered side by side on phones | Date inputs are the most space-hungry control in the app | Stack below `sm` | S | Open |
| JS-01 | P2 | Duplication | `app/offers/[id]/page.tsx:35`, `app/preboarding/[id]/page.tsx:49` | `publicFetch<T>` copied verbatim; local `Field`/`inputClass` shadows the shared `Field` | Two copies drift; the shared `Field` already auto-wires `aria-invalid`/`aria-describedby` | Extract a `PublicSurfaceShell` + shared `publicFetch` | M | Open |
| A11Y-02 | P3 | Contrast | `attendance/ui/*` chips (`text-warning` on `warning-subtle`) | Amber-on-amber is the tightest pairing in the semantic layer | Measured ~4.6:1 at 11 px medium; passes AA but has no headroom | Keep; re-check if the warning hue is ever lightened | — | Accepted |
| CSS-01 | P3 | CSS | `documents/ui/letters/LetterModal.tsx:90`, `payroll/ui/Form16PartB.tsx:127`, `PayslipModal.tsx` | `!important` inside per-print `<style>` blocks | Scoped to `@media print` and a body flag; acceptable escape hatch | Leave; note the invariant | — | Accepted |
| HTML-01 | P3 | HTML | `app/contractor/page.tsx:13` | Suspense fallback is a bare coloured `div` with no status semantics | Brief unlabeled blank during stream | `role="status"` fallback | S | Open |

### Quick wins (high impact, low effort)

- `grid-cols-N` → `grid-cols-1 sm:grid-cols-N` in the six dialogs above (UX-01/02).
- `role="status"` on the contractor Suspense fallback (HTML-01).

### Structural improvements

- **Design-system enforcement in CI.** The token rules are documented but only
  ESLint's default rules guard them. A small `no-restricted-syntax` rule banning
  `text-[…px]` and raw `(emerald|rose|amber|sky|violet)-…` state utilities in
  `src/modules/**` would stop drift at the source and let the token layer stay
  trustworthy. *Assumption:* marketing components are exempted, since their
  previews are illustrations.
- **Merge the public candidate surfaces** (`offers`, `preboarding`, `contractor`)
  onto one layout primitive. They share a token upload-token form, an error
  banner, a `dl` detail grid and a footer, all copy-pasted three times.
- **Remove the duplicated local `Field`** in `preboarding` in favour of the shared
  `Field` (it is stricter about error wiring and carries `aria-required`).
- **Perf budget in CI.** Code-splitting is good, but nothing prevents a regression
  in the initial chunk. `@next/bundle-analyzer` is already wired; a size assertion
  on the route groups would make the 445 KB → shell-only split durable.

### Verified, not an issue

- Tables: `ui/table.tsx:71` sets `scope="col"`; mobile renders as cards, not a
  squeezed table.
- Icon buttons: every `size="icon"` site checked carries `aria-label` or an
  `sr-only` label (the AST sweep's 143 hits were line-scoped false positives —
  `aria-label` sits on the next line at this codebase's formatting).
- Inputs: all 23 flagged `Input` sites are either `label htmlFor`-paired or wrapped
  by a `<label>`; shared `Field` auto-wires `aria-invalid`/`aria-describedby`.
- Clickable `div` hits are all `stopPropagation` wrappers inside already-clickable
  table rows, not interactive elements of their own.
- Dialogs: every dialog uses Radix (`ui/dialog`), so focus trap, Escape and focus
  restore come from the primitive; below `sm` they render as bottom sheets.
- `dangerouslySetInnerHTML`: the AI panel renders model text as React text nodes
  only; the marketing JSON-LD payloads are static and non-user-derived.
- JavaScript hygiene: **zero** swallowed `catch {}`, zero `window.confirm`, zero
  `<img>` without `alt`; every `setInterval`/`addEventListener` found has a
  matching cleanup.
- Motion: `prefers-reduced-motion` is honoured globally in `globals.css:202` and
  `MotionConfig reducedMotion="user"` wraps every marketing surface.

### Proposed design direction

The product already converges on a **calm ledger** aesthetic — emerald primary,
cool-mineral canvas, paper cards, border-led flat hierarchy, one whisper shadow.
The recommendation is **continuation, not replacement**: keep the palette and
elevation ladder, and spend design energy on three things — (1) the type ramp
(`text-title` for page context, `text-sm` for work, `text-2xs` for metadata —
never a fourth size), (2) making the semantic status layer the only colour any
state-bearing component may use, and (3) a single illustration palette for
marketing so product mock-ups read as the real product.

### Roadmap

1. *(done)* Heading hierarchy, token drift, public-page metadata, robots/noindex policy, SPA deep-link allowlist, landing-shell skip link.
2. Dialog grid responsiveness (UX-01/02) + contractor fallback semantics.
3. Extract the shared public-surface shell and `publicFetch` (JS-01).
4. Add the design-token ESLint guard; baseline the exceptions in one file.
5. Add a bundle-size assertion to CI.

### Assumptions logged

- **`text-2xs` = 11 px** is the intended floor for functional micro-text;
  `text-3xs` (9 px) exists only for scaled-down marketing previews and is not used
  for real interface copy. A 10 px badge was therefore normalised **up** to 11 px.
- Marketing preview sections use an illustrative palette deliberately; they were
  not migrated to `--success`, which is darker than the hero accent and would
  change the page's visual identity.
- The working tree contained unrelated in-progress work (a communications feed
  feature, backend files) from another session. It was quarantined: only files
  changed on this branch were staged, and a stray edit to that session's
  `FeedPage.tsx` was reverted.
