# MULTI_TENANCY — Tenant Resolution, Lifecycle and Isolation

Status: **snapshot 2026-12-09.** Foundation code in `com.workzenhr.tenant`
landed during Wave C (parallel agents) and is described as CURRENT where it
exists; everything else is marked TARGET/TODO. Authority: master prompt §5
(non-negotiable), §5.1–§5.4, §6 (provisioning/lifecycle), §1.4 (domain config),
§12 (data). Codebase evidence: `backend/.../tenant/*` (+tests),
`platformadmin/domain/Tenant.java`, `auth` contracts/entities,
`deploy/Caddyfile`, `application.yml`, `docs/modules/{auth,platform-admin,billing}.md`,
`docs/reports/INTEGRATION_REPORT.md`, `docs/TASKS.md`.

**Headline:** tenant *resolution logic* (normalization + fail-closed resolver +
context holder, unit-tested) **exists**; tenant *enforcement end-to-end* does
**not** — there is no DB domain registry, no request filter binding the
context, no host routing in Caddy, no RLS, and REST controllers still accept
`X-Tenant-Id`/`X-Actor-*` header placeholders from the Wave B contracts.
Do not describe host-based isolation as active until §3 items are closed.

---

## 1. Hostname resolution rules

### 1.1 TARGET rules (prompt §5.1 — the contract to implement against)

1. Resolve tenant from the **normalized incoming hostname** via a **server-side
   domain registry** → active tenant + canonical context.
2. **Reject** unknown, unverified, suspended (for tenant routes), or invalid
   host mappings — fail closed.
3. **Admin host isolation:** platform-admin routes resolve **only** on the
   dedicated admin host; tenant routes must not run on the admin host or the
   apex host.
4. **Never** trust browser-supplied `tenant_id`, slug, org id, headers, query
   params, cookies, or path segments as the source of truth.
5. Trust `Forwarded`/`X-Forwarded-Host`/`X-Forwarded-Proto` **only from known
   reverse proxies**; validate canonicalization, IDN/punycode, ports, case,
   trailing dots, malformed hosts. Prevent host-header poisoning, forwarded-host
   spoofing, open redirects, cross-tenant cache leakage.
6. Domain config is environment-driven (apex, admin host, tenant suffix,
   allowed custom domains, canonical URL, cookie policy) — never hardcode
   `example.com` (§1.4). Wildcard DNS `*.{apex}` + wildcard TLS in production.

### 1.2 CURRENT implementation (`com.workzenhr.tenant`, landed Wave C)

| Piece | What it does today |
|---|---|
| `HostnameNormalizer` (pure, no I/O) | Trim + lowercase (`Locale.ROOT`); strip single `:port` (1–65535, digits) and one trailing dot; reject null/blank, whitespace/control chars, `/ \ @ ? # % _` anywhere, bracketed/multiple-colon IP literals, empty labels (`..`, leading dot, double trailing dot), labels >63 chars, host >253 chars, edge hyphens, non-LDH ASCII labels. IDN: `xn--` punycode decoded via `IDN.toUnicode` with round-trip canonical check; raw Unicode NFC-normalized + `IDN.toASCII` validated. Reserved tenant labels: `admin`, `platform`, `www`. Slug shape: `^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$` (3–30 chars) |
| `tenantSlugFromHost(host, suffix[, adminHost])` | Extracts slug only for exactly-one-label subdomains of the suffix; apex itself, `www`, reserved labels, nested subdomains (`foo.bar.…`), foreign suffixes, configured admin host → empty (fail-closed, never throws) |
| `TenantResolver` / `HostTenantResolver` | Order: normalize (raw value never echoed on malformed input) → **admin-host reject** if admin host configured → registry `findByHost(normalized)` → optional slug fallback via suffix → registry `findBySlug` → throw `TenantNotResolvedException` (extends `BusinessException`). Result rebound to the normalized requested host; tenant `status` carried through unchanged |
| `TenantRegistryPort` | Port interface only (`findByHost`, `findBySlug`, Optional-empty on miss, no-throw contract). **No DB-backed implementation exists** (see §1.3) |
| `TenantContext` (record) | Immutable server-derived identity: `tenantId`, `slug` (lowercased), `host` (lowercased), `ZoneId timezone`, `status` (verbatim, e.g. ACTIVE/SUSPENDED/DELETED) + `active()` helper. Deliberately does not reuse any module's Tenant entity |
| `TenantContextHolder` | ThreadLocal bind/get/require/clear. Javadoc documents the hazards: no propagation to child/async/virtual threads (workers must carry context explicitly), pooled threads must `clear()` in `finally`, and the filter + RLS binding are later-wave TODOs |
| Tests (Wave C) | `HostnameNormalizerTest`, `HostTenantResolverTest`, `TenantContextTest`, `TenantContextHolderTest` exist under `backend/src/test/.../tenant/` (normalization/resolution unit scope only — **not** cross-tenant data tests; see §5) |

### 1.3 CURRENT gaps (what is NOT wired yet — read before claiming isolation)

1. **No domain registry table/entity.** There is no `TenantDomain` entity —
   the only domain data is `Tenant.customDomain` + `Tenant.domainVerified`
   on the `tenant` row (platformadmin-owned). `TenantRegistryPort` has no
   production impl; resolution today works only against test fakes. TARGET
   registry shape is sketched in §4.
2. **No request binding.** No servlet filter/interceptor sets
   `TenantContextHolder` from the request host, and no code outside `tenant`
   consumes the resolver at snapshot. Controllers from Wave B still read
   `X-Tenant-Id` / `X-Actor-*` **header placeholders** (41 files) — this is
   the exact pattern §5.1 forbids as authoritative; it must be replaced by
   resolver + `CurrentUserProvider` (contract exists in `auth`, impl pending)
   before any route is exposed.
3. **No host routing at the edge.** `deploy/Caddyfile` is a single `:80`
   block (`/api/*` → backend, else frontend) with `auto_https disable_redirects`;
   no apex/admin/wildcard-tenant/custom-domain hosts, no TLS. `application.yml`
   defines no apex/admin/suffix properties, so `HostTenantResolver`'s
   config (suffix/admin guard) is not yet supplied by deployment config.
4. **Trusted-proxy handling undecided at infra layer.** The resolver takes a
   raw host and explicitly does not trust forwarded headers itself; who strips/
   sets the canonical host (Caddy `trusted_proxies` + header policy) is TARGET
   infra work (§1.1 rule 5) with the deployment deliverable.
5. **Status gate not enforced here.** Resolver carries `status` through;
   ACTIVE-only authentication/writes for suspended/deleted tenants is the
   auth/filter layer's job (later wave, per `TenantContext` javadoc) — TODO.

## 2. Tenant lifecycle

### 2.1 TARGET provisioning flow (prompt §6, summarized)

Visitor signup/trial (marketing) → platform signup record + email verification
→ collect legal/display name, country, timezone, locale, initial admin,
requested slug, billing details → validate slug (format, reserved names,
profanity/abuse, availability) → **atomically** reserve slug/domain (unique
constraint + expiry/recovery) → create tenant + default legal entity/org +
settings + default roles/permissions + baseline policies + owner membership →
idempotent state machine (idempotency key, retries, compensation/rollback,
operator-visible failure reasons) → single-use expiring owner invitation →
owner setup wizard (branding, company, locations, departments, work week,
holidays, leave/shift/payroll/statutory setup, invites) → **activate** only
when provisioning + security checks pass.
Lifecycle thereafter: activate, suspend (scheduled too), cancel, deletion
request with retention/legal-hold checks, soft-delete, restore, eventual
secure purge. Suspended tenants: no authentication, no writes; platform keeps
billing/audit access. Billing (§6): plans/Free–Enterprise entitlements
enforced server-side (API + jobs + UI), trials/grace/proration/dunning,
immutable invoice snapshots, provider-adapter payments (Razorpay optional,
webhook-verified, idempotent, duplicate/out-of-order tolerant).

### 2.2 CURRENT contract status per module (provisioning-relevant)

Service *implementations* are not landed for these flows at snapshot
(interfaces + entities + delegate controllers from Wave B; Wave C slices in
progress per TASKS). "Contract ready" ≠ "works".

| Module | Provisioning/lifecycle surface that exists today | Missing / TODO |
|---|---|---|
| `tenant` (foundation) | hostname→tenant resolution logic (§1.2), `TenantContext`, registry **port** | DB registry impl, request filter, status gate, RLS binding |
| `platformadmin` | `Tenant` entity (`slug` unique, `status` ACTIVE\|SUSPENDED\|DELETED, `custom_domain`, `domain_verified`, timezone, suspended/deleted stamps); `TenantService` contract: list/detail/create/update + `activateTenant` / `suspendTenant` (+revoke sessions) / `deleteTenant` (SUPER_ADMIN, soft-delete+revoke) / `restoreTenant` (SUPER_ADMIN) / `resetTenantAdmin`; `PlatformAuditLog`, settings, dashboard, demo-request contracts | impls; create **delegates to auth provisioning** (cross-module design task, below); session revocation on suspend/delete/reset is an auth operation — not wired |
| `auth` | `TenantUser` (role codes incl. CUSTOM+`customRoleId`, status INVITED\|ACTIVE\|DISABLED, `employee_id` unique link), `TenantRole`, `Session` (PLATFORM\|TENANT), contracts: signup, slug-check, workspace-by-slug, tenant/platform login, `CurrentUserProvider` | `provisionTenant` (tenant + owner TenantUser with temp password, verified-payment attested) is **implementation scope, not ported** (auth module doc §6); TS provisioning ran in a transaction with RLS context — Java equivalent must be designed as one cross-module transaction, not CRUD creates. Hashing (BCrypt vs scrypt) + session mechanism decisions pending; subscription-expiry/suspension/plan gates TODO in contract |
| `billing` | `Plan`, `Subscription` (`tenant_id` unique, TRIAL\|ACTIVE\|PAST_DUE\|CANCELLED), `SubscriptionSnapshot` (immutable terms; reasons incl. PROVISION — created during provisioning per TS), `Payment` (invoice# unique, provider console/razorpay); plan/subscription/payment service contracts | impls; trial-subscription + PROVISION snapshot creation is part of the auth signup flow (cross-module); entitlement/metering enforcement TODO (TASKS Phase 2) |
| `settings` | `TenantAuditLog` (per-mutation audit rows), `TenantStatutoryProfile`; audit-log viewer + settings contracts | impls; TS `Tenant` slice-entity was deleted at integration — settings reads tenant data via tenant foundation in impl phase |
| `employees` (downstream) | employee/org contracts that provisioning defaults (default entity/departments/roles) will seed | impls landing Wave C (TASKS Phase 3); seeding hooks TODO |
| all tenant modules | every tenant-owned entity carries `tenant_id` (§3 checklist DB row) | provisioning must write owner membership + defaults **atomically across modules** — no saga/outbox exists yet (ARCHITECTURE §7 TARGET) |

**Idempotency/activation state machine (§2.1 steps 5–10): TARGET, not built.**
No provisioning job entity, no slug-reservation expiry workflow, no setup-wizard
completion gate in code at snapshot (signup/slug-check are auth *contracts*).
First provisioning slice should land with the tenant/auth/billing impls
(TASKS Phase 1→2), including: slug reserve uniqueness at DB level, compensating
rollback on partial failure, operator-visible failure reasons (platformadmin
contracts), and session revocation hooks on suspend/delete/restore.

## 3. Isolation layers checklist (CURRENT status each)

| Layer | TARGET (§5.2/§5.3) | CURRENT status |
|---|---|---|
| Edge / proxy | Caddy (or ingress) with trusted-proxy policy, wildcard DNS/TLS, host routing apex vs admin vs tenant vs custom; reject unknown hosts | **Not implemented.** Single `:80` Caddyfile, no host blocks (§1.3.3–4) |
| API (tenant resolution) | Server-derived `TenantContext` from normalized host + registry; reject unknown/unverified/suspended; admin host never serves tenant routes | **Partial (logic only).** Normalizer/resolver/context + unit tests landed (§1.2); **not bound to requests**; controllers still use `X-Tenant-Id` header placeholders — non-compliant until replaced |
| API (identity/session) | Platform vs tenant sessions separated (§5.3): host-only cookies, HttpOnly/Secure/SameSite, rotation/expiry/revocation, CSRF; tenant switch via explicit secure flow; session bound to tenant, never replayable cross-host | **Contracts only.** `Session` entity (user_type PLATFORM\|TENANT, `revoked_at`, tenant_id for tenant sessions), `CurrentUserProvider` contract; no impl, no cookie config, mechanism (DB-session vs JWT) undecided |
| Service / repository | Every query tenant-scoped from server context; no unscoped find-by-id for tenant resources; ownership+authorization checked on every read/write/download/export/transition; never trust object id alone | **Not yet enforceable.** Repositories exist (1/entity) and service interfaces state tenant-scoped contracts, but impls are landing (Wave C); `X-Tenant-Id` placeholder sourcing must be removed module by module |
| Database (RLS) | `SET LOCAL app.tenant_id` per transaction + `FORCE ROW LEVEL SECURITY` policies per tenant table; least-privilege app role; migrations role separate; pooled-connection safe | **TARGET only.** No DDL/policies/code (DATABASE_DESIGN §5). Today: `tenant_id` columns + composite uniques are the whole DB story |
| Cache | Tenant-scoped Redis keys (`tenant:{id}:…`), no cross-tenant key collision/poisoning; page/API caches keyed by host+tenant | **Not implemented.** Redis runs in compose; zero Java Redis usage at snapshot |
| Queue / jobs | Payloads carry validated tenant id + actor + correlation + idempotency; worker revalidates tenant status/ownership before side effects; `SET LOCAL` per job tx | **Not implemented.** `worker/` is a placeholder; no queue client/outbox (ARCHITECTURE §7 TARGET) |
| Object storage | Private S3-compatible storage; tenant-prefixed keys; signed URLs issued only after tenant+identity+permission+record checks, short expiry | **Not implemented.** No storage client/dependency; `documents/Document` entity only (metadata row, no object layer) |
| Search / reports / exports | Tenant+permission-scoped queries, allowlisted fields, export audit; aggregations cannot infer other tenants' data | **Contracts only** (`reports` module has no entities/impls); export/download paths must inherit the service-layer rules above |
| Logs / analytics | Logs carry tenant id without leaking sensitive data; no payroll/PII content to analytics | **Minimal.** No structured-logging config yet (ARCHITECTURE §8 TARGET); `GlobalExceptionHandler` logs failures server-side without client leakage |

## 4. Custom domains — TARGET design

CURRENT seed: `Tenant.customDomain` (single nullable string) + `domainVerified`
(boolean) on the tenant row; platformadmin module doc notes TS guards the Java
patch must keep (reject platform-domain subdomains and domains already bound
to another workspace). **That single-field shape is not a registry** and cannot
express verification lifecycle, multiple domains, canonical selection, or
certificate state. No `TenantDomain` entity/table, no verification challenge
flow, no cert provisioning exists.

TARGET (prompt §§1.4, 5.1, 6, 12 — `TenantDomain` in the §12 minimum list):

- **Registry table** (behind `TenantRegistryPort`, tenant-foundation-owned):
  `hostname` (unique, stored **normalized**), `tenant_id`, `kind`
  (SUBDOMAIN | CUSTOM), `verified` + verification method/timestamp,
  `canonical` (exactly one per tenant), `cert_status` (pending|provisioning|
  active|failed) + cert expiry, `status` (pending|active|disabled|removed),
  ownership-challenge token (hashed, expiring), created/updated stamps.
  Write access platform/tenant-owner gated; audit-logged.
- **Activation flow:** owner adds domain → DNS ownership challenge (TXT/CNAME
  per runbook) → server verifies → mark verified → provision TLS cert
  (per-domain cert or SAN automation; wildcard only covers `*.apex`) →
  activate + pick canonical → registry `findByHost` resolves it like a
  subdomain. Unverified domains **never** resolve (§5.1).
- **Safety:** reject domains colliding with apex/admin/reserved labels or
  another tenant's binding (DB unique on normalized hostname is the guard —
  this is also the custom-domain-takeover test surface, §5); removal requires
  re-verification that the domain is no longer needed + canonical fallback to
  the `{slug}.apex` host; canonical redirects only from verified aliases.
- **Resolution integration:** `HostTenantResolver` already checks
  `findByHost(normalized)` before slug fallback — a DB-backed registry impl
  drops in behind the existing port without resolver changes. Tenant status
  gate (suspended/deleted → reject tenant routes) still to be layered by
  auth/filter once the registry returns status.

## 5. Cross-tenant security test matrix (prompt §5.4) — all TODO

Requirement: automated tests proving Tenant A cannot **read, update, delete,
approve, export, download, count, search, or infer** Tenant B data by
manipulating any of the vectors below — at **API, service/repository,
database/RLS, storage, and job layers** (frontend-hiding-only tests are
insufficient). Include IDOR, mass assignment, tenant spoofing, custom-domain
takeover, cache poisoning, RLS bypass, raw SQL, report aggregation, worker
isolation; cover tenant states ACTIVE, SUSPENDED, DELETED, restored, and
domain-unverified. **None of these exist yet** (needs running app + DB —
TASKS Phase 1 TODO). Existing tests cover only unit-level host
normalization/resolution and the kernel (ARCHITECTURE §4.3); the ArchUnit test
is a module-boundary test, not a tenancy test.

| # | Test area (§5.4 vector / layer) | What must be proven | Status |
|---|---|---|---|
| T1 | ID manipulation — entity IDs/UUIDs, file IDs, at API layer | A-session fetching B's employee/payslip/document/etc. by guessed/copied id → 404/403, no data, no existence leak | TODO |
| T2 | ID manipulation — path params, query strings, JSON bodies, pagination cursors (incl. mass assignment: injecting `tenantId`/owner/status fields in bodies) | Server ignores/rejects client tenant fields; scoped queries unaffected; no privilege/status escalation | TODO |
| T3 | Header/cookie spoofing — `X-Tenant-Id`, `X-Actor-*`, session cookies for other tenant/host | Header placeholders removed; foreign-tenant session replayed on A's host rejected; no tenant switch without secure flow | TODO |
| T4 | Hostname attacks — unknown host, malformed host, admin-host-as-tenant, apex-as-tenant, nested subdomain, case/port/trailing-dot/punycode confusion | Resolution rejects (resolver unit tests partly cover normalization — extend to HTTP layer once filter exists) | PARTIAL (unit) / TODO (HTTP) |
| T5 | Forwarded-host spoofing — `X-Forwarded-Host/Proto` from untrusted sources | Only trusted proxies' forwarded values honored; poisoning rejected; no open redirect via host | TODO |
| T6 | Service/repository layer — direct repo/service calls with B ids under A context | Tenant predicate applied in every finder; unscoped find-by-id absent for tenant resources | TODO (needs impls) |
| T7 | Database/RLS layer — raw SQL, missing context, pooled-connection reuse, app-role bypass attempts | `SET LOCAL` + policies return zero B rows; no-context tx fails closed; connection return does not leak prior tenant | TODO (needs baseline + RLS) |
| T8 | Cache layer — key collision/poisoning across tenants (incl. same URL different host) | Keys tenant-scoped; A cannot read/poison B's cached lists/exports | TODO (needs cache impl) |
| T9 | Storage layer — document ids, signed-URL issuance/expiry/replay across tenants | URL minted only after tenant+record+permission checks; B's file id under A → denied; expired URL → denied | TODO (needs storage impl) |
| T10 | Exports & search & reports — export ids, search indexes, aggregate reports/counts | Exports/search/counts/inference scoped to A; small-group suppression where required; export audit written | TODO |
| T11 | Background jobs — job arguments/payloads tampered to B ids; jobs for suspended tenants | Worker revalidates tenant+ownership per job; suspended-tenant jobs cause no side effects; idempotency keys prevent replay duplicates | TODO (needs worker) |
| T12 | Webhooks — payloads for B replayed/ forged against A endpoints; duplicate/out-of-order events | Signature verification + tenant binding + idempotent inbox; no cross-tenant state change | TODO (needs billing/webhook impls) |
| T13 | Custom-domain takeover — claiming B's verified domain, subdomain squatting, unverified-domain resolution | DB uniqueness on normalized hostname; unverified never resolves; platform/reserved domains rejected | TODO (needs registry) |
| T14 | Tenant-state matrix — suspended, deleted, restored, domain-unverified tenants (auth + writes + jobs + sessions) | Suspended: no auth/writes, sessions revoked; deleted: resolution/auth denied, billing/audit access only for platform; restored: clean reactivation; unverified domain: rejected | TODO |
| T15 | Session lifecycle — terminated employee, password reset, suspend/delete revocation promptness; platform↔tenant session crossover | Revocation effective immediately at next request; platform session never yields tenant access and vice versa | TODO (needs auth impls) |
| T16 | Approval/state-transition IDOR — approve/reject/finalize/download B's requests, payroll runs, letters | Every transition re-checks ownership+permission server-side; self-approval rules hold | TODO |

Environment prerequisites for T1–T16: schema baseline + RLS
(`docs/architecture/DATABASE_DESIGN.md` §9/§5), resolver filter + registry (§1.3), auth
impls (§3), and a two-tenant integration fixture. Sequence them with TASKS
Phase 1; a green T4/T6/T7 subset is the minimum gate before any tenant data
route is exposed beyond local development.

## 6. Blockers / next steps (ordered)

1. DB-backed `TenantDomain` registry behind `TenantRegistryPort` (+ schema
   baseline decisions ADR-003/004) — unblocks host resolution against real data.
2. Servlet filter: trusted-host extraction → `HostTenantResolver` →
   `TenantContextHolder` set/clear; ACTIVE-only gate; remove `X-Tenant-Id`
   header sourcing from all controllers in favor of resolver +
   `CurrentUserProvider` impl.
3. Auth foundation impls (hashing + session decisions) incl. platform/tenant
   separation and revocation hooks used by platformadmin lifecycle.
4. RLS baseline (`SET LOCAL`, policies, role split) + T7 raw-SQL/pool tests.
5. Caddy host routing + trusted-proxy header policy + env-driven domain
   config (apex/admin/suffix) in `application.yml`/compose, with the
   deployment doc.
6. Provisioning slice (auth `provisionTenant` + billing trial/snapshot +
   platformadmin create) as one idempotent, compensable workflow (§2.2).
7. Cross-tenant matrix T1–T16 implemented per layer as each surface lands.

Related: `docs/architecture/ARCHITECTURE.md` (ADR-005/006, runtime), 
`docs/architecture/DATABASE_DESIGN.md` §§1,5,9 (tenancy columns, RLS, migration blocker).
