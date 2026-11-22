# Meridian HR — Database Design

Prisma schema: `prisma/schema.prisma` (~30 models). Runtime in the sandbox is
SQLite (`db/custom.db`); the schema is written to be PostgreSQL-portable.
Enum-like fields are plain strings validated with zod at the API layer because
SQLite has no native enums. IDs are Prisma `cuid()` strings. JSON-shaped fields
(branding, settings, rule configs, payslip lines, feature lists) are stored as
JSON strings and parsed at the boundary.

## 1. Modeling Choice

Shared database, shared schema with `tenantId` scoping (see MULTI_TENANCY.md for
the rationale versus schema-per-tenant). Two groups of tables:

- **Platform tables** — no tenantId; owned by the SaaS operator.
- **Tenant tables** — every row carries `tenantId`, enforced in every query.

## 2. Entity Catalog

### 2.1 Platform (SaaS owner)

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| PlatformUser | SaaS staff identity (SUPER_ADMIN, SUPPORT, FINANCE) | `email @unique`, scrypt `passwordHash`, status ACTIVE/SUSPENDED, lastLoginAt |
| AuthSession | Server-side session tokens | `token @unique`, `kind` PLATFORM|TENANT, exactly one of platformUserId / tenantUserId, expiresAt, ip, userAgent; index (kind, expiresAt) |
| Plan | Subscription plan catalog | `code @unique` (STARTER..ENTERPRISE), priceMonthly/priceAnnual (INR per employee), maxEmployees (0 = unlimited), trialDays, features JSON |
| Tenant | Workspace root | `slug @unique` (future subdomain), status TRIALING/ACTIVE/SUSPENDED/DELETED, ownerName/Email, country/currency/timezone, branding JSON, settings JSON, customDomain?, deletedAt (soft delete) |
| Subscription | Tenant's plan binding | `tenantId @unique` (1:1), status TRIALING/ACTIVE/PAST_DUE/CANCELLED, billingCycle, trialEndsAt, renewsAt, cancelledAt |
| Payment | Billing ledger | `invoiceNumber @unique` (INV-YYYY-####), amount, status PENDING/PAID/FAILED/REFUNDED, provider MANUAL/RAZORPAY, reference; index (tenantId, createdAt) |
| PlatformAuditLog | Privileged-action trail | actorEmail, actorRole, action, entityType/entityId, tenantSlug FK by slug, meta JSON; index createdAt |
| GlobalSetting | Singleton row (`id: "global"`) | brandName, supportEmail, rootDomain, email config, notification toggles, feature flags, maintenanceMode |

### 2.2 Tenant (HRMS workspace)

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| TenantUser | Workspace login identity | `@@unique([tenantId, email])`, role (8 tenant roles), status ACTIVE/INVITED/SUSPENDED, tempPassword (invite/reset; cleared on first login), employeeId link; index (tenantId, role) |
| Employee | Core HR record | `@@unique([tenantId, employeeCode])`, auto code `{PREFIX}-E###`, department/designation/manager FKs (self-relation "OrgHierarchy"), employmentStatus/Type, emergencyContact + assets JSON, `deletedAt` soft delete; indexes (tenantId, deletedAt), (tenantId, departmentId), (tenantId, employmentStatus) |
| Department | Org unit | `@@unique([tenantId, name])`, headId -> Employee ("DeptHead") |
| Designation | Job title | `@@unique([tenantId, title])`, level int, departmentId |
| Shift | Working-time definition | `@@unique([tenantId, name])`, startTime/endTime "HH:MM", breakMinutes, graceMinutes |
| AttendanceRecord | One row per employee-day | `@@unique([tenantId, employeeId, date])`, status PRESENT/ABSENT/LEAVE/HALF_DAY/LATE/HOLIDAY/WEEKEND, checkIn/Out "HH:MM", worked/late/earlyLeave/overtime minutes, correctedBy; index (tenantId, date) |
| LeaveType | Policy definition | `@@unique([tenantId, code])` (CL, SL, EL, LWP...), annualDays, paid, requiresApproval |
| LeaveRequest | Workflow item | status PENDING/APPROVED/REJECTED/CANCELLED, days (weekend-excluding, half-day capable), approverId, decisionNote; indexes (tenantId, status), (tenantId, employeeId) |
| LeaveBalance | Yearly accrual ledger | `@@unique([tenantId, employeeId, leaveTypeId, year])`, entitled, used, carriedOver |
| Holiday | Calendar entry | `@@unique([tenantId, date, name])`, type PUBLIC/OPTIONAL/COMPANY |
| SalaryStructure | Per-employee pay setup | `@@unique([tenantId, employeeId, effectiveFrom])`, grossMonthly, basicPercent, hraPercent, components JSON; index (tenantId, employeeId, isActive) |
| PayrollRule | Versioned statutory config | `@@unique([tenantId, key, version])` for EPF/ESI/PT/TDS/..., config JSON (rates, ceilings, slabs), effectiveFrom, isActive |
| PayrollRun | Monthly processing batch | `@@unique([tenantId, period])` (YYYY-MM), status DRAFT/APPROVED/PAID/CANCELLED, totals, processedBy/approvedBy + timestamps |
| Payslip | Per-employee result | `@@unique([tenantId, payrollRunId, employeeId])`, earnings/deductions JSON lines, taxBreakup JSON, netPay; index (tenantId, employeeId) |
| JobOpening | Requisition | status OPEN/ON_HOLD/CLOSED, hiringManagerId, salary band; index (tenantId, status) |
| Candidate | Applicant master | `@@unique([tenantId, email])`, source, resumeName |
| Application | Candidate x job | `@@unique([tenantId, jobOpeningId, candidateId])`, stage pipeline, rating, notes |
| Interview | Round scheduling | round, scheduledFor ISO string, mode, status, interviewerId, feedback, rating; index (tenantId, scheduledFor) |
| PerformanceReview | Cycle appraisal | cycle (e.g. FY2025-H1), self/manager/overall ratings, strengths/improvements/summary; index (tenantId, status) |
| Goal | Objective tracking | title, metric, target, progress, status ACTIVE/ACHIEVED/AT_RISK/CLOSED; index (tenantId, status) |
| Announcement | Comms | audience ALL/DEPARTMENT (+departmentId), priority, publishedAt; index (tenantId, publishedAt) |
| DocumentFile | Metadata for stored files | `employeeId null` = org-level, category, fileName in `db/storage/<tenantId>/`, accessLevel ADMIN_ONLY/HR/MANAGER/SELF; index (tenantId, category) |
| NotificationMsg | In-app alert | per TenantUser, kind INFO/SUCCESS/WARNING/ERROR, readAt; index (tenantId, tenantUserId, readAt) |
| TenantAuditLog | Workspace action trail | actorEmail, actorRole, action, entity, meta; index (tenantId, createdAt) |
| TenantSetting | Singleton per tenant | `tenantId @unique`, data JSON (workHoursPerDay, weekStart, workDays, fiscalYearStart, employeeCodePrefix) |

## 3. Tenant Scoping Rules

1. **tenantId on every tenant-owned row** — written server-side from the session
   context; client-supplied tenant identifiers are never trusted (the
   `assertTenantMatch` guard rejects mismatched slugs/ids with 403).
2. **Composite uniques** make natural keys tenant-relative: (tenantId, employeeCode),
   (tenantId, email) for users/candidates, (tenantId, name) for departments/
   designations/shifts, (tenantId, employeeId, date) for attendance,
   (tenantId, employeeId, leaveTypeId, year) for balances, (tenantId, period) for
   payroll runs, (tenantId, payrollRunId, employeeId) for payslips,
   (tenantId, key, version) for payroll rules. These are the last-line defense:
   even a buggy query cannot create a duplicate key collision across tenants.
3. **Composite indexes** lead with `tenantId` so every workspace query is an
   index seek; secondary columns match access patterns (status filters,
   department filters, date ranges).
4. **Soft deletes**: `Tenant.deletedAt` (restore supported) and
   `Employee.deletedAt` (exit history feeds attrition reporting); all tenant
   queries filter `deletedAt: null`. Payroll cancellation deletes draft payslips
   explicitly; paid runs are immutable.
5. **Transactions**: provisioning wraps tenant + settings + subscription + owner
   + seed data in one `db.$transaction`; the in-transaction duplicate-slug check
   plus the unique index makes it idempotent under races (P2002 -> 409).
6. **Referential guards**: create/update handlers verify that referenced
   departments/designations/managers belong to the same tenant (422 otherwise);
   bulk attendance ignores employee ids not in the tenant's valid set.

## 4. SQLite to PostgreSQL Migration Path

1. Change `datasource db` provider to `postgresql`; point `DATABASE_URL` at the
   managed instance; `prisma migrate dev` to generate the baseline SQL migration
   (column types map 1:1; `String` -> `text`/`varchar`, `Int` -> `integer`,
   `DateTime` -> `timestamp(3)`, `Boolean` -> `boolean`).
2. Convert string enums to PostgreSQL enums or CHECK constraints (optional;
   zod already gates values at the API).
3. Convert JSON-string columns (`config`, `taxBreakup`, `settings`, `data`,
   `components`, `features`, `branding`, `meta`) to `jsonb` and update the few
   `JSON.parse/stringify` call sites to use Prisma `Json` fields.
4. Import sandbox data (id columns are strings, so cross-database FKs import
   cleanly), then enable row-level security as defense in depth:

```sql
ALTER TABLE employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE payslips   ENABLE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON employees
  USING (tenant_id = current_setting('app.tenant_id')::text);

CREATE POLICY tenant_isolation ON payslips
  USING (tenant_id = current_setting('app.tenant_id')::text);

-- per request/connection:
-- SELECT set_config('app.tenant_id', $1, true);  -- $1 = session tenant id
```

The application keeps its explicit `where: { tenantId }` scoping (works on both
engines and needed for cross-tenant platform queries); RLS catches statements
that forget the scope. Platform tables (no tenantId) use a BYPASSRLS role for
the platform console or per-table policies keyed on a platform claim.
5. Re-create indexes (Prisma migration covers them) and re-run the seed for the
   demo tenants (acme, technova, northwind) if a fresh start is preferred.

## 5. Data Volumes and Retention (guidance)

- Hot tenant data (attendance, notifications, audit logs) grows daily; retention
  policies should archive TenantAuditLog/PlatformAuditLog older than the audit
  window to cold storage.
- Payslips are immutable financial records; retain for the statutory period and
  archive the underlying files to object storage.
- Sessions are short-lived; a scheduled cleanup deletes expired AuthSession rows
  (production job via BullMQ).
