# Platform Completion Phase 2 (Money) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make money real: signup can only create a free workspace, Starter is a perpetual free plan, every tenant gets a self-serve Billing page that stays reachable when a subscription expires, upgrades go through a server-priced hosted gateway handoff and are applied only after verified settlement, downgrades/cancellations are scheduled at period end, and a daily lifecycle job expires trials, runs grace/dunning and queues idempotent reminder mail.

**Architecture:** Billing stays a self-contained business module (`backend/src/main/java/com/workzenhr/modules/billing`) that talks to other modules only through foundation ports in `platform.tenant`/`platform.worker`. New tenant-scoped HTTP surface `/api/v1/tenant/billing/**` is a thin controller over a new `TenantBillingService`; the existing platform billing services (`SubscriptionService`, `PaymentService`, `PlanService`, `PricingService`) are reused rather than duplicated. Gateway handoff uses Razorpay **Payment Links** (`POST /payment_links/` returns a hosted `short_url`, so no `checkout.js` and no CSP change); the callback signature is `HMAC_SHA256(key_secret, link_id|reference_id|link_status|payment_id)` and the amount is always re-read from the gateway payment before settlement. Settlement is the existing atomic `claimVerifiedPayment` path, extended so a settled invoice with a pending plan change applies that change in the same transaction. Lifecycle runs as a `WorkerJobPort` bean, fanning out per tenant exactly like `LeaveAccrualWorkerJob`.

**Tech Stack:** Java 25 / Spring Boot / JPA / Flyway / PostgreSQL 16 (backend, Maven), Next.js 16 / React 19 / Tailwind v4 + shadcn/ui (frontend, Bun tests), Playwright e2e (WSL only).

**Spec:** `docs/superpowers/specs/2026-12-22-platform-completion-design.md` (Phase 2 scope + Builder-check resolutions 1–8 and the plan-cap section)

## Global Constraints

- Backend check before every push: `cd backend && ./mvnw -o -B -ntp test` (Windows: `.\mvnw.cmd -o -B -ntp test`) and it must be `BUILD SUCCESS`.
- Frontend checks before every push: `cd frontend && npx tsc --noEmit`, `cd frontend && npx eslint .`, `cd frontend && bun test`.
- Styling: `rounded-lg`/`shadow-xs`, semantic status tokens only, no raw palette colours; reuse existing component patterns (`PageHeader`, `StatCard`, `StatusBadge`, `DataTable`, `InlineErrorMessage`, `Dialog`).
- No screenshot/snapshot assertions; keep existing pinned Playwright tests green.
- No secrets in code/commits: Razorpay key id/secret/webhook secret stay in env/Secrets Manager only. Tests use obvious fakes.
- Settlement only after gateway confirmation; never fabricate `PAID`. Manual/comped plan assignments are recorded on the subscription (`assignment_source`) and are never rendered as paid invoices.
- Migrations are additive (`V79`), keep existing RLS policies (new columns inherit them), and never rewrite existing data destructively.
- Server authority: tenant id always comes from `CurrentUserProvider`; amounts and seats are computed server-side; the browser never supplies a price.
- Keep existing routes/APIs/tests working unless the change is explicitly part of this plan (signup checkout is intentionally neutralized and its tests updated).
- ArchUnit: business modules never import each other; cross-module data goes through `platform.tenant`/`platform.worker` ports.
- Commits: plain subject + body, no attribution trailers. PR body has no generated footer. Cross-check `git status` for untracked files imported by changed files before committing.
- Do not run destructive Terraform/AWS commands in this phase.

## Review Focus

- Signup with a paid `planKey` is rejected server-side with a clear `FREE_PLAN_REQUIRED` error, and `POST /api/v1/auth/razorpay-order` can no longer start a paid signup checkout. Signup with the free plan still provisions a workspace.
- A fresh Starter workspace is `ACTIVE` with no trial and cannot be locked out by period expiry; a paid trial still ends in `PAST_DUE` and then Starter after grace.
- `billing:manage` exists as a permission; OWNER holds it through `*`; non-owner roles do not get it by default; the tenant Billing controller requires it on every endpoint.
- `GET /api/v1/tenant/billing/**` is exempt from the subscription-access denial only; unauthenticated, cross-tenant, non-ACTIVE-tenant and unverified-delivered requests are still rejected by `ServerIdentityBoundaryFilter`.
- A plan/seat upgrade creates a hosted payment link for the server-computed amount (with proration credit); the plan/seats are applied only after the callback signature verifies and the gateway payment is captured for the exact invoice amount. Replaying the callback settles once.
- A downgrade is scheduled at period end and refused when active employees exceed the target plan's `maxSeats`/`maxEmployees`; cancel takes effect at period end and lands on Starter, never a permanent lockout.
- Lifecycle reminders (trial ending, payment failed, plan expired) are queued at most once per relevant state via persisted timestamps and retried when mail fails; a mail failure never blocks a plan transition.
- Tenant Billing UI is reachable at `/app/billing`, gated by `RoleGate perm="billing:manage"`, shows honest states (no fake PAID, no fake price), and shows the manual-assignment label when the subscription was assigned by an operator.
- Existing backend and frontend suites stay green; every new branch is covered by a test.

---

### Task 1: Free-plan-only signup and neutralized signup checkout

**Files:**
- Modify: `backend/src/main/java/com/workzenhr/platform/tenant/TenantEntitlementPort.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/infrastructure/TenantEntitlementPortAdapter.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/platformadmin/infrastructure/SelfServeProvisioningAdapter.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/application/RazorpayOrderServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/application/RazorpayOrderService.java`
- Modify: `backend/src/main/java/com/workzenhr/platform/tenant/SignupPaymentPort.java`
- Test: `backend/src/test/java/com/workzenhr/modules/platformadmin/infrastructure/SelfServeProvisioningAdapterTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/application/RazorpayOrderServiceImplTest.java`

**Interfaces:**
- `TenantEntitlementPort#isFreePlan(String planKey)`: default `false`; billing adapter returns true only for an existing, active plan whose `perSeatMonthlyPaise`, `perSeatYearlyPaise`, `priceMonthly` and `priceYearly` are all `<= 0` (unknown/inactive key = false).
- `SelfServeProvisioningAdapter#provisionWorkspace(...)`: before any tenant write, `if (!tenantEntitlementPort.isFreePlan(planKey)) throw new BusinessException("FREE_PLAN_REQUIRED", 422, "Self-serve signup creates a free workspace. Buy a paid plan from Billing after signing in.")`.
- `RazorpayOrderServiceImpl#createRazorpaySignupOrder(...)`: always throws `new BusinessException("SIGNUP_CHECKOUT_DISABLED", 422, "Paid plans are purchased from Billing inside your workspace, not at signup.")` after basic request validation. No gateway order is created and no amount is computed.

- [ ] **Step 1: Write failing tests.** In `SelfServeProvisioningAdapterTest`, assert a paid `planKey` throws `FREE_PLAN_REQUIRED` (422) and no tenant/owner/subscription write happens; a free key still provisions. In `RazorpayOrderServiceImplTest`, replace the priced-order expectations with `SIGNUP_CHECKOUT_DISABLED` (422) and `verifyNoInteractions(razorpayService)`; keep the null-request/blank-plan 422 cases.
- [ ] **Step 2: Run the focused tests, confirm failures.**
- [ ] **Step 3: Implement** the port method + adapter pricing check, the signup guard, and the fail-closed order service. Update the interface javadocs (signup checkout is disabled in this scope; tenant Billing owns paid purchase).
- [ ] **Step 4: Run backend billing/platformadmin/auth tests** (`.\mvnw.cmd -o -B -ntp "-Dtest=SelfServeProvisioningAdapterTest,RazorpayOrderServiceImplTest,AuthServiceImplTest,AuthSignupOrderTest,TenantEntitlementPortAdapterSnapshotTest" test`), then the full suite if green.
- [ ] **Step 5: Commit** `Restrict self-serve signup to the free plan`.

---

### Task 2: Starter perpetual-free provisioning and `billing:manage`

**Files:**
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/infrastructure/TenantEntitlementPortAdapter.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/auth/application/TenantPermissions.java`
- Modify: `frontend/src/shared/permissions/permission-catalog.ts`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/infrastructure/TenantEntitlementPortAdapterSnapshotTest.java` (or a new focused `TenantEntitlementPortAdapterTest`)
- Test: `backend/src/test/java/com/workzenhr/modules/auth/application/TenantPermissionsTest.java` (create if absent)

**Interfaces:**
- `TenantEntitlementPortAdapter#provisionTrial`: free plan → `status="ACTIVE"`, `trialEndsAt=null`, `seats=max(1, plan.getMaxSeats())`, `currentPeriodEnd=start.plus(3650 days)` (perpetual; the lifecycle job only bumps it when less than 30 days remain). Paid plan → existing `TRIAL`/14-day trial/30-day period behaviour unchanged.
- `TenantPermissions.BILLING_MANAGE = "billing:manage"`; OWNER keeps `["*"]`; no HR role receives it by default.
- Frontend catalog entry: `"billing:manage": "Manage billing, plan, seats and invoices"`.

- [ ] **Step 1: Write failing tests.** Free plan provisioning returns ACTIVE/no trial/a period decades away and seats equal to the plan cap; the paid path still returns TRIAL with a 14-day trial. Permission test: OWNER resolves `["*"]`; `HR_ADMIN` does not contain `billing:manage`; a CUSTOM role granted `billing:manage` resolves it.
- [ ] **Step 2: Run tests, confirm failures.**
- [ ] **Step 3: Implement** the free-plan branch (shared `isFreePlan(Plan)` helper reused by `isFreePlan(String)`), the permission constant and the catalog entry.
- [ ] **Step 4: Run backend billing/auth tests + `cd frontend && npx tsc --noEmit`.**
- [ ] **Step 5: Commit** `Make Starter a perpetual free plan and add billing permission`.

---

### Task 3: V79 schema and billing domain fields

**Files:**
- Create: `backend/src/main/resources/db/migration/V79__billing_tenant_self_serve.sql`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/domain/Subscription.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/domain/Payment.java`
- Test: existing entity/service tests compile; add assertions to the Task 5 service tests for the new fields.

**Interfaces:**
- `subscriptions` new columns: `cancel_at_period_end boolean not null default false`, `scheduled_plan_id varchar(255)`, `scheduled_seats integer`, `scheduled_billing_cycle varchar(32)`, `grace_ends_at timestamptz`, `trial_reminder_sent_at timestamptz`, `renewal_reminder_sent_at timestamptz`, `payment_failed_reminder_sent_at timestamptz`, `expiry_reminder_sent_at timestamptz`, `assignment_source varchar(32)`.
- `payments` new columns: `provider_link_id varchar(255)`, `pending_plan_id varchar(255)`, `pending_seats integer`, `pending_billing_cycle varchar(32)`.
- Indexes: `CREATE INDEX idx_subscriptions_period_end ON subscriptions (current_period_end); CREATE INDEX idx_subscriptions_scheduled_plan ON subscriptions (scheduled_plan_id) WHERE scheduled_plan_id IS NOT NULL; CREATE UNIQUE INDEX uq_payments_provider_link_id ON payments (provider_link_id) WHERE provider_link_id IS NOT NULL;`
- Entity accessors: `Subscription#isCancelAtPeriodEnd/setCancelAtPeriodEnd`, `getScheduledPlanId/ScheduledSeats/ScheduledBillingCycle`, `getGraceEndsAt`, reminder getters/setters, `getAssignmentSource`; `Payment#getProviderLinkId`, `getPendingPlanId/PendingSeats/PendingBillingCycle`.
- No new table, so no new RLS policy; the columns inherit the existing `payments`/`subscriptions` policies. Comment this in the migration.

- [ ] **Step 1: Write the migration** with a header explaining self-serve billing, scheduling, dunning and idempotent reminders; use `ADD COLUMN IF NOT EXISTS` and `CREATE ... INDEX IF NOT EXISTS`.
- [ ] **Step 2: Add entity fields/accessors** (nullable wrappers for scheduled/pending values).
- [ ] **Step 3: Compile + run the full backend suite** to prove the additive mapping does not break existing tests.
- [ ] **Step 4: Commit** `Add tenant self-serve billing schema fields`.

---

### Task 4: Payment-link gateway client and generalized settlement

**Files:**
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/application/RazorpayService.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/application/RazorpayServiceImpl.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/CreatePaymentLinkRequestDTO.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/RazorpayPaymentLinkDTO.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/infrastructure/PaymentRepository.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/application/SubscriptionServiceImpl.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/application/RazorpayWebhookServiceImpl.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/application/RazorpayServiceImplTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/application/VerifiedRenewalTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/application/RazorpayWebhookServiceImplTest.java`

**Interfaces:**
- `CreatePaymentLinkRequestDTO(long amountPaise, String currency, String referenceId, String description, String callbackUrl, Map<String,String> notes, Long expireByEpochSeconds)`.
- `RazorpayPaymentLinkDTO(String id, String shortUrl, String status, long amountPaise, String referenceId)`.
- `RazorpayService#createPaymentLink(CreatePaymentLinkRequestDTO)`: `POST /payment_links/` with `amount`, `currency` (default INR), `reference_id`, `description`, `callback_url`, `callback_method="get"`, `notes`, optional `expire_by`; requires configured gateway; rejects amount `< 100` with 422 `INVALID_AMOUNT`; a missing `id`/`short_url` is 502 `PAYMENT_GATEWAY_ERROR`.
- `RazorpayService#verifyPaymentLinkSignature(String linkId, String referenceId, String linkStatus, String paymentId, String signature)`: constant-time compare of `HMAC_SHA256(keySecret, linkId + "|" + referenceId + "|" + linkStatus + "|" + paymentId)`.
- `PaymentRepository#findFirstByProviderLinkId(String)`.
- `SubscriptionServiceImpl#settleVerifiedRenewal(String gatewayRef, String paymentId, long amountPaise)` (javadoc: `gatewayRef` is a Razorpay order id or payment-link id) and private `settleRenewal` look up `provider_order_id` first, then `provider_link_id`. After a winning claim: if `payment.getPendingPlanId() != null`, apply the pending plan/seats/cycle, set `ACTIVE`, clear trial/grace/cancel/scheduled and reminder stamps, and set `currentPeriodEnd` to one full cycle from `now`; otherwise keep the existing period extension.
- Webhook adds `payment_link.paid`: read `payload.payment_link.entity` (`id`, `payments[0].payment_id`, `payments[0].amount`), settle via the same method, return `SETTLED`/`IGNORED`.

- [ ] **Step 1: Write failing tests.** Gateway: create-link payload/response parsing, amount floor, fail-closed 503 without keys, signature true/false/constant-time mismatch. Settlement: a PAID replay with the same payment id stays idempotent; a payment-link invoice with pending plan fields applies plan/seats/cycle once; webhook `payment_link.paid` settles and a replay is IGNORED.
- [ ] **Step 2: Run focused tests, confirm failures.**
- [ ] **Step 3: Implement** the DTOs, transport call, signature helper, repository finder, generalized settlement and webhook case.
- [ ] **Step 4: Run the full backend suite.**
- [ ] **Step 5: Commit** `Add payment-link gateway support and pending-plan settlement`.

---

### Task 5: Tenant billing service and controller

**Files:**
- Create: `backend/src/main/java/com/workzenhr/modules/billing/calculators/BillingProrationCalculator.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingSummaryDTO.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingQuoteDTO.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingPlanDTO.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingQuoteRequest.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingChangeRequest.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingChangeResultDTO.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingConfirmRequest.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingService.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/TenantBillingServiceImpl.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/api/TenantBillingController.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/application/TenantBillingServiceImplTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/calculators/BillingProrationCalculatorTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/api/TenantBillingControllerTest.java`

**Interfaces:**
- `BillingProrationCalculator#remainingCreditPaise(long currentCyclePricePaise, Instant periodEnd, Instant now, String billingCycle)`: `0` when price `<= 0`, `periodEnd == null` or `periodEnd <= now`; cycle length is 30 days monthly / 365 days yearly (documented approximation); otherwise round-half-up `price * remainingMillis / cycleMillis`, clamped to `[0, price]`.
- `TenantBillingSummaryDTO(String subscriptionId, String planId, String planKey, String planName, String status, String billingCycle, int seats, Instant startedAt, Instant trialEndsAt, Instant currentPeriodEnd, Instant cancelledAt, boolean cancelAtPeriodEnd, String scheduledPlanKey, Integer scheduledSeats, String scheduledBillingCycle, Instant graceEndsAt, long activeEmployees, Integer seatLimit, Integer remainingSeats, boolean gatewayConfigured, String assignmentSource)`.
- `TenantBillingQuoteDTO(String planKey, String planName, String billingCycle, int seats, long listAmountPaise, long creditPaise, long duePaise, String currency, boolean downgrade, String blockedReason)`.
- `TenantBillingPlanDTO(PlanDTO plan, TenantBillingQuoteDTO quote)`.
- `TenantBillingQuoteRequest(String planKey, Integer seats, String billingCycle)`; `TenantBillingChangeRequest(@NotBlank String planKey, Integer seats, String billingCycle)`; `TenantBillingConfirmRequest(@NotBlank String paymentLinkId, @NotBlank String paymentLinkReferenceId, @NotBlank String paymentLinkStatus, @NotBlank String paymentId, @NotBlank String signature)`.
- `TenantBillingChangeResultDTO(String mode, TenantBillingSummaryDTO summary, String orderId, String checkoutUrl, String paymentId, String invoiceNumber, long amountPaise, String message)` with `mode` in `APPLIED | SCHEDULED | PAYMENT_REQUIRED`.
- `TenantBillingService`: `summary()`, `plans()`, `quote(TenantBillingQuoteRequest)`, `change(TenantBillingChangeRequest, String actorEmail, String actorRole)`, `cancel(String actorEmail, String actorRole)`, `resume(String actorEmail, String actorRole)`, `invoices(int page, int pageSize)`, `confirm(TenantBillingConfirmRequest)`.
- `TenantBillingController` at `/api/v1/tenant/billing`: `GET /summary`, `GET /plans`, `POST /quote`, `POST /change`, `POST /cancel`, `POST /resume`, `GET /invoices?page=&pageSize=`, `POST /confirm`. Every method starts with `CurrentUserProvider#requireTenantUser("billing:manage")` and derives tenant/actor from `CurrentUser` only.
- Pricing rules: target plan must be active (404 `PLAN_NOT_FOUND`) and free plans are capped at `maxSeats`; `seats` defaults to the subscription's seats; `seats < 1` is 422; `seats > target.maxSeats` is 422 `SEAT_LIMIT`; `activeEmployees > min(maxSeats, maxEmployees when >0)` is `blockedReason` (and 422 `SEAT_LIMIT` on change); `seats < activeEmployees` is blocked for paid targets. List price uses `PricingService#monthlyPrice/#yearlyPrice` with `PlanPricingDTO` built from `PlanConfigService#planConfigOf(plan)`.
- Change modes: target cycle price `<` current cycle price → `SCHEDULED` (writes scheduled plan/seats/cycle, clears cancel flag); `duePaise == 0` → `APPLIED` immediately; otherwise `PAYMENT_REQUIRED` with a Razorpay payment link, callback URL `https://{tenantSlug}.{workzenhr.tenant.suffix}/app/billing`, and a PENDING invoice carrying `providerLinkId` + pending plan fields. `confirm` verifies the link signature, re-reads the gateway payment (captured + exact amount), calls `settleVerifiedRenewal(linkId, paymentId, amount)`, and returns the refreshed summary.
- Cancel: paid plan → `cancelAtPeriodEnd=true`, scheduled fields cleared; free plan → 409 `INVALID_STATE` ("The free plan has nothing to cancel."). Resume clears the flag.

- [ ] **Step 1: Write failing calculator tests** (full credit before period end, zero after, half period, yearly length, null period fails to zero).
- [ ] **Step 2: Write failing service tests** with mocked repositories/ports: summary mapping; quote math for a paid plan and blocked over-cap; upgrade creates a payment link + pending invoice; downgrade schedules and blocks over cap; free target schedules; due-zero applies; change clears cancel flag; cancel/resume; invoices delegate to `PaymentService#listPayments` with the tenant filter; confirm rejects a bad signature and settles a valid one exactly once.
- [ ] **Step 3: Write failing controller tests** for the permission requirement on each endpoint (verify `requireTenantUser("billing:manage")` is called) and tenant derivation from `CurrentUser` (never a body/param).
- [ ] **Step 4: Implement** the calculator, DTOs, service and controller. Audit plan/seat/cancel mutations via `TenantAuditPort` (`billing.plan_changed`, `billing.cancelled`, `billing.resumed`) with the actor from the session.
- [ ] **Step 5: Run focused tests, then the full backend suite.**
- [ ] **Step 6: Commit** `Add tenant self-serve billing API`.

---

### Task 6: Billing path exemption from the subscription-access denial

**Files:**
- Modify: `backend/src/main/java/com/workzenhr/modules/billing/infrastructure/TenantApiEntitlementPortAdapter.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/infrastructure/TenantApiEntitlementPortAdapterTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/auth/api/ServerIdentityBoundaryFilterEmailVerificationTest.java` (only if the boundary behaviour needs a companion assertion)

**Interfaces:**
- `denialFor(tenantId, requestPath)`: when `requestPath` equals `/api/v1/tenant/billing` or starts with `/api/v1/tenant/billing/`, return `Optional.empty()` after the existing blank-tenant guard. Module gating is not applicable to billing. Authentication, tenant binding, ACTIVE-tenant, verification-delivered, CSRF and maintenance checks remain in `ServerIdentityBoundaryFilter` untouched.

- [ ] **Step 1: Write failing tests:** expired/cancelled entitlement + `/api/v1/tenant/billing/summary` → no denial; same entitlement + `/api/v1/tenant/attendance/register` → `SUBSCRIPTION_ACCESS_DENIED`; blank tenant on billing path → `TENANT_NOT_RESOLVED`; `/api/v1/tenant/billing-extra` is not treated as billing.
- [ ] **Step 2: Run test, confirm failure.**
- [ ] **Step 3: Implement** the prefix check with an exact segment boundary.
- [ ] **Step 4: Run full backend suite.**
- [ ] **Step 5: Commit** `Exempt tenant billing from subscription access denial`.

---

### Task 7: Billing lifecycle job, dunning transitions and reminder mail

**Files:**
- Create: `backend/src/main/java/com/workzenhr/platform/tenant/TenantContactPort.java`
- Create: `backend/src/main/java/com/workzenhr/modules/platformadmin/infrastructure/TenantContactAdapter.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/BillingLifecycleService.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/BillingLifecycleServiceImpl.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/application/BillingLifecycleSummary.java`
- Create: `backend/src/main/java/com/workzenhr/modules/billing/infrastructure/BillingLifecycleWorkerJob.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/application/BillingLifecycleServiceImplTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/billing/infrastructure/BillingLifecycleWorkerJobTest.java`
- Test: `backend/src/test/java/com/workzenhr/modules/platformadmin/infrastructure/TenantContactAdapterTest.java` (create if the repository is easy to mock; otherwise cover through the service test)

**Interfaces:**
- `TenantContactPort` (foundation): `record OwnerContact(String tenantId, String tenantName, String tenantSlug, String ownerName, String ownerEmail)` and `Optional<OwnerContact> ownerOf(String tenantId)`. Platformadmin adapter maps `Tenant#getOwnerEmail/getOwnerName/getName/getSlug`.
- `BillingLifecycleSummary(int scanned, int trialsExpired, int pastDue, int downgraded, int scheduledApplied, int remindersSent, int remindersSkipped, int failed)`.
- `BillingLifecycleService#runForTenant(String tenantId, Instant now)` returns a summary for one tenant (transactional) and is idempotent. Rules:
  1. Free plan (Starter): force `ACTIVE`, `trialEndsAt=null`, `graceEndsAt=null`, `cancelAtPeriodEnd=false`; if `currentPeriodEnd` is null or less than 30 days away, set it to `now + 3650 days`; no reminders.
  2. `TRIAL` with `trialEndsAt` in the next 3 days and no `trialReminderSentAt`: send the trial-ending mail; stamp only on `SENT`.
  3. `TRIAL` at/after `trialEndsAt`: `PAST_DUE`, `graceEndsAt = now + 7 days`; send the payment-failed mail (stamp on `SENT`).
  4. `PAST_DUE` at/after `graceEndsAt` (or `periodEnd + 7 days` when grace is null): downgrade to the Starter plan (`ACTIVE`, seats = starter max, MONTHLY, period `now + 3650 days`, clear trial/grace/scheduled/cancel/reminder stamps); send the plan-expired mail. If no Starter plan row exists, keep `ACTIVE` on the current plan with a 30-day period and log an error (never a permanent lockout).
  5. `ACTIVE` paid with `currentPeriodEnd` in the past: if `cancelAtPeriodEnd` → downgrade to Starter; else if a scheduled plan exists → apply it (`planId/seats/cycle`, `ACTIVE`, period = `SubscriptionPeriodCalculator.nextPeriodEnd(periodEnd, cycle, now)`, clear scheduled/reminders); else → `PAST_DUE`, grace `periodEnd + 7 days`, send the payment-failed mail.
  6. Renewal reminder: paid `ACTIVE` within 7 days of `currentPeriodEnd` and no `renewalReminderSentAt` → send the renewal mail; stamp on `SENT`.
- Mail constants: `TRIAL_ENDING`, `PAYMENT_FAILED`, `PLAN_EXPIRED`, `RENEWAL_DUE` categories; bodies list plan name, amount hint ("see Billing"), and the Billing URL `https://{slug}.{suffix}/app/billing`; never include gateway secrets.
- `BillingLifecycleWorkerJob` implements `WorkerJobPort` (`jobName() = "billing-lifecycle"`), enumerates `TenantDirectoryPort.activeTenantIds(10_000)`, calls `runForTenant` per tenant, isolates failures like `LeaveAccrualWorkerJob`, and returns aggregate counts.

- [ ] **Step 1: Write failing lifecycle tests** for each rule: Starter stays ACTIVE/perpetual; trial reminder once; trial expiry → PAST_DUE + grace; grace expiry → Starter downgrade; cancel at period end → Starter; scheduled downgrade applied at period end; paid period end without payment → PAST_DUE; mail failure leaves the stamp null and retries next run; a replay changes nothing.
- [ ] **Step 2: Write failing worker-job test** (tenant fan-out, per-tenant failure isolation, aggregate message).
- [ ] **Step 3: Implement** the contact port/adapter, lifecycle service and job.
- [ ] **Step 4: Run focused tests, then the full backend suite.**
- [ ] **Step 5: Commit** `Add billing lifecycle job with dunning and reminders`.

---

### Task 8: Tenant Billing page and workspace routing

**Files:**
- Modify: `frontend/src/modules/billing/types.ts` (append tenant billing DTOs; `PaymentDTO` unchanged)
- Create: `frontend/src/modules/billing/ui/tenant-billing.ts` (query keys, hooks, `checkout` helper, callback parsing)
- Create: `frontend/src/modules/billing/ui/TenantBillingPage.tsx`
- Modify: `frontend/src/modules/tenant-workspace/ui/page-loaders.ts`
- Modify: `frontend/src/modules/tenant-workspace/ui/TenantApp.tsx`
- Modify: `frontend/src/modules/tenant-workspace/services/navigation.ts`
- Test: `frontend/tests/modules/billing/tenant-billing.test.tsx`

**Interfaces:**
- DTOs mirror the backend records (`TenantBillingSummaryDTO`, `TenantBillingQuoteDTO`, `TenantBillingPlanDTO`, `TenantBillingChangeResultDTO`) with camelCase fields.
- API paths in one module: `/api/v1/tenant/billing/summary`, `/plans`, `/quote`, `/change`, `/cancel`, `/resume`, `/invoices`, `/confirm`.
- `checkout = { start(url: string) { window.location.assign(url); } }` so tests spy without touching real navigation.
- `readCheckoutReturn(query: Record<string,string>)`: maps `razorpay_payment_id`, `razorpay_payment_link_id`, `razorpay_payment_link_reference_id`, `razorpay_payment_link_status`, `razorpay_signature` to the confirm request, or `null` when any is missing.
- Page: header + summary card (plan, status badge, seats, period/trial end, cancel/scheduled notices, usage, manual-assignment label), cycle toggle + seats input + plan cards with live quotes (blocked reason disables the button), change confirm dialog (upgrade → start checkout; downgrade → schedule), cancel/resume dialog, invoices table with pagination, callback confirm panel when `readCheckoutReturn` is non-null, and honest empty/error/loading states.
- Routing: `PAGE_LOADERS.billing = memoized(() => import("@/modules/billing/ui/TenantBillingPage"))`; `SECTION_LOADERS.billing = "billing"`; `const BillingPage = lazy(PAGE_LOADERS.billing)`; `case "billing": return <RoleGate perm="billing:manage"><BillingPage /></RoleGate>;`; nav Admin group item `{ label: "Billing", to: "/app/billing", icon: CreditCard, perm: "billing:manage" }`.

- [ ] **Step 1: Write the failing page test** with mocked `api.get`/`api.post`, an OWNER session (`["*"]`), and a `spyOn(checkout, "start")`: summary renders; plans render with quotes; upgrade posts `/change` and starts the returned checkout URL; downgrade posts and shows the scheduled state; cancel dialog posts `/cancel`; invoices render; a callback query renders the confirm panel and confirming posts `/confirm` then refetches.
- [ ] **Step 2: Run the test, confirm failure.**
- [ ] **Step 3: Implement** the DTOs, hooks/helpers, page, loader/route/nav wiring. Follow the React 19 ESLint rules (no setState inside effects; use event handlers and query state), `rounded-lg`/`shadow-xs`, semantic tokens.
- [ ] **Step 4: Run `npx tsc --noEmit`, `npx eslint .`, `bun test`; fix all findings.**
- [ ] **Step 5: Commit** `Add tenant billing page and workspace routing`.

---

### Task 9: Documentation and final verification

**Files:**
- Modify: `docs/modules/billing.md`
- Modify: `docs/modules/platform-admin.md` (only if its billing-console description changes)
- Modify: this plan (check boxes)

**Interfaces:** none.

- [ ] **Step 1: Document** the tenant billing endpoints, permission (`billing:manage`), exemption rule, payment-link handoff + signature payload, settlement/idempotency, proration rule (30/365-day approximation), downgrade/cancel semantics, lifecycle transitions and reminder stamps, manual/comped assignment labelling, and the known gaps (no mandates/auto-charge, abandoned payment links are not auto-cancelled, Razorpay production keys/webhook registration are deployment tasks).
- [ ] **Step 2: Run the full gate:** backend `.\mvnw.cmd -o -B -ntp test`; frontend `npx tsc --noEmit`, `npx eslint .`, `bun test`.
- [ ] **Step 3: Check `git status` for untracked files imported by the change; commit docs** `Document tenant self-serve billing`.
- [ ] **Step 4: Push the branch and open a PR** (no generated footer), wait for CI, merge when green.

## Self-Review

- Spec coverage: server signup restriction (Task 1), Starter perpetual free + billing permission (Task 2), tenant Billing page and tenant-scoped API (Tasks 5, 8), hosted handoff without CSP change (Tasks 4, 5), verified settlement before entitlements (Tasks 4, 5), downgrade cap block (Task 5), cancel at period end (Tasks 5, 7), billing while locked out (Task 6), lifecycle + reminders (Task 7), manual/comped labelling (Tasks 3, 5, 8), proration (Task 5), docs (Task 9).
- Type consistency: every backend record name used by a later task is defined in the task that produces it; frontend DTOs mirror the backend records field-for-field.
- Review focus: each bullet maps to at least one test in Tasks 1–8.
- Proportion: gateway/settlement and lifecycle carry the most steps because they are the money-correctness risk; schema and permission tasks stay small.
