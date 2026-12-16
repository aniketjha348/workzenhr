# Deep Audit — WorkZenHR (2026-12-16, Round 3)

**Scope:** whole repo — Spring Boot backend (20 modules + platform), Next.js 16 frontend, Flyway/RLS schema, Redis usage, Docker/Compose/Caddy, CI/security workflows, env contract.
**Method:** read the code and the uncommitted Round-2 work, re-ran every check from scratch, then targeted scans (full-table scans, N+1, unsafe numeric/date usage, missing route parity, secrets, RLS coverage). Prior reports were used only as leads and re-verified in code.
**Limits:** no live PostgreSQL/Redis/Docker/cloud run here. DB-backed integration tests skip without a database (59 skipped). Nothing was viewed in a browser.

## Baseline measured in this pass

| Area | Result |
|---|---|
| Backend main / test sources | 1,659 main · 292 test Java files |
| Backend full test suite (`./mvnw -o test`) | **2,463 tests, 290 classes · 0 failures · 0 errors · 59 skipped (DB-gated) · exit 0** |
| Frontend unit tests (`bun test`) | 767 tests / 40 files · 766 pass · 1 skip (Radix portal in happy-dom) |
| Frontend typecheck / lint / build | `tsc --noEmit` clean · `eslint .` clean · `next build --webpack` OK (17 routes, 0 errors) |
| Flyway schema (parsed from V1–V47) | 112 tables · 112 with RLS enabled · 105 with FORCE (the 7 without FORCE are platform/global tables by design) |
| Frontend → backend route parity | 218 API paths found in `frontend/src`; 0 real mismatches (only dynamic `{report}` and vendor `<connector-token>` placeholders remain, both intentional) |
| Secrets scan (`git grep` for keys/private keys/passwords) | clean; `.env.example` contains placeholders only |
| YAML parse | `ci.yml`, `security.yml`, `docker-compose.yml` all parse |

Note: `backend/target/surefire-reports/…TaxCertificateControllerRedProbeTest.*` are stale artifacts from 11 Dec (the source no longer exists). They made the raw report count look like 2 failures; the live run is green.

## Round-2 work verified as holding (not trusted blindly)

| Item | Verified how |
|---|---|
| H1 Redis/in-memory queue abandoned-job recovery | Code read + `InMemoryJobQueueRecoveryTest`, `RedisJobQueueTest` pass; recovery is also called on the periodic drain, not just at startup |
| H2 RLS fail-closed on unscoped HTTP transactions | Code read (`TenantScopedTransactionManager` + `TrustedUnscopedRequest`); every controller prefix is tenant/platform/auth/public/device/vendor/iclock; auth/public routes bind RLS inside the request; `TenantScopedTransactionManagerTest` passes |
| H4 payroll YTD N+1 batching | Code read: one `findByTenantIdAndPayrollRunIdIn` query, fallback path kept for empty batch; `PayrollRunComputeAssemblerYtdBatchTest` passes. Semantics match the old `ytdFor` (same 200-row cap, same `firstPayslipYtd` fallback) |
| Platform `mustChangePassword` gate, search permission gates, Hikari/Redis timeouts, CSRF decode guard, CSP, notification target sanitisation, CI/compose hardening | Re-run tests + code read; all present |

## Fixes applied in this pass

| # | Sev | Area | Change |
|---|---|---|---|
| 1 | High (scale) | Platform admin | `TenantSessionRevoker.revokeTenantSessions` loaded the **entire `session` table** (`findAll()`) into memory to revoke one tenant. Now uses a tenant-scoped query `findByUserTypeAndTenantIdAndRevokedAtIsNull`. |
| 2 | High (scale) | Platform admin | `MonitoringServiceImpl.activeSessionCount` did `sessionRepository.findAll()` on every dashboard poll; now `countByRevokedAtIsNullAndExpiresAtAfter(now)` (COUNT query). Per-tenant `users` count now uses `countByTenantIdAndDeletedAtIsNull` instead of loading all users of the tenant. |
| 3 | Medium (scale) | Platform admin | `DashboardServiceImpl` loaded the full `tenant_user` table to count live users and the full `tenant` table to build the 12-month growth series; now `countByDeletedAtIsNull()` and a `createdAt` projection query (`findCreatedAtByStatusNot`). |
| 4 | Medium (auth DoS) | Auth rate limiter | `LoginRateLimiter` Redis path: a crash between `INCR` and `EXPIRE` left a counter with no TTL → that client was throttled **forever**. Now any counter with `TTL < 0` is repaired with the window expiry on the next attempt (healthy keys are never extended). Regression test added (`counterWithoutTtlIsRepairedInsteadOfThrottlingForever`). |
| 5 | Medium (auth DoS) | Auth rate limiter | `/api/v1/auth/mfa/setup` and `/api/v1/auth/resend-verification` (session-authenticated, mail-sending) were not throttled. Added to `AuthRateLimitFilter`. Slug-check/workspace deliberately left out — the signup form debounces calls per keystroke and a 10/15-min IP budget would break signup behind a shared NAT. |
| 6 | Medium (security headers) | Deploy | `deploy/Caddyfile` sent `X-Frame-Options: SAMEORIGIN` while Next.js sends `DENY` on the same HTML responses (Caddy's `header` block replaced the stronger value). Set to `DENY` for consistency. |
| 7 | Low | Repo hygiene | Removed tracked `backend/cp.txt` (stale, contains local machine paths). |
| 8 | Low | Frontend types | `searchable-select.tsx` `onChange: (value: any)` → typed union (the component's only `any`). File has no external callers yet. |

Tests updated for the new queries: `DashboardServiceImplTest`, `PlatformAdminReadServicesTest`. All backend tests re-run green after the changes (full suite + targeted platformadmin/auth runs).

## Remaining findings (prioritised, not fixed here)

### High

- **H3 — Business dates use server timezone (UTC on ECS).** 31 `LocalDate.now()` and 105 `LocalDateTime.now()` call sites; only 9 `ZoneId.of` sites. Expense windows, report filters and defaults use UTC instead of the tenant zone. Needs a tenant-aware `Clock`/`ZoneId` in business-date services + pinning `hibernate.jdbc.time_zone` and storing real `date`/`timestamptz` columns rather than `varchar` dates.
- **H5 — Bearer tokens in URLs (offers / preboarding / contractor portal).** Pages now scrub `?t=`/`?token=` via `history.replaceState`, but the first request still puts the token in proxy/CDN access logs and Referer. Preboarding submits bank/PAN data under that token. Replacement: one-shot exchange that sets an HttpOnly scoped cookie or an in-memory session token.

### Medium

- **M1 — Remaining auth hardening.** TOTP secrets and webhook HMAC secrets are stored plaintext (`totp_secret varchar(255)`), no app-level encryption. `mfa/setup` does not require password re-authentication before re-enrolling (a hijacked session can enrol an attacker's authenticator). Password policy is 8 chars letter+digit. Session TTL is a fixed 30 days with no rotation on privilege change (password change does revoke other sessions). Contractor portal has IP throttle only.
- **M2 — Redis / caching.** `PublicEndpointRateLimiter` is in-memory per instance (duplicate budget per replica behind ALB). No cache layer for read-mostly data (tenant settings, permissions resolved from DB on every request). Redis in compose has no auth/TLS (compose-network only).
- **M3 — Database.** Global search uses `lower(col) LIKE '%term%'` — no index can serve leading-wildcard; needs `pg_trgm` + GIN. Soft-delete uniques without partial indexes in places. Date-ish columns stored as varchar break range indexes. High-volume tables (sessions, audit logs, biometric raw) need explicit retention/partitioning and `statement_timeout`/`lock_timeout`.
- **M4 — Frontend.** `text-warning` on light backgrounds (low contrast). Marketing hero LCP is still JS-gated (`AppRoot` returns `Splash` until mount) — SSR renders only `<noscript>` content. CSP still needs `script-src 'unsafe-inline'`. Cross-tab logout/account switch leaves stale React Query caches in other tabs (no `BroadcastChannel` invalidation). `payroll/types.ts` (823 lines) and several 500–680-line UI files remain refactor candidates.
- **M5 — CI / Docker / DevOps.** GitHub Actions pinned by tag, not commit SHA. Docker base images float (no digests). `apk upgrade` in both Dockerfiles makes runtime images non-reproducible. OWASP dependency-check invoked unpinned in `security.yml`. Maven wrapper has no `distributionSha256Sum`. Compose has no log rotation/resource limits/Postgres backups; ECS runs one task per service (single point of failure). No Playwright/e2e smoke in CI and no coverage gate.
- **M6 — Platform / supply chain.** Spring Boot 3.5 is EOL on the OSS line; two Spring Framework CVEs are suppressed in `.trivyignore` until the Boot 4 migration. No Micrometer registry — `/actuator` exposes only health/info (metrics need `micrometer-registry-prometheus`). No structured JSON request logging with correlation id at the HTTP layer. `management.server.address` defaults to `0.0.0.0` (port 8081); compose publishes it on loopback only, but the app default should be loopback for parity. Payroll engine uses an authoritative Java calculator while the frontend keeps a parallel TS calculator for previews (`frontend/src/modules/payroll/calculators`) — parity risk if one side changes.
- **M7 — Payments are fail-closed stubs.** `RazorpayServiceImpl` / `RazorpayOrderServiceImpl` throw `PAYMENTS_NOT_CONFIGURED` (503) by design; retry and renew paid paths fail closed. Billing revenue KPIs stay 0. This is honest (no fake PAID rows) but is an open product gap, not a completed feature.

### Low

- `CsrfSupport.cookieAuthenticated` treats any request carrying `X-Session-Token` as header-authenticated even though `AuthSessionFilter` prefers the cookie token; not exploitable (browsers cannot add that header cross-site) but inconsistent — align the precedence.
- `PlatformActorResolver` duplicates role-rank logic with `CurrentUserProviderImpl`.
- `PublicEndpointRateLimitFilter` key includes host + path and is per-instance; move to Redis if replicas > 1.
- `frontend/.dockerignore` does not exclude `tests/`.
- Unpaged list helpers (e.g. `findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc` for members) can grow with tenant size; add paging where lists are user-facing.
- Some server defaults are dev-friendly by design (`workzenhr.attendance.biometric.root-mode-enabled: true`, `management.address: 0.0.0.0`); prod profile already forces the biometric one to `false` — consider forcing the management address too.

## Priority plan

1. **P0:** H3 timezone pinning + tenant clock; finish M1 (encrypt TOTP/webhook secrets at rest, password re-auth on MFA enrolment, session rotation); H5 token exchange.
2. **P1:** M2 Redis-backed public limiter + bounded cache for tenant settings/permissions; M3 `pg_trgm` indexes, partial uniques, varchar-date migration, DB timeouts.
3. **P2:** M5 SHA-pinned Actions/images, Prometheus metrics, structured logs, multi-task ECS, compose logging/backups; M4 hero LCP, contrast, cross-tab cache invalidation.
4. **P3:** Boot 4 / Framework 7 migration; nonce CSP; payroll calculator parity test between TS and Java; coverage + Playwright gates.

## Check status after this pass

- Ran: full backend `./mvnw -o test` (2,463 tests, 0 failures, exit 0); targeted platformadmin/auth tests; frontend `tsc --noEmit`, `eslint .`, `bun test` (766 pass / 1 skip), `next build --webpack`; Flyway RLS coverage parse; frontend→backend route parity script; secrets grep; YAML parse.
- Not run: DB-backed integration tests (no disposable Postgres here — 59 skipped), Docker Compose build/up, live Redis/Neon, browser/visual verification of the frontend.
- Working tree state: Round-2 + Round-3 changes are **uncommitted** in the working tree (plus new untracked test/report files and `.agents/`). Review and commit before deploying.

## Live UI pass on `workzenhr.in` (2026-12-16)

**Method:** live pages loaded through the Obscura browser (CDP, Playwright) and cross-checked in installed Chrome (headless) for forms that use Radix Select. Read-only checks; no production account was created and no production form was submitted. One failed login attempt used a random non-existent email on `iimt-university.workzenhr.in` to check the error state.

**Obscura limit found:** Obscura does not expose `value` as an own descriptor on `HTMLSelectElement.prototype`. Radix Select reads that descriptor in `SelectBubbleInput`, so pages with a closed Radix `Select` (`/demo`, signup step 2) throw `Cannot read properties of undefined (reading 'set')` in Obscura. The same pages load with no errors in real Chrome. Use real Chrome/Chromium for Select pages; this is a browser-emulation gap, not a WorkZen HR bug.

| Surface | Result |
|---|---|
| Home, `/pricing`, `/hrms-software`, `/payroll-software-india`, legal pages (`/privacy`, `/terms`, `/security`, `/dpa`), `/careers` | 200; titles/h1 render; no console/page errors; no horizontal overflow at 390px; mobile nav opens and shows links; 11 internal links all return 200 |
| Home workspace finder dialog (`Sign in`) | Opens; empty and invalid slug show inline error; `iimt-university` goes to `https://iimt-university.workzenhr.in/login` |
| `/signup` wizard (Chrome) | Step 1: only Starter is selectable, paid plans are disabled with “Requires a sales walkthrough”. Step 2: empty submit shows org-name and slug errors; org name auto-suggests slug; availability status shows `Available at <slug>.workzenhr.in`; short slug shows error. Step 3: empty submit shows name/email/password/confirm errors; bad email and short password show errors. Final create was not submitted. |
| `/demo` (Chrome) | Form renders; empty submit shows name/email/company/size errors; invalid values show name/email/company errors; size select lists 5 options. Request was not submitted. |
| Platform login (`platform.workzenhr.in`) | Empty submit shows email and password errors; invalid email shows error; Show password toggles `type` from `password` to `text` |
| Tenant login (`iimt-university.workzenhr.in/login`) | Empty submit and bad email show inline errors; random bogus login shows “Couldn't sign in — Incorrect workspace, email or password.” |
| Public token pages on `iimt-university.workzenhr.in` | `/contractor`: token empty shows no error, bogus token shows “Contractor portal token is missing or invalid.”; code+password tab disables Sign in while fields are empty. `/offers/<id>` and `/preboarding/<id>`: token form renders; buttons do not show visible errors on empty submit. |
| `/careers` finder | Empty/invalid submit has no visible inline error; `iimt-university` opens `/careers/iimt-university` with “No open positions right now” |

**Minor UI observations:**
- Home dashboard mockup shows `acme.workzenhr.example` on the live site (example placeholder, not the real domain).
- `https://iimt-university.workzenhr.in/careers` asks for login; the public careers page works only via `https://workzenhr.in/careers/iimt-university`.

**Not tested (blocked):** no tenant or platform credentials were available, so the authenticated core HRMS modules (employees, attendance, leave, payroll, expenses, recruitment, performance, documents, approvals, reports, settings, ESS, etc.) and their forms were not exercised in the live UI. Do not sign up or modify production data without permission; provide a test workspace/account to continue.

**Backend fixes status (Round 2 H1/H2/H4):** implemented, targeted Maven tests pass (`TenantScopedTransactionManagerTest`, `InMemoryJobQueueRecoveryTest`, `RedisJobQueueTest`, `PayrollRunComputeAssemblerYtdBatchTest`), and full suite verification is recorded above. Changes remain uncommitted.
