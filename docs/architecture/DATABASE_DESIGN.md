# DATABASE_DESIGN — WorkZenHR Data Architecture

Status: **snapshot of actual state on 2026-12-09** (Wave B entity baseline from
`docs/reports/INTEGRATION_REPORT.md`, re-verified against the `domain` packages at
snapshot; Wave C tenant/common foundations landed in parallel — see
`docs/architecture/MULTI_TENANCY.md`). Sources: `backend/pom.xml`,
`backend/src/main/resources/application.yml`, all 67 JPA entities under
`backend/src/main/java/com/workzenhr/*/domain/`, `deploy/docker-compose.yml`,
master prompt §12 (data), §5.2 (tenancy/RLS), §16 (backup).

**Reading rule:** **CURRENT** = present in entity mappings/config today.
**TARGET** = required by the master prompt / intended design, **not yet
implemented** (no DDL, migration, policy or impl exists for it). This document
describes the *entity-level* design; the physical schema is now materialized by
`db/migration/V1__baseline.sql` (§9) and validated against the mappings, so the
table/column statements below can be read as real DDL — while every RLS, grant
and composite-FK rule stays TARGET until §9’s remaining list lands.

Verified counts (Wave E): **67 entities, 67 repositories (one per entity),
1 Flyway migration (`V1__baseline.sql`, 67 tables, 52 indexes), Flyway +
springdoc on the classpath.**

---

## 1. Tenancy strategy (CURRENT entity level; TARGET hardening)

**Model (prompt §5.2, adopted):** one shared PostgreSQL database, shared
schema, shared tables; every tenant-owned row carries a non-null `tenant_id`;
tenant-scoped uniques/indexes lead with `tenant_id`.

Observed reality:

- **61 of 67 entities have a `tenant_id` column.** The 6 without one are
  correctly platform-scoped (a `tenant_id` on them would be meaningless):
  `platformadmin/Tenant` (the tenant row itself), `auth/PlatformUser`,
  `billing/Plan`, `platformadmin/DemoRequest`, `platformadmin/PlatformAuditLog`,
  `platformadmin/PlatformSetting`.
- **Inconsistency to normalize:** most tenant entities declare
  `@Column(name="tenant_id", nullable=false)`, but all 13 `payroll` entities,
  both `approvals` entities, and `auth/Session` declare it without
  `nullable=false` (JPA-optional). `Session.tenantId` is nullable **by design**
  (platform sessions have none; `user_type` = PLATFORM|TENANT discriminates).
  For payroll/approvals this should be aligned to `nullable=false` in the
  schema baseline (§9) so the DB enforces what the prompt requires.
- **Composite uniques** (tenant-first, §4) are the main integrity mechanism
  today. **Composite foreign keys** `(tenant_id, …)` from prompt §5.2 are
  **TARGET — not present**: cross-module references are plain `String` columns
  with no FK constraint (see §2 caption), so cross-tenant references are
  currently prevented only by service-layer queries (impls still landing).
- Platform tables (`tenant`, `platform_user`, `plans`, …) must be **excluded**
  from tenant RLS policies (§5) and reachable only via platform-scoped code paths.

## 2. ERD overview (core entities)

Relationships below are **logical** (FK-by-id `String` columns unless noted).
Only `leave` has real JPA associations (`LeaveType` 1—N `LeaveRequest` /
`LeaveBalance`, `LeaveRequest` 1—N `LeaveRequestSegment`); everywhere else the
"FK" is a plain column by design (ADR-005 in `docs/architecture/ARCHITECTURE.md`) — whether
the generated DDL will carry actual FK constraints is part of the §9 baseline
decision. Module prefix in brackets = owning module.

```mermaid
erDiagram
    TENANT ||--o{ TENANT_USER : "tenant_id"
    TENANT ||--o{ EMPLOYEE : "tenant_id"
    TENANT ||--o{ SUBSCRIPTION : "tenant_id (unique)"
    TENANT ||--o{ PAYROLL_RUN : "tenant_id"
    TENANT ||--o{ LEAVE_REQUEST : "tenant_id"
    TENANT ||--o{ ATTENDANCE_RECORD : "tenant_id"
    TENANT ||--o{ TENANT_ROLE : "tenant_id"
    TENANT ||--o{ SESSION : "tenant_id (tenant sessions only)"
    TENANT_USER }o--|| EMPLOYEE : "employee_id (unique, plain col, auth→employees)"
    TENANT_USER }o--o{ TENANT_ROLE : "custom_role_id (plain col)"
    PLATFORM_USER ||--o{ SESSION : "user_id when user_type=PLATFORM"
    TENANT_USER ||--o{ SESSION : "user_id when user_type=TENANT"
    PLAN ||--o{ SUBSCRIPTION : "plan_id (plain col)"
    SUBSCRIPTION ||--o{ PAYMENT : "subscription_id (nullable, plain col)"
    SUBSCRIPTION ||--o{ SUBSCRIPTION_SNAPSHOT : "tenant_id (immutable terms)"
    EMPLOYEE }o--|| DEPARTMENT : "department_id (plain col)"
    EMPLOYEE }o--|| DESIGNATION : "designation_id (plain col)"
    EMPLOYEE }o--|| OFFICE_LOCATION : "location_id (plain col)"
    EMPLOYEE }o--|| EMPLOYEE : "manager_id (self, plain col)"
    EMPLOYEE }o--o| SHIFT : "shift_id (plain col, employees→attendance)"
    EMPLOYEE ||--o{ EMPLOYEE_EVENT : "tenant_id + employee_id (history)"
    PAYROLL_RUN ||--o{ PAYSLIP : "payroll_run_id, UQ(tenant,run,employee)"
    EMPLOYEE ||--o{ PAYSLIP : "employee_id (plain col)"
    EMPLOYEE ||--o{ SALARY_STRUCTURE : "UQ(tenant,employee,effective_from)"
    SALARY_TEMPLATE ||--o{ TEMPLATE_COMPONENT : "template_id"
    SALARY_COMPONENT ||--o{ TEMPLATE_COMPONENT : "component_id"
    EMPLOYEE ||--o{ EMPLOYEE_LOAN : "employee_id (plain col)"
    EMPLOYEE_LOAN ||--o{ LOAN_INSTALLMENT : "loan_id, UQ(loan,year,month)"
    EMPLOYEE ||--o{ EMPLOYEE_TAX_PROFILE : "UQ(tenant,employee,fin_year)"
    LEAVE_TYPE ||--o{ LEAVE_REQUEST : "leave_type_id (JPA)"
    LEAVE_REQUEST ||--o{ LEAVE_REQUEST_SEGMENT : "JPA cascade, UQ(request,year)"
    EMPLOYEE ||--o{ LEAVE_BALANCE : "UQ(tenant,employee,type,year)"
    LEAVE_TYPE ||--o{ LEAVE_BALANCE : "leave_type_id (JPA)"
    EMPLOYEE ||--o{ LEAVE_LEDGER_ENTRY : "employee_id (plain col, append-only)"
    LEAVE_TYPE ||--o{ LEAVE_LEDGER_ENTRY : "leave_type_id (plain col)"
    EMPLOYEE ||--o{ ATTENDANCE_RECORD : "UQ(tenant,employee,date)"
    SHIFT ||--o{ ATTENDANCE_RECORD : "via assignment (plain cols)"
    EMPLOYEE ||--o{ ATTENDANCE_CORRECTION : "tenant_id + employee_id"
```

Prompt §12 minimum entities not yet present as Java entities (TARGET gaps to
schedule, not silently assume): `TenantDomain`/domain registry, `Organization`/
legal-entity hierarchy beyond `OfficeLocation`, `Person`/`EmploymentEpisode`
split (today `Employee` is monolithic with `EmployeeEvent` history),
`PayrollRunEmployee`/`PayrollLineItem`/`PayrollApproval`/`PayrollJournalEntry`
(payroll detail is flattened onto `Payslip` columns today), `Workflow*`
(current shape: `approvals/ApprovalWorkflow`+`ApprovalStep`), LMS entities,
timesheet entities, outbox/inbox tables. Several prompt-minimum items exist
under legacy names (`HrTask`/`HrTaskTemplate` for onboarding tasks,
`ExitRecord` for offboarding).

## 3. Entity inventory per module (actual, 68)

Source of truth at snapshot (`domain` packages + `@Table` names). Tenant-owned
unless marked *(platform)*.

| Module | Entities (Java class → table) | Count |
|---|---|---|
| `approvals` | `ApprovalWorkflow`→`approval_workflow`, `ApprovalStep`→`approval_step` | 2 |
| `assets` | `Asset`→`asset`, `AssetAssignment`→`asset_assignment` | 2 |
| `attendance` | `AttendanceRecord`→`attendance_record`, `AttendanceCorrection`→`attendance_correction`, `Holiday`→`holiday`, `Shift`→`shift` | 4 |
| `auth` | `TenantUser`→`tenant_user`, `TenantRole`→`tenant_role`, `Session`→`session`, `PlatformUser`→`platform_user` *(platform)* | 4 |
| `billing` | `Plan`→`plans` *(platform)*, `Subscription`→`subscriptions`, `SubscriptionSnapshot`→`subscription_snapshots`, `Payment`→`payments` | 4 |
| `communications` | `Announcement`→`announcements`, `AnnouncementAck`→`announcement_acks`, `Poll`→`polls`, `PollOption`→`poll_options`, `PollVote`→`poll_votes`, `HelpdeskTicket`→`tickets` | 6 |
| `documents` | `Document`→`document_file`, `DocumentAccessLog`→`document_access_log`, `LetterTemplate`→`letter_template`, `LetterRequest`→`letter_request`, `DocumentVersion`→`document_version`, `DocumentSignatureRequest`→`document_signature_request`, `DocumentSignatureSigner`→`document_signature_signer` | 7 |
| `employees` | `Employee`→`employee`, `Department`→`department`, `Designation`→`designation`, `Team`→`team`, `OfficeLocation`→`office_location`, `EmployeeEvent`→`employee_event` | 6 |
| `expenses` | `ExpenseClaim`→`expense_claim`, `ExpensePolicy`→`expense_policy` | 2 |
| `leave` | `LeaveType`→`leave_type`, `LeaveRequest`→`leave_request`, `LeaveRequestSegment`→`leave_request_segment`, `LeaveBalance`→`leave_balance`, `LeaveLedgerEntry`→`leave_ledger_entry` | 5 |
| `lifecycle` | `HrTask`→`hr_task`, `HrTaskTemplate`→`hr_task_template`, `ExitRecord`→`exit_record` | 3 |
| `notifications` | `Notification`→`notifications`, `NotificationPreference`→`notification_preferences` | 2 |
| `payroll` | `PayrollRun`→`payroll_runs`, `Payslip`→`payroll_payslips`, `SalaryComponent`→`payroll_salary_components`, `SalaryStructure`→`payroll_salary_structures`, `SalaryTemplate`→`payroll_salary_templates`, `TemplateComponent`→`payroll_template_components`, `PayrollRule`→`payroll_rules`, `EmployeeTaxProfile`→`payroll_tax_profiles`, `InvestmentProof`→`payroll_investment_proofs`, `EmployeeLoan`→`payroll_loans`, `LoanInstallment`→`payroll_loan_installments`, `TaxCertificate`→`payroll_tax_certificates`, `TdsChallan`→`payroll_tds_challans` | 13 |
| `performance` | `Goal`→`goal`, `PerformanceReview`→`performance_review` | 2 |
| `platformadmin` | `Tenant`→`tenant`, `DemoRequest`→`demo_request` *(platform)*, `PlatformAuditLog`→`platform_audit_log` *(platform)*, `PlatformSetting`→`platform_setting` *(platform)* | 4 |
| `recruitment` | `Candidate`→`candidate`, `Interview`→`interview`, `JobOpening`→`job_opening` | 3 |
| `settings` | `TenantAuditLog`→`tenant_audit_log`, `TenantStatutoryProfile`→`tenant_statutory_profile` | 2 |
| `marketing`, `reports`, `tenantworkspace` | none (by design — aggregation/public facades; see ARCHITECTURE §5) | 0 |

Platform-scoped tables needing RLS exemption + platform-only app paths (§5):
`tenant`, `platform_user`, `plans`, `demo_request`, `platform_audit_log`,
`platform_setting`. Note `subscriptions`/`payments`/`subscription_snapshots`
carry `tenant_id` but are platform-operated (billing) — policy decision needed
per table in the baseline (§5): tenant-readable own subscription vs
platform-only writes.

## 4. Constraints and integrity (observed)

**Composite uniques (tenant-leading)** — carried over from the Prisma
`@@unique`s, e.g.: `employee(tenant_id, employee_code)` (`uk_employee_tenant_code`),
`tenant_user(tenant_id, email)`, `attendance_record(tenant_id, employee_id, date)`,
`leave_balance(tenant_id, employee_id, leave_type_id, year)`,
`leave_type(tenant_id, name)`, `department(tenant_id, name)`,
`designation(tenant_id, title)`, `team(tenant_id, name)`,
`office_location(tenant_id, name)`, `payroll_runs(tenant_id, period_month, period_year)`,
`payroll_payslips(tenant_id, payroll_run_id, employee_id)`,
`payroll_tax_profiles(tenant_id, employee_id, financial_year)`,
`payroll_salary_structures(tenant_id, employee_id, effective_from)`,
`(tenant_id, version)` on `payroll_rules`, `helpdesk tickets(tenant_id, code)`,
`letter_request(tenant_id, serial_number)`, `exit_record(tenant_id, employee_id, last_working_date)`,
`candidate(tenant_id, job_opening_id, email)`.

**Single-column uniques:** `tenant.slug`, `platform_user.email`,
`subscriptions.tenant_id` (one subscription per tenant), `payments.invoice_number`,
`tenant_user.employee_id`, `tenant_statutory_profile.tenant_id`.

**Uniques without `tenant_id`** (review in baseline; parent ids are globally
unique so risk is low, but prompt §5.2 prefers tenant-inclusive):
`announcement_acks(announcement_id, user_id)`, `poll_votes(poll_id, user_id)`,
`leave_request_segment(leave_request_id, year)`,
`payroll_loan_installments(loan_id, period_year, period_month)`,
`payroll_template_components(tenant_id, template_id, component_id)` (this one
does include tenant — listed for completeness of the payroll set).

**Other integrity facts:**

- No `@Version` optimistic-locking column on **any** entity (prompt §12 TARGET).
- Soft delete via `deleted_at` where the legacy schema had it (e.g. `Tenant`,
  `TenantUser`, `PlatformUser`, `Employee`); services must filter soft-deleted
  rows (contract-stated in service interfaces).
- Enum-like state stored as `String` codes mirroring Prisma (statuses, roles,
  `Tenant.status` ACTIVE|SUSPENDED|DELETED, `TenantUser.status`
  INVITED|ACTIVE|DISABLED, `Session.user_type` PLATFORM|TENANT) — a few true
  Java enums exist in `attendance`. DB `CHECK` constraints for codes are TARGET
  (baseline decision).
- Postgres-specific mappings already present: `Tenant.weeklyOffDays`
  `integer[]`; JSON held as TEXT (`TenantRole.permissions` JSON string[],
  `SubscriptionSnapshot.tiersJson`/`modules`). Baseline must keep
  Postgres dialect assumptions explicit.
- `Tenant` row itself carries `slug` (unique), `status`, `timezone`
  (default `Asia/Kolkata`), `custom_domain` + `domain_verified` (single-domain
  fields — insufficient as the domain registry, see MULTI_TENANCY §4),
  `suspended_at`/`deleted_at`, brand/leave-year settings.

## 5. Row-Level Security — TARGET design (NOT implemented)

CURRENT: no RLS anywhere — no policy DDL, no `SET LOCAL`/`set_config` calls,
no entity listeners (search at snapshot: only a javadoc TODO in
`tenant/TenantContextHolder`). Isolation at the DB layer today is exactly
"tenant_id columns + tenant-scoped repository queries in (future) service impls".

TARGET (prompt §5.2), to be created with the schema baseline (§9):

```sql
-- per tenant-owned table (sketch — final form in the baseline migration)
ALTER TABLE employee ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON employee
  USING      (tenant_id = current_setting('app.tenant_id', true))
  WITH CHECK (tenant_id = current_setting('app.tenant_id', true));
```

Design rules:

1. **Transaction-local only:** the app sets the context with
   `SELECT set_config('app.tenant_id', $1, true)` (i.e. `SET LOCAL`) at
   transaction start, sourced from the server-resolved `TenantContext`
   (`TenantContextHolder.get()`); never session-level, so pooled Hikari
   connections cannot leak tenant scope between requests. Tenant-scoped work
   with no bound context **fails closed** (policy sees empty setting → no rows).
2. **Roles:** application role is non-owner, non-superuser, `NOBYPASSRLS`;
   migration/admin role is separate and used only by migration tooling;
   table owners must not be bypassed (`FORCE ROW LEVEL SECURITY`).
3. **Exemptions:** the 6 platform tables (§3) get no tenant policy (access via
   platform code paths only); `subscriptions`/`payments` need an explicit
   per-table decision (platform-operated, tenant-readable-own — likely a
   `tenant_id` policy plus platform-role write path, documented in baseline).
4. **Every path sets context:** raw SQL/`@Query`, exports, search, analytics,
   and **workers** (context carried in job payload, re-validated, set per job
   transaction — see ARCHITECTURE §7).
5. **Verification:** RLS-bypass and raw-SQL scenarios are mandatory rows in the
   cross-tenant test matrix (`docs/architecture/MULTI_TENANCY.md` §5) — status TODO until
   the baseline + a running DB exist.

## 6. Ledger / immutable tables

CURRENT (entity-level intent; enforcement varies — impls landing):

| Table | Why immutable/append-only | Enforcement today |
|---|---|---|
| `leave_ledger_entry` | one row per balance mutation (REQUESTED/APPROVED/REJECTED/CANCELLED/ADJUSTED/CARRY_FORWARD), signed `days`, `balance_after`; balance fully reconstructable. No `updated_at` column | design only (service impl writes it); DB-level append-only grant is TARGET |
| `tenant_audit_log`, `platform_audit_log` | audit trail for every tenant mutation / privileged platform op; `tenant_audit_log` has no `updated_at`, app-assigned id | design only |
| `subscription_snapshots` | immutable freeze of subscription terms at PROVISION/REPRICE/etc.; historical invoices must never be recomputed from today's plan | entity exists; billing impls pending |
| `payroll_payslips`, `payroll_runs` | finalized payroll snapshots incl. `rule_version`, totals, payment status/reference | TARGET behaviour (prompt §3.8F): no silent edit after finalize — corrections via reversal/arrears/reopened-approved run. No impl exists yet to enforce states |
| `payroll_loan_installments`, `payments` | repayment/payment ledger rows reconciled per payroll/billing period | design only |
| `employee_event` | effective-dated employment-change history (status/reporting/salary changes written by employee service contracts) | design only |
| `document_access_log` | who accessed which document, when | design only |

Prompt §12 TARGET rules for the baseline: ledger/audit tables get
`REVOKE UPDATE, DELETE` for the app role (insert + select only, corrections as
new compensating rows); avoid cascading deletes on payroll/audit/statutory
records (archive + retention workflows instead — note `LeaveRequest` segments
currently use JPA `CascadeType.ALL` + `orphanRemoval` intra-module; review
against this rule in the baseline).

## 7. Money and time rules

**Money — CURRENT:** `BigDecimal` everywhere money appears (never
`float`/`double`; the only `Double` fields are non-money metric values in
`performance/Goal`/`PerformanceReview`). Convention observed:
`precision=14, scale=2` in **rupees** (e.g. `Payment.amount` =
Prisma `Decimal(14,2)`, `Employee.salaryMonthly`, all `Payslip` components and
`PayrollRun` totals). `Payment` has a `currency` column; payroll entities
currently do **not**.

**Money — TARGET (prompt §12/§3.8):** decide once, before payroll impls:
either integer minor units or exact decimal **with explicit currency on every
money table**, plus documented rounding scale/mode per calculation
(component-level rounding rules belong to the payroll rule packs). Never
floating-point. Do not let rupee-decimal-by-inheritance silently become the
multi-currency answer.

**Time — CURRENT (mixed, ported verbatim from TS):**
`Instant` on most audit timestamps (Tenant, Employee, Leave*, billing, settings
audit); `LocalDateTime` in `auth` (TenantUser/Session) and `payroll`
(runs/payslips/computed/paid stamps) and attendance check-in/out;
date-only values as `String` "YYYY-MM-DD" in `Employee` (dateOfBirth,
joiningDate, exitDate) and `LeaveRequest` (start/end — kept String to preserve
TS range-comparison semantics, noted in the entity), vs `LocalDate` in
`AttendanceRecord.date` / `Payslip.paymentDate`. Tenant timezone exists as
IANA string on `Tenant.timezone` (default `Asia/Kolkata`) and as
`ZoneId` on `TenantContext`.

**Time — TARGET (prompt §12):** persist instants as `timestamptz` (UTC),
date-only fields as `DATE`, and always evaluate attendance/payroll period
boundaries in the relevant tenant/location timezone (never server-default).
The String-date and LocalDateTime mixes above are migration-baseline decisions
(§9), not acceptable end states for payroll correctness.

## 8. Indexing conventions (observed)

- Tenant-leading composite indexes named `idx_<table>_tenant_…` where present,
  e.g. `leave_request` (5 indexes: tenant+status, tenant+employee, tenant+start,
  tenant+status+created, tenant+employee+status+range),
  `leave_ledger_entry(tenant_id, employee_id, leave_type_id, year, created_at)`,
  `session_tenant_expires_idx(tenant_id, expires_at)`, `goal(tenant_id, employee_id)`,
  `tenant_audit_log(tenant_id, created_at)`.
- Unique constraints named `uk_…`/`uq_…` (see §4).
- Coverage is uneven: many `employees`/`payroll` entities rely on their unique
  constraints only, with no secondary tenant-leading indexes yet.
- TARGET baseline rule: every tenant-owned table has at least one index whose
  leading column is `tenant_id`, matching its main query paths; add indexes
  from real query shapes during impl waves, not speculatively en masse.

## 9. Migration strategy — baseline landed (Wave E)

CURRENT (verified 2026-12-09, Wave E):

- **Tool:** Flyway (`flyway-core` + `flyway-database-postgresql` in `pom.xml`);
  Spring Boot runs it at startup from `classpath:db/migration` before the
  `EntityManagerFactory` is built.
- **Baseline:** `backend/src/main/resources/db/migration/V1__baseline.sql` —
  67 `create table` statements, 52 indexes, 3 FKs (all inside `leave`),
  generated offline from the entity mappings by
  `SchemaBaselineTest#exportsSchemaDdl`, then reviewed and frozen.
- **Drift guard:** `SchemaBaselineTest#baselineCoversEveryEntityTable` fails the
  build when an entity has no matching `create table` in the baseline.
- **Verification:** `SchemaMigrationVerificationTest` (opt-in via
  `WORKZENHR_VERIFY_DB_URL`) runs Flyway against an empty PostgreSQL 16 and then
  Hibernate schema validation with the real mappings — green on 2026-12-09, and
  deliberately skipped when no verification database is configured (CI stays
  DB-free).

`spring.jpa.hibernate.ddl-auto` stays `validate`: no auto-DDL in any
environment. Schema changes are manual and reviewed; from V2 onward they are
forward-only migrations (rollback = redeploy previous app + forward fix, no
destructive down-migrations on ledger/audit data).

The two blockers for this document are settled in
`docs/architecture/ARCHITECTURE.md` §6: **ADR-003** (physical names are the Java
snake_case `@Table` names; fresh database, no legacy Prisma data migration) and
**ADR-004** (opaque UUID string ids).

Still missing from the baseline — forward-migration work, tracked in
`docs/TASKS.md`:

1. RLS policies + application/platform role split (§5), which need the
   transaction-local `tenant_id` binding on every tenant-owned table.
2. Append-only grants on ledger/audit tables (§6).
3. Composite `(tenant_id, <parent>)` FKs (§1/§4) — the baseline has ordinary
   single-column FKs inside `leave` only; cross-module references stay plain id
   columns (ADR-005).
4. Money/time type normalization (§7): the baseline mirrors today's mappings
   (`numeric(14,2)` money, `timestamptz` for `Instant`, `timestamp(6)` for
   `LocalDateTime`, `varchar` for Prisma date-only strings).
5. Seed data — local/test only, clearly separated from production (prompt §0
   principle 6).
## 10. Backup / PITR — TARGET (nothing built)

CURRENT: only the local `postgres-data` Docker volume; no backup service,
script, WAL archiving, or restore drill anywhere in `deploy/`.

TARGET (prompt §16): encrypted scheduled backups + point-in-time recovery
(WAL archiving where the host supports it), retention rules per data class
(payroll/audit retained longest), restore drills on a schedule with timed
evidence, backup-failure alerting, and the mechanics documented in the
deployment runbook (separate doc-agent deliverable). Payroll tables (§6) are
the tier-0 restore priority.
