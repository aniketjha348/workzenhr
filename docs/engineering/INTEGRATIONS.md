# INTEGRATIONS — WorkZenHR

> Status legend: **CONTRACT** = Java interface/DTOs ported, no
> implementation (the Wave-B state for almost everything below);
> **TARGET-ONLY** = no Java contract exists yet, master-prompt design only;
> **ENV (proposed)** = env names carried in module specs/TODOs for the
> future impl — ⚠ **not read by any code today** unless a row says so.
> Grounding: `backend/pom.xml` (no AWS SDK, no mail starter, no OAuth2
> client, no queue library — verified by grep), `docs/modules/*.md`,
> `deploy/docker-compose.yml`. **`.env.example` now exists at the repo
> root** (Wave C) but *deliberately omits* provider variables (its
> "intentionally absent" section: names must be added in the same change
> that lands the owning adapter). The env names below are therefore
> spec-derived **proposals**, not yet catalogued there.
>
> Architectural rule (all rows): provider logic lives behind an adapter
> interface in the owning module's `application/` + `infrastructure/`
> (module boundaries enforced by ArchUnit); domain services never call a
> provider SDK directly; credentials come from the environment only;
> a provider failure must **never fabricate success** (no fake PAID, no
> fake "email sent", no fake signed document).

---

## 1. Inventory summary

| Integration | Owner module | Status | Contract location | Env names |
|---|---|---|---|---|
| **Razorpay** (subscription signup payments) | `billing` (+ signup flow in `auth`) | CONTRACT only — no impl, **no webhook route**, nothing confirms payment server-side today | `billing/application/RazorpayService.java`, `RazorpayOrderService`; routes `POST /api/v1/auth/razorpay-order`, platform billing APIs | `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` (ENV, specs; not in `.env.example` yet) |
| **Email / SMTP** | `notifications` (+ platform settings gates) | TARGET-ONLY in Java (in-app notification contract exists; **no mail code**) | `notifications/application/NotificationDeliveryService.java` (in-app semantics); TS behaviour documented in `notifications.md` | `SMTP_*` family **(proposed; not in `.env.example` yet)** — see §3 |
| **S3-compatible object storage** | `documents` (used later by payroll certificates/proofs) | CONTRACT only — interface exists, **no driver impl, no AWS SDK in pom** | `documents/application/DocumentStorageService.java`, `StoredObject`, `DocumentDownloadResult` | `STORAGE_DRIVER`, `STORAGE_LOCAL_ROOT`, `S3_BUCKET`, `S3_REGION`/`AWS_REGION`, `S3_ENDPOINT`, `S3_ACCESS_KEY_ID`, `S3_SECRET_ACCESS_KEY`, `S3_SSE*` (ENV, specs; not in `.env.example` yet) |
| **Redis + job queues** | `infrastructure` / `worker` (cross-cutting) | Redis starter + compose service exist (**CURRENT**); queue/worker TARGET-ONLY | Port seams: `notifications` delivery semantics, payroll async-compute policy; `worker/package-info.java` placeholder | `REDIS_HOST`, `REDIS_PORT` (**CURRENT, read today**); password/TLS (proposed) |
| **E-sign** | `documents`/`lifecycle` (future) | **TARGET-ONLY** — no Java interface found | Master §3.14 requirements; letter rendering exists (`LetterRequestService.issue`) without any signature envelope | Provider-specific, **(proposed)** |
| **Accounting** (payroll journals/exports) | `payroll` → external accounting (future) | **TARGET-ONLY** — bank-advice CSV calculator is payroll P2, not ported | `payroll.md` calculator inventory #26–27; journal mapping is master §3.8G design | Export-config only, **(proposed)** |
| **Biometric / attendance devices** | `attendance` (future sources) | **TARGET-ONLY** — punch endpoints contracted, no device adapter | Master §3.5 (“sources must be pluggable”); `attendance.md` contracts | Device/API credentials **(proposed)** |
| **SSO / OIDC / SAML** | `auth` (future) | **TARGET-ONLY** — no OAuth2 starter in pom, no interfaces | Current identity is email/password contracts (`auth.md`); master §9/§13 mention SSO behind interfaces | Provider client id/secret, metadata URLs **(proposed)** |
| **SMS / WhatsApp / push / calendar** | `notifications`/`communications` (future) | **TARGET-ONLY** | Master §3.13/§13 adapter intent only | Provider keys **(proposed)** |
| **Outbound tenant webhooks** | platform (future module) | **TARGET-ONLY** — no subscription/delivery contracts in the 20 modules | Conventions in `API_SPECIFICATION.md` §8 | Signing secrets per subscription (store hashed/HMAC keys, future) |

---

## 2. Razorpay — billing payments ⚠ money path, highest care

**Contract:** `billing/application/RazorpayService.java` — `createOrder`,
`fetchPayment`, `verifyPaymentSignature`, `verifyWebhookSignature`,
`razorpayConfigured`, `publicKeyId`. Pricing is split into
`RazorpayOrderService` (server-side priced signup order from the active
`Plan` row; rejects free plans; never trusts a UI amount) vs
`RazorpayService` (gateway transport). Ported DTOs/interfaces only —
**no HTTP client implementation exists**.

**Routes today:** `POST /api/v1/auth/razorpay-order` (public entry in the
signup flow; order id/amount/currency/public key/plan/seats returned) and
platform billing CRUD (`/api/v1/platform/plans|subscriptions|payments`,
renew/reprice/snapshots/retry). **There is no Razorpay webhook route and
no single-subscription GET — do not invent them** (`billing.md`).

**The open decision (blocks selling anything):** TS defines
`verifyWebhookSignature`/`verifyPaymentSignature`/`fetchPayment` with
**zero callers** — today nothing confirms a Razorpay payment server-side.
Before production money moves, choose and implement **either** checkout-
return verification (signature check + `fetchPayment` captured-state
check) **or** a webhook endpoint (raw-body signature verification,
idempotent payment recording, subscription activation), and assign route
ownership (auth signup flow vs billing). The console gateway used for
renewals/retry in TS fabricates PAID rows in dev and **fails closed in
production** with `PAYMENTS_NOT_CONFIGURED` — preserve that gate (or its
verified replacement); dashboard revenue sums depend on it.

**Security requirements (impl must preserve, per `billing.md`):**

- Signatures: checkout = `HMAC_SHA256(order_id + "|" + payment_id, key_secret)`;
  webhook = `HMAC_SHA256(rawBody, webhook_secret)` over the **raw body**
  (re-serialising parsed JSON breaks verification). Constant-time compare
  (TS `timingSafeEqual` equivalent).
- Amounts are integer **paise** end-to-end at the gateway;
  `Payment.amount` is rupees `Decimal(14,2)` — convert explicitly via the
  pricing port (`paiseToRupees`), never reinterpret ints. `createOrder`
  rejects < 100 paise (₹1).
- Duplicate/out-of-order provider events must be safe: idempotent
  recording (inbox/dedupe on provider event/payment id) + status-guarded
  transitions (atomic `claimPaymentRetry` pattern already contracted).
- Logs: gateway failures logged with path/status only — **never secrets,
  signatures, or full payloads** (see `SECURITY.md` §8).
- Env: `RAZORPAY_KEY_ID` (public — safe for browser), `RAZORPAY_KEY_SECRET`,
  `RAZORPAY_WEBHOOK_SECRET` — environment only, rotation per `SECURITY.md`.
  ⚠ None of these is in `.env.example` yet — that file *deliberately*
  omits provider variables until the owning adapter lands (add them in
  the same change as the impl, placeholders only).

---

## 3. Email / SMTP — notifications TODO

**Java status: NO mail contract or implementation.** What exists is the
**in-app** delivery contract `notifications/application/NotificationDeliveryService.java`
(`notifyPermissionHolders`, `notifyEmployeeUser`) plus the inbox/preferences
API — semantics contracted: persist DB row first, realtime/email
best-effort after, never fails the triggering request, actor excluded,
preference-muted kinds filtered (via the queue processor in TS).

**TS behaviour the future mail impl must reproduce** (`notifications.md`):
v1 sends email **only** for `LEAVE` permission-holder jobs, only when SMTP
is configured **and** platform setting `notifications.leaveEmails` is on;
plain-text `title` + `body+link`, one mail per recipient to
`TenantUser.email`, never throws (row already committed). `employee-user`
branch sends no email in v1; `payrollEmails`/`weeklyDigest` settings exist
but have no sending path — do not assume they mail anything.

**Impl TODOs:** SMTP port (starter/adapter decision — **no mail dependency
in pom today**), settings access (`leaveEmails` gate), template versioning,
bounce handling, and the queue worker that invokes it (§5).
**Env names (PROPOSED placeholders, not read by code, and deliberately
absent from `.env.example` until the mail impl lands):** `SMTP_HOST`,
`SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM`/`MAIL_FROM`,
`SMTP_TLS`/`SMTP_STARTTLS` — finalise in `.env.example` when the mail impl
is scoped; reconcile with any names the Wave-C `.env.example` agent picks.

**Security/production requirements (master §17):** sending-domain setup
(SPF/DKIM/DMARC), bounce/complaint handling, no sensitive payroll/personal
content in mail bodies (link to authenticated app instead — the TS
`body+link` shape is the ceiling), per-recipient addressing (no CC fan-out
leaking employee lists), opt-out/preference respect for non-transactional
mail, credentials env-only.

---

## 4. S3-compatible storage — documents interface exists

**Contract:** `documents/application/DocumentStorageService.java` —
`put`, `get`, `delete`, `presignDownloadUrl`, `generateKey`.
Keys are tenant-prefixed `{tenantId}/{uuid}-{safeName}`; implementations
**must reject traversal** (`..`, absolute paths, backslashes). Semantics
ported from TS `StorageDriver` (`documents.md`):

- `local` driver: filesystem under `STORAGE_LOCAL_ROOT` (default
  `<cwd>/storage`); presigning unsupported → routes **stream bytes**
  (`Content-Disposition: attachment`, `nosniff`, `CSP: sandbox`,
  `Cache-Control: private, no-store`).
- `s3` driver: S3-compatible, SSE (AES256-or-KMS), path-style/endpoint
  options, presigned GET TTL clamped **60..3600s, default 300s**.

**Status:** interface only — **no local/S3 implementation, no AWS SDK in
`pom.xml`, no storage service in compose**. Pending integrator decisions:
driver selection, download shape (streaming vs presigned redirect — the
copied frontend expects a blob, so the contract changes either way), and
where payroll tax-certificate/proof files plug in
(`tax-certificates/{id}/download` and run-export are `ApiResponse<String>`
stubs today).

**Security requirements:** private bucket (never raw public URLs for
sensitive files); signed URL issued **only after** server-side tenant +
identity + permission + visibility checks (tiers in `SECURITY.md` §4.3),
short expiry, access-log write (`DocumentAccessLog`, contracted);
tenant-prefixed keys; upload-side magic-byte sniffing + 5 MB cap live in
the documents service spec (claimed MIME never trusted); malware scanning
is a **TARGET hook, not present**; orphan-object cleanup on failed row
insert is contracted semantics. **Env (names from the documents spec,
not yet read by code, and deliberately absent from `.env.example` until
the driver lands):** `STORAGE_DRIVER=local|s3`, `STORAGE_LOCAL_ROOT`,
`S3_BUCKET`, `S3_REGION`/`AWS_REGION`, `S3_ENDPOINT`,
`S3_ACCESS_KEY_ID`, `S3_SECRET_ACCESS_KEY`, `S3_SSE*` (+ endpoint style
options) — reconcile final names in `.env.example`.

---

## 5. Redis & queues — worker target

**CURRENT:** `spring-boot-starter-data-redis` in pom; `redis:7-alpine`
service in compose (no password — local only; port loopback-bound since
Wave C); `REDIS_HOST`/`REDIS_PORT`
wired in `application.yml` + compose. That is all: **no queue library, no
producer/consumer code, no worker process** (`worker/package-info.java`
and `infrastructure/package-info.java` are TODO placeholders describing
the TS `src/workers/**`, `src/infrastructure/queue|email|storage` ports).

**TARGET (master §14; TS BullMQ semantics mapped in module docs):**

- Job domains: tenant provisioning/domain verification, invitations/
  email/notifications/reminders, attendance aggregation, leave
  accrual/expiry, payroll compute (TS threshold: ≥500 employees ⇒ queued,
  `payroll-queue-policy` P2) + payslip generation/exports, file scanning,
  imports/exports, workflow/SLA timers, billing/dunning/webhook inbox,
  usage metering.
- Every job carries **validated tenant id + actor/system identity +
  correlation id + idempotency key**; the worker **revalidates tenant
  status, permissions and target ownership** before sensitive side effects
  (a queued job is not an authorization).
- Retry **only** safe/idempotent operations; exponential backoff +
  dead-letter queue; job state visible to authorised operators with
  **redacted payloads**; timeouts/concurrency limits/tenant fairness
  quotas/cancellation defined per queue.
- Reliable publication via **transactional outbox/inbox** (TARGET — no
  outbox exists yet); never in-memory timers for business-critical
  scheduling (payroll cut-offs, reminders).
- Redis usage discipline: tenant-scoped key prefixes for cache/pub-sub
  (SSE bridging for multi-instance notifications is a mapped TODO in
  `notifications.md`); Redis is **not** a source of truth — losing it must
  not lose payroll/legal data (backup posture in `DEPLOYMENT.md` §7).
- Notification delivery is the first consumer to port (producer +
  `processNotificationJob` processor semantics in `notifications.md`):
  queued-with-inline-fallback, best-effort, post-commit execution.

**Env:** `REDIS_HOST`, `REDIS_PORT` (CURRENT). `REDIS_PASSWORD` / TLS
options are **proposed** (not read today — add to config when Redis auth
is enabled, mandatory outside local dev).

---

## 6. TARGET-ONLY adapters (no Java contracts — do not mistake intent for code)

### 6.1 E-sign

Master §3.14: provider adapter capturing signer identity, timestamps,
envelope id, document hash, final signed artefact; “do not claim legally
valid e-sign without a compliant provider/configuration”. **Java today:**
letter issuance renders immutable snapshots with serial numbers
(`LetterRequestService`) — **no signature-request/envelope contract
exists**. Future adapter must follow §7 (signed provider callbacks,
hash-before-sign, tenant-bound document checks). Env: provider-specific
**(proposed)** — set names only when a provider is chosen.

### 6.2 Accounting integration

Master §3.8G: payroll journal entries with configurable debit/credit
mappings (entity/department/cost-centre/component) + export/integration
to accounting systems. **Java today:** nothing — bank-advice/statutory
export calculators are payroll **P2, not ported** (`payroll.md` #26–27),
and even the bank-advice format is generic CSV, not bank/accounting-
specific. Treat any future export as sensitive (salary data → file
permissions, checksums, audit `payroll.export` per TS behaviour).

### 6.3 Biometric / attendance devices

Master §3.5: attendance sources pluggable (web, mobile, admin, biometric,
API, future GPS/geofence opt-in). **Java today:** punch/correction/shift/
holiday endpoints contracted (`attendance.md`); **no device adapter, no
device-auth contract**. Future device ingestion must be §7-grade: signed
device payloads bound to tenant+device identity, duplicate/out-of-order
tolerance, idempotent event ids, raw punches immutable, derivations
recomputable — and **no covert location tracking** (GPS only opt-in,
disclosed, minimised, policy-versioned).

### 6.4 SSO / OIDC / SAML

**Java today:** email/password contracts only; `spring-boot-starter-oauth2-*`
absent from pom; no SAML/OIDC interfaces. Future SSO must preserve the
platform/tenant identity separation (`SECURITY.md` §2): tenant SSO binds
to the tenant host + membership, platform SSO never implies tenant access;
account-linking (SSO identity ↔ existing `TenantUser`) needs its own
anti-takeover design (verified-email matching alone is not sufficient).
MFA-by-policy (master §9) is likewise TARGET.

**Decision gap (open, 2026-12-12):** enterprise procurement requires SAML 2.0
*and* OIDC, because no single protocol covers both Okta/Entra ID (OIDC-first)
and the legacy HR/IdP estates of enterprise buyers (SAML-first). Recommended
shape when this is scheduled, in the project's own ports/adapters style:

1. A `SsoProviderPort` in `platform/tenant` keyed by tenant, with a
   per-tenant config row (`issuer`, `clientId`, metadata/JWKS reference,
   allowed domains, `jitProvisioning` flag) — never a global env-only
   config, since each enterprise tenant brings its own IdP.
2. `spring-boot-starter-oauth2-client` (OIDC) and `spring-security-saml2-service-provider`
   (SAML) behind that one port; the existing `AuthSessionFilter` and
   `CurrentUserProvider` contracts stay the only entry point to identity,
   so no module learns about SSO.
3. **Never** auto-link an SSO identity by verified email (account takeover).
   First login for an unknown identity either lands in a pending state for
   an HR/owner approval or is refused; linking is an explicit, audited action.
4. SCIM 2.0 user/group provisioning is a separate, larger decision and is
   **not** implied by SSO support.
5. Platform-console SSO stays out of scope until the tenant flow is proven:
   platform access is the highest blast radius and shares no tenant membership.

Status: **design only.** No dependency, no interface, no route exists yet.

### 6.5 SMS / WhatsApp / push / calendar

Mentioned in master §3.13/§13 as provider adapters behind tenant consent/
settings. **No contracts, no env names, nothing to configure today.**
Notification preferences (`notifications` module, 9 kinds) are the seam a
future channel adapter would plug into — preferences currently filter
in-app + the single LEAVE email mirror only (§3).

### 6.6 Outbound webhooks (tenant-configured)

No subscription/delivery persistence in the current 20 modules. When
built: conventions in `API_SPECIFICATION.md` §8 (signed, idempotent,
retried, delivery-logged) + the SSRF/object-ownership rules in §7 below.
Workflow-engine outbound calls (master §4) inherit the same rules —
arbitrary destinations and user-authored code execution are forbidden.

---

## 7. Cross-cutting security requirements for ALL integrations

1. **Signature verification:** HMAC over the **raw body**, constant-time
   comparison, provider secret from env only, timestamp/replay window
   where supported, reject-before-parse on size/signature failure.
   Idempotent inbox (unique provider event id) before any state change;
   duplicate/out-of-order deliveries are normal input, not errors.
2. **SSRF guards (any outbound URL — webhooks, device callbacks, SSO
   discovery, future sync endpoints):** https-only allowlists enforced in
   code (not config alone), DNS resolution checked against private/
   link-local/metadata ranges **and re-checked after redirects**,
   connect/read timeouts, response-size caps, no credential leakage to
   redirected hosts. User-supplied URLs require an ownership challenge
   before first use (master §4/§10).
3. **No fake success:** provider timeouts/5xx surface as failures (queued/
   retried where idempotent); PAID/sent/signed states require provider
   confirmation; console/dev drivers fail closed outside local profiles
   (the Razorpay pattern, §2, is the template).
4. **Secrets & logs:** env/secret-store only; log provider ids/status —
   never secrets, signatures, auth headers, or full payloads containing
   PII/payroll data (`SECURITY.md` §8 redaction applies to every adapter).
5. **Tenant binding:** every inbound event/job/sync payload is bound to a
   tenant by **server-side** mapping (subscription, device registry,
   account link) — a tenant id inside a provider payload is a claim to
   verify against that mapping, never the source of truth.
6. **Source-of-truth rules** (master §10) must be written per integration
   before impl (who wins on conflict for employee/attendance/payroll
   records) — currently unwritten for all TARGET-ONLY rows above.

---

## 8. Status & next steps (honest)

| Integration | Done when… | Tracker |
|---|---|---|
| Razorpay | impl + checkout/webhook decision + signature/idempotency tests (S17, `SECURITY.md` §9) | `TASKS.md` Phase 2 + `billing.md` Risks |
| Email/SMTP | mail adapter + `leaveEmails` gate + worker consumer (§5) | `notifications.md` Risks; Phase 6/7 |
| S3 storage | driver impl + SDK dependency + download-shape decision + sniff/scan hooks | `documents.md` Risks; Phase 6 |
| Redis/queues | queue port (producer/processor/DLQ) + first consumer (notifications), then payroll compute | Phase 1 infra → Phase 5 payroll |
| E-sign/accounting/biometric/SSO/SMS/etc. | ADR per provider + adapter contract + §7 controls, before any code | Roadmap Phase 7 candidates |

Until a row above flips with executed evidence, user-facing copy must
label the capability unavailable/in-development (master §1.1) — **never
present a contract interface as a working integration**.

---

*Companions: `SECURITY.md` (threat model, secrets, test matrix) ·
`API_SPECIFICATION.md` §8 (webhook conventions) · `DEPLOYMENT.md`
(compose reality, env/catalogue, prod DNS/TLS) · module specs
`docs/modules/{billing,notifications,documents,attendance,payroll}.md`.*
