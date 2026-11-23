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
