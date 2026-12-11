# Wave H — Test coverage for the Wave G services + first DB-backed integration suite

**Date:** 2026-12-09
**Scope:** verification only. No new product behaviour was added; the only production-source
change is constructor visibility on two payroll entities (`protected` → `public`, consistent
with the other payroll entities so services/tests can instantiate them).

## Why

Wave G landed 16 service implementations that were verified by compile + ArchUnit + live API
smoke. That is evidence for wiring, not for rules. Wave H closes the cheapest, highest-risk
part of that gap: the approval chain engine and the payroll run state machine get unit tests,
and a full-context integration test proves the new code against a real Flyway-migrated
PostgreSQL (tenant scoping included), not just mocks.

## Added

| File | What it covers |
|---|---|
| `backend/src/test/java/com/workzenhr/modules/approvals/application/ApprovalChainServiceImplTest.java` | 15 tests: level normalisation (empty, >5 levels, manager-depth clamp to 1..5, ROLE/USER requirements, inverted day/amount ranges), criteria matching (leave type/department/days/amount, null context), requester exclusion + self-approval guard, `currentStep`, `actorCanAct` order, chain start (unresolvable approver → `SKIPPED`, criteria mismatch → not started, no workflow → not started), decision guards 404/403/409, advance → CONTINUE, last step → APPROVED, reject → remaining PENDING → SKIPPED, unknown criteria ids. |
| `backend/src/test/java/com/workzenhr/modules/payroll/application/PayrollRunServiceImplTest.java` | 14 tests: 501 gate on create/recalculate (and no persistence), submit DRAFT→PENDING_APPROVAL with trimming, wrong-state 409s, cancel blocked once PAID but allowed from APPROVED, mark-paid only from APPROVED, 404 for unknown run, bank payment paid/failed/skipped split with reference trimming, bank payment refused on a draft, bank advice skips already-paid and non-positive payslips. |
| `backend/src/test/java/com/workzenhr/integration/TenantScopedFlowsIntegrationTest.java` | 8 opt-in full-context tests (see below). |

Production-source touch: `payroll/domain/PayrollRun.java` and `Payroll/Payslip.java` no-arg
constructors `protected` → `public` (mapping unchanged).

## Integration suite

`@SpringBootTest(MOCK)` with `@DynamicPropertySource` datasource from
`WORKZENHR_VERIFY_DB_URL` / `..._USERNAME` / `..._PASSWORD` and
`@EnabledIfEnvironmentVariable`, so the default suite stays database-free. Flyway migrates the
disposable database, Hibernate `validate` runs at context startup, and each test cleans only
the tables it owns.

1. Loan create → approve → **10** instalments persisted, EMI ≈ 10370.32 (₹1,00,000 @ 8% / 10m); tenant B read/approve → 404; row owner is tenant A.
2. TDS return for FY 2026-27 Q1: tenant A `totalDeposited 12000.00`, `totalTds 0`, `difference -12000.00`; tenant B sees zero.
3. Duplicate challan serial inside a tenant → 409; the same serial in tenant B is accepted.
4. Salary-component key uniqueness is per tenant (`BASIC` in A, duplicate `basic` in A → 409, `BASIC` in B → new id).
5. Payroll run seeded as DRAFT: submit → PENDING_APPROVAL persisted with `processed_by`, approve → APPROVED, mark paid → PAID with `paid_at`; tenant B submit → 404; cancel after PAID → 409.
6. Compute gate holds against a real DB: create → 501 and `payroll_runs` stays empty.
7. Approval chain start persists one SKIPPED step for tenant A only; tenant B (no workflow) is not started.
8. `parseLevels` JSON handling and `normalizeLevels` validation.

## Evidence

```
cd backend && ./mvnw -o test
[INFO] Tests run: 798, Failures: 0, Errors: 0, Skipped: 9
[INFO] BUILD SUCCESS

WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr \
WORKZENHR_VERIFY_DB_USERNAME=postgres WORKZENHR_VERIFY_DB_PASSWORD=verify \
./mvnw -o test -Dtest=TenantScopedFlowsIntegrationTest
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Database used: `postgres:16-alpine` on port 5547, migrated by Flyway V1 (67 tables) and
validated by Hibernate; container removed after the run. The 9 skips are the 1 schema-baseline
test and the 8 integration tests, all opt-in.

## Still not covered (honest)

- 14 of the 16 Wave G services still have no unit tests (reports read models, workflow CRUD,
  payslip/TDS/tax-certificate/rule/structure services). Their behaviour is only proven by
  compile + earlier live smoke.
- No HTTP-layer tests: the integration suite calls application services directly, so request
  mapping, validation annotations, permission gates and response envelopes remain smoke-only.
- No cross-tenant test at the HTTP/auth boundary (session for tenant A replayed on tenant B).
- RLS/roles/grants are still forward-migration work; tenant isolation today is
  application-level (proven above) only.
