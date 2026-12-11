# Workzen Universal Biometric Integration — Architecture

Status: **IMPLEMENTED (Waves BF + BG)** — backend gateway, canonical event system,
employee mapping, connector protocol, simulator, device/connector admin APIs,
the Biometric admin UI tab, and (BG) official-protocol direct-push receivers
for ZKTeco/eSSL ADMS and Matrix COSEC. Vendor rows are honestly marked
**`PROTOCOL_DOCUMENTED`** (receiver speaks the vendor's official published
wire protocol; official-format fixtures + live pipeline tests pass) — never
`HARDWARE_VERIFIED` (see `BIOMETRIC_VENDOR_COMPATIBILITY.md`); nothing in
this platform claims hardware compatibility it has not earned.

Stack reality (audit §1): this codebase is **Java 25 / Spring Boot 3.5.16**
(PostgreSQL 16 + Flyway, Redis), **not NestJS**. The prompt's "central NestJS
integration module" is therefore implemented as a Spring module following the
repo's established architecture instead of introducing a second runtime.

## 1. Existing-codebase audit findings (what was reused, what was not duplicated)

| Area | Finding | Decision |
|---|---|---|
| Attendance engine | `modules/attendance` already has entities, shift math (`AttendanceShiftCalculator`), punch claims (`claimCheckIn/claimCheckOut` atomic updateMany), correction workflow, payroll LOP feed (`AttendanceLopPortAdapter` reads `attendance_record` status) | **Reuse.** Biometric events feed the same `attendance_record` rows via the same calculator/claims; nothing about shifts, grace, overtime, half-day, leave or payroll is re-implemented. |
| Punch source | `AttendanceRecord.source` is an extensible String; Prisma comment already lists `WEB \| BIOMETRIC \| GPS \| API` | Biometric-applied rows get `source = "BIOMETRIC"`. |
| Tenant isolation | PostgreSQL RLS (V2): `workzenhr_app` (NOBYPASSRLS) + `app.tenant_id` GUC, deny-by-default policies, composite `(tenant_id, parent_id)` FKs (V2/V3/V6), `TenantScopedTransactionManager` binds scope per transaction | **Reuse exactly.** Every new tenant table gets ENABLE+FORCE RLS, a `rls_<table>` policy, CRUD grants to `workzenhr_app`/`workzenhr_platform`, `(tenant_id,id)` unique indexes and composite FKs where length-compatible. |
| Identity boundary | `ServerIdentityBoundaryFilter` requires a TENANT/PLATFORM **session** for `/api/v1/tenant/**` + `/api/v1/platform/**`, host-binding and CSRF checks | **Not applicable to devices.** A connector/device has no user session. Device ingestion therefore lives on its own surface `/api/v1/device/**` with its own authentication (connector API token, hashed at rest; tenant derived from the token row server-side — never from a client-supplied `tenant_id`). The admin surfaces (`/api/v1/tenant/attendance/biometric/**`) stay behind the session filter + `attendance:manage_devices` gate. |
| Cross-module reads | ArchUnit: business↔business imports forbidden; foundation ports in `platform/tenant` with adapters in the owning module (`EmployeeDirectoryPort`, `TenantProfilePort` precedents) | New port `EmployeeIdentificationPort` (`platform/tenant`): `findIdByTenantIdAndEmployeeCode` for auto-mapping by employee code. Adapter in `modules/employees/infrastructure`. |
| Background work | `platform/worker` scheduler framework exists (`WorkerJobPort`, `WorkerScheduler`) | Connector heartbeat staleness is computed at read time (no new job needed); sync/retry is connector-side + idempotent server ingestion (see §4). |
| Audit | `TenantAuditLog` writers + append-only trigger; `PlatformAuditLogs` pattern | Biometric mutations write tenant audit rows (`biometric.device.*`, `biometric.mapping.*`, `biometric.connector.*`) via the same append-only table. Per-event history lives in `biometric_attendance_events` itself. |
| Frontend | Next.js module-per-feature (`frontend/src/modules/attendance/ui`), tabbed `AttendancePage`, `DataTable`, `StatChip`, `UserAvatar`, `useUrlString` | New **Biometric tab** inside the existing Attendance page (permission `attendance:manage_devices`), reusing the same components. No theme change. |
| Tests | Mocked-constructor unit tests + opt-in live-PG integration tests (`WORKZENHR_VERIFY_DB_URL`) | Same split: unit tests for normalization/mapping/dedup/service rules; new opt-in `BiometricIntegrationTest` (live PG: registration → token → ingestion → attendance row → RLS cross-tenant proof). |

## 2. Module layout

```
backend/src/main/java/com/workzenhr/modules/attendance/biometric/
  api/            ConnectorDeviceController   /api/v1/device/**  (token auth, machine surface)
                  BiometricAdminController    /api/v1/tenant/attendance/biometric/**
                  AdmsPushController          /iclock/** + prefixed mounts (Wave BG, plain-text ADMS)
                  MatrixPushController        /login|/poll|/setevent|... + prefixed mounts (Wave BG, plain-text Matrix)
                  ConnectorAuthFilter         /api/v1/device/** auth
                  VendorPrefixedAuthFilter    /api/v1/vendors/{token}/** auth (Wave BG)
                  VendorRootAuthFilter        /iclock/** + Matrix root paths, serial auth (Wave BG)
  application/    BiometricDeviceService(+Impl)   device CRUD, lifecycle, test-connection, capabilities
                  BiometricConnectorService(+Impl) connector CRUD + token mint/rotate/revoke
                  BiometricMappingService(+Impl)  manual + CSV bulk + auto-match + unmapped + history
                  BiometricEventService(+Impl)    ingestion, normalization, dedup, application to attendance
                  BiometricQueryService(+Impl)    dashboard/status/sync-history/failed-events/audit reads
                  DirectPushService(+Impl)      Wave BG: serial/token -> machine binding (lazy system connector)
                  AdmsAttlogParser, MatrixSetEventParser  Wave BG: pure vendor-format parsers
                  BiometricDeviceDto, BiometricPunchPolicy, PunchInterpreter, EventNormalizer,
                  ConnectorTokenService, MachineAuthContext (records + pure helpers)
  domain/         BiometricDevice, BiometricConnector, BiometricConnectorDevice,
                  BiometricEmployeeMapping, BiometricRawEvent, BiometricAttendanceEvent,
                  BiometricSyncCheckpoint, BiometricAuditNote (enums: DeviceStatus, ConnectorStatus,
                  VendorProtocol, VerificationMethod, PunchKind, EventStatus, RejectReason)
  infrastructure/ repositories (one per entity) + BiometricDeviceCatalog (vendor/model seed data)
```

Adjacent changes (minimal, additive):
- `platform/tenant/EmployeeIdentificationPort.java` + `modules/employees/infrastructure/EmployeeIdentificationPortAdapter.java`
- `modules/attendance/application/AttendanceShiftCalculator`: package-private helpers made package-visible for the biometric sub-package (same module — no boundary crossed).
- `modules/attendance/infrastructure/AttendanceRecordRepository`: two new query finders (open-session lookup reuses existing ones).
- `modules/auth` permission catalogue: nothing new required — `attendance:manage_devices` is referenced by name in controllers/UI like other `attendance:*` gates (see `docs/modules/auth.md` permission list; the string gate is enforced server-side in the admin controller).

## 3. Data model (V7 migration)

All tables: `id varchar(255)` UUID-generated (repo convention), `tenant_id varchar(255)` where tenant-owned, `created_at timestamptz NOT NULL DEFAULT now()`, `updated_at timestamptz NOT NULL DEFAULT now()`. Global catalogue tables have no `tenant_id`.

| Table | Tenant? | Key columns | Uniques / FKs |
|---|---|---|---|
| `biometric_device_models` | global | `vendor`, `model`, `protocol`, `supported_methods`, `firmware_support`, `verification_status`, `notes` | `uq (vendor, model, protocol)` |
| `biometric_devices` | tenant | `model_id`, `connector_id` (nullable), `serial_number`, `label`, `location_label`, `ip_address`, `port`, `status`, `capabilities` (JSONB), `last_seen_at`, `last_sync_at` | `uq (tenant_id, connector_id, serial_number)` partial (connector not null); FK `(tenant_id, model_id)` → models? (models are global: single-column FK `model_id → biometric_device_models(id)`); FK `(tenant_id, connector_id)` → connectors |
| `biometric_connectors` | tenant | `name`, `version`, `status`, `api_token_hash`, `token_rotated_at`, `last_seen_at`, `poll_interval_seconds` | token hash unique (global) |
| `biometric_connector_devices` | tenant | `connector_id`, `device_id` | `uq (tenant_id, connector_id, device_id)`; composite FKs both parents |
| `biometric_employee_mappings` | tenant | `device_id`, `device_employee_code`, `employee_id`, `source` (MANUAL/CSV/AUTO_CODE), `valid_from`, `valid_to`, `note` | current-row unique index `(tenant_id, device_id, device_employee_code) WHERE valid_to IS NULL`; FK `(tenant_id, device_id)`, FK `(tenant_id, employee_id)` |
| `biometric_raw_events` | tenant | `device_id`, `connector_id`, `external_event_id`, `device_employee_code`, `occurred_at`, `received_at`, `verification_method`, `raw_payload` (JSONB), `payload_hash`, `normalized_event_id` | dedup unique `(tenant_id, device_id, external_event_id)` partial (not null) + `(tenant_id, device_id, payload_hash)` |
| `biometric_attendance_events` | tenant | `raw_event_id`, `device_id`, `employee_id` (nullable → unmapped), `device_employee_code`, `occurred_at`, `event_type` (CHECK_IN/CHECK_OUT/UNKNOWN), `verification_method`, `status` (APPLIED/DUPLICATE/UNMAPPED/FAILED/CONFLICT), `reject_reason`, `attendance_record_id`, `interpreter_version` | FKs to device/employee/raw event (composite where applicable) |
| `biometric_sync_checkpoints` | tenant | `connector_id`, `device_id`, `last_event_at`, `events_received`, `events_applied`, `last_error`, `updated_at` | `uq (tenant_id, connector_id, device_id)` |

Design choices worth stating:

- **No template data.** Fingerprint/face templates are never received, stored or transmitted. Only punch logs move. (Prompt §10.)
- **Credentials:** connector API tokens are stored only as SHA-256 hashes (`api_token_hash`), minted server-side, rotatable/revocable; plaintext shown once at mint/rotate. Device-level credentials (device passwords/PINs for direct-IP adapters) are **not** stored in this wave — direct-IP adapters are PENDING and must not PRIME stored secrets without the encryption review in `BIOMETRIC_SECURITY.md`.
- **Raw before normalized:** every accepted ingest writes `biometric_raw_events` first (payload + hash), then the normalized row references it (`normalized_event_id` back-link). Reprocessing reads raw rows; nothing is mutated in place (audit).
- **Retention:** raw payloads carry `received_at`; the retention job ships since Wave BI (`BiometricRawPurgeWorkerJob`, daily-ops `WorkerJobPort` bean): payloads older than 30 days have only their `raw_payload` text cleared (normalized rows, dedup hashes and the raw row itself survive — the normalized FK is NOT NULL). See `BIOMETRIC_SECURITY.md`.
- **Idempotency keys:** `(tenant_id, device_id, external_event_id)` when the vendor supplies one; otherwise `(tenant_id, device_id, payload_hash)` where the hash is `sha256(device_employee_code|occurred_at|verification_method)`. Duplicate ingest returns the existing normalized row with status `DUPLICATE` and never re-applies.
- **Composite FK length-compat:** new tables use `varchar(255)` ids/`tenant_id` (post-V6 world) so FKs are native; `biometric_devices.model_id` references the global catalogue with a plain FK (no tenant component by design).

RLS: all 7 tenant tables ENABLE+FORCE + `rls_<table>` policy (`tenant_id = current_setting('app.tenant_id', true)`) + grants (`workzenhr_app` CRUD, `workzenhr_platform` CRUD). Catalogue tables get platform-scope RLS (V2 pattern) + platform grants; app role gets SELECT (needed to resolve model names in device lists under tenant scope... catalogue rows carry `tenant_id = NULL`? No — see V7: catalogue uses the `platform_scope` policy shape with `app.scope = 'platform'` OR a permissive read-all policy for `workzenhr_app` SELECT. V7 implements: ENABLE RLS (not FORCE), policy `biometric_catalogue_read` FOR SELECT USING (true) + grants SELECT to app, CRUD to platform. Documented deviation, catalogue is non-sensitive public vendor data.)

## 4. Canonical event + ingestion pipeline

Canonical punch (server-side record, JSON in API docs):

```json
{
  "deviceId": "biometric device id (server-issued)",
  "deviceEmployeeCode": "EMP001 (vendor-side id)",
  "occurredAt": "2026-12-08T09:15:00+05:30 (ISO-8601 with offset)",
  "eventType": "IN | OUT | UNKNOWN (vendor-reported, may be absent)",
  "verificationMethod": "FINGERPRINT | FACE | CARD | PIN | FACE_OR_CARD | UNKNOWN",
  "externalEventId": "vendor_event_123 (optional)"
}
```

Pipeline (`BiometricEventService.ingestBatch`, one transaction per batch):

1. **Authenticate** machine context (see §5) → `(tenantId, connectorId)` server-derived. Events in the batch must target devices bound to that connector (or `deviceId` null → resolved by `serialNumber` among the connector's devices); any device of another tenant/connector → the whole batch is rejected 403 (fail loud, no partial cross-tenant write).
2. **Validate** each event: employee code non-blank (≤64), `occurredAt` parseable ISO-8601, not more than 24h in the future relative to server clock (clock-drift guard), not older than 366 days (stale replay guard). Invalid → `FAILED` normalized row with `rejectReason=INVALID_TIMESTAMP|FUTURE_TIMESTAMP|MISSING_EMPLOYEE_CODE`, batch continues (poison-event isolation).
3. **Dedup** via the two unique keys above → existing row returned as `DUPLICATE`, no re-application. This is what makes connector retries/offline replays safe.
4. **Persist raw** (`biometric_raw_events`, `payload_hash` always computed).
5. **Normalize**: `occurredAt` → `Instant` (offset honored); punch kind interpretation per device policy (below); verification method enum (unknown strings → `UNKNOWN`, never guessed).
6. **Map employee**: mapping lookup `(tenant, device, deviceEmployeeCode)` current row → `employee_id`; if none and device `autoMapByEmployeeCode` is on → `EmployeeIdentificationPort.findIdByTenantIdAndEmployeeCode` and (on hit) a mapping row is **not** auto-created implicitly — the event applies via code match but stays flagged; explicit mapping remains the auditable path. Hmm — decision: auto-match applies the event but does NOT write a mapping row (mapping history must show human/CSV intent). Documented. If still unresolved → normalized row `UNMAPPED` (kept, visible in UI, reprocessable after mapping).
7. **Apply to attendance** (only when mapped): convert `occurredAt` to tenant zone `LocalDateTime` (tenant zone from `TenantProfilePort`, fallback Clock zone — same rule as `AttendanceShiftCalculator.resolveZone`), resolve shift (tenant default → fallback, exactly as web punch), shift-date attribution via `shiftDateForPunch`, facts via `attendanceFromShift`, then:
   - IN kind: if a PENDING/APPROVED correction owns the row (`correctionStatus` pending) → normalized `CONFLICT` (never overwrite approved/locked records — prompt §8). Else claim check-in atomically (`claimCheckIn` with source `BIOMETRIC`) or create the day row (unique backstop → treat as duplicate/conflict, re-read).
   - OUT kind: find open session (same candidate-date logic as `PunchServiceImpl.checkOut`) → `claimCheckOut`; no open session → `CONFLICT` with reason `NO_OPEN_SESSION` (kept for correction workflow; never fabricates a check-in).
   - UNKNOWN kind: policy `FIRST_IN_THEN_OUT` interprets by day state (no check-in yet → IN; open session → OUT; already closed → CONFLICT `DAY_ALREADY_CLOSED`). Policies are per-device (`PUNCH_FIRST_IN`, `PUNCH_ALTERNATING` — alternating is stateful and fragile, implemented but documented as last resort).
8. **Checkpoint** upsert per `(connector, device)`: `last_event_at`, counters, `last_error` cleared on success.
9. Response: per-event results (applied/duplicate/unmapped/failed/conflict + ids) — connector uses this to advance its local queue cursor. HTTP 200 for processed batches (per-event failures are data, not transport errors); 401/403 only for auth/binding failures.

Ordering: events may arrive out of order (offline sync). Application uses the atomic claims, so IN-before-OUT vs OUT-before-IN converges to: OUT with no open session = CONFLICT (needs reprocessing after the IN lands). `POST .../events/{id}/reprocess` re-runs steps 5-7 for one normalized row (used after mapping is fixed or an out-of-order IN arrives). This is the documented reprocessing path; there is no silent background replayer.

## 5. Machine authentication (device surface)

`POST /api/v1/device/connectors/{connectorId}/events` and
`POST /api/v1/device/connectors/{connectorId}/heartbeat`.

- Header: `Authorization: Bearer <connector-token>` (also accepts `X-Connector-Token`).
- `ConnectorTokenService`: token = `bzk_conn_` + 32 random bytes (base64url); stored = `sha256(token)` hex in `biometric_connectors.api_token_hash`. Lookup by hash → `(connectorId, tenantId, status)`. Status must be `ACTIVE`.
- Tenant is taken **only** from the connector row. A `tenantId` field in the payload, if present and mismatched → 403 (loud, not silently ignored — catches misconfigured connectors).
- Replay protection: tokens are long-lived secrets (rotation supported); replay of *events* is neutralized by dedup keys (§4). Transport replay of a batch is therefore harmless.
- Rate limiting: the existing `LoginRateLimiter` guards auth endpoints; device ingestion gets a simple per-connector token bucket in the filter (configurable, default generous) — documented; exceeding → 429 with `Retry-After`.
- The `ServerIdentityBoundaryFilter` is **not** extended to `/api/v1/device/**` (it would demand a user session). `ConnectorAuthFilter` (new, `modules/attendance/biometric/api`) runs before the device controllers and populates `MachineAuthContext` (request attribute + holder). CSRF double-submit does not apply (no cookie auth on this surface; bearer header only).

## 6. Vendor adapter framework (honest status)

`BiometricDeviceCatalog` seeds **identity-only** catalogue rows (vendor/model/protocol + verification status `PENDING`/`CONNECTOR_REQUIRED`/`UNSUPPORTED`/`PROTOCOL_DOCUMENTED`).

### Wave BG — official-protocol direct-push receivers (no hardware purchase)

A SaaS cannot procure and lab-test every vendor's physical terminal. The vendors' own devices speak documented push protocols *to a server we operate*, so Wave BG implements receivers in those exact wire formats; the customer points the device's server URL at WorkZenHR. This is not a faked adapter: the protocols, fields and ACK strings come from the vendors' official publications (cited in `BIOMETRIC_VENDOR_COMPATIBILITY.md`), and parser behaviour is proven by official-format fixture tests + a live pipeline test. What remains unproven — and is never claimed — is behaviour on a specific physical model+firmware (`PROTOCOL_DOCUMENTED` ≠ `HARDWARE_VERIFIED`; the first live punch on a real device is the remaining acceptance lap).

Two mounting/auth modes share one code path and feed the unchanged §4 pipeline:

- **Prefixed mode (preferred):** `/api/v1/vendors/{connectorToken}/...` — the path segment is a normal connector token (`bzk_conn_...`, SHA-256 at rest), authenticated by `VendorPrefixedAuthFilter` via the existing `authenticateByTokenHash`. Tenant comes from the connector row; the device must be same-tenant (auto-linked to this connector when unbound; a device bound to another connector is rejected 403 — never hijacked).
- **Root mode (firmware fallback):** ADMS firmware hardcodes `/iclock/**` and Matrix devices default to root paths (`/login`, `/poll`, `/setevent`, …), so `VendorRootAuthFilter` resolves the device by its serial number (`SN`/`sn`/`serial-no`) through a *global* lookup (`DirectPushService.resolveBySerial`). Serials are unique per tenant, not globally: exactly one enabled match → binding (lazily creating a per-tenant “Direct push” system connector row and link, so the §4 device-binding rules apply unchanged); zero or multiple matches → vendor-shaped reject (ADMS `403 ERROR`, Matrix `200 status=0`), never a guess. Operators should prefer prefixed mode wherever the firmware accepts a full server URL with path; docs flag the serial-knowledge risk of root mode.

Identity-boundary note: `ServerIdentityBoundaryFilter` gates only `/api/v1/tenant/**` + `/api/v1/platform/**`, so vendor paths pass through without a user session; the two vendor filters sit after `ConnectorAuthFilter` in the chain (each with a disabled container `FilterRegistrationBean`, same pattern as the existing connector filter). Both populate the same machine holders (`MachineTenantContextHolder` + `MachineAuthContextHolder`) and clear them in `finally`; the root filter additionally saves/clears/restores tenant+session holders around the global serial lookup so host-binding cannot tenant-scope it. Per-key token-bucket rate limits (BURST 600, refill 60/s) mirror the connector filter.

Vendor specifics (locked from official docs):

- **ADMS** (`AdmsPushController` + `AdmsAttlogParser`): GET cdata handshake returns the documented option lines (`ATTLOGStamp=None`, `OPERLOGStamp=9999`, …, `Encrypt=None`; `TimeZone=` is the tenant-zone offset in hours as a trimmed decimal). POST cdata with `table=ATTLOG` parses tab lines `PIN\tTime\tStatus\tVerify\tWorkcode…` (extra trailing columns ignored); status 0,4 → IN, 1,5 → OUT, 2,3 (break) → UNKNOWN (left to the device punchPolicy); verify 0=PIN, 1=FINGERPRINT, 4=CARD, 15=FACE, 20=FACE_OR_CARD, else (incl. palm 25) UNKNOWN — the raw line is preserved verbatim in `raw_payload`. ACK is `OK: <stamp>` with the query stamp echoed verbatim; other tables (OPERLOG/BIODATA/FINGERTMP enrollment data) are ACKed and discarded — never stored (privacy rule). ping/getrequest/devicecmd → `OK`. `/iclock/exchange` (encrypted) is not supported.
- **Matrix** (`MatrixPushController` + `MatrixSetEventParser`): login forces `format=0` (text) — `poll-interval=5 poll-duration=5 poll-count=3 status=1 format=0` — because the device remembers the login format for all later replies; XML is a documented limitation. poll always answers `cmd-avlbl=0 status=1` (no enrollment/config commands are ever issued). setevent fields confirmed from the official PDF appendix (“User Events”: Field-1=Event ID, Field-2=User ID, Field-3=Special Code, Field-4=Entry/Exit, Field-5=Door); attendance is created only from allowed events 101/105, denied (151+) and system/door events are ACKed+skipped and counted. Field-3 credential bits are not decoded this wave (method UNKNOWN, raw query preserved). External id = `matrix-{seq}-{ISO_local_datetime}` (per-device seq 1..500000 rolls over; including the timestamp keeps rollovers from false-deduping). getconfig config-id=1 returns the tenant-zone datetime; other commands get minimal ACKs.
- **Hikvision** (`HikvisionPushController` + `HikvisionEventParser`, Wave BH): prefixed-only mount `POST /api/v1/vendors/{token}/hikvision/events?serial=<serial>` — Hikvision terminals accept a custom listener URL (official ISAPI httpHost `url` field accepts an arbitrary path), so no root-mode serial resolution is needed and root mode is never used for this vendor. The device serial cannot come from the payload (ISAPI notifications carry no serial), so the operator appends `?serial=` to the configured httpHost URL; `ensurePrefixedBinding` binds same-tenant devices server-side. Both official payload shapes are accepted: JSON notification (`{"eventType":"AccessControllerEvent",...}`) and the XML variant (parameterFormatType=XML; flat-tag regex extraction, no XML parser instantiated — no XXE surface), plus AcsEvent search responses (`AcsEvent.InfoList[]`) for the connector fetcher. Attendance only from major=5 success minors (1, 22, 38, 75, 113); denied/door/stranger events are counted+skipped. Direction from the official `attendanceStatus` field when sent (checkIn/checkOut), else UNKNOWN → device punchPolicy. Verify mode maps exact single-mode `currentVerifyMode` strings only (face/fingerPrint/card/password aliases); combos stay UNKNOWN. External id `hik-{serialNo}` when the device sends its monotonic event sequence number. Responses: 200 `status=1` (incl. poison ACKs), failures `status=0` — the device's HTTP-listener mode only needs a 2xx.
- **Hikvision connector fetcher** (`fetch_hikvision_isapi` in `tools/biometric-connector/connector.py`): for LAN-only terminals that cannot dial out. Stdlib-only RFC 2617 MD5 Digest auth against `POST /ISAPI/AccessControl/AcsEvent?format=json` (major=5, minor=0, overlapping window search), normalizes to canonical events, persists a per-device `serialNo` cursor sidecar so cycles never re-forward. The device password lives ONLY in the connector's local config on the office LAN — never on WorkzenHR servers.

Timestamps from devices are device-local wall clock: parsers convert with the tenant zone (`TenantProfilePort` via `DirectPushService.zoneOf`) into ISO-with-offset strings for the §4 normalizer — no new timezone rules. Malformed-only batches are still ACKed in vendor format (poison-event isolation: the device cursor advances) with the malformed count logged; silent drops never happen. Responses are vendor-exact plain text — devices do not parse the shared JSON envelope, so these controllers deliberately bypass it.

### Still pending

- **ZKTeco/eSSL SDK mode** (Windows `zkemkeeper` COM): connector-required, not implemented (cannot run COM in the Linux/container runtime; never faked).
- **Mantra:** `PENDING` with documented reason — BioFace terminals advertise Auto Push over TCP/IP but publish no wire format (paths/fields/ACKs); the SDK is provided on request. No receiver was faked; the connector fetcher registry is the integration point once a lab capture or published spec exists (V9 catalogue note).
- **Realtime (proprietary modes):** T-series cloud mode (FkWeb) has no published wire format — intentionally not implemented. Realtime-branded ADMS-board models ARE covered today by the Wave BG ADMS receiver (`/iclock/**`); register them under the ZKTeco/eSSL ADMS model rows.
- **Hikvision ISAPI firmware variance:** URL/auth sub-paths differ by firmware generation; both the receiver and the connector fetcher accept the documented field aliases and preserve raw payloads, but per-firmware first-punch verification remains (see COMPATIBILITY).
- What **is** proven end-to-end: device registration → token/serial binding → vendor-format ingestion → normalization → mapping → attendance application → audit (fixtures + live `VendorPushIntegrationTest`). The simulator (`tools/biometric-connector/simulator.py`) still proves the *platform* contract, **never** hardware compatibility (prompt §12).

Adapter interface (for the hardware wave, documented in `BIOMETRIC_VENDOR_COMPATIBILITY.md`): `connect/testConnection/getDeviceInformation/fetchAttendanceLogs/subscribeToEvents/getDeviceStatus/synchronizeTime/getCapabilities` as capability-gated operations; a row flips to `HARDWARE_VERIFIED` only with a named physical model + firmware + recorded test evidence. `testConnection` on a `PROTOCOL_DOCUMENTED` model reports that status with the honest “receiver implemented, hardware unverified — first live punch is the acceptance check” message.

## 7. Connector

`tools/biometric-connector/` — dependency-free Python 3 stdlib only (no pip installs on customer machines):

- Config file (JSON): server URL, connector id + token (from admin UI mint), per-device poll targets (for future SDK adapters), poll interval, local queue DB path.
- SQLite persistent outbox queue (`queue.db`): events are appended locally first (survives offline/reboot), flushed in batches with exponential backoff (1s→300s cap, jitter), removed only after server ACK per event.
- Heartbeat every 60s (configurable) → server `last_seen_at`.
- Graceful shutdown (SIGTERM/SIGINT drains, marks in-flight batch for replay — server dedup makes replay safe).
- Service installers: `install-windows.ps1` (sc.exe / New-Service, least-privilege `LocalService` guidance) + `install-linux.sh` (systemd unit, `User=workzen-biometric`).
- Simulator mode (`--simulate`): generates synthetic punches for pipeline testing without hardware; clearly labelled, never presented as hardware proof.

The connector speaks to devices only via future SDK adapter modules (documented extension points); in this wave it ships the secure transport + queue + simulator fetchers.

## 8. Admin UI (Biometric tab)

`frontend/src/modules/attendance/ui/BiometricTab.tsx` (+ `BiometricDeviceDialog.tsx`, `BiometricMappingDialog.tsx`, `frontend/src/modules/attendance/biometric-types.ts`):

- Stat chips: total / connected (seen ≤5 min) / disconnected / needs-attention (stale >30 min or error checkpoint), last sync, applied/failed/pending event counts (`StatChip` reuse).
- Devices table (`DataTable`): label, vendor/model, serial, connector, status badge, last seen/sync; actions: add (dialog with vendor/model select from catalogue + protocol display), test connection (creates a `PENDING`-honest result for non-simulator devices: "no connector reachable — hardware verification pending", never a fake green), enable/disable, delete-when-no-history (409 otherwise… simpler: soft-disable; hard delete refuses when events exist).
- Connectors section: list, mint token (shown once, copy), rotate, revoke, last-seen.
- Mappings: per-device list, manual add, CSV bulk upload (client-side parse → batch API), unmapped events quick-view.
- Sync history: recent normalized events with status chips; failed/unmapped filters; reprocess button.
- Audit: tenant audit rows for `biometric.*` actions (read from existing audit API shape if present else the biometric audit query endpoint returns them from `tenant_audit_log`).

States: loading skeletons via `DataTable`, empty states, error toasts (`sonner`, existing pattern), offline = API error state. Permission: tab visible with `attendance:manage_devices`; server enforces the same gate (403).

## 9. Testing

- Unit: `EventNormalizerTest` (offsets, invalid/future timestamps, hash stability), `PunchInterpreterTest` (policies), `BiometricEventServiceTest` (dedup, unmapped, conflict, no-overwrite-correction, batch device-binding 403), `BiometricMappingServiceTest` (CSV parse dups, cross-tenant employee rejection, reassignment history), `BiometricDeviceServiceTest` (serial uniqueness per connector, catalogue validation), `ConnectorTokenServiceTest` (hash-at-rest, wrong token, revoked).
- Integration (live PG, opt-in): `BiometricIntegrationTest` — seed tenant+employee+shift; admin-register device+connector (services); mint token; ingest batch incl. duplicate + unmapped + out-of-order; assert `attendance_record` row applied once with `source=BIOMETRIC`; RLS proof: tenant-B event query via device token of A cannot see B rows; mapping then reprocess unmapped → applied.
- Simulator e2e: `tools/biometric-simulator` run against the test server profile in docs (`BIOMETRIC_TESTING.md`) — manual evidence script, clearly not hardware proof.

## 10. Non-goals / honest limits (this wave)

- No physical hardware verified (no lab access) → vendor statuses capped at `PROTOCOL_DOCUMENTED` (ZKTeco/eSSL/Matrix receivers implemented to official protocols); acceptance criterion "one physical device verified" **cannot** be claimed in this environment and is recorded as the top remaining rollout item, with the exact lab procedure documented.
- ADMS/Matrix receivers speak the official *push* protocols only: no enrollment, template sync, user management or device-command flows (ACK-and-discard by design; `cmd-avlbl` stays 0). Encrypted ADMS (`/iclock/exchange`) and Matrix XML format are not supported.
- Root-mode serial authentication is a firmware fallback with a documented serial-knowledge risk; prefixed (connector-token) mode is the preferred binding. Operators must still keep devices on trusted networks and prefer HTTPS server URLs.
- TOTP-style connector token rotation exists; mTLS/request-signing specified as hardening (transport is HTTPS + bearer token; signing keys are a connector-v2 item).
- Raw-event retention purge: scheduled since Wave BI (`BiometricRawPurgeWorkerJob` in the daily-ops batch; 30-day `raw_payload` clear, normalized rows kept).
