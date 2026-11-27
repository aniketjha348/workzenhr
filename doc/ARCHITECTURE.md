# WorkZenHR — Architecture

> Scope: how the deployed system is assembled today. Endpoint-by-endpoint detail lives in [API_SPECIFICATION.md](API_SPECIFICATION.md); the data model in [DATABASE_DESIGN.md](DATABASE_DESIGN.md).

## 1. Overview

WorkZenHR is a **modular monolith**. One Next.js 16 (App Router, TypeScript) application serves the marketing site, the platform console, and every tenant workspace; one image also ships a **separate worker entrypoint** for background jobs.

Domain logic lives in focused server modules under `apps/web/src/lib/server/`, statutory rules in `src/lib/statutory-defaults.ts`, the payroll computation in `src/lib/payroll-engine/`, and authorisation in `src/lib/rbac.ts`. Persistence is Prisma over PostgreSQL (SQLite in dev and tests).

### Why a modular monolith with a separate worker

- **Operational simplicity** — one build artifact, one database, no cross-service auth. Tenant provisioning is a single transaction.
- **Clear module seams preserved** — `provisioning`, `payroll-run`, `queue`, `billing`, `otp`, `storage` are independent modules with narrow imports. Extracting any of them is a packaging change, not a rewrite.
- **Compute isolation where it matters** — payroll runs are queued to a worker process so a long run cannot hold a request open or be killed by an HTTP timeout. The web and worker containers share an image and a task definition but run different entrypoints.

## 2. Surfaces and routing

### 2.1 Host model

Every surface is decided by the `Host` header. `classifyHost()` in `apps/web/src/lib/host.ts` is the single classifier, used on the server (pages, proxy, API guards) and in the browser (the client route resolver).

| Host shape | Kind | Surface |
|---|---|---|
| `<root domain>` (`localhost:3000`, `workzenhr.in`, `www.workzenhr.in`) | `www` | Marketing, auth, signup, legal |
| `admin.<root domain>` | `admin` | Platform console (SaaS operator) |
| `{slug}.<root domain>` | `tenant` | Tenant HRMS workspace |
| anything else | `invalid` | Rejected |

The root domain comes from `NEXT_PUBLIC_APP_ROOT_DOMAIN`. In development `*.localhost` resolves without DNS configuration, which is why the whole tenancy model is testable locally.

### 2.2 Server routing

`apps/web/src/proxy.ts` (the Next 16 replacement for `middleware.ts`) has a deliberately tiny job: on a tenant or admin host, a request for `/` is redirected to `/login`, so marketing preloads and prefetches never render on login-only surfaces. Its matcher is `/` alone.

There are 16 real App Router pages: `/`, `/login`, `/signup`, `/forgot-password`, `/reset-password`, `/invite/accept`, `/pricing`, `/features`, `/compliance`, `/faq`, `/finder`, `/changelog`, `/privacy`, `/terms`, `/security`, `/ui-kit`. Each is a thin server wrapper that renders the client shell with an initial section:

```tsx
// apps/web/src/app/pricing/page.tsx
export default function Page() { return <AppRoot initialSection="pricing" /> }
```

`AppRoot` (`src/components/hrms/app-root/`) owns the client session store and picks the surface: marketing shell, auth views, platform console, or tenant workspace.

### 2.3 Client route resolver

`useHashRoute()` in `src/components/hrms/app-root/route.ts` returns a **virtual route string** that encodes the host and path together, e.g. `acme.workzenhr.in/payroll` or `admin.workzenhr.in/tenants`. Inside the shell this string is the router state.

- The **pathname is authoritative** on a real subdomain.
- Host-like hashes (`#/acme.workzenhr.in/...`, `#/admin/...`) are the legacy virtual-host format. They are still parsed for inbound links but are **ignored for routing**, and are deliberately not rewritten during render (doing so retriggered a render/reload loop).
- `navigate()` performs a real cross-subdomain transition (payload in `window.location.href`) when the target host differs, and a `pushState` for same-host navigation.

The server never trusts the virtual route: API identity comes from the session cookie, and `requireTenant()` re-derives the tenant from that session and compares it to the request host.

### 2.4 Page-level plumbing

`layout.tsx` sets metadata and the Geist font; `manifest.ts`, `robots.ts` and `sitemap.ts` provide PWA/SEO surfaces; `error.tsx`, `global-error.tsx` and `not-found.tsx` handle failures. `next.config.ts` sets `output: "standalone"`, a CSP and security headers, `frame-src` allowances for Razorpay checkout, `serverExternalPackages: ["nodemailer"]` and `optimizePackageImports` for `lucide-react`, `recharts` and `date-fns`.

## 3. Layered structure

```text
apps/web/src/
├── app/
│   ├── (16 page routes)              server wrappers -> AppRoot
│   └── api/v1/…                      94 route handlers (transport only)
├── proxy.ts                          host -> /login redirect for tenant+admin roots
├── instrumentation.ts                production env validation at boot
├── worker.ts                         BullMQ consumer entrypoint
├── components/hrms/
│   ├── app-root/                     session store, surface switch, route resolver
│   ├── landing/                      marketing sections (20 files)
│   ├── auth/                         login + signup flows (OTP, password, workspace)
│   ├── platform-app/, platform-tenants/, platform-billing/   operator console
│   ├── tenant-app/, tenant-dashboard/, tenant-employees/, tenant-org/,
│   │   tenant-payroll/, tenant-attendance/, tenant-misc/, tenant-performance/,
│   │   tenant-recruitment/, tenant-billing/                  workspace modules
│   ├── primitives/                   DataTable, PageHeader, StatCard, StatusBadge, …
│   └── ui/                           shadcn-style Radix components
├── lib/
│   ├── server/                       auth, api, provisioning, payroll-run, queue,
│   │                                 billing, storage, otp/, rate-limit, …
│   ├── payroll-engine/               engine, statutory, tax, lop, validation
│   ├── client/                       fetch wrapper, formatting, Razorpay loader
│   ├── rbac.ts, roles.ts, plans.ts   authorisation and pricing
│   ├── host.ts                       host classification
│   └── statutory-defaults.ts         versioned statutory rule sets
└── prisma/
    ├── schema.prisma                 SQLite (dev/test)
    ├── schema.postgres.prisma        PostgreSQL (production, snake_case, enums)
    └── seed/                         demo tenants and plans
```

Route handlers stay thin. The uniform shape is:

```ts
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:run")   // auth + permission + plan module
  const body = await parseBody(req, schema)              // zod, 422 on failure
  // …scoped queries with ctx.tenant.id, audit row, notification
  return ok({ id })
})
```

`route()` in `src/lib/server/api.ts` supplies the error envelope, the same-origin check, request-scoped auth caching, and module gating via `moduleForPermission()`. Guards are `requireTenant(req, permission)` and `requirePlatform(req, roles?)`.

## 4. API design

- Base path `/api/v1`, split into `/auth/*` (public), `/tenant/*` (workspace) and `/platform/*` (operator).
- Uniform error envelope `{ error, code }`. `ApiError` and `ZodError` are mapped centrally (422 for validation); unknown errors become `500 INTERNAL` with the stack logged server-side only.
- Pagination is `?page=&pageSize=` (default 25, capped 100) through `pageParams`.
- Money crosses the wire as integer rupees (payroll) or integer paise (payments); tables state which.
- Every mutation writes an audit row — `TenantAuditLog` for workspace actions, `PlatformAuditLog` for operator actions.

## 5. Authentication and sessions

Two disjoint identities share one table: `PlatformUser` (SaaS staff) and `TenantUser` (workspace member, optionally linked to an `Employee`). An `AuthSession` row records `kind` (`PLATFORM` | `TENANT`), exactly one user reference, and `ip`/`userAgent`; a session can never straddle surfaces.

**Factors**

| Method | Where | Notes |
|---|---|---|
| Password | `/auth/login` | scrypt (`passwords.ts`), per-IP+email rate limit, host-bound for tenants |
| Email/SMS OTP | `/auth/otp/send`, `/auth/otp/verify` | 6 digits, hashed at rest in `OtpCode`, attempt-capped, short TTL |
| Password reset | `/auth/forgot-password`, `/auth/reset-password` | single-use `PasswordResetToken` (hashed), kind-scoped to the right identity plane |
| Invite accept | `/auth/invite/accept` | invited users hold a temporary password cleared on first successful login |

OTP delivery is AWS SES (email) and AWS End User Messaging (SMS). In development `OTP_DEMO_MODE=true` returns the code in the response instead of sending it; `instrumentation.ts` refuses to boot a production process with that flag set.

**Session mechanics**

- Token: 32 random bytes, hex, stored server-side, sent as the `mhr_session` cookie — `httpOnly`, `SameSite=Lax`, `Secure` by default in production, `Domain` scoped to the root domain when serving subdomains.
- TTL: `AUTH_SESSION_TTL_DAYS` (default 7). Expired rows are deleted on read.
- `getAuth()` re-validates every request: suspended platform users, suspended/invited tenant users, and users of `SUSPENDED`/`DELETED` tenants resolve to unauthenticated.
- Tenant login verifies the supplied workspace slug against the user's actual tenant (`TENANT_MISMATCH` otherwise) — tenant context is always derived server-side.
- Suspension and admin password resets delete all matching `AuthSession` rows.

An auth **backend** failure (database unreachable) is distinguished from a missing session: `AuthBackendError` answers `503 AUTH_BACKEND_UNAVAILABLE`, a missing session `401 UNAUTHENTICATED`. Conflating them made an outage look like a mass logout.

## 6. Payroll engine

Computation is a pure function in `src/lib/payroll-engine/` shared by the API, the worker and the seed, with no framework or Prisma coupling.

1. **Earnings** — Basic (`basicPercent`% of gross), HRA (`hraPercent`%), fixed Conveyance and Medical allowances, custom structure earnings, and a balancing Special Allowance so earnings sum to gross.
2. **Statutory deductions** — read exclusively from the tenant's versioned `PayrollRule` rows effective for the period: EPF (rate × basic, capped at the wage ceiling), ESI (only under the gross ceiling), PT (state slab lookup with an annual cap), TDS (new or old regime, slabs + §87A + surcharge with marginal relief + cess), Gratuity provision, LWF when enabled.
3. **Output** — line-item arrays plus a `taxBreakup` object recording every input (rates, ceilings, applicability, rule versions) so a payslip is reproducible years later.

**Lifecycle**

```text
POST /tenant/payroll/runs           -> PayrollRun DRAFT, status 202, job enqueued
worker: process_payroll             -> payslips written under the tenant's RLS context
PATCH …/runs/{id} { action: approve } -> APPROVED   (OWNER / HR_ADMIN only)
PATCH …/runs/{id} { action: pay }     -> PAID       (freezes payslips)
PATCH …/runs/{id} { action: cancel }  -> CANCELLED
```

Failure modes are explicit rather than silent: an empty rule set is `409 RULES_MISSING`; a corrupt prior payslip that would skew YTD TDS/PT is `409 CORRUPT_PRIOR_PAYSLIP` naming the employees; a partial rule set still computes but reports `warnings.missingRuleKeys`.

**Immutability** — each `Payslip` stores the `structureId` it was computed from, and a `PAID` run's payslips cannot be recomputed. Changing a salary structure affects future runs only.

**Orphan recovery** — a DRAFT run with `employeeCount = 0` older than the cutoff is swept by `sweepOrphanedPayrollRuns()` at worker start-up and every 15 minutes, so a crashed job leaves no permanently stuck run.

## 7. Authorisation

`src/lib/rbac.ts` defines **8 tenant roles** (OWNER, HR_ADMIN, HR_MANAGER, DEPT_MANAGER, TEAM_LEAD, PAYROLL_ADMIN, RECRUITER, EMPLOYEE) and **28 permissions**, exposed through `can`, `canAny`, `permissionsFor` and `ROLE_LABELS`.

The API is the enforcement point (`requireTenant(req, permission)`); the UI only hides what the role cannot do. Platform endpoints use `requirePlatform(req, roles?)` against `platform-roles.ts`.

Two refinements matter:

- `PERM_MODULE` in `src/lib/plans.ts` maps a permission to a billable module, so `requireTenant` also enforces the tenant's plan. A permission absent from that map fails **open** — every new gated permission must be added.
- Employee-scoped roles resolve through `employeeScope()` / `employeeScopeWhere()` / `scopeAllows()` in `src/lib/server/authorization.ts`, where `null` means "the whole organisation" and `[]` means "nobody".

## 8. Tenant provisioning

```text
signup (public) or POST /platform/tenants (operator)
        |
        v
validate slug (regex, no double hyphens, reserved list)   --invalid--> 422
load active plan                                          --missing--> 422
        |
        v
db.$transaction:
  duplicate slug check ---> 409 SLUG_TAKEN (also caught via P2002 race)
  create Tenant (ACTIVE)
  create TenantSetting (work hours, week days, fiscal year, code prefix)
  create Subscription (ACTIVE, seats, billing cycle)
  create OWNER TenantUser (scrypt hash)
  seed LeaveTypes (EL/CL/SL/LWP), default Shift,
       statutory PayrollRules (currently-effective versions),
       welcome Announcement, TenantAuditLog "workspace.provisioned"
        |
        v
auto-login owner (signup) / audit "tenant.created" (platform path)
```

`Tenant.slug` is the idempotency key: a retried provisioning with the same slug aborts the transaction and maps to a friendly 409.

Subscription state is driven by `subscription-lifecycle.ts` through `POST /api/v1/platform/cron/maintenance` (authenticated with `x-cron-secret`): due renewals → `PAST_DUE`, exhausted grace → tenant `SUSPENDED` with sessions revoked, scheduled cancellations → `CANCELLED`. The same endpoint enforces demo-lead PII retention.

## 9. Background jobs

`src/worker.ts` is the only process that consumes queues. It is the same container image with a different entrypoint (`node worker.mjs`).

| Concern | Detail |
|---|---|
| Enablement | `ENABLE_WORKZEN_WORKERS=true`; without it the worker exits rather than idling |
| Broker | `REDIS_URL` (BullMQ + ioredis) |
| Queue | `process_payroll`, job id `payroll-{runId}` so a duplicate enqueue is a no-op |
| Concurrency | `PAYROLL_WORKER_CONCURRENCY` (default 1) |
| Timeouts | `PAYROLL_QUEUE_DISPATCH_TIMEOUT_MS`; `PAYROLL_QUEUE_DISABLED` forces synchronous processing for constrained environments |
| RLS | every job body runs inside `runWithTenantContext(tenantId, …)` |
| Housekeeping | orphan sweep at start and every 15 minutes |
| Shutdown | SIGTERM/SIGINT drain the worker and clear the sweep timer |

Scheduled (non-queue) work — subscription sweeps, retention — runs through the cron endpoint, so it works whether or not a worker is deployed.

## 10. Billing and payments

`src/lib/plans.ts` is the pricing source of truth (`MODULES`, `PLANS`, `orderAmountForPlan`, `effectiveModulesForPlan`, `cheapestPlanWithModule`). Checkout builds a `PaymentOrder` (amount inclusive of GST, short expiry, single-use), then either:

- **Razorpay** — order created via `razorpay.ts`, the browser completes checkout, `POST /tenant/payments/verify` checks the signature, `POST /platform/payments/webhook` handles asynchronous capture; both paths are idempotent on `PaymentOrder.orderId`.
- **Mock mode** (`RAZORPAY_MOCK=true`) — order is marked paid immediately. Refused in production by `instrumentation.ts`.
- **Assisted / offline** — an operator records a payment in the platform console; `reverseGst()` derives the breakup from the settled total.

`gst.ts` produces a real 18% breakup (CGST+SGST intra-state, IGST inter-state) from the seller state and the buyer's place of supply. Invoice PDFs come from `src/lib/server/payslip-pdf.ts`-adjacent billing helpers and are downloadable per payment.

## 11. Document storage

`src/lib/server/storage.ts` abstracts object storage: S3 (AWS SDK v3) in production, a local directory only when `ALLOW_LOCAL_DOCUMENT_STORAGE=true`. `instrumentation.ts` requires `S3_BUCKET_NAME` otherwise. Document metadata, ownership and the access matrix stay in the database (`DocumentFile`); only bytes live in the bucket. Downloads are authenticated and streamed through the app, never public URLs.

## 12. Production topology

```text
Internet
  |-- <root domain>          marketing + auth
  |-- *.workzenhr.in         tenant workspaces (wildcard DNS + TLS)
  |-- admin.workzenhr.in     platform console
  |        |
  |        v
  |   ALB (wildcard-subdomain listener rule)
  |        |
  |        v
  |   ECS Fargate task  ┌──────────────┬──────────────┐
  |                    │ web :3000    │ worker       │
  |                    └──────┬───────┴──────┬───────┘
  |                           |              |
  |              ┌────────────┼──────────────┼────────────┐
  |              v            v              v            v
  |        PostgreSQL    ElastiCache      S3          CloudWatch
  |        (RLS, two     Redis            (documents)  logs
  |         roles)       (BullMQ, rate
  |                       limits)
  |-- SMTP / AWS SES (mail, OTP)   --  AWS End User Messaging (SMS OTP)
  |-- Razorpay (orders + signed webhooks)
```

Locally the same topology runs under Docker Compose with six services: `postgres`, `redis`, `migrate` (one-shot `prisma migrate deploy` as the owner role), `web`, `worker` and `caddy`.

## 13. Environment and secrets

`apps/web/src/lib/server/env.ts` centralises the knobs the server reads; `apps/web/.env.example` documents all of them. `src/instrumentation.ts` validates the production subset at boot and throws rather than serving a misconfigured process.

| Variable | Purpose |
|---|---|
| `DATABASE_URL` | Tenant plane. SQLite file in dev; PostgreSQL role with **RLS enforced** in production |
| `PLATFORM_DATABASE_URL` | Platform plane (`BYPASSRLS`) for auth, billing, platform console, cross-tenant sweeps. **Required in production** |
| `NEXT_PUBLIC_APP_ROOT_DOMAIN` | Root domain for subdomain parsing and cookie scoping |
| `AUTH_SESSION_TTL_DAYS`, `AUTH_COOKIE_SECURE`, `AUTH_LOGIN_RATE_LIMIT_*` | Session and brute-force policy |
| `REDIS_URL`, `ENABLE_WORKZEN_WORKERS`, `PAYROLL_WORKER_CONCURRENCY` | Queue and worker |
| `S3_*` / `ALLOW_LOCAL_DOCUMENT_STORAGE` | Document bytes |
| `SMTP_*` / `OTP_AWS_*` / `OTP_DEMO_MODE` | Mail and OTP delivery |
| `RAZORPAY_KEY_ID`, `_KEY_SECRET`, `_WEBHOOK_SECRET`, `RAZORPAY_MOCK` | Payments |
| `CRON_SECRET` | Authenticates the maintenance endpoint |
| `SELLER_STATE` | GST place-of-supply default |
| `TRUSTED_PROXY_HOPS` | How many proxy hops to trust when deriving the client IP |

Secrets are injected by the environment, never committed. AWS deployments read them from Secrets Manager through the ECS task definition; Terraform has a `check` block that fails the plan if the tenant and platform database secrets are identical.

## 14. Failure and observability posture

- `route()` converts every failure into a clean envelope; unexpected errors are logged with an `[api]` prefix and never leak stack traces.
- `GET /api/v1/platform/health` reports database status/latency, uptime, session counts, 24-hour platform events, and queue/mail service state.
- Audit logs on both planes give a complete privileged-action trail.
- The worker logs job failures and cancels the run with a truncated reason (`Worker failed: …`) rather than leaving it DRAFT.
- Startup warns when the two database URLs are identical (RLS silently ineffective) and when Redis is missing (in-memory rate limiting).

## 15. Known limits

| Area | Current state | Consequence |
|---|---|---|
| MFA | not implemented | Password/OTP only; no TOTP or hardware key |
| Dark mode | tokens exist, no product toggle | Light theme only |
| Payslip emailing | synchronous in the request | Large batches are slow; a queue job is the natural next step |
| Payroll statutory sign-off | figures follow published notifications, reviewed per FY | Needs a CA/chartered accountant pass before live payroll |
