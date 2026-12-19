# employees — modular port notes

Java: `backend/src/main/java/com/workzenhr/employees/{api,application,domain,infrastructure}`
Source (READ ONLY): `D:\hrms\src\modules\employees`, real routes under
`D:\hrms\src\app\api\v1\tenant\{employees,ess,org-chart,organization}` (thin stubs
re-exporting the module routes), Prisma `D:\hrms\prisma\schema.prisma`.

## Source files read

| TS source | Java port |
|---|---|
| `modules/employees/types.ts` (Department/Designation/Team/Location/Employee/EmployeeOption DTOs) | `application/*DTO.java` records |
| `modules/employees/validators/employee.schema.ts` | `EmployeeCreateRequest`, `EmployeePatchRequest`, `EmployeeStatusActionRequest`, `EmployeeListQuery`, `EmployeeOptionsQuery` |
| `modules/employees/validators/organization.schema.ts` (kinds `departments\|designations\|teams\|locations`) | per-kind create/patch requests + `OrganizationEntity{,Patch}Request` binding shims |
| `modules/employees/validators/member.schema.ts`, `services/member-role.service.server.ts` | **auth-owned** (re-export stubs to `@/modules/auth/...`) — not ported here |
| `services/employee.service.server.ts` barrel + `employee-{dto,query,create,update,lifecycle,restore-reset,import-export}.service.server.ts`, `employee-rules.ts` | `EmployeeService`, `EmployeeLifecycleService`, `EmployeeImportExportService`, `EmployeeActorContext` (rules/guards are impl responsibilities) |
| `services/organization.service.server.ts` barrel + `organization-{context,query,create,patch,delete}.service.server.ts` | `OrganizationService`, `OrgChartService` |
| `api/ess/route.ts` (inline Prisma aggregate, no service in TS) | `EssService` + `Ess*DTO` summary records |
| `repositories/employee.repository.server.ts`, `organization.repository.server.ts` | `infrastructure/*Repository.java` |
| UI call sites (`EmployeesPage`, `EmployeeFormDialog`, `EmployeeDetailPage`, `OrganizationPage`, `OrgChartSection`, `EssPage`, `EmployeeImportDialog`, pickers in lifecycle/recruitment/performance/assets/documents/attendance/payroll) | verified paths/params only; no UI ported |

## Models → entities (`domain/`)

Prisma has **no `@@map`**, so table names here are the snake_case form of the
model name (`employee`, `employee_event`, `department`, `designation`, `team`,
`office_location`) per the port brief — this implies a new snake_case schema
(or a migration renaming the PascalCase tables) and String `cuid()` ids become
`@GeneratedValue(UUID)` textual ids. Column names are explicit snake_case.
All relations are **FK-by-id String columns** (no JPA associations), dates that
are Prisma `String` (`dateOfBirth`, `joiningDate`, `exitDate`) stay `String`
(YYYY-MM-DD), `salaryMonthly` is `BigDecimal(14,2)`, every entity has `tenantId`.

| Prisma model | Entity | Table | Notes |
|---|---|---|---|
| `Employee` | `Employee` | `employee` | unique `(tenant_id, employee_code)`. `departmentId/designationId/managerId/locationId` → this module by id; `shiftId` → **attendance-owned Shift** by id (attendance `shift.service`). `loginStatusBeforeDelete` snapshots the auth login status for restore. |
| `EmployeeEvent` | `EmployeeEvent` | `employee_event` | written by create/patch/lifecycle/import; `SALARY_REVISION.detail` embeds amounts (gate in detail impl). |
| `Department` | `Department` | `department` | unique `(tenant_id, name)`; `headEmployeeId`→Employee by id; `location` is **free text, not an FK**. |
| `Designation` | `Designation` | `designation` | unique `(tenant_id, title)`; `departmentId`→Department by id. |
| `Team` | `Team` | `team` | unique `(tenant_id, name)`; `departmentId`/`leadEmployeeId` by id. |
| `OfficeLocation` | `OfficeLocation` | `office_location` | unique `(tenant_id, name)`; wire DTO name is `LocationDTO`. |
| `TenantUser` (member/login) | — **not created** | — | **auth-owned**. Employees reference it only by ids (`EmployeeActorContext.actorUserId/employeeId`, emails/roles as Strings). `hasLogin`, login disable/re-enable, session revocation, temp-password issue/reset, create-login are cross-module TODOs below. |
| `Tenant`, `TenantRole`, `Shift`, `HrTask(HrTaskTemplate/ExitRecord)`, `SalaryStructure`, `DocumentFile`, `LeaveBalance/LeaveRequest`, `AttendanceRecord`, `Payslip/PayrollRun`, `Announcement`, `Holiday` | — not created | — | owned by tenant/auth (context), attendance, lifecycle, payroll, documents, leave, communications. Employee detail + ESS embed employees-local summary DTOs mirroring their wire shapes until shared contracts exist. |

## Endpoints (`api/`, one method per TS route)

Base paths are the real tenant paths. `@EmployeeActorContextResolver` builds
`EmployeeActorContext` from `X-Tenant-Id` (+ `X-Actor-*`, `X-Permissions`)
headers until the auth module provides a principal adapter (no auth imports
allowed here). TS permission gates (`employees:read/write`, `org:read/write`,
`employees:read_salary`) and maintenance gates remain impl/security-layer work.

| Method & path | TS route | Service method | Response (`ApiResponse<…>`) |
|---|---|---|---|
| GET `/api/v1/tenant/employees` | `employees/route.ts` GET | `EmployeeService.listEmployees` | `EmployeeListResponse {rows,total,page,pageSize}` |
| POST `/api/v1/tenant/employees` | `employees/route.ts` POST (201) | `EmployeeService.createEmployee` | `EmployeeEnvelopeResponse {employee}` |
| GET `/api/v1/tenant/employees/options` | `employees/options/route.ts` | `EmployeeService.listEmployeeOptions` | `EmployeeOptionsResponse {rows}` |
| GET `/api/v1/tenant/employees/export` | `employees/export/route.ts` | `EmployeeImportExportService.exportEmployeesCsv` | **raw `text/csv` download** (TS `NextResponse`, intentionally not enveloped) |
| POST `/api/v1/tenant/employees/import` | `employees/import/route.ts` (multipart `file`, ≤2 MB) | `EmployeeImportExportService.importEmployees(ctx, csvText)` | `ImportResultResponse {created, failed[]}` |
| GET `/api/v1/tenant/employees/{id}` | `employees/[id]/route.ts` GET | `EmployeeService.getEmployeeDetail` | `EmployeeDetailResponse` |
| PATCH `/api/v1/tenant/employees/{id}` | `employees/[id]/route.ts` PATCH | `EmployeeService.patchEmployee` | `EmployeeEnvelopeResponse` |
| DELETE `/api/v1/tenant/employees/{id}` | `employees/[id]/route.ts` DELETE (soft) | `EmployeeLifecycleService.deleteEmployee` | `EmployeeEnvelopeResponse` |
| POST `/api/v1/tenant/employees/{id}/status` | `employees/[id]/status/route.ts` | `EmployeeLifecycleService.updateEmployeeStatus` | `EmployeeEnvelopeResponse` |
| POST `/api/v1/tenant/employees/{id}/restore` | `employees/[id]/restore/route.ts` | `EmployeeLifecycleService.restoreEmployee` | `EmployeeEnvelopeResponse` |
| POST `/api/v1/tenant/employees/{id}/reset-password` | `employees/[id]/reset-password/route.ts` | `EmployeeLifecycleService.resetEmployeePassword` | `PasswordResetResponse {tempPassword}` |
| GET `/api/v1/tenant/organization` | `organization/route.ts` | `OrganizationService.getOrganization` | `OrganizationResponse` |
| POST `/api/v1/tenant/organization/{kind}` | `organization/[kind]/route.ts` (201) | `OrganizationService.create{Department,Designation,Team,Location}` | created DTO directly (TS wrapped single-key `{department:…}`; UI ignores the body — **shape divergence noted**) |
| PATCH `/api/v1/tenant/organization/{kind}/{id}` | `organization/[kind]/[id]/route.ts` PATCH | `OrganizationService.patch{…}` ×4 | updated DTO directly (matches TS bare object) |
| DELETE `/api/v1/tenant/organization/{kind}/{id}` | `organization/[kind]/[id]/route.ts` DELETE | `OrganizationService.deleteOrganizationEntity` | `OrganizationDeleteResponse {ok}` |
| GET `/api/v1/tenant/org-chart` | `org-chart/route.ts` | `OrgChartService.getOrgChart` | `OrgChartResponse {nodes, departments}` |
| GET `/api/v1/tenant/ess` | `ess/route.ts` | `EssService.getEss` | `EssResponse` |
| GET `/api/v1/tenant/ess/team` | (new, #111) | `EssService.getTeam` | `EssTeamResponse {members, attendanceVisible, present, absent, onLeave, pendingRequests}` — direct reports of the caller; member attendance is blanked without `attendance:read_all`. Roster/on-leave/pending counts stay visible to the manager. |

Not ported here: `PATCH /api/v1/tenant/members/{userId}/role` — auth-owned
(`src/app/api/v1/tenant/members/[userId]/role/route.ts` is a stub to
`modules/auth/api/members/[userId]/role/route.ts`; employees'
`member.schema.ts`/`member-role.service.server.ts` are re-export stubs).

## Services (`application/` interfaces only — NO impls)

- `EmployeeService` — list/detail/create/patch/options.
- `EmployeeLifecycleService` — status actions, soft delete, restore, reset-password.
- `EmployeeImportExportService` — CSV export (String) / import (String text).
- `OrganizationService` — get + per-kind create/patch + kind-switched delete.
- `OrgChartService` — `getOrgChart`.
- `EssService` — self-scoped aggregate.
- DTO records (one public type per file): employee/org DTOs mirroring
  `types.ts`; detail/ESS summary DTOs; create/patch/status/query/filter
  requests with Bean Validation mirroring the zod schemas (max lengths,
  PAN/UAN/ESI/IFSC/bank patterns, date-string pattern).

Repositories (`infrastructure/`): `EmployeeRepository` (tenant-scoped finders,
deleted/not-deleted variants, directory JPQL search, code list, org-chart and
in-use counts), `EmployeeEventRepository`, `Department/Designation/Team/
OfficeLocationRepository` (tenant+not-deleted lists ordered as TS, scoped
find, name-exists).

## Cross-module TODOs

1. **auth**: `TenantUser`/`Session` — `hasLogin` batch lookup, login
   creation on employee create (`createLogin/loginPassword/loginRole` with
   `roles:manage` + rank guards), disable/enable + session revocation on
   exit/deactivate/delete/restore/reset-password, temp-password generation/
   hashing, rank hierarchy (`canActOnRole`), OWNER-record guard, and the
   `members/{userId}/role` endpoint. Until auth exposes a context adapter,
   replace `EmployeeActorContextResolver` header parsing with the principal.
2. **billing/seats**: seat gates on create/import/restore/reinstate and the
   per-tenant advisory lock (TS `assertSeatAvailable(InTx)`, `pg_advisory_xact_lock`).
3. **tenant**: tenant policy for ESS/detail leave-year (`timezone`,
   `leaveYearType`, `leaveYearStartMonth`) — read by id (`ctx.tenantId`).
4. **leave**: `LeaveBalance`/`LeaveRequest`/`LeaveType` reads for detail + ESS
   (incl. carry-forward computation) — currently summary DTO copies.
5. **payroll**: `SalaryStructure` history for detail (salary-gated) and
   APPROVED/PAID `Payslip` rows for ESS. **documents**: `DocumentFile` rows +
   `canSeeDocument` visibility predicate for detail.
6. **attendance**: today's `AttendanceRecord`, upcoming `Holiday`s, and the
   `Shift` entity behind `Employee.shiftId`.
7. **communications**: ESS announcements (ALL + own department).
8. **lifecycle**: probation onboarding `HrTask` seeding on create; exits/F&F.
9. **audit**: `writeTenantAudit` calls on every mutation/export/import
   (tenant audit log owner TBD) — impls must emit them.
10. **RLS/transactions**: TS wraps writes in `withRlsTransaction`; Java impls
    need tenant-scoped transactions (tenant filter on every query, as the
    repositories already encode).

## Profile depth (issue #108) — implemented slice

The V15 profile child sections (education, experience, skills,
certifications, dependants/nominees) are exposed end to end by
`EmployeeProfileController` + `ProfileTab` (`EmployeeProfileSections` /
`EmployeeProfileSectionDialogs`), and `employee_history` captures
effective-dated changes. On top of that:

- **Profile completeness** (`GET /employees/{id}/completeness`,
  `ProfileCompletenessDTO`): percent of 14 required items filled plus the
  missing ones (`key`, `label`, `section`). Required: email, phone, date of
  birth, gender, emergency contact name/phone; department, designation,
  manager, joining date, work location; at least one education, experience
  and skill row. Dependants and certifications are optional and never
  counted. The detail page renders `ProfileCompletenessCard` with links that
  open the edit dialog (personal/employment) or scroll to the section.
- **ESS profile change requests** (`EmployeeProfileChangeRequest`, V59,
  `/api/v1/tenant/ess/profile-change-requests` for the employee and
  `/api/v1/tenant/employees/{employeeId}/profile-change-requests` for HR):
  an employee proposes edits to a whitelisted set of self-maintained fields
  (`ProfileChangeField`: phone, date of birth, gender, address, city, state,
  pincode, emergency contact). Nothing is written until HR approves; the
  approve path applies the edits, appends `employee_history` rows and an
  employee event. Work email, placement fields, status, salary and the
  statutory/bank fields are deliberately HR-only (salary-gated).
- **Approvals integration**: module `EMPLOYEE_PROFILE`, entity type
  `EMPLOYEE_PROFILE_CHANGE_REQUEST`. When the tenant has an active workflow
  the chain starts on submit and HR decisions advance it through
  `ApprovalChainPort`; an intermediate level keeps the request PENDING and
  writes nothing. Without a workflow the request still waits for an explicit
  HR decision (never a direct write). The inbox row is enriched through
  `EmployeeProfileApprovalSummaryPort`.
- **Masked sensitive details**: the Job & salary tab renders a salary-gated
  Bank & statutory card where PAN, UAN, bank account, PF and ESI numbers stay
  masked behind per-field reveal toggles (`RevealValue`).

Still open from the #108 checklist (documented, not faked): photo/avatar
upload, preferred name and a personal-vs-work email split; a lifecycle state
machine surfaced in the UI (the record only models PROBATION / ACTIVE /
NOTICE_PERIOD / EXITED plus `confirmedAt`); an as-of timeline reconstruction
(the history tab is a flat field-change log with raw id values); and ESS
self-service for the repeating profile sections (education/experience/skills/
dependants are HR-edited today).

## Risks

- **Salary/bank/PAN sensitivity**: `salaryMonthly`, full `bankAccountNumber`,
  `pan`, bank/emergency/statutory fields and `SALARY_REVISION` event details
  must be masked unless the caller has `employees:read_salary` (and self-salary
  changes are forbidden). Writers of salary/bank-account fields need the same
  gate. `EmployeeDTO` carries them as nullable fields — a careless mapper leaks
  them; options/ESS payloads must never include them. Export adds the salary
  column only under the same gate and must audit before returning bytes.
- **Import/export**: export is a raw CSV download (not `ApiResponse`); import
  is multipart ≤2 MB, ≤500 rows, case-insensitive headers
  (`firstname/lastname/joiningdate` required), departments/designations resolved
  by name, per-row savepoint failures returned as `{row,error}`, duplicate-email
  and seat-limit handling, auto `EMP-00XX` codes under lock. CSV parsing must
  handle quoting/embedded commas and formula-injection on export.
- **Patch null-vs-absent**: TS distinguishes `undefined` (no change) from
  explicit `null` (clear field). Java record DTOs cannot; `EmployeePatchRequest`
  documents null = no-change. Impl must add presence tracking (e.g. JsonNode or
  `Optional`) if explicit-clear semantics are required, esp. for
  bank account/IFSC clearing and panLast4 derivation.
- **Login side effects**: status/delete/restore/reset must never resurrect a
  DISABLED login blindly (restore uses `loginStatusBeforeDelete`; reset keeps
  DISABLED), must revoke sessions on exit/delete/reset, and must enforce
  self/rank/OWNER guards — getting this wrong is an account-takeover risk.
- **Id/schema migration**: Prisma `cuid()` String ids + PascalCase tables vs
  this port's UUID-generated String ids + snake_case tables; existing data
  migration must preserve ids or remap every FK-by-id column.
- **Org-chart/ESS scale**: org-chart returns all non-EXITED employees (no
  paging in TS); ESS does 8 cross-module reads per landing — impls should batch.
- **Unique constraints**: TS DB uniques are full-table (soft-deleted rows still
  block name reuse for departments/designations/teams/locations/employees-code),
  matching the JPA uniques declared here; verify against migration-only partial
  indexes used by other models in TS (e.g. Shift/TenantRole).
