# Module: tenant-workspace

Java package: `com.workzenhr.tenantworkspace` (layers: `api/`, `application/`, `domain/`, `infrastructure/`)
Source (read-only): `D:\hrms\src\modules\tenant-workspace`

## TL;DR

**This module is client-only. There is no backend surface to port.**
It is the tenant *browser shell* (sidebar, topbar, command palette, profile
menu, brand theming) plus one static navigation catalogue. It has:

- **no `api/` folder** in the TS module,
- **no server service** (no `*.server.ts`, no route handlers),
- **no Prisma model** of its own,
- **no database access at all** — no file in the module imports Prisma/`db`.

The two HTTP routes whose names suggest workspace ownership —
`GET /api/v1/tenant/overview` and `GET /api/v1/auth/workspace` — are thin
stubs in `src/app/api/v1/...` that re-export handlers **owned by other
modules** (`reports` and `auth` respectively). Per the porting rules they are
**skipped here** (creating them here would produce duplicate mappings and
duplicate cross-module reads) and documented in the endpoint table below.

What was ported: the navigation *client contract* only, as DTO records +
one service interface in `application/`. No entities, no repositories, no
controllers, no implementations.

## Source files

All 9 files in `D:\hrms\src\modules\tenant-workspace` (read in full):

| File | Kind | Backend relevance |
|---|---|---|
| `index.ts` | Tier-1 contract surface | Exports **only** `NavGroup`/`NavItem` types from `services/navigation`. Header states: *"The workspace shell is UI; the only contracts it owns are the navigation shapes."* |
| `services/navigation.ts` | Static catalogue | `NAV`: 8 groups / 21 items, each `{label, to, icon (Lucide component), perm?, feature?}`. Pure data + types; imports only `lucide-react`. No fetch, no DB. |
| `services/command-palette-store.client.ts` | Client state | Zustand store `{open, setOpen, toggle}` for palette open-state. Ephemeral UI state; nothing persisted, nothing server-side. |
| `ui/TenantApp.tsx` | `"use client"` shell | Sidebar/topbar shell. Filters `NAV` by session permissions + tenant feature flags + plan modules; `defaultRouteFor()` picks `/app/dashboard` vs `/app/ess`; lazy-loads ~20 page components owned by other modules; route switch (`TenantRoutes`). |
| `ui/CommandPalette.tsx` | `"use client"` | Trigger + Cmd/Ctrl-K listener; lazy-loads the palette body. |
| `ui/CommandPaletteBody.tsx` | `"use client"` | Palette contents: filtered `NAV` (Navigation), `QUICK_ACTIONS` (4 items), and global search via `GET /api/v1/tenant/search` (reports-owned). |
| `ui/RoleGate.tsx` | `"use client"` | Shows restricted state when the session lacks a permission (`hasPerm`). |
| `ui/ProfileMenu.tsx` | `"use client"` | Account dropdown (name/email/role from session props; logout callback from auth session store). |
| `ui/BrandTheme.tsx` | `"use client"` | Applies tenant `brandColor` (from session) to CSS variables. |

Consumers outside the module: `src/components/layout/lazy-pages.ts` lazy-loads
`TenantApp`. A repo-wide search for `tenant-workspace` in `D:\hrms\src` finds
no other importer of backend behaviour (only the shell components above).

## Backend-vs-frontend surface analysis (critical)

**Frontend-only.** Evidence:

1. Every UI file starts with `"use client"`.
2. `services/` holds exactly two files, both client-side: a static catalogue
   (`navigation.ts`) and a Zustand store (`command-palette-store.client.ts`).
   Neither performs I/O.
3. There is no `src/modules/tenant-workspace/api/` directory and no route file
   anywhere re-exporting from this module.
4. All dynamic inputs — current user, permissions, tenant branding
   (`name`, `logoText`, `brandColor`, `planName`, `status`, `trialEndsAt`,
   `maintenance`), tenant `features`, `planModules` — come from the tenant
   **session store owned by the auth module**
   (`@/modules/auth/services/session-store.client`: `useTenantSession`,
   `usePermissions`, `useSessionStore`). The workspace renders that session;
   it does not own it.
5. Data displayed inside the shell belongs to feature modules: the dashboard
   page is `reports/ui/DashboardPage`, ESS is `employees/ui/EssPage`, the
   notification bell is `notifications/ui/NotificationBell`, etc. (see the
   lazy imports at the top of `TenantApp.tsx`).

Consequently the Java port contains **no `@RestController`**. Inventing e.g.
`GET /api/v1/tenant/navigation` would create a route that does not exist in
the source. The navigation catalogue is instead preserved as application-layer
contracts (DTOs + filtering interface) so it *can* be served later, and so the
filtering semantics are pinned down in Java.

### Not ported (deliberately)

- **Command-palette store** (`open`/`setOpen`/`toggle`): per-user, per-tab
  ephemeral UI state. A server-side equivalent would be meaningless; the TS
  code persists nothing. Future Java work must not model it as session state.
- **Shell components** (`TenantApp`, `RoleGate`, `ProfileMenu`,
  `CommandPalette*`, `BrandTheme`): frontend concerns; the frontend copy
  already exists/decoupled from this backend port.
- **Route switching / lazy page loading**: frontend routing, owned by the
  frontend shell.

## Models decision

**No domain entities, no repositories.** Justification:

- `D:\hrms\prisma\schema.prisma` defines no `Workspace`/`TenantWorkspace`
  model (searched `^model (Tenant|Workspace)`).
- The tenant-shaped models that exist are **not** workspace-owned:
  - `Tenant` (schema.prisma:70) — platform/tenant provisioning identity
    (`slug`, `status`, `brandColor`, `timezone`, leave-year policy, …).
    Per the porting brief it belongs to **platformadmin** and must not be
    duplicated here. (Its branding fields `name`/`logoText`/`brandColor`
    are exactly what `auth`'s workspace resolver returns pre-auth — see
    endpoints table.)
  - `TenantStatutoryProfile` (:110), `TenantUser` (:278), `TenantRole` (:301),
    `TenantAuditLog` (:1608) — statutory identity, membership/RBAC, and audit
    respectively; none is referenced by any file in `tenant-workspace`.
- The shell's only "state" is the static `NAV` catalogue and the palette
  open-flag — neither is persisted in the source, so neither becomes a JPA
  entity.

`domain/` and `infrastructure/` therefore intentionally contain only their
pre-existing `package-info.java`.

## Endpoints table (owner per route)

None of these routes is implemented in this module. Rows 1–4 are the routes a
reader would most likely mis-assign to `tenant-workspace`; ownership below is
proven by the thin stubs under `D:\hrms\src\app\api\v1\...`.

| Route | Stub at | Real implementation (source of truth) | Owning module | Ported here? |
|---|---|---|---|---|
| `GET /api/v1/tenant/overview` | `tenant/overview/route.ts` | `src/modules/reports/api/overview/route.ts` (249 lines, full dashboard aggregation) | **reports** | ❌ Skipped — would duplicate the mapping and re-implement cross-module reads. Belongs to the reports Java module. |
| `GET /api/v1/auth/workspace?slug=…` | `auth/workspace/route.ts` | `src/modules/auth/api/auth/workspace/route.ts` → `auth/services/workspace.service.server.ts#resolveWorkspace` | **auth** | ❌ Skipped — public pre-auth resolver (rate-limited 30/min/IP); reads `Tenant{name,logoText,brandColor}` via the platform DB. Belongs to the auth Java module. |
| `GET /api/v1/tenant/search?q=…` | `tenant/search/route.ts` | `@/modules/reports/api/search/route` | **reports** | ❌ Skipped — consumed client-side by `CommandPaletteBody` (query ≥ 2 chars, deferred). |
| `GET /api/v1/tenant/ess` | `tenant/ess/route.ts` | `@/modules/employees/api/ess/route` | **employees** | ❌ Skipped — backs the "My Workspace" page (`/app/ess`) that the shell links to. |
| *(none)* navigation / palette state | — | Static `NAV` catalogue + Zustand store in this module; no HTTP route exists in the source | **tenant-workspace (client-only)** | ✅ Contract only: DTOs + `WorkspaceNavigationService` interface; **no controller** |

All other `/api/v1/tenant/*` routes (employees, payroll, attendance, leave,
…) belong to their respective feature modules and are out of scope here.

## Services (Java `application/` layer)

| Java type | Source contract | Notes |
|---|---|---|
| `NavItemResponse` (record) | `NavItem` in `services/navigation.ts` | `label`, `to` (client route), `icon`, `perm` (nullable), `feature` (nullable). TS `icon` is a Lucide component → Java carries the Lucide export name as a string key (e.g. `"LayoutDashboard"`); the frontend maps key → component. The palette's `QUICK_ACTIONS` items have the identical shape and reuse this record. |
| `NavGroupResponse` (record) | `NavGroup` in `services/navigation.ts` | `group` + `items`. Catalogue after #117: Overview, People & Culture, Time & Talent, Operations & Pay, Workplace, Admin (6 groups) — the former seven-item "Workspace" grab bag was dissolved. |
| `WorkspaceNavigationService#getNavigation(permissions, featureFlags, planModules)` | Sidebar filter in `ui/TenantApp.tsx` | Item visible iff no `perm` or held, **and** no `feature` or (`featureFlags[feature] !== false` **and** feature ∈ plan modules). Empty groups dropped. |
| `WorkspaceNavigationService#getPaletteNavigation(permissions, featureFlags)` | `navItems` in `ui/CommandPaletteBody.tsx` | Same catalogue, but gated only by `featureFlags[feature] !== false` — **no plan-module check** (see Risks). Palette flattens groups and displays each item's group name, hence groups are preserved in the return type. |
| `WorkspaceNavigationService#getQuickActions(permissions, featureFlags)` | `QUICK_ACTIONS` in `ui/CommandPaletteBody.tsx` | 4 actions: Add employee (`employees:write`), New announcement (`announcements:write`), Run payroll (`payroll:process`, feature `payroll`), Add candidate (`recruitment:write`, feature `recruitment`). |
| `WorkspaceNavigationService#getDefaultRoute(permissions)` | `defaultRouteFor()` in `ui/TenantApp.tsx` | `employees:read` → `/app/dashboard`, otherwise `/app/ess`. |

Interface parameters are plain `List<String>`/`Map<String,Boolean>` so the
module imports nothing outside `java.*` + its own package. Session-derived
inputs (permissions, feature flags, plan modules) stay the auth module's
responsibility; a future implementation must source them from the
authenticated session/security context — never from client-supplied request
parameters.

Permission semantics to replicate in any future implementation:
`hasPerm` (`src/shared/permissions/platform-roles.ts:19`) is
`permissions.includes("*") || permissions.includes(permission)` — the
wildcard `"*"` short-circuits everything.

No implementations are included, per the porting brief.

## Risks

### 1. Overview aggregation is cross-module and privilege-split (reports-owned)

`GET /api/v1/tenant/overview` (reports) aggregates, in parallel promise
groups, reads across: `Employee`, `AttendanceRecord`, `LeaveRequest`
(+ employee + leave type), `Department`, `Holiday`, `JobOpening`,
`Candidate`, `Interview`, and `TenantAuditLog`. If this logic were ever
(re)implemented under `tenant-workspace`, the risks would be:

- **Tenant isolation:** every query is scoped by `ctx.tenant.id` resolved
  from the server session — never client-supplied — and "today" is computed
  in `ctx.tenant.timezone`. A port must preserve both.
- **Privilege leakage (SEC-01, source comment):** the dashboard requires only
  `employees:read`, but `recentActivities` (audit summaries that can contain
  payroll nets, salaries, F&F and loan details) is gated additionally on
  `audit:read`, and `pendingLeaveRequests` (including leave reasons) on
  `leave:read_all`. Dropping either gate leaks privileged data to every
  `employees:read` holder.
- **Exact-shape details:** departed/soft-deleted employees excluded
  everywhere (`deletedAt = null`, `employmentStatus != EXITED`); attendance
  trend covers the last 14 days with `PRESENT+LATE+HALF_DAY` folded into
  "present" for the chart series (exact statuses kept in `perDay`);
  department distribution merges null/soft-deleted departments into one
  "Unassigned" bucket, sorted count-desc then name-asc; who's-out list
  capped at 10 with a separate full `whosOutTotal`; pending leave capped at
  6; birthdays/anniversaries next 30 days capped at 5 each; upcoming
  holidays capped at 3; recent activities capped at 8.
- **Duplication:** the route already lives in reports; a second copy here
  would create an ambiguous Spring mapping and two diverging implementations.

### 2. Pre-auth workspace resolution must stay minimal (auth-owned)

`GET /api/v1/auth/workspace` is **public** (login-screen resolver). It
returns only `{name, logoText, brandColor}` for a slug whose tenant is not
`DELETED`, normalized `trim().toLowerCase()` (service also strips
`[^a-z0-9-]`), rate-limited to 30 lookups/minute/IP, 404
`WORKSPACE_NOT_FOUND` otherwise. Tenant **status is deliberately not
exposed** pre-auth (suspended tenants surface via the login
`TENANT_SUSPENDED` error). Any port elsewhere must not widen this shape
(no id, no status, no plan/feature data).

### 3. Sidebar vs palette filtering divergence (in this module's contract)

For feature-gated items (Attendance, Leave, Payroll, Recruitment,
Performance, Documents, Reports), the sidebar additionally requires the
feature to be in the tenant's plan modules, while the command palette does
not. The same user can therefore see a palette entry whose sidebar item is
hidden. This is faithfully preserved as two separate interface methods
(`getNavigation` vs `getPaletteNavigation`/`getQuickActions`); unifying them
is a product decision, not a porting fix.

### 4. Static catalogue drift

`NAV` (21 items with `perm`/`feature` gates, quick actions, default-route
rule) is hard-coded in TS. The Java DTOs/interfaces now duplicate that data
as a contract. If a future implementation serves navigation from Java, the
TS `navigation.ts` catalogue and the Java implementation must be kept in
sync (including the Lucide icon-name keys), or the backend should not serve
navigation at all and the frontend catalogue remains the single source.

### 5. No persistence, no tests in source module

The TS module has no tests and no state to migrate. Java filtering logic
(permission/feature/plan-module gating, wildcard `"*"`) will need new tests
when implemented; none are included here since no implementation is ported.
