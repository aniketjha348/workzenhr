# assets module — TS → Java port map

Java package root: `backend/src/main/java/com/workzenhr/assets`
(`api/`, `application/`, `domain/`, `infrastructure/`).
Source (read-only): `D:\hrms\src\modules\assets`.

## Source files read

- `src/modules/assets/types.ts` — `AssetDTO` shape.
- `src/modules/assets/index.ts` — barrel exporting only `AssetDTO`.
- `src/modules/assets/api/assets/route.ts` — GET (list, `assets:read`), POST (create, `assets:manage`, 201).
- `src/modules/assets/api/assets/[id]/route.ts` — PATCH (edit/retire), DELETE (soft delete).
- `src/modules/assets/api/assets/[id]/allocate/route.ts` — POST allocate (201).
- `src/modules/assets/api/assets/[id]/return/route.ts` — POST return.
- `src/modules/assets/services/asset.service.server.ts` — re-export entry point.
- `src/modules/assets/services/asset-crud.service.server.ts` — `listAssets`, `createAsset`, `patchAsset`, `deleteAsset`.
- `src/modules/assets/services/asset-allocation.service.server.ts` — `allocateAsset`, `returnAsset`.
- `src/modules/assets/services/asset-dto.server.ts` — `AssetActorContext`, `assetDTO()` mapper.
- `src/modules/assets/repositories/asset.repository.server.ts` — Prisma queries (list filters, duplicate-serial check, guarded writes, open-assignment lookups).
- `src/modules/assets/validators/asset.schema.ts` — Zod schemas: `AssetListQuerySchema`, `AssetCreateSchema`, `AssetPatchSchema`, `AssetAllocateSchema`, `AssetReturnSchema`; `ASSET_CATEGORIES`.
- `src/modules/assets/ui/asset-constants.ts` — `ASSETS_URL = "/api/v1/tenant/assets"`; call sites in `AssetsPage.tsx`, `AssetFormDialog.tsx`, `AllocateDialog.tsx`, `ReturnDialog.tsx` confirm GET/POST/PATCH/DELETE + `/allocate` + `/return`.
- `src/app/api/v1/tenant/assets/**` — thin stubs re-exporting the module routes above (verified: `route.ts`, `[id]/route.ts`, `[id]/allocate/route.ts`, `[id]/return/route.ts`).
- `prisma/schema.prisma` — `model Asset` (line 1369), `model AssetAssignment` (line 1397).

## Prisma models → Java entities

| Prisma model | Java entity | Table | Notes |
|---|---|---|---|
| `Asset` | `domain/Asset.java` | `asset` (no `@@map` → snake_case) | `id` String cuid → String `@GeneratedValue(UUID)`; `tenantId` → `tenant_id`; `category`/`status` String comment-enums → `@Enumerated(STRING)` enums `AssetCategory`/`AssetStatus`; `purchaseDate` String `YYYY-MM-DD` → `LocalDate`; `value` `Decimal(14,2)?` → `BigDecimal(14,2)`; `createdAt`/`updatedAt`/`deletedAt` → `LocalDateTime` (soft delete). Indexes mirror `@@index([tenantId,status])`, `@@index([tenantId,serialNumber])`. |
| `AssetAssignment` | `domain/AssetAssignment.java` | `asset_assignment` (no `@@map` → snake_case) | `id` String cuid; `tenantId`; scalar FKs `assetId`, `employeeId` (relations intentionally not mapped — `employee` is cross-module); `assignedAt`/`returnedAt` → `LocalDateTime`; `returnCondition` String? → `@Enumerated(STRING)` `AssetReturnCondition`; `note`. No `createdAt`/`updatedAt`/`deletedAt` in Prisma — none invented. Indexes mirror `@@index([tenantId,employeeId])`, `@@index([tenantId,assetId])`. |
| (comment enum) | `domain/AssetCategory.java` | — | LAPTOP, MONITOR, PHONE, FURNITURE, ACCESSORY, SOFTWARE, OTHER. |
| (comment enum) | `domain/AssetStatus.java` | — | AVAILABLE, ASSIGNED, RETIRED. |
| (comment enum) | `domain/AssetReturnCondition.java` | — | GOOD, DAMAGED, LOST. |

Repositories (`infrastructure/`): `AssetRepository extends JpaRepository<Asset, String>`,
`AssetAssignmentRepository extends JpaRepository<AssetAssignment, String>` — plain
interfaces only; tenant/soft-delete/guarded queries are for the service implementation.

## Endpoints

Base path (real frontend path): `/api/v1/tenant/assets` — `api/AssetController.java`, 6 methods.

| Verb + path | TS route | Java method | Returns (`ApiResponse<…>`) |
|---|---|---|---|
| GET `/api/v1/tenant/assets` | `api/assets/route.ts` GET | `AssetController.listAssets` | `AssetListResponse` (`rows,total,page,pageSize`) |
| POST `/api/v1/tenant/assets` (201) | `api/assets/route.ts` POST | `AssetController.createAsset` | `SingleAssetResponse` (`{asset}`) |
| PATCH `/api/v1/tenant/assets/{id}` | `api/assets/[id]/route.ts` PATCH | `AssetController.patchAsset` | `SingleAssetResponse` |
| DELETE `/api/v1/tenant/assets/{id}` | `api/assets/[id]/route.ts` DELETE | `AssetController.deleteAsset` | `AssetDeleteResponse` (`{ok:true}`) |
| POST `/api/v1/tenant/assets/{id}/allocate` (201) | `api/assets/[id]/allocate/route.ts` POST | `AssetController.allocateAsset` | `SingleAssetResponse` |
| POST `/api/v1/tenant/assets/{id}/return` | `api/assets/[id]/return/route.ts` POST | `AssetController.returnAsset` | `SingleAssetResponse` |

`{id}` is a String path variable (Prisma cuid). Query params on GET:
`status`, `category`, `q`, `page`, `pageSize` (mirrors `AssetListQuerySchema`).
The TS wrappers `{asset}` / `{ok:true}` are preserved via `SingleAssetResponse` /
`AssetDeleteResponse` so the wire shape matches the TS routes exactly.

## Service interfaces + DTOs

One interface for the single aggregate entry point (TS `asset.service.server.ts`
re-exports crud + allocation functions; `AssetAssignment` has no routes of its own):

`application/AssetService.java`:

| Method | TS source | Signature (Java) |
|---|---|---|
| `listAssets` | `asset-crud.service.server.ts` | `AssetListResponse listAssets(AssetActorContext ctx, AssetListQuery query)` |
| `createAsset` | `asset-crud.service.server.ts` | `AssetDTO createAsset(AssetActorContext ctx, AssetCreateRequest request)` |
| `patchAsset` | `asset-crud.service.server.ts` | `AssetDTO patchAsset(AssetActorContext ctx, String id, AssetPatchRequest request)` |
| `deleteAsset` | `asset-crud.service.server.ts` | `void deleteAsset(AssetActorContext ctx, String id)` |
| `allocateAsset` | `asset-allocation.service.server.ts` | `AssetDTO allocateAsset(AssetActorContext ctx, String id, AssetAllocateRequest request)` |
| `returnAsset` | `asset-allocation.service.server.ts` | `AssetDTO returnAsset(AssetActorContext ctx, String id, AssetReturnRequest request)` |

DTO records (one public type per file, all in `application/`):

- `AssetActorContext(tenantId, actorEmail, actorRole)` — mirrors TS `AssetActorContext`.
- `AssetDTO` — mirrors TS `AssetDTO` field-for-field; `category`/`status` are the
  domain enums (Jackson serializes them to the same strings TS sends);
  `purchaseDate`/`assignedAt` stay ISO strings; `assignmentCount` is `Long`.
- `AssetListQuery(status, category, q, page, pageSize)` — mirrors `AssetListQuery`.
- `AssetListResponse(rows, total, page, pageSize)` — mirrors TS list return.
- `AssetCreateRequest` — mirrors `AssetCreateInput`/`AssetCreateSchema`; Bean
  Validation constraints copied from the Zod limits (name ≤120 required, serial ≤80,
  make/model ≤60, notes ≤300, value `Decimal(14,2)` via `@Digits(integer=12, fraction=2)`).
- `AssetPatchRequest` — mirrors `AssetPatchInput`/`AssetPatchSchema` (partial;
  `status` only meaningful as RETIRE).
- `AssetAllocateRequest(employeeId, note)` — mirrors `AssetAllocateInput`.
- `AssetReturnRequest(condition, note)` — mirrors `AssetReturnInput`.
- `SingleAssetResponse(asset)`, `AssetDeleteResponse(ok)` — TS route wrappers.

`AssetServiceImpl` (Wave F) implements all six operations. Mirrored TS rules: tenant-scoped
reads that hide `deletedAt` rows; case-insensitive `q` over name/serial/make/model (lower-LIKE);
newest first; serial unique per tenant among live assets (409); category default LAPTOP and status
AVAILABLE; PATCH treats an absent field as unchanged and an empty string as clear-to-null, with
`status` accepted only as RETIRE on an AVAILABLE asset; DELETE is a soft delete blocked while an
assignment is open; allocate is a guarded `AVAILABLE -> ASSIGNED` flip plus a new open assignment;
return closes the open assignment (`returnedAt IS NULL` guard) and re-opens on GOOD / retires on
DAMAGED or LOST. Every state change is a status-guarded repository write, so a lost race is a 409
CONFLICT, never an overwrite. Pagination defaults `page=1`, `pageSize=20`, capped at 100 (the TS
schema limits, applied here because the Java query record leaves them nullable).

Live verification (Wave F, PostgreSQL 16 with the V1 baseline): POST 201, duplicate serial 409
CONFLICT, allocate 201 (`status=ASSIGNED`, `assignedToEmployeeId` set, `assignmentCount=1`), return
GOOD 200 back to `AVAILABLE`.

Deferred (cross-module, documented — not faked): the employees lookup in allocate (TS 404 for an
unknown employee and 409 for an EXITED one) and `assignedToName` (stays `null`, never fabricated),
employee notifications, tenant audit writes, and the RLS transaction wrapper. Serial uniqueness is
the service check only — the TS partial unique index `(tenant_id, serial_number) WHERE deleted_at IS
NULL` has no Java equivalent yet (V2 hardening item).

## Cross-module needs (TODO — deliberately NOT imported)

- **Auth / tenant context** (auth + tenant/tenantworkspace modules): TS routes call
  `requireTenantContext({permission: "assets:read"})` /
  `requireTenantContext({permission: "assets:manage"})`, plus
  `assertNotMaintenance(ctx, "assets")`. Java TODO: resolve tenant + actor +
  permissions from the security context and enforce `assets:read`/`assets:manage`
  + the maintenance gate. The controller currently reads `X-Tenant-Id` /
  `X-Actor-Email` / `X-Actor-Role` headers as a placeholder — replace before go-live.
- **Employees**: `allocateAsset` looks up the employee in-tenant
  (`db.employee.findFirst`, 404 if absent, 409 if `employmentStatus == "EXITED"`),
  and `assetDTO` needs the holder's name. TODO: employees-module lookup/contract.
- **Notifications**: allocate/return create a `notification` for the employee's
  tenant user (find `TenantUser` by `tenantId`+`employeeId`). TODO:
  notifications-module contract.
- **Tenant audit**: every mutation calls `writeTenantAudit`
  (`assets.created/updated/retired/deleted/allocated/returned`). TODO: audit contract.
- **RLS transactions**: allocate/return run in `withRlsTransaction` and rely on
  guarded `updateMany` flips + a migration-only partial unique index on open
  assignments. TODO: tenant/RLS + transaction wiring in the implementation.

## Porting risks / TODOs

- **ID generation**: Prisma uses cuid strings; entities use
  `@GeneratedValue(strategy = UUID)` on String ids (column length 36). Decide at
  integration whether UUIDs are acceptable or a cuid generator is needed; any
  pre-existing cuid data must keep fitting (`asset_id`/`employee_id` are length 64).
- **Free-string columns → enums**: `category`, `status`, `returnCondition` are plain
  `String` in Prisma with comment-documented values. Java enums are stricter; legacy
  rows with unexpected values would fail to load. Validate data before rollout.
- **`purchaseDate`**: Prisma/TS use a `YYYY-MM-DD` string with a strict calendar-date
  Zod check. The entity maps it to `LocalDate`; the DTO/request keep the string.
  The implementation must do strict `YYYY-MM-DD` parsing (reject e.g. `2026-02-30`),
  and Bean Validation currently does not check the format.
- **Partial-update semantics**: `AssetPatchRequest` cannot distinguish "absent" from
  explicit `null` in a record. TS treats absent as unchanged and empty string as
  clear-to-null for `make`/`model`/`notes`/`serialNumber`/`purchaseDate` (and
  `value: null` clears). The implementation must define this mapping explicitly.
- **Soft delete**: queries must always filter `deletedAt IS NULL` (list, find,
  duplicate-serial check, guarded writes) — no `@Where` is applied; keep it in the
  implementation/repository queries. `AssetAssignment` has no soft delete in Prisma.
- **Serial uniqueness**: enforced in TS by an explicit query + a migration-only
  PARTIAL unique index `(tenantId, serialNumber) WHERE deletedAt IS NULL`
  (`20261208123000_asset_serial_unique`) — Prisma `@@unique` must NOT be added.
  Java TODO: recreate the partial index in DDL and keep the explicit check (409).
- **Concurrency guards**: allocate flips `AVAILABLE → ASSIGNED` with a status-guarded
  update inside the transaction; return closes the assignment with a
  `returnedAt IS NULL`-guarded update; PATCH-retire and soft-delete use guarded
  `updateMany`. The Java implementation needs equivalent atomic guarded updates
  (not check-then-save) to preserve the 409 race behavior. `BusinessException`
  replaces TS `ApiError(status, code, message)` — HTTP status/code mapping is a
  shared-kernel TODO.
- **Search semantics**: TS list `q` uses SQLite case-insensitive `contains` on
  name/serialNumber/make/model. On PostgreSQL this needs `ILIKE`/lower() —
  do not port as case-sensitive `LIKE`.
- **Derived DTO fields**: `assignedToEmployeeId/Name`, `assignedAt`,
  `assignmentCount` come from the assignment history (open assignment =
  `returnedAt IS NULL`). The scalar-only entity mapping means the implementation
  must query `AssetAssignment` by `assetId` to build `AssetDTO`.
- **Money precision**: `value` is `Decimal(14,2)`; TS rejects >2 decimal places
  rather than rounding. `@Digits(integer=12, fraction=2)` approximates this;
  confirm `>= 0` (`z.number().min(0)`) is also enforced in the implementation.
- **Timestamps**: `createdAt`/`updatedAt`/`assignedAt` are set by JPA lifecycle
  callbacks (`@PrePersist`/`@PreUpdate`) in the entities; confirm timezone handling
  (TS stores UTC `DateTime`) at integration.
- **Uncertainty**: whether `AssetAssignment` should later become a mapped
  `@ManyToOne` association to `Asset` (same module) — currently scalar `assetId`
  only, matching the "simple field types" porting rule.
