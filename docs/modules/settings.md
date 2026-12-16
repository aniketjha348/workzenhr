# settings module — TS → Java port

Java: `backend/src/main/java/com/workzenhr/settings/{api,application,domain,infrastructure}`
Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok. Service **interfaces only — no implementations** (by design for this phase).

## Source files (TS, read from `D:\hrms`, unmodified)

| TS file | Role |
|---|---|
| `src/modules/settings/api/settings/route.ts` | GET/PATCH `/api/v1/tenant/settings` |
| `src/modules/settings/api/audit-logs/route.ts` | GET `/api/v1/tenant/audit-logs` |
| `src/app/api/v1/tenant/settings/route.ts`, `.../audit-logs/route.ts` | thin stubs re-exporting the module routes (verified prefixes: `/api/v1/tenant/settings`, `/api/v1/tenant/audit-logs`) |
| `src/modules/settings/services/tenant-settings.service.server.ts` | `getTenantSettings` / `updateTenantSettings` (org profile + statutory upsert + `settings.updated` audit) |
| `src/modules/settings/services/audit-log.service.server.ts` | `listTenantAuditLogs` (search, newest first, page/total) |
| `src/modules/settings/validators/settings.schema.ts` | `SettingsPatchSchema`, `StatutoryProfilePatchSchema` (Zod constraints noted on the Java request records) |
| `src/modules/settings/validators/audit-log.schema.ts` | `AuditLogListQuerySchema` (search ≤120, page ≥1 default 1, pageSize 1–100 default 20) |
| `src/modules/settings/types.ts` (+ `index.ts`) | `TenantOrganizationDTO`, `TenantSettingsDTO`; `StatutoryProfileDTO` re-exported from payroll, not redefined |
| `src/modules/settings/ui/SettingsPage.tsx`, `ui/sections/OrganizationTab.tsx` | GET + PATCH `/api/v1/tenant/settings` |
| `src/modules/settings/ui/StatutoryProfileSection.tsx` | PATCH `/api/v1/tenant/settings` with `{ statutory }` only |
| `src/modules/settings/ui/sections/AuditTab.tsx` | GET `/api/v1/tenant/audit-logs?page=&pageSize=15&search=` |
| `prisma/schema.prisma` | models `Tenant` (l.70), `TenantStatutoryProfile` (l.110), `TenantAuditLog` (l.1608), `PlatformSetting` (l.229), `TenantRole` (l.301) |

There is **no TS `repositories/` layer** in this module — services call Prisma directly; the Java repositories below are the new equivalent.

## Models → entities (+ ownership skips)

Prisma ids here are `String @id @default(cuid())`, so entities use a plain `@Id String` (cuid is application-generated; JPA `@GeneratedValue` strategies do not apply). `DateTime → Instant`, `Int → Integer`, `Boolean → Boolean`. No Prisma `@@map` exists in the schema, so table names are the snake_case form of the model name (see Risks).

| Prisma model | Java entity | Table | Notes |
|---|---|---|---|
| `Tenant` | `TenantOrganization` | `tenant` | Settings-owned **slice** only: profile/branding/weekly-off/timezone/leave-year/tax-lock columns the settings service reads & writes (incl. `slug`/`status` for the DTO). Core-identity columns (`owner_name`, `owner_email`, `custom_domain`, `domain_verified`, `suspended_at`, `deleted_at`) intentionally unmapped — tenant/auth foundation owns them. `weeklyOffDays Int[] → Integer[]` (`integer[]`). |
| `TenantStatutoryProfile` | `TenantStatutoryProfile` | `tenant_statutory_profile` | One row per tenant (`tenant_id` unique). Settings is the only writer (statutory upsert); payroll only reads the DTO. |
| `TenantAuditLog` | `TenantAuditLog` | `tenant_audit_log` | Tenant audit viewer; `@Index(tenant_id, created_at)` mirrors Prisma. `metadata` JSON column mapped but not exposed in the DTO. |

### Ownership skips (no entity/service/controller in settings)

- **`TenantRole` (the "Role" model) → auth.** `src/app/api/v1/tenant/roles/route.ts` and `roles/[id]/route.ts` are stubs to `@/modules/auth/api/roles/*` (GET/POST, PATCH/DELETE; perm `roles:manage`). The Roles tab *UI* lives in `settings/ui`, but the backend is auth's. Settings must not duplicate `TenantRole` or the roles endpoints — handled by the auth module slice.
- **`PlatformSetting` → platformadmin.** Key/value platform settings hold `features`/`maintenance`, which settings' GET only *reads* via platformadmin's `getSettings()`. No entity here.
- **`PlatformAuditLog` → platformadmin.** Distinct from `TenantAuditLog`; not mapped here.
- There are no Prisma models literally named `Setting`, `AuditLog`, or `Role`.

## Endpoints

| Method & path | Java controller | Returns | Gate (TS) |
|---|---|---|---|
| `GET /api/v1/tenant/settings` | `TenantSettingsController.getTenantSettings` | `ApiResponse<TenantSettingsDto>` | any tenant context; `statutory` only for `settings:manage` (inside service) |
| `PATCH /api/v1/tenant/settings` | `TenantSettingsController.updateTenantSettings` | `ApiResponse<TenantSettingsUpdateDto>` (`{organization, statutory}`) | `settings:manage`; blocked in maintenance |
| `GET /api/v1/tenant/audit-logs?search=&page=&pageSize=` | `TenantAuditLogController.listTenantAuditLogs` | `ApiResponse<AuditLogListDto>` (`{rows,total,page,pageSize}`) | `audit:read` |

Not in settings (auth-owned, listed for completeness): `GET|POST /api/v1/tenant/roles`, `PATCH|DELETE /api/v1/tenant/roles/{id}`.

## Services (interfaces, in `application/`)

- **`TenantSettingsService`** — `getTenantSettings(TenantSettingsActorContext)` and `updateTenantSettings(ctx, SettingsPatchRequest)`. Port semantics for the impl phase: org fields update the `Tenant` row only when the patch carries tenant fields (statutory-only saves don't rewrite it); `weeklyOffDays` deduped/sorted (0–6); statutory upsert via `findByTenantId` + save; then a `settings.updated` tenant-audit row; `features`/`maintenance` come from platform settings (see TODOs). The TS service also received the loaded `Tenant` row in ctx — Java loads by `tenantId` instead.
- **`TenantAuditLogService`** — `listTenantAuditLogs(AuditLogActorContext, AuditLogListQuery)`: newest-first, optional case-insensitive search over summary/action/actorEmail, `{rows,total,page,pageSize}`.
- **DTO records** (one public type per file): `TenantOrganizationDto` (incl. `taxDeclarationLockDayMonth`, which TS attaches at runtime although its shared type predates the column), `TenantSettingsDto`, `TenantSettingsUpdateDto`, `MaintenanceDto`, `StatutoryProfileDto`, `AuditLogDto`, `AuditLogListDto`; requests `SettingsPatchRequest`, `StatutoryProfilePatchRequest`; contexts `TenantSettingsActorContext`, `AuditLogActorContext`; `AuditLogListQuery`.
- **Repositories** (`infrastructure/`): `TenantOrganizationRepository` (plain `JpaRepository`), `TenantStatutoryProfileRepository.findByTenantId`, `TenantAuditLogRepository` (`findByTenantId` + `searchByTenantId` JPQL, sort supplied via `Pageable`).

## Cross-module TODOs

1. **tenant/auth foundation context:** controllers currently read optional `X-Tenant-Id`/`X-Actor-*`/`X-Permissions` headers as a placeholder (documented in code). Replace with the session-bound tenant/actor context when it exists, and enforce the `settings:manage` / `audit:read` permission gates + maintenance gate there. The frontend sends no such headers (session cookie) — never trust them in production.
2. **platformadmin contract:** `features`/`maintenance` in `TenantSettingsDto` need a `common`-kernel contract (or foundation client) for platform settings; settings cannot import platformadmin.
3. **payroll DTO:** `StatutoryProfileDTO` is homed in payroll's TS types and re-exported by settings TS. The Java `StatutoryProfileDto` duplicates the shape in settings (import ban); move to `common` when a contract exists. Payroll's Form16 UI reads it via this GET endpoint, as do attendance/leave UIs reading `organization.weeklyOffDays`.
4. **auth roles surface:** `GET /tenant/roles` also returns `defaults` + `members` (TenantUser/Employee) — all auth-owned; settings UI consumes it but settings backend must not.
5. **audit writer:** TS writes audits through shared `writeTenantAudit` (`shared/middleware/api-audit.server.ts`, post-response, RLS-rebound, log-only on failure). The Java impl phase needs an equivalent writer (common/tenant) that persists `TenantAuditLog` rows (incl. `settings.updated` from PATCH).
6. **Tenant entity coordination:** if the tenant foundation later defines its own `Tenant` entity for the same table, merge/align with `TenantOrganization` to avoid two entities on one table (see Risks).

## Risks / uncertainties

- **No implementations yet:** controllers depend on service interfaces with no beans — the Spring context will not start until the impl phase provides them (intended for this phase; ArchUnit/compilation only).
- **Table-name mismatch:** Prisma tables are the quoted PascalCase model names (`"Tenant"`, `"TenantStatutoryProfile"`, `"TenantAuditLog"`); the snake_case names here require a DB rename/migration, otherwise `ddl-auto: validate` fails at boot.
- **Duplicate-table mapping:** `TenantOrganization` maps a subset of the `tenant` table — a second full-`Tenant` entity elsewhere risks identity/schema conflicts; needs the coordination in TODO 6.
- **Patch presence semantics:** TS distinguishes absent (no change) from explicit `null` (clear) for `industry`, `companySize`, `about`, `taxDeclarationLockDayMonth` and all statutory fields. Plain records/Jackson binders collapse both to `null` — the impl phase must use a presence-aware binder (e.g. `JsonNode`/optional wrapper) or that behaviour is lost.
- **cuid generation:** no JPA generation strategy; the impl phase must assign cuids before insert (as the Prisma client did), including for audit rows.
- **`integer[]` mapping** relies on the PostgreSQL dialect array handling; verify under `validate` against the real schema.
- **Header placeholder (above)** is spoofable until TODO 1 lands.
- `Instant` fields serialize as ISO-8601 strings via Jackson, matching the TS ISO strings the UI expects.
