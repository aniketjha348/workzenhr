# WorkZenHR — Multi-Tenancy

## 1. Tenancy model

**Shared database, shared schema, `tenantId` scoping.** Every tenant-owned table carries `tenantId`; natural keys are made tenant-relative with composite uniques; every query is scoped by the tenant resolved from the server-side session. PostgreSQL row-level security adds a structural backstop in production.

### Why not schema-per-tenant

| Criterion | Shared schema (chosen) | Schema-per-tenant |
|---|---|---|
| Migrations | One migration applies to every tenant at once | N schemas per release |
| Platform analytics (MRR, headcount, churn) | Plain aggregates | Cross-schema UNIONs or ETL |
| Connection pooling | One pool | `search_path` juggling per request |
| Per-tenant export | `where: { tenantId }` | Cleaner (schema dump) |
| Isolation | App guard + composite uniques + RLS | Structural |
| Fits | Many small/mid tenants, frequent releases | Few large compliance-heavy tenants |

The product targets many small and mid-sized Indian employers and needs cross-tenant analytics in the operator console, so shared schema wins. The isolation gap is closed with five layers (§6).

---

## 2. Tenant identity

- `Tenant.slug` is the human-facing identity and becomes `{slug}.<root domain>` (`acme.workzenhr.in`). Validated by `validateSlug()` in `src/lib/server/provisioning.ts`: `^[a-z0-9][a-z0-9-]{1,29}$`, no consecutive hyphens, and not in `RESERVED_SLUGS` (`www`, `admin`, `api`, `app`, `platform`, `support`, `mail`, `blog`, `status`, `docs`, `help`, `auth`, `cdn`, `assets`, `static`, `demo`, `test`, `root`, `workzenhr`).
- Internally every row references the opaque `Tenant.id` (cuid). Slugs are never stored on tenant-owned rows; `PlatformAuditLog` records `tenantSlug` purely for human readability.
- `Tenant.customDomain` exists and is editable, but **host resolution does not yet map arbitrary domains to a tenant** — `classifyHost()` is a pure function over the configured root domain and does not consult the database. Custom domains require wiring at the edge (TLS + `Host` rewrite) before they work. Treat the field as reserved.

---

## 3. Host resolution

`apps/web/src/lib/host.ts` is the single classifier used by pages, the proxy, the API guards and the browser.

| Host | Kind | Surface |
|---|---|---|
| `localhost`, `127.0.0.1`, `www.localhost`, `<root>`, `www.<root>` | `www` | Marketing, auth, signup, legal |
| `admin.localhost`, `admin.<root>` | `admin` | Platform console |
| `{slug}.localhost`, `{slug}.<root>` | `tenant` | Tenant workspace |
| reserved subdomain (`api`, `mail`, `ftp`, `ns1`, `ns2`, …) | `invalid` | Rejected |
| anything else | `invalid` | Rejected |

`ROOT_HOST` and `PORT_SUFFIX` are derived from `NEXT_PUBLIC_APP_ROOT_DOMAIN`, so `localhost:3000` and `workzenhr.in` run identical logic — no DNS needed for local development.

### 3.1 The legacy virtual-host header

`lib/client/api.ts` sends `x-workzenhr-host` so the browser can name the surface it believes it is on. In production that header is **ignored**: `server/auth.ts` reads it only when `NODE_ENV !== "production"` or `ALLOW_VIRTUAL_HOST_HEADER=true`, and `instrumentation.ts` refuses to boot production with that flag set. Outside development the real `Host` header is authoritative.

Note this header has never been a security boundary — the tenant always comes from the session record. It exists so single-origin previews could exercise the subdomain model.

### 3.2 Server routing

`apps/web/src/proxy.ts` runs on the `/` matcher only: on a tenant or admin host it redirects `/` to `/login`, so marketing preloads never render on login-only surfaces. Everything else is ordinary App Router routing.

---

## 4. Provisioning

One transactional implementation (`src/lib/server/provisioning.ts`) serves both self-signup (`POST /api/v1/auth/signup`) and operator creation (`POST /api/v1/platform/tenants`).

```text
1. validateSlug()                          -> 422 INVALID_SLUG
2. plan lookup, must be active             -> 422 INVALID_PLAN
3. db.$transaction:
     duplicate slug check                  -> 409 SLUG_TAKEN
     Tenant          status ACTIVE
     TenantSetting   (8h day, Mon–Fri, April FY start, code prefix = slug)
     Subscription    status ACTIVE, plan, billing cycle, seats
     TenantUser      OWNER, scrypt password
     LeaveTypes      EL 15 / CL 12 / SL 10 / LWP 0 (unpaid)
     Shift           "General (9–6)", 45 min break, 15 min grace
     PayrollRules    statutory set effective today (version 1 of each key)
     Announcement    welcome message
     TenantAuditLog  workspace.provisioned
4. invalidate the slug-lookup cache
```

**Trial semantics.** `TRIAL_DAYS = 0` in `src/lib/plans.ts`, so self-serve signup is `ACTIVE` immediately. A trial only happens when an operator explicitly passes `trial: true` **and** the plan's `trialDays > 0` — `status: TRIALING` with `trialEndsAt` set.

**Idempotency.** `Tenant.slug` is the idempotency key: the in-transaction duplicate check aborts, and a raced `P2002` maps to the same friendly `409 SLUG_TAKEN`.

---

## 5. Lifecycle

Two state machines run in parallel: the tenant (access) and the subscription (billing).

```text
tenant:        ACTIVE ──suspend──> SUSPENDED ──activate──> ACTIVE
                  │                     │
                  └──── soft delete ────> DELETED ──restore──> SUSPENDED

subscription:  ACTIVE ──renewal missed──> PAST_DUE ──grace exhausted──> SUSPENDED tenant
                  └── scheduled cancel ──> CANCELLED
```

| Transition | Trigger | Effect |
|---|---|---|
| `ACTIVE` → `SUSPENDED` | Operator `suspend`, or subscription grace exhausted | All tenant sessions deleted; `getAuth` returns null on the next request |
| `SUSPENDED` → `ACTIVE` | Operator `activate` | Access restored; users sign in again |
| → `DELETED` | Operator soft delete | `deletedAt` set; hidden from platform lists and tenant queries |
| `DELETED` → `SUSPENDED` | Operator restore | Always lands in SUSPENDED, never silently ACTIVE |
| `ACTIVE` → `PAST_DUE` | Renewal date passed | Grace window starts (`pastDueSince`) |
| `PAST_DUE` → `ACTIVE` | Payment settles | Grace cleared |
| `ACTIVE` → `CANCELLED` | Scheduled cancellation reached | Ends without suspension |

Guard rails: a deleted tenant cannot be suspended or activated directly (restore first); suspension is a kill switch that takes effect within one request.

The sweeper is `sweepSubscriptions()` in `src/lib/server/subscription-lifecycle.ts`, invoked by `POST /api/v1/platform/cron/maintenance` (authenticated with `x-cron-secret`, POST only, idempotent, safe to run every minute).

---

## 6. Isolation layers

A single missed check must not leak data, so isolation is enforced five times:

1. **API guard** — `requireTenant()` resolves identity *and* tenant from the session, verifies the session tenant matches the request host, and rejects the wrong surface or a suspended tenant before any logic runs.
2. **Query scoping** — every tenant query embeds `tenantId: ctx.tenant.id`; id lookups use scoped `findFirst` (a foreign id is a 404, not a 403 that confirms existence); bulk writes validate references against the tenant's own rows.
3. **Composite uniques** — `(tenantId, employeeCode)`, `(tenantId, email)`, `(tenantId, name)`, `(tenantId, employeeId, date)`, `(tenantId, employeeId, leaveTypeId, year)`, `(tenantId, period)`, `(tenantId, payrollRunId, employeeId)`, `(tenantId, key, version)`.
4. **App-layer guard** — `TENANT_OWNED_MODELS` in `src/lib/db.ts` throws when a bulk operation on one of the 26 tenant models is issued without a `tenantId` scope.
5. **PostgreSQL RLS** — `ENABLE` + `FORCE ROW LEVEL SECURITY` with a `tenant_isolation` policy keyed on `current_setting('app.tenant_id', true)`. Fail-closed: outside a tenant context the role sees **zero rows**. Requires the tenant plane to connect as a non-owner, non-superuser role — see [POSTGRES_RLS.md](POSTGRES_RLS.md).

**Session binding.** A tenant session is bound to exactly one `TenantUser`. The workspace slug supplied at login is *verified against* that user's tenant (mismatch → `TENANT_MISMATCH`); it is never used to select the tenant.

---

## 7. Plans, modules and seat limits

`src/lib/plans.ts` owns the contract:

- **Modules** priced per employee/month: core 0, payroll 25, attendancePro 10, reports 10, recruitment 15, performance 15.
- **Plans**: Starter ₹0 (core only, 10 employees), Professional ₹45/month or ₹450/year (core + payroll + attendancePro + reports, unlimited), Business ₹75/month (adds recruitment + performance).
- **Enforcement** — `PERM_MODULE` maps a permission to a module; `requireTenant()` therefore answers `402 PLAN_MODULE_REQUIRED` (with the cheapest upgrade in the message) when the tenant's plan does not include it, and `503 MODULE_DISABLED` when a platform feature flag has killed the module. Employee-count ceilings are checked when a plan is assigned or seats are changed.
- **Seat-based order amount** — `orderAmountForPlan()` computes `per-employee price × seats`, plus GST, **server-side**. A client-supplied amount is never trusted.

---

## 8. Operational notes

- **Suspension is the kill switch** — sessions for the tenant are deleted immediately, and `getAuth` rejects suspended tenants on every subsequent request.
- **Per-tenant branding** — `Tenant.branding` (JSON: `logoText`, `accent`) is rendered by the shell; white-labelling needs no per-tenant deployment.
- **Tenant settings** — `TenantSetting.data` holds work hours, working days, fiscal year start, employee-code prefix and address.
- **Demo data** — the seed provisions `acme` (ACTIVE, six role-scoped users), `technova` (TRIALING) and `northwind` (SUSPENDED) through the same code paths, which keeps multi-tenant behaviour exercised in development.
- **Worker contexts** — every BullMQ job body runs inside `runWithTenantContext(tenantId, …)`; the orphan sweeper is the one deliberate cross-tenant job and enumerates tenants through `platformDb` before entering each tenant context.
