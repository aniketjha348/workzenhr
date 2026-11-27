# WorkZenHR Design System

This document defines the working design system for the authenticated HRMS and admin surfaces. It records what exists, what is canonical, and the small set of rules that should guide new work.

## Brand identity

WorkZenHR uses a calm, green-and-white enterprise language. It should feel operational, trustworthy, and quiet. Green is used for primary actions, selection, success, and navigation emphasis. Warm stone neutrals carry structure and hierarchy.

Do not introduce unrelated accent colors. Amber and rose are reserved for warning and danger states.

## Color tokens

Canonical tokens are in `apps/web/src/app/globals.css`:

- `--primary`: #205f50, a desaturated teal-green. Product surfaces use this value for every primary action. Do not hand-paint a primary with `bg-emerald-700` or `bg-[#205f50]`.
- `--primary-foreground`: white.
- `--background`, `--card`, `--popover`: white/light surfaces.
- `--foreground`, `--card-foreground`: near-black warm text.
- `--muted`, `--muted-foreground`, `--border`, `--input`: stone neutrals. Use `text-stone-500` or darker for text on white; `text-stone-400` is below AA contrast and is reserved for decorative glyphs.
- `--destructive`: rose/red.
- `--ring`: #205f50, the single focus-ring colour. Use `focus-visible:ring-ring`, never `ring-emerald-*`.
- `--chart-1` to `--chart-5`: chart palette. Charts consume these tokens; do not hardcode hex fills.
- `--status-success`, `--status-warning`, `--status-danger`, `--status-info` and their `-subtle` variants: semantic status tokens.

Semantic status colors are centralized in `apps/web/src/lib/client/format.ts` through `statusClass()` and `statusDotClass()`. Status presentation must use `StatusBadge`.

`globals.css` is the only token source. There is no second theme file and no parallel `--wz-*` set; an earlier revision of the product carried one under `components/common/themes/`, and both that file and the directory are gone. Do not reintroduce a private palette. The marketing shell uses `--marketing-*` tokens declared in the same file; those are scoped to `.marketing-shell` and must not be used in product surfaces.

Dark mode: `.dark` overrides exist in `globals.css` and every token resolves through the same variables, but the product ships light-only and has no theme switch. Do not build UI that assumes a dark surface until that switch exists.

## Typography

- Font: Geist sans via `--font-sans`.
- Page titles: `text-xl` / `text-2xl`, `font-semibold`, `tracking-tight`.
- Section headings: `text-sm` / `text-base`, `font-semibold`.
- Body/table text: `text-sm`.
- Metadata and labels: `text-xs`, `text-[11px]` sparingly.
- Numeric values: `tabular-nums`.

Avoid introducing a second type scale.

## Shape and elevation

- Controls: `rounded-md`.
- Cards and panels: `rounded-lg`.
- Radius token: `--radius: 0.75rem`.
- Borders: `border-stone-200` for panels, `border-stone-100` for internal separators.
- Panels: use the `Panel` primitive (`components/hrms/primitives/panel.tsx`) for every card or surface. It owns the radius, border and background; callers add only padding, layout and interaction classes. Pass `as` when the surface is a `button`, `section`, `ul`, etc.
- Shadows: subtle (`shadow-sm` or custom soft shadows). Avoid heavy glow in operational screens.
- Marketing may retain controlled green glow and gradient effects; product screens should stay restrained.

## Components

Canonical shared components:

- `Button`, `Input`, `Label`, `Select`, `Dialog`, `Table`, `Skeleton`, `Switch`, `Badge`, `Card` from `components/ui`.
- `PageHeader`, `Panel`, `StatCard`, `StatusBadge`, `DataTable`, `EmptyState`, `ErrorState`, `LoadingRows`, `ConfirmDialog`, `Avatar`, `Reveal` from `components/hrms/primitives` (a barrel over `primitives/*.tsx`, so both the folder import and the barrel path work).
- `StatCard` is the single dashboard metric card.
- `TenantTopbar` and the grouped sidebar inside `tenant-app.tsx` for workspace chrome.
- `CommandPalette` (`components/hrms/tenant-app/command-palette.tsx`) for global workspace search.
- `Spinner` (`components/hrms/spinner.tsx`) for the boot screen while the session resolves.

Rules:

1. Use `StatusBadge` for every domain status. Do not create local status color maps.
2. Use `DataTable` for searchable/sortable/paginated lists. Extend it instead of forking it.
3. Use `EmptyState`, `ErrorState`, and `LoadingRows` for state handling. Errors must offer retry when refresh is available.
4. Dialogs must have a title, accessible description when needed, bounded height on mobile, and visible footer actions.
5. Every input and select must have a programmatic label (`htmlFor`/`id` or `aria-label`).
6. Use shared `money`, `fmtDate`, and `periodLabel` helpers from `lib/client/format.ts`.

## Layout patterns

### Workspace shell

- Sticky topbar: tenant identity, search, notifications, user menu/logout.
- Left sidebar: grouped navigation, active emerald tint, locked modules shown with lock icon.
- Main: breadcrumb strip, then module content with `PageHeader` and cards/tables.
- Mobile: sidebar becomes an overlay with explicit close control and focus handling.

### Dashboard

Three zones:

1. Today at a glance: compact metric cards.
2. Needs your action: prioritized action list plus leave approvals.
3. Insights and context: department chart, payroll/recruitment cards, compact lists.

### Tables

- Primary actions in toolbar.
- Search and filters above table.
- Status and primary identity columns remain visible on mobile.
- Secondary columns may be hidden only if an alternate detail view exists.
- Empty, loading, and error branches are mandatory.

### Forms

- Use two-column grids only when fields are logically paired.
- Group long forms into short sections.
- Keep required markers consistent.
- Validation errors must be associated with fields via `aria-describedby` where shown.

## Interaction and accessibility

- Focus rings use `--ring` via `focus-visible:ring-ring`.
- Keyboard activation is required for clickable rows and cards.
- Overlays must support Escape, outside-click close, and focus movement.
- Buttons and links must have discernible names.
- Icon-only controls require `aria-label`.
- Do not rely on color alone for status; always show text labels.

## Responsive breakpoints

Use existing Tailwind breakpoints:

- `sm`: small phones/tablets.
- `md`: tablet.
- `lg`: desktop sidebar appears.
- `xl`: wide desktop content max width where appropriate.

Test at 1440×900, 1280×800, 1024×768, 768×1024, and 390×844.

## Non-goals

- No new component library.
- No purple/blue/orange accent system.
- No wholesale replacement of working components.
- No business logic, API contract, permission, or database changes for design work.
