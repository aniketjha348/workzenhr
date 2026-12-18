# Recruitment module (Java port)

Modular-backend port of `D:\hrms\src\modules\recruitment` (+ its `src/app/api/v1/**` thin stubs) to
`backend/src/main/java/com/workzenhr/recruitment` (Java 25, Spring Boot 3.5.16, jakarta.*, Spring Data
JPA, no Lombok). Entities/services/controllers only — **no service implementations yet** (next wave).

## Source files

| Area | Source (D:\hrms) |
|---|---|
| Route stubs (real paths) | `src/app/api/v1/tenant/recruitment/{jobs,jobs/[id],candidates,candidates/[id],interviews,interviews/[id],analytics}/route.ts`, `src/app/api/v1/public/careers/route.ts`, `src/app/api/v1/public/careers/apply/route.ts` (each re-exports the module implementation) |
| HTTP layer | `src/modules/recruitment/api/recruitment/{jobs,jobs/[id],candidates,candidates/[id],interviews,interviews/[id],analytics}/route.ts`, `src/modules/recruitment/api/careers/{route,apply/route}.ts` |
| Services | `src/modules/recruitment/services/{job,candidate,interview,analytics,careers}.service.server.ts`, `services/recruitment-logic.ts` (pure) |
| Repositories | `src/modules/recruitment/repositories/{job,candidate,interview,analytics}.repository.server.ts` |
| Validators | `src/modules/recruitment/validators/{job,candidate,interview,careers}.schema.ts` |
| Types | `src/modules/recruitment/types.ts`, barrel `index.ts` |
| UI call sites (confirm paths/shapes) | `src/modules/recruitment/ui/{RecruitmentPage,OpeningsTab,JobDialog,PipelineTab,CandidateDialog,AddCandidateDialog,InterviewsTab,InterviewForm}.tsx`, `ui/recruitment-constants.ts`; public UI in `src/modules/marketing/ui/CareersPage.tsx`, `sections/CareersApplyDialog.tsx` |
| Models | `prisma/schema.prisma` — `JobOpening` (l.1209), `Candidate` (l.1233), `Interview` (l.1257) |

## Models → entities

Prisma ids are `String @id @default(cuid())` → JPA `String` + `@GeneratedValue(strategy = GenerationType.UUID)`
(id column length 36). **Uncertainty:** generated ids will be UUID strings, not cuids. Ids are opaque to the
frontend, but existing cuid rows/foreign keys and any cuid-format assumptions must be handled at migration
time (see Risks).

| Prisma model | Entity (`domain/`) | Table | Notes |
|---|---|---|---|
| `JobOpening` | `JobOpening.java` | `job_opening` | `@@index([tenantId,status])` → `idx_job_opening_tenant_status`. Defaults: `employmentType=FULL_TIME`, `workMode=ONSITE`, `openings=1`, `status=OPEN`. `departmentId` is a plain scalar (FK to organization module — not imported). `@PrePersist/@PreUpdate` maintain `postedAt/createdAt/updatedAt` (Prisma `@default(now())/@updatedAt`). |
| `Candidate` | `Candidate.java` | `candidate` | `@@unique([tenantId,jobOpeningId,email])` → `uk_candidate_tenant_job_email`; indexes `idx_candidate_tenant_stage`, `idx_candidate_tenant_job_stage`. Defaults: `stage=APPLIED`. `jobOpeningId` scalar FK (job title resolved via `JobOpeningRepository`). `hiredAt` stamped by service on HIRED. |
| `Interview` | `Interview.java` | `interview` | `@@index([tenantId,scheduledAt])` → `idx_interview_tenant_scheduled`. Defaults: `mode=VIDEO`, `outcome=PENDING` set by service. `interviewer` stays free text (no Employee link in source). No `updatedAt` in Prisma — none added. |
| — (pure logic) | `RecruitmentLogic.java` | — | Port of `recruitment-logic.ts` (see below); not an entity. |

All entities carry `tenantId` (Prisma `tenantId String`, non-null). Public careers has no tenant column of
its own: the tenant is resolved from the careers slug, then scoped via `JobOpening.tenantId`/`status=OPEN`
(mirroring `findOpenJobByIdForPublic(id, tenantId)`), so applications always land in the job's tenant.

Column lengths follow the zod validators where the Prisma schema is unbounded text
(`description`/`notes`/`feedback` 4000, `summary` 2000).

## Endpoints

Base paths are the real `app` paths. Tenant routes require `recruitment:read` (GET) / `recruitment:write`
(POST/PATCH) + platform feature gate `features.recruitment` + maintenance gate (writes) in TS — see
Cross-module TODOs; controllers currently take placeholder `X-Tenant-Id`/`X-Actor-*` headers and delegate.

| # | Method & path | TS handler | Permissions | Request | Response (`ApiResponse<…>` data) |
|---|---|---|---|---|---|
| 1 | `GET /api/v1/tenant/recruitment/jobs?status&page&pageSize` | `jobs/route.ts GET` → `job.service.listJobs` | `recruitment:read` | `status∈OPEN,ON_HOLD,CLOSED?`, `page=1`, `pageSize=50 (≤100)` | `PagedResponse<JobOpeningDTO>` (rows include `candidateCounts`, `totalCandidates`) |
| 2 | `POST /api/v1/tenant/recruitment/jobs` (201) | `jobs/route.ts POST` → `createJob` | `recruitment:write` + feature + maintenance | `JobCreateRequest` | `JobOpeningResponseDTO {job}` |
| 3 | `PATCH /api/v1/tenant/recruitment/jobs/{id}` | `jobs/[id]/route.ts PATCH` → `patchJob` | `recruitment:write` + feature + maintenance | `JobPatchRequest` | `JobOpeningResponseDTO {job}` |
| 4 | `GET /api/v1/tenant/recruitment/candidates?jobId&stage&search&page&pageSize` | `candidates/route.ts GET` → `listCandidates` | `recruitment:read` | filters nullable; `page=1`, `pageSize=20 (≤100)` | `PagedResponse<CandidateDTO>` |
| 5 | `POST /api/v1/tenant/recruitment/candidates` (201) | `candidates/route.ts POST` → `createCandidate` | `recruitment:write` + feature + maintenance | `CandidateCreateRequest` | `CandidateResponseDTO {candidate}` |
| 6 | `PATCH /api/v1/tenant/recruitment/candidates/{id}` | `candidates/[id]/route.ts PATCH` → `patchCandidate` | `recruitment:write` + feature + maintenance; **`employees:write` additionally when `createEmployee=true`** (TS SEC-04 check) | `CandidatePatchRequest` | `CandidatePatchResponseDTO {candidate, employeeId?}` |
| 7 | `GET /api/v1/tenant/recruitment/interviews?candidateId&upcoming&page&pageSize` | `interviews/route.ts GET` → `listInterviews` | `recruitment:read` | `upcoming∈{"1","true"}`; `page=1`, `pageSize=50 (≤100)` | `PagedResponse<InterviewDTO>` |
| 8 | `POST /api/v1/tenant/recruitment/interviews` (201) | `interviews/route.ts POST` → `createInterview` | `recruitment:write` + feature + maintenance | `InterviewCreateRequest` | `InterviewResponseDTO {interview}` |
| 9 | `PATCH /api/v1/tenant/recruitment/interviews/{id}` | `interviews/[id]/route.ts PATCH` → `patchInterview` | `recruitment:write` + feature + maintenance | `InterviewPatchRequest` | `InterviewResponseDTO {interview}` |
| 10 | `GET /api/v1/tenant/recruitment/analytics` | `analytics/route.ts GET` → `getRecruitmentAnalytics` | `recruitment:read` + feature | — | `RecruitmentAnalyticsDTO` |
| 11 | `GET /api/v1/public/careers?tenant=<slug>` | `careers/route.ts GET` → `listPublicCareers` | public; per-IP 60/min in TS | `tenant` (slug, required, ≤60) | `PublicCareersResponseDTO {tenant:{name,slug}, rows:[PublicJobDTO]}` (≤200 OPEN roles, newest first) |
| 12 | `POST /api/v1/public/careers/apply` | `careers/apply/route.ts POST` → `applyToPublicCareers` | public; per-IP 5/hour in TS (silent `{ok,throttled}`) | `CareersApplyRequest` (+ `website` honeypot) | `CareersApplyResponseDTO {ok, applicationId?, throttled?}` |

No other routes exist: there is no GET/PATCH/DELETE by id for jobs/candidates/interviews beyond the PATCHes
above, and no tenant-scoped DELETE (UI confirms: list/create/patch only).

## Services (`application/` — interfaces + DTO records only, no impls)

| Interface | Methods (TS → Java) | Key rules the impl must preserve |
|---|---|---|
| `JobService` | `listJobs`, `createJob`, `patchJob` | Department must exist in tenant (404); merged salary-band check; `CLOSED→closedAt=now`, `OPEN→closedAt=null`; audit `recruitment.job_created/job_updated`; list batches per-stage counts (`CandidateRepository.groupCandidateCountsByJob`). |
| `CandidateService` | `listCandidates`, `createCandidate`, `patchCandidate` | Closed job → 409; email lower-cased, duplicate per `(tenant,job,email)` → 409 incl. unique-race mapping; stage machine via `RecruitmentLogic` (illegal → 409); `createEmployee` requires HIRED; hire tx: seat lock, duplicate-employee guard, employee + `HIRED` event + `hiredAt`, audits. |
| `InterviewService` | `listInterviews`, `createInterview`, `patchInterview` | No scheduling when candidate `HIRED`/`REJECTED` (409); `outcome=PENDING`; `scheduledAt` must be a valid future ISO datetime; notify `recruitment:write` holders except actor; audit outcome changes. |
| `RecruitmentAnalyticsService` | `getAnalytics` | Fixed stage order zero-filled; Monday-start week `[Mon, next Mon)`; calendar-quarter hires; `hiredAt ?? updatedAt`; 1-decimal avg. |
| `PublicCareersService` | `listPublicCareers`, `applyToPublicCareers` | Slug → ACTIVE tenant only; feature-disabled indistinguishable from unknown tenant; OPEN-only; duplicate guard; `source=careers_page`, `stage=APPLIED`, `coverNote→summary`. |

Actor-context records mirror the TS ctx types: `JobActorContext`, `CandidateActorContext`,
`InterviewActorContext` (+`actorUserId`), `AnalyticsActorContext`. DTO records (one public type per file)
mirror `types.ts` (`JobOpeningDTO`, `CandidateDTO`, `InterviewDTO`, `RecruitmentAnalyticsDTO` +
`FunnelStageDTO`/`DepartmentCountDTO`), the shared list shape (`PagedResponse<T>`), the `{job}`/`{candidate}`/
`{interview}`/`{candidate,employeeId}` wrappers, the public-careers shapes (`PublicTenantDTO`, `PublicJobDTO`,
`PublicCareersResponseDTO`, `CareersApplyResponseDTO`), and request records porting the four zod schemas
(`JobCreateRequest`, `JobPatchRequest`, `CandidateCreateRequest`, `CandidatePatchRequest`,
`InterviewCreateRequest`, `InterviewPatchRequest`, `CareersApplyRequest`) with bean-validation constraints.

Repositories (`infrastructure/`): `JobOpeningRepository`, `CandidateRepository`, `InterviewRepository`
(Spring Data JPA; tenant-scoped derived finders, the candidate substring-search `@Query`, stage-count
groupings returning `(…, count)` tuples, half-open week count). The TS `analytics.repository.server.ts`
splits across the candidate/job/interview repositories above.

## recruitment-logic port notes

`services/recruitment-logic.ts` is pure (no Prisma/HTTP), shared by API and client UI, unit-tested at
`tests/unit/recruitment-logic.test.ts`. Ported verbatim as `domain/RecruitmentLogic.java` (static utility,
no Spring):

- `CANDIDATE_STAGES = [APPLIED, SCREENING, INTERVIEW, OFFER, HIRED, REJECTED]`.
- `nextCandidateStages(from)`: `APPLIED→[SCREENING,REJECTED]`, `SCREENING→[INTERVIEW,REJECTED]`,
  `INTERVIEW→[OFFER,REJECTED]`, `OFFER→[HIRED,REJECTED]`, anything else (incl. `HIRED`/`REJECTED`, unknown,
  and — Java-only guard — `null`) → `[]` (fail closed).
- `isLegalCandidateTransition(from,to)`: same-stage is a no-op (`true`), else `to ∈ nextCandidateStages(from)`.
- `isValidSalaryRange(min,max)`: `min==null || max==null || max>=min` (used for create refine and the
  **merged** patch band in `JobService.patchJob`).

Stages remain `String` everywhere (entity/DTO/validation `@Pattern`), matching the TS string-union contract;
introducing a Java enum would change the wire/DB representation decisions — deferred. The UI-only option
lists in `ui/recruitment-constants.ts` (`WORK_MODES`, `EMPLOYMENT_TYPES`, `INTERVIEW_MODES`, `INTERVIEW_OUTCOMES`,
`SOURCE_OPTIONS`) are not ported as backend constants; the allowed values are encoded in the request
`@Pattern`s instead. The analytics stage lists in `analytics.service.server.ts`
(`RECRUITMENT_STAGES`, `ACTIVE_STAGES=[APPLIED,SCREENING,INTERVIEW,OFFER]`) are service-impl concerns.

## Cross-module TODOs (impl wave)

1. **Auth/session (auth module):** replace `X-Tenant-Id`/`X-Actor-*` placeholder headers with the session
   tenant context; enforce `recruitment:read/write`, the extra `employees:write` check when
   `createEmployee=true`, and map `BusinessException` messages to the TS `ApiError` codes/statuses
   (`JOB_NOT_FOUND` 404, `DEPARTMENT_NOT_FOUND` 404, `INVALID_SALARY_RANGE` 400, `JOB_CLOSED`/`DUPLICATE_CANDIDATE`/
   `INVALID_TRANSITION`/`EMPLOYEE_EXISTS`/`ALREADY_APPLIED` 409, `INVALID_STATE` 409, `CANDIDATE_NOT_FOUND`/
   `INTERVIEW_NOT_FOUND` 404, `CREATE_EMPLOYEE_REQUIRES_HIRED` 400, tenant/feature 404s on public routes).
   `com.workzenhr.common.BusinessException(String)` carries no code/status — a shared typed exception is needed.
2. **Platform settings:** `features.recruitment` gate (tenant routes → 403 `FEATURE_DISABLED`; public routes →
   indistinguishable 404) and the maintenance gate on writes.
3. **Organization/employees:** department existence + department-name resolution for `JobOpeningDTO`/
   analytics `byDepartment` (scalar `departmentId` only here); on hire — seat assertion (billing), employee
   creation, next employee code, `HIRED` employee event (employees/billing modules).
4. **Notifications:** `notifyPermissionHolders(recruitment:write, exclude actor, kind=RECRUITMENT)` on interview scheduling.
5. **Audit:** `writeTenantAudit` calls (`recruitment.job_created/job_updated`, `candidate_added/stage_changed/hired`,
   `interview_scheduled/interview_outcome`) — audit module contract TBD.
6. **Tenant resolution (identity/platform):** slug → ACTIVE tenant for public careers; RLS tenant scoping in TS
   has no JPA equivalent yet — tenant predicates in repositories are the current enforcement.
7. **Web layer:** per-IP rate limits + silent-throttle apply response; global error envelope mapping
   (`ApiResponse.fail`) for validation errors from `@Valid`.

## Risks / uncertainties

- **ID generation:** Prisma cuid vs JPA UUID strings (above). `GenerationType.UUID` availability/semantics in
  Hibernate 6.6 (Boot 3.5) must be verified at compile/runtime; fallback is app-assigned cuid-compatible ids.
- **PATCH absent-vs-null:** TS distinguishes omitted (no change) from explicit `null` (clear field) for
  `departmentId/location/minSalary/maxSalary/description/notes/summary/feedback/rating`. Java records bound
  from JSON cannot distinguish them; impls must pick "null = no change" (documented on the request records),
  which loses the clear-field operation unless the frontend compensates.
- **Optional-field omission:** TS omits `candidateCounts/totalCandidates` (single-job DTOs) and `employeeId`
  (non-hire patches); Java records serialize them as `null` (Jackson annotations like `@JsonInclude` are
  outside the allowed import set). Frontend reads are truthiness/optional based, so this should be benign.
- **Search semantics:** TS Prisma `contains` compiles to a case-sensitive `LIKE` on Postgres; the JPQL
  `like concat(...)` preserves substring-but-case-sensitive behaviour, subject to collation differences.
- **Time handling:** DTO timestamps are ISO strings; `InterviewCreateRequest.scheduledAt` future/valid checks
  and the analytics week/quarter windows are server-local-time computations in TS
  (`new Date(y,m,d)…getDay()`) — the impl must reproduce them in the JVM default/system zone consciously,
  not silently switch to UTC.
- **Validation parity:** bean-validation `@Pattern/@Size/@Min/@Max` cover most zod rules; trims
  (`z.string().trim()`), email format details, the salary cross-field refine and the future-datetime refine
  still need service-layer checks. Query values (`status`, `stage`, `upcoming`) are not enum-validated at the
  controller (TS zod would 400); impl/global handler must decide.
- **Header placeholder:** until the auth module lands, tenant/actor headers are spoofable placeholders —
   never expose these controllers publicly as-is.
- **UI paging (UX-01):** the boards accumulate 50-row pages via TanStack infinite queries with an explicit
  "Load more" control per tab; totals come from the server (`PagedResponse.total`) and the past-interviews
  export labels the loaded count. Employee pickers request the backend cap (500) and keep server-side
  search; beyond 500 the search is the only way to reach a person (the options response carries no total).
  True >100-recruitment-record / >200-employee tenant runs are covered by the paging maths unit tests and
  the paged API contract, not by a seeded large-tenant E2E.
