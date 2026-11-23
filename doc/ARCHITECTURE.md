# WorkZenHR — Architecture

## 1. Overview

WorkZenHR is a **modular monolith** built on Next.js 16 (App Router, TypeScript).
One deployable application serves the marketing site, the platform super-admin
console, and every tenant HRMS workspace. Domain logic lives in focused server
modules (`src/lib/server/*`, `src/lib/payroll-engine.ts`, `src/lib/rbac.ts`),
persistence is Prisma over a relational database, and the UI is a single-page
client composed in `src/components/hrms/*`.

### Why a modular monolith

- **Sandbox constraints**: the runtime exposes one process and one URL; separate
  services would add orchestration without benefit at this scale.
- **Operational simplicity**: single deploy, single database, no cross-service
  auth or network hops; transactions span provisioning end-to-end.
- **Module boundaries preserved**: server modules are analogous to services
  (auth, api plumbing, provisioning, payroll engine, RBAC). Extracting them into
  workers later is a packaging change, not a rewrite — payroll computation is
  already a pure function with no framework coupling.

## 2. Surface and Routing Model

The app has exactly one real page route (`src/app/page.tsx` -> `AppRoot`), which
runs a small hash router (`useHashRoute` in `src/components/hrms/app-root.tsx`)
on top of a zustand session store:

| Hash route | Surface | Guard |
|---|---|---|
| `#/` | Marketing landing page | Public |
| `#/login`, `#/signup` | Auth views (platform/tenant modes) | Public |
| `#/admin/*` | Platform super-admin console | Platform session required (else login view) |
| `#/app/*` | Tenant HRMS workspace | Tenant session required (else login view) |

Hash routing was chosen because the sandbox gateway exposes a single origin; the
server never trusts these fragments — the API resolves identity from the session
cookie alone. Production maps surfaces to real hostnames (MULTI_TENANCY.md).

## 3. Layered Structure

```
src/app/page.tsx                 single page; hash-routed surfaces
src/app/api/v1/…                 transport layer (route handlers only)
src/lib/server/auth.ts           sessions, login flows, rate limiting
src/lib/server/api.ts            guards, error envelope, zod parsing, audit, notify, paging
src/lib/server/provisioning.ts   transactional tenant creation
src/lib/server/passwords.ts      scrypt hashing/verification
src/lib/server/csv.ts            CSV parse/serialize
src/lib/payroll-engine.ts        pure payroll computation (rule-driven)
src/lib/rbac.ts                  permission matrix
src/lib/client/api.ts            fetch wrapper for the SPA
src/components/hrms/*            UI surfaces and modules
prisma/schema.prisma             data model; prisma/seed.ts demo data (acme, technova, northwind)
```

Route handlers stay thin: authenticate (`requirePlatform` / `requireTenant`),
authorize (permission or platform role), validate (`parseBody` + zod schema),
scope every query with `ctx.tenant.id`, persist via Prisma, write audit rows,
return JSON through the shared `route()` wrapper.

## 4. API Design

- Versioned base path `/api/v1`, split into `/platform/*` (SaaS operator) and
  `/tenant/*` (workspace) plus `/auth/*`.
- Uniform JSON error envelope `{ error, code }` produced by `ApiError` /
  `ZodError` -> 422 mapping inside the `route()` wrapper; unknown errors become
  500 `INTERNAL` without leaking stack traces.
- Pagination convention `?page=&pageSize=` (default 25, capped 100) via
  `pageParams`.
- Full endpoint catalog in API_SPECIFICATION.md.

## 5. Auth and Session Architecture

- Two disjoint identities: `PlatformUser` (SaaS staff) and `TenantUser`
  (workspace member, optionally linked to an `Employee`). An `AuthSession` row
  records `kind` (PLATFORM | TENANT) and exactly one user reference; a session
  can never straddle surfaces.
- Tokens are 32-byte random hex, stored server-side, sent as the `mhr_session`
  httpOnly SameSite=Lax cookie, TTL 7 days, IP and user-agent captured.
- `getAuth()` re-validates on every request: expired sessions are deleted;
  suspended platform users or tenant users, and users of SUSPENDED/DELETED
  tenants, resolve to unauthenticated.
- Login endpoints are rate-limited (per IP+email); tenant login verifies a
  supplied workspace slug against the user's actual tenant (`TENANT_MISMATCH`
  otherwise) — tenant context is always derived server-side from the user record.
- Session invalidation: tenant suspension and admin-password resets delete all
  matching `AuthSession` rows; invited users get a temporary password that is
  cleared on first successful login.

## 6. Payroll Engine Design

`computePayslip(structure, rules)` is a pure function shared by the API and the
seed script:

1. **Earnings**: Basic (`basicPercent`% of gross), HRA (`hraPercent`%), fixed
   Conveyance and Medical allowances, custom earnings from the structure, and a
   balancing Special Allowance so earnings sum to gross.
2. **Statutory deductions** read exclusively from tenant `PayrollRule` configs
   (JSON, versioned, `effectiveFrom`): EPF (employee rate x basic capped at wage
   ceiling), ESI (rate applied only under the gross ceiling), PT (slab lookup),
   TDS (opt-in; annual taxable = gross*12 - standard deduction - annual EPF,
   slab tax divided by 12). Custom deductions follow.
3. **Output**: line-item arrays plus a `taxBreakup` object recording every input
   (rates, ceilings, applicability) for auditability.

Because no statutory rate is hardcoded, a compliance change is a new rule version
(config row), not a code change. Runs are created DRAFT and processed
synchronously in-request (per-employee payslip rows in one logical unit);
approve/pay are separate permissioned transitions (OWNER/HR_ADMIN only).
Production note: move run processing to a background worker (BullMQ) and obtain
payroll compliance sign-off before go-live.

## 7. RBAC

`src/lib/rbac.ts` defines 8 tenant roles and a permission matrix
(`can(role, perm)`); the API layer enforces permissions via
`requireTenant(req, perm)` — the UI only hides what the role cannot do (defense
in depth). Platform endpoints use `requirePlatform(req, roles?)`. Role-sensitive
workflows add extra in-handler checks (e.g. payroll approve/pay restricted to
OWNER/HR_ADMIN; leave approve restricted to approver roles).

## 8. Tenant Provisioning Flow

```
signup / platform create
        |
        v
validate slug (regex, no double hyphens, reserved list)  --invalid--> 422
        |
        v
load plan (active)  --missing--> 422
        |
        v
db.$transaction:
  duplicate slug check -----> 409 SLUG_TAKEN (also caught via P2002 race)
  create Tenant (TRIALING or ACTIVE)
  create TenantSetting (work hours, week days, fiscal year, code prefix)
  create Subscription (TRIALING/ACTIVE, trialEndsAt)
  create OWNER TenantUser (scrypt hash)
  seed LeaveTypes (EL/CL/SL/LWP), default Shift,
        statutory PayrollRules (EPF/ESI/PT/TDS, versioned),
        welcome Announcement, TenantAuditLog "workspace.provisioned"
        |
        v
auto-login owner (signup path) / audit "tenant.created" (platform path)
```

Idempotency: the unique `Tenant.slug` is the idempotency key — a retried
provisioning with the same slug aborts the transaction (second in-transaction
duplicate check plus the P2002 mapping to a friendly 409).

## 9. Production Topology

```
Internet
  |-- workzenhr.in            (marketing + app shell)
  |-- *.workzenhr.in          (tenant workspaces, wildcard DNS)
  |        |
  |        v
  |   Caddy / Nginx (automatic wildcard TLS, HTTP->HTTPS, gzip/brotli)
  |        |
  |        v
  |   Next.js app containers (Docker Compose, N replicas behind LB)
  |        |            |               |
  |        v            v               v
  |   PostgreSQL     Redis          S3-compatible object store
  |   (Prisma, RLS)  (BullMQ jobs,  (employee documents,
  |                   rate limits,   payslip archives)
  |                   session cache)
  |-- SMTP provider (transactional email: invites, leave, payroll events)
  |-- Razorpay (subscription payments via webhooks)
```

- **PostgreSQL**: primary datastore; enables row-level security as a third
  isolation layer (DATABASE_DESIGN.md).
- **Redis/BullMQ**: payroll run processing, subscription renewal jobs, trial
  expiry sweeps, email queue; replaces in-process synchronous execution.
- **S3**: document and payslip file storage with signed URLs; replaces local
  `db/storage/<tenantId>/` (document metadata and the access matrix stay in DB).
- **Docker Compose** (or equivalent) defines app, Postgres, Redis, Caddy; the
  app container is stateless except for the storage volume that moves to S3.

## 10. Environment and Secrets

| Variable | Purpose |
|---|---|
| `DATABASE_URL` | SQLite file in sandbox; PostgreSQL connection string in production |
| Session cookie flags | `secure: true` + HTTPS in production (sandbox preview is plain HTTP) |
| SMTP_* | Provider credentials for real email delivery |
| RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET | Live payment capture and webhook verification |
| S3_* | Bucket, region, access keys for document storage |

Secrets are injected via the environment, never committed; production uses the
platform secret manager (Docker secrets / cloud KMS) with rotation. The
in-sandbox demo keeps credentials in `prisma/seed.ts` placeholders and documents
simulated email/payment behavior rather than shipping live keys.

## 11. Sandbox vs Production Deviations

| Deviation | Sandbox | Production | Justification | Migration path |
|---|---|---|---|---|
| Database | SQLite file (`db/custom.db`) | PostgreSQL + RLS | Zero-setup persistence in the constrained runtime; schema written portable | Swap `DATABASE_URL`, `prisma migrate`, enable RLS policies (DATABASE_DESIGN.md) |
| Background jobs | In-process, synchronous (payroll runs inside the request) | Redis + BullMQ workers | No broker available in sandbox; volumes are demo-scale | Move run processing into a queue consumer; API returns `202 processing` |
| Tenant hostnames | Virtual-host layer: subdomains encoded in the hash (`#/acme.workzenhr.in/...`) and transported to APIs via the `X-WorkZenHR-Host` header (`src/lib/host.ts`) | `{tenant}.workzenhr.in` + wildcard DNS/TLS; custom domains | Sandbox gateway exposes a single URL | In production, drop the hash segment and the header — the real `Host` header feeds the same `classifyHost()`; login, sessions and all guards are already host-bound (login is host-scoped, sessions validate host↔tenant binding, `requireTenant`/`requirePlatform` enforce host match) |
| Email | Simulated (invite/temp passwords surfaced in API responses) | Real SMTP + templates | No outbound mail in sandbox | Wire provider into provisioning/invite/leave/payroll notification points |
| Payments | Manual payment recording (provider abstraction ready) | Razorpay live keys + webhooks | Demo environment | Implement webhook route; keep Payment model unchanged |
| Storage | Local `db/storage/<tenantId>/` | S3-compatible signed URLs | Sandbox filesystem is durable enough for demo | Swap the document download stream for signed-URL redirect |
| CSRF | SameSite=Lax + JSON-only APIs (documented rationale) | Optional double-submit token | Cookie is Lax and APIs reject non-JSON bodies | Add token middleware if requirements change |

## 12. Failure and Observability Posture

- `route()` wrapper converts errors to clean envelopes; unexpected errors are
  logged server-side with a `[api]` prefix.
- Platform health endpoint reports DB status/latency, uptime, session counts,
  24h platform events, and service status for jobs and email.
- Audit logs (platform + tenant) give a complete privileged-action trail;
  production adds structured logs, metrics, and alerting on the same signals.
