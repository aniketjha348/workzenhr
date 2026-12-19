# documents module (Java port)

Port of `D:\hrms\src\modules\documents` (+ letters) to Spring Boot.
Java package: `com.workzenhr.documents` (`api/` `application/` `domain/` `infrastructure/`).
Stack: Java 25, Spring Boot 3.5.16, `jakarta.*`, Spring Data JPA, no Lombok.
Document, letter-template and letter-request services are implemented
(`application/*ServiceImpl`), backed by the local/S3 storage drivers.

## Source files

| Area | TS source (read-only, `D:\hrms`) |
|---|---|
| Routes (real paths) | `src/app/api/v1/tenant/documents/**`, `src/app/api/v1/tenant/letters/**` — thin stubs re-exporting `src/modules/documents/api/**` |
| Route handlers | `src/modules/documents/api/documents/route.ts`, `[id]/route.ts`, `[id]/download/route.ts`, `[id]/access-logs/route.ts`, `media-sniff.ts`; `api/letters/templates/route.ts`, `templates/[id]/route.ts`, `requests/route.ts`, `requests/[id]/route.ts` |
| Services | `services/document{,-query,-manage,-access,-dto}.service.server.ts`, `letter{,-template,-request,-issue,-dto}.service.server.ts` |
| Repositories | `repositories/document.repository.server.ts`, `letter.repository.server.ts` |
| Validators | `validators/document.schema.ts`, `letter.schema.ts` (zod → DTO records, constraints noted in Javadoc) |
| Types | `types.ts` (`DocumentDTO`, `LetterTemplateDTO`, `LetterRequestDTO`) |
| Prisma | `prisma/schema.prisma`: `DocumentFile`, `DocumentAccessLog`, `LetterTemplate`, `LetterRequest` |
| UI call sites | `ui/DocumentsPage.tsx`, `DocumentCard.tsx` (download/delete), `UploadDialog.tsx` (multipart POST), `ui/letters/*` (templates + requests tabs/dialogs) |
| Storage | `src/infrastructure/storage/storage-drivers.server.ts` (`StorageDriver`: local + S3) |

## Models → entities

Prisma has **no `@@map`** for these models, so `@Table` names use the snake_case form
(`document_file`, `document_access_log`, `letter_template`, `letter_request`) — see Risks.
All ids are Prisma `String @id @default(cuid())` → Java `String` with
`@GeneratedValue(strategy = GenerationType.UUID)` (cuid caveat in Risks).
Status/kind/category/visibility stay plain `String` (Prisma `String` + comment enums), not Java enums.

| Prisma model | Entity (`domain/`) | Notes |
|---|---|---|
| `DocumentFile` | `Document` | `tenantId`; `employeeId?` scalar (employees module); `category` default `OTHER`; `visibility` default `ALL` (Prisma) — upload schema defaults `HR`; `sizeBytes Int` → `Integer`; `expiresAt String?` kept as `String` (YYYY-MM-DD); `deletedAt` soft delete; indexes `(tenantId,category)`, `(tenantId,employeeId)` |
| `DocumentAccessLog` | `DocumentAccessLog` | append-only; `action` default `DOWNLOAD`; `userId` = TenantUser id (auth); index `(tenantId,documentId,createdAt)` |
| `LetterTemplate` | `LetterTemplate` | `kind` default `EXPERIENCE`; `body TEXT` with `{{placeholders}}`; `requiresApproval`/`active` default true; `deletedAt`. Tenant+name uniqueness is a **partial** unique index `WHERE deletedAt IS NULL` in Prisma (migration-only) — deliberately not a JPA unique constraint |
| `LetterRequest` | `LetterRequest` | `status` default `PENDING`; `employeeId`/`templateId` scalars (no cross-module JPA relations); `@@unique([tenantId, serialNumber])`; indexes `(tenantId,status)`, `(tenantId,employeeId)`; no `deletedAt` |

## Endpoints

Real paths preserved. All return `ApiResponse<T>` (`com.workzenhr.common`); `data` mirrors the TS
`ok({...})` payload shape (e.g. `{ rows, total, page, pageSize }`, `{ document }` → the DTO itself
inside the envelope — see Uncertainties).

| Method & path | TS route | Permission (enforced in TS route) | Java controller | Returns |
|---|---|---|---|---|
| `GET /api/v1/tenant/documents` | documents GET | tenant member (visibility-filtered) | `DocumentController.list` | `ApiResponse<DocumentListResponse>` |
| `POST /api/v1/tenant/documents` | documents POST (multipart, 201) | `documents:write` + maintenance gate | `DocumentController.upload` | `ApiResponse<DocumentDTO>` |
| `DELETE /api/v1/tenant/documents/{id}` | documents/[id] DELETE | `documents:write` + maintenance | `DocumentController.delete` | `ApiResponse<Boolean>` (TS `{ ok: true }`) |
| `GET /api/v1/tenant/documents/{id}/download` | documents/[id]/download GET | visibility predicate | `DocumentController.download` | `ApiResponse<String>` presigned URL — **TODO streaming** (below) |
| `GET /api/v1/tenant/documents/{id}/access-logs` | documents/[id]/access-logs GET | `documents:write` or `documents:read_all` + visibility | `DocumentController.accessLogs` | `ApiResponse<DocumentAccessLogListResponse>` (latest 50) |
| `GET /api/v1/tenant/letters/templates` | letters/templates GET | tenant member (non-managers: active only) | `LetterTemplateController.list` | `ApiResponse<LetterTemplateListResponse>` |
| `POST /api/v1/tenant/letters/templates` | letters/templates POST (201) | `letters:manage` + maintenance | `LetterTemplateController.create` | `ApiResponse<LetterTemplateDTO>` |
| `PATCH /api/v1/tenant/letters/templates/{id}` | letters/templates/[id] PATCH | `letters:manage` + maintenance | `LetterTemplateController.patch` | `ApiResponse<LetterTemplateDTO>` |
| `DELETE /api/v1/tenant/letters/templates/{id}` | letters/templates/[id] DELETE | `letters:manage` + maintenance | `LetterTemplateController.delete` | `ApiResponse<Boolean>` |
| `GET /api/v1/tenant/letters/requests` | letters/requests GET | scope mine default; `all` needs `letters:manage` | `LetterRequestController.list` | `ApiResponse<LetterRequestListResponse>` |
| `POST /api/v1/tenant/letters/requests` | letters/requests POST (201) | `letters:request` + employee profile + maintenance | `LetterRequestController.create` | `ApiResponse<LetterRequestDTO>` |
| `GET /api/v1/tenant/letters/requests/{id}` | letters/requests/[id] GET | requester or `letters:manage` | `LetterRequestController.get` | `ApiResponse<LetterRequestDTO>` |
| `PATCH /api/v1/tenant/letters/requests/{id}` | letters/requests/[id] PATCH | `letters:manage` + maintenance; body `action: approve\|reject\|issue` | `LetterRequestController.act` | `ApiResponse<LetterRequestDTO>` |

Validation defaults ported from zod/TS services: document list page 1 / pageSize 24 (max 100),
letter-request list page 1 / pageSize 20 (max 100), upload max 5 MB, template body 10..8000 with a
`{{placeholder}}`, request note/reviewNote max 300. These belong to the service implementations
(constraints documented on the DTO records); the controllers only do multipart/shape plumbing.

## Services (application/, interfaces only)

- `DocumentService` — `listDocuments` (visibility tiers pushed into SQL; search also matches linked
  employee names; `expiring=1` = expires within 45 days), `uploadDocument` (magic-byte media sniff —
  PDF/PNG/JPEG signatures, ZIP→DOCX/XLSX, OLE→DOC/XLS, verifiable UTF-8 text; claimed type never
  trusted alone; orphan object cleanup if the row insert fails; tenant audit `document.uploaded`),
  `deleteDocument` (soft delete + best-effort storage purge + audit), `downloadDocument`
  (visibility check via `canAccessDocument` tiers ALL/HR/PAYROLL/MANAGERS + own-documents; best-effort
  access-log write), `listDocumentAccessLogs` (management perm + visibility, latest 50).
- `DocumentStorageService` — storage abstraction ported from TS `StorageDriver`:
  `put` / `get` / `delete` / `presignDownloadUrl` / `generateKey` (tenant-prefixed
  `{tenantId}/{uuid}-{safeName}` keys; implementations must reject path traversal).
  **No implementation in this port** (no S3 code).
- `LetterTemplateService` — list/create/patch/delete templates; duplicate-name conflict (partial
  unique index), delete refused with `TEMPLATE_IN_USE` while requests reference the template.
- `LetterRequestService` — list (mine/all scoping), create (active template only, always PENDING),
  get (requester or manager), `actOnLetterRequest` — approve/reject from PENDING via guarded
  transition; issue renders `{{placeholders}}` (employeeName/Code, designation, department,
  joining/exit dates, managerName, companyName, date, salaryMonthly `₹…`, serialNumber) into an
  immutable snapshot, assigns per-year serial `LTR-YYYY-0001` (retry on unique conflict),
  requires APPROVED first when the template `requiresApproval`, notifies the employee, audits.

Repositories (`infrastructure/`): `DocumentRepository`, `DocumentAccessLogRepository`,
`LetterTemplateRepository`, `LetterRequestRepository` (incl. the two guarded status-transition
`@Modifying` queries mirroring TS `updateMany` where-clauses).

## Cross-module TODOs

- **Auth / tenant-context** (`modules/auth`): TS routes call `requireTenantContext({permission})`,
  `assertNotMaintenance(ctx, "documents"|"letters")`, `requireEmployeeId(ctx)`. The Java controllers
  currently populate `DocumentActorContext`/`LetterActorContext` from `X-Tenant-Id`, `X-User-Id`,
  `X-Actor-Email`, `X-Actor-Role`, `X-Tenant-Name`, `X-Permissions` (comma-separated), `X-Employee-Id`
  headers as a placeholder. Replace with the real principal; re-apply per-route permission +
  maintenance gates (`documents:write`, `documents:read_all`, `letters:manage`, `letters:request`)
  and the visibility permission sets (`employees:write`, `org:write`, `payroll:read_all`,
  `employees:read_salary`, `attendance:read_all`, `leave:approve`, `performance:read_all`).
- **Employees module**: employee existence/name lookups on upload/list (`employeeName`), and at letter
  issue: designation, department, manager, joining/exit dates, `employeeCode`, `salaryMonthly`.
  No import allowed from this module — resolve via the employees module's contract when it lands.
- **Notifications module**: on issue, TS creates a `Notification` (`kind INFO`, link `#/app/letters`)
  for the employee's tenant user.
- **Audit** (`writeTenantAudit`): `document.uploaded/deleted`, `letters.template.created/updated/deleted`,
  `letters.request.created/approved/rejected`, `letters.issued` — wire to the audit module.
- **Payroll module** (indirect): `InvestmentProof.documentId → DocumentFile` (payroll/tax proofs)
  references documents; not used by these routes.
- **Client IP**: download access log uses `X-Forwarded-For` first hop (TS `clientIp(req)`).

## Lifecycle additions (issue #116, V66)

Document lifecycle UI depth: versions, expiry, e-sign status, ESS vault, category
taxonomy and a tenant-wide access trail. All endpoints live under the existing
`/api/v1/tenant/documents` or `/api/v1/tenant/letters/requests` prefixes
(`DocumentLifecycleController`, `LetterSignatureController`).

| Method & path | Permission | Behaviour |
|---|---|---|
| `GET /documents/categories` | tenant member | Taxonomy (`value`, `label`, `retentionMonths`, `requiresExpiry`, `description`). Retention is informational until a retention job lands. |
| `POST /documents/{id}/versions` | `documents:write` | Multipart re-upload. Stores the new object, appends version N+1 with uploader/note, moves the register pointer. Previous versions are kept. |
| `GET /documents/{id}/versions` | document visibility | Newest first, `current` flags the pointer. |
| `GET /documents/{id}/versions/{vid}/download` | document visibility | Streams/redirects one preserved version and logs `DOWNLOAD_VERSION` with `document_version_id`. |
| `GET /documents/expiring?days=60` | tenant member | Bucketed worklist: EXPIRED / DUE_7 / DUE_30 / DUE_60 (default 60 days, max 500 rows per call). |
| `POST /documents/expiry-reminders` | `documents:write` | In-app reminder per soon-expiring document to its linked employee (`EmployeeNotificationPort`); unlinked documents are reported as skipped. Not de-duplicated yet. |
| `GET /documents/access-logs` | `documents:write` or `documents:read_all` | Tenant-wide append-only trail with `documentId`/`action`/`actor` filters and pagination. |
| `GET /documents/mine` | tenant member (own employee) | ESS vault: own documents, own letter requests, envelopes attached to either. |
| `POST /documents/signature-requests` | subject-specific (below) | Sends an envelope for `DOCUMENT` (`documents:write`), `LETTER_REQUEST` (`letters:manage`, letter must be ISSUED) or `OFFER` (`lifecycle:manage`, offer must exist). Signers 1..10 with unique emails. One open envelope per subject. |
| `GET /documents/signature-requests?subjectType=&subjectId=` | subject-specific read | Envelope history for one subject. |
| `GET /documents/signature-requests/{sid}` | subject-specific read | One envelope with signers. |
| `PATCH /documents/signature-requests/{sid}` | subject-specific manage | `SIGN` (next pending signer, or `signerEmail`), `DECLINE`, `VOID`. All signers signed → `SIGNED`; decline → `DECLINED`; void → `VOIDED`. |
| `POST /documents/signature-requests/{sid}/signed-copy` | subject-specific manage | Multipart returned signed PDF; stored as a new register document and linked via `signedDocumentId`. |
| `GET /letters/requests/{id}/signature` | requester or `letters:manage` | Latest envelope for the letter (also enriched into `LetterRequestDTO.signature*`). |
| `POST /letters/requests/{id}/signature` | `letters:manage` | Convenience send for an ISSUED letter. |

E-sign is provider-agnostic: `ESignatureProvider` is the adapter port and the
manual provider only mints an envelope id (`MANUAL-XXXXXXXX`). Real provider
delivery/webhooks (DocuSign/Adobe/Zoho Sign), reminder scheduling and retention
enforcement are future work and are deliberately not faked. Offer envelopes are
mirrored onto `offer_letter.esign_*` through `platform.tenant.OfferEsignPort`
(lifecycle adapter), so the offer record shows status, envelope id and the
signed-PDF document id without a cross-module import.

Versioning note: `document_file` is the pointer (latest metadata) and
`document_version` is the immutable chain; initial uploads write version 1, so
old rows migrated with `current_version = 1` still have a coherent pointer.
Concurrent re-uploads surface `VERSION_CONFLICT` (409) from the unique
`(document_id, version_number)` constraint rather than overwriting.

## Risks

- **Storage drivers / presigned URLs**: TS supports two drivers — `local` (filesystem under
  `STORAGE_LOCAL_ROOT`, default `<cwd>/storage`; `signedUrl` returns `""` and routes stream bytes)
  and `s3` (S3-compatible, SSE/AES256-or-KMS, path-style/endpoint options, presigned GET with TTL
  clamped 60..3600s, default 300s, keys must be traversal-safe). This port defines only the
  `DocumentStorageService` interface. Integrator must implement driver selection (env
  `STORAGE_DRIVER`, `S3_BUCKET`, `S3_REGION`/`AWS_REGION`, `S3_ENDPOINT`, `S3_ACCESS_KEY_ID`,
  `S3_SSE*`, …), add the AWS SDK dependency (not in `pom.xml` today), and decide the download shape:
  **streaming bytes through the API** (TS: `Content-Disposition: attachment`, `nosniff`,
  `CSP: sandbox`, `Cache-Control: private, no-store`) vs **presigned-URL redirect**. Until then
  `GET /documents/{id}/download` returns `ApiResponse<String>` with the presigned URL (TODO in
  `DocumentController.download`) — `api.download(...)` in the copied frontend expects a blob, so
  the frontend contract changes either way and must be reconciled at integration.
- **Table naming**: Prisma schema has no `@@map`, so existing Postgres tables are literally
  `DocumentFile`, `DocumentAccessLog`, `LetterTemplate`, `LetterRequest` (quoted, case-sensitive).
  Entities here use snake_case table names per porting convention — the integrator must add a
  migration renaming tables (plus column names `tenantId`→`tenant_id` etc.) or override
  `@Table(name="DocumentFile")` etc. to point at the existing schema.
- **ID generation**: Prisma ids are `cuid()` strings; JPA here uses
  `@GeneratedValue(UUID)` into a `String` column, which changes id format/length. If existing rows
  must stay addressable, supply a cuid generator (or assign ids in the service) instead.
- **Timestamps**: TS DTOs emit ISO-8601 strings; Java DTO records keep `String` created/decided/
  issued timestamps while entities use `Instant`. `createdAt`/`updatedAt` are set by the service
  implementation (no JPA auditing annotations wired in this skeleton).
- **LetterTemplate soft-delete**: TS delete is a soft delete (`deletedAt`) guarded by a request
  count (409 `TEMPLATE_IN_USE`), despite an older "hard delete" comment in the service header.
  The partial unique index on `(tenantId, name) WHERE deletedAt IS NULL` needs a migration-level
  index; JPA cannot express it portably.
- **Upload edge**: multipart cap in the controller is 5 MB on the file part only (TS parses a
  bounded form of 5 MB + 1 MB overhead). Media sniffing (`media-sniff.ts`) must be reimplemented
  in the upload service — do not trust `MultipartFile.getContentType()` (attacker-controlled
  `file.type` in TS).
- **Serial race**: `LTR-YYYY-####` derives from a count of this year's issued letters; TS retries
  up to 5 times on the `(tenantId, serialNumber)` unique violation. Keep the guarded
  `issuePendingOrApproved` update + retry in the implementation.
- **Response envelope drift**: TS wraps payloads (`ok({ document })`, `ok({ request })`,
  `ok({ rows })`, `ok({ ok: true })`). Java returns the payload directly in `ApiResponse.data`
  (DTO / list-response records / `Boolean`), except list endpoints keep `{rows,...}` records to
  match `ListResponse<T>` in the frontend client. Confirm against `client-api` expectations at
  integration; adjust wrappers if the frontend still unwraps `{document}`/`{request}`.
