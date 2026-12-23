# WorkZenHR Design System

**Status:** Working baseline for frontend modernization  
**Snapshot:** 19 December 2026  
**Source of truth:** `frontend/src/styles/tokens.css` and `frontend/src/app/globals.css`

## 1. Product design intent

WorkZenHR is an Indian HRMS with high-stakes data and recurring operational workflows. Its interface should communicate reliability, clarity and control.

The visual direction follows the ERP UI kit identity (full identity rollout):
- Blue (`#3B82F6`, ERP default-light) is the default brand accent, not a decoration applied to every element. Tenants can still override it via BrandTheme and users via Appearance settings.
- Neutral surfaces and borders carry most of the interface.
- Semantic colours communicate state consistently.
- Dense work screens stay efficient; onboarding and decisions receive more breathing room.
- Tables, calendars, payroll workbenches and approval queues retain task-appropriate layouts rather than becoming interchangeable card grids.
- Motion confirms state and orientation; it must never delay primary content or disregard reduced-motion preferences.

Reference quality targets: Linear-level interaction clarity, Stripe-level financial legibility and Vercel-level restraint. These are quality references, not visual copies.

## 2. Current technical foundation

- Tailwind CSS v4 maps semantic CSS variables through the `@theme inline` block in `globals.css`.
- `tokens.css` owns root and dark-theme defaults, matching the ERP default-light / default-dark palettes (blue primary, slate neutrals, 12px base radius).
- `AppearanceProvider` (`components/providers/AppearanceProvider.tsx`) applies per-user appearance preferences onto those tokens: 11 ERP themes, light/dark/system mode, accent colour override, font family (Outfit default; Inter, Roboto, Poppins, Lexend selectable), font size/weight/line height, layout density, sidebar style (light/dark/accent/glass), corner radius, glassmorphism and animation level. `ThemeSwitcher` in the header and My account > Preferences expose the controls.
- Font families: Outfit is the default UI/display font, JetBrains Mono for identifiers/codes, with Noto Sans Devanagari fallback.
- Light and dark themes share semantic token names.
- `BrandTheme` derives tenant-specific primary colours and uses contrast-aware variants (tenant brand still takes precedence over user appearance).
- Shared primitives live in `components/ui`; product-level primitives live in `components/shared` (including the ported ERP components: MetricCard, StatsCard, StatProgressCard, ModuleDashboardCard, QuickActionCard, CalendarHeatmap, AttendanceStatusBadge/StatsGrid/DateNavigator, TimetableGrid, PlanCard, ReadOnlyOverlay); domain UI stays in `modules/<module>/ui`.

Do not add another styling framework or a competing token file.

## 3. Palette

| Role | Token | Usage |
|---|---|---|
| Primary brand | `--primary` / `--primary-foreground` | Primary actions, selected navigation, focus ring (ERP blue by default; tenant/user overridable) |
| Brand text | `--primary-strong` | Small brand-coloured text and links on neutral surfaces; derived to clear WCAG AA in light and dark themes |
| Page surface | `--background` / `--canvas` | Public pages and signed-in workspace canvas |
| Raised surface | `--card` / `--surface-raised` | Forms, data panels, menus and modal surfaces |
| Sunken surface | `--surface-sunken` / `--muted` | Secondary areas, table headers and quiet controls |
| Text | `--foreground` / `--muted-foreground` | Primary and supporting text |
| Borders | `--border` / `--input` | Dividers, controls and table structure |
| Success | `--success` / `--success-subtle` / `--success-foreground` | Completed, approved, healthy |
| Warning | `--warning` / `--warning-subtle` / `--warning-foreground` | Attention, due, pending, amber state |
| Danger | `--danger` / `--danger-subtle` / `--danger-foreground` | Errors, destructive actions, failed state |
| Info | `--info` / `--info-subtle` / `--info-foreground` | Neutral informational status |
| Neutral | `--neutral` / `--neutral-subtle` / `--neutral-foreground` | Inactive or non-semantic metadata |

Light-mode `--warning` is deepened in this branch to reach approximately 5.18:1 against white and approximately 4.70:1 against a very light neutral surface in an OKLCH-to-sRGB contrast calculation. Dark mode retains a brighter warning value for dark surfaces. Use `text-warning-foreground` for text on warning-subtle surfaces when the background is amber-tinted; use `text-warning` for icons/text directly on light neutral surfaces.

Never communicate state by colour alone. Pair status with a readable label or icon and preserve contrast in tenant themes.

## 4. Typography

| Role | Existing token / utility | Rule |
|---|---|---|
| Display | `text-display` | Marketing hero and major product statements; use sparingly. Font: Outfit (default) |
| Page title | `text-title` | One primary h1 per page |
| Body | `text-body` | Long-form reading and explanatory copy |
| Standard UI | `text-sm` | Most labels, tables and controls |
| Compact | `text-compact` | Navigation and dense metadata |
| Small | `text-xs` | Secondary labels |
| Micro | `text-2xs` | Status/time metadata only where still readable |
| Numeric/code | `text-mono` / `font-mono` | IDs, references and machine-like values |

Use Outfit (the default appearance font; Inter, Roboto, Poppins and Lexend are user-selectable) for headings and application content, and JetBrains Mono only for IDs, codes and technical values. Do not introduce one-off font sizes when an existing scale fits.

## 5. Spacing, shape and elevation

- Use Tailwind's 4px spacing base; align common gaps to 8px increments where practical.
- Page content should be width-constrained and use responsive side padding.
- Standard control heights are 36–44px depending on density and pointer type. Coarse-pointer controls should retain at least 44px.
- Current radius token is 0.75rem (12px, ERP default); semantic radius aliases sm/md/lg/xl derive from it. Users can adjust it 0–20px in Appearance settings.
- Use border-led separation. There are three intentional elevation levels: card, popover and modal. Avoid stacking shadows on every nested card.
- Avoid one-off radii, drop shadows and fixed pixel layouts unless the data/workflow requires them.

## 6. Layout patterns

### Marketing
- Server-rendered public content with real headings, links and metadata.
- Clear page title, concise explanation, one primary CTA and a secondary path.
- Product screenshots should show real functionality; do not fake customer logos, metrics or testimonials.
- Landing pages should explain a distinct search/user intent and not duplicate existing pages.
- Marketing carries the same ERP identity as the workspace: semantic tokens only (`primary`, `success`, `warning`, `danger`, `brand-panel`), never raw Tailwind palette hues. `tests/styles/identity-drift.test.ts` enforces this for the marketing and auth surfaces.

### Tenant workspace
- Desktop: collapsible navigation rail/sidebar, sticky topbar, max-width content area.
- Mobile: drawer for full navigation and a permission-aware bottom navigation for the most frequent destinations.
- `PageHeader` sets title, supporting description, breadcrumb and action hierarchy.
- Tables should optimise scanning and task completion; mobile cards should expose key decision fields first and secondary details on demand.

### Employee self-service
- Mobile-first command centre with workday status, top actions, leave/payslip information and relevant announcements.
- Avoid surfacing HR-admin-only actions or irrelevant analytics.

### Platform administration
- Separate authorization surface and a more operational information hierarchy.
- High-risk actions require explicit confirmation and traceable feedback.

## 7. Component rules

| Component family | Standard |
|---|---|
| Buttons | One primary action per area; secondary/tertiary actions use quieter variants; disable during pending mutations and expose loading state |
| Inputs | Persistent labels, helper text for constraints, inline validation and an announced error state |
| Dialogs | Use shared `FormDialog` when form submission/dirty-state protection applies; preserve specialised Radix shells where needed |
| Tables | Server pagination for large collections, clear sorting/filtering, stable row keys, mobile summary and accessible headers |
| Empty states | Explain why the view is empty and offer the next useful action where permitted |
| Loading states | Match skeleton shape to the destination page, not a generic spinner for entire modules |
| Errors | Explain what failed, preserve user input and provide a safe retry path |
| Status | Use semantic variants and text labels; avoid raw palette classes for workflow state |
| Tabs | Use a complete tablist/tab/tabpanel relationship with keyboard behaviour, not only visual segmented buttons |
| Navigation | Align page label, sidebar, command palette, mobile navigation and breadcrumbs |

## 8. Motion and z-layer conventions

This branch adds base tokens in `tokens.css` for motion duration/easing and layer names. New code should use these values instead of arbitrary duration/z-index values.

- Fast feedback: 120ms.
- Standard state transition: 180ms.
- Deliberate overlay/large transition: 240ms.
- Standard easing: `cubic-bezier(0.2, 0, 0, 1)`.
- Prefer opacity and transform; avoid animating layout dimensions where possible.
- Never hide a server-rendered primary heading while waiting for hydration.
- Every programmatic smooth scroll must respect `prefers-reduced-motion`.
- Existing global reduced-motion CSS remains in force; the new helper also handles JavaScript-driven scrolling.

Layer conventions (names are historical; roles are what the code uses):
- Sticky headers: 30 (`--layer-sticky`).
- Primary navigation / bottom navigation: 40 (`--layer-navigation`).
- Modal dialogs and their backdrops: 50 (`--layer-modal`).
- Portalled popovers, dropdowns, selects and tooltips that must sit above a dialog: 60 (`--layer-overlay`).
- Toast: 70 (`--layer-toast`).
- Emergency/system banner and focused skip links: 100 (`--layer-system`).

These are conventions for new/touched code; old z-index utility classes should be migrated incrementally after overlay stacking has been tested.

## 9. Accessibility baseline

Target WCAG 2.2 AA. Required checks:
- Semantic landmarks and one meaningful h1 per route; `CardTitle` defaults to `h2` and nested cards pass `as="h3"` (no heading skips).
- Every standalone shell includes a skip link and `<main id="main-content">` (home, landing/guide shell, tenant workspace, platform admin).
- Public pages that serve the `noindex` SPA shell stay crawlable in `robots.txt`; only genuinely private/internal paths (`/api/`, `/spa`, `/admin`, `/app`) are disallowed.
- Labels associated with all fields; errors associated with fields and announced.
- Keyboard focus is always visible and moves to meaningful new context after route/step changes.
- Dialogs trap focus, restore focus and prevent accidental dismissal during submit.
- Tabs expose selected state, controls and their panel.
- Colour contrast passes for light, dark and tenant-brand themes.
- Touch targets are at least 44px where practical.
- 200% zoom and narrow layouts do not hide actions.
- Reduced-motion preferences affect CSS transitions, Framer Motion and JS-driven scroll.
- Charts have text alternatives or adjacent data summaries.

## 10. Responsive and performance rules

Validate at 320, 375, 768, 1024, 1440 and 1920 CSS pixels, plus short-height, landscape, 200% zoom and keyboard-open mobile conditions.

Core Web Vitals targets at the 75th percentile:
- LCP ≤ 2.5s
- INP ≤ 200ms
- CLS ≤ 0.1

Measure mobile and desktop separately. Use route-specific bundles, keep export/chart dependencies lazy where possible, avoid large lists without pagination/virtualisation, and do not assume a green local Lighthouse score proves field performance.

## 11. Change governance

1. Use tokens and existing shared components before adding variants.
2. Keep business logic and visual refactors separate where possible.
3. Preserve route/deep-link behaviour, permission filtering, tenant scoping, API contracts and payroll correctness.
4. Add component tests for state changes and Playwright coverage for high-risk flows.
5. Add visual snapshots only after confirming deterministic data/time/viewport.
6. Do not add decorative charts, placeholder customer data, fake reviews or interaction that appears successful before the server confirms it.
