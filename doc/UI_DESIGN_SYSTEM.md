# WorkZenHR — UI Design System

Applies to all three surfaces (marketing, platform console, tenant HRMS).
Reference implementation: `apps/web/src/components/hrms/primitives.tsx` (barrel over
`components/hrms/primitives/*`), `apps/web/src/app/globals.css` (the only token
source), and the shadcn/radix primitives in `apps/web/src/components/ui/*`.
Mobile reference: `apps/mobile/src/screens/*` (React Native StyleSheet tokens mirror
these values); shared tokens live in `login-screen.styles.ts` and
`home-screen.styles.ts`.

## 1. Design Principles

Premium minimalist: the interface stays out of the way of dense HR data.

- **White canvas**: page backgrounds are white; cards are white separated by
  1px stone borders — no tinted page backgrounds in app surfaces.
- **Stone neutrals**: all grays derive from the Tailwind stone palette
  (borders stone-200, table rows stone-100, headers stone-50, text stone-900/
  stone-500) for warmth over pure gray.
- **Single accent**: one refined brand green (`--primary: #205f50`),
  used for primary actions, focus rings, and positive states. Product surfaces
  use `bg-primary` / `text-primary` / `focus-visible:ring-ring`, never literal
  `emerald-*` or `bg-[#205f50]`. Semantic amber (warning) and rose (danger)
  appear only in status and error contexts.
- **Small radii and subtle elevation**: `--radius: 0.75rem` with smaller
  derivatives; cards use `shadow-none` with border separation, never heavy
  drop shadows.
- **No glassmorphism, no gradients**: flat surfaces, solid colors, crisp
  hairlines. Depth is communicated by borders and spacing, not blur.
- **Density with breathing room**: compact controls (h-9) and tight table rows
  balanced by generous card padding.

## 2. Typography

Geist Sans (via `--font-geist-sans`) for everything; tabular numerals for
figures. Scale:

| Use | Class |
|---|---|
| Page title (h1, PageHeader) | `text-xl font-semibold tracking-tight text-stone-900` |
| Stat value | `text-2xl font-semibold tracking-tight tabular-nums` |
| Section/body | `text-sm` |
| Table cells | `text-sm` (py-2.5) |
| Meta, labels, breadcrumbs | `text-xs text-muted-foreground` |
| Stat label | `text-[13px] font-medium text-muted-foreground` |
| Status badges | `text-xs font-medium` inside `px-2 py-0.5 rounded-md ring-1 ring-inset` |

## 3. Color Tokens

| Token | Value | Usage |
|---|---|---|
| `--background` / `--foreground` | white / near-black (oklch neutrals) | Page canvas |
| `--primary` | oklch(0.508 0.118 165) | Buttons, links, focus ring, active nav |
| `--border` / `--input` | oklch(0.923 0.003 48.717) | Card/table borders, inputs |
| `--muted-foreground` | oklch(0.49 0.012 58) | Secondary text |
| `--destructive` | rose (oklch 0.586 0.253 17.585) | Destructive buttons, errors |
| stone-50/100/200 | Tailwind stone | Table header bg, row borders, card borders |
| emerald-50/700 | Tailwind emerald | Positive tone (StatCard icons, success badges) |
| amber-50/700, rose-50/700 | Tailwind amber/rose | Warning/danger tones |
| Scrollbar thumb | `#d6d3d1` (hover `#a8a29e`) | `.custom-scrollbar` |

`statusClass()` (src/lib/client/format.ts) maps domain statuses (ACTIVE, PENDING,
APPROVED, DRAFT, PAID, OPEN, ...) to these tonal badge classes so every module
renders consistent state pills via the shared `StatusBadge`.

## 4. Spacing and Alignment Rules

- Cards: `p-4` (compact) to `p-6` (roomy); CardContent grids use `gap-4` /
  `gap-6`.
- Page rhythm: PageHeader (`pb-5`) then content sections stacked with `space-y-3`
  or larger; toolbars sit right above tables with `gap-2` control clusters.
- Control height: inputs, selects, buttons in toolbars are `h-9` for a uniform
  line; icon buttons `h-8 w-8` in pagination.
- Two-column responsiveness: toolbars and headers switch from stacked
  (`flex-col`) to aligned rows at `sm:` (`sm:flex-row sm:items-center
  sm:justify-between`).
- Numbers align with `tabular-nums`; long labels truncate (`truncate`,
  `min-w-0`).

## 5. Component Inventory (primitives.tsx)

| Component | Purpose | Key details |
|---|---|---|
| PageHeader | Page title block | Optional breadcrumbs (`nav aria-label="Breadcrumb"`), description, right-aligned action cluster |
| Panel | Universal surface | `rounded-lg border border-stone-200 bg-white`; polymorphic via `as` (div/button/section/ul); callers add only padding/layout/interaction classes |
| StatCard | KPI tile | Label, big tabular value, sub-line, tone icon (default/positive/warning/danger); optional onClick with hover affordance |
| DataTable | Universal list view | Client-side search (`searchKeys`), select filters, sortable columns (arrow indicator), pagination (pageSize 10 default), toolbar slot, row click |
| EmptyState | Zero-data state | Dashed stone border panel, icon circle, title, description, optional action |
| ErrorState | Failure state | Rose panel, alert icon, message, "Try again" retry button |
| LoadingRows | Skeleton loader | N skeleton rows (h-11) matching table rhythm |
| ConfirmDialog | Destructive/important confirmations | shadcn Dialog; cancel + confirm (destructive variant), loading state, disabled while working |
| Reveal | Scroll-in animation wrapper | CSS-only IntersectionObserver fade/rise; respects `prefers-reduced-motion`; used on marketing sections |
| StatusBadge | State pill | Tonal ring badge from `statusClass`; humanizes SNAKE_CASE labels |
| EmployeeAvatar | Identity chip | Initials on deterministic color (hash of id/name), sm/md/lg sizes, `aria-hidden` |
| Spinner | Full-screen/boot loader | Used by AppRoot while the session resolves |

Supporting shadcn components (Dialog, Select, Tabs, Table, Skeleton, Toast/sonner,
Tooltip, etc.) are styled to the same tokens rather than introducing new palettes.

### Application shell and navigation

Both authenticated surfaces (tenant HRMS and platform admin) share one shell
contract but keep their own branding, navigation and data:

- Topbar: 56px (`h-14`), sticky, one border-bottom hairline. Tenant carries the
  org identity, search (⌘K), notifications and user menu; platform carries the
  platform brand, "View marketing site" and admin menu.
- Sidebar: 248px expanded (`lg:w-[248px]`), 68px collapsed (`lg:w-[68px]`).
  Collapse is a desktop-only (`lg:`) affordance toggled from the topbar
  (`PanelLeftClose` / `PanelLeftOpen`); the preference is persisted per surface
  in `localStorage` by `shell/use-sidebar-collapse.ts`. Collapsed mode hides
  section labels and text, centres icons, and keeps accessible names via
  `title` + `sr-only` text. Below `lg` the sidebar is an off-canvas drawer with
  focus trap; collapse classes do not apply there.
- Active state: soft `--primary` tint with an inset left bar (tenant) or
  emerald-50 tint (platform); locked modules show a lock icon and stay visible.
- Never add a navigation item without a working route. Contextual tabs must
  map to implemented functionality (e.g. Organization tabs in
  `tenant-org/org-structure.tsx`); features behind a plan add-on (Shifts →
  `attendancePro`) are documented, not faked.

## 6. Interaction States

Every module implements the full state set — no module ships only the happy
path:

- **Loading**: DataTable shows LoadingRows skeletons; page-level loads use the
  boot Spinner; async dialogs/buttons show "Working..." and disable.
- **Empty**: EmptyState with a module-specific title/description and a primary
  action (e.g. "Add employee", "Create first job opening").
- **Error**: ErrorState with the API error message and retry (DataTable's
  `error`/`onRetry`); inline form errors surface under fields.
- **Success**: toast notifications (sonner) confirm writes ("Payroll for
  2025-07 approved."); created records appear immediately via list refresh.
- **Confirm**: destructive or consequential actions (delete employee, cancel
  payroll run, suspend tenant) always pass through ConfirmDialog.
- **Optimistic clarity**: after state transitions the status badge re-renders
  from server data — the UI never fabricates a state the API did not confirm.

## 7. Long-List Handling

- Scrollable panels use fixed heights (`max-h-96` style) plus the
  `.custom-scrollbar` class (6px stone thumb, thin scrollbar-width) so long
  lists (activity feeds, leave pending queues, payslip line items, notifications)
  scroll without layout shift.
- DataTable keeps the virtual height bounded by pagination instead of
  scrollbars: page size 10 with "Showing X–Y of Z" and prev/next icon buttons.
- Wide tables scroll horizontally inside `overflow-x-auto`; secondary columns
  use `hideOnMobile` (`hidden md:table-cell`).

## 8. Sticky Footer (Marketing Page)

The landing page pins its footer to the viewport bottom with a flex column
layout: `min-h-screen` wrapper, content area `flex-1`, footer with
`sticky top-full` behavior so it rests at the bottom even when content is
shorter than the viewport, without overlapping scrollable content on tall
pages. Footer content (product links, legal, contact) is a plain stone-bordered
row consistent with the app's hairline aesthetic.

## 9. Accessibility

- **Semantic landmarks**: `nav aria-label="Breadcrumb"` in PageHeader; app
  shells use header/nav/main regions; tables are real `<table>` markup via
  shadcn Table.
- **ARIA labels**: icon-only buttons carry `aria-label` ("Search table",
  "Previous page", "Next page"); filter selects expose their label
  (`aria-label={f.label}`); decorative avatars are `aria-hidden`.
- **Focus rings**: global `outline-ring/50` on interactive elements with the
  emerald `--ring` token — visible keyboard focus everywhere.
- **Contrast**: stone-900 on white and white on emerald-700 body pairs meet
  WCAG AA; muted text (`--muted-foreground`, oklch 0.49 0.012 58) is reserved for
  secondary strings at readable sizes.
- **Keyboard**: native button/input semantics, radix primitives ship focus
  management for dialogs/menus; table sort headers are clickable with hover
  cues and arrow indicators (icon + direction) rather than color alone.
- **Status not by color alone**: badges pair the tonal background with the
  human-readable label text.

## 10. Responsive Breakpoints

- **Mobile-first**: single-column layouts, stacked PageHeader (title then
  actions), toolbars wrap (`flex-wrap`).
- **sm (640px)**: headers and toolbars align to rows; dialog max width
  (`sm:max-w-md`).
- **md (768px)**: secondary table columns appear (`hideOnMobile`), nav
  sidebars collapse/expand; long-list panels keep bounded heights.
- **lg and up**: multi-column stat grids (2-4 StatCards per row), org chart and
  reports use the full canvas; pagination stays compact.
- Touch targets stay >= 32px (h-8/h-9 controls) on all breakpoints; tables
  switch to card-like stacked rows via `hideOnMobile` pruning rather than
  horizontal cramping.

## 11. Print

A restrained print stylesheet (`@media print` in globals.css) hides everything
except `.payslip-print` containers so a payslip prints as a clean document —
apply that class only to the payslip card to keep the rest of the chrome out.
