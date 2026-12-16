# WorkZenHR Enterprise UI Transformation — Design Document

**Date:** 2026-12-11  
**Status:** Approved for Planning  
**Scope:** Complete frontend transformation — every UI component, every module

---

## 1. Intent & Why

Transform WorkZenHR from a functional HR SaaS into an **enterprise-grade, multi-tenant, AI-enhanced platform** that serves four distinct user personas with role-specific experiences:

| Persona | Primary Needs | Dashboard Focus |
|---------|---------------|-----------------|
| **HR Admins / Executives** | Org-wide analytics, compliance, strategic oversight | Executive KPIs, attrition trends, headcount planning, compliance dashboards |
| **People Managers** | Team attendance, leave approvals, 1:1 insights | My Team view, pending approvals, availability calendar, engagement signals |
| **Employees (Self-Service)** | My leave, my attendance, my profile, payslips | Personal dashboard, quick actions, notifications, documents |
| **Multi-Tenant SaaS Customers** | White-labeled instance, custom branding, domain | Tenant-branded shell, configurable modules, isolated data |

**Success Criteria:**
- Every screen loads in <2s (p95), interactive in <100ms
- WCAG 2.2 AA across 100% of surfaces
- Mobile-first: 375px → 1440px+ seamless
- Real-time updates via SSE/WebSocket where data freshness matters
- AI insights surfaced contextually (not as a separate chatbot)
- Per-tenant theming without code deployments
- Export (PDF/Excel) + scheduled reports on every data view

---

## 2. Goals, Non-Goals, Anti-Goals

### Goals
- **Unified Design System:** Single source of truth for tokens, components, patterns
- **Role-Based Shell:** One codebase, four runtime experiences via permission-driven layout
- **Widget Framework:** Drag-drop, persistable, shareable dashboard widgets
- **Real-Time Layer:** SSE for live KPIs, notifications, presence
- **AI Insight Engine:** Contextual anomalies, forecasts, natural-language queries
- **Export Service:** PDF (print-optimized), Excel (data-rich), scheduled email delivery
- **Multi-Tenant Theming:** CSS variable injection, logo, colors, favicon, email templates
- **Accessibility First:** Keyboard, screen reader, reduced motion, 4.5:1 contrast
- **Mobile-First Responsive:** Touch targets 44px, card layouts on <768px, tables → cards

### Non-Goals
- Rebuilding the backend API (assume existing endpoints + new `/insights`, `/export`, `/realtime`)
- Custom chart library (use Recharts + shadcn primitives)
- Native mobile apps (PWA covers offline/installable)
- BI tool replacement (this is operational analytics, not ad-hoc exploration)

### Anti-Goals
- ❌ Marketing-style hero sections on dashboards
- ❌ Generic "AI Assistant" chatbot disconnected from context
- ❌ Separate codebases per tenant
- ❌ Desktop-first with mobile as afterthought
- ❌ Icon-only buttons without accessible labels
- ❌ Custom CSS per module (tokens only)

---

## 3. Constraints

| Constraint | Detail |
|------------|--------|
| **Framework** | Next.js 15+ App Router, React 19, TypeScript strict |
| **UI Library** | shadcn/ui (new-york style), Radix primitives, Tailwind CSS v4 |
| **State** | TanStack Query v5 (server), Zustand (client UI), React Context (auth/theme) |
| **Real-Time** | SSE via Next.js Route Handlers (simpler than WebSocket for HR data) |
| **Charts** | Recharts (tree-shakable, accessible, SSR-friendly) |
| **Forms** | React Hook Form + Zod (existing pattern) |
| **Auth** | Existing session store + permission catalog |
| **Theming** | CSS custom properties (OKLCH) + runtime injection via `BrandTheme` |
| **i18n** | English + Hindi (en-IN locale) — RTL not required |
| **Testing** | Vitest (unit), Playwright (E2E), Storybook (visual regression) |

---

## 4. Approaches Considered

| Approach | Trade-offs | Decision |
|----------|------------|----------|
| **Vertical Slice (one module full enterprise)** | Deep learning, reusable patterns, but delays value for other modules | ❌ Rejected — user wants "everywhere" |
| **Horizontal Infrastructure First** | Shared services benefit all modules immediately, but requires upfront design | ✅ **Chosen for core infrastructure** |
| **Strangler Fig (incremental)** | Low risk, but creates dual maintenance burden | ❌ Rejected — full transformation preferred |
| **Parallel AI Agent Teams** | Maximum throughput, but needs clear contracts | ✅ **Chosen for execution** |

**Chosen Hybrid:** Horizontal infrastructure (Phases 1-2) → Parallel module execution (Phase 3) → Polish (Phase 4)

---

## 5. Visual Direction — Minimalism & Swiss Style

### Design Thesis
> **Calm, grid-based, high-integrity interface where data speaks. Zero decoration. Every pixel earns its keep.**

### Motif Inventory (Allowed)
- **Colors:** Primary blue scale, neutral greys, semantic status (success/warning/danger/info), one accent amber for CTAs
- **Typography:** Inter (headings + body), JetBrains Mono (data/numbers)
- **Spacing:** 4px base unit, 8/16/24/32/48/64 scale
- **Radius:** 0px (inputs), 4px (cards), 8px (modals), 9999px (pills)
- **Shadows:** 2 elevations only — card (subtle), modal (pronounced)
- **Motion:** 150ms ease-out for state changes, 300ms for layout shifts, respects `prefers-reduced-motion`
- **Icons:** Lucide only, 16/20/24px, stroke-width 2

### Will Not List
- Gradients, glassmorphism, neumorphism, decorative illustrations
- Multiple font families
- Ad-hoc spacing values
- Custom shadows per component
- Animation for decoration

### Token System (CSS Custom Properties — OKLCH)
```css
/* Light (root) */
--color-primary: oklch(0.45 0.15 255);      /* Professional blue */
--color-primary-foreground: oklch(1 0 0);
--color-accent: oklch(0.72 0.18 75);        /* Amber for primary CTAs */
--color-accent-foreground: oklch(0.15 0 0);
--color-background: oklch(0.99 0 0);
--color-canvas: oklch(0.97 0.002 255);
--color-foreground: oklch(0.18 0.01 255);
--color-card: oklch(1 0 0);
--color-border: oklch(0.9 0.005 255);
--color-muted: oklch(0.95 0.003 255);
--color-muted-foreground: oklch(0.45 0.01 255);

/* Semantic status (replaces raw palette classes) */
--color-success: oklch(0.55 0.13 155);
--color-success-subtle: oklch(0.95 0.03 155);
--color-warning: oklch(0.68 0.15 75);
--color-warning-subtle: oklch(0.96 0.04 75);
--color-danger: oklch(0.58 0.24 27);
--color-danger-subtle: oklch(0.95 0.03 27);
--color-info: oklch(0.56 0.12 240);
--color-info-subtle: oklch(0.95 0.03 240);

/* Surfaces */
--surface-raised: oklch(1 0 0);
--surface-sunken: oklch(0.97 0.002 255);
--shadow-card: 0 1px 2px 0 oklch(0 0 0 / 0.04);
--shadow-modal: 0 24px 48px -12px oklch(0 0 0 / 0.18);

/* Dark mode overrides */
.dark {
  --color-background: oklch(0.14 0.008 255);
  --color-canvas: oklch(0.16 0.008 255);
  --color-foreground: oklch(0.98 0.002 255);
  --color-card: oklch(0.18 0.009 255);
  --color-border: oklch(1 0 0 / 0.08);
  --color-muted: oklch(0.22 0.01 255);
  --color-muted-foreground: oklch(0.65 0.01 255);
  --surface-raised: oklch(0.18 0.009 255);
  --surface-sunken: oklch(0.14 0.008 255);
  --shadow-card: 0 1px 2px 0 oklch(0 0 0 / 0.4);
  --shadow-modal: 0 28px 56px -12px oklch(0 0 0 / 0.65);
  /* Status lifted for dark */
  --color-success: oklch(0.72 0.15 160);
  --color-warning: oklch(0.82 0.14 82);
  --color-danger: oklch(0.7 0.19 22);
  --color-info: oklch(0.72 0.12 242);
}

/* Tenant branding injection (runtime) */
:root {
  --brand-primary: var(--color-primary);      /* Overridden by BrandTheme */
  --brand-primary-dark: var(--color-primary);
}
```

### Type Scale
| Token | Size | Line Height | Weight | Use |
|-------|------|-------------|--------|-----|
| `--text-display` | 2.5rem | 1.1 | 700 | Auth/marketing only |
| `--text-title` | 1.5rem | 1.3 | 600 | Page titles |
| `--text-heading` | 1.125rem | 1.4 | 600 | Section heads |
| `--text-body` | 1rem | 1.5 | 400 | Body text |
| `--text-sm` | 0.875rem | 1.5 | 400 | Secondary |
| `--text-xs` | 0.75rem | 1.4 | 500 | Labels, badges |
| `--text-2xs` | 0.625rem | 1.3 | 600 | Micro-labels, timestamps |
| `--text-mono` | 1rem | 1.5 | 400 | Numbers, codes (JetBrains Mono) |

---

## 6. Architecture — Shared Infrastructure

### 6.1 Real-Time Layer (SSE)
```
┌─────────────┐     EventSource      ┌──────────────────┐
│  Browser    │ ◄─────────────────── │  Next.js Route   │
│  (Client)   │   /api/realtime/     │  Handlers        │
└─────────────┘   tenant/:id/stream  └────────┬─────────┘
                                              │
                                              ▼
                                    ┌──────────────────┐
                                    │  Redis Pub/Sub   │
                                    │  (or Supabase    │
                                    │   Realtime)      │
                                    └────────┬─────────┘
                                             │
                    ┌────────────────────────┼────────────────────────┐
                    ▼                        ▼                        ▼
            ┌─────────────┐          ┌─────────────┐          ┌─────────────┐
            │  KPI        │          │ Notification│          │ Presence    │
            │  Updates    │          │  Center     │          │  Indicators │
            └─────────────┘          └─────────────┘          └─────────────┘
```

**Channels per tenant:**
- `kpis:{tenantId}` — live headcount, attendance, leave balances
- `notifications:{userId}` — approval requests, mentions, system alerts
- `presence:{entityType}:{entityId}` — who's viewing what (collaborative)

**Client Hook:**
```typescript
// hooks/useRealtime.ts
export function useRealtimeKpis(tenantId: string) {
  return useSSE(`/api/realtime/tenant/${tenantId}/kpis`, {
    onMessage: (event) => queryClient.setQueryData(['kpis'], event.data),
    reconnect: true,
    backoff: 'exponential',
  });
}
```

### 6.2 Widget Framework
```typescript
// types/widget.ts
interface WidgetDefinition {
  id: string;
  type: 'kpi' | 'chart' | 'table' | 'list' | 'ai-insight' | 'custom';
  title: string;
  gridConfig: { w: 1-12; h: 4-20; minW: 2; minH: 3 };
  dataSource: { endpoint: string; params: Record<string, any>; refreshMs?: number };
  config: Record<string, any>;           // Chart type, filters, viz options
  permissions: string[];                  // Required perms to render
  aiInsight?: { enabled: boolean; prompt: string };  // AI insight config
}

interface DashboardLayout {
  userId: string;
  role: 'admin' | 'manager' | 'employee' | 'tenant-admin';
  widgets: PlacedWidget[];                // { widgetId, x, y, w, h }
  version: number;
}
```

**Persistence:** `localStorage` (personal) + `/api/dashboard/layout` (synced per role)

**Drag-Drop:** `@dnd-kit/core` with keyboard fallback (Move Up/Down buttons)

### 6.3 AI Insight Engine
```
User Action (view dashboard, click KPI, open report)
        │
        ▼
┌───────────────────┐
│  Context Builder  │  →  Assembles: current view, user role, time range,
│  (server action)  │      tenant config, recent anomalies, benchmarks
└─────────┬─────────┘
          │
          ▼
┌───────────────────┐
│  Insight Prompt   │  →  "Analyze attendance trend for {dept} vs org avg.
│  Template         │      Highlight anomalies >2σ. Suggest 3 actions."
└─────────┬─────────┘
          │
          ▼
┌───────────────────┐     Streaming     ┌─────────────────┐
│  Neon AI Gateway  │ ───────────────► │  AIInsightPanel │
│  (Claude/GPT)     │   tokens/SSE      │  (client)       │
└───────────────────┘                   └─────────────────┘
```

**Insight Types:**
- **Anomaly:** "Absenteeism in Engineering +23% vs last month (p<0.01)"
- **Forecast:** "Projected leave liability: ₹4.2L next quarter (+15%)"
- **Benchmark:** "Your time-to-hire: 34 days (industry median: 28)"
- **Action:** "3 managers have >5 pending approvals — nudge them?"

**UI Pattern:** Inline insight card below relevant widget, dismissible, feedback (👍/👎)

### 6.4 Export Service
```typescript
// lib/export/service.ts
export async function exportReport(options: {
  type: 'pdf' | 'xlsx' | 'csv';
  data: any[];
  template: 'kpi-summary' | 'detailed-table' | 'chart-dashboard' | 'custom';
  filename: string;
  schedule?: { cron: string; recipients: string[]; format: 'pdf' | 'xlsx' };
}) {
  // PDF: @react-pdf/renderer (server) → stream to client
  // Excel: exceljs with styling, formulas, frozen headers
  // Scheduled: BullMQ job → email via Resend/SendGrid
}
```

**Export Button Pattern:** Every data view (table, chart, KPI grid) gets:
- Quick export: PDF / Excel / CSV (dropdown)
- Schedule: "Email me this every Monday 9am"

### 6.5 Multi-Tenant Theming Engine
```typescript
// lib/theming/tenant-theme.ts
interface TenantTheme {
  id: string;
  name: string;
  logo: { light: string; dark: string; favicon: string };
  colors: {
    primary: string;           // OKLCH or hex
    accent?: string;
    background?: string;
  };
  typography?: {
    headingFont?: string;      // Google Font name
    bodyFont?: string;
  };
  cssVariables?: Record<string, string>;  // Advanced overrides
  emailTemplates?: Record<string, string>; // HTML templates
  domain?: string;             // Custom domain (CNAME verified)
}

// Runtime injection via BrandTheme component (existing pattern, enhanced)
export function TenantThemeProvider({ theme, children }) {
  const cssVars = useMemo(() => computeCSSVariables(theme), [theme]);
  return (
    <style jsx global>{`
      :root { ${Object.entries(cssVars).map(([k,v]) => `${k}: ${v};`).join('')} }
    `}</style>
    >
    {children}
  );
}
```

**Admin UI:** Tenant admins configure in Settings → Branding (color picker, logo upload, font selector, preview)

---

## 7. Module-by-Module Specification

### 7.1 Dashboard & Reports (Phase 2 Priority)

| View | Widgets | Real-Time | AI Insights | Export |
|------|---------|-----------|-------------|--------|
| **Executive** | Headcount trend, Attrition funnel, Cost/employee, eNPS, Compliance score | KPIs, alerts | Anomaly, forecast, benchmark | PDF board pack, Excel raw |
| **Manager** | My team attendance, Pending approvals, Leave calendar, 1:1 notes, Skill gaps | Approvals, presence | Action items, sentiment | PDF team report |
| **Employee** | My leave balance, Upcoming holidays, Payslip access, Announcements, Quick actions | Notifications | — | PDF payslip, leave history |
| **Tenant Admin** | Module usage, License utilization, Audit log, Integration health | Sync status | — | CSV audit export |

**Drill-Down Pattern:** Every KPI tile → click → modal with trend chart + filters → "View Full Report" → Reports page with preserved context

### 7.2 Leave Module
- **Calendar View:** Month/week/day, drag-create leave, conflict detection
- **Approval Queue:** Kanban (Pending → Approved → Rejected), bulk actions, SLA timer
- **Balances:** Accrual visualization, carry-over, projection
- **Blackouts:** Visual calendar, recurring rules, team overrides
- **Mobile:** Swipe actions, bottom sheet for create/edit

### 7.3 Attendance Module
- **Today View:** Real-time present/absent/late, geofence status, biometric sync
- **Timesheet:** Week grid, edit mode, overtime calc, approval flow
- **Patterns:** Heatmap (day × hour), late/early trends, shift adherence
- **Exceptions:** Missed punch, overtime request, comp-off
- **Mobile:** GPS check-in, offline queue, photo verification

### 7.4 Recruitment Module
- **Pipeline:** Kanban board, drag-drop, stage SLA, collaborative notes
- **Candidate Profile:** Timeline, scorecard, documents, interview kit
- **Requisitions:** Approval flow, budget tracking, source analytics
- **Interviews:** Scheduler (Cal.com style), feedback forms, debrief
- **Reports:** Time-to-fill, source ROI, diversity funnel, offer acceptance

### 7.5 Settings & Tenant Workspace
- **Organization:** Hierarchy, departments, locations, cost centers
- **Roles/Permissions:** Visual matrix, custom roles, delegation rules
- **Branding:** Theme builder (live preview), domain, email templates
- **Integrations:** Biometric, payroll, Slack/Teams, SSO (SAML/OIDC)
- **Audit:** Immutable log, filters, export, retention policy

### 7.6 Auth & Onboarding
- **Login:** Magic link, SSO, passkey, MFA (TOTP/SMS)
- **Onboarding:** Progressive checklist, video embed, task assignment
- **Invitation:** Bulk CSV, role pre-assign, expiry, reminder

---

## 8. Role-Based Shell Architecture

```tsx
// app/(dashboard)/layout.tsx
export default function DashboardLayout({ children }) {
  const { user, permissions, tenant } = useSession();
  const roleShell = getRoleShell(user.role);  // 'executive' | 'manager' | 'employee' | 'tenant-admin'

  return (
    <ThemeProvider theme={tenant.theme}>
      <RealtimeProvider tenantId={tenant.id}>
        <NotificationProvider>
          <RoleShell role={roleShell}>
            {children}
          </RoleShell>
        </NotificationProvider>
      </RealtimeProvider>
    </ThemeProvider>
  );
}

// components/shell/RoleShell.tsx
export function RoleShell({ role, children }) {
  const navigation = useNavigation(role);  // Different nav per role
  const quickActions = useQuickActions(role);

  return (
    <div className="flex h-screen overflow-hidden">
      <Sidebar navigation={navigation} collapsible />
      <div className="flex-1 flex flex-col overflow-hidden">
        <Topbar quickActions={quickActions} notifications />
        <main className="flex-1 overflow-auto p-4 md:p-6 lg:p-8">
          {children}
        </main>
      </div>
    </div>
  );
}
```

**Navigation per Role:**
| Role | Primary Nav | Secondary |
|------|-------------|-----------|
| Executive | Dashboard, Reports, People, Finance, Settings | — |
| Manager | My Team, Approvals, Calendar, Reports, Settings | Recruitment (if perm) |
| Employee | My Dashboard, Leave, Attendance, Payslips, Profile | — |
| Tenant Admin | Dashboard, Users, Modules, Branding, Integrations, Audit, Settings | — |

---

## 9. Mobile-First Responsive Strategy

| Breakpoint | Layout Strategy |
|------------|-----------------|
| **< 400px** | Single column, bottom nav (5 max), cards stack, tables → card lists |
| **400-640px** | Single column, collapsible sidebar, bottom sheet modals |
| **640-1024px** | Two-column (sidebar + content), sidebar collapsible to rail |
| **1024-1440px** | Three-column (sidebar + content + aside), persistent sidebar |
| **> 1440px** | Max-width 1440px centered, generous whitespace |

**Component Adaptations:**
- Tables → Card stacks with horizontal scroll fallback
- Charts → Responsive containers, simplified legends on mobile
- KPI Grid → 1col (mobile), 2col (tablet), 4-6col (desktop)
- Forms → Stacked fields, native date pickers, bottom sheet pickers
- Modals → Bottom sheets on <640px, centered on desktop

---

## 10. Accessibility Baseline (WCAG 2.2 AA)

| Requirement | Implementation |
|-------------|----------------|
| **Contrast** | All tokens tested 4.5:1 (text), 3:1 (UI components) |
| **Keyboard** | Every interactive element focusable, visible ring, logical tab order |
| **Screen Reader** | Semantic HTML, ARIA labels, live regions for updates, landmarks |
| **Reduced Motion** | `@media (prefers-reduced-motion)` disables non-essential animation |
| **Touch Targets** | 44×44px minimum on touch devices (CSS `@media (pointer: coarse)`) |
| **Zoom** | Works at 200% browser zoom, no horizontal scroll |
| **Language** | `lang="en"` + `lang="hi"` for Hindi sections |

---

## 11. AI Agent Task Breakdown (Parallel Execution)

### Team A: Design System & Core Components (3-4 weeks)
| Task | Deliverable |
|------|-------------|
| A1: Token system (CSS vars, Tailwind config, dark mode) | `globals.css`, `tailwind.config.ts`, `tokens.css` |
| A2: Base components (Button, Input, Card, Table, Badge, Avatar, Tooltip, Dropdown, Modal, Tabs, Accordion) | Storybook stories, a11y tests |
| A3: Data components (DataGrid, ChartCard, KPICard, Sparkline, StatCard) | Reusable, typed, tested |
| A4: Form components (FieldArray, DatePicker, Select, MultiSelect, FileUpload, RichText) | RHF + Zod integrated |
| A5: Layout components (Sidebar, Topbar, Breadcrumb, PageHeader, Section, Container, Grid) | Responsive, role-aware |
| A6: Feedback components (Toast, Alert, Progress, Skeleton, EmptyState, ErrorBoundary) | Consistent patterns |
| A7: Theme engine (BrandTheme, TenantThemeProvider, color derivation, preview) | Runtime theming working |

### Team B: Real-Time & Notification Infrastructure (2-3 weeks)
| Task | Deliverable |
|------|-------------|
| B1: SSE route handlers (`/api/realtime/*`) | Connected to Redis/Supabase |
| B2: Client hooks (`useRealtimeKpis`, `useNotifications`, `usePresence`) | React Query integrated |
| B3: Notification Center (in-app, toast, email, push) | Preferences, grouping, read/unread |
| B4: Presence indicators (avatar rings, "viewing now") | Collaborative features |
| B5: Connection resilience (reconnect, backoff, offline queue) | Production-ready |

### Team C: Widget Framework & Dashboard (3-4 weeks)
| Task | Deliverable |
|------|-------------|
| C1: Widget registry + type system | Extensible, typed |
| C2: Dashboard grid (drag-drop, keyboard, persist) | `@dnd-kit` + localStorage + API |
| C3: Widget library (KPI, Chart, Table, List, AIInsight, Custom) | 10+ built-in widgets |
| C4: Role-based default layouts | 4 presets, customizable |
| C5: Drill-down modal system | Context-preserving navigation |

### Team D: AI Insight Engine (2-3 weeks)
| Task | Deliverable |
|------|-------------|
| D1: Context builder (server action) | Assembles view + user + tenant context |
| D2: Prompt templates per insight type | Anomaly, forecast, benchmark, action |
| D3: Neon AI Gateway integration | Streaming, fallbacks, cost tracking |
| D4: AIInsightPanel component | Inline, dismissible, feedback |
| D5: Insight caching + rate limiting | Redis, per-tenant quotas |

### Team E: Export & Scheduled Reports (2 weeks)
| Task | Deliverable |
|------|-------------|
| E1: PDF generator (@react-pdf/renderer) | Templates: KPI, Table, Chart, Dashboard |
| E2: Excel generator (exceljs) | Formatted, formulas, frozen panes |
| E3: Export button component (dropdown + schedule) | On every data view |
| E4: Scheduled report engine (BullMQ + email) | Cron, recipients, format, timezone |
| E5: Report history + management UI | Tenant admin view |

### Team F: Module Transformations (Parallel — 8-10 weeks)
| Module | Tasks |
|--------|-------|
| **Leave** | Calendar, Approval Queue, Balances, Blackouts, Mobile |
| **Attendance** | Today View, Timesheet, Patterns, Exceptions, Mobile GPS |
| **Recruitment** | Pipeline, Candidate Profile, Requisitions, Interviews, Reports |
| **Settings** | Org, Roles, Branding, Integrations, Audit |
| **Auth/Onboarding** | Login, MFA, Passkey, Onboarding, Invitations |
| **Reports** | Executive, Manager, Employee, Tenant Admin dashboards |

### Team G: Multi-Tenant Theming & Polish (2-3 weeks)
| Task | Deliverable |
|------|-------------|
| G1: Branding admin UI (color picker, logo, fonts, preview) | Settings → Branding |
| G2: Custom domain verification + SSL | CNAME check, Let's Encrypt |
| G3: Email template editor (MJML + preview) | Transactional + marketing |
| G4: Performance audit (Lighthouse, bundle analysis) | <2s load, <100ms TTI |
| G5: E2E test suite (Playwright) | Critical paths, all roles |
| G6: Visual regression (Chromatic/Storybook) | Component library |
| G7: Documentation (Storybook, README, API docs) | Developer onboarding |

---

## 12. Quality Gates

| Gate | Criteria | Tool |
|------|----------|------|
| **Design Review** | Matches design system, tokens used, no ad-hoc values | Figma → Code comparison |
| **Accessibility** | axe-core 0 violations, keyboard test pass | Playwright + axe |
| **Performance** | Lighthouse >90, bundle <200KB gz (per route) | CI budget |
| **Type Safety** | `tsc --noEmit` clean, no `any` in new code | TypeScript |
| **Test Coverage** | >80% unit, 100% critical paths E2E | Vitest + Playwright |
| **Visual Regression** | 0 pixel diffs vs approved baselines | Chromatic |
| **Security** | No secrets in client, CSP headers, XSS prevention | SAST + manual review |

---

## 13. Rollout Strategy

| Phase | Duration | Scope | Rollout |
|-------|----------|-------|---------|
| **Alpha** | Week 1-4 | Design System + Dashboard (Executive) | Internal team |
| **Beta** | Week 5-10 | All modules, real-time, AI, export | Pilot tenants (3-5) |
| **GA** | Week 11-14 | Multi-tenant theming, polish, docs | All tenants (gradual) |
| **Post-GA** | Ongoing | Feedback iteration, new widgets, AI improvements | Continuous |

---

## 14. Risks & Mitigations

| Risk | Likelihood | Impact | Mitigation |
|------|------------|--------|------------|
| Scope creep from "everything everywhere" | High | High | Strict phase gates, change control board |
| Real-time scaling (SSE connections) | Medium | High | Connection pooling, Redis Cluster, fallback to polling |
| AI cost overruns | Medium | Medium | Per-tenant quotas, caching, prompt optimization |
| Multi-tenant CSS conflicts | Low | High | Scoped CSS variables, Shadow DOM for widgets |
| Mobile gesture conflicts (drag vs scroll) | Medium | Medium | `@dnd-kit` with touch delay, keyboard alternative |
| Tenant branding breaking contrast | Medium | Medium | Auto-derive AA-compliant variants, preview validation |

---

## 15. Approval & Next Steps

**Approved By:** [User]  
**Date:** 2026-12-11  

**Next Action:** Invoke `writing-plans` skill to generate detailed implementation plans for each team (A-G) with task breakdowns, acceptance criteria, and dependencies.

---

*This design document is the single source of truth. All implementation decisions must trace back to sections herein. Deviations require design review approval.*