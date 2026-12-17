# WorkZenHR Frontend — Enterprise UI Reference

Status as of the enterprise UI transformation (branch `enterprise-ui`).

## Design system

- **Tokens** (`src/styles/tokens.css`, imported first in `src/app/globals.css`):
  one source for colour, spacing, radii, shadows and the type scale, mapped
  into Tailwind v4 via `@theme inline`. Semantic status tokens
  (`--success`, `--warning`, `--info`, `--danger`, `--neutral` + `-subtle`
  surfaces) are the only colours state UIs should use. Brand colour is a
  runtime CSS variable (`--brand-primary`, `--brand-primary-dark`) set by
  `BrandTheme`; the emerald default is the fallback.
- **Type scale**: `text-2xs` (micro-labels), `text-xs`, `text-sm`,
  `text-body`, `text-mono` (pair with `font-mono`), plus existing
  `text-title`/`text-display`. No ad-hoc `text-[13px]`.
- **Elevation**: two shadows only (`shadow-card`, `shadow-modal`); the stock
  Tailwind shadow ladder is aliased onto them.
- **Dark mode**: `.dark` class on `<html>`; every token has a dark value.

## Components

| Area | Location | Notes |
|---|---|---|
| Base UI | `src/components/ui/` | shadcn new-york, enhanced in place: `Button` has a `loading` prop (spinner, `aria-busy`, width-stable, keeps the accessible name); `Badge` has semantic status variants. |
| Shared | `src/components/shared/` | `DataTable` (sorting/filtering/client pagination via TanStack Table v8), `KPICard`, `Sparkline`, `ChartCard`, `StatCard`, `PageHeader`, `Breadcrumbs`, `Section`, `Container`, `EmptyState`, feedback states. |
| Forms | `src/components/forms/` | `DatePicker` (react-day-picker v9), `MultiSelect`, `FileUpload`, `FieldArray` (RHF). RichText editor is deferred (would need an editor dependency). |
| Dashboard | `src/components/dashboard/` | Widget grid (`@dnd-kit` reorder + keyboard move buttons + localStorage persistence), 10 built-in widgets, role default layouts, drill-down modal, definition→props mount seam (`widget-mount.tsx`). |
| AI | `src/lib/ai/` + `src/components/ai/` | Pure context builder + prompt templates; server-only gateway (`NEON_AI_API_KEY`/`NEON_AI_BASE_URL`; ESLint blocks client value-imports); `AIInsightPanel` always labels AI output and carries confidence + feedback. |
| Export | `src/lib/export/` + `src/components/export/` | Client-side CSV (existing util), Excel (`exceljs`, dynamic import), Print/Save-as-PDF. Callers must pass the COMPLETE dataset, never the rendered page slice. |
| Realtime | `src/lib/realtime/` + `src/hooks/` | Typed contract for the backend SSE stream (`/api/v1/tenant/notifications/stream`), `useNotificationStream` (consumed by `NotificationBell`), `useOverviewPolling` (5-minute visibility-gated polling). |

## Theming (multi-tenant)

`BrandTheme` injects tenant brand variables derived by the pure
`src/lib/theming/color-derivation.ts` engine (`deriveThemeColors`,
`computeCSSVariables`, `contrastRatio`). Light/dark variants are guaranteed
WCAG-AA against their surfaces by `src/shared/utils/brand-color.ts` (rounding
re-check). The branding admin (`BrandingSection`) previews the exact derived
hex pairs with AA verdicts before saving.

## Accessibility baseline

WCAG 2.2 AA target: visible focus rings via one global rule, 44px touch
targets on coarse pointers, `prefers-reduced-motion` respected, text-labelled
status badges, icon-only buttons named, semantic table markup, `role="meter"`/
`progressbar`/`status` where applicable. Charts are visual only where text
alternatives exist beside them.

## Testing

- `bun test` (happy-dom via `tests/setup.ts`) with characterization tests per
  module under `frontend/tests/`.
- Playwright browser E2E + visual regression under `frontend/e2e/` (#45):
  deterministic API fixtures (`e2e/fixtures.ts`), production standalone build
  via `scripts/e2e-server.mjs`, desktop and mobile projects, Linux visual
  baselines in `e2e/*-snapshots/`. Locally: `bun run build && bun run e2e`.
- Gates: `bun test`, `bunx tsc --noEmit`, `bunx eslint`, `bun run build`,
  `bunx playwright test` (CI runs the E2E job against the production build).

## Known deferred workstreams (documented, not faked)

- **Hindi / i18n**: product decision is English-only for now (#43/#48 closed
  as won't-do). The lightweight locale provider, Devanagari font fallback and
  en-IN formatting stay in place for a future localization workstream.
- **Scheduled reports / server PDF+Excel**: backend has CSV exports only; the
  frontend exports loaded data client-side.
- **Presence indicators**: no backend presence channel exists.
- **Custom domain + SSL, tenant email templates**: need backend/ops support.
- **Dashboard route mount**: the widget grid is ready; `DashboardPage` still
  renders the hand-tuned sections and rewire is a reviewed follow-up.
- **E2E/visual regression**: Playwright covers critical journeys (marketing,
  tenant auth, HR admin, ESS, manager inbox, platform admin, mobile viewports)
  with Linux visual baselines and a CI job (`e2e`); no hosted visual-diff
  service (Chromatic) is used — snapshots are committed in-repo.
- **Server-component conversion**: ~75% of components are client; conversion
  is measured work for a follow-up.
