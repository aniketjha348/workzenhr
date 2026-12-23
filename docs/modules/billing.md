# billing module — port notes

Java root: `backend/src/main/java/com/workzenhr/billing`
(`api/`, `application/`, `domain/`, `infrastructure/`). No service
implementations in this port — interfaces, DTO records, entities,
repositories and controllers only.

## Source files

| Area | TS source (D:\hrms) |
|---|---|
| Types | `src/modules/billing/types.ts` (`PlanDTO`, `SubscriptionDTO`, `PaymentDTO`), `src/modules/billing/index.ts` (barrel) |
| Module routes | `src/modules/billing/api/plans/route.ts`, `plans/[id]/route.ts`, `public-plans/route.ts`, `subscriptions/route.ts`, `subscriptions/[id]/route.ts`, `subscriptions/[id]/renew/route.ts`, `subscriptions/[id]/reprice/route.ts`, `subscriptions/[id]/snapshots/route.ts`, `payments/route.ts`, `payments/[id]/route.ts`, `payments/[id]/retry/route.ts` |
| App stubs (real paths) | `src/app/api/v1/platform/plans/**`, `platform/subscriptions/**`, `platform/payments/**`; `src/app/api/v1/public/plans/route.ts` |
| Razorpay order route | `src/app/api/v1/auth/razorpay-order/route.ts` → `src/modules/auth/api/auth/razorpay-order/route.ts`; domain op `src/modules/auth/services/razorpay-order.service.server.ts`; body schema `src/modules/auth/validators/auth.schema.ts` (`RazorpayOrderSchema`) |
| Services | `src/modules/billing/services/plan.service.server.ts`, `payment.service.server.ts`, `subscription.service.server.ts` (barrel) + `subscription-query/-patch/-renew/-snapshot/-dto.service.server.ts`, `plan-config.server.ts`, `pricing.server.ts`, `razorpay.server.ts`, `seat-enforcement.server.ts`, `module-catalog.ts` |
| Pure calculators | `src/modules/billing/calculators/pricing-core.ts`, `calculators/subscription-policy.ts` |
| Repositories | `src/modules/billing/repositories/plan.repository.server.ts`, `subscription.repository.server.ts`, `payment.repository.server.ts` |
| Validators | `src/modules/billing/validators/plan.schema.ts`, `subscription.schema.ts`, `payment.schema.ts` |
| UI call sites | `src/modules/billing/ui/{PlansPage,PlanEditorDialog,SubscriptionsPage,ManageSubscriptionDialog,BillingPage,InvoiceDialog}.tsx`; public plans also in `src/modules/auth/ui/SignupPage.tsx` and `src/modules/marketing/ui/sections/Pricing.tsx` |
| Prisma | `prisma/schema.prisma` — `Plan` (L133), `Subscription` (L160), `SubscriptionSnapshot` (L184), `Payment` (L207) |

## Models → entities

Prisma ids are `String @id @default(cuid())` → Java `String` with
`@Id @GeneratedValue(strategy = GenerationType.UUID)`. No model in this
module declares `@@map`, so `@Table` names are snake_case
(`plans`, `subscriptions`, `subscription_snapshots`, `payments`) and
columns are snake_case. FKs are kept as scalar id columns (the DTO layer
stitches display fields, as in TS). There is no `tenantId` on `Plan`
(global catalog); `Subscription.tenantId` is unique, and
`SubscriptionSnapshot`/`Payment` carry `tenantId`.

| Prisma model | Entity | Notes |
|---|---|---|
| `Plan` | `domain/Plan.java` | `key` unique; canonical paise fields + deprecated rupee fields (`priceMonthly`, `priceYearly`, `maxEmployees`) written together; `tiersJson`/`features`/`modules` are JSON `String` TEXT (`modules` nullable = uninitialized); `version` bumps only on effective pricing/modules change |
| `Subscription` | `domain/Subscription.java` | `tenantId` unique, `planId` FK column; `status` TRIAL/ACTIVE/PAST_DUE/CANCELLED, `billingCycle` MONTHLY/YEARLY as `String` (Prisma `String`) |
| `SubscriptionSnapshot` | `domain/SubscriptionSnapshot.java` | Immutable terms freeze; `reason` BACKFILL/PROVISION/REPRICE/MIGRATION as `String`; `tiersJson`/`modules` JSON TEXT |
| `Payment` | `domain/Payment.java` | `invoiceNumber` unique; `amount` Prisma `Decimal(14,2)` → `BigDecimal` (rupees); `subscriptionId` nullable; `status` PAID/PENDING/FAILED/REFUNDED, `provider` console/razorpay as `String` |

Status/enum-like columns stay `String` to mirror Prisma exactly (values
are documented per field above and in the DTO Javadoc). Repositories:
`PlanRepository`, `SubscriptionRepository`, `SubscriptionSnapshotRepository`,
`PaymentRepository` (incl. the atomic `claimPaymentRetry` update mirroring
TS `claimPaymentRetry`).

## Endpoints

All return `ApiResponse<...>` (`{success, data, error}`). TS role gates
(`requirePlatformContext`) need the auth foundation and are **not**
reproduced in these controllers — see Cross-module TODOs. TS query/body
validation (zod) is mirrored with jakarta validation on the request DTOs
plus page-size capping (max 100) in the list controllers.

| Method & path | TS route (module api) | Java controller | TS role gate | TS response `data` |
|---|---|---|---|---|
| `GET /api/v1/platform/plans` | `api/plans/route.ts` GET | `PlanController#listPlans` | SUPPORT | `{rows,total,page,pageSize}` |
| `POST /api/v1/platform/plans` | `api/plans/route.ts` POST | `PlanController#createPlan` | SUPER_ADMIN | `{plan}` |
| `PATCH /api/v1/platform/plans/{id}` | `api/plans/[id]/route.ts` PATCH | `PlanController#patchPlan` | SUPER_ADMIN | `{plan}` |
| `GET /api/v1/public/plans` | `api/public-plans/route.ts` GET (app stub `public/plans`) | `PublicPlanController#listPublicPlans` | none | `{rows}` (active only) |
| `GET /api/v1/platform/subscriptions` | `api/subscriptions/route.ts` GET | `SubscriptionController#listSubscriptions` | SUPPORT | `{rows,total,page,pageSize}` |
| `PATCH /api/v1/platform/subscriptions/{id}` | `api/subscriptions/[id]/route.ts` PATCH | `SubscriptionController#patchSubscription` | OPERATIONS | `{subscription}` |
| `POST /api/v1/platform/subscriptions/{id}/renew` | `api/subscriptions/[id]/renew/route.ts` POST | `SubscriptionController#renewSubscription` | OPERATIONS | `{subscription,payment}` — stays fail-closed: a bare renew carries no gateway proof |
| `POST /api/v1/platform/subscriptions/{id}/renew/order` | (BILL-01 Java addition) | `SubscriptionController#createRenewalOrder` | OPERATIONS | `{orderId,amountPaise,currency,keyId,paymentId,invoiceNumber}` — server-priced order + PENDING invoice |
| `POST /api/v1/platform/subscriptions/{id}/renew/confirm` | (BILL-01 Java addition) | `SubscriptionController#confirmRenewal` | OPERATIONS | `{subscription,payment}` — signature verified, gateway re-read (captured + exact amount), settled once |
| `POST /api/v1/billing/razorpay/webhook` | (BILL-01 Java addition; no TS webhook existed) | `RazorpayWebhookController#webhook` | none — HMAC signature over the raw body is the credential | `{received,eventType,outcome}` |
| `POST /api/v1/platform/subscriptions/{id}/reprice` | `api/subscriptions/[id]/reprice/route.ts` POST | `SubscriptionController#repriceSubscription` | OPERATIONS | `{snapshot}` |
| `GET /api/v1/platform/subscriptions/{id}/snapshots` | `api/subscriptions/[id]/snapshots/route.ts` GET | `SubscriptionController#listSnapshots` | SUPPORT | `{rows}` (latest first, cap 20 in impl) |
| `GET /api/v1/platform/payments` | `api/payments/route.ts` GET | `PaymentController#listPayments` | SUPPORT | `{rows,total,page,pageSize}` |
| `GET /api/v1/platform/payments/{id}` | `api/payments/[id]/route.ts` GET | `PaymentController#getPayment` | SUPPORT | `{payment,tenant,subscription,plan}` |
| `POST /api/v1/platform/payments/{id}/retry` | `api/payments/[id]/retry/route.ts` POST | `PaymentController#retryPayment` | OPERATIONS | `{payment}` |
| `POST /api/v1/auth/razorpay-order` | auth module route + `razorpay-order.service.server.ts` (billing pricing/gateway) | `RazorpayOrderController#createRazorpaySignupOrder` | none (public; host-surface + rate-limit gates in TS auth layer) | always `422 SIGNUP_CHECKOUT_DISABLED` in Phase 2 �?" paid purchase moved to tenant Billing, no order is created |
| `GET /api/v1/tenant/billing/summary` | (Phase 2 Java addition) | `TenantBillingController#summary` | tenant `billing:manage` | current plan/seats/period/scheduled/usage summary |
| `GET /api/v1/tenant/billing/plans` | (Phase 2 Java addition) | `TenantBillingController#plans` | tenant `billing:manage` | active plans + live quote per plan |
| `POST /api/v1/tenant/billing/quote` | (Phase 2 Java addition) | `TenantBillingController#quote` | tenant `billing:manage` | `{planKey,planName,billingCycle,seats,listAmountPaise,creditPaise,duePaise,currency,downgrade,blockedReason}` |
| `POST /api/v1/tenant/billing/change` | (Phase 2 Java addition) | `TenantBillingController#change` | tenant `billing:manage` | `{mode,summary,orderId,checkoutUrl,paymentId,invoiceNumber,amountPaise,message}` |
| `POST /api/v1/tenant/billing/cancel` | (Phase 2 Java addition) | `TenantBillingController#cancel` | tenant `billing:manage` | summary (cancel at period end) |
| `POST /api/v1/tenant/billing/resume` | (Phase 2 Java addition) | `TenantBillingController#resume` | tenant `billing:manage` | summary (cancel withdrawn) |
| `GET /api/v1/tenant/billing/invoices` | (Phase 2 Java addition) | `TenantBillingController#invoices` | tenant `billing:manage` | `{rows,total,page,pageSize}` (tenant-scoped) |
| `POST /api/v1/tenant/billing/confirm` | (Phase 2 Java addition) | `TenantBillingController#confirm` | tenant `billing:manage` | summary after verified payment-link settlement |

There is **no** TS webhook route and no single-plan/single-subscription
`GET` in the TS source. The Java port adds one Razorpay webhook receiver under
`/api/v1/billing/razorpay/webhook` (BILL-01, see the renewal note below); no
single-plan/single-subscription read was invented. The snapshots list is the
only snapshot read.

## Services (interfaces only, no impls)

| Java interface | TS source | Notes |
|---|---|---|
| `PlanService` | `plan.service.server.ts` | actor/audit context deliberately omitted (see TODOs) |
| `SubscriptionService` | `subscription*.service.server.ts` | patch/renew/reprice/snapshots |
| `PaymentService` | `payment.service.server.ts` | list/detail/retry |
| `PricingService` | `calculators/pricing-core.ts` + `pricing.server.ts#requireMonthlyPrice` | **pure-math port**: stateless integer-paise maths, no DB/HTTP (see below) |
| `SubscriptionPolicyService` | `calculators/subscription-policy.ts` | **pure-math port**: 7-day grace access + effective seat limit |
| `ModuleCatalogService` | `services/module-catalog.ts` | catalog is code (21 keys); entitled-modules resolution with grandfathering |
| `PlanConfigService` | `services/plan-config.server.ts` | paise↔legacy bridge, snapshot-from-plan |
| `SeatEnforcementService` | `services/seat-enforcement.server.ts` | `assertSeatAvailableInTx` loses the TS `TxClient` param — impl must join the caller transaction (lock choice is impl-side) |
| `RazorpayService` | `services/razorpay.server.ts` | gateway client: `createOrder`/`fetchPayment`/signature verifies (real HTTP in impl, decision notes below) |
| `RazorpayOrderService` | `modules/auth/services/razorpay-order.service.server.ts` | server-side priced signup order; lives in billing because it prices from `Plan` + calls the Razorpay client |

Pricing calculators are a **pure-math port**: `PricingService` and
`SubscriptionPolicyService` mirror `calculators/pricing-core.ts` and
`calculators/subscription-policy.ts` function-for-function
(`rupeesToPaise`, `paiseToRupees`, `validatePlanPricing`, `billableSeats`,
`monthlyPrice`, `yearlyPrice`, `requireMonthlyPrice`, `subscriptionAccess`,
`effectiveSeatLimit`). The impls must stay stateless and DB-free so they
can be reused by client-safe callers, exactly as the TS core is.

## Cross-module TODOs

- **Auth/platform foundation**: TS routes gate on platform role
  (SUPPORT/SUPER_ADMIN/OPERATIONS) and thread an actor
  (`actorId`, `actorEmail`, client IP) into services for
  `writePlatformAudit` (`plan.created/updated`, `subscription.updated/
  renewed/repriced`, `payment.retried`). Java service signatures omit the
  actor to respect the billing import boundary; the impl must get it via
  the foundation contract, and controllers must enforce the role gates.
- **Tenant lookups**: TS services stitch tenant name/slug/logo/brand and
  check `tenant.status === DELETED` via the platform-admin DB client
  (`SubscriptionDTO.tenantName`, `PaymentDTO.tenantName`,
  `TenantBrandingDTO`, search-by-tenant-name). Needs a tenant-module
  contract; billing cannot import it.
- **Employees count**: `SeatEnforcementService` and renewals count
  non-exited employees (TS `db.employee.count`, advisory locks). Needs an
  employees-module contract (the effective seat limit itself is billing-pure).
- **Signup/provisioning**: the auth signup flow consumes the Razorpay
  order and creates the tenant + trial subscription + PROVISION snapshot.
  That orchestration stays in auth; billing only prices the plan and
  creates the gateway order.
- **Dashboard revenue**: TS platform dashboard sums PAID payments; a
  read contract (not billing's `PaymentRepository#sumPaidAmount` alone)
  must be agreed with platform-admin.
- **Entitlement enforcement**: `resolveEntitledModules` /
  `gatedModuleFromPath` are consumed by session-context (auth) and tenant
  sidebar/API gating. The Java implementation lives in billing's
  `TenantApiEntitlementPortAdapter`, exposed to auth through the foundation
  contract `platform.tenant.TenantApiEntitlementPort`:
  `ServerIdentityBoundaryFilter` calls `denialFor(tenantId, path)` for every
  `/api/v1/tenant/**` request (subscription lifecycle, plan module membership,
  global platform feature switches), and cross-module services call
  `denialForModule(tenantId, moduleKey)` for embedded feature-gated sections.
  `TenantApiRouteEntitlementInventoryTest` pins every tenant route prefix to a
  catalog module or explicit cross-module exception. Per-tenant feature
  overrides (`tenant.feature_overrides`, V54) are enforced in the same
  adapter: they only narrow the global switches (a tenant override can never
  re-enable a platform-disabled module) and are exposed to the frontend
  through the merged session feature map. Maintenance mode is enforced at the
  boundary too (`ServerIdentityBoundaryFilter`: 503 `MAINTENANCE_MODE` for
  tenant APIs except `*` holders; platform/auth APIs stay reachable; an
  unavailable settings source fails closed with
  `MAINTENANCE_CHECK_UNAVAILABLE`).

## Risks / decision notes (Razorpay)

- **No webhook route exists in TS** (BILL-01 resolves this in Java). In TS,
  `verifyWebhookSignature`, `verifyPaymentSignature` and `fetchPayment` are
  defined in `razorpay.server.ts` but have **no callers** anywhere in `src`
  (verified: only definitions), so nothing confirmed a Razorpay payment
  server-side and `POST /auth/razorpay-order` only created an order. The Java
  port now implements **both** confirmation entry points on top of one
  idempotent settlement: (a) checkout confirmation
  (`/platform/subscriptions/{id}/renew/order` then `/renew/confirm`) verifies
  the checkout signature and re-reads the payment from the gateway (captured +
  exact amount) before settling; (b) `POST /api/v1/billing/razorpay/webhook`
  verifies `HMAC(rawBody, webhook_secret)` and settles `payment.captured` /
  `order.paid`, records `payment.failed`, and ignores everything else.
  Settlement is exactly-once: a status-guarded claim marks the PENDING invoice
  PAID with the unique gateway payment id, and only the winning transaction
  extends the subscription period (V55 columns/indexes). Replays and concurrent
  deliveries are no-ops, and the gateway gets 2xx for them so it stops
  retrying. Nothing is marked paid before gateway confirmation.
- **Order amount is server-side only.** `createRazorpaySignupOrder`
  prices from the active `Plan` row (canonical `perSeatMonthlyPaise`,
  legacy `priceMonthly*100` fallback), rejects free plans, and never
  trusts the UI amount. `createOrder` rejects amounts under 100 paise
  (₹1). Keep this split: `RazorpayOrderService` (pricing) vs
  `RazorpayService` (gateway transport).
- **Console gateway is dev-only.** Renewals and payment retry fabricate
  PAID rows via a console driver in TS and **fail closed in production**
  with `PAYMENTS_NOT_CONFIGURED`. Java keeps that gate for the bare
  `renewSubscription` and payment retry calls, while real renewals now go
  through the verified order/confirm/webhook path above. Never mark payments
  PAID without gateway confirmation. This also guards dashboard revenue sums.
- **Console UI recovery (BILL-01):** the platform billing console's Renew
  action and a failed invoice's "Retry renewal" both create a fresh
  server-priced order and surface the PENDING invoice; Razorpay checkout is
  not embedded because the strict nonce-based CSP (`script-src 'self' ...
  'strict-dynamic'`, `connect-src 'self'`) forbids third-party scripts.
  The payment happens in the gateway and the webhook settles it; embedding
  checkout is a product/CSP decision, not silently weakened here.
- **Credentials/secrets**: `RAZORPAY_KEY_ID` (public), `RAZORPAY_KEY_SECRET`,
  `RAZORPAY_WEBHOOK_SECRET` come from the environment only. The Java impl
  must use constant-time compares for HMAC hex (TS `timingSafeEqual`) and
  must log gateway failures without secrets (TS logs path/status only).
- **Signature details to preserve**: checkout = `HMAC_SHA256(order_id + "|" + payment_id, key_secret)`;
  webhook = `HMAC_SHA256(rawBody, webhook_secret)` over the **raw** body
  (not re-serialized JSON). Amounts are integer paise end-to-end;
  `Payment.amount` is rupees `Decimal(14,2)` — convert explicitly via
  `PricingService` (`paiseToRupees`), never by reinterpreting ints.
- **Concurrency invariants to preserve in impls**: atomic payment-retry
  claim (`FAILED → PAID` single update), plan version bump via atomic
  increment only on effective change, MIGRATION snapshot committed in the
  same transaction as the plan switch, and seat-check advisory lock inside
  creating transactions. TS uses `pg_advisory_xact_lock(hashtext(...))`.
  Renewal settlement does not need an invoice-number advisory lock in Java:
  invoice numbers carry a random UUID suffix and are guarded by the DB unique
  constraint, while exactly-once extension comes from the claim above.
- **Legacy dual pricing**: legacy rupee columns (`priceMonthly`,
  `priceYearly`, `maxEmployees`) must be written together with canonical
  paise fields in one update, and fractional-rupee prices are rejected
  (TS `FRACTIONAL_LEGACY_PRICE`) until legacy consumers are removed.
- **Patch `null` ambiguity**: TS distinguishes omitted (`undefined`) from
  explicit values; Java request records use `null` for omitted. An
  explicit JSON `null` (e.g. clearing `Plan.modules` to uninitialized)
  cannot be expressed — same caveat as the zod layer, note for impl.

## Tenant self-serve billing (Phase 2)

### Signup and the free plan

- Public signup is free-plan-only, enforced server-side in
  `SelfServeProvisioningAdapter#provisionWorkspace`: it asks the foundation
  `TenantEntitlementPort#isFreePlan(planKey)` (billing adapter: an existing,
  active plan whose per-seat paise and legacy rupee prices are all zero) and
  rejects anything else with `422 FREE_PLAN_REQUIRED` before any tenant write.
  The operator console keeps its ability to assign any plan directly.
- `POST /api/v1/auth/razorpay-order` is kept wire-compatible but always
  returns `422 SIGNUP_CHECKOUT_DISABLED`; paid purchase happens on the tenant
  Billing page after sign-in. `AuthServiceImpl#createRazorpayOrder` still maps
  whatever the foundation `SignupPaymentPort` returns, so the auth mapping is
  unit-tested independently of the disabled billing implementation.
- Starter (any zero-priced plan) is provisioned `ACTIVE` with no trial and a
  ~10-year period (`TenantEntitlementPortAdapter#provisionTrial`): trial
  expiry can never lock a free workspace out. Paid plans keep the 14-day
  trial + 30-day period.

### Permission and reachability

- `TenantPermissions.BILLING_MANAGE = "billing:manage"` is the dedicated
  tenant permission. OWNER holds it through the `*` wildcard; no HR role gets
  it by default; a CUSTOM role can be granted it. Every
  `TenantBillingController` handler calls
  `CurrentUserProvider#requireTenantUser("billing:manage")` and derives the
  tenant/actor from that session only.
- `/api/v1/tenant/billing` and `/api/v1/tenant/billing/**` are exempt from the
  subscription-access denial in `TenantApiEntitlementPortAdapter#denialFor`
  (exact segment boundary, so `/billing-extra` is not exempt). This is the
  only bypass: `ServerIdentityBoundaryFilter` still enforces authentication,
  tenant binding, ACTIVE tenant, CSRF, verification-delivered and maintenance.

### Pricing, changes and settlement

- Quotes use `PricingService` on the live plan config (`PlanConfigService`),
  so the browser never supplies an amount. `BillingProrationCalculator`
  credits the unused value of the current cycle (`price * remaining /
  cycleLength`, 30-day monthly / 365-day yearly approximation, zero unless
  the subscription is ACTIVE and paid).
- Target price below today's price = **downgrade**: stored on the
  subscription (`scheduled_plan_id/seats/billing_cycle`) and applied by the
  lifecycle job at period end. It is refused while active employees exceed
  the target `maxSeats`/`maxEmployees` and while seats would fall below the
  active employee count. Nothing is deleted; modules outside the target plan
  simply stay hidden through existing entitlement rules.
- Otherwise the change is an **upgrade**: a fully credited change applies
  immediately; a positive amount due creates a Razorpay **Payment Link**
  (`POST /payment_links/`, hosted `short_url`) and a PENDING invoice with
  `provider_link_id` plus `pending_plan_id/seats/billing_cycle`. The browser
  is redirected to the hosted page - no `checkout.js`, so the strict CSP is
  unchanged. Callback URL is
  `https://{tenantSlug}.{workzenhr.tenant.suffix}/app/billing`.
- The gateway callback signature is
  `HMAC_SHA256(key_secret, payment_link_id|payment_link_reference_id|payment_link_status|payment_id)`.
  `POST /tenant/billing/confirm` (and the `payment_link.paid` webhook) verifies
  it, re-reads the payment from Razorpay (captured + exact invoice amount),
  then settles through the same exactly-once claim as renewals. The winning
  transaction applies the pending plan/seats/cycle, sets ACTIVE, clears
  trial/grace/cancel/scheduled state and starts a full cycle. Replays are
  no-ops.
- Every applied plan/seat/cycle change writes a `MIGRATION` snapshot for the
  new plan (`SubscriptionSnapshotWriter`), including lifecycle downgrades and
  payment-link settlement. Seat enforcement and module entitlement read the
  latest snapshot, so a stale one would silently keep the old cap/modules.
- The lifecycle job only processes `ACTIVE` tenants: suspended workspaces get
  no reminder mail and no background plan changes until reactivated.
- The Billing page refreshes the signed-in session after a change so the
  shell's plan modules and permissions are not stale.
- Cancel sets `cancel_at_period_end` (never an immediate `CANCELLED` status),
  clears any scheduled change and is refused on the free plan (409). Resume
  clears it. At period end the lifecycle job moves the tenant to Starter.

### Lifecycle job (`billing-lifecycle`, `WorkerJobPort`)

`BillingLifecycleWorkerJob` fans out over `TenantDirectoryPort#activeTenantIds`
and `BillingLifecycleServiceImpl` runs one idempotent transaction per tenant:

1. `PAST_DUE`: grace window (`grace_ends_at`, else period end + 7 days); on
   expiry downgrade to Starter, otherwise send the payment-failed reminder.
2. Period end: cancel -> Starter; scheduled plan -> applied; live paid plan
   without payment -> `PAST_DUE` + grace.
3. Free plan: forced `ACTIVE`, trial/grace/cancel cleared, period topped up to
   the perpetual horizon. No reminders.
4. `TRIAL`: 3-day ending reminder; at `trial_ends_at` -> `PAST_DUE` + grace.
5. `ACTIVE` paid within 7 days of period end: renewal reminder.

Reminder stamps (`trial/renewal/payment_failed/expiry_reminder_sent_at`) are
written only after `MailPort` reports `SENT`, so a mail outage retries next
run instead of losing the reminder. Mail goes to the tenant owner through the
foundation `TenantContactPort`. A missing Starter plan row keeps the tenant
ACTIVE on its current plan for 30 more days (logged) - never a lockout.

### Migration

`V79__billing_tenant_self_serve.sql` adds the scheduling/dunning/reminder
columns to `subscriptions`, the payment-link/pending-plan columns to
`payments`, and their indexes. Both tables already have RLS from V2, so new
columns inherit the existing policies; no new policy is created.

### Known gaps

- No mandates/auto-charge: renewal stays customer-initiated (reminder + pay).
- Abandoned hosted payment links are not auto-cancelled; their PENDING
  invoice simply never settles and a new attempt creates a new link.
- Razorpay production keys and webhook registration (`payment.captured`,
  `order.paid`, `payment.failed`, `payment_link.paid`) are deployment tasks,
  not code.
