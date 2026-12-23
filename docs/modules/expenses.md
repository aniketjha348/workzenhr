# Expenses module — TS → Java port

Java package: `com.workzenhr.expenses` (`api/`, `application/`, `domain/`, `infrastructure/`).
Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok. Service
implementations are intentionally **not** included — only contracts (controllers, service
interface, DTO records, entity, repository).

## Source files

Read from `D:\hrms` (read-only):

| TS source | Role |
|---|---|
| `src/modules/expenses/types.ts` | `ExpenseClaimDTO`, `ExpenseStats` |
| `src/modules/expenses/index.ts` | barrel exporting only the two types above |
| `src/modules/expenses/validators/expense-claim.schema.ts` | `ExpenseListQuerySchema`, `ExpenseCreateSchema`, `ExpenseActionSchema`, `EXPENSE_CATEGORIES`, calendar-date and ≤2dp-paise rules |
| `src/modules/expenses/services/expense-claim.service.server.ts` | barrel re-exporting the three service files below + DTO mapper |
| `src/modules/expenses/services/expense-claim-dto.server.ts` | `toExpenseClaimDTO`, `ExpenseActorContext` |
| `src/modules/expenses/services/expense-claim-list.service.server.ts` | `listExpenseClaims`, `getExpenseClaim` |
| `src/modules/expenses/services/expense-claim-create.service.server.ts` | `createExpenseClaim` (90-day window, approver notification, audit) |
| `src/modules/expenses/services/expense-claim-action.service.server.ts` | `applyExpenseClaimAction`, `deleteExpenseClaim` (state machine, self-approve block, notifications, audits) |
| `src/modules/expenses/repositories/expense-claim.repository.server.ts` | Prisma queries: paginated list/count/sum, find-by-id, guarded transition, guarded soft-delete |
| `src/modules/expenses/api/expenses/route.ts` | `GET`/`POST` handlers (tenant context, permission + maintenance gates, parsing) |
| `src/modules/expenses/api/expenses/[id]/route.ts` | `GET`/`PATCH`/`DELETE` handlers |
| `src/app/api/v1/tenant/expenses/route.ts`, `.../expenses/[id]/route.ts` | thin stubs re-exporting the module routes above |
| `src/modules/expenses/ui/*` (`ExpensesPage.tsx`, `use-claims-tab.ts`, `expenses-constants.ts`, `NewClaimDialog.tsx`, `ClaimDetailDialog.tsx`, `ClaimsTab.tsx`, `use-expense-columns.tsx`) | UI call sites; confirm the wire contract below |
| `src/modules/expenses/ui/*` (`ExpensePoliciesTab.tsx`, `ClaimTimeline.tsx`, `ReceiptPreview.tsx`, `ReimburseDialog.tsx`) | issue #115 additions: policy admin, status timeline, inline receipt, finance hand-off |
| `src/modules/expenses/services/*` (`expense-policy.ts`, `expense-timeline.ts`, `receipt.ts` + tests) | issue #115 pure helpers (policy warnings, timeline derivation, receipt preview classification) |
| `prisma/schema.prisma` (`model ExpenseClaim`, ~line 1418) | the only Prisma model owned by this module |

## Models → entities

One Prisma model maps to one entity: `ExpenseClaim` → `domain/ExpenseClaim.java`.
There is no `@@map` in Prisma, so `@Table(name = "expense_claim")` is the snake_case
derivation of the model name (see Risks). Indexes mirror `@@index([tenantId, status])`
and `@@index([tenantId, employeeId])`.

| Prisma `ExpenseClaim` | Java entity field | Notes |
|---|---|---|
| `id String @id @default(cuid())` | `String id` `@Id @GeneratedValue(UUID)` | cuid type preserved as `String`; generation caveat in Risks |
| `tenantId String` | `String tenantId` (`tenant_id`, not null) | every query is tenant-scoped |
| `employeeId String` + `employee Employee @relation` | `String employeeId` (`employee_id`, not null) | scalar FK only — Employee belongs to another module and is not imported; name/code are resolved cross-module (TODOs) |
| `title String` | `String title` | |
| `category String @default("OTHER")` | `String category = "OTHER"` | `TRAVEL \| LOCAL_TRAVEL \| FOOD \| STATIONERY \| TRAINING \| TEAM \| OTHER` |
| `expenseDate String` (`YYYY-MM-DD`) | `String expenseDate` (length 10) | stays a string, as in Prisma and the TS DTO |
| `amount Decimal @db.Decimal(14, 2)` | `BigDecimal amount` (precision 14, scale 2) | money |
| `description String?` | `String description` | max 500 enforced at the request DTO |
| `receiptName String?` | `String receiptName` | max 200 |
| `status String @default("DRAFT")` | `String status = "DRAFT"` | `DRAFT \| SUBMITTED \| APPROVED \| REJECTED \| REIMBURSED` |
| `approverEmail String?` | `String approverEmail` | set on approve/reject |
| `reviewNote String?` | `String reviewNote` | max 300 |
| `decidedAt DateTime?` | `Instant decidedAt` | set on approve/reject |
| `reimbursedAt DateTime?` | `Instant reimbursedAt` | set on reimburse |
| `createdAt DateTime @default(now())` | `Instant createdAt` | set in `@PrePersist` |
| `updatedAt DateTime @updatedAt` | `Instant updatedAt` | maintained in `@PrePersist`/`@PreUpdate` |
| `deletedAt DateTime?` | `Instant deletedAt` | soft delete; all repository queries filter it out |
| — (V68, issue #115) | `String receiptKey` (`receipt_key`, 512) | object-storage key of the uploaded receipt; `receiptName` stays the display name |
| — (V68) | `String receiptMime` (`receipt_mime`, 128) | sniffed media type (PDF/PNG/JPEG/WebP), never the client-claimed one |
| — (V68) | `Long receiptSize` (`receipt_size`) | stored byte size |
| — (V68) | `Instant submittedAt` (`submitted_at`) | first entry into the workflow (timeline) |
| — (V68) | `boolean includeInPayroll` (`include_in_payroll`, not null) | finance hand-off flag |
| — (V68) | `String payrollMonth` (`payroll_month`, 7) | `YYYY-MM` payroll month when included |

A second expenses-owned model arrived with issue #115: `domain/ExpensePolicy.java`
(`expense_policy`, repository `ExpensePolicyRepository`). One row per
(tenant, category) with nullable `monthly_limit`/`annual_limit` and a
`receipt_required` toggle; a missing row means "no limit, receipt optional".
Policies are tenant-wide: grade/role-scoped limits are **not** modelled because
the employee grade is only reachable through the employees module's
designation and no foundation port exposes it.

Repository: `infrastructure/ExpenseClaimRepository.java` (`JpaRepository<ExpenseClaim, String>`)
ports every TS repository function: tenant-scoped find-by-id (active only), paginated
list/count/sum queries (mine/all/status variants, sums via JPQL `coalesce(sum(amount), 0)`),
the status-guarded `transitionStatus` update, and the guarded `softDeleteDraft` update.

## Endpoints

Real paths are `/api/v1/tenant/expenses` and `/api/v1/tenant/expenses/{id}`
(`ui/expenses-constants.ts`: `EXPENSES_URL = "/api/v1/tenant/expenses"`).
Controller: `api/ExpenseClaimController.java`. All responses use
`com.workzenhr.common.ApiResponse<T>` (`ok(...)`).

| Method & path | TS route | Java method | Request | Response data | Gates in TS route | Service |
|---|---|---|---|---|---|---|
| `GET /api/v1/tenant/expenses` | `api/expenses/route.ts` `GET` | `listExpenseClaims` | query `scope=mine\|all`, `status`, `page`, `pageSize` → `ExpenseListQuery` | `ExpenseClaimListResponse { rows, total, page, pageSize, stats }` | any of `expenses:request` / `expenses:read_all` / `expenses:approve` (403 otherwise); `scope=all` needs read_all or approve, approve-only callers silently exclude others' DRAFTs | `listExpenseClaims` |
| `POST /api/v1/tenant/expenses` | `api/expenses/route.ts` `POST` | `createExpenseClaim` (201) | `CreateExpenseClaimRequest` (`ExpenseCreateSchema`) | `ExpenseClaimResponse { claim }` | `expenses:request`; maintenance gate (`expenses`); employee profile required | `createExpenseClaim` |
| `GET /api/v1/tenant/expenses/{id}` | `api/expenses/[id]/route.ts` `GET` | `getExpenseClaim` | path `id` | `ExpenseClaimResponse { claim }` | tenant context only; visibility decided in service (owner / read_all / approver-on-submitted-onwards) | `getExpenseClaim` |
| `PATCH /api/v1/tenant/expenses/{id}` | `api/expenses/[id]/route.ts` `PATCH` | `applyExpenseClaimAction` | `ExpenseClaimActionRequest` (`action=submit\|approve\|reject\|reimburse`, `reviewNote?`) | `ExpenseClaimResponse { claim }` | `expenses:request` for `submit`, else `expenses:approve`; maintenance gate | `applyExpenseClaimAction` |
| `DELETE /api/v1/tenant/expenses/{id}` | `api/expenses/[id]/route.ts` `DELETE` | `deleteExpenseClaim` | path `id` | `DeleteExpenseClaimResponse { ok: true }` | `expenses:request`; maintenance gate; service restricts to owner's DRAFTs | `deleteExpenseClaim` |
| `GET /api/v1/tenant/expenses/policies` | `ExpensePolicyController` | `listPolicies` | — | `ExpensePolicyListResponse { rows }` | any of `expenses:request` / `read_all` / `approve` | `ExpensePolicyServiceImpl` |
| `GET /api/v1/tenant/expenses/policies/check` | `ExpensePolicyController` | `checkPolicy` | query `category`, `amount` | `ExpensePolicyCheckResponse` (limits, committed spend, receipt rule) | any expense permission | `ExpensePolicyServiceImpl` |
| `PUT /api/v1/tenant/expenses/policies/{category}` | `ExpensePolicyController` | `upsertPolicy` | `ExpensePolicyUpsertRequest` | `ExpensePolicyDTO` | `expenses:approve` or `settings:manage` | `ExpensePolicyServiceImpl` |
| `POST /api/v1/tenant/expenses/{id}/receipt` | `ExpenseReceiptController` | `uploadReceipt` (multipart `file`) | ≤5 MB PDF/PNG/JPEG/WebP | `ExpenseClaimResponse { claim }` | `expenses:request`; owner + DRAFT/SUBMITTED/REJECTED in the service | `ExpenseReceiptServiceImpl` |
| `GET /api/v1/tenant/expenses/{id}/receipt` | `ExpenseReceiptController` | `downloadReceipt` | path `id` | raw bytes, `inline`, `nosniff`, private no-store | claim read rules (owner / read_all / approver) | `ExpenseReceiptServiceImpl` |

UI call sites confirming the contract: list + stats are both `GET` on this endpoint
(`use-claims-tab.ts` issues a `pageSize=1` GET just for `stats`); create is `POST` with
`amount` as a JSON number; actions are `PATCH { action, reviewNote? }`; delete is `DELETE`.
The category filter is client-side only (the API has no category parameter). The UI does
not call `GET /{id}` (detail dialogs render the row already in hand), but the route exists
for approvers notified of a claim and is ported anyway.

## Services

Java contract: `application/ExpenseClaimService.java` (interface only, no impl), with
`ExpenseActorContext` (port of the TS actor context: `tenantId`, `actorEmail`, `actorRole`,
`actorUserId`, nullable `employeeId`, `permissions`) passed to every method. DTO records,
one public type per file: `ExpenseClaimDTO`, `ExpenseStats`, `ExpenseClaimListResponse`,
`ExpenseClaimResponse`, `DeleteExpenseClaimResponse`, `CreateExpenseClaimRequest`,
`ExpenseClaimActionRequest`, `ExpenseListQuery`, `ExpenseActorContext`.

Behavior the future implementation must preserve (from the TS services):

- **List/get**: rows soft-delete-filtered, ordered `createdAt desc`; `mine` is always the
  caller's own claims (no employee profile → empty); workspace stats only for
  read-all/approve callers; get-by-id visibility = owner, `read_all`, or approver on
  non-DRAFT claims (404 before 403, so existence is checked first).
- **Create**: `expenseDate` within `[today-90d, today]` (422 `INVALID_EXPENSE_DATE`);
  `submit=false` → `DRAFT`, otherwise `SUBMITTED`; category defaults to `OTHER`; submitted
  claims notify `expenses:approve` holders (excluding the actor); tenant audit
  `expenses.created`.
- **Actions**: state machine `DRAFT → SUBMITTED → APPROVED/REJECTED → REIMBURSED`.
  Submit = owner-only + 90-day revalidation; approve/reject need `SUBMITTED`, reimburse
  needs `APPROVED` (409 `INVALID_TRANSITION` otherwise); self-decision block
  (403 `SELF_APPROVAL`) applies to approve/reject/reimburse; transitions use the
  status-guarded repository update and fail with 409 if the row changed meanwhile;
  submissions notify approvers, decisions notify the claim owner; tenant audit
  `expenses.submitted|approved|rejected|reimbursed`.
- **Delete**: owner-only, DRAFT-only (403 `NOT_DRAFT`), guarded soft-delete (a concurrent
  submit must not lose the claim); tenant audit `expenses.deleted`.
- **DTO mapping**: `employeeName` = `"first last".trim()`, `employeeCode` from the employee
  row (TS `toExpenseClaimDTO`); amounts are numbers in TS, `BigDecimal` here.

## Issue #115 -- expense depth (implemented vs deferred)

Implemented (backend + frontend, migration `V68__expense_policy_receipts_payroll.sql`; renumbered from V64 so it lands after the merged leave/performance/QA migrations):

- **Claim wizard** (`NewClaimDialog`): details → receipt → review. The category
  policy is queried inline (`GET /expenses/policies/check`) and over-limit
  amounts render a warning, never a block -- matching acceptance criterion 1
  ("warned at entry, not rejected at approval").
- **Policy admin** (`ExpensePoliciesTab`, approver-only tab): per-category
  monthly/annual limits + receipt-mandatory toggle, upserted through
  `PUT /expenses/policies/{category}`.
- **Receipt capture + inline preview**: uploads go through the foundation
  `ObjectStoragePort` (driven by the documents module) with magic-byte
  sniffing; approvers/finance read the bytes inline (`GET .../receipt`) in the
  claim detail and review dialogs.
- **Approval stage**: `ApprovalProgress` (the existing approvals chain view)
  is shown on the claim card next to the claim timeline.
- **Status timeline** (`ClaimTimeline`): submitted → approved → finance → paid,
  derived purely from the claim row (`submittedAt`, `decidedAt`,
  `reimbursedAt`); the approvals levels stay in
  `ApprovalProgress`.
- **Reimbursement confirm** (`ReimburseDialog`): marking a claim reimbursed
  records the payout. The former payroll-inclusion fields are rejected by the
  server (`includeInPayroll=true` -> 422) because no payroll code consumed
  them; historical rows keep their stored values read-only.
- **Bulk actions + filter chips** for approvers: row selection on SUBMITTED
  claims with bulk approve/reject (client-side fan-out over the existing PATCH,
  so each claim's chain and self-approval guard still apply) and status/
  category/employee filter chips (employee filter is server-side).
- **Tests**: `ExpensePolicyServiceImplTest`, `ExpenseReceiptServiceImplTest`,
  `ExpenseReceiptsTest`, extra `ExpenseClaimServiceImplTest` cases, and the
  frontend `expense-policy` / `expense-timeline` / `receipt` suites.

Deferred deliberately (documented, not faked):

- **Grade/role-scoped policy limits.** Policies are tenant-wide per category;
  the employee grade is not exposed by any foundation port yet.
- **A separate FINANCE_REVIEW status.** Finance review is the existing
  `reimburse` action (gated by `expenses:approve`) carrying the payroll
  hand-off; the status machine stays
  `DRAFT → SUBMITTED → APPROVED/REJECTED → REIMBURSED`.
- **Payroll run consumption of the inclusion flag -- removed in Phase 3.**
  Payroll never read the flag, so the reimburse action no longer offers or
  writes it (422 when requested). Payouts made outside the product are
  recorded by the reimbursement action itself.
- **Server-side over-limit enforcement.** Intentionally absent: limits warn.
- **A bulk API endpoint.** Bulk is a UI fan-out over per-claim PATCHes.

## Cross-module TODOs

Nothing here may import another business module. The implementation phase needs these
contracts (via `common`, per `docs/architecture/BACKEND_ARCHITECTURE.md`):

1. **Tenant/auth foundation** (`tenant`, `auth`): replace the controller's placeholder
   `X-Tenant-Id`/`X-Actor-*`/`X-Employee-Id`/`X-Permissions` headers with the server-derived
   tenant + session context, and re-apply the TS route permission gates and the
   `assertNotMaintenance` maintenance gate (`settings` module owns maintenance mode;
   `requireTenantContext`/`requireEmployeeId` live in auth).
2. **Employees module**: resolve `employeeName`/`employeeCode` for the DTO (TS joins
   `Employee` in every repository query) and validate the caller's employee profile on
   create. The entity keeps only the scalar `employeeId`.
3. **Notifications module**: TS calls `notifyPermissionHolders(permission =
   "expenses:approve", excludeUserId=actor, kind=INFO, link="#/app/expenses")` on
   create-as-submitted and on submit, looks up the owner's `TenantUser`
   (`db.tenantUser.findFirst({ tenantId, employeeId })`) and creates a direct
   `db.notification` on approve/reject/reimburse (`link="#/app/ess"`).
4. **Audit (settings/`writeTenantAudit`)**: actions `expenses.created`,
   `expenses.submitted|approved|rejected|reimbursed`, `expenses.deleted` with
   entityType `EXPENSE_CLAIM` and the same summaries/metadata.
5. **Error mapping**: TS throws `ApiError(status, code, message)` (403/404/409/422 with
   codes `FORBIDDEN`, `NOT_FOUND`, `INVALID_TRANSITION`, `INVALID_EXPENSE_DATE`,
   `SELF_APPROVAL`, `NOT_DRAFT`, `NO_EMPLOYEE_PROFILE`). `common.BusinessException(String)`
   carries no code/status, so the implementation phase needs a shared mapping/handling
   decision before these codes can be reproduced faithfully.

## Risks

- **Table name**: Prisma has no `@@map` for `ExpenseClaim` (Postgres table is the quoted
  model name). `@Table(name = "expense_claim")` follows the port's snake_case rule; the
  migration must create/rename accordingly or point JPA at the existing table, otherwise
  the app will query a non-existent table.
- **ID generation**: Prisma ids are cuids; JPA `GenerationType.UUID` generates UUID-shaped
  strings instead. Harmless for a fresh schema, wrong if rows must stay cuid-compatible —
  the implementation may need to assign ids itself (and keep the `String` type either way).
- **Actor context headers are spoofable** and the TS permission/maintenance gates are not
  yet enforced in the controller. This is stub wiring only; do not expose it before the
  auth/tenant foundation replaces it (see Cross-module TODOs).
- **Date/time representation**: `expenseDate` stays a `YYYY-MM-DD` string (calendar-date
  validity and the 90-day window are service checks, only the format is annotated);
  `createdAt`/`decidedAt`/`reimbursedAt` are `Instant` (JSON ISO-8601) where TS emits ISO
  strings — equivalent on the wire, but verify against the frontend parsers.
- **Money precision**: `@Digits(integer=7, fraction=2)` approximates the TS
  "at most 2 decimal places, never round" rule; the service should still re-check scale
  before persisting to `Decimal(14,2)`.
- **Guarded transition**: `transitionStatus` overwrites approver/review/decided/reimbursed
  columns, so the implementation must pass preserved values for submit/reimburse transitions
  (documented on the repository method) — passing nulls blindly would erase the decision data.
- **Stats semantics**: `all*` stats must stay `null` (not zero) for non-privileged callers,
  matching the optional TS fields the UI reads with `?? 0` fallbacks.
