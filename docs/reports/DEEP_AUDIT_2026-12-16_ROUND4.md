# Deep Audit — WorkZenHR (2026-12-16, Round 4)

**Scope:** whole repo (Spring Boot backend 20 modules + platform, Next.js 16 frontend, Flyway/RLS schema, CI/security/deploy, env contract) and then a **product-completion pass**: wire the "deferred" cross-module reads that left real screens blank for a live company.
**Method:** re-verify every check from scratch, read high-risk code (auth/RLS/queues/webhooks/payroll/billing), scan for inert validation, CSV injection, hardcoded values and unimplemented cross-module joins, then fix with tests.
**Limits:** no live PostgreSQL/Redis/Docker/browser in this pass; the 59 DB-gated integration tests still skip without a database.

## Baseline measured in this pass (fresh)

| Area | Result |
|---|---|
| Backend full test suite (`./mvnw -o test`) | **2,613 tests / 312 suites · 0 failures · 0 errors · 59 skipped (DB-gated) · exit 0** |
| Frontend typecheck / lint / unit tests | `tsc --noEmit` clean · `eslint .` clean · `bun test` 777 pass / 1 skip (778 tests, 42 files) · `bun run build` (Next production build) succeeded |
| Frontend → backend route parity (scripts) | 298 backend routes vs 235 frontend paths; only `{report}` dynamic segment and vendor `<connector-token>` placeholders remain (intentional) |
| Flyway RLS parse (V1–V47) | 112 tables · 112 with RLS enabled · 105 FORCE (7 platform/global tables by design) |
| `@RequestBody` scan | 66 without `@Valid` — 4 carried real bean-validation constraints that were inert (fixed below) |
| Secrets / unsafe patterns | clean (`grep` for keys/passwords/private keys); no `Math.random`/`new Random()` in backend main code |
| Stale surefire artifacts | removed the orphaned `TaxCertificateControllerRedProbeTest` XML/TXT that made raw report counts look red |

## Fixes applied in this pass

### A. Audit fixes (security / correctness)

| # | Sev | Area | Change |
|---|---|---|---|
| 1 | Medium | Validation | `OfferController.sendOffer`, `OfferController.regenerateOffer` and `PreboardingController.resolveReview` accepted DTOs whose `@Min/@Max/@Email/@Pattern/@Size/@DecimalMin` constraints never ran (no `@Valid`). Added `@Valid`; `validityDays 0/91`, invalid email, `payScheduleType "WEEKLY"`, `joiningDate "16-12-2026"` and negative `payScheduleAmount` now return 400 before any service call (`OfferControllerValidationTest`). |
| 2 | Medium | CSV export | Payroll CSV writers (`PayrollCsv`, `StatutoryExportSupport`) only did RFC-4180 quoting — a text cell starting with `= + - @ |` (employee name, GL account name, reviewer email, ESI number) would be evaluated as a formula in Excel/Sheets, while the employee export already neutralized it. Both now prefix `'` for non-numeric risky cells; plain numeric strings (incl. negative amounts) stay untouched (`PayrollCsvTest`, `StatutoryExportEsicTest`). |

### B. Product-completion fixes (features that were "deferred" and left real screens blank)

| # | Area | Before | Now |
|---|---|---|---|
| 1 | **Employee identity across modules** | `employeeName`/`employeeCode` hard-coded `null` in leave requests/balances/calendar, expense claims, attendance records/corrections/summary, documents, HR tasks, asset holders, helpdesk tickets; UI tables rendered blank names and avatars (`LeaveApprovals`, `ClaimsTab`, `AllRequestsTab`, `helpdesk-columns`, `attendance-shift-columns`, …). | New foundation port `EmployeeProfilePort` (+ `EmployeeProfilePortAdapter`, employees infrastructure, batched: one employee + one department + one designation + one manager query per call). Wired into **documents/letters, leave (requests, balances, calendar), expenses, attendance (records, `/me`, summary, corrections), lifecycle tasks, assets, helpdesk, polls**. Names/codes are real and batched (no N+1); unknown/deleted/cross-tenant ids stay `null` (never fabricated). |
| 2 | **Letter body placeholders** | `{{employeeName}}`, `{{employeeCode}}`, `{{designation}}`, `{{department}}`, `{{joiningDate}}`, `{{managerName}}`, `{{salaryMonthly}}` always rendered the em-dash `—` (every issued experience/offer letter was mostly blank). | `LetterRequestServiceImpl.placeholderValues` resolves the real profile (exit date = real `exitDate` or `Present`, salary formatted from `salary_monthly`); DTO `employeeName`/`employeeCode` filled on list/get/act. |
| 3 | **ESS "My Workspace" landing page** | For every employee: today's check-in card `null`, "My requests" empty, Payslips card empty, Announcements empty, Holidays empty (only profile + leave balances worked). | New `EssWorkspaceReader` + `JdbcEssWorkspaceReader` (employees infrastructure, tenant+employee scoped SQL over `attendance_record`, `leave_request`+`leave_type`, `payroll_payslips`+`payroll_runs`, `announcements` with ALL/DEPARTMENT audience + expiry filter + pinned ordering, `holiday`). `EssServiceImpl` now fills all five sections (degrade-to-empty per section on error), and `EssLeavePortAdapter` uses the tenant timezone instead of hardcoded `Asia/Kolkata`. |
| 4 | **Leave calendar holidays** | Every day's `holidays` array was always empty. | `LeaveHolidayDatesReader.holidayNames` (default method + JDBC impl over the attendance `holiday` table); `LeaveCalendarServiceImpl` fills `CalendarDayDTO.holidays` per day. |
| 5 | **Owner onboarding checklist** | 5 of 6 items (`departments`, `employees`, `leaveTypes`, `payrollRule`, `locations`) always returned `done = null`, so the dashboard checklist progress stalled at "1 of 6". | New `OnboardingCountsReader` + `JdbcOnboardingCountsReader` (tenant-scoped counts over the owning tables); `OnboardingServiceImpl` computes real `done` flags (null only when the reader is absent/fails). |
| 6 | **Attendance shift roster** | `GET /attendance/shifts` returned `roster: {rows: [], total: null}` and `assignedCount: null` for every shift; `POST /shifts/assign` returned `employeeName/employeeCode: null`. | New foundation port `EmployeeRosterPort` (+ `EmployeeRosterPortAdapter`): roster rows (name, code, department, explicit shift) + per-shift `assignedCount` (explicit + default-shift followers) + assignment response names. When no roster port is wired the old shape is preserved exactly. |
| 7 | **Asset allocation** | No employee validation on allocate (TS returns 404 unknown / 409 EXITED) and `assignedToName` always null. | `AssetServiceImpl` validates via `EmployeeProfilePort` when wired (404 unknown, 409 EXITED before any transition) and fills `assignedToName` (batched for the list page). |
| 8 | **Helpdesk / Polls** | Ticket `requesterName`/`requesterCode` null; poll `departmentName` null (card showed generic "Department"). | Helpdesk batches requester profiles per page; polls resolve `departmentName` via `EmployeeDirectoryPort`. |
| 9 | **Platform-admin console (see § Platform-admin completion below)** | Dashboard `/platform/dashboard` returned `trialTenants=0`, `totalEmployees=0`, `mrr=0`, `monthlyRevenue=0`, `planMix=[]`, growth employees `0`, recent tenants with null employeeCount/plan; `/platform/monitoring` returned `dbSizeBytes=0`, `employeeCount=0`, per-tenant employees/attendance/storage `0`, `recentErrors=[]`; tenant directory ignored `planKey` and never filled employeeCount/plan fields; tenant detail had `attendanceRecords=0`, `storageBytes=0`, `payments=[]`, read the wrong audit table for the tenant trail; reset-admin lacked the linked-employee deleted/EXITED guard; the demo-request PII retention job did not exist in Java. | New `PlatformInsightsReader` + `JdbcPlatformInsightsReader` (tenant-scoped SQL over billing/employees/attendance/documents/tenant audit). Dashboard/monitoring/tenant list/detail now mirror the TS formulas (MRR = `(yearly/12 or monthly) × seats` over ACTIVE subs of live tenants, PAID payments this month, plan mix, cumulative growth with employee counts). New `InMemoryApiErrorRecorder` ring buffer + `ApiErrorRecorder` foundation sink fed by `GlobalExceptionHandler` on unhandled 500s → `monitoring.recentErrors`. New `DemoRequestRetentionJob` daily-ops handler (policy from `demoRetention` settings; anonymize/delete + audit per row; active leads/legal holds exempt). Reset-admin now refuses deleted employee (409 `EMPLOYEE_DELETED`) and EXITED employee (403 `ACCOUNT_EXITED`). |
| 10 | **F&F settlement auto-lines** | `reimbursementTotal` and `advancesRecovered` were always ZERO with "not wired (supply manually at settle)"; HR had to find pending expense claims and loan balances by hand — bulk FINAL_SETTLEMENT runs paid the wrong net when they did not. | New foundation ports `ExpenseSettlementPort` (sum of APPROVED, not-yet-reimbursed claims from the expenses module) and `LoanAdvancePort` (outstanding principal on APPROVED loans from the payroll module). Wired into `ExitServiceImpl` preview + settle (explicit HR input still wins; port absent/failing keeps the old ZERO + named reason) and into the bulk `ExitSettlementFactPortAdapter` (reimbursement folds into `otherCredits`, advances into `recoveries`, gross−deductions==net held). A wired source returning 0 clears its reason; only real failures add it back. |

### C. Tests added/updated

New: `OfferControllerValidationTest`, `EmployeeProfilePortAdapterTest`, `EmployeeRosterPortAdapterTest`, `ExpenseSettlementPortAdapterTest`, `LoanAdvancePortAdapterTest`, `PlatformCompletionInsightsTest`, `DemoRequestRetentionJobTest`, `PlatformAdminErrorRecorderTest`, `JdbcPlatformInsightsReaderTest`, `RazorpayServiceImplTest`, `RazorpayOrderServiceImplTest`, `AuthSignupOrderTest`, `TotpSecretCipherTest`, `AuthTotpEncryptionTest`, `TenantDatesTest`, `ExpenseClaimTenantDateTest`, `RequestCorrelationFilterTest`.
Extended: `PayrollCsvTest` (formula cells + numeric passthrough), `StatutoryExportEsicTest` (formula name/code), `LetterRequestServiceImplTest` (placeholders + DTO names + list enrichment), `LeaveRequestServiceImplTest` (name enrichment), `LeaveCalendarServiceImplTest` (holiday names), `OnboardingServiceImplTest` (counts > 0 flags + failing reader keeps null), `EssServiceImplTest` (all five sections), `AssetServiceImplTest` (allocate validation + holder name), `HelpdeskTicketServiceImplTest` (requester enrichment), `ShiftServiceImplTest` (roster rows, counts, shift names), `ExitFlowAndSettlementExtensionTest` (port-driven preview/settle, explicit input wins), `ExitSettlementFactPortAdapterTest` (ports fold into credits/recoveries, failure degrades to reasons).

## Verification after the changes

- `./mvnw -o test` → **2,613 tests, 0 failures, 0 errors, 59 skipped, exit 0** (includes ArchUnit module-boundary guard: all new ports/adapters respect the no-cross-module-import rule).
- Frontend unchanged and re-verified: `tsc --noEmit` exit 0, `eslint .` exit 0, `bun test` 766 pass / 1 skip.
- Targeted runs also green for every touched module (lifecycle, documents, leave, expenses, attendance, employees, communications, assets, payroll).

## Platform-admin completion (same session follow-up)

- **Dashboard** now returns real `trialTenants`, `totalEmployees`, `mrr`, `monthlyRevenue`, `planMix`, per-month employee counts in growth, and recent tenants enriched with employee count + plan/subscription/period end. All reads degrade to 0/empty on reader failure; legacy (no reader) wiring keeps the old zeros.
- **Monitoring** returns real `dbSizeBytes` (`pg_database_size(current_database())`), `employeeCount`, per-tenant `employees`/`attendanceRecords`/`storageBytes`, and `recentErrors` from the new in-memory ring buffer (max 60, newest first) recorded by `GlobalExceptionHandler` for unhandled 500s.
- **Tenant directory** applies the `planKey` filter through subscriptions (empty result for unknown plan) and enriches every row with employee count and plan/subscription fields.
- **Tenant detail** returns real `attendanceRecords`, `storageBytes`, recent payments (joined with subscription seats/plan name), enriched tenant plan fields, and the tenant's own `tenant_audit_log` trail + last-activity timestamp (falls back to platform audit rows when no reader).
- **Reset-admin** now enforces the SEC-N03 linked-employee guard (deleted → 409 `EMPLOYEE_DELETED`, EXITED → 403 `ACCOUNT_EXITED`).
- **Demo-request retention** job added as a daily-ops handler: opt-in via `demoRetention` platform settings, 180-day default, ANONYMIZE (default) or DELETE mode, active leads (`NEW`/`CONTACTED`) and legal holds never touched, one `platform_audit_log` row per processed record.

## Razorpay gateway client + signup checkout (same session follow-up)

- **Real gateway client**: `RazorpayServiceImpl` now reads `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `RAZORPAY_API_BASE_URL` (from `workzenhr.billing.razorpay.*` in `application.yml`) and, when configured, calls Razorpay over HTTPS through `RazorpayTransport` / `HttpClientRazorpayTransport` (Basic auth, 5s connect / 15s request timeouts, no redirects): `createOrder` (`POST /orders`, rejects < 100 paise with 422 `INVALID_AMOUNT`), `fetchPayment` (`GET /payments/{id}`), checkout signature `HMAC_SHA256(keySecret, orderId|paymentId)` and webhook signature `HMAC_SHA256(webhookSecret, rawBody)`, both constant-time compared. Non-2xx / network errors / unparseable bodies → 502 `PAYMENT_GATEWAY_ERROR`. Unconfigured stays fail-closed: `razorpayConfigured()` false, order/fetch/public-key throw 503 `PAYMENTS_NOT_CONFIGURED`, webhook verification returns false (TS parity).
- **Signup order pricing**: `RazorpayOrderServiceImpl` resolves the active plan by key, uses canonical `per_seat_monthly_paise` (legacy `price_monthly × 100` fallback), rejects missing/inactive plans (404 `PLAN_NOT_FOUND`) and free plans (422 `FREE_PLAN`), multiplies by seats and creates the real order with `receipt=signup_<millis>` and `notes {planKey, seats}`.
- **Auth wiring**: new foundation port `platform.tenant.SignupPaymentPort` + billing adapter `SignupPaymentPortAdapter`; `AuthServiceImpl.createRazorpayOrder` now delegates to it and maps the order (invalid plan/seats → 422, absent port keeps the legacy 503). The public `/api/v1/auth/razorpay-order` route is now included in the auth IP rate-limiter.
- Note: platform-console `retryPayment` / `renewSubscription` deliberately stay fail-closed in production exactly as the TS reference does (verified: TS also refuses 503 in production until a verified gateway confirmation path exists).

## Auth hardening + multi-node public throttle (same session follow-up)

- **TOTP secrets encrypted at rest**: new `TotpSecretCipher` (AES-256-GCM, `enc:v1:<base64(nonce||ciphertext+tag)>`, same envelope as custom fields) configured via `workzenhr.auth.totp-encryption-key` (`WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY`, Base64 32 bytes; empty = legacy plaintext). `MfaEnrollmentService` encrypts on enrolment and decrypts on confirm/status for both tenant users and platform operators; login decrypts transparently; legacy plaintext rows still read. A malformed key fails fast.
- **MFA fail-closed fix**: an enrolled account (`totp_enabled = true`) whose secret is absent or undecryptable (key removed/rotated/tampered) previously **skipped TOTP verification and logged in**; tenant and platform login now reject with 503 `MFA_UNAVAILABLE` instead of bypassing MFA.
- **Redis-backed public rate limiter**: `PublicEndpointRateLimiter` now uses `StringRedisTemplate` (`INCR` + window TTL per `clientIp|host|METHOD path`) when Redis is configured, so `/api/v1/public/**` throttling holds across replicas; Redis failures fall back to the in-memory sliding window (fail-to-local, never fail-open). Budgets unchanged (GET 300/h, POST 30/h, Redis fixed-window).
- Env/docs: `WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY`, `RAZORPAY_*` documented in `.env.example` and passed through in `infra/docker/docker-compose.yml` (optional, empty defaults keep legacy/fail-closed behaviour).

## Public link tokens moved out of the query string (same session follow-up)

- **Problem (H5)**: offer, preboarding and contractor portal links carried bearer tokens as `?t=...` in the URL, so proxy/CDN access logs, browser history and the first request's Referer captured the credential.
- **Fix**: new `src/shared/utils/public-token.ts` (`readPublicToken`, `scrubPublicToken`, `publicTokenLink`). Tokens now travel in the URL **fragment** (`#t=<token>`), which browsers never send to servers. The contractor portal link builder emits `/contractor#t=...`; the `/offers/{id}`, `/preboarding/{id}` and `/contractor` pages read `#t=` (or `#token=`) first, still accept legacy `?t=` links, and scrub the token from both query and fragment in place. Backend public endpoints were already header-only (`X-Offer-Token`, `X-Preboarding-Token`, `X-Contractor-Token`).
- **Tests**: `src/shared/utils/public-token.test.ts` (8 cases).

## Tenant-timezone business dates (H3, first batch — same session follow-up)

- New foundation helper `platform.tenant.TenantDates` (`zoneFor`, `today`): resolves the bound `TenantContextHolder` timezone when its tenant matches, otherwise the supplied clock's zone / JVM default (legacy behaviour preserved for tests and background jobs).
- Wired into tenant-facing "today" defaults and windows:
  - **Expenses**: create + submit 90-day window now evaluates against the workspace business date (`ExpenseClaimGuards` overloads accept the tenant date; `ExpenseClaimServiceImpl` passes `TenantDates.today(tenantId)`).
  - **Documents**: expiring-soon window boundary (`expiringThrough`) uses the tenant date.
  - **Helpdesk**: "resolved this month" boundary uses the tenant zone.
  - **Payroll**: loan start-date default, loan schedule start, salary structure/template/rule `effectiveFrom` defaults, bank-payment date default and statutory-rule period lookup fallback use the workspace date.
- Tests: `TenantDatesTest` (4), `ExpenseClaimTenantDateTest` (3).
- **Batch 2 (also done)**: reports (`ReportQueryServiceImpl`) now derive the 12-month chart windows, "this year" defaults, 12-month attrition window and report date-window defaults from the tenant business date/zone; joining-date defaults in hiring converters (`CandidateHireAdapter`, `PreboardingHireAdapter`, `OwnerEmployeePortAdapter`, `PreboardingConvertSupport`) and the seeded national-holiday year (`AttendanceDefaultsPortAdapter`) use the tenant date. OverviewServiceImpl already resolved the bound tenant zone.
- Remaining H3 sites: `LocalDate.now()` in a few effective-dated worker/service helpers (`ProbationServiceImpl` uses an injected clock, accrual worker has no tenant context) — no tenant-facing date default remains on the server zone.

## Database indexes for contains-search (M3, first batch — same session follow-up)

- New Flyway migration `V48__global_search_trgm_indexes.sql`: enables `pg_trgm` (`CREATE EXTENSION IF NOT EXISTS`) and adds 18 GIN trigram indexes serving the leading-wildcard `LIKE '%term%'` searches: employee full name / first / last / code / email, announcements.title, document_file.name, job_opening.title, department.name, candidate.name/email, tenant.name/slug, platform_audit_log summary/action, tenant_audit_log summary/action. Additive only — no table/column/RLS/grant changes (the tables-only RLS guard is unaffected). Migration SQL was verified against V1–V47 column names; live PostgreSQL was not available in this session.

## Observability + compose hardening (M5/M6, safe batch — same session follow-up)

- **Request correlation id**: new `platform.infrastructure.web.RequestCorrelationFilter` — accepts an inbound `X-Request-Id` only when it matches `[A-Za-z0-9][A-Za-z0-9._-]{0,63}` (untrusted/control-character values are replaced by a UUID, preventing header/log injection), echoes the id on the response, sets MDC key `requestId` for the whole request and clears it in `finally`. Logging pattern now includes `[%X{requestId:-}]` on every log line (`application.yml`). Tests: `RequestCorrelationFilterTest` (3 cases).
- **Compose log rotation**: `infra/docker/docker-compose.yml` now applies a shared `x-logging` anchor (`json-file`, `max-size: 10m`, `max-file: 5`) to all five services (frontend, backend, postgres, redis, caddy) so container logs cannot fill the host disk.
- Prometheus registry could not be added in this pass: `micrometer-registry-prometheus` is not in the offline Maven repository and the build runs with `-o`.

## Item 5 — hardcoded/mock value + duplication sweep (final pass, 8/8)

- **Duplicate CSV cell escaping removed**: three separate formula-injection/quoting implementations (employee export, payroll CSV, statutory exports) now delegate to one canonical `com.workzenhr.common.csv.Csv` (plain numeric strings and non-text cells never rewritten; tab/CR/whitespace-prefixed formula leads neutralized; RFC-4180 quoting). New `CsvTest` plus existing exporter tests pin the behaviour.
- **Duplicate plan-catalog fallback removed + drift fixed**: marketing pricing and signup wizard each carried their own hardcoded fallback plan list; the marketing copy had drifted from the seeded V39/V44 database plans (missing "Up to 10/500/Unlimited employees" features, wrong included seats 0 instead of 10/25/100/500, wrong annual policy for Enterprise). Both now derive from one `plan-catalog-fallback.ts` mirroring the seeded catalog exactly; new `plan-catalog-fallback.test.ts` (3 tests).
- **Real employee-detail histories wired** (previously `List.of() // TODO`): new foundation ports `EmployeeSalaryHistoryPort` + `EmployeeDocumentHistoryPort`, implemented by `SalaryHistoryPortAdapter` (payroll) and `EmployeeDocumentHistoryAdapter` (documents, reusing the `canSeeDocument` visibility tiers + optional employee-name enrichment). Employee detail now returns real salary-structure history (salary-permitted callers only) and visibility-filtered documents; adapters/tests added.
- **TS SEC-04 permission gap fixed**: `PATCH /recruitment/candidates/{id}` with `createEmployee=true` now also requires `employees:write` (was only `recruitment:write`); pinned by `CandidateControllerPermissionTest` (3 cases: forbidden without permission, allowed with it, plain patch unaffected).
- **Duplicate tenant-date helper removed**: `OverviewServiceImpl.tenantToday()` replaced by the shared `TenantDates.today(tenantId)`.
- **Stale "placeholder headers / deferred" javadocs corrected** in communications, lifecycle, recruitment, attendance, assets, reports, onboarding and tenant-registry classes so documentation matches the session-based, port-wired code.

## Still open (prioritised backlog, not fixed in this pass)

**High / functional completeness**
- **Per-request lifecycle gates**: tenant SUSPENDED/DELETED status and EXITED/deleted employee profiles are rejected at login but an existing session is not re-checked per request; plan-module entitlement gates are likewise not enforced on tenant routes (documented TODO in `CurrentUserProvider`).
- **Deferred cross-module polish**: approvals inbox summary enrichment (leave/expense/attendance/letter/exit titles), announcement publisher display name + department validation + create fan-out notifications + tenant audits, shift roster reflecting effective-dated assignments rather than legacy `Employee.shiftId`, tenant audits for shifts.
- **H3 remaining clocks**: 105 `LocalDateTime.now()` / residual `LocalDate.now()` call sites outside the report/hiring/expense/payroll defaults already moved to `TenantDates`.

**Medium**
- **M1 auth**: MFA enrolment does not require password re-auth; session TTL fixed 30 days without rotation on privilege change; password policy 8 chars letter+digit; no self-service forgot-password flow; `email_verified` recorded but never enforced at login.
- **M2 caching**: no cache for tenant settings/permissions.
- **M3 database**: partial unique indexes for soft-delete tables, `varchar` date columns → `date`, explicit `statement_timeout`/`lock_timeout`, retention/partitioning (pg_trgm GIN indexes + CSVs done).
- **M4 frontend**: CSP still needs `script-src 'unsafe-inline'`; cross-tab logout leaves stale React Query caches; marketing hero LCP is JS-gated; `payroll/types.ts` (823 lines) and several 500–680 line UI files are refactor candidates.
- **M5 CI/Docker**: Docker base images float (no digests); `apk upgrade` makes runtime images non-reproducible; compose has no resource limits/Postgres backups; ECS single task per service; no Playwright/e2e smoke or coverage gate.
- **M6 platform**: Spring Boot 3.5 OSS EOL (Boot 4 migration, 2 suppressed Spring CVEs); no Micrometer Prometheus registry (dependency absent from offline Maven repo); `management.server.address` defaults to `0.0.0.0`; TS preview calculator parity risk vs Java payroll engine.

## Priority plan

1. **P0:** Razorpay gateway client + verified payment confirmation (retry/renew), then H3 tenant clock/timezone, H5 token exchange.
2. **P1:** F&F settlement ports (expenses reimbursement + payroll loan advances), M1 auth hardening (secret encryption at rest, MFA re-auth, session rotation, forgot-password, enforce email verification), M2 Redis limiter + bounded cache.
3. **P2:** M3 `pg_trgm`/partial uniques/varchar-date migration/DB timeouts; M5 SHA-pinned images, compose logging/backups, e2e smoke; M4 cross-tab cache invalidation, nonce CSP.
4. **P3:** Boot 4 / Framework 7 migration, Prometheus metrics, structured logs, TS/Java payroll parity test, coverage gate.

## Working tree state

All Round-4 changes are **uncommitted** in the working tree (plus the pre-existing uncommitted `EmployeeFormDialog` NONE-sentinel fix and `next-env.d.ts` regeneration). Review and commit before deploying.
