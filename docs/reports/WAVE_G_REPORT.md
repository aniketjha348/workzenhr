# WAVE G REPORT — startup blockers cleared (2026-12-09)

Wave F proved the app could not build its context: 16 service interfaces were
injected by controllers but had no implementation. This wave implements all 16,
so **default (eager) startup is green** and `/v3/api-docs` serves.

## What was implemented

| Module | Implementations | Approach |
|---|---|---|
| approvals | `ApprovalWorkflowServiceImpl`, `ApprovalChainServiceImpl` (+ `infrastructure/ApprovalsDirectoryReadModel`) | Own tables via JPA; borrowed user/employee/leave-type/department data via a module-local **SQL** read model (the ArchUnit boundary forbids importing `modules.auth/employees/leave`) |
| reports | `ReportQueryServiceImpl`, `OverviewServiceImpl`, `GlobalSearchServiceImpl` | Read-only `JdbcTemplate` projections, aggregation in memory (same shape as the TS builders, which also fold a tenant's rows) |
| payroll | `PayrollRunServiceImpl`, `PayslipServiceImpl`, `SalaryComponentServiceImpl`, `SalaryTemplateServiceImpl`, `SalaryStructureServiceImpl`, `PayrollRuleServiceImpl`, `LoanServiceImpl`, `TaxProfileServiceImpl`, `TdsChallanServiceImpl`, `TdsReturnServiceImpl`, `TaxCertificateServiceImpl` (+ `PayrollMapper`) | Own entities via JPA; loans use the ported `LoanCalculator` |

Behaviour carried over from the TS modules is documented in each implementation's
class javadoc: workflow level normalisation and approver resolution
(MANAGER → ROLE → USER, SKIPPED when nothing resolves), decision guards, inbox
from PENDING steps, report parity quirks (headcount by `exit_date`, attrition at
30.44 days/month, `HALF_DAY` outside the attendance buckets, leave `byMonth`
APPROVED-only, payroll APPROVED/PAID only), loan EMI/schedule generation, Form 16
state machine (`IMPORTED → AUTHENTICATED → PUBLISHED → WITHDRAWN`), and quarterly
TDS reconciliation (deducted vs deposited).

Two mechanical enablers: the payroll entities' `protected` no-arg constructors
became `public` so the service layer can instantiate them (no mapping change), and
`PayrollMapper` centralises entity→DTO mapping plus paging/tenant guards.

## One deliberate refusal

`PayrollRunService#createPayrollRun` and `#recalculatePayrollRun` throw an explicit
`BusinessException(INTERNAL_ERROR, 501)` naming the master-prompt §3.8H gate
("payroll computation gated on statutory rule verification"). The calculators and
their preset data are already marked "PORTED CONFIG DATA — requires qualified
CA/payroll verification"; emitting salaries before that review would be worse than
refusing. This mirrors the existing `AuthServiceImpl.createRazorpayOrder`
convention: the bean exists, the path reports its gate instead of inventing numbers.

## Evidence

Environment: throwaway `postgres:16-alpine` on 5546 + `redis:7-alpine` on 6380
(5432/6379 belong to unrelated containers and were untouched).

**Eager startup (no lazy-init flag):**

```
Started WorkzenhrApplication in 11.056 seconds (process running for 11.505)
```

**HTTP surface:**

| Probe | Result |
|---|---|
| `GET /v3/api-docs` | **200** (was 500 in Wave F) |
| `GET /swagger-ui/index.html` | 200 |
| `GET /api/v1/auth/me` | 200 `{"userType":"none",...}` |
| `GET /api/v1/tenant/payroll/runs` | 200 `{items:[],page:1,pageSize:20,total:0}` (was 500) |
| `GET /api/v1/tenant/approvals/workflows` | 200 rows + module options |
| `GET /api/v1/tenant/overview` (no tenant on `localhost`) | 400 `{"error":"Tenant context is required.","errorCode":"VALIDATION_FAILED"}` — the expected fail-closed answer, not a 500 |

**Payroll live smoke** (all 200 against the migrated DB):

- create + list salary component (`BASIC`)
- create rule (version 1, active, JSON config stored verbatim)
- create TDS challan, then `GET /tds-return?financialYear=2026-27&quarter=1` →
  `totalTds 0`, `totalDeposited 12000.00`, `difference -12000.00`
- create loan (₹1,00,000, 8%, 10 months) → EMI `10370.32`; approve → `APPROVED`,
  `installmentCount 10`

**Read-model SQL** for search (employees/designation/announcements/documents/jobs),
overview (leave joins, holidays, interviews) and the report builders was executed
against the V1 schema — no column/type errors.

## Checks

- `./mvnw -o test` → **761 tests, 0 failures, 0 errors, 1 skipped**, BUILD SUCCESS
  (skip = opt-in live-DB `SchemaMigrationVerificationTest`).
- ArchUnit module-boundary test still passes: no business module imports another;
  the approvals/reports borrowed data goes through SQL, payroll stays inside its
  module.

## Still deferred (documented, not faked)

1. **Payroll run computation** — awaiting the §3.8H statutory review (the only
   functional gap behind the refusal above).
2. **Approvals notifications/email/audit** and inbox summary enrichment beyond the
   documented fallback title/link (needs the owning modules' contracts).
3. **Reports permission gates** (`reports:read`, the payroll double gate,
   `audit:read`, document visibility tiers) and tenant-timezone "today" — they
   belong to the auth/settings layer that still has no port.
4. **Tenant/platform session separation on the reporting routes** — reports resolve
   the tenant from the server-side context only; on `localhost` there is no tenant,
   hence the 400 above.
