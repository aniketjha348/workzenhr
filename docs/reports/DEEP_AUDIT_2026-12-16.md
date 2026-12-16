# Deep Audit — WorkZenHR (2026-12-16)

**Scope:** backend (Spring Boot), frontend (Next.js), deployment/CI, database/RLS, payroll, dependencies.
**Method:** source review plus full in-session test runs; the prior audits (`CODEBASE_AUDIT_2026-12-11.md`, `AZ_TEST_2026-12-15.md`) were re-verified item by item against the code rather than trusted. Tree at `42ef1cf` plus same-day uncommitted frontend fixes.
**Limits:** the dedicated payroll specialist pass did not complete (usage limit); payroll findings below come from direct inspection of `PayrollRunComputeAssembler` and related code. No live penetration testing; DB-gated integration suites (59 tests) skip without a disposable database.

## Baseline (measured 2026-12-16)

- **Backend:** `./mvnw test` → 2,456 tests, 0 failures, 59 skipped (DB-gated), BUILD SUCCESS.
- **Frontend:** `tsc --noEmit` clean, 766 pass / 1 skip / 0 fail across 40 files, ESLint clean, `next build` succeeds (17 routes, PPR).

## Prior-audit findings — re-verified status

**Fixed (verified in code):**
- Letters `letters:manage` authorization; tax-profile/proof IDOR; payslip scope by `payroll:read_all`; webhook SSRF (scheme/host/IP validation, re-validated at delivery, no redirects); X-Forwarded-For trust in both rate limiters (uses container-resolved remote address).
- CSRF double-submit now enforced on `/auth/**` cookie mutations (`ServerIdentityBoundaryFilter:77-92`, constant-time compare); session cookie host-only/HttpOnly/SameSite=Lax/Secure-on-HTTPS; TOTP replay protection; lockout includes wrong TOTP codes; MFA confirm/disable and change-password throttled.
- Prod hardening: Swagger disabled, biometric root mode forced off, payroll attendance feed fail-closed, custom-field key required (`application-prod.yml`).
- Deploy hygiene: compose ports loopback-only, both images multi-stage/non-root/healthchecked, lockfile-faithful frontend build, `.dockerignore` present.
- Contract fixes: salary structures / tax certificates / payroll rules normalization, tax-cert multipart import and byte-stream download, payslip DTO enrichment + `scope=ALL`, loan DTOs, TDS-return reconciliation shape, dual `total`/`totalPayslips`.
- Role administration is a real implementation; self-serve signup is implemented (`SelfServeProvisioningAdapter`); public vitals endpoint exists; reports SQL is tenant-scoped.
- DB: V1–V47 applied; 112 tables, **112 RLS-enabled, 105 FORCE**; the 7 non-forced tables have no `tenant_id` (global platform tables) — parity confirmed against the live Neon database.

**Open / partial:**
- **Login host binding (F3)** — host-resolved tenant scopes candidates and suspended hosts are blocked, but apex/unknown hosts still accept any tenant's credentials. Session is bound to the user's own tenant and the boundary filter blocks cross-host API use, so there is no data access; fail-closing is a deliberate product decision still pending.
- **Employee PATCH explicit-null clear** unsupported by design (`EmployeePatchRequest` docs; `EmployeeServiceImpl`).
- **Contractor portal:** no per-account lockout on the password exchange (IP throttle only); legacy NULL-expiry tokens never expire; password exchange does not rotate the long-lived token.
- **Secrets at rest:** TOTP secrets stored plaintext (`tenant_user`, `platform_user`); webhook HMAC secret plaintext.
- **MFA setup** (`/mfa/setup`) is unthrottled and requires no password re-auth.
- **Platform admin APIs bypass the forced-password-change gate** (`PlatformActorResolver.requirePlatformUser` checks scope + rank only, while `CurrentUserProviderImpl` enforces it for tenant APIs). A temp-password platform session can call console APIs before rotating. *(NEW, Medium)*
- **Global search** returns all document names/categories without `documents:read` or a visibility filter (`GlobalSearchServiceImpl:82-88`). *(NEW, Medium)*
- **Slug-check / workspace lookup** unthrottled → tenant-slug enumeration oracle. *(NEW, Low)*
- **Tenant-scoped transactions fall back to a platform BYPASSRLS binding** when no session/host/machine tenant is present (`TenantScopedTransactionManager.resolveBinding`); worker jobs run under it (`JobQueueExecution`). Mitigated by explicit predicates, but fail-open by convention.
- **Auth policy gaps:** 8-char letter+digit password policy; distinct "temporarily locked" 403 (account oracle); `/auth/verify-email` unthrottled; resend-verification returns the raw token when mail is unconfigured; maker-checker OWNER/null bypass (`PayrollMapper.requireNotSelfApproval`).
- **Schema:** 22 date-ish columns still `varchar`; tenant uniques non-partial vs soft delete; CHECK coverage thin (11 CHECKs vs 41 status/type columns in V1); no backups/monitoring/log rotation/resource limits in the compose path.

## Performance

- **Payroll YTD N+1 remains:** `ytdFor` runs one payslip query per employee inside the compute loop (`PayrollRunComputeAssembler:1427`, up to 200 rows each). Structures, tax profiles, proofs, paid-run ids, loans and FBP plans are preloaded; per-employee FBP queries remain when FBP is used.
- **Leave accrual:** ~3 queries per balance (`LeaveAccrualServiceImpl` posting loop).
- **No caching layer** anywhere (`@Cacheable`/Caffeine absent) — fine at current scale, a known ceiling.

## Timezone

- ECS task definition sets no `TZ`; 31 `LocalDate.now()` / 105 `LocalDateTime.now()` call sites use the server zone (UTC on ECS) for business dates (expense windows, report year filters, default dates).
- Punch/attendance correctly resolves the tenant zone (`PunchServiceImpl:104,195`); the frontend's business "today" is browser-local while tenant-TZ helpers exist but are unwired.
- DB mixes `now()` timestamps (91 uses) with `varchar` date columns; the JDBC session timezone is not pinned in config.

## Deployment / CI

- **Production:** AWS ECS `workzenhr-core-java` (task def rev 57, verified) and `workzenhr-web`, desired count 1 each; Neon Postgres (Singapore); S3 documents; ALB + ACM.
- **Gaps:** Actions pinned by tags, not SHAs; `ci.yml` has no `permissions:` block, no `concurrency`, runs every branch twice, and never runs lint; Docker base images float (no digests); OWASP plugin unpinned with `failOnError=false`; NVD key passed in argv despite the comment; suppression regexes broad with no expiry; Maven wrapper has no `distributionSha256Sum`; Dependabot does not cover compose images; `apk upgrade` makes runtime images non-reproducible.
- **Compose path defects:** frontend is built with the default `NEXT_PUBLIC_BASE_DOMAIN` (not passed from env), and none of the `WORKZENHR_MAIL_*` vars are forwarded, so mail silently stays disabled.
- **`.env.example` drift:** `STORAGE_DRIVER`, `S3_BUCKET`, `S3_REGION`, `MANAGEMENT_ADDRESS`, `MANAGEMENT_PORT` are consumed but undocumented.
- No coverage gate on either stack.

## Supply chain

- **Spring Boot 3.5.16** is OSS end-of-life (2026-06-30; final 3.5 release). Two Spring Framework 6.2 CVEs are suppressed in `.trivyignore`: CVE-2026-47884 (9.8, XsltView SSRF/RCE — unreachable, no XsltView usage) and CVE-2026-47890 (Low, SSE fragment corruption). No OSS patch path exists until the Boot 4 / Framework 7 migration.
- **exceljs transitives:** `glob@7.2.3` and `uuid@8.3.2`, both moderate, below the CI gate (`bun audit --audit-level=high` passes).
- **swagger-ui** bundles DOMPurify 3.4.17 (High CVE suppressed; Swagger UI disabled in prod).
- `backend/cp.txt` is tracked, stale, and contains local machine paths.

## Frontend / contract

Prior criticals are fixed (normalizers, multipart, download envelope, payslip scope/DTOs, loan DTOs). Remaining: dead error-code branches (`INSUFFICIENT_BALANCE`, `OVERLAP`, `SLUG_TAKEN` never emitted by the backend), attendance-correction wall-clock mismatch between frontend ISO timestamps and backend `LocalDateTime`, signup 422 `details.issues` never returned, silent pagination truncation (recruitment 100, leave approvals 50, payroll runs 50), employee pickers capped at 200, fragmented employee-option query keys, CSP `'unsafe-inline'` in production, ESLint guardrails largely disabled.

## Payroll

- V1–V47 migrations reviewed for payroll tables; PT/TDS/loan logic inspected; leave-accrual ledger dedupe keys make re-runs idempotent (duplicate risk only during overlapping deploys).
- Frontend payroll calculators have core-engine and financial-year tests, but `form16.ts`, `chapter-vi-a*.ts`, `tax-certificate.ts` and the statutory presets are untested; there is no Java↔TS calculator parity fixture.
- Payroll dark-window: no statutory-acknowledge UI despite backend endpoints (flag defaults off).

## Same-day UI fixes (verified, uncommitted)

The UI audit's 10 findings were fixed: signup `h1`; `NEXT_PUBLIC_BASE_DOMAIN` instead of the hardcoded example domain; a sign-in workspace finder in the marketing navbar; paid plans disabled with a sales-walkthrough hint; slug-check failure no longer dead-ends; terms link; footer link target sizes; all arbitrary `text-[Npx]` replaced by tokens; `ContractorsTab` (1171→534) and `FbpTab` (1080→646) split with a `max-lines` ESLint ratchet; `app/loading.tsx` added. Verified by typecheck, lint, 766 tests and a production build.

## Priority

1. Commit the frontend fixes; re-run the browser probes after deploy.
2. Platform `mustChangePassword` gate + global-search document permission (Medium security).
3. Schedule the Spring Boot 4 / Framework 7 migration (EOL branch has no OSS fixes).
4. CI hardening: `permissions:`, SHA-pinned actions, lint step, concurrency, `ci.yml` push limited to main.
5. Payroll YTD N+1 at scale (batch the per-employee payslip query).
6. Timezone: pin `TZ`/JDBC session zone and route business-date logic through the tenant zone.
7. Contractor portal lockout + token rotation; encrypt TOTP and webhook secrets at rest.
8. Decide F3 (fail-closed login host binding) + tenant-host login UX.
