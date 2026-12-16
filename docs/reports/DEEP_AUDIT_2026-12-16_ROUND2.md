# Deep Audit — WorkZenHR (2026-12-16, Round 2)

**Scope:** full repo — Spring Boot backend, Next.js frontend, PostgreSQL migrations/RLS, Redis usage, Docker/Compose, CI/security workflows, environment contract.
**Method:** source review with targeted scans and scripts; checks run after the fixes. Prior reports (`DEEP_AUDIT_2026-12-16.md`, `SKILL_FRONTEND_AUDIT_2026-12-16.md`) were used as leads and re-checked in code, not trusted.
**Limits:** no live Docker, PostgreSQL, Redis, or cloud run was done here. DB-gated integration tests skip without a database. Numbers below are from the tree at the time of this audit.

## Baseline (measured)

| Area | Count / result |
|---|---|
| Backend Java files | 1,659 main · 290 test |
| Flyway migrations | 47 (V1–V47) |
| Schema | 112 tables · 112 RLS enabled · 105 FORCE · 7 global tables without `tenant_id` · 220 indexes · 207 `CHECK` constraints |
| Frontend | 551 `src` TS/TSX files · 36 test files · 767 tests (766 pass, 1 skip) |
| Backend targeted tests | `PlatformActorResolverTest`, `GlobalSearch*`, `PlatformAdminReadServicesTest` → BUILD SUCCESS |
| Frontend checks | `tsc --noEmit` clean · `eslint .` clean · `bun test` 766 pass / 1 skip |
| YAML parse | `ci.yml`, `security.yml`, `docker-compose.yml` parse clean |

## Fixes applied in this pass (verified by the checks above)

| # | Area | Change |
|---|---|---|
| 1 | Backend security | `PlatformActorResolver.requirePlatformUser` now rejects `mustChangePassword` sessions (same gate as `CurrentUserProviderImpl`), closing the temp-password platform bypass. |
| 2 | Backend security | `GlobalSearchServiceImpl` now gates announcements on `announcements:read` and documents on `documents:read_all`; previously both returned tenant rows to every signed-in user. |
| 3 | Backend runtime | `application.yml`: explicit env-tunable Hikari pool (`maximum-pool-size`, `minimum-idle`, 5s connection timeout, 20m max lifetime) and Redis command/connect timeouts (2s). |
| 4 | Frontend | `client-api.client.ts`: `readCookie` wraps `decodeURIComponent` in try/catch so a malformed CSRF cookie cannot throw `URIError` on every request. |
| 5 | Frontend | `/pricing` server fetch gets `AbortSignal.timeout(5s)`; a hung backend no longer blocks ISR. |
| 6 | Frontend | CSP `connect-src` now allows `https://cloudflareinsights.com` (script was already allowed; its beacon was blocked). Comment now states Caddyfile leaves CSP to Next headers. |
| 7 | Frontend | `NotificationBell`: only same-origin paths (`/` but not `//`) are navigated; `markRead` rejection is caught. |
| 8 | Frontend | `use-claims-tab`: deep-link `claim` param is `encodeURIComponent`-encoded before it enters the API path. |
| 9 | Frontend | Offers, preboarding, and contractor portal pages scrub `?t=` / `?token=` with `history.replaceState` after reading the token. |
| 10 | CI | `ci.yml`: `permissions: contents: read`, `concurrency`, push limited to `main`, frontend lint step, Maven cache, job timeouts, workflow dispatch. |
| 11 | CI security | `security.yml`: NVD key passed with `-DnvdApiKeyEnvironmentVariable=NVD_API_KEY` instead of `-DnvdApiKey="$NVD_API_KEY"` on argv. |
| 12 | Docker | Compose: frontend build arg `NEXT_PUBLIC_BASE_DOMAIN` is required (matches backend suffix), frontend waits for backend `service_healthy`, backend gets all `WORKZENHR_MAIL_*` vars, Redis runs with AOF + `noeviction` + bounded `maxmemory`. |
| 13 | Config docs | `.env.example` documents `REDIS_TIMEOUT`, `REDIS_CONNECT_TIMEOUT`, `DB_POOL_*`, `MANAGEMENT_PORT`, `MANAGEMENT_ADDRESS`, `STORAGE_DRIVER`, `S3_BUCKET`, `S3_REGION`, and the compose build arg use of `NEXT_PUBLIC_BASE_DOMAIN`. |

---

## Remaining findings

### High

**H1 — Redis job-queue stall recovery is dead code across restarts and deploys.**
`JobQueueExecution` creates a random `workerId` per JVM and calls `queue.recoverStalled(workerId)` once in the constructor. `RedisJobQueue.recoverStalled` only reads `workzenhr:jobs:processing:<thisWorkerId>`, which is always empty for a new process. `stallTimeout` is not used by recovery at all (only as payload TTL). Jobs stranded in an old worker's processing list stay there forever.
*Fix:* store a claim timestamp (or per-worker heartbeat key with TTL). Run recovery on a schedule: scan `processing:*`, requeue entries older than `stallTimeout`, and never steal from a live heartbeat. Add a test with two worker ids.

**H2 — RLS transaction fallback is fail-open (platform `BYPASSRLS`).**
`TenantScopedTransactionManager.resolveBinding()` returns the platform binding (owner role, BYPASSRLS) whenever no session, host tenant, or machine tenant is present. Any HTTP path or background job that loses context silently runs unscoped. Explicit predicates currently mask this, but there is no second line of defence.
*Fix:* fail closed when a servlet request is active (`RequestContextHolder`) and no tenant/session is bound. Give trusted system work an explicit opt-in binding (for example a `SystemTransactionScope` marker with an audit log) instead of a default fallback. Keep platform sessions explicit.

**H3 — Business dates depend on server timezone.**
31 `LocalDate.now()` and 105 `LocalDateTime.now()` call sites exist in main code; only 9 `ZoneId.of` sites. Production runs on ECS (UTC) with no `TZ`, so expense windows, report filters, defaults, and similar logic use UTC instead of the tenant zone. DB sessions also do not pin a JDBC timezone, and schema mixes `now()` with varchar date columns.
*Fix:* pin `TZ` and `hibernate.jdbc.time_zone` for consistency; inject a tenant-aware `Clock`/`ZoneId` into business-date services (attendance already does this); route the remaining `.now()` business logic through it. Migrate date-ish columns to `date`/`timestamptz` in a later migration.

**H4 — Payroll compute N+1 queries.**
`PayrollRunComputeAssembler.ytdFor` runs `payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc` (up to 200 rows) per employee inside the compute loop. FBP lookups are per employee inside the same loop, and `ArrearsEnrollmentSupport` has per-row payslip/run/arrears queries. Structures, tax profiles, proofs, paid-run ids, loans and FBP plans are already preloaded, so payslips are the main gap.
*Fix:* one query per run for payslips belonging to `paidRunIds` of the financial year, grouped by `employeeId` in memory; batch FBP allocations and arrears the same way. Verify totals against existing payroll engine tests.

**H5 — Bearer tokens in URL remain at initial load.**
Offers, preboarding, and contractor pages still receive the token in `?t=` (now scrubbed after read). The first request can place it in proxy/CDN access logs and Referer headers; preboarding submits bank/PAN data under that token.
*Fix:* keep `Referrer-Policy` (already set), confirm Caddy/ALB access logs strip query strings, and move to a short-lived single-use exchange that sets an HttpOnly scoped cookie or an in-memory session token.

### Medium

**M1 — Remaining auth hardening items (carried from earlier audits, still visible in code).**
`/api/v1/auth/mfa/setup` has no throttle or password re-check in `AuthController`. Earlier audits also list: contractor portal has only IP throttle, TOTP secrets and webhook HMAC secrets stored in plaintext, login host binding is not fail-closed on apex/unknown hosts, slug-check/workspace lookup and `/auth/verify-email` are unthrottled, password policy is 8 chars letter+digit, and resend-verification returns the raw token when mail is unconfigured. Re-verify each before closing.

**M2 — Redis usage is narrow and not fully robust.**
Only three features use Redis: job queue, login rate limiter, worker execution. There is no cache layer (`@Cacheable`/Caffeine absent), so tenant settings, role/permission resolution, and similar read-mostly data hit Postgres every request.
`LoginRateLimiter.tryAcquireRedis` does `INCR` then `EXPIRE` as two calls. A crash between them leaves a counter with no TTL (permanent throttle for that key). `PublicEndpointRateLimiter` is in-memory per instance, so replicas do not share limits.
*Fix:* make the fixed window atomic (Lua script or `EXPIRE` on every attempt with `SET NX` creation); move public throttling to Redis if replicas > 1; hash IP/email components in Redis keys; add a bounded Caffeine L1 cache for read-mostly tenant config with explicit invalidation. Compose Redis has no password/TLS — add `requirepass` via secret and TLS when outside the compose network.

**M3 — Database optimization opportunities.**
Schema quality is strong: 112/112 tables have RLS, 105 FORCE, 207 CHECKs, 220 indexes, perf indexes in V38. Remaining gaps:
- Global search uses `lower(col) LIKE '%term%'` (employees, announcements, documents, jobs) — no btree index can serve leading-wildcard search. Add `pg_trgm` extension + GIN indexes on the searched columns.
- Soft-delete tables pair unique constraints with `deleted_at` without partial uniqueness in places; a deleted row can still block re-creating the same natural key. Review tenant uniques to partial indexes `WHERE deleted_at IS NULL`.
- High-volume tables (`attendance_record`, biometric raw events, audit logs, sessions) will need retention/partitioning at scale. Session and biometric purge jobs exist; confirm schedules and add DB-level `idle_in_transaction_session_timeout` / `lock_timeout` / `statement_timeout`.
- Date-ish columns stored as `varchar` (earlier audit: 22) break range indexes and timezone math. Migrate forward.
- Set `default_transaction_isolation` expectations explicitly if any service relies on repeatable reads; otherwise document read-committed.

**M4 — Frontend.**
- 70 `text-warning` class usages on plain backgrounds; the light token has low contrast. Move text uses to `text-warning-foreground` or darken `--warning`.
- Dialog guard coverage is improving (54 files use `FormDialog`; 70 files still reference `DialogContent`). Continue migrating destructive/long forms.
- `searchable-select.tsx` has `onChange: (value: any) => void`; type it as `string | number | (string | number)[]` or generic.
- CSP still needs `script-src 'unsafe-inline'`; nonce-based CSP is the path to remove it.
- Verify font preload in the production manifest after rebuild; earlier report found an empty manifest.
- Marketing hero LCP is JS-gated (`opacity: 0` until hydration). Render the `<h1>` visible in SSR and animate only supporting elements.
- Cross-tab logout/account switch leaves stale React Query caches in other tabs; add `BroadcastChannel` invalidation.
- `hr-logic.ts` unused exports and other dead helpers remain refactor traps.

**M5 — CI / Docker / DevOps.**
- GitHub Actions are pinned by tags, not commit SHAs. Pin to SHAs (Dependabot can update them).
- Docker base images float (`postgres:16-alpine`, `redis:7-alpine`, `caddy:2-alpine`, `oven/bun:1`, `maven:3.9-eclipse-temurin-25`, `eclipse-temurin:25-jre-alpine`, `node:22-alpine`). Pin digests for reproducible, scanned images.
- `.github/dependabot.yml` mentions `codeql.yml`, but no such workflow exists. Add CodeQL or remove the claim.
- `apk upgrade` in both Dockerfiles makes runtime images non-reproducible; move base updates to periodic image refreshes.
- OWASP dependency-check plugin is invoked unpinned in CI (`org.owasp:dependency-check-maven:check`); pin the version in `pom.xml` plugin management and set suppression expiry dates.
- Maven wrapper lacks `distributionSha256Sum`.
- Compose path: add `logging` (json-file max-size/rotation), resource limits, Postgres tuning/backups, Caddy healthcheck, and Redis auth for non-local deployments.
- ECS runs 1 task each for `workzenhr-core-java` and `workzenhr-web`; that is a single point of failure. Run ≥2 tasks behind the ALB, with the Redis job queue already safe for multi-replica claims.
- Add coverage gates and a Playwright smoke run for the login → dashboard path.

**M6 — Backend platform / supply chain.**
- Spring Boot 3.5.16 is EOL on the OSS line. Two Spring Framework 6.2 CVEs are suppressed in `.trivyignore` because the fix is Framework 7 / Boot 4. Plan the Boot 4 migration.
- `backend/cp.txt` is tracked, stale, and contains local machine paths — delete it.
- No Micrometer registry: `/actuator` exposes only health/info. Add `micrometer-registry-prometheus` on the management port and scrape it; add latency histograms for HTTP, Hikari, Redis, and job-queue depth.
- Structured JSON logs with request/correlation id are not configured globally; worker logs carry correlation ids, but HTTP request logs should too.
- `spring.threads.virtual.enabled=true` (Java 25, Boot 3.5) is a good candidate for Tomcat request threads; benchmark before enabling, especially around `ThreadLocal` tenant/session holders (they still work with virtual threads, but pinned-carrier risks come from synchronized blocks).
- `exceljs` transitives (`glob@7`, `uuid@8`) are moderate and below the CI gate; `swagger-ui` bundled DOMPurify CVE is suppressed and Swagger is disabled in prod — keep expiry notes.

### Low

- `PlatformActorResolver` duplicated role-rank logic with `CurrentUserProviderImpl`; consider one shared helper.
- `GlobalSearchServiceImpl` fetches permissions per call through `currentUserProvider.currentTenantUser()`; cache per request if called often.
- Compose frontend healthcheck uses Node `fetch('/')`; fine, but check `/api/health`-style endpoint or `/robots.txt` for lighter probes.
- Confirm `.dockerignore` excludes `.next`, `node_modules`, `tests`, `tsconfig.tsbuildinfo` before final image builds.
- `ReadOnly`/`Pageable` caps: earlier reports note silent truncation (recruitment 100, leave approvals 50, employee picker 200 cap). Return `hasMore`/total and expose pagination.

---

## Priority plan

1. **P0 (security/availability):** H1 queue recovery; H2 fail-closed RLS fallback; M1 auth hardening (`mfa/setup` throttle + re-auth first); rotate/encrypt TOTP and webhook secrets.
2. **P1 (correctness/perf):** H3 timezone pinning + tenant clock; H4 payroll YTD batching; M2 atomic Redis limiter + Caffeine cache; M3 `pg_trgm` search indexes and timeout settings.
3. **P2 (delivery):** M5 SHA-pinned Actions, image digests, add Prometheus metrics, remove `cp.txt`, multi-task ECS, compose logging/backups; M4 remaining contrast/Dialog/CSP/LCP fixes.
4. **P3 (platform):** Boot 4 / Framework 7 migration; partition/retention for high-volume tables; nonce CSP; coverage + e2e gates.

## Check status

- Ran: frontend `tsc --noEmit`, `eslint .`, `bun test` (766 pass, 1 skip, 0 fail); backend targeted Maven tests (BUILD SUCCESS); YAML parse for both workflows and compose.
- Not run: full backend `./mvnw test`, DB-backed integration tests (no disposable Postgres), Docker Compose build/up, live Redis/Neon checks, browser/visual checks of frontend changes (not viewed in a browser).
