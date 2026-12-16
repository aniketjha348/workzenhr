# Biometric API Reference

Wave BF + BG + BH. Three surfaces, deliberately separate:

| Surface | Prefix | Auth | Caller |
|---|---|---|---|
| Admin | `/api/v1/tenant/attendance/biometric/**` | user session (identity boundary) | HR UI |
| Device (machine) | `/api/v1/device/connectors/**` | connector bearer token | LAN connector |
| Vendor direct-push (Wave BG/BH) | `/iclock/**`, Matrix root paths, and `/api/v1/vendors/{connectorToken}/**` mounts of both (+ `/api/v1/vendors/{connectorToken}/hikvision/events`, prefixed-only, Wave BH) | connector token in path (prefixed) or registered device serial (root) | Physical devices configured with our server URL |

All JSON responses use the shared envelope `{success, data, message, errorCode}`.
The vendor direct-push surface is the documented exception: it returns
vendor-exact **plain text** (devices do not parse JSON) — see the last section.
Tenant is **never** taken from the client: on the admin surface it comes from
the verified session (+ host); on the device/vendor surfaces from the token
row or the resolved device serial.

## Admin surface

Permission gate for mutations + device/connector/token endpoints:
`attendance:manage_devices`. Read endpoints require any tenant session.

| Method | Path | Purpose |
|---|---|---|
| GET | `/dashboard` | device/connector/event aggregates |
| GET | `/models` | global vendor catalogue (with verification status) |
| GET | `/devices` | list devices (tenant scope) |
| POST | `/devices` | register device (409 on duplicate serial) |
| PATCH | `/devices/{id}` | label/location/connector/policy/status |
| POST | `/devices/{id}/disable` | disable (ingestion rejects its events) |
| POST | `/devices/{id}/test-connection` | honest probe result (see compatibility doc) |
| GET | `/connectors` | list connectors (token hash never exposed) |
| POST | `/connectors` | create connector |
| POST | `/connectors/{id}/mint-token` | mint token — plaintext **once** |
| POST | `/connectors/{id}/rotate-token` | rotate — old token stops working immediately |
| POST | `/connectors/{id}/revoke` | revoke (clears hash; authenticates nothing) |
| POST | `/connectors/{connectorId}/devices/{deviceId}` | link device |
| GET | `/mappings?deviceId=` | current mappings for a device |
| POST | `/mappings` | upsert mapping (history-preserving) |
| POST | `/mappings/import` | CSV bulk import, per-row errors returned |
| GET | `/mappings/history?deviceId=&deviceEmployeeCode=` | full mapping history |
| DELETE | `/mappings?deviceId=&deviceEmployeeCode=` | close current mapping |
| GET | `/events?status=&deviceId=&limit=` | normalized events (paged, newest first) |
| GET | `/events/failed` | FAILED + CONFLICT queue |
| GET | `/events/unmapped` | UNMAPPED queue |
| GET | `/events/unmapped-codes` | distinct unmapped device codes |
| POST | `/events/{id}/reprocess` | re-run mapping+application for one event |
| GET | `/checkpoints` | sync checkpoints per connector+device |

Key request bodies:

```json
// POST /devices
{"modelId":"bio-model-generic-push","serialNumber":"SN-1","label":"Main gate",
 "connectorId":null,"punchPolicy":"FIRST_IN_THEN_OUT","autoMapByEmployeeCode":false}

// POST /mappings
{"deviceId":"<uuid>","deviceEmployeeCode":"7","employeeId":"<uuid>","note":null}

// POST /mappings/import
{"deviceId":"<uuid>","rows":[{"deviceEmployeeCode":"7","employeeCode":"EMP001","note":null}]}
```

CSV import result: `{imported, errors[], mappings[]}` — partial success is
reported per row (unknown employeeCode, intra-batch duplicate, blank fields),
never silent.

## Device surface (machine)

Auth: `Authorization: Bearer bzk_conn_...` (or `X-Connector-Token`). The token
is hashed (SHA-256) and matched to an ACTIVE connector row; the resulting
tenant+connector binding is applied transaction-locally (RLS `app.tenant_id`).
A payload `tenantId` is ignored for identity and a mismatch is a loud 403.
Rate limiting: per-connector token bucket -> `429 RATE_LIMITED` + `Retry-After`.

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/device/connectors/{connectorId}/events` | ingest a batch (max 500) |
| POST | `/api/v1/device/connectors/{connectorId}/heartbeat` | liveness + device touch |

`{connectorId}` in the URL must equal the token's connector, else 403.

```json
// POST .../events
{"events":[{"deviceId":"<uuid>","deviceEmployeeCode":"7",
  "occurredAt":"2026-12-08T09:15:00+05:30","eventType":"IN",
  "verificationMethod":"FINGERPRINT","externalEventId":"dev-12345"}]}
```

Response: `{received, applied, duplicates, unmapped, failed, conflicts,
results[{deviceId, deviceEmployeeCode, occurredAt, externalEventId, status,
normalizedEventId, rawEventId, attendanceRecordId, rejectReason}]}`.

Semantics:

- **Whole-batch 403** if any event references a device not bound to this
  connector/tenant (or a disabled device) — nothing is written.
- **Per-event isolation** otherwise: invalid timestamp/future/stale ->
  FAILED row; no mapping (and no auto-map) -> UNMAPPED; unknown punch
  direction under `EXPLICIT_ONLY` or a locked record -> CONFLICT; duplicate
  (`externalEventId`, then payload hash) -> DUPLICATE pointing at the
  original; success -> APPLIED with the attendance record id.
- `occurredAt` must be ISO-8601 with offset; >24h future or >366d old is
  rejected as a FAILED row (clock-skew guard).
- Attendance application reuses the existing calculator + atomic claims;
  approved/correction-pending records are never overwritten.

## Vendor direct-push surface (Wave BG, plain text — no JSON envelope)

Physical ZKTeco/eSSL (ADMS) and Matrix COSEC devices push punches directly to
these endpoints when the customer sets our server URL in the device settings.
Every endpoint exists in two mounts: **root** (`/iclock/cdata`, `/login`, …)
and **prefixed** (`/api/v1/vendors/{connectorToken}/iclock/cdata`,
`/api/v1/vendors/{connectorToken}/setevent`, …). Prefixed mode authenticates
with the connector token in the path segment (same `bzk_conn_...` tokens as the
device surface; the device must belong to the token's tenant — unbound devices
auto-link to that connector, devices bound elsewhere are rejected 403).
Root mode authenticates by the device serial number (`SN`/`sn`/`serial-no`):
exactly one enabled registration must match, otherwise the request is rejected
in vendor format (see Rejects). Tenant is always derived server-side.

### ZKTeco / eSSL ADMS (official “Attendance PUSH Communication Protocol”, 2024-07-12)

| Method | Path | Behaviour | Reply |
|---|---|---|---|
| GET | `/iclock/cdata?SN=<serial>&options=all` | handshake; declares stamps/options (`TimeZone=` = tenant-zone offset hours, `Encrypt=None`) | `GET OPTION FROM: <SN>` + option lines |
| POST | `/iclock/cdata?SN=<serial>&table=ATTLOG&Stamp=<stamp>` | body = tab-separated lines `PIN\tTime(yyyy-MM-dd HH:mm:ss)\tStatus\tVerify\tWorkcode…` → canonical pipeline; status 0,4→IN, 1,5→OUT, 2,3→UNKNOWN; verify 0=PIN, 1=FINGERPRINT, 4=CARD, 15=FACE, 20=FACE_OR_CARD, else UNKNOWN (raw line preserved) | `OK: <stamp>` (stamp echoed verbatim) |
| POST | `/iclock/cdata?SN=<serial>&table=OPERLOG\|BIODATA\|FINGERTMP\|…` | enrollment/template data: ACKed and **discarded**, never stored | `OK` |
| POST | `/iclock/cdata?SN=<serial>&table=options` | device options push | `OK` |
| GET | `/iclock/ping?SN=<serial>` | liveness; touches `last_seen_at` | `OK` |
| GET | `/iclock/getrequest?SN=<serial>` | command poll (no commands are ever issued) | `OK` |
| POST | `/iclock/devicecmd?SN=<serial>` | device command result | `OK` |

### Matrix COSEC PUSH (official “COSEC DEVICES PUSH API GUIDE” v1, July 2019)

| Method | Path | Behaviour | Reply |
|---|---|---|---|
| GET | `/login?device-type=&serial-no=` | session start; forces text format (`format=0`) because the device remembers it for all later replies | `poll-interval=5 poll-duration=5 poll-count=3 status=1 format=0` |
| GET | `/poll?device-type=&serial-no=` | command poll; commands are never issued (no enrollment) | `cmd-avlbl=0 status=1` |
| GET | `/setevent?device-type=&serial-no=&seq-no=&evt_id=&date-dd=&date-mm=&date-yyyy=&time-hh=&time-mm=&time-ss=&field-1..field-5` | Field-1=Event ID, Field-2=User ID, Field-4=Entry/Exit (0=IN, 1=OUT). Attendance only from allowed events 101/105; denied/system events ACKed+skipped (counted). External id = `matrix-{seq-no}-{ISO local datetime}` | `status=1` |
| GET | `/getconfig?device-type=&serial-no=&config-id=1` | datetime config (config-id=1): tenant-zone now | text config block |
| GET/POST | `/getcmd`, `/updatecmd`, `/updateconfig` | minimal ACK only (no enrollment/config push) | `status=1` |

### Hikvision ISAPI (Wave BH, prefixed only — no root mount)

Hikvision terminals configured with an HTTP-host notification
(`PUT /ISAPI/Event/notification/httpHosts` on the device, `parameterFormatType`
JSON or XML) POST AccessControllerEvent payloads to the listener URL below.
Our prefixed mount is the only mount: the device's configured URL carries the
connector token as a path segment and the device serial as a query parameter
(the ISAPI payload itself carries no serial).

| Method | Path | Behaviour | Reply |
|---|---|---|---|
| POST | `/api/v1/vendors/{connectorToken}/hikvision/events?serial=<device-serial>` | Body = official AccessControllerEvent notification (JSON `{"eventType":"AccessControllerEvent",...}` or XML) **or** an AcsEvent search response (`AcsEvent.InfoList[]`, e.g. replayed by an integrator). Only major=5 success minors (1/22/38/75/113) become punches; direction from official `attendanceStatus` (checkIn/checkOut) else UNKNOWN; verify mode from exact `currentVerifyMode` strings (face/fingerPrint/card/password…) else UNKNOWN; external id `hik-{serialNo}` when sent; raw payload preserved verbatim. Denied/door/stranger events ACKed+skipped (counted); malformed bodies ACKed+counted (poison isolation). | `status=1` |

Device-side setup (ISAPI): add an httpHost with `url` =
`https://<your-host>/api/v1/vendors/<connector-token>/hikvision/events?serial=<device-serial>`,
`protocolType=HTTP`, `parameterFormatType=JSON` (or XML), subscribing to
AccessControllerEvent. LAN-only terminals that cannot dial out should instead
use the connector's `hikvision-isapi` fetcher (Digest-auth AcsEvent poll;
see `BIOMETRIC_CONNECTOR_SETUP.md`). There is no root-mode Hikvision mount:
the prefixed token is both the authentication and the tenant binding.

### Semantics & rejects

- Accepted punches enter the identical canonical pipeline as the device
  surface (device-binding → normalize → dedup → map → interpret → apply →
  checkpoint/audit). Timestamps are device-local; they are converted using the
  **tenant timezone**.
- Malformed-only batches are still ACKed in vendor format (the device cursor
  advances; the malformed count is logged) — poison-event isolation, never a
  silent drop and never a transport error the device would retry forever.
- Rejects are vendor-shaped, never JSON: ADMS unknown/ambiguous/disabled
  serial (or bad prefixed token on an `/iclock` remainder) → `403 ERROR`;
  Matrix unknown serial / bad token → `200 status=0`. A serial registered in
  two tenants is ambiguous and always rejected in root mode.
- Rate limiting: per-key token bucket (BURST 600, refill 60/s) → over-limit
  requests get the same vendor-shaped reject.
- Not supported: encrypted ADMS (`/iclock/exchange`, handshake advertises
  `Encrypt=None`), Matrix XML format (text `format=0` forced), any
  enrollment/template/user-management command, Hikvision root-mode mount
  (prefixed URL only, Wave BH).

## Errors

Shared envelope codes (JSON surfaces): `UNAUTHORIZED` (401, machine surface), `FORBIDDEN`
(403), `NOT_FOUND` (404), `CONFLICT` (409 duplicate serial / concurrent
ingest race), `VALIDATION_FAILED` (400), `RATE_LIMITED` (429, machine only).
The vendor plain-text surface uses its own rejects (`ERROR` / `status=0`, above).
