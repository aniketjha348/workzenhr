# WorkZenHR — Skill-Driven Frontend Audit (2026-12-16)

**Method:** 5 parallel agents, each loading its frontend-ai-skills set (01/02/09/10 architecture, 13/14/15/16 security+data, 03/17/18/20 Next.js+perf, 05/06/07/11/12 a11y+forms+responsive, 39/49-54 motion+loading+visual-regression) and auditing the current working tree (incl. the ~20 in-progress files from the parallel session) against the skills' explicit criteria — lifecycle cleanup, loading/error/empty/fallback states, reduced-motion, monolithic-component and per-frame-state anti-patterns. Read-only; zero files changed.

## Verdict

The frontend honors the skill criteria better than the codebase's reputation suggests. Every listener/observer/timer/EventSource in the app has cleanup (three independent full sweeps agree). Reduced-motion is honored (MotionConfig reducedMotion="user" + global CSS media block + motion-reduce:animate-none skeletons). Loading/empty/error states are systematic (DataTable skeleton+retry+3 empty variants, Splash Suspense fallbacks, ~40 query surfaces handle isError). Touch is first-class (dnd-kit touch sensors, 44px targets, no zoom-blocking). The real gaps are concentrated, not structural: a systemic contrast token, token-in-URL on three portal surfaces, ~80 dialogs bypassing the shared form guard, and a JS-gated marketing LCP chain.

Also: a correction to earlier reporting — frontend has **40 test files** (36 in `frontend/tests/` incl. 11 module characterization suites + 5 calculator/oracle tests in `src/`), not "5". The original audit's "FE effectively untested" is stale; only the sub-point about untested money calculators (`form16.ts`, `chapter-vi-a*.ts`) survives — verified by grep.

## Findings (0 Critical · 4 High · 14 Medium · ~16 Low)

### HIGH (maintainability / data-loss risk)

| # | Finding | Evidence |
|---|---|---|
| H1 | Unsaved-changes + submit guards reach only ~15% of dialogs. Shared FormDialog (dirty-changes guard, submitting guard) used by 13 files; ~80 module dialogs hand-roll Dialog chrome with copy-pasted classes — most forms can silently discard edits | `components/shared/FormDialog.tsx` vs grep of `Dialog` + `DialogContent` |
| H2 | Monolithic dialogs with logic leaking from UI files. `WorkflowRuleDialog.tsx` 651 lines (condition/action editors + JSON serialization + raw-JSON fallback in one file); `LeaveTypeDialog.tsx` 628, `BiometricTab.tsx` 618, `PreboardingDetailDialog.tsx` 477 — exported parse logic only reachable by rendering the dialog | criterion: "Avoid monolithic components" |
| H3 | Cross-module UI coupling: `EssFbpCard` (625 lines) imports query keys/normalizers/badges directly from payroll UI internals (`FbpTab`, `FbpProofs`) — any payroll refactor silently breaks ESS and pulls the payroll chunk into the ESS route | `EssFbpCard.tsx:44-50` |
| H4 | Employee-picker `limit=200` query inlined in 21 files — the known truncation cap now has 21 fix sites; a proper hook exists but is lifecycle-local and used nowhere | criterion: "Reuse existing infrastructure" |

### MEDIUM

| # | Finding | Evidence |
|---|---|---|
| M1 | `text-warning` contrast ~2.1–2.8:1 in light mode (~30 sites, systemic) — maintenance banner, payroll warnings, OT/due-date chips, validation hints. Badge primitive correctly uses `text-warning-foreground`; ~30 call sites override. Dark mode passes | `tokens.css:64-66` + 30 call sites |
| M2 | Offer + preboarding bearer tokens stay in URL (same class as known contractor finding, two more surfaces) — preboarding is worse: bank account/PAN/UAN submitted under a token-bearing URL (history, Referer, shoulder-surf) | `offers/[id]/page.tsx:41-44`, `preboarding/[id]/page.tsx:56-59` |
| M3 | Unencoded URL param interpolated into API path: `?claim=../../payroll/runs` normalizes to an unintended same-origin authenticated GET, parsed as a claim (bounded: own session, GET-only, backend authz holds — but never build API paths from untrusted input) | `use-claims-tab.ts:49,57` |
| M4 | Signup wizard step changes lose focus — no focus move to step heading, no live-region announcement; keyboard users fall to `<body>` in the conversion-critical flow | `SignupPage.tsx:131,224,236,250` |
| M5 | SegmentedTabs implements tabs halfway — correct `role="tablist"`/roving tabindex, zero `role="tabpanel"`/`aria-controls` anywhere; 5 major pages | `SegmentedTabs.tsx:40-68` |
| M6 | Font preload missing on every route — prod build's `next-font-manifest.json` is empty; 52 KB of Geist fonts discovered one RTT late + site-wide swap flash. Looks like a Next 16.5 build defect — re-verify after rebuild | `layout.tsx:15-23` + `.next` manifest |
| M7 | `/pricing` server fetch has no timeout — a hung backend never throws; ISR regeneration blocks ~300s (undici default) on the primary SEO page. Client client learned this lesson (30s `AbortSignal.timeout`); server fetch didn't | `pricing/page.tsx:42-58` |
| M8 | Marketing LCP chain is JS-gated and LCP candidate starts at `opacity: 0` — 179 KB gz shell JS → hydrate → 70 KB gz marketing chunk → 0.44s entrance → `<h1>` paints. `<noscript>` covers no-JS, not slow-JS | `Hero.tsx:32-50`, build output |
| M9 | Two form paradigms: react-hook-form + `form.tsx` only in auth/marketing; every module dialog hand-rolls `useState` validation → inconsistent error/a11y wiring; `field-array.tsx` dead | criterion: no unnecessary abstractions / reuse |
| M10 | `hr-logic.ts`: 13 unused exports (~300 lines of unexercised HR date logic — refactor trap); `timezone.ts` TZ-safe helpers sit unwired — exactly what the known attendance-TZ-shift fix needs | grep-verified zero references |
| M11 | Settlement CSV import bypasses central client — no 30s timeout (stalled import = "Importing…" forever), no 401 hook, raw errors shown | `SettlementManualLinesEditor.tsx:77-113` |
| M12 | NotificationBell navigates to server-supplied link without the inbox's `startsWith("/")` guard — `//evil.com` → uncaught SecurityError; poisoned same-origin paths navigate silently; markRead fire-and-forget | `NotificationBell.tsx:104-110` |
| M13 | The single real `any` in src — `searchable-select` `onChange: (value: any)`; with `noImplicitAny:false` it silently defeats inference for every caller (one-line fix; component is also a dead-code landmine per a11y agent) | `searchable-select.tsx:21` |
| M14 | No stable-selector strategy for visual regression — `data-testid` appears once in 540 files; future Playwright/Chromatic suites would anchor on brittle user-visible text | criterion: skill 54 |

### LOW (grouped)

- **A11y:** FY format error not `aria-describedby`-linked; money inputs missing `step="0.01"` (good pattern exists in expense dialogs); disabled placeholder-only inputs (`ApprovalWorkflowDialog:181,207`).
- **Motion:** JS smooth scroll ignores `prefers-reduced-motion` (found independently by two agents — high confidence); Recharts animates on every refetch with no reduced-motion path; sidebar `transition-[width]` reflows per frame (both sidebar files in-progress).
- **Perf/Next:** `useSyncExternalStore` inline subscribe closures churn on every render (AppRoot, DataTable — hoist to module scope); sitemap lists client-only SPA paths serving the home shell (duplicate metadata); token pages lack per-route metadata + `robots: noindex`; PWA manifest declares standalone with no service worker; CSP allows Cloudflare Insights script but `connect-src` blocks its beacon; `Splash.tsx` (in-progress) pulls the "server-only" config module into the client graph — invariant comment now false.
- **Data/state:** cross-tab account switch leaves stale PII in other tabs' caches (no BroadcastChannel sync; same-tab flows correctly guarded); `readCookie` can throw `URIError` outside try/catch (corrupt CSRF cookie breaks error taxonomy for every request); URL-derived detail IDs interpolated without encoding; uncleaned 2s clipboard-reset timers ×7; `sidebarCollapsed` UI state lives in the session store; device-shared localStorage keys survive user switches (no data).
- **Info:** exceljs chunk 250 KB gz (correctly lazy — export-click only); vitals beacon confirmed query-free (no `?t=` leak).

## Checked clean (highlights — three agents independently verified)

Lifecycle cleanup complete (every listener/observer/timer/EventSource/afterprint paired); hydration gates correct (`useSyncExternalStore` with server snapshots everywhere); **zero XSS sinks with user input** (both `dangerouslySetInnerHTML` static, no markdown renderer, all untrusted content plain JSX); no open redirects; AI key triple-guard intact; no prod sourcemaps; mutations never retried; query keys collision-free with consistent invalidation; SSE closes on unmount; fonts self-hosted with swap + metric-adjusted fallback (CLS minimal); immutable hashed statics; one `<h1>`/route; skip links + aria-live in all three shells; DataTable has real mobile card fallback; touch targets 44px globally; dnd-kit touch-configured; no `@ts-ignore`, 12 deliberate cast seams; zero console noise; all 20 in-progress files reviewed — none introduces a sink, leak, or heavy dep.

## Consolidated action plan

1. **Security hygiene batch (days):** `encodeURIComponent` on claim param + detail IDs; `replaceState` token scrub on all three portal surfaces (contractor + offers + preboarding); NotificationBell nav guard + `markRead.catch`; `readCookie` try/catch; settlement import → central-client `postRaw`.
2. **A11y batch (days):** swap ~30 `text-warning` → `text-warning-foreground` (or darken token); signup step-focus + announcement; SegmentedTabs tabpanel wiring; money `step`; FY error association.
3. **Perf batch (days):** `AbortSignal.timeout(5s)` on `/pricing` fetch; rebuild + re-verify font-preload manifest (file Next bug if empty persists); `initial={false}` or SSR the hero `<h1>`; `isAnimationActive={false}` under reduced motion; smooth-scroll `matchMedia` gate.
4. **Architecture (scheduled):** extend FormDialog guard coverage incrementally (H1); extract serialization from the four monolithic dialogs (H2); wire `timezone.ts` helpers into the attendance-TZ fix (kills M10 + a known bug in one move); dedupe employee-picker into the shared hook with search (fixes 21 sites at once); fix-or-delete SearchableSelect (M13 + its a11y landmine); delete or adopt `hr-logic.ts` dead exports.
5. **Process:** adopt `role`/`aria-label` (or `data-testid`) as the e2e/VR anchor convention; consider adding `eslint .` + a11y/perf probes to CI.

## Skill-pack note

Folders 49/50/52/53/54 installed empty (no SKILL.md) — the registry only picked up content-bearing skills. If those were intended (responsive-animation, motion-accessibility, mobile-animation, touch-interactions, visual-regression), the pack may need a re-pull or the repo's files may live elsewhere.
