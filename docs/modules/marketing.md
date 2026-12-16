# marketing — module port notes

## Verdict: marketing legitimately has almost no backend

`src/modules/marketing/index.ts` (in `D:\hrms`) says this verbatim:

> Marketing is a pure-presentation module: it owns public pages only and has
> no domain contracts, services or repositories.

That is accurate in the source. Everything under `src/modules/marketing/` is
`ui/` (React pages/sections) plus `legal-content.ts`, a static content
constant rendered by the frontend. **There is no marketing-owned Prisma
model, no marketing service and no marketing API route in TS.** The public
endpoints the marketing pages call are real backend routes, but every one of
them is owned by another module (see Endpoints). Therefore:

- `domain/` — **no `@Entity` files** (all candidate models are owned elsewhere; see below).
- `infrastructure/` — **no JpaRepository files** (no marketing entities to persist).
- `application/` — service *interfaces* + DTO records for the four public
  operations the marketing site consumes (no implementations, per instructions).
- `api/` — three `@RestController` facades for those public paths, delegating
  to the application interfaces and returning `ApiResponse<...>`.

These Java facades exist so the frontend contract (`/api/v1/public/...`) has a
home in this module; they do **not** claim ownership of the underlying data.
The implementations must delegate to the owning modules (TODO below).

## Source files inspected (D:\hrms, read-only)

| File | What it proved |
|---|---|
| `src/modules/marketing/index.ts` | Explicitly empty barrel; "pure-presentation … no domain contracts, services or repositories" |
| `src/modules/marketing/legal-content.ts` | Static legal copy (`LEGAL_DOCUMENTS`, `LegalDocKey` privacy/terms/security/dpa) rendered by `ui/LegalPage.tsx`; no API route serves it, no Prisma model |
| `src/modules/marketing/ui/careers-types.ts` | Frontend shape of a public job (`CareersJob` ← GET careers response) |
| `src/modules/marketing/ui/CareersPage.tsx` | Calls `GET /api/v1/public/careers?tenant=<slug>` |
| `src/modules/marketing/ui/sections/CareersApplyDialog.tsx` | Calls `POST /api/v1/public/careers/apply` (incl. `website` honeypot) |
| `src/modules/marketing/ui/DemoRequestPage.tsx` | Calls `POST /api/v1/public/demo-request` (incl. `website` honeypot) |
| `src/modules/marketing/ui/sections/Pricing.tsx` + `pricing-plan-data.ts` | Calls `GET /api/v1/public/plans`; hardcoded `FALLBACK_PLANS` are frontend-only |
| `src/app/api/v1/public/careers/route.ts` | Thin stub → `@/modules/recruitment/api/careers/route` (**recruitment-owned**) |
| `src/app/api/v1/public/careers/apply/route.ts` | Thin stub → `@/modules/recruitment/api/careers/apply/route` (**recruitment-owned**) |
| `src/app/api/v1/public/demo-request/route.ts` | Thin stub → `@/modules/platform-admin/api/public/demo-request/route` (**platform-admin-owned**) |
| `src/app/api/v1/public/plans/route.ts` | Thin stub → `@/modules/billing/api/public-plans/route` (**billing-owned**) |
| `src/app/api/v1/public/tls-check/route.ts` | Thin stub → `@/infrastructure/api/tls-check/route` (**infrastructure-owned**) |
| `src/app/api/v1/public/vitals/route.ts` | Thin stub → `@/infrastructure/api/vitals/route` (**infrastructure-owned**) |
| `src/modules/{recruitment/api/careers,platform-admin/api/public/demo-request,billing/api/public-plans}` | Real route handlers (rate limit + parsing) delegating to their services |
| `src/modules/recruitment/services/careers.service.server.ts` | `listPublicCareers` / `applyToPublicCareers` (tenant-by-slug, OPEN roles, duplicate guard) |
| `src/modules/recruitment/validators/careers.schema.ts` | `CareersListQuerySchema`, `CareersApplySchema` (field limits mirrored in Java DTO validation) |
| `src/modules/platform-admin/services/demo-request.service.server.ts` | `submitDemoRequest` (domain write only; honeypot/rate-limit stay in route) |
| `src/modules/platform-admin/validators/demo-request.schema.ts` | `PublicDemoRequestSchema` (field limits mirrored in Java DTO validation) |
| `src/modules/billing/services/plan.service.server.ts` | `listPublicPlans` (active plans, canonical paise pricing) |
| `src/modules/billing/types.ts` (`PlanDTO`), `calculators/pricing-core.ts` (`PricingTier`) | Public plan row shape |
| `prisma/schema.prisma` | Models `Plan` (L133), `DemoRequest` (L254), `JobOpening` (L1209), `Candidate` (L1233) — all owned by other modules |

## Models → entities

No `@@map`/snake_case `@Table` is needed here: **no entity was created**,
because every candidate model is owned by another module and duplicating it
in marketing would create a second JPA mapping for the same table.

| Prisma model | Owner module (evidence) | Marketing entity? |
|---|---|---|
| `DemoRequest` (`schema.prisma` L254: name/email/company/companySize/message/status NEW\|CONTACTED\|CLOSED/legalHold/anonymisedAt) | **platform-admin** — `platform-admin/api/public/demo-request/route.ts` comment: "the platform-admin module owns the DemoRequest write end to end"; service+repository live there (`dbPlatform`) | **SKIPPED (platform-owned)** — no entity, no repository |
| `Plan` (L133) | **billing** — `billing/api/public-plans/route.ts` → `billing/services/plan.service.server.ts#listPublicPlans` | **SKIPPED (billing-owned)** |
| `JobOpening` (L1209), `Candidate` (L1233) | **recruitment** — `recruitment/api/careers/**` + `services/careers.service.server.ts`; public apply creates a `Candidate` (`stage=APPLIED`, `source=careers_page`) | **SKIPPED (recruitment-owned)** |
| `Tenant` (L70) | platform — resolved by slug/`dbPlatform` in careers service and tls-check | **SKIPPED (platform-owned)** |
| `PlatformSetting` (L229) | platform-admin settings (`getSettings()` gates recruitment feature + base domain) | **SKIPPED (platform-owned)** |
| `CareerApplication` | **Does not exist** in `schema.prisma` (no such model; the apply flow writes `Candidate`) | n/a |

`legal-content.ts` types (`LegalDocument`, `LegalSection`, `LegalDocKey`) are
not Prisma models and have no API route; they were not ported to Java.

## Endpoints

Real public paths verified in `src/app/api/v1/public/*` (all are thin stubs;
the implementation file is shown). Only the first four are marketing-facing
facades in Java; the last two are deliberately **not** created here.

| Method + path | TS implementation (owner) | Marketing Java |
|---|---|---|
| `GET /api/v1/public/careers?tenant=<slug>` | `recruitment/api/careers/route.ts` → `listPublicCareers` (60 req/min/IP, else 429) | `PublicCareersController#listPublicCareers` → `ApiResponse<PublicCareersResponse>` |
| `POST /api/v1/public/careers/apply` | `recruitment/api/careers/apply/route.ts` → `applyToPublicCareers` (5/hr/IP; throttled/honeypot → indistinguishable `{ok:true}`) | `PublicCareersController#applyToPublicCareers` → `ApiResponse<CareersApplyResponse>` |
| `POST /api/v1/public/demo-request` | `platform-admin/api/public/demo-request/route.ts` → `submitDemoRequest` (5/hr/IP; throttled/honeypot → `{ok:true}`) | `PublicDemoRequestController#submitDemoRequest` → `ApiResponse<DemoRequestSubmitResponse>` |
| `GET /api/v1/public/plans` | `billing/api/public-plans/route.ts` → `listPublicPlans` | `PublicPlansController#listPublicPlans` → `ApiResponse<PublicPlansResponse>` |
| `GET /api/v1/public/tls-check?domain=` | `infrastructure/api/tls-check/route.ts` (204 known tenant workspace / 404; no `ok()` envelope) | **Not marketing — infrastructure-owned, intentionally absent here** |
| `POST /api/v1/public/vitals` | `infrastructure/api/vitals/route.ts` (204 beacon, nothing persisted) | **Not marketing — infrastructure-owned, intentionally absent here** |

Frontend callers (already ported UI, unchanged): `CareersPage.tsx`,
`CareersApplyDialog.tsx`, `DemoRequestPage.tsx`, `Pricing.tsx`, plus the
signup flow's `GET /api/v1/public/plans` (`auth/ui/SignupPage.tsx`).

## Services (Java interfaces; no implementations)

| Java interface (`com.workzenhr.modules.marketing.application`) | Methods | TS counterpart |
|---|---|---|
| `PublicCareersService` | `listPublicCareers(String tenantSlug)`, `applyToPublicCareers(ApplyToCareersRequest)` | `recruitment/services/careers.service.server.ts` |
| `PublicDemoRequestService` | `submitDemoRequest(SubmitDemoRequestRequest)` | `platform-admin/services/demo-request.service.server.ts#submitDemoRequest` |
| `PublicPlansService` | `listPublicPlans()` | `billing/services/plan.service.server.ts#listPublicPlans` |

DTO records (one public type per file, all in `application/`):
`CareersTenantDto`, `CareersJobDto`, `PublicCareersResponse`,
`ApplyToCareersRequest` (validation mirrors `CareersApplySchema`),
`CareersApplyResponse`, `SubmitDemoRequestRequest` (validation mirrors
`PublicDemoRequestSchema`), `DemoRequestSubmitResponse`,
`PublicPricingTierDto`, `PublicPlanDto` (mirrors the *public* `listPublicPlans`
mapping — canonical paise fields + legacy rupee fields; unlike platform
`planToDTO` it has no `modulesInitialized`), `PublicPlansResponse`.

Controllers (`com.workzenhr.modules.marketing.api`): `PublicCareersController`,
`PublicDemoRequestController`, `PublicPlansController` — constructor-inject
the interface above and wrap the result in `ApiResponse.ok(...)`. The careers
GET controller lower-cases the slug, mirroring the TS route
(`q.tenant.toLowerCase()`).

## Cross-module TODOs

1. **Implementations / wiring (blocking).** No service implementations exist
   yet (per instructions), so the controllers have no beans to inject at
   runtime. Each interface must be implemented by delegating to the owning
   module's operations — recruitment (`listPublicCareers`/`applyToPublicCareers`,
   incl. tenant-by-slug resolution, the recruitment-feature 404 gate, OPEN-role
   and duplicate checks), platform-admin (`submitDemoRequest`, email
   lower-cased, `status=NEW`), billing (`listPublicPlans`, active plans only,
   JSON `features`/`tiersJson`/`modules` parsing). The marketing boundary rule
   (no imports of other business modules) means the orchestrator must decide
   where these delegating implementations live; that decision is intentionally
   not made here.
2. **Anti-abuse must be reproduced in the implementation layer.** TS routes
   enforce per-IP rate limits (careers GET 60/min → 429; careers apply and
   demo-request 5/hour → silently swallowed as `{ok:true[,throttled:true]}`)
   and drop honeypot submissions (`website` non-empty) with the same
   indistinguishable success. Nothing in these Java files implements that yet.
3. **Error-code mapping.** TS throws coded errors (404 `TENANT_NOT_FOUND` /
   `JOB_NOT_FOUND`, 409 `ALREADY_APPLIED`, 429 `RATE_LIMITED`). The shared
   `BusinessException(String)` carries only a message; whoever wires errors
   must map to the same HTTP statuses, or the careers page's "404 → notfound"
   handling (`CareersPage.tsx` checks `err.status === 404`) will break.
4. **Entities/repositories belong to the owning modules.** `DemoRequest`
   (platform-admin), `Plan` (billing), `JobOpening`/`Candidate`/`Tenant`
   (recruitment/platform) get their JPA entities there — marketing must not
   add duplicates.
5. **tls-check and vitals** need homes in the infrastructure port (204-style,
   non-envelope responses); they are not part of this module.

## Risks / uncertainties

- **Ownership surprise is intentional and documented above.** Anyone expecting
  a `DemoRequest` entity in marketing will not find one — by design, per the
  source (`index.ts` + platform-admin ownership comment). If the orchestrator
  later reassigns ownership, the entity/repo/serviceimpl move here.
- **Demo `message` length differs frontend vs server:** UI schema caps at
  1000 chars (`DemoRequestPage.tsx`), server schema at 2000
  (`PublicDemoRequestSchema`). The Java DTO uses the server value (2000).
- **Null-field JSON shape:** TS omits absent fields (e.g. no `throttled` on a
  normal apply success); Java records here will serialize `null`s (no Jackson
  annotations are permitted by the import rule). Current frontend consumers
  are defensive (`typeof res.applicationId === "string"`), so this is expected
  to be safe, but it is not byte-identical to TS.
- **`postedAt` is `String` (ISO-8601)** in `CareersJobDto`, matching the TS
  wire format rather than a Java time type.
- **`PublicPlanDto.modules` null vs `[]` matters in TS** (null = uninitialized,
  legacy fallback). Modelled as a nullable `List<String>`; implementations
  must preserve the distinction, and `tiers`/`features` are JSON text columns
  on the billing-owned `Plan` that the billing implementation parses.
- **Legal content is not production-ready copy:** `legal-content.ts` carries a
  template notice — placeholders such as `[CITY]` and the example address
  `support@workzenhr.example` must be completed and counsel-reviewed before
  go-live. It is frontend-only here; no Java port was made.
- Careers listing semantics to preserve in any implementation: only ACTIVE
  tenants, only `OPEN` roles, recruitment feature flag off ⇒ same
  indistinguishable 404 as an unknown tenant; apply uses one error for
  missing/closed/other-tenant jobs (no id probing).
