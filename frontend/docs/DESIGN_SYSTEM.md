# WorkZen HR — Design System

The single reference for tokens, components and usage rules. **If a value is not
in this document, it is not in the system.** Source of truth: `src/styles/tokens.css`
(raw values) → `src/app/globals.css` (`@theme inline` mapping) → Tailwind utilities.

---

## 1. Foundations

### 1.1 Colour

All colours are **OKLCH custom properties**, defined twice (`:root` light, `.dark`
dark). Components consume them through Tailwind utilities — never hex, never
`rgb()`, never a raw palette class for anything state-bearing.

| Role | Utility | Use |
|---|---|---|
| Page | `bg-background` | Marketing/auth/public pages |
| Workspace canvas | `bg-canvas` | Signed-in app shell behind cards |
| Card | `bg-card` / `text-card-foreground` | Paper surfaces on the canvas |
| Elevated | `bg-popover` | Menus, sheets, dialogs |
| Brand | `bg-primary` / `text-primary-foreground` | One action per view |
| Muted text | `text-muted-foreground` | Labels, metadata, help text |
| Border | `border-border` / `border-input` | Structure / form controls |
| Selection | `bg-primary/15` | `::selection` |

**Status layer — the only colours any state UI may use.** Each has `-subtle`
(tinted surface for chips/alerts), a base (icons, borders, fills) and a
`-foreground` (text designed to sit on the base):

| Tone | Utilities | Meaning |
|---|---|---|
| success | `bg-success-subtle text-success border-success/25` | Complete, present, approved, active |
| warning | `bg-warning-subtle text-warning border-warning/30` | Pending, late, approaching limit |
| info | `bg-info-subtle text-info border-info/25` | Neutral-but-noteworthy, on leave |
| danger | `bg-danger-subtle text-danger border-danger/25` | Rejected, absent, destructive |
| neutral | `bg-neutral-subtle text-muted-foreground border-border` | Draft, closed, disabled |

State → tone mapping lives in **one place**: `src/shared/utils/format.ts`
(`STATUS_TONE`, `STATUS_TONES`). Render with `<StatusBadge value={…} />`.

Brand colour is a runtime variable (`--brand-primary`, `--brand-primary-dark`)
set by `BrandTheme`; the emerald default is only a fallback. Derivation and
contrast guarantees live in `src/lib/theming/color-derivation.ts`.

Charts use `CHART` from `format.ts` (`var(--chart-1…5)`), so they follow theme
and brand automatically.

### 1.2 Typography

Two families, both loaded through `next/font`:

- **Display** — Plus Jakarta Sans (`h1`–`h3`, `.font-display`)
- **UI** — IBM Plex Sans (everything else)
- **Mono** — IBM Plex Mono (IDs, codes, tokens)

| Step | Utility | Size | Use |
|---|---|---|---|
| Display | `text-display` | 36 px / 42 | Marketing hero only |
| Title | `text-title` | 24 px / 32 | Page `h1` (via `PageHeader`) |
| Body | `text-body` | 16 px / 24 | Long-form copy |
| UI | `text-sm` | 14 px / 20 | **Default for all work surfaces** |
| Compact | `text-compact` | 13 px / 18 | Sidebar/menu rows |
| Small | `text-xs` | 12 px / 16 | Secondary metadata |
| Micro | `text-2xs` | 11 px / 15 | Micro-labels, badges, uppercase eyebrows — **the functional floor** |
| Preview | `text-3xs` | 9 px / 12 | Scaled-down marketing previews only — never real UI copy |

**Rules:** h1 only via `PageHeader`; card titles `h2` by default (pass `as="h3"`
only inside a sectioned card); no `text-[Npx]`; headings use display weight/scale,
body uses the UI family; `tabular-nums` applies to all tables.

### 1.3 Spacing, radius, elevation

- **Grid:** 8 px base; 4 px half-steps for inline icon gaps. Section rhythm is
  `space-y-5` in the workspace shell, `gap-4` between form fields.
- **Radius:** `--radius: 0.5rem`. `rounded-md` (6 px) controls/buttons ·
  `rounded-lg` (8 px) cards/inputs · `rounded-xl` dialogs/sheets ·
  `rounded-full` pills/avatars.
- **Elevation — two shadows only:**

| Token | Look | Use |
|---|---|---|
| `shadow-card` | 0 1px 1px @ 3% | Paper cards |
| `shadow-pop` | 0 6px 16px | Menus, popovers |
| `shadow-modal` | 0 24px 48px | Dialogs |

The stock Tailwind ladder (`shadow-xs`…`shadow-2xl`) is **aliased** onto these, so
legacy call sites inherit the token ladder. Never use `shadow-[…]`.

### 1.4 Motion

150–200 ms, `ease-out` entering, `ease-in` leaving. Animate **transform and
opacity only**. One global press response (`translateY(1px)`), one focus ring.
`prefers-reduced-motion: reduce` collapses all durations globally
(`globals.css:202`); framer-motion surfaces are wrapped in
`<MotionConfig reducedMotion="user">`.

---

## 2. Layout

`Container` (`src/components/layout/Container.tsx`) owns width and gutters:

| Size | Width | Use |
|---|---|---|
| `sm` | `max-w-2xl` | Auth, token pages, legal |
| `md` | `max-w-3xl` | Long-form |
| `lg` / `xl` | `5xl` / `6xl` | Detail pages |
| `workspace` | `1600px` (default) | App shell |

Gutters: `px-4 sm:px-6 lg:px-8`. Content vertical rhythm is the caller's.

**Breakpoints:** mobile-first; `sm 640` (dialog centred) · `md 768` (table
columns, breadcrumbs) · `lg 1024` (sidebar visible) · `xl 1280` · `2xl 1536`.

**Known responsive idioms:**
- Dialogs are **bottom sheets below `sm`** and centred cards above.
- `DataTable` renders **cards below `md`**, never a horizontally squeezed table.
- The mobile tab bar is fixed; workspace content carries `pb-24` below `lg`.
- Multi-column form grids should be `grid-cols-1 sm:grid-cols-N`.

---

## 3. Components

### 3.1 Primitives (`src/components/ui/`)

| Component | States | Notes |
|---|---|---|
| `Button` | default, destructive, outline, secondary, ghost, link × sm/default/lg/icon | `loading` prop: disables, sets `aria-busy`, swaps a centred spinner, keeps the accessible name and the width. |
| `Badge` | + `success`, `warning`, `info`, `danger`, `neutral` | Status variants are the preferred way to render any state chip. |
| `Card` | — | `CardTitle` → `h2` default; `as="h2" \| "h3" \| "h4" \| "div"`. |
| `Input` / `Textarea` / `Select` / `Checkbox` / `Switch` / `RadioGroup` | hover, focus-visible ring, `aria-invalid` ring, disabled | `aria-invalid` is styled in the primitive. |
| `Dialog` / `Sheet` / `AlertDialog` | open/closed, bottom-sheet < sm | Radix: focus trap, Escape, focus restore. |
| `DropdownMenu`, `Popover`, `Command`, `Tabs`, `Tooltip`, `Accordion` | Radix full | — |
| `Skeleton` | — | Reduced-motion gets a static tint instead of a shimmer. |

### 3.2 Shared (`src/components/shared/`)

| Component | Contract |
|---|---|
| `PageHeader` | The only `h1`. Optional breadcrumbs, muted description, wrapping action cluster. |
| `DataTable` | Sorting (`aria-sort`), filtering, pagination, selection, empty/error/loading, mobile card rendering. **Pass the complete dataset to anything that exports.** |
| `EmptyState` | `role=status` by default; `live="assertive"` for errors; `headingLevel`. |
| `Field` | `<label htmlFor>` + hint/error ids; auto-fills `aria-invalid`, `aria-describedby`, `aria-required`. Use `labelMode="labelledBy"` for non-labellable triggers. |
| `FormDialog` / `FormDialogFrame` | Submit-in-flight guard, Escape protection, width tokens `sm…5xl`. |
| `ConfirmDialog` | Confirmation for destructive actions (never `window.confirm`). |
| `StatusBadge` | Renders the canonical tone for a status string. |
| `MutButton` | `Button` driven by a mutation's pending state. |
| `PageLoading` | Layout-matched skeletons (`table` / `detail` / `form` / `dashboard`). |
| `Splash` | Branded boot state (`role="status"`). |

### 3.3 Forms

- Label every control; use `Field` or `<Label htmlFor>`.
- Validate on **submit + blur**, not on every keystroke.
- Association and announcement are handled by `Field`; keep hints above errors.
- Destructive actions go through `ConfirmDialog`.
- Mutations report through `sonner` (`toast.success` / `toast.error`), plus inline
  `InlineErrorMessage` for retrievable failures.

### 3.4 Accessibility baseline

- Visible focus everywhere: primitives carry `focus-visible:ring-[3px]`; a global
  fallback outline covers raw `a`/`button`/`[role]`.
- 44 px minimum targets on coarse pointers (`globals.css:245`); compact chips
  opt out with `data-compact`.
- No heading level skips; one `h1` per page; `CardTitle` defaults to `h2`.
- Live regions: `role="status"` for async success, `role="alert"` for errors.
- Skip link to `#main-content` in every shell (home, landing/guide shell, tenant workspace, platform admin); route changes move focus to `main`.
- Icon-only controls need `aria-label` or `sr-only` text.
- Public pages that serve the `noindex` SPA shell must stay crawlable in `robots.txt`; only genuinely private/internal paths (`/api/`, `/spa`, `/admin`, `/app`) are disallowed.
- Tables: `<th scope="col">`, `aria-sort` on sortable headers.

---

## 4. Anti-patterns (do not)

- ❌ `text-[13px]`, `p-[17px]`, `rounded-[10px]`, `shadow-[…]`
- ❌ `text-emerald-600` / `bg-rose-500` or other raw palette colours for state
- ❌ A second hex source for anything themeable (brand, leave colours, charts)
- ❌ `window.confirm` / `alert` — use `ConfirmDialog`
- ❌ `!important` outside the three print stylesheets
- ❌ Gradients as decoration (the product is flat and border-led)
- ❌ Animating width/height/top/left
- ❌ Emoji as icons — use `lucide-react`

---

## 5. Theming & dark mode

`.dark` on `<html>` (next-themes), every token has a dark value. Tenant branding
injects `--brand-primary` / `--brand-primary-dark`; both are AA-checked against
their surfaces before saving (`brand-color.ts`). Leave-type pills keep their
identity hexes with explicit dark variants in `globals.css` because the identity
colours are also exported to payroll/report files.

---

## 6. Illustration palette (marketing only)

Marketing preview sections (`src/modules/marketing/ui/sections/*`) use raw
`emerald` / `teal` / `amber` utilities. This is **deliberate**: those sections are
pictures of a product, and `--success` is a darker green than the accent used in
the hero. They are exempt from the status-token rule, and no real interface may
copy their colour choices. If the previews are ever made interactive app views,
they must be migrated; until then, treat this as a documented exception.

---

## 7. Change protocol

1. Add or change a token in `src/styles/tokens.css` (both themes).
2. Map it in `globals.css` `@theme inline`.
3. Update this document in the same commit.
4. Never introduce a component-local colour, shadow or size that bypasses a token.
