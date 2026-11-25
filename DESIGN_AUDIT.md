# WorkZenHR Design Audit

Date: 2026-11-25
Scope: authenticated tenant workspace, platform admin, authentication surfaces, marketing shell, shared primitives, styling tokens, responsive and accessibility risks.

## Design identity discovered

The existing product identity is a restrained green-and-white enterprise SaaS language:

- Primary: emerald/green (`#047857` / Tailwind emerald scale / `--primary: oklch(0.508 0.118 165)`).
- Surfaces: white and warm stone neutrals (`stone-50`, `stone-100`, `stone-200`, `stone-500`, `stone-900`).
- Shape: small radius cards and controls, generally `rounded-md` / `rounded-lg`; `--radius: 0.625rem`.
- Depth: light borders, soft shadows, selected emerald tints, limited green glow on marketing surfaces.
- Typography: Geist sans via CSS variables; strong tracking-tight headings; dense `text-xs`/`text-sm` operations UI.
- Current shell: sticky topbar, grouped left sidebar, lazy-loaded page modules, breadcrumb strip, card-based dashboards, searchable/sortable tables.

This identity should be preserved. The goal is to make it more consistent and premium, not to replace it with a generic template.

## Component inventory

Canonical components currently used by the product:

- `apps/web/src/components/ui/*`: shadcn-style Button, Input, Label, Select, Dialog, Table, Skeleton, Switch, Badge, Card.
- `apps/web/src/components/hrms/primitives/*`: PageHeader, StatCard, StatusBadge, DataTable, EmptyState, ErrorState, LoadingRows, ConfirmDialog, Avatar.
- `apps/web/src/components/hrms/tenant-dashboard/insight-card.tsx`: dashboard-specific metric card.
- `apps/web/src/components/hrms/tenant-app/topbar.tsx`: workspace topbar.
- `apps/web/src/components/hrms/tenant-app/command-palette.tsx`: keyboard command palette.

Parallel/unused component systems found:

- `apps/web/src/components/common/components/ui/*` and `apps/web/src/components/common/themes/theme.css` exist but are not used by the authenticated HRMS; only the UI kit preview imports them.
- Two token sources exist: `globals.css` `--*` tokens and `theme.css` `--wz-*` tokens.

## Top 10 improvements ranked by user impact

| # | Page/Module | Problem | Evidence | Severity | UX impact | Proposed solution | Consistency risk | Effort |
|---|---|---|---|---|---|---|---|---|
| 1 | Status display across tenant and admin | Multiple status systems render the same domain states with different case/colors. | `hrms/primitives/status-badge.tsx:6-10`, `tenant-app/status-pill.tsx:4-10`, `tenant-billing.tsx:110-113`, `invoice-history.tsx:33` | Critical | Failed/pending states can look positive; trust and scanability suffer. | Make `StatusBadge` canonical; route `StatusPill` through it; remove local tone maps. | Low: preserves emerald/stone/amber/rose language. | Medium |
| 2 | Forms and dialogs | Most labels are not programmatically associated with controls; selects lack accessible names. | 64 tenant `<Label>` usages with 0 `htmlFor`; 22 `SelectTrigger` usages with 0 `aria-label`; `employee-form-dialog.tsx:62-72`, `job-dialog.tsx:40-50` | Critical | Screen-reader users cannot reliably identify fields; click on label does not focus control. | Add `id`/`htmlFor` and `aria-label` pairs in shared form patterns and high-traffic dialogs. | Low. | Medium |
| 3 | DataTable filters | Object-valued fields cannot be filtered because comparison stringifies the object. | `data-table.tsx:54-56`; employee department options at `tenant-employees.tsx:95`; object shape at `types.ts:8` | High | Department filter silently returns no rows. | Add `filterValue?: (row) => string` to `TableFilter` and use it in filtering. | Low. | Low |
| 4 | Empty/loading/error states | Errors are often rendered as empty states without retry; some tables omit loading/error props. | `data-table.tsx:74`; `tenant-billing.tsx:44-45`; `tenant-misc/announcements.tsx:29`; `tenant-recruitment.tsx:140-142`; `tenant-performance.tsx:100-102` | High | Transient failures look like no data; users cannot recover. | Use `ErrorState` with `onRetry` everywhere; pass loading/error to all tables. | Low. | Medium |
| 5 | App shell overlays | Notification popover and mobile sidebar lack complete keyboard/focus handling. | `topbar.tsx:52-75`; `tenant-app.tsx:161-164`, `:201`; command palette has better pattern at `command-palette.tsx:25,40` | High | Keyboard users can be trapped behind overlays or focus offscreen navigation. | Add Escape, outside-click close, focus move, `aria-modal`, and `inert`/`aria-hidden` for closed sidebar. | Low. | Medium |
| 6 | Design system | Duplicate UI kits and token systems. | `globals.css:46-79`, `components/common/themes/theme.css:1-14`, `components/common/components/ui/Badge.tsx:8-20`, `components/ui/badge.tsx:7-25` | High | UI kit preview does not represent the product; future components can drift. | Declare `components/ui` + `hrms/primitives` canonical; map or remove `--wz-*`; re-export common kit aliases. | Medium: do not delete public UI kit without preserving its route. | Medium |
| 7 | Auth/admin content | Mojibake and emoji contact actions in admin/lead surfaces. | `platform-tenants.tsx:66` `ðŸ“ž +91`; `signup/step-contact.tsx:59` `ðŸ‡®ðŸ‡³ +91`; `tenant-detail.tsx:123,133,140` | High | Broken glyphs make the product look unfinished. | Replace with Lucide `Phone`, `MessageCircle`, `Mail` and plain `+91`. | Low. | Low |
| 8 | Admin security/consistency | Platform-user password field is plain text. | `create-platform-user-dialog.tsx:49` | High | New privileged passwords are shoulder-surfable and inconsistent with login/signup. | Use `type="password"` and the existing show/hide toggle pattern. | Low. | Low |
| 9 | Dialog responsiveness | Long dialogs can push footer actions offscreen on mobile. | Only employee/run dialogs scroll: `employee-form-dialog.tsx:59`, `run-dialog.tsx:49`; missing in `rule-dialog.tsx:41`, `import-dialog.tsx:37`, `documents.tsx:101`, `announcements.tsx:82`, `interview-dialogs.tsx:87` | Medium | Primary actions become unreachable on short viewports. | Add shared `dialogScrollable` class (`max-h-[90vh] overflow-y-auto`) to shared `DialogContent` or affected dialogs. | Low. | Low |
| 10 | Dashboard/forms polish | Dashboard date computed at module load; long forms are flat and ungrouped. | `tenant-dashboard.tsx:44`; `employee-form-dialog.tsx:61-113`; `tenant-leave.tsx:206-229` | Medium | Stale greeting/date after midnight; forms are harder to scan. | Compute date during render; add lightweight section headings without changing payloads. | Low. | Low |

## Additional findings

- Local formatting helpers duplicate shared helpers: `tenant-billing.tsx:34-35` and `invoice-history.tsx:4-5` vs `lib/client/format.ts:32-35`.
- `tenant-leave.tsx:239` contains `void LoadingRows`, an unused-import workaround.
- Breadcrumb items are non-link spans: `primitives/page-header.tsx:9-17`; tenant detail has both back button and breadcrumbs: `tenant-detail.tsx:73,77`.
- Disabled “Visit subdomain” has no explanation: `tenant-detail.tsx:80-83`.
- Native selects/checkbox remain in signup/provisioning: `signup/step-contact.tsx:77-89`, `step-workspace.tsx:85-119`, `platform-tenants.tsx:192-195`.
- Signup step indicators lack list semantics and `aria-current="step"`: `signup-view.tsx:31-55`.
- Auth brand panel shows fabricated live-looking metrics: `auth/shared.tsx:82-91`, `:137-142`.

## Responsive and accessibility risks

- `Table` forces `whitespace-nowrap` (`components/ui/table.tsx:86`) and `hideOnMobile` removes cells instead of exposing them in an alternate view.
- Overlays need focus management; sidebar remains focusable when translated offscreen.
- Labels/selects need programmatic names.
- Dialogs need bounded height on mobile.
- Dark theme tokens exist but no runtime class toggle was found in the authenticated app; `.wz-dark` is separate from `.dark`.

## What is already good and must be preserved

- Green/white identity, restrained borders, and warm stone neutrals.
- Lazy-loaded page chunks with consistent skeleton (`tenant-app.tsx:28-45`, `page-chunk.tsx:5-14`).
- DataTable search/sort/pagination, `aria-sort`, and keyboard row activation (`data-table.tsx:48-72`, `:116`, `:140-145`).
- Dashboard three-zone information architecture and priority actions (`tenant-dashboard.tsx:66-107`, `priority-actions.tsx:23-63`).
- Command palette keyboard pattern (`command-palette.tsx:25,40`).
- Centralized status/avatar palettes (`lib/client/format.ts:41-90`).
- Payslip print treatment (`payslip-view.tsx:106-111`, `globals.css:144-149`).
- Permission and plan gating UX (`tenant-app.tsx:109-128`, `plan-gate.tsx:11-25`).

## Verification status

This audit is based on direct source reads and the prior marketing visual checks. Authenticated platform pages could not be visually verified in this pass because local auth/session state was unavailable; implementation must be followed by browser checks at 1440×900, 1280×800, 1024×768, 768×1024, and 390×844.
