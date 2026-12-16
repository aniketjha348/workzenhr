# WorkZenHR Enterprise UI Transformation — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Transform the entire WorkZenHR frontend into an enterprise-grade, multi-tenant, AI-enhanced platform with role-based experiences, real-time data, customizable dashboards, export/scheduled reports, and full accessibility compliance.

**Architecture:** Horizontal infrastructure first (Design System, Real-Time, Widget Framework, AI Insights, Export, Theming) → Parallel module transformations (Leave, Attendance, Recruitment, Settings, Auth, Reports) → Polish & rollout. All built on Next.js 15 App Router, shadcn/ui, TanStack Query, Zustand, Recharts.

**Tech Stack:** Next.js 15+, React 19, TypeScript strict, Tailwind CSS v4, shadcn/ui (new-york), Radix UI, TanStack Query v5, Zustand, Recharts, @dnd-kit, Neon AI Gateway, BullMQ, @react-pdf/renderer, exceljs, Playwright, Vitest, Storybook.

**Spec:** `docs/superpowers/specs/2026-12-11-enterprise-ui-transformation-design.md`

---

## Global Constraints

- **Framework:** Next.js 15+ App Router, React 19, TypeScript 5.6+ strict mode
- **UI Library:** shadcn/ui components only — no custom CSS, no ad-hoc Tailwind values
- **Tokens:** All colors, spacing, radii, shadows, typography via CSS custom properties (OKLCH)
- **Theming:** Runtime tenant theming via `BrandTheme` + `TenantThemeProvider` (CSS variable injection)
- **State:** TanStack Query (server), Zustand (client UI), React Context (auth/theme/realtime)
- **Real-Time:** SSE via Next.js Route Handlers (`/api/realtime/*`), Redis Pub/Sub
- **Charts:** Recharts only — tree-shakable, accessible, SSR-friendly
- **Forms:** React Hook Form + Zod (existing pattern)
- **Auth:** Existing session store (`useTenantSession`, `usePermissions`)
- **Testing:** Vitest (unit, >80%), Playwright (E2E, 100% critical paths), Storybook (visual)
- **Accessibility:** WCAG 2.2 AA — axe-core 0 violations, keyboard, screen reader, reduced motion, 44px touch targets
- **Mobile-First:** Default styles mobile, enhance at `md:`, `lg:`, `xl:`, `2xl:` breakpoints
- **Internationalization:** en-IN + Hindi (existing locale system)
- **No Marketing UI:** Zero hero sections, gradients, glassmorphism, decorative illustrations on dashboards

---

## Review Focus

| Input / Condition | Expected Behavior | Owning Task |
|-------------------|-------------------|-------------|
| Tenant with custom brand color failing WCAG AA | Auto-derive compliant variant, show warning in branding UI | G1 |
| SSE connection drops (network flake) | Exponential backoff reconnect, stale data banner, offline queue flush on reconnect | B5 |
| AI insight returns hallucinated metric | Insight card shows confidence score, feedback (👍/👎) logs for review, human-in-loop | D4 |
| Export of 50k+ rows to Excel | Streaming write, chunked download, progress indicator, no OOM | E2 |
| Drag-drop on touch device (mobile) | Long-press (500ms) activates, Move Up/Down buttons always visible | C2 |
| Role permission change mid-session | Navigation + quick actions update without reload, widgets re-filter | F* |
| Dark mode + custom tenant brand | Computed contrast validated, fallback to safe palette if fail | G1 |
| 200% browser zoom on dashboard | No horizontal scroll, all text readable, touch targets ≥44px | A6 |
| Screen reader on live KPI update | `role="status" aria-atomic="true"` announces "Headcount: 247, up 3" | B2 |
| Scheduled report fails (email bounce) | Retry 3x with backoff, alert tenant admin, log in audit | E4 |

---

## Team A: Design System & Core Components (3-4 weeks)

### Task A1: Token System & Tailwind Config

**Files:**
- Create: `frontend/src/styles/tokens.css`
- Modify: `frontend/tailwind.config.ts`, `frontend/src/app/globals.css`
- Test: `frontend/tests/styles/tokens.test.ts`

**Interfaces:**
- Consumes: None (foundation)
- Produces: CSS custom properties (all `--color-*`, `--spacing-*`, `--radius-*`, `--shadow-*`, `--text-*`, `--font-*`)

- [ ] **Step 1: Write failing test for token completeness**

```typescript
// frontend/tests/styles/tokens.test.ts
import { readFileSync } from 'fs';
const tokens = readFileSync('frontend/src/styles/tokens.css', 'utf-8');
const required = [
  '--color-primary', '--color-primary-foreground', '--color-accent', '--color-accent-foreground',
  '--color-success', '--color-success-subtle', '--color-warning', '--color-warning-subtle',
  '--color-danger', '--color-danger-subtle', '--color-info', '--color-info-subtle',
  '--color-background', '--color-canvas', '--color-foreground', '--color-card', '--color-border',
  '--color-muted', '--color-muted-foreground', '--surface-raised', '--surface-sunken',
  '--shadow-card', '--shadow-modal', '--text-display', '--text-title', '--text-body',
  '--text-sm', '--text-xs', '--text-2xs', '--text-mono', '--font-sans', '--font-mono',
  '--radius-sm', '--radius-md', '--radius-lg', '--radius-xl',
];
test('all required tokens defined', () => {
  required.forEach(t => expect(tokens).toContain(t));
});
```

- [ ] **Step 2: Run test to verify it fails**

```bash
cd frontend && npm test -- tests/styles/tokens.test.ts
# Expected: FAIL - tokens.css missing or incomplete
```

- [ ] **Step 3: Create `frontend/src/styles/tokens.css` with full token set (light + dark + tenant override)**

Per spec Section 5: OKLCH values for all color tokens, 4px spacing base, 2 shadow elevations, Inter + JetBrains Mono fonts, 0/4/8/9999px radii.

- [ ] **Step 4: Update `frontend/tailwind.config.ts` to map tokens to Tailwind utilities**

```typescript
// tailwind.config.ts
theme: {
  extend: {
    colors: {
      primary: 'var(--color-primary)',
      'primary-foreground': 'var(--color-primary-foreground)',
      accent: 'var(--color-accent)',
      'accent-foreground': 'var(--color-accent-foreground)',
      success: 'var(--color-success)',
      'success-subtle': 'var(--color-success-subtle)',
      warning: 'var(--color-warning)',
      'warning-subtle': 'var(--color-warning-subtle)',
      danger: 'var(--color-danger)',
      'danger-subtle': 'var(--color-danger-subtle)',
      info: 'var(--color-info)',
      'info-subtle': 'var(--color-info-subtle)',
      background: 'var(--color-background)',
      canvas: 'var(--color-canvas)',
      foreground: 'var(--color-foreground)',
      card: 'var(--color-card)',
      border: 'var(--color-border)',
      muted: 'var(--color-muted)',
      'muted-foreground': 'var(--color-muted-foreground)',
      surface: {
        raised: 'var(--surface-raised)',
        sunken: 'var(--surface-sunken)',
      },
    },
    fontFamily: {
      sans: ['var(--font-sans)'],
      mono: ['var(--font-mono)'],
    },
    fontSize: {
      display: ['var(--text-display)', { lineHeight: 'var(--text-display--line-height)', letterSpacing: 'var(--text-display--letter-spacing)' }],
      title: ['var(--text-title)', { lineHeight: 'var(--text-title--line-height)', letterSpacing: 'var(--text-title--letter-spacing)' }],
      body: ['var(--text-body)', { lineHeight: 'var(--text-body--line-height)' }],
      sm: ['var(--text-sm)', { lineHeight: 'var(--text-sm--line-height)' }],
      xs: ['var(--text-xs)', { lineHeight: 'var(--text-xs--line-height)' }],
      '2xs': ['var(--text-2xs)', { lineHeight: 'var(--text-2xs--line-height)', letterSpacing: 'var(--text-2xs--letter-spacing)' }],
      mono: ['var(--text-mono)', { lineHeight: 'var(--text-mono--line-height)', fontFamily: 'var(--font-mono)' }],
    },
    boxShadow: {
      card: 'var(--shadow-card)',
      modal: 'var(--shadow-modal)',
    },
    borderRadius: {
      sm: 'var(--radius-sm)',
      md: 'var(--radius-md)',
      lg: 'var(--radius-lg)',
      xl: 'var(--radius-xl)',
    },
  },
}
```

- [ ] **Step 5: Update `frontend/src/app/globals.css` to import tokens.css and remove duplicate token definitions**

- [ ] **Step 6: Run test to verify it passes**

```bash
cd frontend && npm test -- tests/styles/tokens.test.ts
# Expected: PASS
```

- [ ] **Step 7: Commit**

```bash
git add frontend/src/styles/tokens.css frontend/tailwind.config.ts frontend/src/app/globals.css frontend/tests/styles/tokens.test.ts
git commit -m "feat(design-system): add complete token system with OKLCH colors, spacing, typography, shadows"
```

---

### Task A2: Base Components (Button, Input, Card, Badge, Avatar, Tooltip, Dropdown, Modal, Tabs, Accordion)

**Files:**
- Create: `frontend/src/components/ui/button.tsx`, `input.tsx`, `card.tsx`, `badge.tsx`, `avatar.tsx`, `tooltip.tsx`, `dropdown-menu.tsx`, `dialog.tsx`, `tabs.tsx`, `accordion.tsx`
- Modify: `frontend/components.json` (ensure all components registered)
- Test: `frontend/tests/components/ui/base-components.test.tsx`

**Interfaces:**
- Consumes: Tokens from A1
- Produces: Re-exported shadcn components with enterprise defaults (size variants, loading states, accessible labels)

- [ ] **Step 1: Write failing tests for each component's enterprise requirements**

```typescript
// frontend/tests/components/ui/base-components.test.tsx
import { render, screen } from '@testing-library/react';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';

test('Button: has loading state with spinner and aria-busy', () => {
  render(<Button loading>Save</Button>);
  expect(screen.getByRole('button')).toHaveAttribute('aria-busy', 'true');
  expect(screen.getByRole('button')).toHaveAttribute('disabled');
  expect(screen.getByLabelText(/loading/i)).toBeInTheDocument();
});

test('Button: focus-visible ring uses --color-ring token', () => {
  render(<Button>Test</Button>);
  const btn = screen.getByRole('button');
  expect(btn).toHaveStyle({ outlineColor: 'var(--color-ring)' });
});

test('Card: uses --surface-raised and --shadow-card tokens', () => {
  render(<Card>Content</Card>);
  expect(screen.getByText('Content').parentElement).toHaveStyle({
    backgroundColor: 'var(--surface-raised)',
    boxShadow: 'var(--shadow-card)',
  });
});

test('Badge: semantic variants use status tokens (success/warning/danger/info)', () => {
  const { rerender } = render(<Badge variant="success">Active</Badge>);
  expect(screen.getByText('Active')).toHaveStyle({ backgroundColor: 'var(--color-success-subtle)', color: 'var(--color-success)' });
  rerender(<Badge variant="warning">Pending</Badge>);
  expect(screen.getByText('Pending')).toHaveStyle({ backgroundColor: 'var(--color-warning-subtle)', color: 'var(--color-warning)' });
  rerender(<Badge variant="danger">Error</Badge>);
  expect(screen.getByText('Error')).toHaveStyle({ backgroundColor: 'var(--color-danger-subtle)', color: 'var(--color-danger)' });
  rerender(<Badge variant="info">Info</Badge>);
  expect(screen.getByText('Info')).toHaveStyle({ backgroundColor: 'var(--color-info-subtle)', color: 'var(--color-info)' });
});

test('Modal (Dialog): traps focus, restores on close, respects reduced-motion', () => {
  // Test focus trap, escape close, portal rendering
});
```

- [ ] **Step 2: Run tests to verify they fail**

```bash
cd frontend && npm test -- tests/components/ui/base-components.test.tsx
# Expected: FAIL - components don't exist or lack enterprise features
```

- [ ] **Step 3: Generate shadcn components with enterprise customizations**

```bash
cd frontend && npx shadcn@latest add button card badge avatar tooltip dropdown-menu dialog tabs accordion
```

Then enhance each:
- **Button:** Add `loading` prop (spinner + `aria-busy`), `size` variants (sm/md/lg/icon), ensure `focus-visible` ring uses `--color-ring`
- **Card:** Default to `--surface-raised` background, `--shadow-card` elevation, `rounded-lg` (`--radius-lg`)
- **Badge:** Semantic variants (`success`, `warning`, `danger`, `info`, `neutral`) mapping to status tokens
- **Avatar:** Fallback to initials, status indicator overlay (green dot)
- **Tooltip:** `delayDuration={200}`, `skipDelayDuration={100}`, accessible via `aria-describedby`
- **DropdownMenu:** Keyboard navigation (arrows, home/end, type-ahead), `role="menu"`
- **Dialog:** Focus trap, `aria-modal="true"`, escape close, portal to body, respects `prefers-reduced-motion`
- **Tabs:** `role="tablist"`, keyboard activation (auto vs manual), indicator animation
- **Accordion:** Single/multiple open, icons rotate, content animation

- [ ] **Step 4: Run tests to verify they pass**

```bash
cd frontend && npm test -- tests/components/ui/base-components.test.tsx
# Expected: PASS
```

- [ ] **Step 5: Add Storybook stories for each component with all variants**

- [ ] **Step 6: Commit**

```bash
git add frontend/src/components/ui/*.tsx frontend/tests/components/ui/base-components.test.tsx frontend/.storybook/*
git commit -m "feat(design-system): add enterprise base components with semantic variants, loading states, a11y"
```

---

### Task A3: Data Components (DataGrid, ChartCard, KPICard, Sparkline, StatCard)

**Files:**
- Create: `frontend/src/components/data/data-grid.tsx`, `chart-card.tsx`, `kpi-card.tsx`, `sparkline.tsx`, `stat-card.tsx`
- Test: `frontend/tests/components/data/data-components.test.tsx`

**Interfaces:**
- Consumes: Base components (A2), Tokens (A1), TanStack Query types
- Produces: Reusable data display components with sorting, filtering, pagination, export hooks

- [ ] **Step 1: Write failing tests**

```typescript
// frontend/tests/components/data/data-components.test.tsx
import { render, screen, fireEvent } from '@testing-library/react';
import { DataGrid } from '@/components/data/data-grid';
import { KPICard } from '@/components/data/kpi-card';
import { ChartCard } from '@/components/data/chart-card';

const columns = [
  { key: 'name', header: 'Name', sortable: true },
  { key: 'status', header: 'Status', render: (v) => <Badge variant={v}>{v}</Badge> },
];
const data = [
  { id: 1, name: 'Alice', status: 'active' },
  { id: 2, name: 'Bob', status: 'pending' },
];

test('DataGrid: sorts on header click, shows sort indicator', () => {
  render(<DataGrid columns={columns} data={data} sortable />);
  fireEvent.click(screen.getByText('Name'));
  expect(screen.getByText('Alice')).toHaveAttribute('data-row-index', '0');
  expect(screen.getByText('Bob')).toHaveAttribute('data-row-index', '1');
  fireEvent.click(screen.getByText('Name'));
  expect(screen.getByText('Bob')).toHaveAttribute('data-row-index', '0');
});

test('DataGrid: pagination controls work, page size selector', () => {
  const largeData = Array.from({ length: 50 }, (_, i) => ({ id: i, name: `User ${i}`, status: 'active' }));
  render(<DataGrid columns={columns} data={largeData} pagination pageSize={10} />);
  expect(screen.getAllByRole('row').length).toBe(11); // 10 data + header
  fireEvent.click(screen.getByText('2'));
  expect(screen.getByText('User 10')).toBeInTheDocument();
});

test('DataGrid: column filter (text, select, date)', () => {
  render(<DataGrid columns={columns} data={data} filterable />);
  fireEvent.change(screen.getByPlaceholderText('Filter Name...'), { target: { value: 'Ali' } });
  expect(screen.getByText('Alice')).toBeInTheDocument();
  expect(screen.queryByText('Bob')).not.toBeInTheDocument();
});

test('KPICard: displays value, label, trend sparkline, click handler', () => {
  render(<KPICard label="Headcount" value={247} trend={[240, 242, 245, 247]} onClick={vi.fn()} />);
  expect(screen.getByText('Headcount')).toBeInTheDocument();
  expect(screen.getByText('247')).toBeInTheDocument();
  expect(screen.getByRole('img', { hidden: true })).toBeInTheDocument(); // sparkline
  fireEvent.click(screen.getByText('247'));
  // onClick called
});

test('ChartCard: renders Recharts responsive container, shows tooltip on hover', () => {
  render(<ChartCard data={[{x: 1, y: 10}, {x: 2, y: 20}]} xKey="x" series={[{key: 'y', name: 'Value'}]} />);
  expect(screen.getByTestId('recharts-wrapper')).toBeInTheDocument();
});
```

- [ ] **Step 2: Run tests to verify they fail**

- [ ] **Step 3: Implement DataGrid using `@tanstack/react-table` v8**

Features: Column sorting (multi), filtering (text/select/date/number), pagination (client/server), row selection, column visibility, density toggle, export button, keyboard navigation, virtualization for >100 rows.

```typescript
// frontend/src/components/data/data-grid.tsx
import { useReactTable, getCoreRowModel, getSortedRowModel, getFilteredRowModel, getPaginationRowModel, flexRender } from '@tanstack/react-table';
// ... full implementation with shadcn Table primitives
```

- [ ] **Step 4: Implement KPICard, StatCard, Sparkline, ChartCard**

- KPICard: Large value, label, hint, optional trend sparkline (recharts AreaChart), clickable → drill-down
- StatCard: Compact version for dense grids
- Sparkline: Minimal AreaChart, no axes, responsive width, `aria-hidden` with `aria-label` summary
- ChartCard: Wrapper with title, subtitle, actions, responsive Recharts container, legend, tooltip

- [ ] **Step 5: Run tests to verify they pass**

- [ ] **Step 6: Add Storybook stories with knobs for data, columns, variants**

- [ ] **Step 7: Commit**

```bash
git add frontend/src/components/data/* frontend/tests/components/data/* frontend/.storybook/*
git commit -m "feat(design-system): add data components (DataGrid, KPICard, ChartCard, Sparkline, StatCard)"
```

---

### Task A4: Form Components (FieldArray, DatePicker, Select, MultiSelect, FileUpload, RichText)

**Files:**
- Create: `frontend/src/components/forms/field-array.tsx`, `date-picker.tsx`, `select.tsx`, `multi-select.tsx`, `file-upload.tsx`, `rich-text.tsx`
- Test: `frontend/tests/components/forms/form-components.test.tsx`

**Interfaces:**
- Consumes: Base components (A2), React Hook Form, Zod
- Produces: Form primitives with validation, accessibility, mobile optimization

- [ ] **Step 1: Write failing tests for RHF integration, validation, a11y**

- [ ] **Step 2: Implement each using shadcn primitives + RHF `Controller`**

- **DatePicker:** `react-day-picker` + Popover, range support, keyboard nav, `inputmode="numeric"` for year
- **Select/MultiSelect:** Combobox pattern, searchable, creatable, grouped options, virtualized
- **FileUpload:** Drag-drop zone, paste support, progress, preview, validation (type/size)
- **RichText:** TipTap or Plate, toolbar, mentions, sanitize output
- **FieldArray:** Append/remove/move, validation per item, minimum/maximum

- [ ] **Step 3: Run tests, add Storybook, commit**

---

### Task A5: Layout Components (Sidebar, Topbar, Breadcrumb, PageHeader, Section, Container, Grid)

**Files:**
- Create: `frontend/src/components/layout/sidebar.tsx`, `topbar.tsx`, `breadcrumb.tsx`, `page-header.tsx`, `section.tsx`, `container.tsx`, `grid.tsx`
- Test: `frontend/tests/components/layout/layout-components.test.tsx`

**Interfaces:**
- Consumes: Base components (A2), Role types, Navigation config
- Produces: Role-aware shell components

- [ ] **Step 1: Write tests for responsive behavior, role-based navigation, collapsible sidebar**

- [ ] **Step 2: Implement**

- **Sidebar:** Collapsible (full → rail → hidden), role-based nav items, badge counts, keyboard shortcut (`Cmd/Ctrl + B`)
- **Topbar:** Global search (Cmd/Ctrl + K), notifications, user menu, quick actions, theme toggle
- **Breadcrumb:** Auto-generated from route, clickable segments, truncation on mobile
- **PageHeader:** Title, description, actions, breadcrumb integration
- **Section:** Semantic `<section>` with heading, optional action, responsive spacing
- **Container:** Max-width variants (sm/md/lg/xl/full), padding responsive
- **Grid:** CSS Grid wrapper with gap tokens, auto-fit columns

- [ ] **Step 3: Run tests, add Storybook, commit**

---

### Task A6: Feedback Components (Toast, Alert, Progress, Skeleton, EmptyState, ErrorBoundary)

**Files:**
- Create: `frontend/src/components/feedback/toast.tsx`, `alert.tsx`, `progress.tsx`, `skeleton.tsx`, `empty-state.tsx`, `error-boundary.tsx`
- Test: `frontend/tests/components/feedback/feedback-components.test.tsx`

**Interfaces:**
- Consumes: Base components (A2), Sonner (toast), React Error Boundary
- Produces: Consistent feedback patterns

- [ ] **Step 1: Write tests for toast positioning, alert variants, skeleton shapes, error boundary fallback**

- [ ] **Step 2: Implement**

- **Toast:** Sonner integration, promise API, action buttons, persist option, mobile bottom
- **Alert:** Semantic variants (success/warning/danger/info), dismissible, icon, link
- **Progress:** Determinate/indeterminate, size variants, label, ARIA `progressbar`
- **Skeleton:** Shimmer animation (respects reduced-motion), variants (text, card, chart, table, avatar)
- **EmptyState:** Illustration, title, description, primary/secondary actions, responsive
- **ErrorBoundary:** Class component, fallback UI, reset keys, error logging hook

- [ ] **Step 3: Run tests, add Storybook, commit**

---

### Task A7: Theme Engine (BrandTheme, TenantThemeProvider, Color Derivation, Preview)

**Files:**
- Modify: `frontend/src/modules/tenant-workspace/ui/BrandTheme.tsx`
- Create: `frontend/src/lib/theming/tenant-theme.ts`, `tenant-theme-provider.tsx`, `color-derivation.ts`, `branding-admin.tsx`
- Test: `frontend/tests/lib/theming/theme-engine.test.ts`

**Interfaces:**
- Consumes: Tokens (A1), Tenant API (`/api/v1/tenant/branding`)
- Produces: Runtime CSS variable injection, admin UI for branding

- [ ] **Step 1: Write tests for color derivation (WCAG AA), CSS variable injection, preview mode**

```typescript
// frontend/tests/lib/theming/theme-engine.test.ts
import { deriveThemeColors, computeCSSVariables } from '@/lib/theming/color-derivation';

test('deriveThemeColors: returns light/dark variants meeting WCAG AA', () => {
  const result = deriveThemeColors('#1E40AF'); // Primary blue
  expect(result.light).toBeDefined();
  expect(result.dark).toBeDefined();
  // Contrast ratio >= 4.5:1 against white/black backgrounds
});

test('computeCSSVariables: generates valid CSS custom properties', () => {
  const theme = { primary: '#1E40AF', accent: '#D97706', logo: { light: '/logo.svg', dark: '/logo-dark.svg' } };
  const vars = computeCSSVariables(theme);
  expect(vars['--brand-primary']).toBeDefined();
  expect(vars['--brand-primary-dark']).toBeDefined();
  expect(vars['--color-primary']).toBe(vars['--brand-primary']);
});

test('TenantThemeProvider: injects variables on mount, cleans up on unmount', () => {
  // Render with provider, check document.documentElement.style
});
```

- [ ] **Step 2: Run tests to verify they fail**

- [ ] **Step 3: Implement color derivation (APCA/WCAG contrast calculation)**

```typescript
// frontend/src/lib/theming/color-derivation.ts
export function deriveThemeColors(hex: string): { light: string; dark: string } {
  // Convert to OKLCH, adjust lightness for AA contrast on white (light) and black (dark)
  // Return OKLCH strings
}

export function computeCSSVariables(theme: TenantTheme): Record<string, string> {
  const { light, dark } = deriveThemeColors(theme.colors.primary);
  return {
    '--brand-primary': light,
    '--brand-primary-dark': dark,
    '--color-primary': `var(--brand-primary)`,
    '--color-ring': `var(--brand-primary)`,
    '--sidebar-primary': `var(--brand-primary)`,
    ...(theme.colors.accent ? { '--color-accent': theme.colors.accent } : {}),
    ...(theme.cssVariables || {}),
  };
}
```

- [ ] **Step 4: Enhance `BrandTheme.tsx` to use derivation, support accent, fonts, custom CSS**

- [ ] **Step 5: Create `TenantThemeProvider` (client component) for SSR-safe injection**

- [ ] **Step 6: Build Branding Admin UI (Settings → Branding)**
  - Color picker (primary, accent) with live preview
  - Logo upload (light/dark/favicon), cropper
  - Font selector (Google Fonts, preview)
  - Custom CSS variable editor (advanced)
  - Preview iframe (mobile/desktop toggle)
  - "Reset to defaults" action
  - Validation: warns if contrast fails, auto-fix button

- [ ] **Step 7: Run tests, add Storybook for admin UI, commit**

```bash
git add frontend/src/lib/theming/* frontend/src/modules/tenant-workspace/ui/BrandTheme.tsx frontend/src/modules/settings/ui/sections/BrandingSection.tsx frontend/tests/lib/theming/*
git commit -m "feat(theming): add multi-tenant theme engine with WCAG derivation, admin UI, live preview"
```

---

## Team B: Real-Time & Notification Infrastructure (2-3 weeks)

### Task B1: SSE Route Handlers (`/api/realtime/*`)

**Files:**
- Create: `frontend/src/app/api/realtime/tenant/[tenantId]/kpis/route.ts`, `notifications/route.ts`, `presence/route.ts`
- Test: `frontend/tests/api/realtime/route-handlers.test.ts`

**Interfaces:**
- Consumes: Redis client, Tenant auth middleware
- Produces: SSE endpoints with event stream

- [ ] **Step 1: Write tests for SSE connection, event format, auth, heartbeat**

- [ ] **Step 2: Implement SSE handlers with Redis Pub/Sub subscription**

```typescript
// frontend/src/app/api/realtime/tenant/[tenantId]/kpis/route.ts
export async function GET(req: Request, { params }: { params: { tenantId: string } }) {
  const tenantId = params.tenantId;
  // Verify tenant access
  const stream = new ReadableStream({
    async start(controller) {
      const encoder = new TextEncoder();
      const send = (event: string, data: unknown) => {
        controller.enqueue(encoder.encode(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`));
      };
      // Subscribe to Redis channel
      const subscriber = redis.duplicate();
      await subscriber.subscribe(`kpis:${tenantId}`);
      subscriber.on('message', (channel, message) => send('kpi-update', JSON.parse(message)));
      // Heartbeat
      const interval = setInterval(() => send('heartbeat', { ts: Date.now() }), 30000);
      req.signal.addEventListener('abort', () => {
        clearInterval(interval);
        subscriber.unsubscribe(`kpis:${tenantId}`);
        subscriber.quit();
      });
    },
  });
  return new Response(stream, {
    headers: { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache', 'Connection': 'keep-alive' },
  });
}
```

- [ ] **Step 3: Run tests, commit**

---

### Task B2: Client Hooks (`useRealtimeKpis`, `useNotifications`, `usePresence`)

**Files:**
- Create: `frontend/src/hooks/use-realtime.ts`, `use-notifications.ts`, `use-presence.ts`
- Test: `frontend/tests/hooks/realtime-hooks.test.ts`

**Interfaces:**
- Consumes: SSE endpoints (B1), TanStack Query, Zustand
- Produces: React hooks with auto-reconnect, typed events

- [ ] **Step 1: Write tests for connection lifecycle, event handling, reconnect, cleanup**

- [ ] **Step 2: Implement hooks using EventSource with wrapper**

```typescript
// frontend/src/hooks/use-realtime.ts
export function useRealtimeKpis(tenantId: string) {
  const queryClient = useQueryClient();
  useEffect(() => {
    const es = new EventSource(`/api/realtime/tenant/${tenantId}/kpis`);
    es.addEventListener('kpi-update', (e) => {
      const data = JSON.parse(e.data);
      queryClient.setQueryData(['kpis', tenantId], data);
    });
    es.addEventListener('heartbeat', () => { /* connection alive */ });
    return () => es.close();
  }, [tenantId, queryClient]);
}
```

- [ ] **Step 3: Implement Notification Center hook (Zustand store + SSE)**

- [ ] **Step 4: Implement Presence hook (who's online, viewing same entity)**

- [ ] **Step 5: Run tests, commit**

---

### Task B3: Notification Center (In-App, Toast, Email, Push)

**Files:**
- Create: `frontend/src/components/notifications/notification-center.tsx`, `notification-bell.tsx`, `notification-preferences.tsx`
- Create: `frontend/src/stores/notification-store.ts`
- Test: `frontend/tests/components/notifications/notification-center.test.tsx`

**Interfaces:**
- Consumes: Notification hook (B2), User preferences API
- Produces: Full notification UI with grouping, filtering, actions

- [ ] **Step 1: Write tests for grouping, read/unread, actions, preferences**

- [ ] **Step 2: Implement Zustand store with persistence**

- [ ] **Step 3: Build Notification Center (slide-over panel)**
  - Tabs: All, Unread, Mentions, Approvals, System
  - Group by date, mark all read, bulk actions
  - Click → navigate to entity, mark read
  - Real-time badge on bell icon

- [ ] **Step 4: Notification Preferences UI (per channel: in-app, email, push)**

- [ ] **Step 5: Run tests, add Storybook, commit**

---

### Task B4: Presence Indicators (Avatar Rings, "Viewing Now")

**Files:**
- Create: `frontend/src/components/presence/presence-indicator.tsx`, `presence-avatar.tsx`
- Test: `frontend/tests/components/presence/presence-indicator.test.tsx`

**Interfaces:**
- Consumes: Presence hook (B2)
- Produces: Visual presence UI

- [ ] **Step 1: Write tests for online/offline, viewing same entity, idle detection**

- [ ] **Step 2: Implement green ring on avatar, tooltip "Viewing [Entity]", idle after 5min**

- [ ] **Step 3: Run tests, commit**

---

### Task B5: Connection Resilience (Reconnect, Backoff, Offline Queue)

**Files:**
- Modify: `frontend/src/hooks/use-realtime.ts`, `use-notifications.ts`
- Create: `frontend/src/lib/realtime/connection-manager.ts`
- Test: `frontend/tests/lib/realtime/connection-manager.test.ts`

**Interfaces:**
- Consumes: SSE hooks (B2)
- Produces: Robust connection management

- [ ] **Step 1: Write tests for exponential backoff, offline detection, queue flush**

- [ ] **Step 2: Implement `ConnectionManager` class**
  - States: `connecting`, `connected`, `reconnecting`, `disconnected`, `failed`
  - Backoff: 1s, 2s, 4s, 8s, 16s, 30s (max), jitter ±20%
  - Offline queue: Mutation queue (IndexedDB) → flush on reconnect
  - Stale data banner: "Showing cached data — reconnecting..."

- [ ] **Step 3: Integrate into all real-time hooks**

- [ ] **Step 4: Run tests, commit**

---

## Team C: Widget Framework & Dashboard (3-4 weeks)

### Task C1: Widget Registry & Type System

**Files:**
- Create: `frontend/src/lib/widgets/registry.ts`, `types.ts`, `widget-factory.ts`
- Test: `frontend/tests/lib/widgets/registry.test.ts`

**Interfaces:**
- Consumes: Data components (A3), AI Insight (D4 - later)
- Produces: Extensible widget system

- [ ] **Step 1: Write tests for registration, validation, factory creation**

- [ ] **Step 2: Define `WidgetDefinition` type (per spec Section 6.2)**

- [ ] **Step 3: Implement registry with built-in widgets:**
  - `kpi`, `chart`, `table`, `list`, `ai-insight`, `calendar`, `activity-feed`, `quick-actions`, `progress-ring`, `custom`

- [ ] **Step 4: Factory function to create widget component from definition**

- [ ] **Step 5: Run tests, commit**

---

### Task C2: Dashboard Grid (Drag-Drop, Keyboard, Persist)

**Files:**
- Create: `frontend/src/components/dashboard/dashboard-grid.tsx`, `widget-placement.tsx`, `layout-persistence.ts`
- Test: `frontend/tests/components/dashboard/dashboard-grid.test.tsx`

**Interfaces:**
- Consumes: Widget registry (C1), `@dnd-kit/core`
- Produces: Draggable, persistable dashboard

- [ ] **Step 1: Write tests for drag-drop, keyboard Move Up/Down, resize, persist, role-based defaults**

```typescript
// frontend/tests/components/dashboard/dashboard-grid.test.tsx
import { render, screen, fireEvent } from '@testing-library/react';
import { DashboardGrid } from '@/components/dashboard/dashboard-grid';
import userEvent from '@testing-library/user-event';

test('DashboardGrid: drag-drop reorders widgets, persists to localStorage', async () => {
  const user = userEvent.setup();
  render(<DashboardGrid widgets={defaultWidgets} layout={defaultLayout} onLayoutChange={vi.fn()} />);
  const widget1 = screen.getByTestId('widget-kpi-headcount');
  const widget2 = screen.getByTestId('widget-chart-attendance');
  await user.drag(widget1).to(widget2);
  // Verify layout changed, onLayoutChange called
});

test('DashboardGrid: keyboard Move Up/Down buttons work', async () => {
  render(<DashboardGrid widgets={defaultWidgets} layout={defaultLayout} />);
  const moveDown = screen.getByRole('button', { name: /move down/i });
  await userEvent.click(moveDown);
  // Verify order changed
});

test('DashboardGrid: touch long-press activates drag (500ms)', async () => {
  // Test with pointer: coarse media query
});
```

- [ ] **Step 2: Run tests to verify they fail**

- [ ] **Step 3: Implement using `@dnd-kit/core`, `@dnd-kit/sortable`, `@dnd-kit/utilities`**
  - CSS Grid layout with `grid-template-columns: repeat(12, 1fr)`
  - Widgets span 1-12 columns, min 2, max 12
  - Row height 80px, widget min 3 rows
  - Drag handle + keyboard Move Up/Down/Left/Right buttons (always visible)
  - Touch: 500ms long-press to activate, visual feedback
  - Persist to `localStorage` (personal) + `/api/dashboard/layout` (synced)
  - Role-based default layouts (loaded on first visit)

- [ ] **Step 4: Run tests, add Storybook, commit**

---

### Task C3: Widget Library (10+ Built-in Widgets)

**Files:**
- Create: `frontend/src/components/dashboard/widgets/*.tsx` (one per widget)
- Test: `frontend/tests/components/dashboard/widgets.test.tsx`

**Interfaces:**
- Consumes: Data components (A3), Widget registry (C1)
- Produces: Ready-to-use widgets

- [ ] **Step 1: Write tests for each widget's data loading, config, export, AI insight**

- [ ] **Step 2: Implement widgets:**
  1. **KPIWidget** — Single metric + trend sparkline + drill-down
  2. **ChartWidget** — Line/Bar/Area/Pie, time range selector, export
  3. **TableWidget** — DataGrid with saved filters/sorts, pagination
  4. **ListWidget** — Virtualized list, actions, infinite scroll
  5. **CalendarWidget** — Month view, event dots, click → detail
  6. **ActivityFeedWidget** — Real-time stream, filter by type
  7. **QuickActionsWidget** — Role-based action buttons
  8. **ProgressRingWidget** — Circular progress, target, trend
  9. **AIInsightWidget** — Contextual insights (connects to D4)
  10. **CustomWidget** — Iframe/React component sandbox (tenant admin only)

- [ ] **Step 3: Each widget: config panel (sidebar), export button, refresh interval, AI insight toggle**

- [ ] **Step 4: Run tests, add Storybook, commit**

---

### Task C4: Role-Based Default Layouts

**Files:**
- Create: `frontend/src/lib/dashboard/role-layouts.ts`
- Test: `frontend/tests/lib/dashboard/role-layouts.test.ts`

**Interfaces:**
- Consumes: Widget library (C3), Role types
- Produces: 4 default layouts

- [ ] **Step 1: Write tests for each role's default widget set and arrangement**

- [ ] **Step 2: Define layouts per spec Section 7.1**

```typescript
// frontend/src/lib/dashboard/role-layouts.ts
export const roleLayouts: Record<UserRole, PlacedWidget[]> = {
  executive: [
    { widgetId: 'kpi-headcount', x: 0, y: 0, w: 3, h: 4 },
    { widgetId: 'kpi-attrition', x: 3, y: 0, w: 3, h: 4 },
    { widgetId: 'kpi-cost-per-emp', x: 6, y: 0, w: 3, h: 4 },
    { widgetId: 'kpi-enps', x: 9, y: 0, w: 3, h: 4 },
    { widgetId: 'chart-headcount-trend', x: 0, y: 4, w: 6, h: 8 },
    { widgetId: 'chart-attrition-funnel', x: 6, y: 4, w: 6, h: 8 },
    { widgetId: 'ai-insight-executive', x: 0, y: 12, w: 12, h: 6 },
  ],
  manager: [ /* ... */ ],
  employee: [ /* ... */ ],
  'tenant-admin': [ /* ... */ ],
};
```

- [ ] **Step 3: Run tests, commit**

---

### Task C5: Drill-Down Modal System

**Files:**
- Create: `frontend/src/components/dashboard/drill-down-modal.tsx`, `drill-down-context.ts`
- Test: `frontend/tests/components/dashboard/drill-down-modal.test.tsx`

**Interfaces:**
- Consumes: Dashboard grid (C2), Router
- Produces: Context-preserving drill-down navigation

- [ ] **Step 1: Write tests for context preservation, URL state, back navigation**

- [ ] **Step 2: Implement modal with:**
  - Full-screen on mobile, centered on desktop
  - Breadcrumb showing drill path
  - Preserved filters/time-range from parent
  - "View Full Report" → navigates to Reports page with same context
  - URL state via `useUrlState` (existing utility)

- [ ] **Step 3: Run tests, commit**

---

## Team D: AI Insight Engine (2-3 weeks)

### Task D1: Context Builder (Server Action)

**Files:**
- Create: `frontend/src/actions/ai-context.ts`
- Test: `frontend/tests/actions/ai-context.test.ts`

**Interfaces:**
- Consumes: Current view data, User session, Tenant config
- Produces: Structured context for AI prompt

- [ ] **Step 1: Write tests for context assembly, data sanitization, token limits**

- [ ] **Step 2: Implement `buildInsightContext(view, user, tenant)`**
  - Extracts: Current widget data, time range, filters, user role, recent anomalies, benchmarks
  - Sanitizes: No PII, no secrets, truncated to 8k tokens
  - Returns: `{ prompt: string; metadata: ContextMetadata }`

- [ ] **Step 3: Run tests, commit**

---

### Task D2: Prompt Templates per Insight Type

**Files:**
- Create: `frontend/src/lib/ai/prompt-templates.ts`
- Test: `frontend/tests/lib/ai/prompt-templates.test.ts`

**Interfaces:**
- Consumes: Context (D1)
- Produces: Typed prompt strings

- [ ] **Step 1: Write tests for each template's structure, variable injection**

- [ ] **Step 2: Define templates per spec Section 6.3**

```typescript
// frontend/src/lib/ai/prompt-templates.ts
export const INSIGHT_PROMPTS = {
  anomaly: `Analyze {metric} for {scope} vs {benchmark}. 
    Identify anomalies >2σ. Return JSON: {anomalies: [{metric, value, expected, severity, description}], summary: string}`,
  forecast: `Forecast {metric} for next {period} based on {history}. 
    Return JSON: {predicted: number, confidence: 0-1, factors: string[], recommendation: string}`,
  benchmark: `Compare {metric} for {tenant} vs industry {industry}. 
    Return JSON: {tenantValue, benchmarkValue, percentile, gap, recommendation}`,
  action: `Given {context}, suggest 3 prioritized actions for {role}. 
    Return JSON: {actions: [{title, description, impact, effort, url}]}`,
};
```

- [ ] **Step 3: Run tests, commit**

---

### Task D3: Neon AI Gateway Integration

**Files:**
- Create: `frontend/src/lib/ai/neon-gateway.ts`
- Test: `frontend/tests/lib/ai/neon-gateway.test.ts`

**Interfaces:**
- Consumes: Neon AI Gateway API key (env), Prompt templates (D2)
- Produces: Streaming AI responses with cost tracking

- [ ] **Step 1: Write tests for streaming, fallback, rate limiting, cost tracking**

- [ ] **Step 2: Implement client with:**
  - `streamInsight(prompt, onToken, onComplete)` — SSE from Neon
  - Model routing (Claude for analysis, GPT for generation)
  - Per-tenant quotas (Redis counter)
  - Cost logging (tokens × model price)
  - Fallback: Cached insights, generic templates

- [ ] **Step 3: Run tests, commit**

---

### Task D4: AIInsightPanel Component

**Files:**
- Create: `frontend/src/components/ai/ai-insight-panel.tsx`, `ai-insight-card.tsx`
- Test: `frontend/tests/components/ai/ai-insight-panel.test.tsx`

**Interfaces:**
- Consumes: Neon gateway (D3), Widget framework (C1)
- Produces: Inline insight UI

- [ ] **Step 1: Write tests for streaming render, dismiss, feedback, error states**

- [ ] **Step 2: Implement panel that:**
  - Mounts below widget (or in widget if `aiInsight.enabled`)
  - Streams tokens with typewriter effect
  - Shows confidence badge (High/Medium/Low)
  - Dismissible (per session + "Don't show again")
  - Feedback: 👍/👎 → logs to `/api/ai/feedback`
  - Loading skeleton while streaming
  - Error: "Insight unavailable" with retry

- [ ] **Step 3: Run tests, add Storybook, commit**

---

### Task D5: Insight Caching + Rate Limiting

**Files:**
- Create: `frontend/src/lib/ai/insight-cache.ts`
- Test: `frontend/tests/lib/ai/insight-cache.test.ts`

**Interfaces:**
- Consumes: Neon gateway (D3), Redis
- Produces: Cached insights, quota enforcement

- [ ] **Step 1: Write tests for cache hit/miss, TTL, quota, invalidation**

- [ ] **Step 2: Implement Redis-backed cache with:**
  - Key: `insight:{tenantId}:{widgetId}:{contextHash}`
  - TTL: 15 min (anomaly), 1 hour (forecast), 4 hours (benchmark)
  - Quota: 100 insights/tenant/hour (configurable)
  - Invalidation: On data refresh, manual refresh button

- [ ] **Step 3: Run tests, commit**

---

## Team E: Export & Scheduled Reports (2 weeks)

### Task E1: PDF Generator (@react-pdf/renderer)

**Files:**
- Create: `frontend/src/lib/export/pdf-generator.ts`, `templates/*.tsx`
- Test: `frontend/tests/lib/export/pdf-generator.test.ts`

**Interfaces:**
- Consumes: Data, Template type
- Produces: PDF blob/stream

- [ ] **Step 1: Write tests for each template, pagination, fonts, RTL**

- [ ] **Step 2: Implement templates per spec Section 6.4:**
  - `KPISummary` — Cover page, KPI grid, trend charts, insights
  - `DetailedTable` — Full data table, frozen headers, page numbers
  - `ChartDashboard` — Each chart on page, high-res render
  - `Custom` — Tenant-defined (admin UI later)

- [ ] **Step 3: Server-side generation in Route Handler (`/api/export/pdf`)**

- [ ] **Step 4: Run tests, commit**

---

### Task E2: Excel Generator (exceljs)

**Files:**
- Create: `frontend/src/lib/export/excel-generator.ts`
- Test: `frontend/tests/lib/export/excel-generator.test.ts`

**Interfaces:**
- Consumes: Data, Template type
- Produces: Excel workbook (streamed)

- [ ] **Step 1: Write tests for formatting, formulas, frozen panes, large datasets (50k+ rows)**

- [ ] **Step 2: Implement with streaming write (avoid OOM):**
  - Styles: Header row, alternating rows, number formats, conditional formatting
  - Formulas: Totals, averages, percentages
  - Frozen: Header row + first column
  - Multiple sheets: Summary, Raw Data, Charts (as images)
  - Chunked download for >10k rows

- [ ] **Step 3: Run tests, commit**

---

### Task E3: Export Button Component

**Files:**
- Create: `frontend/src/components/export/export-button.tsx`, `export-dropdown.tsx`, `schedule-modal.tsx`
- Test: `frontend/tests/components/export/export-button.test.tsx`

**Interfaces:**
- Consumes: PDF/Excel generators (E1, E2), Scheduler API (E4)
- Produces: Universal export UI

- [ ] **Step 1: Write tests for dropdown, format selection, schedule flow**

- [ ] **Step 2: Implement dropdown with:**
  - Quick: PDF, Excel, CSV (immediate download)
  - Schedule: Opens modal → cron, recipients, format, timezone
  - Recent: Last 5 exports (re-download)
  - Disabled state during generation

- [ ] **Step 3: Place on every DataGrid, ChartCard, KPICard, DashboardGrid**

- [ ] **Step 4: Run tests, commit**

---

### Task E4: Scheduled Report Engine (BullMQ + Email)

**Files:**
- Create: `frontend/src/lib/export/scheduler.ts`, `frontend/src/app/api/export/schedule/route.ts`
- Create: `frontend/src/workers/report-worker.ts` (separate process)
- Test: `frontend/tests/lib/export/scheduler.test.ts`

**Interfaces:**
- Consumes: Export generators (E1, E2), Email provider (Resend/SendGrid), BullMQ Redis
- Produces: Automated report delivery

- [ ] **Step 1: Write tests for cron parsing, timezone, retry, bounce handling**

- [ ] **Step 2: Implement API to create/update/delete schedules**

- [ ] **Step 3: Implement BullMQ worker:**
  - Job: `generate-report` → calls generators → emails via Resend
  - Retry: 3x with exponential backoff (5m, 15m, 1h)
  - On permanent failure: Alert tenant admin (in-app + email), log in audit
  - Timezone: Per-recipient or tenant default

- [ ] **Step 4: Admin UI for schedule management (Settings → Reports → Scheduled)**

- [ ] **Step 5: Run tests, commit**

---

### Task E5: Report History + Management UI

**Files:**
- Create: `frontend/src/modules/reports/ui/scheduled-reports.tsx`, `report-history.tsx`
- Test: `frontend/tests/modules/reports/scheduled-reports.test.tsx`

**Interfaces:**
- Consumes: Scheduler API (E4)
- Produces: Tenant admin interface

- [ ] **Step 1: Write tests for list, filter, retry, delete, download**

- [ ] **Step 2: Build UI with:**
  - Table: Name, Frequency, Recipients, Format, Last Run, Next Run, Status
  - Actions: Run Now, Edit, Pause, Delete, View History
  - History modal: Status, Download, Error details

- [ ] **Step 3: Run tests, commit**

---

## Team F: Module Transformations (Parallel — 8-10 weeks)

*Each module follows the same pattern. Tasks listed for Leave; replicate for Attendance, Recruitment, Settings, Auth, Reports.*

### Task F1: Leave Module — Calendar View

**Files:**
- Create: `frontend/src/modules/leave/ui/leave-calendar.tsx`, `leave-event.tsx`, `leave-create-dialog.tsx`
- Modify: `frontend/src/modules/leave/ui/LeavePage.tsx`
- Test: `frontend/tests/modules/leave/leave-calendar.test.tsx`

**Interfaces:**
- Consumes: Data components (A3), Form components (A4), Widget framework (C1)
- Produces: Enterprise leave calendar

- [ ] **Step 1: Write tests for month/week/day views, drag-create, conflict detection, mobile swipe**

- [ ] **Step 2: Implement calendar with:**
  - Views: Month (default), Week, Day — responsive
  - Drag-create leave (mouse + touch long-press)
  - Conflict detection: Overlapping leaves, blackout dates, balance check
  - Color-coded by leave type (uses status tokens)
  - Click event → detail bottom sheet (mobile) / popover (desktop)
  - Keyboard: Arrow nav, Enter to create, Escape to cancel
  - Virtualized rendering for performance

- [ ] **Step 3: Mobile: Swipe actions on events (edit, delete, view)**

- [ ] **Step 4: Run tests, add Storybook, commit**

---

### Task F2: Leave Module — Approval Queue (Kanban)

**Files:**
- Create: `frontend/src/modules/leave/ui/approval-kanban.tsx`, `approval-card.tsx`, `bulk-actions.tsx`
- Test: `frontend/tests/modules/leave/approval-kanban.test.tsx`

**Interfaces:**
- Consumes: Data components (A3), Real-time (B2), Notification (B3)
- Produces: Kanban approval board

- [ ] **Step 1: Write tests for drag-drop between columns, SLA timer, bulk approve/reject, real-time updates**

- [ ] **Step 2: Implement Kanban with:**
  - Columns: Pending → Under Review → Approved → Rejected (configurable)
  - Cards: Employee, leave type, dates, balance, conflict warnings
  - SLA badge: "Decide by {date}" with color (green/yellow/red)
  - Drag-drop with `@dnd-kit` + keyboard Move Up/Down
  - Bulk actions: Select multiple → Approve/Reject/Delegate
  - Real-time: New requests appear, status changes animate
  - Comments: Inline thread per request

- [ ] **Step 3: Run tests, commit**

---

### Task F3: Leave Module — Balances & Projections

**Files:**
- Create: `frontend/src/modules/leave/ui/balance-dashboard.tsx`, `accrual-chart.tsx`, `projection-card.tsx`
- Test: `frontend/tests/modules/leave/balance-dashboard.test.tsx`

**Interfaces:**
- Consumes: Data components (A3), Chart components (A3)
- Produces: Balance visualization

- [ ] **Step 1: Write tests for accrual visualization, carry-over, projection accuracy**

- [ ] **Step 2: Implement:**
  - Current balance + accrual rate + used + pending
  - Accrual chart: Monthly bars, line for projected
  - Carry-over: Expiring soon warning (amber badge)
  - Projection: "At current rate, you'll have X days by {date}"
  - Team view (managers): Aggregate balances, low-balance alerts

- [ ] **Step 3: Run tests, commit**

---

### Task F4: Leave Module — Blackouts & Mobile

**Files:**
- Create: `frontend/src/modules/leave/ui/blackout-calendar.tsx`, `mobile-leave-actions.tsx`
- Test: `frontend/tests/modules/leave/blackout-calendar.test.tsx`

**Interfaces:**
- Consumes: Calendar (F1), Form components (A4)
- Produces: Blackout management, mobile-optimized actions

- [ ] **Step 1: Write tests for recurring rules, team overrides, mobile bottom sheets**

- [ ] **Step 2: Implement:**
  - Blackout calendar: Visual, recurring (weekly/monthly/custom), team/dept scope
  - Override: Manager can approve exception with justification
  - Mobile: Bottom sheet for create/edit, swipe actions on list, pull-to-refresh

- [ ] **Step 3: Run tests, commit**

---

### Task F5-F20: Repeat for Attendance, Recruitment, Settings, Auth, Reports

*Each module gets equivalent tasks:*
- **Attendance:** Today View (real-time), Timesheet, Patterns (heatmap), Exceptions, Mobile GPS
- **Recruitment:** Pipeline (Kanban), Candidate Profile, Requisitions, Interviews, Reports
- **Settings:** Org Hierarchy, Roles/Permissions Matrix, Branding (G1), Integrations, Audit
- **Auth/Onboarding:** Login (MFA/Passkey/SSO), Onboarding Checklist, Invitations
- **Reports:** Executive/Manager/Employee/Tenant-Admin dashboards (widget-based)

---

## Team G: Multi-Tenant Theming & Polish (2-3 weeks)

### Task G1: Branding Admin UI (Complete)

**Files:**
- Modify: `frontend/src/modules/settings/ui/sections/BrandingSection.tsx`
- Test: `frontend/tests/modules/settings/branding-section.test.tsx`

**Interfaces:**
- Consumes: Theme engine (A7), File upload (A4)
- Produces: Complete branding admin

- [ ] **Step 1: Write tests for live preview, contrast validation, domain verification, font loading**

- [ ] **Step 2: Enhance BrandingSection with:**
  - Color picker (primary, accent) → live preview iframe
  - Logo upload (drag-drop, crop, light/dark/favicon)
  - Font selector (Google Fonts, subset preview, load test)
  - Custom CSS variable editor (CodeMirror, validated)
  - Custom domain: Input → CNAME check → SSL provision (Let's Encrypt)
  - Email template editor (MJML preview, test send)
  - "Publish" → API call → invalidates tenant cache
  - Contrast validation: Auto-derive AA variants, warn if fail, "Fix automatically" button

- [ ] **Step 3: Run tests, commit**

---

### Task G2: Custom Domain Verification + SSL

**Files:**
- Create: `frontend/src/app/api/tenant/domain/verify/route.ts`, `ssl-provision.ts`
- Test: `frontend/tests/api/tenant/domain-verification.test.ts`

**Interfaces:**
- Consumes: DNS library, ACME client
- Produces: Verified domain with SSL

- [ ] **Step 1: Write tests for CNAME check, challenge, certificate issuance**

- [ ] **Step 2: Implement verification flow:**
  - User enters domain → API checks CNAME → `_workzenhr.{domain}` → `{tenantId}.workzenhr.com`
  - On success: Trigger ACME challenge → Issue cert → Store → Configure edge
  - Status: Pending → Verified → SSL Ready → Error

- [ ] **Step 3: Run tests, commit**

---

### Task G3: Email Template Editor

**Files:**
- Create: `frontend/src/modules/settings/ui/sections/EmailTemplatesSection.tsx`, `mjml-preview.tsx`
- Test: `frontend/tests/modules/settings/email-templates.test.tsx`

**Interfaces:**
- Consumes: Theme engine (A7), MJML
- Produces: Branded transactional emails

- [ ] **Step 1: Write tests for MJML compile, variable interpolation, preview, test send**

- [ ] **Step 2: Implement editor with:**
  - Template list: Welcome, Invitation, Leave Approved, Payslip, Report Scheduled, etc.
  - MJML editor (split view: code + live preview)
  - Variables: `{{user.name}}`, `{{tenant.name}}`, `{{action.url}}`, etc.
  - Theme-aware: Primary color, logo, font auto-injected
  - Test send: Enter email → preview in inbox

- [ ] **Step 3: Run tests, commit**

---

### Task G4: Performance Audit

**Files:**
- Create: `frontend/performance/budget.json`, `lighthouse-ci.yml`
- Test: CI pipeline

**Interfaces:**
- Consumes: Built application
- Produces: Performance budgets, CI gates

- [ ] **Step 1: Define budgets per route:**
  - Dashboard: <200KB JS gz, <2s LCP, <100ms TTI
  - Reports: <250KB JS gz, <2.5s LCP
  - Settings: <150KB JS gz
  - All: CLS <0.1, FID <100ms

- [ ] **Step 2: Add Lighthouse CI to GitHub Actions**

- [ ] **Step 3: Bundle analysis (webpack-bundle-analyzer / next-bundle-analyzer)**

- [ ] **Step 4: Optimize: Code splitting, dynamic imports, image optimization, font subsetting**

- [ ] **Step 5: Commit**

---

### Task G5: E2E Test Suite (Playwright)

**Files:**
- Create: `frontend/tests/e2e/*.spec.ts` (one per critical path)
- Test: Playwright

**Interfaces:**
- Consumes: Deployed preview environment
- Produces: Automated regression suite

- [ ] **Step 1: Write tests for critical paths per role:**
  - Executive: Login → Dashboard → Drill-down → Export PDF → Schedule report
  - Manager: Login → My Team → Approve leave → View calendar → Export Excel
  - Employee: Login → Apply leave → View balance → Download payslip
  - Tenant Admin: Login → Branding → Configure domain → Verify SSL → Test email
  - All: Dark mode toggle → Mobile viewport → Keyboard nav → Screen reader (axe)

- [ ] **Step 2: Configure Playwright with:**
  - Chromium, Firefox, WebKit
  - Mobile: iPhone 14, Pixel 7
  - Auth: Reuse session via storageState
  - Visual: Screenshot comparison (threshold 0.2%)

- [ ] **Step 3: Run in CI on every PR**

- [ ] **Step 4: Commit**

---

### Task G6: Visual Regression (Storybook + Chromatic)

**Files:**
- Configure: `.storybook/main.ts`, `chromatic.config.json`
- Test: Chromatic

**Interfaces:**
- Consumes: Storybook stories (all components)
- Produces: Visual diff detection

- [ ] **Step 1: Ensure all components have stories with variants**

- [ ] **Step 2: Configure Chromatic:**
  - Auto-run on PR
  - Baseline: `main` branch
  - Review: Required for UI changes

- [ ] **Step 3: Commit**

---

### Task G7: Documentation

**Files:**
- Create: `frontend/docs/DESIGN_SYSTEM.md`, `COMPONENT_API.md`, `THEMING_GUIDE.md`, `AI_INSIGHTS_GUIDE.md`, `EXPORT_GUIDE.md`, `CONTRIBUTING.md`
- Update: `frontend/README.md`

**Interfaces:**
- Consumes: All implemented features
- Produces: Developer documentation

- [ ] **Step 1: Write each guide with:**
  - Design System: Tokens, components, usage, do/don't
  - Component API: Props, slots, examples, accessibility notes
  - Theming: BrandTheme, TenantThemeProvider, customization, domain
  - AI Insights: Context builder, prompts, gateway, feedback loop
  - Export: Templates, scheduling, customization
  - Contributing: Code style, commit convention, PR template, review checklist

- [ ] **Step 2: Commit**

---

## Execution Order & Dependencies

```
A1 (Tokens) → A2-A7 (Components) → B1-B5 (Real-time) → C1-C5 (Widgets)
                                    ↓
                              D1-D5 (AI) ← C3 (AIInsightWidget)
                                    ↓
                              E1-E5 (Export) ← C3 (ExportButton)
                                    ↓
         F1-F20 (Modules) ← A1-A7, B1-B5, C1-C5, D4, E3
                                    ↓
                              G1-G7 (Polish) ← All above
```

**Parallelizable Groups:**
- A2-A7 can run in parallel after A1
- B1-B5 sequential (B1→B2→B3/B4→B5)
- C1→C2→C3→C4/C5
- D1→D2→D3→D4→D5
- E1/E2 parallel → E3 → E4/E5 parallel
- F1-F20 fully parallel (each module independent)
- G1-G7 after F complete

---

## Self-Review Checklist

- [x] Spec coverage: Every spec section (1-15) mapped to tasks
- [x] Step granularity: Each step is one action with checkable result
- [x] Type consistency: Interfaces flow correctly between tasks
- [x] Review Focus: 10 failure modes identified with owning tasks
- [x] Proportion: Plan ~40 tasks, spec ~15 sections — appropriate detail level

---

**Plan saved to:** `docs/superpowers/plans/2026-12-11-enterprise-ui-transformation.md`

**Recommended execution:** **Subagent-driven** — 7 teams (A-G) with 40+ tasks, complex interface dependencies, high cost of shipped mistakes (multi-tenant, real-time, AI). Independent reviewer per task catches interface mismatches early.

**Please review the plan. Does it capture what you want, and shall we proceed with subagent-driven execution?**