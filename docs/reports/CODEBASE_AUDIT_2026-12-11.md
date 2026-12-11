# WorkZenHR — Deep Codebase Audit (2026-12-11)

Read-only audit. No code was changed. Severity: Critical / High / Medium / Low.
Method: 9 parallel specialist audits + direct verification builds/tests + scripted
frontend↔backend API-contract diff (204 frontend paths vs 307 backend paths).

> Status: COMPLETE (2026-12-11) — §§0–9, all 9 specialist agents returned and
> cross-checked (overlapping findings corroborate: rate-limit XFF trust §2b/§6,
> PT-presets-unwired §2b/§5, CSRF-on-auth §2b/§6, payslip scope §2b/§7b,
> biometric serial chain §2b/§6). Baseline runs: backend test suite green
> (2,086 executed with DB-integration excluded / 0 failures; 2,137 `@Test`
> total incl. 52 DB-gated); frontend `tsc --noEmit` ✓, `next build` ✓.
> Two backend Criticals (C-1 letters, C-2 tax-profile IDOR) re-verified
> personally by the lead auditor before inclusion.

## Executive summary

**Verdict: the engineering core is strong; the gaps are authorization completeness,
payroll statutory edge cases, contract drift, and deployment hardening — not
architecture.** Tenant isolation plumbing (host↔session binding, RLS on 112/112
tables, hashed tokens, BCrypt-12, deny-by-default boundary), money types
(BigDecimal/`numeric(14,2)` everywhere), payroll calculator oracles, and CI
(incl. a real-Postgres integration job) all verified solid. Everything below is
fixable without redesign; nothing requires re-platforming.

Findings by domain (agent counts, overlaps counted once where noted):
dependencies 2C/1H · infra 0C/4H · backend-general 2C/4H · auth-pentest 0C/2H ·
payroll 3C/8H · DTO-contract 5C/7H · test-quality 2C/4H · performance 2C/6H ·
frontend 0C/1H. **18 Critical-class items, ~35 High.** The ones that matter most:

**Fix first (security, exploitable now):**
1. `letters:manage` unenforced — any employee self-issues official letters (§2b C-1).
2. Tax-profile IDOR — body `employeeId` overrides session; sabotage/read anyone's tax inputs (§2b C-2).
3. Rate-limiter keys trust client-supplied first `X-Forwarded-For` hop + backend port published bypassing Caddy → login throttling defeated, lockout-DoS (§6 H-1, §4).
4. Root-mode biometric push authenticates by device serial alone, and serials are readable by any tenant user → forge attendance (§6 H-2, §2b H-2).
5. Platform billing has no role-rank checks (SUPPORT can reprice plans) (§2b H-1); payslip scope by account-linkage not permission (§2b H-3); webhook SSRF to internal HTTPS (§2b H-4).

**Fix second (money correctness):**
6. PF on uncapped wages without election flag — ₹4,200/mo over-deduction at ₹50k basic (§5 C1).
7. Cancelled runs leak loan recoveries; missed installments orphaned forever (§5 C2–C3).
8. Mid-year joiner TDS ×12 annualisation (₹39,650 vs correct ₹0 in worked case); FY24-25 marginal relief that didn't exist; PT ignores employee state (§5 H2–H4).
9. DEPLOY: `.audit/` 143 MB junk unignored (first `git add -A` stages it all); superuser-everything DB credential; no TLS; ports bypass proxy (§4) — and the Docker frontend image ignores the lockfile on EOL Node 20 (§1).

**Fix third (broken features users see):**
10. Salary structures / tax certificates / payroll-rules tabs permanently empty; tax-cert import+download broken end-to-end (§7b C1–C5); payslip/loan DTO fields missing (§7b H1/H3); PATCH null-clear silently no-ops in every module (§7b H4); role-admin + signup are live 503 stubs (§7b H6); billing KPIs/pickers/lists silently truncate at 100/200 (§3, §7b M4).

**Scale ceilings (§9):** payroll compute and nightly leave accrual are proven
O(n)-queries-per-employee inside single transactions (break ~1–10k employees/tenant);
dashboard/reports re-scan whole tenant tables per hit with zero caching; unset
multipart limits silently cap uploads at 1 MB despite the 5 MB app cap.

**Test verdict (§8):** green reliably means the pure-logic core matches independent
oracles. It does *not* cover reports SQL tenant-safety (zero tests), ~80% of
controller permission gates, RLS enumeration, full OpenAPI generation, or FE money
calculators — two Critical classes (§2b C-1/C-2) live exactly in those blind spots,
which is why they shipped.

Suggested order: (1) authz Criticals C-1/C-2/H-1/H-3 + XFF/port fixes [days];
(2) deploy hygiene — `.gitignore` `.audit/`, loopback-bind app ports, TLS, separate
migrator/app DB users, `.dockerignore` + lockfile-faithful Node 22 image [days];
(3) payroll C1–C3 + joiner-TDS + FY24-25 relief + per-state PT [1–2 weeks];
(4) DTO Criticals (bare-array normalisation is mechanical) [days];
(5) reports-SQL + controller-gate test suites, RLS enumeration test [1 week];
(6) payroll-accrual perf preloads + indexes [1–2 weeks].

## 0. Verified by running (auditor, direct evidence)

| Check | Result |
|---|---|
| Backend `mvnw -o test` (integration excluded) | **2,086 tests, 0 failures, 1 skipped, BUILD SUCCESS** (~1 min) |
| Frontend `tsc --noEmit` | Clean, exit 0 |
| Frontend `npm run build` (Next 16.5.1, webpack) | Compiled + TypeScript OK, 10/10 static pages, exit 0. Warning: custom `Cache-Control` on `/_next/static/:path*` |
| API path contract | 204 frontend paths vs 307 backend paths; 8 candidate misses → 7 false positives (`${action}` templates resolving to real literals: `activate/suspend/restore/delete`, `check-in/check-out`, `publish/withdraw`; `BIOMETRIC_BASE` always suffixed). **1 real miss below.** |

- **LOW — Dead telemetry endpoint.** `frontend/src/components/shared/WebVitals.tsx:37`
  (mounted globally at `frontend/src/app/layout.tsx:59`) beacons to
  `POST /api/v1/public/vitals`; no such backend endpoint exists (grep: no `vitals`
  in backend). Every page view/pagehide 404s silently; Core Web Vitals data is lost.

## 1. Dependencies & supply chain

Inventory: Backend parent `spring-boot-starter-parent:3.5.16` pinned exact
(`backend/pom.xml:10`), Java 25 (`pom.xml:21`); effective Spring Framework 6.2.19,
Hibernate 6.6.53, Tomcat 10.1.55, Jackson 2.21.4. Frontend: 40 direct deps, all
caret ranges, resolved in committed `bun.lock` (553 entries; next 16.5.1, react 19.3.1).

| Sev | Finding | Evidence |
|---|---|---|
| Critical | Frontend Docker image ignores the lockfile: copies only `package.json`, runs bare `npm install`; CI uses Bun `--frozen-lockfile`. Shipped image ≠ tested code. | `frontend/Dockerfile:4-5` vs `.github/workflows/ci.yml:18` |
| Critical | No `.dockerignore` in frontend/ or backend/; `COPY . .` merges host Windows `node_modules`/`.next` over the container install (wrong-platform native binaries). | `frontend/Dockerfile:9-10`; no `.dockerignore` found |
| High | Prod runtime Node 20 is EOL (Apr 2026); versions disagree (`.nvmrc`=22, engines `>=20 <27`, CI=Bun). | `frontend/Dockerfile:2,7,17` |
| Medium | Actions pinned by mutable tags (`@v4`), Bun version unpinned, no `permissions:` hardening. | `.github/workflows/ci.yml:15,16,33-34` |
| Medium | All images float (`node:20-alpine`, `postgres:16-alpine`, `redis:7-alpine`, `caddy:2-alpine`…), no digests; backend Dockerfile uses system `mvn`, not the 3.9.11 wrapper. | Dockerfiles; `deploy/docker-compose.yml:50,67,80` |
| Medium | Java 25 is LTS (fine), but Boot 3.5.16/Framework 6.2.19 pairing is bleeding-edge; verify 3.5.x OSS support window vs Boot 4. Maven-on-JDK25 `Unsafe` warning observed. | `backend/pom.xml:10,21` |
| Medium | Beta transitives: backend `redis-authx-core:0.1.1-beta2` (via Lettuce), frontend build-only `gensync@1.0.0-beta.2`. | `bun.lock:686`; mvn tree |
| Medium | No Dependabot/Renovate, no `npm audit`/OWASP check, no SBOM in CI. | `.github/` contains only `workflows/ci.yml` |
| Low | Maven wrapper `only-script`, no `distributionSha256Sum`. Dead `next.config.ts:59-68` alias for absent `@valkey/valkey-glide`/BullMQ. No CI dep caching. | `.mvn/wrapper/maven-wrapper.properties:1-3` |

Checked OK: lockfile in sync with `package.json`; no `latest`/exact-pin violations in
CI path; no registry tokens in repo config; no copyleft direct deps (spot-checked);
no `moment`/`axios`/direct `lodash` (lodash 4.18.1 transitive via recharts, lazy-loaded
at `src/components/shared/Charts.tsx:4`); both Dockerfiles multi-stage + non-root;
compose fails fast on missing secrets (`${VAR:?}`), DB/Redis loopback-only.
CVE status: **none asserted** — offline audit; recommend `osv-scanner` over both trees
(verify at least next@16.5.1/RSC advisory class, sharp@0.35.6, tomcat 10.1.55, netty 4.1.135).

Reproducibility verdict: CI reproducible; **the shipped Docker artifacts are not
guaranteed to match CI.**

## 2. Backend (general) — architecture, layering, maintainability

Measured (direct pass): 20 modules (auth + 19 business), 100 `@RestController`,
103 `*ServiceImpl`, 377 `@Transactional` annotations, 419 method mappings,
1,882 Java files under `backend/src`. Cross-module import script: **zero**
business→business internal imports outside the documented foundation
(`common`, `modules.auth`, `platform.*`) — boundary claim holds. Exception:
197 import sites reach into `modules.auth.*`, including ~30 into
`auth.infrastructure`/`auth.domain` (employees, notifications, platformadmin,
lifecycle, communications, payroll) — foundation is allowed, but *infrastructure*
reach-in bypasses the auth application API and is invisible to ArchUnit (§8).

| Sev | Finding | Evidence |
|---|---|---|
| Medium | Layering enforced at module boundary only, not within modules: `ReportsController` (api layer) injects `JdbcTemplate` and writes audit rows with raw SQL; failures swallowed (documented best-effort) and a legacy null-Jdbc constructor ships in production code | `ReportsController.java:14,51-65,133-158` |
| Medium | God classes: `PayrollRunComputeAssembler` (~90 KB), `PayrollRunServiceImpl` (~63 KB), `CustomFieldServiceImpl` (~57 KB), `ArrearsEnrollmentSupport` (~50 KB), `ContractorServiceImpl` (~48 KB) — change risk concentrates exactly where §5 Criticals live | file sizes, `backend/src/main/java` |
| Medium | Tenant-zone dates fixed for attendance (§6 predecessor audit) but **not** reports/documents: `ReportQueryServiceImpl` uses `LocalDate.now()`/`YearMonth.now()` (server zone) for headcount/attrition windows; `DocumentServiceImpl` expiring-docs window likewise — same off-by-one class near midnight | `ReportQueryServiceImpl.java:77,89,96,110,133,226,275,428`; `DocumentServiceImpl.java:132` |
| Low | 9 `*ServiceImpl` carry no `@Transactional`/`TransactionTemplate` (Role*, billing Plan/Pricing/ModuleCatalog/SubscriptionPolicy, Razorpay×2, `SeatEnforcementServiceImpl`, `NotificationStreamServiceImpl`). Spot-checked: most delegate or rely on repository-level tx; `SeatEnforcementServiceImpl.takeAdvisoryLock` silently no-ops outside an existing transaction and swallows lock failure — seat check is check-then-act unless every caller is transactional | scripted scan; `SeatEnforcementServiceImpl.java:102-151` |
| Low | `System.err.println` instead of logger in document storage failure paths (3 sites) — invisible to log config/alerting | `DocumentServiceImpl.java:237,269,324` |
| Low | `GlobalExceptionHandler.handleIllegalArgument` echoes `ex.getMessage()` to clients — any future IAE carrying internal detail leaks it (400 envelope otherwise exemplary: no stack/SQL leakage) | `GlobalExceptionHandler.java:131-134` |
| Low | Stale scaffolding debt: 20+ `package-info.java` still say "TODO Spring Boot migration"; cross-module TODO prose in services/controllers understates shipped wiring (header-rewrite backstop in `ServerIdentityBoundaryFilter` makes several "placeholder header" comments obsolete) | grep `TODO` in `backend/src/main/java` |
| Low | No `@Version`/optimistic locking spot-found beyond handler mapping; money-critical sequences rely on `FOR UPDATE`/advisory locks (verified in payroll, §5) — leave/balance and asset allocation paths should get the same explicit-lock audit | `GlobalExceptionHandler.java:165-170` (409 mapping exists) |

Checked OK: `ApiResponse` envelope uniform; `ddl-auto: validate` +
`open-in-view: false`; `TenantScopedTransactionManager` role concatenation is
safe (role names are compile-time constants, tenant id bound as parameter);
no string-concatenated SQL found outside parameterized `set_config` calls;
BigDecimal everywhere for money (no `double`/`float` money math — grep clean,
all `new BigDecimal(double)` absent); no hardcoded credentials in
`backend/src/main/java` (only TOTP otpauth secret variable); 0 empty-catch
`{}` blocks; controllers thin except reports (above).

### §2b. Backend security & correctness (general agent; Criticals re-verified by lead auditor)

| Sev | Finding | Evidence |
|---|---|---|
| Critical | **C-1 `letters:manage` never enforced on mutations** (template CRUD, letter approve/reject/issue) — checked only for read visibility. Any employee can retitle a template, set `requiresApproval=false`, then approve+issue their own serial-numbered letter with attacker-controlled text. EMPLOYEE holds `letters:request` only | `LetterRequestController.java:88-107` verified (no-perm `requireTenantUser()`); `LetterTemplateServiceImpl.java:34-36,74-171`; `TenantPermissions.java:19-21,37` |
| Critical | **C-2 Tax-profile/proof IDOR:** body/query `employeeId` overrides session employee on self-service upsert/submit/proof-create/list → overwrite/read any employee's tax inputs & proofs, altering victim TDS | `TaxProfileServiceImpl.java:332-333,386-387` verified; `TaxProfileController.java:88-128` |
| High | **H-1 Platform billing lacks role-rank checks:** Plan create/patch (TS SUPER_ADMIN), payment retry, subscription patch/renew/reprice (TS OPERATIONS) admit any platform session incl. SUPPORT; boundary checks scope+admin-host only. Correct pattern: `PlatformActorResolver.requirePlatformUser(minRole)` | `PlanController.java:21-51`; `PaymentController.java:19-54`; `SubscriptionController.java:25-66` |
| High | **H-2 Biometric serial disclosure → forged punches** (= §6 H-2 chain): admin reads need only a session; `DeviceDto` exposes all serials+IPs; root mode authenticates by serial | `BiometricAdminController.java:77-121,184-222`; `BiometricDtos.java:51,54` |
| High | **H-3 Payslip/tax scope by employee-linkage, not permissions:** null employeeId ⇒ workspace-wide read of all payslips/profiles; linked HR/payroll admins paradoxically scoped to own only (functional break) | `PayslipController.java:40-63`; `PayslipServiceImpl.java:71-83,129-136` |
| High | **H-4 Webhook SSRF:** https URLs to private/loopback/link-local hosts accepted and POSTed server-side; statuses persisted/exposed → VPC probe primitive for `notifications:manage_webhooks` admins | `WebhookServiceImpl.java:328-354`; `HttpClientWebhookTransport.java:36-47` |
| Medium | M-1 CSRF gap on `/auth/**` (= §6 M-2) · M-2 attendance-LOP feed **fails open** (prod profile never sets `fail-closed:true`) — outage ⇒ full-pay payroll ignoring unpaid leave · M-3 check-then-insert uniqueness w/o DB index: TDS challan serial, salary-component key, salary-structure (tenant,employee,effectiveFrom) · M-4 PT/LWF presets unwired (= §5 H4) · M-5 XFF rate-limit trust (= §6 H-1) · M-6 custom-field encryption opt-in; prod profile doesn't require key ⇒ plaintext sensitive values if env forgotten · M-7 always-fail stubs: signup, slug-check, **entire role-admin 503**, Razorpay order/verify, renew, payment retry · M-8 global search leaks announcement titles + document metadata tenant-wide to any session · M-9 platform `findAll()` scans (= §9) · M-10 ~70 `@RequestBody` without `@Valid` (dead bean constraints, e.g. settlement `@DecimalMin`) | representative citations in agent report |
| Low | L-1 deferred-zero KPIs presented as real (MRR/employees/planMix) · L-2 Swagger unauthenticated in prod · L-3 TOTP + webhook HMAC secrets plaintext · L-4 payroll CSV lacks formula-injection guard (employee export has it) · L-5 `System.err.println` w/o stack; swallowed audit/seat-lock failures · L-6 maker-checker by email (OWNER/null bypass); letter-list template N+1 · L-7 god classes + dead `tenantworkspace`/`marketing` contracts + stale javadocs (see §2 above) · L-8 thin tests (= §8) · L-9 server-zone `now()` business dates | as cited |

Checked OK (general agent): tenant-isolation core, auth/session crypto, parameterised
SQL everywhere sampled (only static column-list concatenation), upload magic-type +
traversal guards, generic error envelopes, no permissive CORS, no actuator,
pervasive `@Transactional`, per-tenant worker isolation, DB uniqueness backstops.

## 3. Frontend (Next.js 16 / React 19)

Metrics: 479 `.ts/.tsx` files (362 tsx); **359 carry `"use client"`** (350/362 tsx are
client components; only 3 `page.tsx` — SPA shell + 2 public pages); 0 `loading.tsx`,
1 root `error.tsx`; 395 `/api/v1/` literals, 228 distinct paths (independently
cross-checked vs backend: only dead call is `/public/vitals` — confirms §0).

| Sev | Finding | Evidence |
|---|---|---|
| High | Near-zero tests: 2 calculator test files only; no component/API-client/auth/E2E tests, no Vitest/Jest/Playwright in deps (overlaps §8 H1) | `package.json:13,49-59`; `payroll-engine-tax.test.ts:1` |
| Medium | Billing KPIs derived from first 100 payments only — silently undercount past 100 payments | `BillingPage.tsx:88,102-106`; backend cap `PaymentController.java:40` |
| Medium | Employee pickers truncated at 200 without server search (backend supports `search`, caps 500; correct pattern exists in `TaxCertificatesTab.tsx:72`) — >200-employee tenants can't select many employees | `AllocateDialog.tsx:44-51`; `use-employee-options.ts:22-23`; `EmployeeDetailSupport.java:173-175` |
| Medium | Unpaginated lists capped at 100 (recruitment jobs/candidates/interviews, attendance-today board) — records silently missing past 100 | `RecruitmentPage.tsx:69,75,81,129,145`; `AttendanceToday.tsx:78` |
| Medium | Business "today" uses **browser timezone**, not tenant timezone (correct `todayInTimezone` exists, used only by `hr-logic.ts`) — off-by-one attendance/leave dates near midnight for users outside tenant zone | `date-utils.ts:13-16`; `format.ts:53-56`; `timezone.ts:52-54` |
| Medium | CSP allows `'unsafe-inline'` scripts in production — little defence-in-depth for a cookie-auth HR/payroll app | `next.config.ts:9-13` |
| Medium | Candidate tokens stay in URL (`?t=`, never scrubbed → browser history/shared links) and paste-token inputs are visible `type="text"`; pages expose comp/salary/bank-last4/PAN-last4 | `offers/[id]/page.tsx:41-44,157-185`; `preboarding/[id]/page.tsx:56-59,222-229` |
| Medium | Guardrails switched off: ESLint disables `no-explicit-any`, `no-unused-vars`, `ban-ts-comment`, `no-console`, `no-img-element`; `noImplicitAny:false` under `strict:true` (code currently clean — latent risk; lint also never run in CI, §8) | `eslint.config.mjs:12-17,28,34`; `tsconfig.json:11-13` |
| Low | Dead vitals beacon (§0) · direct-`fetch` sites bypass central client (no timeout/401 transition; settlement editor duplicates CSRF) · download error parse mismatch + unguarded `res.json()` · session refresh treats 500/outage as signed-out (bounces all users to login) · notification mark-read failures unhandled · upload dialogs: missing `accept`/size checks vs their own labels · malformed leave-eligibility JSON silently becomes "unrestricted" on edit-save · 0 `loading.tsx`, one root error boundary for whole tenant app · placeholder social links to platform homepages (`Footer.tsx:41-44`) · example-domain fallbacks in metadata if env unset · **hardcoded demo credentials rendered when `NODE_ENV!=="production"`** — displays on any staging/preview seeding the demo account · unlabelled date inputs (Attendance Records; correct pattern exists in reports) · duplicated `todayStr`/`publicFetch`/CSRF-reader helpers | `PlatformLoginPage.tsx:128-136`; `LeaveTypeDialog.tsx:82-99,239`; `session-store.client.ts:52-64`; `UploadDialog.tsx:61-68,116-121`; `client-api.client.ts:87,131-136` (representative) |

Type safety measured: **1 explicit `any`** (`Charts.tsx:49`), **0** `@ts-ignore`/
`@ts-expect-error`, 6 `eslint-disable` comments, 4 `console.*`, 0 TODO/FIXME.
Checked OK: no `eval`/`Function`/`innerHTML`; sole `dangerouslySetInnerHTML` is static
JSON-LD with no user data (`app/layout.tsx:64-65`); **0 localStorage uses**, cookie auth
only, no tokens/secrets in `NEXT_PUBLIC_` (domains only); central client does CSRF
double-submit + same-origin credentials + 30s timeout + envelope unwrap + typed errors +
global 401 (excluding auth endpoints) + cache-clear on logout/identity change; security
headers strong apart from CSP-inline (HSTS prod, `DENY` framing, `poweredByHeader:false`);
no open redirects (internal `navigate()` forces leading slash; cross-host only to
`platform.<base>`/validated slug); per-route `lazy()` + `optimizePackageImports` mitigate
the client-heavy shell; a11y sampling good (45/45 icon buttons labelled, status always
text, `role=alert/status`; no `<img>` anywhere so no alt-text debt).

## 4. DB / deploy / CI / docs drift

**No Criticals. No confirmed live secrets in source** (0 private-key/cloud-key-pattern
files; `.audit/login.json` holds PII + permissions but no credential_value/token keys).

| Sev | Finding | Evidence |
|---|---|---|
| High | Frontend/backend ports published on **all interfaces**, bypassing Caddy + host routing; with native forward-headers trust, `X-Forwarded-Host/Proto` spoofable on the direct port | `deploy/docker-compose.yml:9-10,27-28`; `application-prod.yml:10` |
| High | Single DB credential is Postgres superuser (init) **and** app/Flyway user — defeats V2 least-privilege role split; V2 header itself prescribes a dedicated prod migrator | `docker-compose.yml:32-33,53-54`; `V2__tenant_rls.sql:61-66` |
| High | No TLS anywhere: Caddy `:80` only, `auto_https disable_redirects`, no HSTS — yet README presents `docker compose up` as the deploy path | `deploy/Caddyfile:5-9`; `README.md:66-71` |
| High | `.audit/` = 2,071 files / 143 MB (87 MB `node.exe`, 36 MB node zip, ~30 logs, `login.json` with email/tenant PII), **not gitignored** — first `git add -A` (directory is not yet a git repo) stages all of it | `.gitignore:8` (only `*.log`); `.audit/login.json` |
| Medium | `.audit/*.log` hits (counts only): password 212, Authorization 178, token 430, `Bearer ` 2 (test method names, masked check), 1× short `password=` assignment in `baseline-test.log` — treat logs as credential-adjacent | `.audit/db-test.log`, `baseline-test.log` |
| Medium | Swagger/OpenAPI enabled in base config, **never disabled in prod profile**; reachable without session (Security `permitAll`, enforcement via custom filters) | `application.yml:89-94`; `application-prod.yml`; `ServerIdentityBoundaryFilter.java:79-82`; `AuthSecurityConfiguration.java:61` |
| Medium | **18 env vars consumed but missing from `.env.example`** (custom-field encryption keys, worker cron/queue, 10 mail/SMTP vars, payroll fail-closed flag) + frontend `BACKEND_URL`; example wrongly claims mail vars "intentionally absent" | `application.yml:37,50,56-87`; `frontend/next.config.ts:112`; `.env.example:140-152` |
| Medium | `.env.example` defines unread vars: `APEX_DOMAIN`, `TENANT_SUFFIX` (0 refs), `ADMIN_HOST` (comment only) | `.env.example:109,116,121` |
| Medium | 22 date/time columns stored as `varchar` (`joining_date varchar(32)` etc.) — DB-level comparisons/range semantics broken; still TARGET in V1 header | `V1__baseline.sql:281,285,324…`; `V15…:108-165` |
| Medium | V1: 26 `status varchar` cols, **0 CHECK constraints** (73 real CHECKs exist total, later migrations) | `V1__baseline.sql` |
| Medium | Soft-delete vs unique conflict: V1 tenant uniques lack `WHERE deleted_at IS NULL`; only 4 partial soft-delete indexes exist → recreating a soft-deleted row violates unique | `V1__baseline.sql:214,305` (+17) |
| Medium | 12 tenant tables lack tenant-leading index/unique → seq scans under RLS predicate: `approval_step, attendance_correction, employee_event, holiday, payments, payroll_investment_proofs, payroll_loan_installments, payroll_tax_certificates, payroll_tds_challans, shift, subscription_snapshots, tenant_statutory_profile` | migration parse |
| Medium | No backup/restore, monitoring, log config, or resource limits in `deploy/` (honestly documented as unbuilt) | `DATABASE_DESIGN.md:349-352` |
| Medium | No `.dockerignore` anywhere; frontend `COPY . .` leaks host `node_modules`/`.next` (also §1 Critical) | `frontend/Dockerfile:10` |
| Medium | CI: mutable action tags, no SHA pins/caching/timeouts/permissions hardening. **DB integration job does run** (PG16, 9 classes) — good | `.github/workflows/ci.yml:15-16,41-71` |
| Low | `float(53)` cols are PK-goal values/ratings, **not money** (money = `numeric(14,2)`, 100 cols); app user is member of both RLS roles → compromised app can `SET LOCAL ROLE workzenhr_platform` (BYPASSRLS) | `V1:362,370,922`; `V2:58-67` |
| Low | `.gitignore` gaps: `.audit/`, `__pycache__/`, `*.tsbuildinfo` (416 KB present), `.zoho/`, `artifacts/`, `inspect_db.py` (opens dev's external SQLite DB path) | `.gitignore:1-12` |
| Low | Backend service has no healthcheck; Caddy `depends_on` unconditional; no CSP/HSTS/body-size limit in Caddy | `docker-compose.yml:14-22,88-90`; `Caddyfile:13-22` |
| Low | Docs drift: README "237 endpoints / V1 67 tables / payroll 501-refused" stale — measured **419 method mappings, 99 controllers, migrations V1–V37, 112 tables, 111 `@Entity`, 2,138 `@Test`/248 files** (matches TASKS final claim 2,126 run/51 skipped) | `README.md:47,56,60-62` |
| Low | TASKS top sections contradict own later waves (RLS "TODO" :19, provisioning TODO :23, payroll 501 :48, CI/CD TODO :60 vs later DONE entries); "only `@RequestHeader` is X-Forwarded-For" (:90,94) no longer literal — public token headers exist, though the **identity** claim (no client-supplied tenant/actor trust) still holds | `docs/TASKS.md:19,23,48,59,60,90,94` |

Measured: 37 migrations sequential, 112 tables (105 tenant / 7 global), **112/112 ENABLE
RLS, 105/105 tenant tables FORCE** (name-for-name diff empty), 202 indexes, 130 composite
tenant-FK names, ports published 5 (3000/8080/80 all-interfaces; 5432/6379 loopback),
frontend tests: 2 files / 24 test calls only.
Checked OK: V1 freeze discipline + `SchemaBaselineTest` drift guard; V2 roles are
`NOLOGIN` (no passwords to leak), grants exclude TRUNCATE/DDL; prod profile + compose
fail closed on core secrets; `ddl-auto: validate`, `open-in-view: false`; Dockerfiles
multi-stage non-root; CI runs frontend typecheck+test+build, backend tests incl.
ArchUnit, and the PG16 integration job; LMS absence honestly documented.
## 5. Payroll & money correctness

Verified correct (hand-checked by agent): ESI 0.75/3.25% @ ₹21,000-inclusive with ceil
rounding; PT Feb-top-up/annual-cap mechanics; LWF honestly disabled (no fabricated
amounts); gratuity 4.81% provision rate; bonus 8.33% on ₹7,000 cap unprorated wages;
FY24-25 & FY25-26/26-27 TDS preset slabs/std-deduction/87A limits; old-regime slabs &
senior exemptions; 4% cess; surcharge bands + marginal-relief formula; Chapter VI-A
caps (80C/CCD/D/TTA/TTB/E, §24(b) ₹2L, 80G buckets); HRA min-of-three; loan EMI math
(₹1,00,000@12%×12 = ₹8,884.88, paise-exact closure); employer-cost total; single-tx
run atomicity + `FOR UPDATE` locking; payslip immutability after PAID; **no double/
float money anywhere** (BigDecimal DECIMAL128); journal hard-fails unless balanced.

| Sev | Finding (worked numbers) | Evidence |
|---|---|---|
| Critical | **PF charged on uncapped wages; ceiling caps only EPS/EDLI; no voluntary-election flag exists.** Basic ₹50k+HRA ₹20k: ceiling-restricted PF ₹1,800+₹1,800; code **₹6,000+₹6,000** (net ₹63,800 vs ₹68,000; −₹4,200/mo, −₹50,400/yr per employee). Their own test oracle enshrines uncapped PF as design | `PayrollEngineCore.java:71-78`; `PayrollPfCeilingAndWages50Test.java:124-133`; no flag in `EmployeePayrollProfilePort.java:32-36` |
| Critical | **Cancelling a run does not revert loan recoveries** (recalc/reverse do). Final ₹10,000 installment recovered in DRAFT → loan CLOSED; cancel → employee never deducted, loan stays closed, ₹10,000 written off permanently | `PayrollRunServiceImpl.java:344-352` vs `:369,530` |
| Critical | **Missed loan installment orphaned forever:** fetched for exact period only; if budget can't cover, never re-fetched (later periods leapfrog it); loan ends stuck APPROVED with unrecoverable balance (e.g. ₹7,884.88) | `PayrollRunComputeAssembler.java:1474-1489,1529-1534` |
| High | `epsEligible=false` employees still remit EPS @8.33% monthly (ECR + journal always divert) — ₹1,250/mo misdirected per ₹15k-wage employee; flag never consumed by payroll | `PayrollRunExports.java:201-208`; `PayrollJournalBuilder.java:380-386` |
| High | **Mid-year joiner's first payslip annualises ×12** (no YTD context ⇒ gross×12): Feb-2027 joiner @₹2.5L/mo gets TDS ₹39,650 in Feb; correct (2 months, 87A rebate) = **₹0** | `PayrollEngineTds.java:51-53`; `PayrollRunComputeAssembler.java:1411-1434` |
| High | FY24-25 preset wrongly enables 87A **marginal relief** (introduced FY25-26): taxable ₹7,10,000 correct tax ₹1,820/mo; code ₹867/mo | `StatutoryPresetsFy.java:159,183-189`; `PayrollEngineTax.java:159` |
| High | **PT presets never selected at compute** — one generic slab set for all states (no Feb amount/annual cap by default): Delhi ₹50k code charges ₹200/mo vs statutory ₹0; MH ₹9k code ₹0 vs ₹175; MH Feb code ₹200 vs ₹300 | `PayrollEngineCore.java:101-112`; `PayrollEngineConfig.java:63-69`; presets unused `StatutoryPresetsPt.java:44-84` |
| High | Rule fallback picks the **active** pack even if effective after the pay period (2027 pack governs Apr-2026 run instead of vendor FY preset) | `PayrollRunComputeAssembler.java:1620-1628` |
| High | `REVERSED` is terminal + cancelled/reversed REGULAR run permanently blocks recreating that period (create guard + DB unique have no status exclusion) — a wrongly-paid run cannot be corrected in-system despite comments promising re-pay | `PayrollRunServiceImpl.java:240-249,522-542`; `V19:100-102` |
| High | **No statutory gratuity in F&F:** bulk settlement pays ₹0 unless HR types manual line (10 yrs @ basic+DA ₹30k ⇒ ₹1,73,077 statutory); manual amounts validated only ≥0 (₹5,00,000 for 3-year employee accepted; ≤₹20L cap/5-yr rule unenforced) | `PayrollRunServiceImpl.java:940-946,987-1011`; `SettlementCalculator.java:40-41` |
| High | Joining proration broken both ways: structure effective after period-start skipped + no DOJ input ⇒ March wages of a 16-Mar joiner processed in April run never enrolled (FY-boundary cursor); inverse pays a full month for 16 days worked | `PayrollRunServiceImpl.java:763-766`; `ArrearsEnrollmentSupport.java:515-556`; `PayrollRunComputeAssembler.java:491-492` |
| Medium | 80D-parents-senior & govt-14%-NPS options hard-coded `null` (₹50k senior-parents premium allowed only ₹25k; govt NPS ₹1.4L allowed ₹1.0L) · HP-loss set-off uncapped (statutory ₹2L; ₹5L claimed ⇒ ₹3L understated taxable) · `specialRateIncomeAnnual` never added to total income (₹6L salary + ₹10L special ⇒ code grants full 87A rebate, TDS ₹0) · contractor TDS uses invented annualised-₹50k test vs §194J ₹30k/payment (₹20k/mo fee wrongly deducts ₹2,000/mo), no §206AA · arrears revised side recomputed with payout-FY profile/regime · loan `approve` accepts empty schedule (EMI ≤ first interest ⇒ APPROVED, unrecoverable); `settle` never retires installments · bank-failure entries matching nobody silently ignored ⇒ that employee stamped PAID · negative-net has no carry-forward debit (vanishes, or journal throws & whole payment rolls back) · settlement statutory/TDS lumped into `otherDeductions`, payslip TDS ≡ ₹0 ⇒ run totals + 24Q under-report · default ACTUAL divisor ignores holidays (24 vs 20 days; −₹433/LOP-day example) · wages-50% floor is blunt aggregate incl. non-wage components · ESI eligibility retested monthly on prorated wages (no contribution-period continuity/wage-rate test) | `PayrollEngineTds.java:105-160`; `ContractorTdsCalculator.java:15-83`; `LoanServiceImpl.java:124-185`; `PayrollRunServiceImpl.java:559-589,690-787`; `PayrollRunComputeAssembler.java:968-982,1167-1172`; `PayrollEngineCore.java:48-96` |
| Low | Loan paise-vs-rupee rounding drift ≤50p (₹1,000.50 installment can force net −₹1 ⇒ whole-run refusal) · LWF flat monthly, no proration · surcharge silently 0 above top tenant-configured slab · FE Form-16 rounds per-step vs backend round-once (±₹1–2 cert-vs-payslip) · settlement `paidDays` uses calendar days vs regular working-days | `PayrollRunComputeAssembler.java:545-553`; `PayrollEngineCore.java:115-124`; `PayrollEngineTax.java:64-89`; `form16.ts:147-193`; `PayrollRunServiceImpl.java:844-847` |

Test-oracle verdict: core calculators have genuinely independent hand-derived oracles
(`PayrollEngineTaxTest`, `PayrollEsiRoundingTest`, `PayrollTdsProjectionTest`,
`LoanCalculatorTest`, `PayrollPtFebruaryTest` — derivations in comments). But the
Critical/High bugs are **invisible by construction**: uncapped-PF and ×12-annualisation
tests pin current behaviour as spec, and there are no tests for cancel-with-loan,
FY24-25 rebate edge, EPS-ineligible ECR, per-state PT, HP cap, future-pack fallback,
reversed-run recovery, or mid-FY joining — and **no `LoanServiceImpl` test at all**.
The FE tax test mirrors the Java oracles (parity check, not independent).
## 6. Auth & tenant attack surface (pentest-style)

Public surface inventoried (26 groups): login/platform-login/signup (signup is a 503
stub), slug-check (always `available=false`, no oracle), workspace branding, verify-email
(256-bit token), razorpay-order (503 stub, unauthenticated!), 12 public endpoints
(plans, demo-request, careers+apply, offers, preboarding, contractors×5), device
connectors, vendor push (prefixed-token Matrix/Hikvision/ADMS **and** root-mode
serial-only), unauthenticated Swagger/OpenAPI. Actuator absent — verified solid.

| Sev | Finding | Evidence |
|---|---|---|
| High | **H-1 Rate-limiter identity is attacker-controlled:** key = first `X-Forwarded-For` hop (least trusted); backend port published directly bypassing Caddy; rotating XFF defeats 10/15-min login limit → password spraying + lockout-DoS (5 fails re-lock victim every 15 min indefinitely); contractor password login has **no per-account lockout** → unbounded guessing | `AuthRateLimitFilter.java:52,68-75`; `PublicEndpointRateLimitFilter.java:54-55,71-78`; `application-prod.yml:10`; `docker-compose.yml:27-28`; `LoginRateLimiter.java:50-51`; `AccountLockoutService.java:26-27,57-64` |
| High | **H-2 Root-mode vendor push authenticates by device serial alone** (`/iclock/**`, Matrix root): serial = low-entropy manufacturer id from query param; valid/invalid is a clean oracle (`status=1/0`); throttle only **after** successful resolution → forge attendance punches into any tenant whose serial is known/guessed | `VendorRootAuthFilter.java:88-94,116-141`; `DirectPushServiceImpl.java:66-93`; `MatrixPushController.java:76,203-205`; caveat documented `:34-36`. Prefixed token mode is sound |
| Medium | M-1 Platform operators have **no MFA at all** (tenant TOTP exists; platform login has no branch, enrolment requires tenant user) — highest-blast accounts are single-factor | `AuthServiceImpl.java:192-205,224-255`; `MfaEnrollmentService.java:96-102` |
| Medium | M-2 CSRF double-submit **not enforced on `/api/v1/auth/**`** (logout, change-password, mfa/*); exemption = any `X-Session-Token`/`Bearer` header present, but session resolution honors **cookie first** → junk header exempts a cookie-authenticated request. Only `SameSite=Lax` currently protects this surface | `ServerIdentityBoundaryFilter.java:77-82,111-139`; `CsrfSupport.java:63-71`; `AuthSessionFilter.java:170-174` |
| Medium | M-3 Transaction binding **fails open to platform BYPASSRLS**: no binding → platform scope; `WorkerJobContext` has no tenant field, queue envelope tenant checked ACTIVE then **discarded**, jobs run tenant-less (all sampled workers compensate with explicit predicates — fragile by convention) | `TenantScopedTransactionManager.java:88-121,136-139`; `WorkerJobContext.java:21`; `JobQueueExecution.java:64-68,188-194`; `DailyOpsJob.java:108-124` |
| Medium | M-4 Contractor portal: no per-account lockout; **legacy pre-V30 tokens with NULL expiry never expire**; session exchange never rotates the long-lived token | `ContractorServiceImpl.java:568-571,605-632`; `ContractorPortalTokens.java:21-25,80-82` |
| Medium | M-5 **TOTP secrets stored plaintext** (`TenantUser.totpSecret`) — any DB read leak defeats MFA permanently until re-enrolment | `TenantUser.java:77-78`; `MfaEnrollmentService.java:44-50` |
| Medium | M-6 MFA enrolment asymmetry: `setup` needs no password re-auth (hijacked session → attacker enrols own authenticator); `confirm` guesses unthrottled/not counted to lockout (contrast login TOTP, which counts) | `MfaEnrollmentService.java:38-75`; `AuthRateLimitFilter.java:29-32` |
| Medium | M-7 Unauthenticated Swagger in prod + HTTP-only committed edge (no TLS; cookie `Secure` depends on forwarded proto) + backend port bypassing proxy (see also §4 Highs) | `AuthSecurityConfiguration.java:61`; `application.yml:89-95`; `Caddyfile:5-9`; `SessionCookieSupport.java:79-88` |
| Low | L-1 Password policy minimal (8 chars letter+digit, no breached-list) · L-2 Lockout pre-check is an existence/lock oracle + targeted-DoS lever · L-3 No token rotation on password change; fixed 30-day TTL; unlimited concurrent sessions · L-4 TOTP compare not constant-time (`String.equals`, `TotpService.java:69`); verify-email unthrottled · L-5 Public limiter keyed per concrete path + in-memory per replica (login limiter fail-to-local when Redis down) · L-6 Boundary filter matches raw URI vs MVC normalized path (no exploit verified; add regression tests) · L-7 Unbound-host login accepts any tenant's credentials (password disambiguation; no data access granted) · L-8 `resend-verification` returns raw token to session holder when mail unsent | see agent report citations |
| Info | Role admin is a fail-closed 503 stub (`RoleServiceImpl.java:17-46`) — re-audit when implemented. `RoleServiceImpl` grant ceilings: custom roles can't hold `*` | `TenantRoleController`; `TenantPermissions.java:91-107` |

Verified solid: 32-byte `SecureRandom` session tokens, SHA-256 at rest, mint-on-login
(no fixation), host-only `HttpOnly SameSite=Lax` cookies, BCrypt-12 + dummy-verify
anti-enumeration, status-after-password, shared lockout incl. TOTP failures, deny-by-default
boundary (tenant scope + host==session tenant + ACTIVE; platform scope + exact admin host;
actor headers rewritten server-side), hostname normalization (punycode/port/trailing-dot,
fail-closed admin match), RLS re-binding in all sampled public services, explicit
`tenant_id` predicates in all sampled JdbcTemplate read-models and worker fan-outs,
revocation on logout/password-change/reset-admin, temp-password generation +
`mustChangePassword`, email-token hygiene, public-token hygiene (offers/preboarding mask
bank/PAN; contractor generic-403 + dummy verify), prefixed device auth (payload tenant
never trusted; ADMS templates never stored), honeypots. 15-controller authorization
sample: uniform deny-by-default; **no path found for a tenant admin to mint a platform
session**. Root vendor paths likely unreachable via committed Caddy (non-`/api/*` → frontend)
but reachable on the published backend port.
## 7. DTO contract drift — frontend ↔ backend contract

Method (re-run independently this pass): scripted extraction of backend paths
(class `@RequestMapping` + method mappings, `{var}`-normalized: **295 distinct
paths**) vs frontend `/api/v1` literals/templates (**203 distinct paths**).
7 candidates with no segment-wise backend match; 6 classified false positives:

- `/api/v1/tenant/attendance/{}` ← `${action}` ∈ {check-in, check-out}
  (`EssCheckInCard.tsx:33`)
- `/api/v1/tenant/attendance/biometric` ← `BIOMETRIC_BASE` constant, always
  suffixed before use (`biometric-types.ts:138`)
- `/platform/tenants/{}/{}` ← `${action}` ∈ {activate, suspend, restore, delete}
- `/employees/{}/{}` ← `${segment}` profile sub-paths (`employee-profile-types.ts:78`)
- `/payroll/tax-certificates/{}/{}` ← `${action}` ∈ {authenticate, download, …}
  (`TaxCertificatesTab.tsx:115`)
- string-concat artifact (`tax-certificates${fyFilter…}`) — not a path

**1 real miss (Low):** `POST /api/v1/public/vitals` — `WebVitals.tsx:37` beacons
every page view; no backend handler exists (grep: no `vitals` in backend).
Silent 404s in production traffic; either add the endpoint or remove the beacon.

Envelope contract verified consistent: backend `{success,data,error,errorCode}`
unwrapped centrally by `client-api.client.ts:115-118`; errors typed
(`ApiClientError` with status/code/details); 401 session-expiry transition
excludes `/auth/` endpoints. Residual drift risk is **semantic, not structural**:
frontend payroll calculators (`form16.ts`, `chapter-vi-a.ts`, statutory presets)
duplicate backend Java calculators with no shared fixtures — §3/§8 already flag
absent frontend tests for the UI-used money paths; a golden-file parity suite
(JSON fixtures run by both `bun test` and JUnit) is the cheap permanent guard.
No `NEXT_PUBLIC_` secret leakage (domains only); no path uses client-supplied
tenant/actor headers (server rewrite backstop, §6).

### §7b. DTO shape drift (dedicated agent; 22 resource pairs sampled both sides)

Envelope itself is consistent (347 `ApiResponse<T>` + 48 `ApiResponse<List>` handlers;
FE unwraps `data` centrally and correctly). Failures are consumption/type mismatches
*after* unwrapping. Matches: leave balances/requests, tax profiles, attendance records,
holidays, shifts/roster, recruitment fields, announcements, notifications, expenses,
documents/letters, assets fields, performance, settings fields, platform/billing DTOs.

| Sev | Finding | Evidence |
|---|---|---|
| Critical | **Salary structures always empty:** BE returns bare array, FE reads `.rows ?? EMPTY` | FE `SalaryStructures.tsx:47,50` ↔ BE `SalaryStructureController.java:36-39` |
| Critical | **Tax certificates always empty** (register + ESS mine): same bare-array vs `.rows` | FE `TaxCertificatesTab.tsx:55-59`, `EssTaxCertificatesCard.tsx:21-23` ↔ BE `TaxCertificateController.java:39-45,57-60` |
| Critical | **Payroll rules tab empty + Form-16 TDS never computes:** FE expects `{current,versions}`, BE returns bare `List` | FE `PayrollRules.tsx:31`, `Form16PartB.tsx:41,61-67` ↔ BE `PayrollRuleController.java:36-38` |
| Critical | **Tax-cert import always fails:** FE sends multipart file; BE expects JSON metadata (`fileName/mimeType/sizeBytes`), no `MultipartFile` param | FE `TaxCertificatesTab.tsx:88-95` ↔ BE `TaxCertificateController.java:49-53` |
| Critical | **Tax-cert download saves the JSON envelope as ".pdf":** BE returns raw storage-path string, FE expects blob | FE `TaxCertificatesTab.tsx:238` ↔ BE `TaxCertificateController.java:86-90`, `TaxCertificateServiceImpl.java:142` (masked by previous item) |
| High | Payslip DTO never sends `employeeName/employeeCode/periodMonth/periodYear/runStatus` — history/run-detail show blanks, broken sort/grouping | FE `payroll/types.ts:277-281` ↔ BE `PayslipResponse.java:14`, `PayrollMapper.java:133-143` |
| High | Payslip `scope=ALL` is a backend no-op (both branches self-scope) — corroborates §2b H-3 from the contract side | BE `PayslipServiceImpl.java:71` |
| High | Loan DTOs missing `employeeName/Code`; detail `{loan,installments}` wrapper vs flat FE type → detail dialog amounts/buttons never render | FE `payroll/types.ts:389-412` ↔ BE `EmployeeLoanResponse.java:7`, `EmployeeLoanDetailResponse.java:5` |
| High | **PATCH null-means-clear silently no-ops in every sampled module** (employees, leave types, jobs, assets, settings org/statutory): UI toasts success, old values persist. Records can't distinguish absent vs explicit null | e.g. `EmployeePatchSupport.java:63-65`; `LeaveTypeServiceImpl.java:125-126`; `TenantOrganizationAdapter.java:57-89` |
| High | TDS-return shape mismatch: FE expects `reconciliation.{...}`, BE sends flat fields → cards always ₹0/"unavailable" | FE `PayrollTds.tsx:43-46,186-194` ↔ BE `TdsReturnResponse.java:5` |
| High | Role admin + self-serve signup are 503 placeholders at runtime (= §2b M-7) — FE entry points exist and always fail | `RoleServiceImpl.java:17-46`; `AuthServiceImpl.java:258-261` |
| High | Run-detail pager field mismatch: FE reads `totalPayslips`, BE sends `total` → `undefined` page count | `PayrollRunDetail.tsx:106,329` ↔ `PayrollRunDetailResponse.java:5` |
| Medium | FE code-based error branches dead: legacy `BusinessException(msg)` emits `errorCode=null`; `INSUFFICIENT_BALANCE/OVERLAP/NO_EMPLOYEE_PROFILE/SLUG_TAKEN` never emitted · `api.download` parses only object-shaped errors (BE sends string) — every failed export toasts just "Download failed (403)." · **attendance-correction times shift by TZ offset** (FE sends `...Z`, BE `LocalDateTime` discards offset) · silent pagination truncation (recruitment 100 deep-link-unreachable, leave approvals 50, runs 50 no pager, pickers 200) · tax-cert DTO also missing `employeeName/Code/formLabel` · signup FE expects 422 `details.issues`, BE sends 400 joined string · `computeStatus/lastComputeError/computedAt` sent by BE, absent from FE run type → failed recalc invisible in list | as cited |
| Low | Leave-calendar half-day chip can never render (BE DTO lacks `halfDay`) · plan paise primitive `int` 0-default vs FE `??` fallback (legacy plans show ₹0) · review draft can't clear text fields · holiday/leave-type/balance lists typed `ListResponse` but BE sends `{rows}`/`{rows,year}` (benign until a pager trusts it) · employee form never sends `probationMonths/locationId/bonusNote` | as cited |

Unread backend surface (no FE caller, security-relevant): custom-field re-encrypt
(tenant-wide key rotation, caller-supplied keys in body, `employees:write`);
platform `verify-domain` + `reset-admin` (temp password returned); employee
`provision-login`; salary-template CRUD; webhook CRUD; arrears-deferral list;
several biometric admin writes. Note on biometric gating (cross-checked): reads use
`context(false)` (session-only, §2b H-2 stands); writes/mappings use
`context(true)` = `attendance:manage_devices` (`BiometricAdminController.java:79-214`).

## 8. Test quality — is green SAFE?

Measured: 248 backend test files, **2,137 `@Test`** (0 parameterized — 1 annotation = 1
invocation), 1,634 main files, 111 repositories, 100 `@RestController`s. My own run:
2,086 executed / 0 failures / 1 skipped with integration excluded. Drift vs TASKS final
claim (2,126/51): −11 total (~0.5%); TASKS tail contains five conflicting totals — counts
are hand-copied, not generated.

**CI actually runs:** frontend typecheck + `bun test` (24 cases) + build (lint never run);
backend `./mvnw test` (52 DB-gated tests skip); backend-integration PG16 job runs the
52 opt-in tests on a fresh DB (Flyway V1–V37 + Hibernate validate) — but nothing fails
if they condition-skip (H4). No surefire/failsafe/jacoco config in `pom.xml:85-92` at
all — a future `*IT` test would never run under any phase.

| Sev | Finding | Evidence |
|---|---|---|
| Critical | **Reports read-model impls have ZERO tests** — only test file mocks them away; impls run raw SQL over other modules' tables (`attendance_record`, `payroll_runs`, `candidate`) — wrong tenant predicate ships green | `ReportsControllerTest.java:53-56`; `ReportQueryServiceImpl.java:152,278,304`; reports = 55 main / 1 test file / 5 tests |
| Critical | Default suite proves almost no JPA/SQL behaviour; 111 repos mock-fed; `@SpringBootTest` only in opt-in classes. TASKS itself records a runtime-only escape (`lower(bytea)` 500) the unit suite missed | `EmployeeServiceImplTest.java:67-73`; `PayrollRunServiceImplTestBase.java:60-71`; `TASKS.md:236` |
| High | Frontend effectively untested where it computes money: 2 files/24 cases vs 481 src files; UI-used `form16.ts`, `chapter-vi-a.ts`, `tax-certificate.ts`, `statutory-presets.ts` untested; no component/e2e tests (no playwright/cypress/vitest/jest in deps) | `Form16PartB.tsx:15-16`; `TaxCertificatesTab.tsx:18`; `PtPresetPicker.tsx:8` |
| High | RLS proven on a sample, not enumerated: 8 tests assert `department` only; no test asserts every tenant table has ENABLE+FORCE RLS / exactly one policy → a V38 table without RLS passes all tests | `RlsTenantIsolationIntegrationTest.java:74-158`; `SchemaMigrationVerificationTest` doesn't check RLS |
| High | Controller gates asserted only for ~19 of 100 controllers (MockMvc in 10 files; host-binding covers ~10 endpoint groups); service tests bypass controller gates by constructing actor contexts directly → typo'd/missing permission in ~80 controllers invisible | `TenantHostBindingIntegrationTest.java:112-288`; `ReportsControllerTest.java:85-93` (the good pattern) |
| High | 52 DB-gated tests (9 files) can silently stop running: env-gated `@EnabledIfEnvironmentVariable`, CI provides DB but asserts nothing about counts; surefire reports them skipped, build stays green | `ci.yml:47-71`; TASKS miscounts them (44/45 vs 52) |
| Medium | ArchUnit gaps: `auth` excluded from sources/targets (`ModularArchitectureTest.java:33-37`), `allowEmptyShould(true)` on both rules (:57,69,76), `common`/`auth`/`platform.infrastructure` unrestricted as sources (clean today, unguarded tomorrow); blind to string-SQL cross-module coupling (13 JdbcTemplate files) | `ModularArchitectureTest.java:33-76` |
| Medium | Full `/v3/api-docs` over all 100 controllers never exercised — slice test boots one controller (`OpenApiDocsSliceTest.java:34-66`); the exact Wave-F 500 defect class can recur undetected | `OpenApiDocsSliceTest.java:34-66` |
| Medium | 3 verify-dominant sensitive tests assert mock interactions not outcomes (`ContractorPortalRlsBindingTest` 8 verify/2 assert — mocks the very binder it claims to prove) | `ContractorPortalRlsBindingTest.java:41,81-83` |
| Medium | Date/TZ slow flake: 122 `now()` uses in 16 files, 25 holder-sets vs 15 clears, "2026" hardcoded in 143 files; dev needed `-Duser.timezone=Asia/Kolkata`, CI sets no TZ (UTC runners) | `ci.yml` (no TZ env) |
| Medium | 3 migration tests pin SQL *text* not semantics; thin modules: approvals (49 main/23 tests, workflow impl untested), performance (41/21), recruitment-analytics impl = 1 test, tenantworkspace 0 tests/no impl (likely dead) | `PayrollJournalMigrationV31Test` etc. |
| Low | Redis always faked in tests (faithful fake, but no real-Redis smoke); constant-pinning tests (ErrorCodes/ApiResponse/OpenApi config) legitimate but low-value; TASKS counts unreliable as evidence | `LoginRateLimiterRedisTest.java:30-31` |

Hygiene positives: 0 `@Disabled`, 0 `Thread.sleep`, 0 `Exception.class` asserts,
0 mock-the-SUT files (heuristic), run-unique tenants in integration tests, offline
`SchemaBaselineTest` guard in default suite. **Payroll oracles are genuinely
independent** (hard-coded expected rupees, e.g. PF 6000/EPS 25000/net 78800 at
`PayrollEngineCoreTest.java:39-46`) — not snapshots. Per-module: payroll 295 main/682
tests (strongest), employees 168/212, auth 94/130; weakest: reports (above),
approvals, performance, recruitment analytics.
**Bottom line:** green reliably means the pure-logic core matches its oracles. Green
does *not* mean reports SQL is tenant-safe, ~80% of controller gates are correct, RLS
covers every table, `/v3/api-docs` generates, or the frontend computes tax correctly.
## 9. Performance & scalability

Scale key 10 / 1k / 100k employees per tenant. PROVEN = loop/query confirmed by reading.

| Sev | Finding | Evidence |
|---|---|---|
| Critical | **Payroll compute:** ≥3 queries/employee (YTD, FBP, arrears) + 1 save/employee, all in **one transaction**; O(E×D) loan due-scan; whole tenant held in heap. 10k employees ⇒ 30k+ queries + 10k inserts on one pooled connection; 100k infeasible | `PayrollRunServiceImpl.java:761-795`; `PayrollRunComputeAssembler.java:500,618,769-771,1420-1421,1491-1502`; `ArrearsEnrollmentSupport.java:649-650` |
| Critical | **Leave accrual nightly job:** types×balances nested loops, 2 queries/balance (+1 in expiry), sequential tenants (bound 10,000) on single-threaded scheduler — also starves the 5s job-queue poll when it overruns | `LeaveAccrualServiceImpl.java:178,234-275,332-359`; `LeaveAccrualWorkerJob.java:40,67`; `WorkerScheduler.java:38-42` |
| High | Overview/dashboard loads all employees + runs the identical 14-day attendance query **twice** + 31× MonthDay per employee; per request, no caching | `OverviewServiceImpl.java:75-123,160-196,304-334` |
| High | Reports aggregate in Java over whole tables; attendance report returns unbounded per-employee array; headcount CSV computes the report **twice** | `ReportQueryServiceImpl.java:63-96,150-216,233-238,302-310,359-363` |
| High | Biometric ingest ~12 queries + 4 saves + **flush per punch event**; checkpoint+device read/write per event (batch cap 500) | `BiometricEventServiceImpl.java:73,133-140,209-262,413-425,535-569` |
| High | Employee CSV export: `PageRequest.of(0, Integer.MAX_VALUE)`, whole CSV as `List<String>` + join; one query per distinct manager | `EmployeeImportExportServiceImpl.java:100,127-156,407` |
| High | Run-detail/payslip lists load entire run (incl. `calculation_snapshot` TEXT) then `subList` in memory to return 100 | `PayrollRunServiceImpl.java:289-294`; `PayslipServiceImpl.java:74-78,139-145`; FE `PayrollRunDetail.tsx:107` |
| High | **Lifecycle tasks accept `pageSize=100000`** — the one unclamped list (`@Max(100)` unenforced: no `@Valid` on GET params); frontend `DataTable` renders all rows, no virtualization anywhere | `TaskServiceImpl.java:57-69`; `TaskController.java:51-59`; `TaskListQueryDto.java:17` |
| Medium | Bounded N+1s: employee list (≤100 manager lookups/page, `EmployeeDetailSupport.java:113-115,248-259`); poll list (1 options query/poll, `PollServiceImpl.java:86-87` — announcements batch correctly by contrast) | as cited |
| Medium | Search/pickers: `lower(col) LIKE '%q%'`, no `pg_trgm`/functional index; employee-options scans tenant per search | `GlobalSearchServiceImpl.java:53-92`; `EmployeeRepository.java:88-93` |
| Medium | **Zero application caching** (no `@Cacheable`/cache starter); Redis only for job queue + login limiter | grep over `backend/src/main/java`; `pom.xml:24-93` |
| Medium | Missing indexes on hottest predicates: payslips by run/employee (only `(tenant_id,id)`), salary structures by employee/effective, attendance by `(tenant_id,date,status)`, employee directory by status/name/dept (overlaps §4's 12-table list) | `V17__payroll_arrears.sql:89-90`; `V1:167`; `V2:608,611` |
| Medium | SSE notifications: single-JVM map, one heartbeat thread iterating all streams every 25s; multi-replica push silently absent (5-min poll reconciles) | `NotificationStreamServiceImpl.java:41-52,164-183`; `:29-33` |
| Low-Med | Whole-file `byte[]` up/down (5MB docs cap; ~500MB heap per 100 concurrent downloads); platform-admin `findAll()` dashboard/monitoring scans | `DocumentController.java:56,102-167`; `LocalDocumentStorageService.java:92,114`; `DashboardServiceImpl.java:109,118` |
| Bonus bug | **Multipart limits unset everywhere** → Boot defaults (1MB file/10MB request) silently pre-empt app caps: >1MB document uploads fail despite the 5MB app cap (likewise 2MB import) | no `multipart` keys in `backend/src/main/resources`, `deploy/`, `.env.example` |
| Note | Payroll internal caps silently truncate at scale: paid-runs/loans page 1000 (`PayrollRunComputeAssembler.java:1392-1393,1463-1465`) — correctness-adjacent ceiling | as cited |

Config measured: Hikari pool **unset → default 10**; Tomcat threads unset (200);
`open-in-view: false` (good); daily-ops cron 02:00; job-queue poll every 5s
(max-attempts 3, stall PT15M); scheduler pool unset → **single thread** shared by
daily-ops + queue poll; SSE TTL 10min/heartbeat 25s/max 5 per user; FE query defaults
staleTime 15s, retry-once, no focus refetch.
Frontend: `employees/options?limit=200` fetched from 22 sites under ≥10 different
cache keys (and silently caps at first 200 with no ordering — backend cap 500);
`pageSize=100` at 8 sites into non-virtualized `DataTable`; 361/481 files
`"use client"` but route-level `React.lazy` (22 pages) mitigates; payroll page
statically bundles all 13 tabs incl. 1064/1080-line tab files; largest components
concentrated in payroll; **zero `<img>`/`next/image`** (no image debt); fine-grained
zustand selectors — no context re-render storm. Positive controls: pageSize≤100
clamped/rejected nearly everywhere else (F8 excepted), announcement/payslip batching
correct, no proven lazy-collection N+1.
