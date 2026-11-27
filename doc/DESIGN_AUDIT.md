# WorkZenHR Design Audit — historical record

| | |
|---|---|
| Audited | 2026-11-25 |
| Status | **Historical.** All ten ranked findings were fixed in the design passes that followed; four minor additional findings remain open and are listed at the end. The file is kept as the record of what was wrong and how each fix was verified |
| Current design contract | [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) and [UI_DESIGN_SYSTEM.md](UI_DESIGN_SYSTEM.md) |

Scope of the original pass: authenticated tenant workspace, platform console, auth surfaces, marketing shell, shared primitives, tokens, responsive and accessibility risks.

---

## Design identity discovered

Restrained green-and-white enterprise SaaS language:

- Primary: emerald (`--primary: oklch(0.508 0.118 165.612)`), also the focus ring.
- Surfaces: white with warm stone neutrals (`stone-50/100/200/500/900`).
- Shape: `--radius: 0.625rem` with `rounded-md` controls and `rounded-lg` cards.
- Depth: hairline borders, `shadow-none` cards, limited green glow on marketing only.
- Typography: Geist sans, `tracking-tight` headings, dense `text-xs`/`text-sm` operations UI.
- Shell: sticky topbar, grouped left sidebar, lazy-loaded page chunks, breadcrumb strip, card dashboards, searchable/sortable tables.

The identity was worth preserving, and was: the fixes below tightened consistency rather than replacing the visual language.

## Component inventory at audit time

- `components/ui/*` — shadcn-style Button, Input, Label, Select, Dialog, Table, Skeleton, Switch, Badge, Card.
- `components/hrms/primitives/*` — PageHeader, StatCard, StatusBadge, DataTable, EmptyState, ErrorState, LoadingRows, ConfirmDialog, Avatar.
- `components/hrms/tenant-dashboard/insight-card.tsx`, `tenant-app/topbar.tsx`, `tenant-app/command-palette.tsx`.

**Parallel systems found (both since removed):** `components/common/components/ui/*` and `components/common/themes/theme.css` were a second UI kit with a parallel `--wz-*` token set, used only by a UI-kit preview route. Two token sources and two component systems in one product is the root cause of most findings below.

---

## Top 10 findings and their resolution

| # | Finding | Severity | Resolution (verified) |
|---|---|---|---|
| 1 | Three status systems rendered the same domain states differently (`StatusBadge`, `StatusPill`, local tone maps in billing and invoices) | Critical | `StatusBadge` is the single primitive. `status-pill.tsx` is now a four-line alias that renders `StatusBadge`. Local tone maps removed; `statusClass()` in `lib/client/format.ts` is the only tone source |
| 2 | Labels not programmatically associated with controls (0 `htmlFor` in the tenant shell, unnamed selects) | Critical | 130 `htmlFor=` associations and `aria-label` on filter selects. Shared form patterns carry `id`/`htmlFor` pairs |
| 3 | `DataTable` object-valued filters stringified to `[object Object]`, so the department filter silently returned nothing | High | `filterValue?: (row) => string` added to `TableFilter`; 9 call sites use it |
| 4 | Errors rendered as empty states with no retry; some tables had no loading/error branch | High | `ErrorState` with retry is used in 35 places; every table passes `loading`/`error`/`onRetry` |
| 5 | Notification popover and mobile sidebar lacked keyboard/focus handling | High | Topbar notification panel is `role="dialog" aria-modal="true"` with an Escape handler and focus-in; the mobile sidebar and command palette follow the same listener pattern |
| 6 | Duplicate UI kits and token systems | High | `components/common/` no longer exists (0 files, 0 directories). `globals.css` is the only token source; there is no `theme.css` and no `--wz-*` set |
| 7 | Mojibake and emoji contact actions in platform/lead surfaces | High | Zero mojibake sequences remain across `src/**/*.ts(x)`; Lucide icons and plain `+91` replace them |
| 8 | Platform-user creation showed the password field in plain text | High | `type="password"` with the same show/hide toggle used elsewhere (5 password inputs wired) |
| 9 | Long dialogs pushed footer actions offscreen on mobile | Medium | Handled once in the shared `DialogContent` (`max-h-[90vh]` + scroll, `components/ui/dialog.tsx`), so every dialog inherits it instead of each call site remembering |
| 10 | Dashboard date computed at module load; long forms flat and ungrouped | Medium | Date and greeting are computed during render (`tenant-dashboard.tsx`); long forms use section groupings |

## Additional findings at audit time

Resolved:

- Local currency/date helpers duplicating `lib/client/format.ts` — removed; shared `money`, `fmtDate` and `periodLabel` are used.
- `void LoadingRows` unused-import workaround in the leave shell — gone.
- Raw `<select>` elements in signup — replaced by the shared `NativeSelect` (`components/ui/native-select.tsx`), which keeps native semantics and applies the token styling.
- Fabricated "live" metrics on the auth brand panel — replaced with product facts.

Still open (minor, carried in [DESIGN_IMPROVEMENTS.md](DESIGN_IMPROVEMENTS.md)):

| Finding | Where | Note |
|---|---|---|
| Breadcrumb segments are still non-interactive text, with `aria-current="page"` on the last one | `primitives/page-header.tsx` | Not a defect — the crumbs describe location rather than navigable hierarchy, because the workspace has one level of nesting. Becomes a real issue only if nested routes are introduced |
| "Visit subdomain" is permanently `disabled` with no visible explanation | `platform-tenants/tenant-detail.tsx:90` | The operator console links to `https://{slug}.workzenhr.in`, which is unreachable from a local or pre-DNS deployment. Either derive the link from the request host or state why it is disabled |
| Signup step indicator is a `div` of buttons: no list semantics, no `aria-current="step"` | `auth/signup/signup-view.tsx:29-54` | Works for mouse and keyboard, but a screen reader gets three unlabelled buttons rather than "step 2 of 3" |
| Dead anchor left in the tenant detail actions row | `platform-tenants/tenant-detail.tsx:89` | `<a href="#/…" className="hidden" aria-hidden />` renders nothing and links nowhere; also hardcodes `workzenhr.in`, which will not match a self-hosted root domain |

## Risks noted at audit time, current position

| Risk | Now |
|---|---|
| `Table` forced `whitespace-nowrap`, `hideOnMobile` removed cells with no alternate view | Wide tables scroll inside `overflow-x-auto`; secondary columns are hidden only where a detail view exists |
| Sidebar focusable while translated offscreen | Closed sidebar is not keyboard-reachable |
| Labels/selects without programmatic names | Addressed (finding 2) |
| Dialogs unbounded on mobile | Addressed in `DialogContent` (finding 9) |
| Dark tokens exist but no runtime toggle; `.wz-dark` separate from `.dark` | `.dark` blocks exist in `globals.css`, and the product ships light-only with no switch. This is a product gap, documented in [PRD.md](PRD.md), not a defect |

## What was already good and was preserved

- Green/white identity, restrained borders, warm stone neutrals.
- Lazy-loaded page chunks with a consistent boot skeleton (`Spinner`).
- DataTable search/sort/pagination with `aria-sort` and keyboard row activation.
- Dashboard three-zone information architecture with priority actions.
- Command palette keyboard pattern.
- Centralised status and avatar palettes.
- Payslip print treatment (`.payslip-print` in `globals.css`).
- Permission and plan gating UX.

## Verification

Each resolution above was checked by reading the current source, not by trusting the change log: component existence and routing, `grep` counts for `filterValue`, `htmlFor=`, `ErrorState` and `type="password"`, a mojibake sweep across `src`, and inspection of `globals.css` tokens against the documented values.

If you are looking for current work, start from [DESIGN_IMPROVEMENTS.md](DESIGN_IMPROVEMENTS.md) or [IMPLEMENTATION_ROADMAP.md](IMPLEMENTATION_ROADMAP.md).
