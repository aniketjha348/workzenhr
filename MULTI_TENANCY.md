# Meridian HR — Multi-Tenancy Design

## 1. Tenancy Model

**Shared database, shared schema with `tenantId` scoping.** Every tenant-owned
table carries a `tenantId` column; natural keys are made tenant-relative with
composite uniques; application queries are always scoped by the server-resolved
session tenant.

### Why not schema-per-tenant (or database-per-tenant)

| Criterion | Shared schema | Schema-per-tenant |
|---|---|---|
| Migrations | One migration applies to all tenants instantly | N schemas to migrate per release |
| Cross-tenant platform analytics (MRR, employee counts, growth) | Simple aggregates | Cross-schema UNION queries or ETL |
| Connection pool / resource profile | Single pool | Pool or search_path juggling per request |
| Backup / restore of one tenant | Row-level export via tenantId | Cleaner (schema dump) |
| Isolation strength | Application-enforced + composite uniques (+ RLS in production) | Structural (schema boundary) |
| Fit for the product | Hundreds-to-thousands of small/mid tenants, frequent releases | Better for few large, compliance-heavy tenants |

The product targets many small/mid organizations with rapid iteration and needs
rich platform-level analytics over all tenants, so shared schema wins. The
isolation gap versus schema-per-tenant is closed with four enforcement layers
(section 5) and, in production, PostgreSQL row-level security as a fifth.

## 2. Tenant Identity

- `Tenant.slug` is the human-facing identity (`acme`, `technova`, `northwind` in
  the demo seed) and becomes `{slug}.meridianhr.io` in production.
- `Tenant.customDomain` is reserved for vanity domains (path in section 6).
- Internally, every row references the opaque `Tenant.id` (cuid); slugs are
  never stored on tenant-owned rows (only the platform audit log references
  `tenantSlug` for readability).

## 3. Provisioning Flow

Used by both self-signup (`POST /api/v1/auth/signup`) and platform creation
(`POST /api/v1/platform/tenants`) — one shared, transactional, idempotent
implementation (`src/lib/server/provisioning.ts`).

1. **Slug validation**: `^[a-z0-9][a-z0-9-]{1,29}$`, no consecutive hyphens,
   max 30 chars. Reserved subdomains rejected: www, admin, api, app, platform,
   support, mail, blog, status, docs, help, auth, cdn, assets, static, demo,
   test, root, meridianhr.
2. **Availability check**: unique lookup on `Tenant.slug`; the UI also calls
   `GET /api/v1/auth/slugs/[slug]` for live feedback.
3. **Plan validation**: plan code must exist and be active.
4. **Transactional creation** (`db.$transaction`):
   - duplicate-slug check inside the transaction (race defense);
   - create Tenant (TRIALING on trial, else ACTIVE) with branding
     (`{logoText, accent: "emerald"}`);
   - create TenantSetting (8h work day, MON-FRI, APRIL fiscal start, employee
     code prefix from slug);
   - create Subscription (TRIALING/ACTIVE, trialEndsAt from plan.trialDays);
   - create OWNER TenantUser (scrypt-hashed password, ACTIVE);
   - seed defaults so the workspace is usable immediately: leave types
     EL (15) / CL (12) / SL (10) / LWP (0, unpaid), shift "General 9-6"
     (45 min break, 15 min grace), statutory PayrollRules EPF / ESI / PT / TDS
     (versioned, effectiveFrom fiscal-year start, TDS disabled by default),
     welcome announcement, `workspace.provisioned` audit row.
5. **Failure handling**: any failure rolls back the whole transaction; unique
   constraint violation (P2002) maps to a friendly 409 `SLUG_TAKEN`.
6. **Completion**: signup path auto-logs the owner in; platform path writes the
   `tenant.created` platform audit entry.

**Idempotency**: the unique slug is the idempotency key. Retrying provisioning
with the same slug cannot create a second workspace — it aborts (in-transaction
check) or conflicts (P2002 -> 409).

## 4. Tenant Lifecycle

```
                 signup / create (trial)
                        |
                        v
                    TRIALING ---> (PAID payment recorded) ---> ACTIVE
                        |                                        |
             (platform suspend)                    (platform suspend)
                        v                                        v
                    SUSPENDED  <-------------------------------  |
                        |                                        |
                  (activate) ---> ACTIVE                        |
                        |                                        |
                  (soft delete: DELETED, deletedAt set)
                        |
                  (restore) ---> SUSPENDED  ---> (activate) ---> ACTIVE
```

| Transition | Trigger | Effects |
|---|---|---|
| TRIALING -> ACTIVE | Payment recorded as PAID (auto-settles subscription) or subscription renewed | renewsAt set; users regain/keep access |
| ACTIVE -> SUSPENDED | Platform admin `suspend` | All tenant sessions deleted immediately; logins blocked (getAuth returns null) |
| SUSPENDED -> ACTIVE | Platform admin `activate` | Access restored; users log in again |
| ACTIVE/SUSPENDED -> DELETED | Soft delete | `deletedAt` set; excluded from platform lists/aggregates; hidden from tenant queries |
| DELETED -> SUSPENDED | Platform admin `restore` | Returns as SUSPENDED; admin activates deliberately |

Guard rails: cannot suspend a deleted tenant; cannot activate a deleted tenant
(restore first); restoring always lands in SUSPENDED, never silently ACTIVE.

## 5. Session Binding and Isolation Enforcement

**Session binding**: a tenant session is bound to one `TenantUser`, and the
tenant context (`tenant.id`, `slug`, `name`, `status`, `branding`) is derived
only from that user's record on every request (`getAuth`). The client never
declares which tenant it belongs to; the optional `workspace` slug at login is
verified against the user's actual tenant, not used to select it.

Isolation is enforced in depth, so a single missed check does not leak data:

1. **API guard** — `requireTenant` resolves identity and tenant from the session;
   wrong surface or suspended tenant -> 401/403 before any logic.
2. **Query scoping** — every tenant query embeds `tenantId: ctx.tenant.id`; id
   lookups are scoped `findFirst` (foreign ids -> 404); bulk writes validate or
   filter references against the tenant's own rows.
3. **Composite uniques** — (tenantId, employeeCode/email/name/date/period...)
   make cross-tenant key collisions impossible at the storage layer.
4. **Spoofing guard** — `assertTenantMatch` rejects client-supplied tenant
   identifiers that do not equal the session tenant (403 TENANT_MISMATCH).
5. **(Production) PostgreSQL RLS** — `USING (tenant_id = current_setting('app.tenant_id')::text)`
   policies as a database-level backstop (DATABASE_DESIGN.md).

## 6. Production Subdomain Architecture

- **DNS**: wildcard record `*.meridianhr.io` -> load balancer / Caddy. The apex
  (`meridianhr.io`) serves marketing + login; each tenant workspace resolves as
  `{tenant}.meridianhr.io`.
- **TLS**: wildcard certificate `*.meridianhr.io`, provisioned and renewed
  automatically by Caddy (or certbot + Nginx). Custom domains use per-host
  certificates (Caddy handles issuance via ACME automatically).
- **Resolution middleware** (Next.js `middleware.ts`, replaces hash routing):

```ts
// middleware.ts — resolve tenant from hostname, keep API auth session-based
import { NextRequest, NextResponse } from "next/server"

const RESERVED = new Set(["www", "app", "admin", "api", "auth", "meridianhr"])

export function middleware(req: NextRequest) {
  const host = (req.headers.get("x-forwarded-host") || req.headers.get("host") || "")
    .split(":")[0].toLowerCase()
  const sub = host.endsWith(".meridianhr.io") ? host.slice(0, -".meridianhr.io".length) : null

  const res = NextResponse.next()
  if (sub && !RESERVED.has(sub)) {
    // rewrite the SPA to the tenant surface; the API still derives tenantId
    // ONLY from the session user record (see SECURITY.md / API_SPECIFICATION.md)
    res.headers.set("x-tenant-slug", sub)
    if (req.nextUrl.pathname === "/") {
      return NextResponse.rewrite(new URL("/#app", req.url))
    }
  }
  return res
}
```

  Note: `x-tenant-slug` is used purely for UX (pre-filling the workspace on the
  login view). The API continues to ignore it for authorization —
  `assertTenantMatch` compares any client-claimed slug with the session tenant,
  so a forged host header cannot grant access to another workspace.
- **Routing map**: apex hosts the marketing page + platform console (platform
  console can additionally be locked to an internal host or VPN); tenant hosts
  render the tenant HRMS surface directly (`app` root instead of `#/app`).
- **Custom domain path**: tenant adds `CNAME {custom-domain} -> tenants.meridianhr.io`;
  admin records the domain on the Tenant row; TLS issued per-domain by Caddy;
  middleware matches host against `Tenant.customDomain` with the same
  session-based authorization (no trust in the hostname itself).

## 7. Operational Notes

- **Suspend = kill switch**: suspending a tenant deletes its sessions
  immediately; combined with getAuth's status check, access ends within one
  request.
- **Per-tenant config**: branding and workspace settings live on the Tenant /
  TenantSetting rows; the SPA renders `branding.logoText` in shells, so white-
  labeling requires no per-tenant deployments.
- **Plan limits**: employee-count ceilings are enforced when assigning plans
  (409 when the tenant exceeds the cap) and can be surfaced in the tenant UI via
  the subscription status.
- **Demo data**: the seed provisions acme, technova and northwind through the
  same provisioning logic, which keeps the multi-tenant paths exercised in
  development.
