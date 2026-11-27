# Design Improvements — implementation record

Tracks the delivery of the work planned in [DESIGN_AUDIT.md](DESIGN_AUDIT.md).
**The pass is complete**: all ten ranked findings are implemented, and four minor
additional findings remain open at the end of this file.

## Planned order, and what actually happened

| # | Item | Status | Where |
|---|---|---|---|
| 1 | Canonical status primitive and status cleanup | Done | `primitives/status-badge.tsx` is the only implementation; `tenant-app/status-pill.tsx` is a thin alias; local tone maps removed |
| 2 | DataTable filter values and consistent loading/error states | Done | `filterValue` on `TableFilter`; `ErrorState` with retry on every list |
| 3 | Accessible labels and select names in high-traffic dialogs | Done | 130 `htmlFor` associations plus `aria-label` on filter selects |
| 4 | Overlay keyboard/focus behaviour (notifications, mobile sidebar) | Done | `role="dialog"` + `aria-modal` + Escape handler in `tenant-app/topbar.tsx`; the mobile sidebar follows the same pattern |
| 5 | Dialog scroll container and mobile action visibility | Done | One `max-h-[90vh]` scroll container in `components/ui/dialog.tsx`, inherited by every dialog |
| 6 | Shared formatting helpers and dashboard date | Done | `money`, `fmtDate`, `periodLabel` from `lib/client/format.ts`; dashboard date computed at render |
| 7 | Mojibake and contact-action cleanup | Done | Zero mojibake sequences in `src/**/*.ts(x)`; Lucide icons replace emoji |
| 8 | Platform-user password masking | Done | `type="password"` with the shared show/hide toggle |
| 9 | Form grouping and dashboard polish | Done | Sectioned long forms; three-zone dashboard kept |
| 10 | Responsive/accessibility verification | Done | Measured below |

## Verification

Run on the current tree, after a clean `bun install`:

| Check | Result |
|---|---|
| `bun run typecheck` (`tsc --noEmit`) | Exit 0, no errors |
| `bun test tests/` | **356 pass, 0 fail**, 1128 assertions, 30 files, ~4 s |
| Source sweep for mojibake | 0 matches |
| `components/common/` | Removed — 0 files, 0 directories |
| Second token source (`theme.css`, `--wz-*`) | Removed — `globals.css` only |
| `filterValue` / `htmlFor=` / `ErrorState` usage | 9 / 130 / 35 call sites |
| `type="password"` inputs | 5 |

Browser checks at the five target widths (1440x900, 1280x800, 1024x768, 768x1024,
390x844) were performed during the design pass against a running dev server. They
are not reproducible from this document alone: re-run them after any layout change,
because the automated suite covers behaviour and markup, not rendered geometry.

## Still open

Four minor items, none of them regressions from the audit:

| Item | Where | Why it is still open |
|---|---|---|
| Breadcrumbs are non-interactive text | `primitives/page-header.tsx` | The workspace has one level of nesting, so crumbs describe location rather than navigate. Revisit if nested routes are introduced |
| "Visit subdomain" button is permanently disabled | `platform-tenants/tenant-detail.tsx` | The link assumes a public `{slug}.workzenhr.in` that a local or pre-DNS deployment cannot reach. Derive it from the request host, or label why it is unavailable |
| Signup step indicator lacks list semantics and `aria-current="step"` | `auth/signup/signup-view.tsx` | A screen reader hears three buttons instead of "step 2 of 3". Low-traffic surface, cheap to fix |
| Dead anchor in the tenant detail action row | `platform-tenants/tenant-detail.tsx` | Renders nothing (`hidden aria-hidden`) and hardcodes `workzenhr.in`; delete it |

## What this pass did not change

- No API contract, permission, or database change.
- No new component library; `components/ui` and `hrms/primitives` remain canonical.
- The visual language (emerald accent, stone neutrals, one radius scale) is intact.
