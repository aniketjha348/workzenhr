# WorkZenHR — Database Design

**37 Prisma models**, defined twice by hand:

| Schema | Used by | Shape |
|---|---|---|
| `apps/web/prisma/schema.prisma` | local dev, tests, CI (`bun test`) | SQLite, camelCase tables, `String` where Postgres would use an enum |
| `apps/web/prisma/schema.postgres.prisma` | production, Docker Compose, ECS | PostgreSQL, snake_case `@@map`/`@map`, native enums |

Model and field names are identical in both; only mapping and typing differ. **All application code is provider-agnostic** — swapping `DATABASE_URL` is the whole migration.

Conventions:

- IDs are `cuid()` strings everywhere, so rows move between databases without collision.
- JSON-shaped values (`branding`, `config`, `components`, `earnings`, `deductions`, `taxBreakup`, `settings`, `meta`) are stored as JSON **text** in both schemas and read through `src/lib/server/json.ts` (`readJson`, `readJsonArray`, `parseJsonStrict`). Raw `JSON.parse` is banned in route handlers and asserted by a test.
- Enum-like `String` columns are validated by Zod at the API boundary. The SQLite schema cannot enforce them, so an invalid value passes tests and fails only in production — this is why the two schemas are compared field-by-field in CI.
- Money: payroll amounts are integer **rupees**; payment amounts are integer **paise**.

---

## 1. Modeling choice

**Shared database, shared schema, `tenantId` scoping.** Every tenant row carries `tenantId`; no schema-per-tenant, no database-per-tenant. The rationale versus alternatives is in [MULTI_TENANCY.md](MULTI_TENANCY.md).

Two groups:

- **Platform tables (11)** — owned by the operator; several carry a `tenantId` reference but are deliberately *not* in the app-layer tenant guard because they are written before a tenant context exists.
- **Tenant tables (26)** — every row carries `tenantId` and every query is tenant-scoped.

---

## 2. Platform models (11)

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| `PlatformUser` | SaaS staff identity | `email @unique`, scrypt `passwordHash`, role `SUPER_ADMIN` \| `SUPPORT` \| `FINANCE`, status, `lastLoginAt` |
| `AuthSession` | Server-side session tokens, both planes | `token @unique`, `kind` `PLATFORM`\|`TENANT`, exactly one of `platformUserId`/`tenantUserId`, `expiresAt`, `ip`, `userAgent` |
| `PasswordResetToken` | Single-use reset / invite links | `tokenHash @unique` (never the raw token), `kind`, one user reference, `expiresAt`, `usedAt` |
| `OtpCode` | DB-backed OTP store | `key @id`, `codeHash`, `normalizedIdentifier`, `userType`, denormalised user + tenant fields, `attempts`, `expiresAt` |
| `Plan` | Pricing catalogue | `code @unique`, `priceMonthly`/`priceAnnual` (INR per employee, ex-GST), `maxEmployees` (0 = unlimited), `modules` (JSON array of module keys), `trialDays`, `features`, `sortOrder` |
| `Tenant` | Workspace root | `slug @unique`, status `TRIALING`\|`ACTIVE`\|`SUSPENDED`\|`DELETED`, `ownerName`/`ownerEmail`, `branding`, `settings`, `customDomain`, `deletedAt` |
| `Subscription` | A tenant's plan binding | `tenantId @unique` (1:1), status `TRIALING`\|`ACTIVE`\|`PAST_DUE`\|`CANCELLED`, `billingCycle`, `seats`, `trialEndsAt`, `renewsAt`, `cancelledAt`, `pastDueSince` |
| `Payment` | Settled billing ledger | `invoiceNumber @unique`, amount, status `PENDING`\|`PAID`\|`FAILED`\|`REFUNDED`, provider `MANUAL`\|`RAZORPAY`, GST breakup, reference |
| `PaymentOrder` | Checkout intent (pre-payment) | `orderId @id`, amount inclusive of GST, `baseAmount`, `taxJson`, `seats`, `expiresAt`, `consumedAt` — makes verification idempotent |
| `PlatformAuditLog` | Operator action trail | `actorEmail`, `actorRole`, `action`, `entityType`/`entityId`, `meta` JSON |
| `GlobalSetting` | Singleton (`id: "global"`) | `data` JSON: brand, support email, platform flags, maintenance switch |

> `Plan.trialDays` still defaults to 14 at the schema level for historical rows, but the product ships **no free trial**: `TRIAL_DAYS = 0` in `src/lib/plans.ts` and newly provisioned tenants start `ACTIVE`.

---

## 3. Tenant models (26)

### Identity and workspace

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| `TenantUser` | Workspace login identity | `@@unique([tenantId, email])`, `role` (8 roles), status `ACTIVE`\|`INVITED`\|`SUSPENDED`, `inviteTokenHash`, `mustChangePassword`, `employeeId` link |
| `TenantSetting` | Singleton per tenant | `tenantId @unique`, `data` JSON: work hours, week start/days, fiscal year start, employee-code prefix, address |
| `TenantAuditLog` | Workspace action trail | `actorEmail`, `actorRole`, `action`, `entity`, `meta` JSON |

### People and organisation

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| `Employee` | Core HR record | `@@unique([tenantId, employeeCode])`; department/designation/manager (self-relation `OrgHierarchy`); `joiningDate`, `exitDate` (drives payroll proration), `employmentStatus`, `employmentType`; statutory IDs `pan`/`uan`/`pfNumber`/`esiNumber`/bank fields; `taxRegime`, `ptState`, `tdsDeclarations` JSON, `shiftId`; `emergencyContact`, `assets` JSON; `deletedAt` soft delete |
| `Department` | Org unit | `@@unique([tenantId, name])`, `headId` → Employee |
| `Designation` | Job title | `@@unique([tenantId, title])`, `level`, `departmentId` |
| `Shift` | Working-time definition | `@@unique([tenantId, name])`, `startTime`/`endTime` `HH:MM`, `breakMinutes`, `graceMinutes` |

### Time and attendance

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| `AttendanceRecord` | One row per employee-day | `@@unique([tenantId, employeeId, date])`, status `PRESENT`\|`ABSENT`\|`LEAVE`\|`HALF_DAY`\|`LATE`\|`HOLIDAY`\|`WEEKEND`, `checkInAt`/`checkOutAt`, worked/late/early/overtime minutes, `lopDays` (loss of pay, feeds payroll), `selfiePath`, `correctedBy` |
| `AttendanceCorrection` | Employee-filed correction request | status `PENDING`\|`APPROVED`\|`REJECTED`, requested check-in/out and status, `reason`, `requestedBy`, `decidedBy`/`decisionNote`/`decidedAt`. Employees never write `AttendanceRecord` directly |
| `LeaveType` | Policy definition | `@@unique([tenantId, code])` (EL/CL/SL/LWP…), `annualDays`, `paid`, `requiresApproval` |
| `LeaveRequest` | Approval workflow item | status `PENDING`\|`APPROVED`\|`REJECTED`\|`CANCELLED`, weekend-excluding `days` with half-day support, `approverId`, `decisionNote` |
| `LeaveBalance` | Yearly accrual ledger | `@@unique([tenantId, employeeId, leaveTypeId, year])`, `entitled`, `used`, `carriedOver`, `adjustment` (negative = encashment) |
| `Holiday` | Calendar entry | `@@unique([tenantId, date, name])`, type `PUBLIC`\|`OPTIONAL`\|`COMPANY` |

### Payroll

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| `SalaryStructure` | Per-employee pay setup, versioned by date | `@@unique([tenantId, employeeId, effectiveFrom])`, `grossMonthly` (INR), `basicPercent`, `hraPercent`, `components` JSON, `isActive` |
| `PayrollRule` | Versioned statutory configuration | `@@unique([tenantId, key, version])` for `EPF`/`ESI`/`PT`/`TDS`/`GRATUITY`/`LWF`, `config` JSON, `effectiveFrom`, `isActive`. **Rates are never hardcoded in the engine.** |
| `PayrollRun` | Monthly processing batch | `@@unique([tenantId, period])` (`YYYY-MM`), status `DRAFT`\|`APPROVED`\|`PAID`\|`CANCELLED`, totals, `processedBy`/`approvedBy` + timestamps, `note` |
| `Payslip` | Per-employee result | `@@unique([tenantId, payrollRunId, employeeId])`, `earnings`/`deductions` JSON lines, `taxBreakup` JSON (every rate, ceiling and rule version used), `structureId` stamp for immutability, `netPay` |

### Talent

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| `JobOpening` | Requisition | status `OPEN`\|`ON_HOLD`\|`CLOSED`, `hiringManagerId`, salary band |
| `Candidate` | Applicant master | `@@unique([tenantId, email])`, `source`, `resumeName` |
| `Application` | Candidate × job | `@@unique([tenantId, jobOpeningId, candidateId])`, `stage`, `rating`, `notes` |
| `Interview` | Round scheduling | `round`, `scheduledFor`, `mode`, `status`, `interviewerId`, `feedback`, `rating` |
| `PerformanceReview` | Cycle appraisal | `cycle` (e.g. `FY2026-H1`), self/manager/overall ratings, strengths/improvements/summary |
| `Goal` | Objective tracking | `title`, `metric`, `target`, `progress`, status `ACTIVE`\|`ACHIEVED`\|`AT_RISK`\|`CLOSED` |

### Content and files

| Model | Purpose | Notable fields / constraints |
|---|---|---|
| `Announcement` | Internal comms | audience `ALL`\|`DEPARTMENT` (+`departmentId`), `priority`, `publishedAt` |
| `DocumentFile` | Metadata for stored files | `employeeId` null = org-level, `category`, `fileName` (S3 key or local path), `accessLevel` `ADMIN_ONLY`\|`HR`\|`MANAGER`\|`SELF`, `issuedOn`/`expiresOn` |
| `NotificationMsg` | In-app alert | per `TenantUser`, `kind` `INFO`\|`SUCCESS`\|`WARNING`\|`ERROR`, `readAt` |

---

## 4. Tenant scoping rules

1. **`tenantId` on every tenant-owned row**, written server-side from the session context. Client-supplied tenant identifiers are never trusted.
2. **Composite uniques make natural keys tenant-relative** — `(tenantId, employeeCode)`, `(tenantId, email)`, `(tenantId, name)`, `(tenantId, employeeId, date)`, `(tenantId, employeeId, leaveTypeId, year)`, `(tenantId, period)`, `(tenantId, payrollRunId, employeeId)`, `(tenantId, key, version)`. Even a buggy query cannot collide keys across tenants.
3. **Composite indexes lead with `tenantId`**, so workspace queries are index seeks.
4. **Soft deletes** — `Tenant.deletedAt` and `Employee.deletedAt` (exit history feeds attrition reporting). Tenant queries filter `deletedAt: null`.
5. **Transactions** — provisioning wraps tenant + settings + subscription + owner + seed data in one `db.$transaction`; the duplicate-slug check plus the unique index makes it idempotent under races (`P2002` → `409 SLUG_TAKEN`).
6. **Referential guards** — handlers verify referenced departments/designations/managers belong to the same tenant (`422` otherwise).

### 4.1 The app-layer guard

`src/lib/db.ts` exports the guarded `db` client. `TENANT_OWNED_MODELS` lists the 26 tenant models; any `findMany` / `updateMany` / `deleteMany` on one of them **without** a `tenantId` scope throws instead of returning another tenant's rows. `AttendanceCorrection` exists in this list because it once shipped without it and bulk queries were unguarded.

Deliberately exempt (written by webhooks, the platform console, or pre-auth flows with no tenant context): `Subscription`, `Payment`, `PaymentOrder`, `OtpCode`.

### 4.2 Two clients, two planes

| Client | URL | Access |
|---|---|---|
| `db` | `DATABASE_URL` | Tenant plane — RLS enforced, every query inside a tenant context |
| `platformDb` | `PLATFORM_DATABASE_URL` | Platform plane — `BYPASSRLS`, for auth, billing, console, cross-tenant sweeps |

`PLATFORM_DATABASE_URL` is **required** when `NODE_ENV=production`; `db.ts` throws otherwise, and warns at startup if both URLs are identical (which silently disables RLS). Full reasoning in [POSTGRES_RLS.md](POSTGRES_RLS.md).

---

## 5. Migrations

`apps/web/prisma/migrations/` — eleven migrations, applied to the PostgreSQL schema:

| Migration | Adds |
|---|---|
| `0_init` | Full baseline schema |
| `1_hardening_rls` | `ENABLE` + `FORCE` RLS and `tenant_isolation` policies on every tenant table |
| `2_payment_orders` | `PaymentOrder` (idempotent checkout) |
| `3_payment_order_id` | Links `Payment` back to its order |
| `4_ship_readiness` | Constraints and indexes for launch |
| `5_plan_modules` | `Plan.modules` — composable per-module pricing |
| `6_leave_balance_adjustments` | `LeaveBalance.adjustment` |
| `7_payslip_structure_stamp` | `Payslip.structureId` (immutability) |
| `8_tds_declarations` | `Employee.taxRegime`, `ptState`, `tdsDeclarations` |
| `9_shift_assignment_corrections` | `Employee.shiftId`, `AttendanceCorrection` |
| `10_attendance_selfie` | `AttendanceRecord.selfiePath` |

Deploy:

```bash
# fresh production database
bun --cwd apps/web x prisma migrate deploy --schema prisma/schema.postgres.prisma

# an existing database created with `db push` must be baselined once
bun --cwd apps/web x prisma migrate resolve --applied 0_init
```

The `migrate` service in `infra/docker/docker-compose.yml` runs the deploy step automatically before `web` starts.

---

## 6. Row-level security

`apps/web/db/rls-policies.sql` (the reference policy set) and migration `1_hardening_rls` put `ENABLE` + `FORCE ROW LEVEL SECURITY` on every tenant table with a `tenant_isolation` policy keyed on `current_setting('app.tenant_id', true)` — fail-closed when unset, so a query outside a tenant context returns **zero rows** rather than everything.

Per transaction, `runWithTenantContext()` pushes the id:

```ts
await db.$transaction(async (tx) => {
  await tx.$executeRaw`SELECT set_config('app.tenant_id', ${tenantId}, true)`
  return tx.employee.findMany({ where: { tenantId } })
})
```

The tenant plane must connect as a **non-owner, non-superuser** role for this to bind; the platform plane uses a `BYPASSRLS` role. Verification steps are in [POSTGRES_RLS.md](POSTGRES_RLS.md).

---

## 7. Retention and volume

- **Hot tables** — `AttendanceRecord`, `NotificationMsg`, `TenantAuditLog`, `AuthSession` grow continuously. Audit logs should be archived to cold storage past the retention window.
- **Payslips are immutable financial records** — retain for the statutory period; archive the PDFs to object storage rather than regenerating them.
- **Sessions** — expiry is enforced on read and rows are deleted when stale.
- **Leads** — demo-request PII is purged by `purgeExpiredLeadPii()` (default `LEAD_RETENTION_DAYS=180`), run from the maintenance cron endpoint.
- **OTP rows** — short-lived by design; stale keys are overwritten by `key` and expire naturally.
