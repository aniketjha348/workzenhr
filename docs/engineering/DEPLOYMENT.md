# DEPLOYMENT — WorkZenHR

> Two realities, kept separate throughout:
> **LOCAL-NOW** = what the files in this repo actually do today
> (2026-12-09 grounding, Wave C). **PRODUCTION-TARGET** = master-prompt
> §17/§20-Phase-8 design that does **not** exist yet. Anything marked
> TARGET must not be quoted as a live capability.
>
> Stack anchors: Java 25 + Spring Boot **3.5.16** (`backend/pom.xml`),
> Next.js **16.5.1** / React 19 / Node `>=20 <27` (`frontend/package.json`,
> standalone output), PostgreSQL 16 + Redis 7 (compose images below).
> ⚠ The backend is **partially** implemented as of the Wave C delivery
> check: 20 `@Service` impls exist (auth/employees/leave/attendance) but
> the other 16 business modules are still contract-only, so the full
> context may not serve requests yet (`docs/reports/INTEGRATION_REPORT.md`,
> `docs/TASKS.md`). This file describes how to *build/run what exists*
> locally and what must exist before production.

---

## 1. LOCAL-NOW — running what is in the repo

### 1.1 Prerequisites

| Tool | Version / source |
|---|---|
| JDK | **25** (backend Dockerfile builder: `maven:3.9-eclipse-temurin-25`; Maven wrapper in `backend/`) |
| Node | `>=20 <27` (`frontend/package.json` engines); frontend Docker uses `node:20-alpine` |
| Docker Compose | v2 (`docker compose`) for the full local stack |
| Bun (optional) | README uses `bun install`/`bun run dev` for frontend; npm works identically |

### 1.2 Commands (from `README.md`)

```powershell
# Frontend only (UI/build verification; API calls need the backend)
cd frontend; bun install; bun run dev        # http://localhost:3000

# Backend checks (compile + ArchUnit boundary test — the CURRENT green gate)
cd backend; .\mvnw.cmd test                    # BUILD SUCCESS expected
# Eager startup works as of Wave G (all service impls present). Payroll run computation is
# refused with an explicit 501 until the §3.8H statutory review lands: docs/reports/WAVE_G_REPORT.md
# .\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments=--spring.main.lazy-initialization=true

# Full local stack
cd deploy; docker compose up --build           # frontend + backend + postgres + redis
```

Frontend scripts (`frontend/package.json`): `dev` (next dev -p 3000),
`build` (`next build --webpack`), `start` (standalone server), `lint`,
`typecheck` (`tsc --noEmit`). Backend: Maven wrapper only (no extra scripts).

### 1.3 Docker Compose — ACTUAL file (`deploy/docker-compose.yml`)

| Service | Image / build | Ports | Env wired | Healthcheck / depends |
|---|---|---|---|---|
| `frontend` | build `../frontend` (multi-stage, standalone) | `3000:3000` | `NODE_ENV=production` | `depends_on: backend` (simple) |
| `backend` | build `../backend` (multi-stage `maven:3.9-eclipse-temurin-25` → `eclipse-temurin:25-jre-alpine`, `mvn package -DskipTests`) | `8080:8080` | `DB_URL=jdbc:postgresql://postgres:5432/workzenhr`, `DB_USERNAME=${DB_USERNAME:-workzenhr}`, `DB_PASSWORD=${DB_PASSWORD:-workzenhr}` (⚠ weak local default both sides since Wave C — still never for shared/prod), `REDIS_HOST=redis`, `REDIS_PORT=6379` | waits for postgres+redis `service_healthy` |
| `postgres` | `postgres:16-alpine` | `127.0.0.1:5432:5432` (loopback-bound since Wave C) | `POSTGRES_DB=workzenhr`, `POSTGRES_USER`/`POSTGRES_PASSWORD` mirror the `DB_*` vars (default `workzenhr` — ⚠ local only) | `pg_isready`, 5s/3s×10; volume `postgres-data` |
| `redis` | `redis:7-alpine` | `127.0.0.1:6379:6379` (loopback-bound since Wave C) | — (no password, no auth — local only) | `redis-cli ping`, 5s/3s×10; volume `redis-data` |
| `caddy` | `caddy:2-alpine` (added Wave C) | `80:80` | mounts `./Caddyfile:/etc/caddy/Caddyfile:ro` | `depends_on: frontend, backend` |

**Not in compose (CURRENT gaps):** no worker
service (jobs are a `package-info` placeholder), no S3-compatible storage
(MinIO/localstack), no mail catcher (Mailpit/MailHog), no migration job.
Host ports `5432`/`6379` are now **loopback-bound** (`127.0.0.1:`) and the
DB default password is `workzenhr` on both sides — still **local-only
posture** (no redis auth, weak defaults) and `3000`/`8080`/`80` remain
published, so the backend/frontend are still directly reachable bypassing
nothing in particular. Never reuse this on a reachable network.

### 1.4 Caddy — ACTUAL file (`deploy/Caddyfile`)

Now run **both** ways: a `caddy` service in compose (Wave C: `caddy:2-alpine`,
port `80:80`, mounts `./Caddyfile` read-only) or standalone
(`caddy run --config Caddyfile`). The file's own comment still describes
the standalone usage. Current behaviour:

```caddyfile
{ auto_https disable_redirects }
:80 {
    handle /api/* { reverse_proxy backend:8080 }
    handle      { reverse_proxy frontend:3000 }
}
```

- Listens on `:80` only; **no TLS, no host routing** (same handler for apex,
  admin and tenant hosts — the TARGET host split in §3 is not configured).
- `/api/*` → backend is the one load-bearing rule: the frontend's
  `/api/v1/...` calls land on Spring Boot through the proxy, matching how
  `frontend` talks to `backend` directly inside compose.
- No security headers, no trusted-proxy hardening, no HSTS — all TARGET.

### 1.5 Configuration — ACTUAL env vars read by code today

Backend (`backend/src/main/resources/application.yml`, the only config file):

| Var | Default | Used for |
|---|---|---|
| `PORT` | `8080` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/workzenhr` | datasource URL |
| `DB_USERNAME` | `workzenhr` | datasource user |
| `DB_PASSWORD` | *(empty)* | ⚠ local-only default; set via env everywhere else |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis (password is **not** read today) |

Plus hardcoded behaviour: `spring.jpa.hibernate.ddl-auto: validate`
(schema must already match entities — see §6 migrations), app name
`workzenhr-backend`. Frontend reads `NEXT_PUBLIC_BASE_DOMAIN` at build/
runtime for canonical URLs (see `frontend/src/config/*`), and `NODE_ENV`
in Docker. Production frontend builds require a valid
`NEXT_PUBLIC_BASE_DOMAIN` — production value: `workzenhr.in` (bare apex; the
canonical origin becomes `https://workzenhr.in`) — and fail with an actionable
error when it is missing, non-HTTPS, or contains a path/query/hash. The env
catalogue is the root `.env.example` (§1.5 below).

Provider/storage/mail env names (Razorpay, S3, SMTP…) are **placeholders
for future impls**, inventoried in `INTEGRATIONS.md` — no code reads them
today. Do not set them expecting behaviour.

**`.env.example` now exists at the repo root** (landed during Wave C; it
did not exist at first grounding). It labels every variable
`[CONSUMED]` (read by current code) or `[PLANNED]` (deploy target, no
effect yet), covers frontend `NEXT_PUBLIC_*`, backend `DB_*`/`REDIS_*`/
`PORT`, and deploy targets (`APEX_DOMAIN`, `ADMIN_HOST`, `TENANT_SUFFIX`)
— including a recorded divergence: the frontend's canonical platform host
label is `platform.` (`host-topology.ts`), not the prompt's `admin.` —
Phase 1 must pick one label (§3). It *deliberately omits* provider/mail/
storage variables until their adapters land. ⚠ `D:\workzenhr\.gitignore`
still ignores `.env.*` **without** a `!.env.example` exception (verified
at delivery) and there is still **no git repository in this root** — fix
the exception when initialising git, or the example file won't be committed.

---

## 2. Images — ACTUAL Dockerfiles

| Image | Stages | Notes / gaps |
|---|---|---|
| `backend/Dockerfile` | `maven:3.9-eclipse-temurin-25` builder (`dependency:go-offline`, `mvn -q package -DskipTests`) → `eclipse-temurin:25-jre-alpine`, runs `java -jar app.jar`, `EXPOSE 8080` | ⚠ **Tests are skipped in the image build** — CI must run `mvn test` separately or a broken context ships. No non-root `USER`, no JRE hardening yet (TARGET) |
| `frontend/Dockerfile` | `node:20-alpine` deps (`npm install`) → builder (`npm run build`) → runner (standalone output + `public/`), `CMD node server.js`, `EXPOSE 3000`; `NODE_ENV=production` | Deps stage copies only `package.json` before install (lockfile reproducibility gap — adopt `npm ci` with a committed lockfile as TARGET); `next.config.ts` uses `output: "standalone"` |

Build context notes: compose builds from repo-relative paths
(`../frontend`, `../backend`) — run compose from `deploy/` as documented.

---

## 3. PRODUCTION-TARGET — DNS, domains & TLS (master §1.4/§17)

**None of this exists yet** (Caddy is `:80`-only today, §1.4). Design:

| Hostname | Purpose | Routing |
|---|---|---|
| `{baseDomain}` (apex, env-configured — never hardcode `example.com`) | Public marketing site + `/api/v1/public`, signup/login entry | → frontend; `/api/v1/public/*` → backend |
| `admin.{baseDomain}` ⚠ | Platform admin console | → frontend admin shell; `/api/v1/platform/*` → backend; platform session only |
| `platform.{baseDomain}` ⚠ | *(frontend's current canonical label)* | ⚠ **Known divergence (recorded in `.env.example`):** copied frontend host-topology uses `PLATFORM_LABELS={"platform"}` with no `admin` alias, while the prompt names `admin.`. Phase 1 must pick ONE label and align frontend, backend, DNS, TLS and env — until then prefer the frontend's `platform.` label |
| `*.{baseDomain}` (wildcard) | Tenant workspaces (`{slug}.`) | → frontend tenant shell; `/api/v1/tenant/*`, `/api/v1/auth/*` → backend with **host-derived tenant context** |
| Custom tenant domains (`hr.company.com`) | Per-tenant vanity domains | Verification (ownership challenge) → activation → cert provisioning → canonical-host selection; safe removal — lifecycle TODO (data model anticipated, flow not built) |

- **DNS:** apex A/AAAA + `admin` record + wildcard `*.{baseDomain}` to the
  same ingress; custom-domain CNAMEs per tenant after ownership proof.
- **TLS:** wildcard certificate for `*.{baseDomain}` (+ apex SAN) with
  automated issuance/renewal (Caddy/ACME or cloud ACM); per-custom-domain
  certs provisioned at activation, renewal monitored — expiry is a
  pay-stopping incident, alert on it.
- **Ingress rules:** preserve original Host only via trusted-proxy config;
  validate/canonicalise (case, trailing dot, port, IDN/punycode); reject
  unknown/malformed hosts; canonical redirects apex↔admin↔tenant; no
  open redirects; host-only cookies per surface (§`SECURITY.md` §2).
  Platform APIs must not resolve on tenant/apex hosts and vice-versa.
- **Caddy TARGET shape:** named-host blocks per surface above, automatic
  HTTPS, security headers at the edge, `/api/*` split by host group,
  request-size limits for uploads, and proxy-header trust limited to the
  compose/ingress network. Tenant resolution itself happens in the backend
  (§`SECURITY.md` §5), Caddy only routes.

---

## 4. PRODUCTION-TARGET — CI/CD pipeline & quality gates

**CURRENT: no CI exists** — no `.github/workflows`, no pipeline files of
any kind in the repo, and no git repo to attach one to. The pipeline below
is the required design (master §15/§17/§20 Phase 8), to be built when the
repo is initialised and service impls make integration stages meaningful.

| Stage | Gate (fail = stop) | CURRENT evidence level |
|---|---|---|
| 1. PR checks — backend | `mvn test` (compile + ArchUnit + unit tests), migration validation against ephemeral Postgres 16 | **Executed 2026-12-09 (Wave C delivery): BUILD SUCCESS, 215 tests run, 0 failures** (JDK 25.0.5; ArchUnit Java-25 ASM warnings noted in `SECURITY.md` §9). Migration validation still TODO (no migration tool yet, §6) |
| 2. PR checks — frontend | `npm run lint`, `npm run typecheck`, `npm run build` | Green at Wave-A copy time (session logs); re-verify in CI per change |
| 3. Secret & dependency scanning | Secret scan (gitleaks-style) + SCA for Maven/npm + container image scan | ❌ absent |
| 4. Integration tests | Testcontainers Postgres/Redis: tenant resolution, auth flows, cross-tenant matrix (`SECURITY.md` §9), migration apply/rollback drills | ❌ TODO (needs runnable app) |
| 5. Security tests | Cross-tenant API/service/DB/storage/queue suite, upload/sniff, webhook signature fixtures | ❌ TODO |
| 6. Build & publish images | Multi-arch images tagged by commit SHA; **tests run in stage 1, not `-DskipTests` in publish path** (or build once, test the image) | Dockerfiles exist; publish flow absent |
| 7. Staging deploy + smoke | Compose/ingress parity with prod shape (TLS hosts!); smoke: public pages, platform login deny on tenant host, tenant login, one payroll-read path (non-prod data) | ❌ TODO |
| 8. Production release | Manual approval; migrations expand-contract (§6); canary or blue/green at ingress; rollback ready (§7) | ❌ TODO |
| 9. Post-release verification | Health/readiness, structured-log error-rate watch, payroll-job + webhook-failure alerts armed (§8) | ❌ TODO |

Quality-gate doctrine (master §15): never disable/skip/weaken a failing
test to pass CI; fixing the root cause or documenting a genuine
environment blocker are the only options.

---

## 5. Runtime services TARGET (beyond today's compose)

- **Worker:** same backend artefact, worker profile/process (jobs are
  currently a `com.workzenhr.worker` package-info TODO; queue tech =
  Redis-backed port of the TS BullMQ semantics — see `INTEGRATIONS.md`).
  Scale by replicas; per-tenant fairness quotas; DLQ + replay tooling.
- **Storage/mail dev services:** localstack/MinIO + Mailpit in compose for
  parity (TARGET — absent today, §1.3).
- **Secrets injection (TARGET):** local = untracked `.env` via compose
  `env_file`; production = secrets manager / orchestrator secret store
  mounted as env or files. Never bake secrets into images or commit them;
  rotation runbooks per `SECURITY.md` §6/§10. DB creds: app role for
  runtime, separate migration role (§6).

---

## 6. Database migrations — baseline landed (Wave E)

**CURRENT (Wave E, verified):** `pom.xml` has `flyway-core` +
`flyway-database-postgresql`; `backend/src/main/resources/db/migration/V1__baseline.sql`
holds the reviewed baseline (67 tables, 52 indexes, 3 FKs) generated from the
entity mappings. Spring Boot applies it at startup before the
`EntityManagerFactory` is built, then `ddl-auto: validate` asserts the mappings
match it. A drift guard (`SchemaBaselineTest#baselineCoversEveryEntityTable`)
fails the build when an entity is added without a migration, and the opt-in
`SchemaMigrationVerificationTest` (Flyway + validate against a throwaway
PostgreSQL 16) is the live-schema proof. The former naming/id blockers are
settled in `docs/architecture/ARCHITECTURE.md` §6 (ADR-003: Java snake_case
names on a fresh database; ADR-004: opaque UUID string ids).

Still open, and SQL-only (forward migrations from V2):

1. **Migration-only constraints:** partial unique indexes (soft-delete
   scopes, e.g. `TenantRole` name, salary-component key, challan serial)
   cannot be expressed via JPA annotations — they need SQL migrations.

**TARGET strategy:**

- Flyway is the chosen tool (decided in Wave E): migrations live in
  `backend/src/main/resources/db/migration`, applied by the migration role
  in CI (stage-1 validation) and at deploy before/with the app switch. App
  startup applies them too today, which is fine while one role owns the
  database; split runtime vs migrator before production.
- **Expand → migrate → contract:** additive schema first, backfill,
  dual-read/write if needed, drop in a later release — so the previous
  image remains rollback-compatible (§7).
- Tenant tables: `tenant_id` NOT NULL + tenant-scoped uniques/indexes;
  composite FKs where practical; **RLS policies** + transaction-local
  tenant context (defence-in-depth layer, §`SECURITY.md` §5) delivered as
  migrations with the database roles split (runtime vs migrator).
- Money stays exact-decimal; effective-dated/versioned tables for policies,
  components, statutory rule packs (schema anticipates; rule-pack content
  + CA verification are payroll workstream, not migrations' concern).
- Rollback of a *bad* migration = forward-fix migration (never edit an
  applied migration; never `ddl-auto: update` in production).

---

## 7. Backup / restore & rollback runbooks (TARGET outlines)

**CURRENT: nothing exists** — no backup scripts, schedules, or drills.
Restore *drills* are a Phase-8 acceptance item. Outlines to implement:

### 7.1 Backup outline

1. PostgreSQL: scheduled encrypted base backups + WAL archiving for
   point-in-time recovery where the host supports it; retain per policy
   (decide RPO/retention numbers with the business — **not yet decided**,
   do not quote invented figures).
2. Object storage: versioned private bucket, lifecycle rules for
   document retention classes (legal holds override lifecycle).
3. Redis: persistence is *not* a backup strategy — Redis holds
   cache/queue/session-adjacent state; source of truth is Postgres +
   durable job/inbox rows (TARGET outbox, §`API_SPECIFICATION.md` §2.4).
4. Off-site copy + encryption keys managed separately from DB host;
   backup-success alerting (a silent backup failure = no backup).

### 7.2 Restore outline (drill quarterly, evidence in `TASKS.md`)

1. Provision clean Postgres 16 at target size; restore base backup + replay
   WAL to chosen timestamp; run migration validation.
2. Point a staging backend (app + migration roles) at restored DB; run
   smoke suite + migration checks, verify RLS tenant isolation spot-checks.
3. Restore object-storage bucket snapshot/version view; verify a sample of
   tenant-prefixed keys + signed-URL flow.
4. Cut DNS/ingress over only after verification; announce window if
   tenant-visible. Record actual RPO/RTO achieved vs target each drill.

### 7.3 Rollback outline

- **App:** redeploy previous image SHA (images immutable, tagged by commit
  — §4 stage 6); feature flags / platform maintenance mode for tenant-safe
  pauses (platform settings already contract `features`/`maintenance`).
- **Data:** expand-contract migrations (§6) keep old code working; if a
  contract-step migration already ran, rollback = forward-fix, not
  downgrade. Last-resort DB restore (§7.2) loses post-backup writes —
  decision by incident commander, payroll finalised data never silently
  rewritten by a rollback (corrections via payroll workflows only).
- **Config:** env/secret changes rolled back in the secret store;
  platform settings (`baseDomain`!) changes are routing-critical — treat
  with change-control (a malformed `baseDomain` silently breaks all
  tenant routing, `platform-admin.md`).

---

## 8. Observability (master §16) — CURRENT vs TARGET

| Item | CURRENT | TARGET |
|---|---|---|
| Logs | Boot defaults only (no logging config in `application.yml`); unhandled exceptions logged by Wave-C `GlobalExceptionHandler` with fixed client message | Structured JSON: correlation id, actor, tenant, module, operation; redaction rules per `SECURITY.md` §8 |
| Health/readiness | ✅ **Actuator on a separate management port** (2026-12-12): `GET :8081/actuator/health/{liveness,readiness}`; only `health` + `info` are exposed (`metrics`/`env`/`heapdump` → 404), details hidden. Readiness = `readinessState` + `db`; liveness = `readinessState` only, so a DB outage does not restart a healthy JVM. Redis excluded from health (an outage there must not drain every pod). Compose publishes the port on loopback only and healthchecks readiness. Test profile binds port 0. | Prometheus scraping (`micrometer-registry-prometheus` is **not** in the build yet — `/actuator/metrics` would be HTTP-only JSON), alerting on the pinned alerts above |
| Metrics/traces | ❌ none | API latency/error-rate, queue depth/failures, DB pool, tenant usage, payroll job duration, email/payment-provider status; tracing API→DB→queue→storage→providers |
| Error tracking | ❌ none | Release-versioned, payload-scrubbed error tracking |
| Alerts | ❌ none | Elevated errors, provisioning failures, payroll job failures, payment-webhook failures, queue backlog, **backup failures**, suspected cross-tenant access, TLS expiry, disk/DB size |
| Tenant usage controls | Contracts only (seat enforcement, plan modules) | Metering + soft/hard limits enforced in APIs *and* workers (master §18) |

Compose healthchecks (`pg_isready`, `redis-cli ping`) are **service**
liveness; the backend now has its own readiness probe (separate port, see
the table) that includes the datasource.

**Environment:** `MANAGEMENT_PORT` (default 8081) and `MANAGEMENT_ADDRESS`
(default `0.0.0.0` inside the container) are optional; the compose file
publishes `127.0.0.1:8081` so the probe surface is reachable only from the
host. **Caddy never routes it** — `handle /api/*` and the frontend catch-all
both point at 8080/3000. In Kubernetes, use 8081 for `livenessProbe`/
`readinessProbe` and do not expose it through the Service.

**Supply chain (2026-12-12):** `.github/workflows/security.yml` runs OWASP
Dependency-Check (CVSS ≥ 7 fails) on the effective Maven graph, `bun audit`
on the frontend lockfile, and Trivy (fixable HIGH/CRITICAL fail) plus a
CycloneDX SBOM per image; `.github/workflows/codeql.yml` runs
`security-and-quality` for Java + TS. `.github/dependabot.yml` keeps Maven,
Bun, GitHub Actions and both Docker images patched weekly. The NVD API key is
optional (`NVD_API_KEY` secret) — without it those checks are slower, not broken.

---

## 9. Pre-production blockers (checklist — all must clear before any public deploy)

1. Service implementations exist and `CurrentUserProvider` is the only
   actor source (header placeholders removed) — `SECURITY.md` §0/§2.
2. Host-surface binding + tenant resolution ENFORCED (Wave-C tenant
   foundation completed and wired into filters/controllers).
3. Password-hashing decision recorded + implemented (`SECURITY.md` §3).
4. Duplicate public routes resolved in Wave C (233 mappings, §1.5/API §6);
   route-uniqueness test still TODO.
5. Migration baseline chosen + applied to a clean Postgres (naming + id
   decisions, §6); RLS policies live.
6. CI pipeline (§4) running with stages 1–3 minimum; git repo initialised
   with `.env.example` exception (§1.5; the example file itself now exists).
7. Compose prod-shape: Caddy (or ingress) with TLS + host routing (§3),
   no published DB/Redis ports, real secrets injected (§5).
8. Razorpay verification path decided & implemented before any paid
   subscription is sold (`INTEGRATIONS.md`) — console-gateway prod
   fail-closed behaviour preserved until then.
9. Backup + one restore drill evidenced (§7); rollback rehearsed.
10. Cross-tenant security matrix executed with evidence
    (`SECURITY.md` §9) — Phase 1/8 acceptance, not paperwork.

---

*Grounding: `deploy/docker-compose.yml`, `deploy/Caddyfile`,
`backend/Dockerfile`, `frontend/Dockerfile`, `backend/pom.xml`,
`backend/src/main/resources/application.yml`, `frontend/package.json`,
`README.md`, `docs/TASKS.md`. Secrets: `SECURITY.md` §6. Migrations/RLS
detail: `MULTI_TENANCY.md` + `DATABASE_DESIGN.md` (Wave C companions).*
