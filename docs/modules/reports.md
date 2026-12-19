# reports — MODULE.md

Aggregation-first module: fixed report packs, a custom builder and saved
reports. The fixed reports own no persisted entity (every model they read
belongs to another module and is read through a tenant-scoped JDBC
projection). Issue #114 added the one report-owned table, `saved_report`
(V67), which stores named builder definitions only — never a copy of the
underlying HR data.

## Source files (READ ONLY: `D:\hrms`)

| TS source | Role |
|---|---|
| `src/modules/reports/types.ts` | 6 report DTOs + `GlobalSearchResult` (ported verbatim to application records) |
| `src/modules/reports/index.ts` | Tier-1 barrel; confirms "no repository layer by design" |
| `src/modules/reports/validators/report.schema.ts` | `REPORT_KEYS` = headcount, attendance, leave, payroll, attrition, recruitment; query schema (`format` json\|csv, `from`/`to` YYYY-MM-DD, `year` 2020–2100) → `ReportKey` enum + `ReportQuery` record |
| `src/modules/reports/api/overview/route.ts` | Dashboard payload (real route `GET /api/v1/tenant/overview`, stub in `src/app/api/v1/tenant/overview/route.ts`) |
| `src/modules/reports/api/reports/[report]/route.ts` | Dynamic report route + CSV framing/audit (stub in `src/app/api/v1/tenant/reports/[report]/route.ts`) |
| `src/modules/reports/api/search/route.ts` | Global search (stub in `src/app/api/v1/tenant/search/route.ts`) |
| `src/modules/reports/services/report.service.server.ts` | Barrel re-exporting the six builders |
| `.../report-workforce.service.server.ts` | `getHeadcountReport`, `getAttritionReport` |
| `.../report-attendance-leave.service.server.ts` | `getAttendanceReport`, `getLeaveReport` |
| `.../report-payroll-recruitment.service.server.ts` | `getPayrollReport` (extra payroll gate), `getRecruitmentReport` |
| `.../report-shared.server.ts` | `ReportActorContext`, `ReportResult<T>` (json\|csv), date helpers |
| `src/modules/reports/ui/*` | Call sites: `DashboardPage` → `/overview`; `CommandPaletteBody` → `/search`; per-report components → `/reports/{name}` (+ `?format=csv` ExportButton) |
| `prisma/schema.prisma` | No reports-owned model. Read models: Employee, Department, Designation, AttendanceRecord, Holiday, LeaveType, LeaveRequest, PayrollRun, JobOpening, Candidate, Interview, Announcement, DocumentFile, TenantAuditLog |

## Owned vs borrowed models (critical)

**Owned: none.** Every read below is borrowed from another module. Until those
modules expose read contracts, reports implementations must NOT import their
entities/DTOs here (hard rule). The `Overview*Dto` projections in `application`
(pending leave, who's-out, holidays, audit activity) are local read-model shapes
copied from the owners' TS DTOs — replace them with the owners' contracts when
available, keeping fields identical.

| Report / endpoint | Borrowed models read (fields used in TS) | Owning module (TODO contract) | Notes / pitfalls |
|---|---|---|---|
| headcount | `Employee` (joiningDate, exitDate, departmentId; `deletedAt:null`), `Department` (id, name; `deletedAt:null`) | employees | 12-month chart incl. future-free month windows; `byDepartment` seeded from all departments, current employees only |
| attrition | `Employee`, `Department` (same filters) | employees | avg tenure over all exited employees (÷30.44 days/month) |
| attendance | `AttendanceRecord` (date, status, employeeId, overtimeMinutes), `Employee` (id, first/last name) | attendance, employees | TS has **no** `deletedAt` filter on employees here — preserve or fix explicitly, don't drift silently. HALF_DAY ignored in byDate/byEmployee buckets |
| leave | `LeaveType` (id, name; `deletedAt:null`), `LeaveRequest` (leaveTypeId, days, status, startDate within year) | leave | `byType` = all statuses, `byMonth` = APPROVED only, `pending` = PENDING count |
| payroll | `PayrollRun` (periodMonth, totalGross, totalDeductions, totalNet, employeeCount; status APPROVED\|PAID, periodYear) | payroll | **Extra gate**: `payroll:read_all` \| `employees:read_salary` (403) before any query. Money = Prisma `Decimal` → `BigDecimal` |
| recruitment | `Candidate` (stage, source, appliedAt, updatedAt, jobOpeningId), `JobOpening` (id, title) | recruitment | Funnel stages fixed order; time-to-hire only HIRED, min 1 day; null source → "unspecified" |
| overview (`/overview`) | `Employee` (counts by status≠EXITED, groupBy departmentId, DOB/joining for celebrations), `Department`, `AttendanceRecord` (today + 14-day trend), `LeaveRequest`+`Employee`+`LeaveType` (pending 6, who's-out 10+total), `Holiday` (next 3), `JobOpening` (OPEN count), `Candidate` (not HIRED/REJECTED), `Interview` (this week), `TenantAuditLog` (latest 8) | employees, attendance, leave, recruitment, platform-admin (audit) | Perm `employees:read`. `recentActivities` only with `audit:read`, `pendingLeaveRequests` only with `leave:read_all` (SEC-01 — never leak reasons/audit summaries). SEC-02 cross-module gates via `TenantApiEntitlementPort.denialForModule`: attendance KPIs/trend/per-day/holidays need `attendance`; pending leave/who's-out need `leave`; recruitment snapshot/open positions need `recruitment`; denial/unavailable fails the affected sections closed. Dept merge: null/soft-deleted dept → "Unassigned". Present folds PRESENT+LATE+HALF_DAY. Server also returns `perDay` (frontend type omits it — kept in `OverviewDto`) |
| search (`/search?q=`) | `Employee`+`Designation` (take 6), `Announcement` (take 5), `DocumentFile` (take 4), `JobOpening` (take 4), platform `features.recruitment` flag | employees, communications, documents, recruitment, platform-admin (settings) | q<2 → all empty. Per-section perm gates: employees:read; announcements always (ALL+own dept); documents:read_all + visibility tiers (ALL/HR/PAYROLL/MANAGERS/own, pushed into WHERE); jobs: recruitment:read + feature flag. SEC-02: documents and jobs sections also require `documents` / `recruitment` module entitlement (plan + global feature switch) via `denialForModule` and fail closed to an empty section. |

## Endpoints

| Method & path | TS route | Permission (impl must enforce) | Response (`ApiResponse<…>`) |
|---|---|---|---|
| `GET /api/v1/tenant/overview` | `api/overview/route.ts` | `employees:read` (+section gates above) | `OverviewDto` |
| `GET /api/v1/tenant/reports/{report}` | `api/reports/[report]/route.ts` | `reports:read` (payroll: extra gate) | per-report DTO by key; unknown key → `BusinessException("Unknown report.")` checked first (TS 404 gate order) |
| `GET /api/v1/tenant/reports/{report}?format=csv[&from&to&year&departmentId&locationId&employmentType]` | same | same + `reports.exported` audit (written by the controller) | `text/csv` attachment (see `ReportLibraryController` for builder/saved exports) |
| `GET /api/v1/tenant/search?q=` | `api/search/route.ts` | per-section (see table above) | `GlobalSearchResultDto` |

Report keys: `headcount`, `attendance`, `leave`, `payroll`, `attrition`,
`recruitment` (`ReportKey` enum). Query params: `format` (json\|csv), `from`,
`to` (YYYY-MM-DD), `year` (2020–2100) → `ReportQuery`.

## Services (application interfaces + Wave G implementations)

| Java interface | TS counterpart | Methods |
|---|---|---|
| `ReportQueryService` | `report.service.server.ts` builders | `getHeadcountReport`, `getAttendanceReport`, `getLeaveReport`, `getPayrollReport`, `getAttritionReport`, `getRecruitmentReport`, `exportReport(ReportKey, ReportQuery): String` |
| `OverviewService` | `api/overview/route.ts` inline logic | `getOverview()` |
| `GlobalSearchService` | `api/search/route.ts` inline logic | `search(String q)` |

DTO records (one public type per file, mirroring `types.ts` + `OverviewDTO`):
`HeadcountReportDto` (+chart point, summary), `AttendanceReportDto` (+chart
point, by-employee, summary), `LeaveReportDto` (+by-type, by-month),
`PayrollReportDto` (+by-month, summary; `BigDecimal` money),
`AttritionReportDto` (+chart point, by-department, summary),
`RecruitmentReportDto` (+funnel, time-to-hire, source), `DepartmentCountDto`
(shared by headcount/overview), `GlobalSearchResultDto` (+4 hit DTOs),
`OverviewDto` (+KPIs, trend, per-day, birthday, anniversary, pending-leave,
activity, who's-out, holiday, recruitment-snapshot projections).

Cross-cutting impl rules from TS: tenant is session-resolved
(`ctx.tenant.id`), never client-supplied; tenant timezone drives "today",
14-day trend, celebrations. No `infrastructure` classes yet — no fake queries.

## Report library, builder and saved reports (issue #114)

The library is catalog-driven: `ReportCatalogServiceImpl` lists the fixed
reports that really exist, each with the parameters it honours
(`period`, `year`, `population` = department/location/employment type). The
frontend renders one shared parameter bar from that declaration, so a report
never shows a filter its backend ignores. Population filters are applied to
headcount, attrition, attendance and leave; payroll runs are tenant-wide and
recruitment rows are candidates, so those declare no population parameter.

The builder is an allowlist, not a SQL surface: `CustomReportServiceImpl`
owns the entity/field/operator/aggregate vocabulary (EMPLOYEE,
LEAVE_REQUEST, ATTENDANCE_RECORD, CANDIDATE), builds SQL only from
server-defined fragments and binds every user value as a JDBC parameter. The
tenant predicate is always the first argument, from `ReportTenant`.
Sensitive employee fields (salary, bank, PAN, ...) are deliberately not in
the allowlist.

| Method & path | Permission | Response |
|---|---|---|
| `GET /api/v1/tenant/reports/catalog` | `reports:read` | `ReportCatalogResponse` |
| `GET /api/v1/tenant/reports/builder/entities` | `reports:read` | `ReportBuilderMetadataResponse` |
| `POST /api/v1/tenant/reports/builder/run[?format=csv]` | `reports:read` | `CustomReportResultDto`, or `text/csv` attachment + `reports.exported` audit |
| `GET /api/v1/tenant/reports/saved` | `reports:read` | `SavedReportListResponse` |
| `POST /api/v1/tenant/reports/saved` | `reports:read` | `SavedReportRowDto` (201) |
| `PATCH /api/v1/tenant/reports/saved/{id}` | `reports:read` | `SavedReportRowDto` |
| `DELETE /api/v1/tenant/reports/saved/{id}` | `reports:read` | `SavedReportDeleteResponse` |
| `POST /api/v1/tenant/reports/saved/{id}/run` | `reports:read` | `CustomReportResultDto` |
| `GET /api/v1/tenant/reports/saved/{id}/export` | `reports:read` | `text/csv` attachment + `reports.exported` audit |

Saved reports (`saved_report`, V67, RLS by `tenant_id`) store a validated
definition, a name, role sharing and a pin flag. Visibility is creator,
shared role or owner; only the creator/owner may edit, delete or pin.
Sharing is by role code and custom-role users all carry `CUSTOM`, so
"Custom roles" means any custom role (there is no per-custom-role targeting
yet).

Privacy and export contract:
- grouped aggregates with fewer than 5 records are collapsed into one hidden
  row with a notice (`MIN_COHORT_SIZE`);
- results are capped at 5000 rows and flagged `truncated`; CSV export refuses
  a truncated result rather than exporting partial data;
- exports write `reports.exported` to the settings-owned `tenant_audit_log`
  (best-effort after a successful export), visible to `audit:read` admins in
  the reports Export audit tab and in Settings → Audit log.

Honest limits (not faked in the UI): scheduled delivery is **not**
implemented — there is no scheduler, no email delivery and no persisted
schedule; the Saved tab's Schedule dialog says so and offers a copyable deep
link plus pinning instead. PDF/Excel exports are still client-side only for
the fixed reports; the builder/saved exports are server CSV.

## Risks (cross-module aggregation = #1 extraction risk)

1. **No owned data, many owners.** 8+ modules' tables feed 3 endpoints. As a
   monolith port this is fine (shared DB/joins); as soon as any owner becomes a
   separate service/DB, every report breaks or needs its queries replaced.
   **Mitigation**: define read contracts per owner now (the TODO contracts
   above) and implement reports against them — start with employees and
   attendance/leave snapshots. For extraction: publish domain events
   (employee joined/exited, attendance recorded, leave decided, payroll run
   approved/paid, candidate stage changed) and maintain a reports read-model
   (CQRS projection) fed by those events; reports then read only their own
   projections. Search is the same problem in miniature (consider a search
   index fed by the same events).
2. **Permission/visibility leakage.** Overview and search embed other modules'
   visibility rules (audit summaries, leave reasons, document tiers,
   announcement audience, payroll totals). Copying the *rules* into reports
   drifts from the owners. Mitigation: owners should expose scoped read
   endpoints/queries that already apply their visibility; reports only compose.
   The payroll double-gate (`reports:read` + salary perm) must survive any
   refactor.
3. **Soft-delete / status semantics differ per report** (e.g. attendance report
   has no `deletedAt` filter; headcount counts by exitDate not status). These
   quirks are load-bearing for chart parity with the frontend — encode them in
   tests per report before reimplementing aggregations in SQL/JPA (TS does
   in-memory filtering over full tenant scans — fine at current scale, a perf
   cliff later; push aggregations into queries only with parity tests).
4. **CSV export parity**: per-report headers/rows/filenames differ (attendance
   exports by-employee rows, not the chart; recruitment exports funnel). The
   Java `exportReport` returns CSV text in the envelope for now — TODO:
   reproduce TS headers exactly and add the `reports.exported` audit write +
   `text/csv` attachment framing.
5. **Timezone/date-window drift**: overview "today"/trend/celebrations depend
   on tenant timezone + server-local week bounds for interviews. Pin these in
   the impl contract (inject a clock + tenant tz), or dashboards will shift by
   a day for non-UTC tenants.

## Uncertainties

- `perDay` exists in the TS overview response but not in the frontend
  `OverviewDTO` — included in `OverviewDto`; confirm frontend doesn't break on
  the extra field (it shouldn't) or drop it.
- Announcement owner module name in Java is assumed `communications` (TS
  `AnnouncementDTO` lives there); document owner assumed `documents`.
- Audit-log ownership in Java (platform-admin vs a dedicated audit module) is
  unresolved — `OverviewActivityDto` is a local projection until decided.
- No auth/tenant-context plumbing exists in the skeleton yet, so controllers
  pass no tenant/actor — service impls must resolve both from the security
  context when that lands.
