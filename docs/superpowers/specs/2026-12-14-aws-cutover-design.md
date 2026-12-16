# Design: WorkZenHR production cutover — running Node/NestJS app → local Java/Next software

- **Date:** 2026-12-14 (rev 2, after builder check)
- **Status:** Draft for approval
- **Approach chosen:** A (full AWS cutover, verified in parallel, DNS switched last)

## 1. Intent and why

The running app in the `workzenhr` GitHub org must be replaced by the software in this
local repo: a Next.js 16 frontend and a Spring Boot 3.5 (Java 25) backend.
There are **no users or clients yet**, so the old data can be discarded and the old app
does not need a data migration. The production surface (`workzenhr.in`, `api.workzenhr.in`)
and the AWS infrastructure stay; old credentials are reused wherever the new software
has an adapter for them.

## 2. What exists today (verified 2026-12-14)

| Thing | State |
|---|---|
| Cloudflare zone | `workzenhr.in` (id `5cb1ecd47c4babbf2e18ac9b5e76951f`), SSL mode **flexible** |
| DNS | apex + `*.workzenhr.in` → Cloudflare Pages `workzen-web` (proxied); `api.workzenhr.in` → ALB (DNS only) |
| ALB | `workzenhr-alb-442469571.ap-south-1.elb.amazonaws.com`, HTTPS :443, ACM cert `workzenhr.in` + `api.workzenhr.in` (`arn:aws:acm:ap-south-1:040356032709:certificate/7544e07e-eeb6-4410-978f-9fbf5b30ae78`), default → `workzenhr-core-tg` (:3001, health `/health`), `/socket.io/*` → `workzenhr-notify-tg` |
| ECS cluster | `workzenhr` (Fargate): `workzenhr-core` (1 task, rev 48, 512/1024), `workzenhr-notify` (rev 23), `workzenhr-worker` (rev 45), public subnets |
| ECR | `workzenhr/core`, `workzenhr/notify`, `workzenhr/worker` |
| Secrets Manager | `workzenhr/{database-url, platform-database-url, session-secret, notify-token, redis-url, redis-auth-token, edge-relay-secret, razorpay-key-id, razorpay-key-secret, razorpay-webhook-secret, worker-platform-database-url}` |
| Redis | ElastiCache `workzenhr-redis-001`, Redis 7.0.7, `cache.t4g.micro`, **TLS + AUTH** |
| Neon | project `workzenhr` (`cold-silence-26942574`, aws-us-east-2, PG 18) holds the old database |
| GitHub | `workzenhr/{core-server, web, infra, core-worker, core-notify}`; `core-server` main push **auto-deploys to ECS** |

## 3. What the new software needs

Backend (prod profile **refuses to boot** without the first six):

| Env | Value/source |
|---|---|
| `DB_URL` | `jdbc:postgresql://<neon-host>/<db>?sslmode=require` (new) |
| `DB_USERNAME`, `DB_PASSWORD` | new (Neon role, see §9 Phase 1) |
| `WORKZENHR_TENANT_SUFFIX` | `workzenhr.in` |
| `WORKZENHR_TENANT_ADMIN_HOST` | `platform.workzenhr.in` |
| `WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY` | new, base64 32-byte AES key |
| `SPRING_DATA_REDIS_URL` | new secret derived from `workzenhr/redis-url` with logical DB `/1` |
| `STORAGE_DRIVER`, `S3_BUCKET`, `S3_REGION` | `s3`, `workzenhr-storage-040356032709`, `ap-south-1` (reuse old bucket + task role) |
| `PORT`, `MANAGEMENT_PORT` | `3001`, `8081` (keeps existing TG traffic port) |

Frontend: `NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in` **at build time**; no `BACKEND_URL`
needed because the ALB routes `/api/*` itself.

## 4. Goals

- Replace the running code while keeping domain, AWS infra and reusable credentials.
- Old app stays intact and rollback-able until the new one is verified.
- No data migration (no users).

## 5. Non-goals (follow-ups, deliberately not in this cutover)

- Custom tenant domains (`hr.company.com`) with per-domain certs.
- GitHub org repo contents / CI/CD for the new stack.
- Feature-parity audit of every module.

## 6. Anti-goals / failure modes

- **Never push new code to `core-server`/`web` main before cutover** — main push auto-deploys the old pipeline and would break production.
- **Never destroy** the old Neon database, old task-definition revisions, or the Pages project before verification.
- **Never stop** notify/worker before the new stack is verified.

## 7. Constraints

- GitHub access only via `gh`; AWS via `aws` CLI / AWS MCP (root session signed in 2026-12-14); Cloudflare via MCP.
- ECR tags are immutable.
- Next standalone needs a Node runtime (Cloudflare Pages cannot host it as-is).
- ECS Fargate task storage is ephemeral.
- Flyway `V2__tenant_rls.sql` needs a table-owner role with `CREATEROLE`, and sets `BYPASSRLS` on `workzenhr_platform` (superuser-only in plain PostgreSQL — **must be proven on Neon**, see §9 Phase 0).

## 8. Approaches considered

- **A. Full AWS cutover (chosen):** new backend + frontend run on ECS, ALB routes by host/path, Cloudflare keeps DNS, old stack kept for rollback.
- **B. Cloudflare Workers + OpenNext for web:** rejected — Next 16.5 with `cacheComponents` is not a safe bet for adapter compatibility.
- **C. Direct in-place swap without a parallel window:** rejected — no clean rollback or pre-DNS verification.

## 9. The design

### Phase 0 — local verification (go/no-go)

1. `backend\mvnw.cmd test`.
2. `frontend: bun install && bun run typecheck && bun run build`.
3. Flyway chain proof on a **throwaway Neon database** (same project, deleted afterwards):
   `V1..V43` must apply as the Neon owner role. If `ALTER ROLE ... BYPASSRLS` is rejected
   (expected on stock PostgreSQL, possible on Neon), fallback: migrate on a local Docker
   Postgres where we own the superuser, then `pg_dump --no-owner` schema into Neon and
   create the two NOLOGIN roles + grants manually. Decide by evidence, not assumption.
4. Optional compose smoke (`deploy/docker-compose.yml`) with a local `.env`.

All green before touching production. (Local Node is v27 alpha, outside the frontend's
`>=20 <27` engine range; the Docker build uses `node:20-alpine`, so a local-only failure
is noted, not a blocker.)

### Phase 1 — database and credentials

1. In Neon project `workzenhr`, create a dedicated database (e.g. `workzenhr_java`);
   old database untouched.
2. `DB_USERNAME`: the Neon owner-grade role for this cutover (the old stack used the
   owner-grade `platform-database-url` for the same Flyway/RLS duties; least-privilege
   split migrator/runtime is a follow-up). *Builder call.*
3. New Secrets Manager secrets: `workzenhr/java-db-url`, `workzenhr/java-db-username`,
   `workzenhr/java-db-password`, `workzenhr/custom-fields-encryption-key`,
   `workzenhr/java-redis-url` (copy of `redis-url`, logical DB `/1` so the new scheduler
   and the still-running old BullMQ worker cannot share keys). Old secrets untouched.
4. Initial platform operator: one-off SQL insert into `platform_user`
   (`SUPER_ADMIN`, BCrypt strength 12 hash generated off-line), then forced password
   change on first login. No bootstrap endpoint is added. *Builder call; credentials come
   from you.*

### Phase 2 — images (no GitHub involvement)

0. Implement `S3DocumentStorageService` (AWS SDK v2: put/get/delete + presigned GET)
   behind `STORAGE_DRIVER=s3|local`, with unit tests; local driver stays the default.
1. `docker build` backend → `workzenhr/core:java-2026-12-14-1`.
2. `docker build` frontend with `NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in` → new ECR repo
   `workzenhr/web:java-2026-12-14-1`.

### Phase 3 — backend on ECS

1. Register a new `workzenhr-core` task-definition revision (new image, env/secrets above,
   awslogs `/ecs/workzenhr-core`, container health check on `:8081/actuator/health/readiness`,
   CPU/mem raised to 1024/2048 for Spring).
2. Target group `workzenhr-core-tg`: health check → port 8081, path `/actuator/health/readiness`;
   ECS security group must allow ALB SG → 8081.
3. Update `workzenhr-core` service (rolling deploy; circuit breaker auto-rollback is already on).
4. Verify: Flyway applied (logs), TG healthy, `https://api.workzenhr.in` API responds,
   platform login works with the bootstrapped operator. Old revision `workzenhr-core:48`
   remains for rollback.

### Phase 4 — frontend on ECS + edge

1. New ACM certificate for `workzenhr.in` + `*.workzenhr.in` (DNS-validated through
   Cloudflare), attached to the ALB listener alongside the existing cert. This covers
   `www`, `platform`, `api` and tenant subdomains.
2. New ECR repo `workzenhr/web`; new target group `workzenhr-web-tg` (:3000, health `/`);
   new ECS service `workzenhr-web` (same cluster/subnets/SG).
3. ALB :443 rules: `/api/*` → core TG; `/socket.io/*` → notify TG (unchanged); **default**
   → web TG (the Next app decides marketing/platform/tenant surface from Host). `api` host
   keeps core as its default via a host rule.
4. Verify through the ALB with `Host:` headers before any DNS change.

### Phase 5 — DNS switch

1. Set zone SSL mode to **Full (strict)** (the new cert covers every proxied host).
2. Point apex, `www`, `platform` and `*.workzenhr.in` → ALB (proxied); keep `api.workzenhr.in`
   on the ALB record as-is.
3. Verify marketing page, login, tenant workspace creation, platform console; watch ALB 5xx
   and ECS logs for 30–60 min.

### Phase 6 — decommission and repo sync

1. Scale `notify` and `worker` to 0 (keep task definitions).
2. Keep the Pages project and old task revisions for a few days as rollback.
3. After a stable window: delete old DB/secrets/Pages and sync the GitHub org repos
   (separate approval; disable old workflows before replacing code).

## 10. Rollback

- DNS records back to `workzen-web.pages.dev`; SSL mode back to **flexible** (Pages origin).
- `workzenhr-core` service back to revision 48; notify/worker back to 1.
- Old Neon DB and Pages project untouched.
- Target: rollback in ~5–10 minutes.

## 11. Verification checklist

- [ ] Local backend tests and frontend build green
- [ ] Flyway chain applies on a throwaway Neon DB (or documented fallback proven)
- [ ] New backend boots, TG health check 200
- [ ] `api.workzenhr.in` responds
- [ ] `workzenhr.in` loads marketing/login; `platform.workzenhr.in` platform login works
- [ ] Tenant workspace creation works on a `{slug}.workzenhr.in` host
- [ ] ECS/ALB logs clean for 30–60 min
- [ ] Rollback path exercised once (task-def revert + DNS revert documented)

## 12. Calls I made (check these while reading)

1. Neon owner-grade role for Flyway + runtime in this cutover; RLS role split is a follow-up.
2. Redis logical DB `/1` for the new app during the parallel window.
3. New wildcard ACM cert and moving **all** hosts (apex, www, platform, tenant wildcard) to
   the new ALB-fronted app at DNS switch; Pages stays only for rollback.
4. Keep Cloudflare proxied with Full (strict).
5. Initial `SUPER_ADMIN` created by one-off SQL insert, no bootstrap endpoint.

## 13. Decisions (resolved 2026-12-14)

1. **Initial platform admin** — email `aniketjha348@gmail.com`; a strong random temporary
   password is generated by the builder and must be rotated right after first login.
2. **Documents** — S3 via a new `S3DocumentStorageService` in the backend (AWS SDK v2),
   reusing bucket `workzenhr-storage-040356032709` and the existing ECS task role.
3. **GitHub repos** — untouched until after cutover (main push auto-deploys the old pipeline).
