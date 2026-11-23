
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
