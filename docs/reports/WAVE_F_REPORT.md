# WAVE F REPORT — first backend boot (2026-12-09)

Closes the Wave E caveat "end-to-end Spring Boot startup not verified". The app was
booted against a real PostgreSQL 16 + Redis 7 for the first time. Two genuine defects
were found; one is fixed outright, the other is the missing service layer of three
modules and is now tracked explicitly instead of being hidden behind "BUILD SUCCESS".

## Environment

```bash
docker run -d --rm --name workzenhr-boot-db \
  -e POSTGRES_PASSWORD=boot -e POSTGRES_DB=workzenhr -e POSTGRES_USER=workzenhr \
  -p 5546:5432 postgres:16-alpine
docker run -d --rm --name workzenhr-boot-redis -p 6380:6379 redis:7-alpine

cd backend
./mvnw -o -DskipTests package
DB_URL=jdbc:postgresql://localhost:5546/workzenhr DB_USERNAME=workzenhr DB_PASSWORD=boot \
REDIS_HOST=localhost REDIS_PORT=6380 PORT=8099 \
java -jar target/backend-0.1.0-SNAPSHOT.jar
```

Ports 5432/6379 were left to the pre-existing unrelated containers; 5546/6380 are
throwaway.

## Result 1 — default (eager) startup FAILS, and why

The run reaches the database cleanly:

- Flyway: `Successfully applied 1 migration ... now at version v1` (V1 appears in the
  schema history).
- Hibernate `ddl-auto: validate`: passes (no validation errors logged), i.e. the
  baseline really matches the 67 entity mappings.
- `information_schema.tables` after the run: 68 relations (67 tables +
  `flyway_schema_history`).

Then context creation stops:

```
UnsatisfiedDependencyException: Error creating bean with name 'approvalsController':
No qualifying bean of type 'com.workzenhr.modules.approvals.application.ApprovalWorkflowService'
```

Inventory of service interfaces that are injected by a controller but have no
`implements` anywhere in the tree (found by scanning every `*/application/*` interface
against `implements <Name>`):

| Module | Contract-only services injected by controllers |
|---|---|
| approvals | `ApprovalWorkflowService`, `ApprovalChainService` |
| payroll | `LoanService`, `PayrollRuleService`, `PayrollRunService`, `PayslipService`, `SalaryComponentService`, `SalaryStructureService`, `SalaryTemplateService`, `TaxCertificateService`, `TaxProfileService`, `TdsChallanService`, `TdsReturnService` |
| reports | `ReportQueryService`, `OverviewService`, `GlobalSearchService` |
| assets | `AssetService` — **fixed in this wave** |

Two further interfaces have no implementation but also no controller, so they do not
block startup: `marketing` (`PublicDemoRequestService`, `PublicPlansService`) and
`tenantworkspace` (`WorkspaceNavigationService`).

Note for the tracker: the Wave E log claims a "payroll run impl". `PayrollRunService`
(and the other ten payroll services) have no implementation in the tree — the payroll
**calculators** (P0/P1) exist, the service layer over them does not.

## Result 2 — second defect: ambiguous request mapping

Before any missing bean surfaced, `RequestMappingHandlerMapping` aborted with:

```
IllegalStateException: Ambiguous mapping. Cannot map 'razorpayOrderController' method
...RazorpayOrderController#createRazorpaySignupOrder(RazorpayOrderRequest)
to {POST [/api/v1/auth/razorpay-order]}: There is already 'authController' bean method
...AuthController#razorpayOrder(RazorpayOrderRequest) mapped.
```

Two owners for one route. Fixed by deleting the auth copy: `AuthServiceImpl`'s
`createRazorpayOrder` only throws "not available", while billing's
`RazorpayOrderController` is backed by `RazorpayOrderServiceImpl`. `docs/modules/auth.md`
now records billing as the single owner.

## Result 3 — lazy-init boot proves the HTTP surface

`--spring.main.lazy-initialization=true` defers the missing beans, so the app starts:

```
Started WorkzenhrApplication in 9.483 seconds
```

| Probe | Result |
|---|---|
| `GET /api/v1/auth/me` | 200 `{"userType":"none","tenant":null,"platform":null}` |
| `GET /swagger-ui/index.html` | 200 |
| `GET /v3/api-docs` | 500 — springdoc instantiates all controllers, hits the missing approvals bean |
| `GET /api/v1/tenant/assets` | 200, envelope `{rows,total,page,pageSize}` |
| `POST /api/v1/tenant/assets` | 201, `status=AVAILABLE`, `assignmentCount=0` |
| `POST /api/v1/tenant/assets` (same serial, different case) | 409 `CONFLICT` |
| `POST /api/v1/tenant/assets/{id}/allocate` | 201, `status=ASSIGNED`, `assignedToEmployeeId=emp-1`, `assignmentCount=1`, `assignedAt` set |
| `POST /api/v1/tenant/assets/{id}/return` `{condition:GOOD}` | 200, back to `AVAILABLE`, `assignmentCount=1` |
| `GET /api/v1/tenant/payroll/runs` | 500 `INTERNAL_ERROR` (missing bean — the expected gap) |

All asset calls ran against the migrated PostgreSQL, so the baseline + entity mapping +
new service are exercised together, not mocked.

## Changes

| File | Change |
|---|---|
| `modules/auth/api/AuthController.java` | removed the duplicate `POST /razorpay-order` mapping |
| `modules/assets/infrastructure/AssetRepository.java` | tenant + soft-delete lookup, serial-exists check, status-guarded `transitionStatus`, `softDelete` |
| `modules/assets/infrastructure/AssetAssignmentRepository.java` | open-assignment lookup, history count, batch history read, `returnedAt IS NULL`-guarded `close` |
| `modules/assets/application/AssetServiceImpl.java` | new — all six operations, deferred cross-module work documented in the class javadoc |
| `modules/assets/application/AssetServiceImplTest.java` | new — 17 tests (defaults, duplicate serial, strict dates, negative value, missing tenant, list paging/mapping, retire guards, delete guard, allocate guard/success, return GOOD/DAMAGED/no-open-assignment, not found) |
| `docs/modules/assets.md`, `docs/modules/auth.md`, `docs/TASKS.md`, `README.md`, `docs/engineering/DEPLOYMENT.md` | status and run instructions made truthful |

## Checks

- `./mvnw -o test -Dtest='AssetServiceImplTest,ModularArchitectureTest,AuthControllerTest,AuthSessionFilterTest'`
  → 29 tests, 0 failures (ArchUnit boundary rules still hold: the new service stays
  inside `modules.assets`).
- Full suite: `./mvnw -o test` → **761 tests, 0 failures, 0 errors, 1 skipped**, BUILD SUCCESS
  (the skip is the opt-in `SchemaMigrationVerificationTest` without `WORKZENHR_VERIFY_DB_URL`).
- Live: the probe table above.

## Remaining, in dependency order

1. **approvals** services — `resolveApprover`/`roleHolderIds`/inbox need employee and
   role data from `employees`, which ArchUnit forbids importing; needs an explicit port
   (or an approvals-owned read model) first.
2. **payroll** services (11) on top of the existing calculators; the statutory
   professional-review gate from prompt §3.8H still applies before any production use.
3. **reports** read models (`ReportQueryService`, `OverviewService`,
   `GlobalSearchService`) — same cross-module rule; a JDBC read model owned by
   `reports` is the cheapest clean route.
4. Once those land, the default (eager) startup and `/v3/api-docs` become green without
   any flag. `spring.main.lazy-initialization` is a **dev smoke mode only** — it turns
   wiring errors into runtime 500s, which is exactly what this wave used it for.
