# TASKS.md — WorkZenHR Multi-Tenant HRMS SaaS

Execution log mapped to the 7-phase roadmap. All items marked **[done]** were implemented,
run through `bun run lint` (clean), and verified end-to-end in a real browser
(see IMPLEMENTATION_ROADMAP.md for the acceptance criteria table).

## Brand & Design QA pass (latest session)

- [done] Full rebrand Meridian HR → **WorkZenHR**: ensō+W LogoMark / two-tone wordmark (`logo.tsx`),
  favicon (`public/logo.svg`), page metadata + JSON-LD, marketing copy, auth and platform surfaces
- [done] Database re-seeded under the new identity: `admin@workzenhr.io` (SuperAdmin@123),
  `support@…`, `finance@…`; global settings `brandName: WorkZenHR`, `rootDomain: workzenhr.io`
- [done] Landing-page deep audit (design-director review, VLM-assisted visual QA) with fixes:
  solution cards get distinct semantic icons (was 4× identical); footer/sidebar group headers
  raised stone-400 → stone-500 (WCAG AA contrast); hero dashboard mock recolored to strict
  emerald+stone single-accent discipline (was violet/amber); dark-CTA secondary button contrast
  bumped; mobile menu made session-aware ("Open workspace" when authenticated, matching desktop);
  shared `PageHeader` h1 `truncate` → `text-balance` (long org names no longer clipped on mobile)

## Phase 1 — Foundation **[done]**

- [done] Repository inspection, dependency + convention audit
- [done] `PRD.md`, `ARCHITECTURE.md`, `DATABASE_DESIGN.md`, `API_SPECIFICATION.md`, `SECURITY.md`, `MULTI_TENANCY.md`, `UI_DESIGN_SYSTEM.md`, `IMPLEMENTATION_ROADMAP.md`
- [done] Prisma schema: 30 models, tenant-scoped, composite uniques/indexes, soft deletes — pushed to SQLite (`db/custom.db`)
- [done] Auth: scrypt password hashing (node:crypto), DB-backed sessions, httpOnly SameSite cookies, separate PlatformUser/TenantUser identities, brute-force rate limiting
- [done] Tenant resolution: server-side session→tenant binding; client-supplied tenant identifiers validated (`assertTenantMatch`), never trusted
- [done] Transactional, idempotent tenant provisioning (slug validation, reserved slugs, defaults seeding: leave types, shifts, statutory rules, welcome announcement)
- [done] Marketing site: 12 sections, premium minimalist design, sticky footer, responsive, SEO metadata, real CTA routes
- [done] Signup flow with live subdomain availability check + auto-login; login with platform/tenant separation

## Phase 2 — Platform Administration **[done]**

- [done] Platform dashboard: org counts, employees, MRR/ARR (computed from live subscriptions), growth + revenue charts, plan distribution, activity feed
- [done] Organization management: list/search/filter, create+provision, detail (usage, users, payments, activity), activate / suspend / restore / soft-delete, workspace-session termination on suspend/delete
- [done] Secure admin access reset (temp password, one-time display, sessions revoked, audit logged)
- [done] Subscriptions & billing: assign/change plans, trial extension, renewal, cancellation, reactivation, PAST_DUE handling
- [done] Payments: invoice history, failed-payment tracking, provider-agnostic manual recording (Razorpay configurable), subscription settlement on payment
- [done] Plan management: create/edit/deactivate with subscriber counts and seat-limit validation
- [done] Platform users (Super Admin/Support/Finance) with role changes, self-suspension guard, last-super-admin guard
- [done] Global settings (branding, email, notification, feature flags, maintenance mode) + Monitoring (health, services, sessions, 24h metrics) + platform audit logs

## Phase 3 — Core HRMS **[done]**

- [done] RBAC: 8 roles, 26 granular permissions, API-layer enforcement, role-filtered navigation
- [done] Employee management: tenant-prefixed code generation, CRUD, emergency contacts, history log, soft-delete (exit) with report reassignment guard, ESS-link suspension
- [done] Employee detail: profile, attendance stats, leave, salary (restricted), performance, history tabs
- [done] CSV export (directory) + CSV import (validation, duplicates, per-row errors, transactional createMany)
- [done] Organization structure: departments (head, counts), designations (levels), shifts, holidays, org chart (reporting hierarchy), workspace users (invite with temp password, role changes, suspend/reset, last-owner guard), org settings
- [done] Organization dashboard: today's attendance, pending approvals, birthdays/anniversaries, dept chart, recruitment stage stats, payroll status, holidays, activity

## Phase 4 — Workforce Management **[done]**

- [done] Attendance: daily sheet with inline marking + pending-change commit bar, range reports per employee, late/overtime computation, holiday awareness, correction support
- [done] ESS check-in/check-out with grace-period lateness, break deduction, overtime detection
- [done] Leave: types (paid/unpaid), annual balances, calendar-day counting (weekends excluded), balance validation, apply (self or HR on behalf), approve/reject with balance consumption + attendance LEAVE marking + notifications, cancel
- [done] Holiday calendar (public/optional/company)

## Phase 5 — Payroll **[done]** (compliance review required before production)

- [done] Rule-driven engine (`src/lib/payroll-engine.ts`): EPF (wage ceiling), ESIC (gross ceiling), Professional Tax (state slabs), TDS (regime slabs + standard deduction) — zero hardcoded rates
- [done] Versioned PayrollRule API: new version deactivates prior, effective-dated, audit logged
- [done] Salary structures: basic/HRA %, fixed allowances, custom components, validation, deactivation on revision
- [done] Payroll runs: create→process (per-employee payslip computation)→approve (Owner/HR Admin only)→paid (publishes to ESS), cancel; separation of duties enforced
- [done] Payslips: full earnings/deductions lines, statutory breakup detail, printable view, employee self-service access restricted to own payslips
- [done] Payroll visibility gates: EMPLOYEE locked out of org-wide runs/structures/rules; dashboard payroll stats hidden from non-payroll roles

## Phase 6 — Advanced HRMS **[done]**

- [done] Recruitment ATS: job openings (dept, salary range, status), candidates (dedupe, sources), applications, kanban pipeline with stage moves, interview scheduling (interviewer, mode), feedback + ratings that update application stage data
- [done] Performance: review cycles (self/manager/overall ratings, strengths/improvements, complete), goals (progress slider, status, employee self-update scoping)
- [done] ESS dashboard: greeting, punch card, 30-day attendance stats, balances, requests, payslips, announcements, holidays, goals
- [done] Announcements: org/department audience, priorities, notification fan-out
- [done] Documents: multipart upload to tenant storage dir, permission-checked streaming download, access levels, expiry warnings, categories, employee linkage
- [done] Notifications: per-user inbox, unread badge, mark-all-read; Reports: headcount/attendance/leave/payroll/attrition/recruitment with charts

## Phase 7 — Production Readiness **[partially done — sandbox scope]**

- [done] `bun run lint` clean (0 errors, 0 warnings)
- [done] Browser E2E verification of all golden paths (see below)
- [done] Security smoke tests executed and passing (cross-tenant 404, spoof 403, employee payroll 403, ESS 200, unauthenticated 401)
- [done] Documentation bundle (8 files) + this task log
- [todo] Automated test suites (unit/integration/E2E) — not written in this sandbox by policy; test plan + cases documented in SECURITY.md
- [todo] PostgreSQL migration + RLS policies, Redis/BullMQ job workers, S3 storage, live SMTP, Razorpay keys, wildcard DNS/TLS deployment, Docker/CI-CD — production steps documented in ARCHITECTURE.md
- [todo] MFA, dark mode, biometric/GPS attendance adapters

## Verification log (Agent Browser, this deployment)

| Flow | Result |
| --- | --- |
| Marketing site render + responsive (desktop/mobile) | pass |
| Signup → workspace provisioned → auto-login → ESS-capable owner session | pass |
| Duplicate slug + reserved slug rejection | pass |
| Acme HR Admin login → dashboard (charts, approvals, birthdays, pipeline stats) | pass |
| Leave approve → balance consumed, status updated, notification sent | pass |
| Payroll run approve (separation of duties) | pass |
| Employee login → ESS dashboard → check-in (late detection) | pass |
| Owner login → ATS pipeline (all 6 stages) → job openings | pass |
| Platform admin → dashboard (MRR/growth/revenue) → tenant detail → activate | pass |
| Cross-tenant access (acme id via technova session) | 404 |
| Slug spoof `?tenantSlug=acme` + header spoof | 403 |
| Employee → org payroll runs | 403 |
| Unauthenticated tenant API | 401 |

## Rebrand verification log (Agent Browser + VLM visual QA, this deployment)

| Flow | Result |
| --- | --- |
| Landing renders WorkZenHR logo/wordmark, title, JSON-LD, 12 sections, a11y tree headings | pass |
| FAQ accordion expand; nav smooth-scroll to #pricing with scroll-mt offset | pass |
| Platform login `admin@workzenhr.io` → #/admin dashboard (charts, activity), header "WorkZenHR Platform · admin.workzenhr.io" | pass |
| Tenant login `owner@acme.com` → #/app, header "Acme Industries Pvt. Ltd. · acme.workzenhr.io", live stats (15 employees, 91% attendance 14d) | pass |
| Mobile 390px: no horizontal overflow; menu opens, session-aware CTA, navigates to #/app | pass |
| Sticky-footer architecture (min-h-screen flex-col + mt-auto) + safe-area inset | pass |
| `bun run lint` after all edits; dev.log clean (all API 200, tenant-scoped Prisma queries) | pass |
| VLM design QA of full landing capture — hero mock single-accent discipline, hierarchy, dark CTA, footer | pass |

## Virtual-host login model (latest session)

Domain moved to **workzenhr.in**. Surfaces live on virtual subdomains, simulated on the
single-origin sandbox by encoding the host in the hash and transporting it to APIs via
`X-WorkZenHR-Host` (`src/lib/host.ts`). Production swaps in the real `Host` header with
zero logic changes.

- [done] `www.workzenhr.in/login` → workspace FINDER (locates `x.workzenhr.in/login`; no credentials collected); demo workspace shortcuts + platform link
- [done] `{slug}.workzenhr.in/login` → tenant sign-in with **email + password only** — the subdomain input is removed; workspace identity comes from the host ("Sign in to Acme Industries Pvt. Ltd. · acme.workzenhr.in")
- [done] `admin.workzenhr.in/login` → platform sign-in (platform accounts only, audit notice); platform demo emails now @workzenhr.in
- [done] Host-scoped login API: www → 400 WORKSPACE_REQUIRED; admin → platform identities only; tenant host → accounts of other workspaces return generic "Invalid email or password" (no enumeration)
- [done] Host-bound sessions: `/auth/session` validates host↔tenant binding (acme cookie is invisible on technova host); `requireTenant`/`requirePlatform` enforce host match (403 HOST_MISMATCH)
- [done] Legacy redirects: `#/login`→finder, `#/signup`→www signup, `#/admin`→admin host, `#/app`→session's tenant host
- [done] In-app navigation rewritten host-relative (`hostSubPath`); platform + tenant shells deep-link as `#/{host}/{page}`
- [done] Signup provisions → auto-lands on the new tenant host (verified with a live "zenpath" workspace)
- [done] Login UX polish: password visibility toggle, real password placeholder, error region (aria-live), tenant/platform demo lists scoped per host

### India compliance

- [done] Verified the payroll engine is fully rule-driven: EPF (12%/12%, ₹15,000 wage ceiling), ESIC (0.75%/3.25%, ₹21,000 gross ceiling), PT state slabs, TDS new-regime FY 2025-26 slabs with ₹75,000 standard deduction — zero hardcoded rates; rules versioned + effective-dated + audit-logged
- [done] New landing "India compliance" section (nav + anchor): EPF/ESIC/PT/TDS cards with current values, versioned-rule story, payslip statutory-breakup note, GST-exclusive pricing, honest compliance-review disclaimer

### Dashboard improvements

- [done] Tenant dashboard activity feed: relative timestamps ("3m ago", "9d ago", hover for exact time) replacing raw midnight timestamps
- [done] "Present today" stat shows an action hint when nobody is marked ("15 to mark — open attendance")
- [done] Dept chart x-axis tick size tightened for mobile label crowding

### Rebrand + host-model verification log (Agent Browser, this deployment)

| Flow | Result |
| --- | --- |
| Landing `#/` → "Log in" → finder at `#/www.workzenhr.in/login` (no credentials asked) | pass |
| Finder live lookup "acme" → "Acme Industries Pvt. Ltd. · acme.workzenhr.in" → Continue → `#/acme.workzenhr.in/login` | pass |
| Tenant login form shows ONLY email+password; workspace name from host | pass |
| Cross-host credential rejection (owner@technova.com on acme host) | 401 generic |
| Acme owner login → `#/acme.workzenhr.in` dashboard (15 employees, 91% attendance, activity relative times) | pass |
| Sidebar nav → `#/acme.workzenhr.in/employees`, `#/acme.workzenhr.in/attendance` | pass |
| Legacy `#/app` → redirects to session's tenant host | pass |
| `#/technova.workzenhr.in` with acme session → Technova sign-in (host-bound session) | pass |
| Legacy `#/admin` → `#/admin.workzenhr.in`; platform login → console (3 orgs) | pass |
| API enforcement: tenant API from wrong host 403 · login on www 400 WORKSPACE_REQUIRED · platform API from tenant host 403 | pass |
| Signup "zenpath" on www → provisioned → auto-landed `#/zenpath.workzenhr.in` as owner | pass |
| Employee `employee@acme.com` on acme host → ESS dashboard (check-in card, balances) | pass |
| Platform logout → admin host login; tenant logout → tenant host login | pass |
| VLM QA of finder / tenant login / compliance section → fixes applied (password placeholder, visibility toggle, card title min-height) | pass |
| `bun run lint` clean; dev.log: all API 200s, no runtime errors | pass |

## Design-craft + build-speed pass (latest session)

Goal: "no AI-slop UI from landing to tenant to platform admin" + fastest possible
build/serve for autoscaling, with Figma as reference where accessible.

**Figma status:** plugin is connected (account reachable), but no team_id or file
key is accessible via the available tools, so no design file could be pulled.
The design pass was executed directly against a Linear/Stripe-grade design
system (single emerald accent + stone neutrals, editorial typography, hairline
rhythm, tabular numerals). To pull a Figma file, share the file URL (or team
access) and the tokens/components can be synced in a follow-up pass.

### Performance / build-speed (code-splitting + config)
- [done] Surface-level code-splitting in `app-root.tsx`: Landing / auth views /
      PlatformApp / TenantApp are lazy chunks — a marketing visitor never
      downloads or compiles the tenant workspace or platform console
      (verified: resource list on `/` contains only the landing chunk; no
      tenant/platform/recharts chunks, zero framer-motion)
- [done] Page-level code-splitting inside both shells: every tenant HRMS module
      and every platform admin page is its own lazy chunk (first-visit compile
      + stream-in with skeleton fallback)
- [done] framer-motion removed from the marketing critical path entirely —
      replaced by a CSS-only `Reveal` primitive (IntersectionObserver +
      `motion-reduce` support) in `primitives.tsx`
- [done] `next.config.ts`: `optimizePackageImports` for lucide-react/recharts/
      date-fns (barrel tree-shaking), `devIndicators: false` (no dev bubble),
      `poweredByHeader: false`; `output: "standalone"` already set for the
      fastest autoscaler cold start; Turbopack dev confirmed in log
- [done] Toasts moved to bottom-right (no longer occlude header controls)

### De-AI-slop design pass (3 parallel subagents + orchestrator fixes)
- [done] Landing: de-centered editorial hero with concrete Indian-payroll
      product mock (EPF/ESIC/PT/TDS → net pay in tabular ₹), numbered eyebrow
      system (01–09), asymmetric 5/7 + 4/8 grids, hairline spec tables for
      compliance/integrations, flat product panel, FAQ hairlines, plain
      editorial numerals in How-it-works, date-labeled hero chart axis,
      glassmorphism navbar removed
- [done] Tenant shell + dashboard: white canvas, stone-100 hairline lists,
      domain-specific sidebar groups, ESS dashboard on PageHeader/StatCard
      primitives, engineered department chart (value labels, baseline,
      stone-100 grid, emerald-600 bars), action-link stat subs, specific
      header description (headcount · attendance · date)
- [done] Platform console: grouped sidebar nav, emerald active state,
      engineered charts (value labels, domain from 0, compact-money axis),
      plan-distribution meters, changelog-style audit rows, de-generified
      feature-flag labels, KPI subs as deltas/links, pluralization fix
- [done] Palette normalization end-to-end: avatar fills restricted to
      emerald/stone shades; status badges mapped to emerald/amber/rose/stone
      only (sky/violet/teal/orange eliminated from format.ts)

### Verification log (Agent Browser + VLM visual QA, this deployment)
| Check | Result |
| --- | --- |
| Landing renders, 12 sections + compliance intact, no page errors | pass |
| Marketing `/` resource audit: only landing chunk loaded, zero framer-motion | pass |
| Tenant login → dashboard → Employees/Payroll/Recruitment lazy chunks | pass |
| Platform login → dashboard → Organizations/Platform users/Monitoring chunks | pass |
| Mobile 390px: no horizontal overflow; sticky footer on short page (footer bottom == viewport bottom) | pass |
| `bun run lint` clean after all edits | pass |
| VLM QA landing: VERDICT PASS (single-accent discipline, editorial craft, no slop patterns) | pass |
| VLM QA tenant dashboard: FAIL → fixes → PASS (icon tiles removed, palette clean, chart value labels) | pass |
| VLM QA platform dashboard: FAIL → fixes → PASS (clear stats, labeled charts, no overlays) | pass |
| dev.log: all 200s, per-request compile 3–5ms warm, Prisma tenant-scoped | pass |

## Frontend-design calibration pass (latest session)

Applied the frontend-design skill's tell list to all three surfaces. Palette
(white + stone + single emerald) and type system kept — the pass removed the
generic chrome patterns the skill flags, not the committed identity.

### Landing (de-telled)
- [done] Numbered eyebrows 01–09 removed — sections are not sequences (skill:
      numbered markers only for real sequences); numerals survive solely in
      "How it works" steps as plain `1.` sequence markers
- [done] ALL-CAPS tracked eyebrows → sentence-case `SectionLabel` (13px,
      stone-500, no letter-spacing) across all 9 sections, trusted-by strip,
      footer column headers, "Inside the workspace" panel
- [done] Hero: caps eyebrow → sentence-case "Multi-tenant HRMS for Indian
      organizations"; h1 accent-span + em-dash fragment removed → uniform
      "HR operations that run themselves, right down to the payslip."
- [done] Middle-dot meta strings → plain sentences (hero chips line,
      compliance chip, footer copyright + region line, mock timestamps)
- [done] Decorative →/› removed from all CTAs and nav buttons ("Get started
      free", "Create your workspace", "Open workspace"); `Back to top` keeps
      its direction icon (functional)
- [done] Scattered fade-up entrances removed — one orchestrated hero moment
      (copy, then mock 80ms later); every below-fold section is deliberately
      still; also eliminates VLM blank-band false positives
- [done] Hero product mock de-capped to match the real product's StatCard
      vocabulary ("Employees", "Attendance (last 14 days)", "Payroll
      (October)", "EPF employee share")

### Auth surfaces
- [done] `{ROOT_DOMAIN} — multi-tenant HRMS` em-dash fragment removed from
      auth header (quiet chrome)
- [done] Tenant sign-in description now states the security model: "Only
      Acme's accounts can sign in on this address"; platform sign-in:
      "Authorized personnel only. Every sign-in attempt is audit-logged."
- [done] Finder result + arrows: `Continue to sign in →` arrow removed,
      demo-row arrows removed, `Sign in at admin…` icon removed, result row
      comma-joined

### Tenant + platform surfaces
- [done] Sidebar group labels de-capped in both shells (consistent 11px
      stone-500 sentence case; was inconsistent tracking-widest vs wide)
- [done] Platform Monitoring stat cards normalized to StatCard vocabulary
      (13px sentence-case labels; "Memory: 1687 MB, Node 24.22.3")
- [done] Narrative/stat metadata dot-joins → commas (tenant dashboard header
      description + stat subs, platform overview stat subs, ESS punch line +
      header description, leave balances rows, payslip header + footer note)
- [done] Dense table-cell separators (e.g. "EMP009 · Sales") intentionally
      kept — data separators inside a real data UI, not marketing meta chrome
- [done] Metadata title made subject-true: "WorkZenHR — HR and payroll for
      Indian organizations" (OG/Twitter synced)

### Verification (Agent Browser, this deployment)
| Check | Result |
| --- | --- |
| Landing hero: sentence-case label, uniform h1, arrow-free CTAs, mock sentence-case | pass |
| Compliance section: hairline statutory table intact (EPF/ESIC/PT/TDS), no caps/numbers | pass |
| Footer: sentence-case headers, sentence copyright, dark CTA arrow-free | pass |
| Finder → acme host → tenant login (email+password only, scoped copy) | pass |
| Tenant dashboard: de-capped groups, comma metas, chart + approvals intact | pass |
| Platform login → console: comma stat subs, "Signed in as" clean, charts | pass |
| Monitoring: StatCard-vocabulary cards ("Memory: 1687 MB, Node 24.22.3") | pass |
| Mobile 390px: scrollWidth 390 == viewport; footer bottom == 844 == viewport | pass |
| dev.log: all 200s during flows; `bun run lint` clean | pass |
| Compliance re-check: seed rules EPF 12%/₹15k, ESI 0.75/3.25%/₹21k, PT slabs, TDS slabs — config-driven | pass |

## Landing page pass 3 — payslip artifact + rhythm + copy (this session)
Per the frontend-design methodology: plan first, anti-generic review, then code,
then screenshot self-review. Client-pinned stone+emerald/white direction kept.

### Design plan (documented)
- Palette unchanged: white canvas, stone-50 bands, stone-200 hairlines,
  stone-600 secondary, emerald-700 sole accent, stone-900 final CTA band.
- Boldness budget — ONE moment: the compliance section's new payslip artifact.
  Everything else stays deliberately quiet.
- Rhythm: product section flipped card-left/copy-right on lg (zigzag vs the
  copy-left features and compliance sections).

### Changes
- [done] New PayslipMock artifact in compliance section: October payslip for a
      demo employee computed exactly like the engine — Basic ₹14,500 (inside
      EPF ceiling), EPF ₹1,740, ESIC "—" (gross above ₹21,000), PT ₹200,
      TDS ₹0 (below rebate), net ₹26,660, employer EPF separated, rule-set
      version stamp + audit line. Copy explains where the rules bite.
- [done] Statutory code chips de-emeraldized to stone-100 (accent budget kept
      for the payslip net-pay figure + compliance callout).
- [done] Compliance banner rewritten to the audit-trail claim (artifact now
      carries the statutory-breakup claim); redundant GST chip removed.
- [done] Product section zigzag: card left / copy right on lg (order classes,
      DOM keeps copy first for mobile reading order).
- [done] Copy: "Designed for HR teams, loved by employees" (template cadence)
      → "Powerful for HR teams. Simple for everyone else."; pricing h2
      "Simple plans that grow with your team" (template phrase) → "Start free.
      Pay when payroll goes live." with subcopy rewritten to match.
- [done] Product workspace card gained a fourth row (Announcements & documents,
      Megaphone icon) to resolve the dead-whitespace imbalance VLM flagged.

### Fixes from VLM review rounds
- [done] ESIC "—"/TDS "₹0" rows stone-400 → stone-500 (near-invisible before);
      row alignment items-baseline → items-start for wrapped labels
- [done] Payslip header stacks on mobile (badge below name block on 390px,
      no crowding/orphan wraps); self-start badge on sm+
- [done] Salary math verified by VLM: 14,500+7,250+6,850=28,600 gross;
      1,740+200=1,940 deductions; net 26,660; EPF = 12% of 14,500 ✓

### Verification (Agent Browser + VLM, this deployment)
| Check | Result |
| --- | --- |
| Product section: card-left flip visible, 4 rows, bottoms align, no clipping | pass |
| Payslip artifact: credible document, tabular right-aligned INR, math reconciles | pass |
| Statutory table + callout: hairline rows, neutral chips, readable notes | pass |
| Mobile 390px: payslip header stacks cleanly, no horizontal overflow (sw==cw==390) | pass |
| Zero-value rows readable (stone-500), amounts edge-aligned | pass |
| agent-browser errors/console clean; dev.log all 200s; bun lint clean | pass |

## Landing page pass 4 — value prop, compliance highlight, CTA, a11y (this session)
User brief: refine visual hierarchy, hero value proposition, India-compliance
highlight, CTA visibility, responsive + accessible interactive elements.
Plan-first methodology kept; palette and single-bold-moment budget unchanged.

### Changes
- [done] Hero subcopy rewritten benefit-led: "One secure workspace per
      organization for employees, attendance, leave, recruitment and
      performance. Payroll computes EPF, ESIC, PT and TDS from versioned
      statutory rules — never hardcoded rates."
- [done] India-compliance highlight in hero: statutory chip strip under the
      fine print ("Every workspace ships with FY 2025-26 statutory defaults"
      + EPF 12% / ESIC 0.75% + 3.25% / PT state slabs / TDS 0–30%) — real
      engine-true data tokens, wraps on mobile
- [done] CTA visibility: hero + final-band primaries h-12 px-7 font-medium
      with hairline shadow; secondaries synced; mobile full-width stacked
- [done] Trusted-by band rebalanced: clean two-line layout, comma-joined
      names (pipes removed), note right-aligned under names on sm+
- [done] Accessibility: skip-to-content link (sr-only → visible on focus,
      verified via focused screenshot), main id + tabIndex -1, 11 sections
      aria-labelledby'd to their h2 ids, FAQ triggers py-5 (touch height),
      desktop nav py-2.5
- [done] Interactive elements audit: mobile menu 44px rows, footer 44px
      targets, pricing buttons 44px, focus-visible rings throughout

### Verification (Agent Browser + VLM, this deployment)
| Check | Result |
| --- | --- |
| Desktop hero: subcopy + chip strip + taller CTAs, single accent, no defects | pass |
| Trusted-by band: two-line, comma names, note below | pass |
| Skip link: visible bordered box top-left when focused | pass |
| Mobile 390px: chips wrap, CTAs full-width, scrollWidth == 390, no overflow | pass |
| FAQ accordion opens (role=button locator); nav scroll to pricing lands | pass |
| 4 chips + skip link + 11 labeled landmarks present in DOM | pass |
| agent-browser errors empty; dev.log all 200s; bun lint clean | pass |

## Landing page pass 5 — match the deployed reference look (this session)
User pointed at the deployed preview (u13wx9y3azz0-d.space-z.ai — an older
WorkZenHR build) and asked for the landing page to look "aisa" (like that).
Captured the reference with agent-browser + VLM and replicated its visual
signatures while keeping the newer content the user asked for earlier
(statutory chips, payslip artifact, a11y landmarks, skip link).

### Replicated from the reference
- [done] Hero → centered layout: pill chip with green dot above headline
      ("Multi-tenant HRMS · organization-isolated workspaces"), headline with
      the closing phrase "down to the payslip." in emerald, centered subcopy,
      primary CTA with arrow, middle-dot trust line, centered dashboard mock
      (max-w 1060px)
- [done] How-it-works → pale-green numbered circles (01/02/03) joined by
      dashed connector lines (hidden on mobile), heading + paragraph below
- [done] FAQ → centered narrow column (max-w-3xl) with centered label/h2
- [done] Final CTA band → dark stone-900, fully centered, green primary with
      arrow + outlined secondary
- [done] Product section un-flipped back to copy-left / card-right (reference
      arrangement)

### Kept (explicitly requested earlier; invisible in the reference)
- Statutory chip strip in hero (now centered under the trust line)
- Compliance section with the payslip artifact
- Skip link, aria-labelledby landmarks, FAQ touch padding, h-12 CTAs
- Ensō logo + "Zen" emerald wordmark; .in mock URL

### Verification (Agent Browser + VLM, this deployment)
| Check | Result |
| --- | --- |
| Hero: chip pill, green headline fragment, arrow CTA, dot trust line | pass |
| Dashboard mock centered below hero copy | pass |
| How-it-works circles + dashed connectors aligned; hidden on mobile | pass |
| FAQ centered narrow column, accordion opens on click | pass |
| Final band centered, generous padding, arrow CTA, no clipping | pass |
| Mobile 390px: centered hero, full-width stacked CTAs, chips wrap, no overflow | pass |
| Nav scroll → pricing lands; skip link focusable; errors empty | pass |
| dev.log all 200s; bun lint clean | pass |

---

## Pass 5 — full reference replica (user: "ekdum same haii isske jaisa?")

### Trigger
User shared the reference deployment URL and asked to make the landing page
exactly like it. Answer to the literal question was **no** — the previous
landing differed (left-aligned hero extras, compliance/payslip section,
uppercase stone eyebrows, 5/7 product split, gap-x-16 feature grid). This pass
rebuilds the landing as a 1:1 replica, verified against the reference DOM.

### Method
- Captured the reference page with agent-browser (per-section scroll
  screenshots; full-page shot was blank below the hero because its sections
  animate in on scroll)
- Extracted **verbatim copy** of every section via innerText, plus every
  significant class string and computed style (colors as oklab, grids,
  gaps, margins, radii) via eval queries — not VLM guesses
- Rewrote landing.tsx section-by-section, then diffed mine vs reference with
  paired VLM comparisons and re-measured my own DOM until values matched

### Structural changes (mirror of the reference)
- Removed: compliance/payslip section + STATUTORY table, hero statutory chip
  strip, "Compliance" nav item, scrollspy experiment (reference has none —
  verified identical link classes at features/pricing scroll)
- Hero: centered; badge pill gains border-stone-200; subtext reverts to the
  reference value-proposition copy (max-w-2xl); CTA h-11 px-4 rounded-lg;
  micro mt-4 text-xs; mock wrapper max-w-5xl mt-14
- Mock rebuilt as the reference skeleton wireframe: chrome bg-stone-50/60,
  URL pill rounded-md text-stone-400 (acme.workzenhr.in), sidebar 180px with
  h-6 logo tile + single wordmark bar, title bars h-3 w-28 / h-2 w-40, stat
  cards border-stone-100 p-3 with h-1.5 w-16 label bars + mt-2 numbers,
  chart bars flex-1 rounded-sm bg-emerald-600/80 gap-1.5 with the reference's
  exact height array, list rows as bordered p-2 mini-cards with
  emerald-700/10 · teal-700/10 · stone-600/10 avatars + bg-stone-200 pills
- Trusted band: centered stacked; uppercase tracking-wider label; names as
  gap-x-10 spans (no separators); text-[11px] footnote
- Features: header block max-w-2xl (h2 mt-2, sub mt-3 text-stone-600) + 4-col
  gap-x-8 gap-y-10 grid of white bordered shadow-sm icon tiles (h-5 icons)
- Product: 2 equal 528px columns (items-center gap-12); reference copy
  restored; ring-1 ring-emerald-600/20 check circles; 3 separate p-5
  shadow-sm cards; callout bg-emerald-50/60 p-5 with text-sm font-medium
- How: connectors inset-x-0 top-5 dashed stone-200 on all steps; badge
  text-emerald-800; grid relative mt-12
- Why: mt-12 gap-8 sm:grid-cols-2, stone-100 tiles with stone-700 icons
- Solutions: cards p-5 shadow-sm on the stone-50/60 band
- Integrations: gap-4 card grid, flex title/pill rows
- Pricing: centered header, reference copy restored; gap-5 grid; popular card
  border-emerald-600 ring-1 (not border-2); badge -top-2.5 px-2.5 py-0.5;
  price text-3xl; desc text-sm; no divider above feature list; h-9 buttons
- FAQ: trigger py-4; CTA band: max-w-6xl py-20 wrap, buttons h-11 px-5,
  arrow ml-2; footer: lg:grid-cols-5 brand col-span-2, uppercase tracking-wider
  column heads, plain 20px rounded-sm links, reference bottom-bar copy
- Landing root uses the system font stack (reference renders ui-sans-serif);
  the rest of the app keeps Geist

### Verification
| Check | Result |
| --- | --- |
| Mock bars: oklab bg, 6px gap, rounded-sm, height array — identical to ref DOM | pass |
| 8 paired VLM diffs: hero/band/features/product/how/why/solutions/
  integrations/pricing/faq/cta/footer — all "no meaningful differences" or
  fixed (desc line-heights, pricing divider, footer link rhythm) | pass |
| Pricing + footer final VLM: "essentially pixel-identical" | pass |
| Mobile 390: no horizontal overflow (w=390); hero matches reference shot | pass |
| Nav click → #how lands at 80px; mobile menu opens, scrolls, closes | pass |
| FAQ accordion opens; hero CTA → #www.workzenhr.in/signup; back returns | pass |
| errors/console empty; dev.log 200s only; bun lint clean | pass |

## Pass 5 — "Next level" upgrade: Nov 2026 compliance, business logic, DB/env kit, pricing

User ask: all features working, dashboard UI bugs found+fixed, Nov 2026
(latest) Indian payroll compliance with nothing left, business logic must not
break, complete .env, PostgreSQL + RLS isolation, reasonable pricing.

### Business logic (payroll engine — src/lib/payroll-engine.ts rewrite)
- TDS fixed & completed: regime-aware (NEW/OLD), standard deduction ₹75k,
  §87A rebate (₹60k up to ₹12L taxable), surcharge slabs 10/15/25% WITH
  marginal relief, 4% cess. Removed wrong EPF deduction from NEW-regime
  taxable income (was inflating take-home).
- EPF employer split surfaced: EPS 8.33% + EPF 3.67% + EDLI 0.5% + admin 0.5%
  on capped wage → employer cost box (CTC) on payslips.
- ESI: eligibility on full monthly wage (₹21k / ₹25k disability), contribution
  on earned wages, employer 3.25%.
- PT: state slabs (Karnataka default per 1 Apr 2023; Maharashtra reference in
  config), February override, ₹2,500 Art. 276 annual cap documented.
- LWF + GRATUITY (4.81% provisioning) added as rule keys; LWF ships disabled.
- LOP proration: ABSENT=1d, HALF_DAY=0.5d → gross/components/statutory wages
  prorate by payable days; joining/exit proration via unworkedDaysForPeriod;
  not-yet-joined excluded from run.
- pickEffectiveRules(): rule set in force per period (latest effectiveFrom ≤
  period start, ties → higher version). Runs API + seed use it; payslips
  stamp applied versions (taxBreakup.rules).
- Statutory defaults centralized in src/lib/statutory-defaults.ts (FY 2025-26
  v1 + FY 2026-27 v2) — shared by seed + tenant provisioning (signup verified:
  new tenants get the in-force set).
- rules API: saving no longer deactivates history versions (effective-dated
  coexistence); key enum + GRATUITY/LWF.
- Engine math verified against hand computations (₹2.4L CEO → ₹36,530/mo TDS;
  ₹52k → zero TDS via 87A; ₹18.5k → ESI 139/601; LOP 2/30 → ₹41,067).

### DB / env / RLS kit
- src/lib/db.ts: Prisma client extension — app-layer tenant isolation; bulk
  ops on the 27 tenant-owned models without tenantId scope throw; groupBy by
  tenantId allowed for platform aggregates. Nav sweep (9 sections) +
  platform console ran with zero guard hits and zero non-200s.
- prisma/schema.postgres.prisma: production PostgreSQL schema — native enums
  for every vocabulary + snake_case @@map names; camelCase fields identical →
  app code runs unchanged on either provider.
- db/rls-policies.sql: ENABLE+FORCE RLS + tenant_isolation policy on all 27
  tenant tables keyed on current_setting('app.tenant_id', true); non-superuser
  app role + BYPASSRLS platform role documented.
- .env completed + .env.example (DATABASE_URL incl. PG format, root domain,
  session TTL, cookie secure, login rate limits) — all wired & read:
  src/lib/server/env.ts, auth.ts TTL, login/signup cookies, host.ts domain.
- DATABASE_DESIGN.md §4 rewritten as concrete runbook; COMPLIANCE.md added
  (statutory matrix + annual FY review checklist + documented simplifications).

### UI fixes (bugs found via agent-browser + VLM audit)
- Statutory rules panel was UNREACHABLE (setRuleEdit never called) — added
  full rules section: cards per key, version chips, effective-dated history,
  edit → new version (flow verified end-to-end, v3 created correctly).
- Payslip statutory breakup redesigned from raw JSON → designed panels
  (payable days/gross/rule-set; EPF employer split; ESI; PT; TDS with rebate/
  surcharge/cess rows; employer CTC box). Fixed gratuity label baseline wrap.
- Run detail: rule-stamp banner + Days column (27/30 amber for LOP) +
  LOP/joining count in the banner.
- Mobile 390px: topbar tenant block overflow (405→390) fixed via min-w-0 +
  truncation; ESS payslip + dashboard no overflow.
- Landing: compliance section rebuilt with real engine-computed payslip
  artifact (Ananya, Nov 2026, v2 rules; corrected ₹46,000 net / ₹3,104 CTC).
  Column-gap spacing fix in artifact header grid.

### Pricing (cloud-bill friendly)
- Professional ₹99/emp/mo (₹990 yr), Business ₹179 (₹1,790), Enterprise ₹299
  (₹2,990), Starter free ≤10 — aligned across seed plans, payments (16-seat
  Acme invoices), landing pricing, signup labels; MRR ₹1.6k on platform
  console verified.

### Demo data
- 4 runs: Mar 2026 (v1 rules — effective-dating proof), Sep/Oct PAID,
  Nov DRAFT (16 emp, 10 prorated for LOP/joining); Ravi Teja ₹18,500 ESI demo
  employee; payments re-priced; reseeded clean at the end.

### Verification
| Check | Result |
| --- | --- |
| lint (eslint) | clean |
| Approve → Mark paid flow (owner) | pass (Nov DRAFT→PAID verified, then reseeded back) |
| Rule editor save → new version | pass (v3 effective today) |
| Signup provisioning + statutory defaults | pass (zenlabs-qa, then reseeded) |
| ESS payslip incl. LOP 29/30 + §87A zero-TDS note | pass |
| Platform overview/plans MRR + new pricing | pass |
| 9-section nav sweep as owner: 0 errors, 0 non-200 | pass |
| VLM audits: dashboard, payroll runs, rules, payslip statutory, landing | pass (all flagged items fixed) |
| Mobile 390: landing + payslip + ESS dash | no overflow |
