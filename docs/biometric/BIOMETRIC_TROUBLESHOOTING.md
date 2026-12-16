# Biometric Troubleshooting

Wave BF. Symptoms ordered by surface. Error codes come from the shared
envelope (`errorCode`); event-level outcomes live on normalized rows.

## Connector cannot authenticate (401 UNAUTHORIZED)

- Token rotated or revoked in the UI after the connector was configured —
  re-mint and update `connector.json` (the old token dies immediately).
- Wrong `connector_id` in config, or token pasted with wrapper text
  (newlines/quotes). The server trims whitespace; anything else must match
  the minted value exactly.
- Connector created but token never minted (`hasToken = false` in UI).

## Whole batch rejected (403 FORBIDDEN)

- An event names a `deviceId`/`serialNumber` not linked to **this** connector
  (link it in the UI, or fix the connector's device list), or the device is
  DISABLED. Nothing from the batch is written — fix and resend; the outbox
  keeps the rows.
- URL `{connectorId}` differs from the token's connector — config mix-up
  between two connectors on the same LAN machine.

## 429 RATE_LIMITED

- The connector burst (600) was exceeded — usually a backlog flush after a
  long outage. It refills at 60/s; the outbox retries automatically.
  Reduce `batch_size` or poll less aggressively if it persists.

## Events stuck UNMAPPED

- Device code has no current mapping and the device's auto-map flag is off.
  Create the mapping (UI/Mapping dialog or CSV import), then **Reprocess**
  the row. Auto-map resolves by employee code at ingest time but does not
  create mapping rows (deliberate: history stays explicit) — rows received
  before enabling auto-map still need a reprocess.

## Events CONFLICT

| rejectReason | Meaning | Action |
|---|---|---|
| `PUNCH_DIRECTION_UNKNOWN` | UNKNOWN punch under EXPLICIT_ONLY policy | switch device policy or fix vendor mapping |
| `RECORD_LOCKED_OR_CORRECTION_PENDING` | approved/pending-correction record | resolve via Corrections workflow; never overwritten by design |
| `ALREADY_CHECKED_IN` | day already has a check-in | review the earlier punch; duplicate device uploads dedupe by payload hash first |
| `OPEN_SESSION_ON_OTHER_DATE` | forgotten punch-out on adjacent date | close via correction, then reprocess |
| `NO_OPEN_SESSION` / `DAY_ALREADY_CLOSED` | checkout without an open session | review; likely a missed check-in earlier that day |

## Events FAILED

| rejectReason | Cause |
|---|---|
| `INVALID_TIMESTAMP` | `occurredAt` not ISO-8601-with-offset |
| `FUTURE_TIMESTAMP` | >24h ahead of server clock — check device clock/NTP |
| `STALE_TIMESTAMP` | >366d old — device clock or backlog too old |
| `MISSING_EMPLOYEE_CODE` / `EMPLOYEE_CODE_TOO_LONG` | vendor payload shape wrong |

## Device shows DISCONNECTED though punches arrive

- Heartbeat/ingest touch `last_seen_at`; the UI's "connected" window is
  5 minutes. A device that only syncs hourly legitimately flips state —
  watch `last_sync_at` and checkpoints instead.

## Duplicate serial number (409 on register)

- Serials are unique **per tenant**. A physical terminal moved between
  sites keeps its identity — disable the old registration instead of
  re-registering, or fix the typo.

## Vendor device pushes nothing (ADMS / Matrix direct-push, Wave BG)

Check in this order:

1. **Server URL on the device is exact.** ADMS: the device's server address + port must reach `https://<your-host>/iclock` (root mode) or `https://<your-host>/api/v1/vendors/<connector-token>/iclock` (prefixed mode — preferred when the firmware accepts a full URL with path). Matrix: `https://<your-host>` (root) or `https://<your-host>/api/v1/vendors/<connector-token>` (prefixed). A wrong scheme/port/path gets vendor-shaped rejects or silence, never a helpful error page the device can show.
2. **Device clock and timezone.** Vendor timestamps are device-local wall clock and are interpreted in the **tenant timezone**. If punches land hours off (or FUTURE/STALE FAILED), align the device clock (NTP) and tenant timezone — see §Timezone below.
3. **Serial registered exactly as the device reports it.** The Biometric tab device registration serial must match the `SN`/`serial-no` the device sends (case/spaces matter after trim). Unregistered serials get `403 ERROR` (ADMS) or `status=0` (Matrix) and the device keeps retrying per its own policy.
4. **Same serial in two tenants (root mode only).** Root serial resolution is global and rejects ambiguous serials in *both* tenants. Move one device to prefixed mode (its connector token in the URL) or fix the registration.
5. **Prefixed token rotated.** Rotating/revoking the connector token instantly invalidates URLs that embed it — update the device server URL with the new token. Devices bound to a *different* connector are rejected 403 (anti-hijack).
6. **First-punch acceptance check.** For a newly pointed device, do one test punch and confirm: an APPLIED row in Biometric → Events with source `BIOMETRIC`, and the `attendance_record` row updated. `PROTOCOL_DOCUMENTED` means the receiver speaks the vendor's official protocol; firmware quirks on your exact model can still surface on this first punch — capture the raw event (it is preserved verbatim) before touching anything.

### ADMS specifics

- Device keeps resending the same ATTLOG batch: the ACK stamp echo was not accepted — verify nothing (proxy/insetting) rewrites the `Stamp=` query parameter; our reply is `OK: <stamp>` verbatim.
- Break in/out punches (status 2/3) show as UNKNOWN direction: by design they follow the device's punch policy (Devices → punchPolicy). A `FIRST_IN_THEN_OUT` device can mis-read a break-out as check-in — prefer explicit direction firmware settings where available.
- Fingerprint/palm/etc. shows method UNKNOWN: verify codes outside 0/1/4/15/20 are preserved raw but never guessed.

### Hikvision specifics (Wave BH)

- **Setup (device dial-out / push mode).** On the terminal (ISAPI): add an HTTP host (`PUT /ISAPI/Event/notification/httpHosts`, or via the device web UI's HTTP-listening/event-linkage settings) with `url = https://<your-host>/api/v1/vendors/<connector-token>/hikvision/events?serial=<device-serial>`, `protocolType=HTTP`, `parameterFormatType=JSON` (XML also accepted), and subscribe it to AccessControllerEvent. `?serial=` must be the exact serial you registered in the Biometric tab — the payload carries no serial, so a wrong/missing `serial` param returns `status=0` and nothing is stored. The UI device dialog shows this exact URL for the Hikvision model.
- **Setup (LAN poll mode).** If the terminal cannot reach the internet (recommended — never port-forward a device), run the office connector with a `hikvision-isapi` fetcher entry (`ip`, `port`, `username`, `password`, optional `window_hours`/`state_path`). The fetcher uses HTTP Digest auth against `POST /ISAPI/AccessControl/AcsEvent?format=json` (major=5). **Device credentials live only in the connector's local `connector.json` on the office LAN** — never paste them into WorkzenHR; rotate the device password there if the connector machine is decommissioned.
- **Denied taps / stranger detections create no attendance.** Only major=5 success minors (1, 22, 38, 75, 113) become punches; denied authentications, door events and stranger detections are ACKed and counted as skipped. If a legitimate tap is missing, check the raw events (Biometric → Events) — the raw payload is preserved verbatim for diagnosis.
- **Direction shows UNKNOWN.** Direction comes from the device's official `attendanceStatus` field when the firmware sends it; otherwise the punch follows the device's configured punch policy (Devices → punchPolicy). Set `FIRST_IN_THEN_OUT` for entry/exit readers without attendanceStatus.
- **Verify mode UNKNOWN on combined modes.** `currentVerifyMode` values like `cardOrFaceOrFp` are never guessed — the raw payload is preserved and the method stays UNKNOWN.
- **XML notifications.** Devices configured with `parameterFormatType=XML` are accepted (flat known tags extracted; photos/blobs ignored). JSON is preferred.

### Matrix specifics

- Device falls back to XML or stops after login: we always answer `format=0` (text) at login — the device remembers that choice; a device previously paired with an XML server may need a re-login/restart to pick it up.
- Allowed taps create no attendance: only events 101/105 create punches; denied taps (151+) and door/system events are ACKed and counted as skipped in the raw log. Check the device's event list, not just its attendance log.
- User ID on the device must equal the mapped device employee code (Field-2). A mismatch lands as UNMAPPED, not an error.

## Timezone surprises

- Punch wall-clock conversion uses the **tenant timezone**
  (`TenantProfile.timezone`). A device configured for another zone will
  shift punches — fix either the tenant zone or the device clock, not both
  blindly. Overnight shifts attribute post-midnight punches to the previous
  shift date via the existing attendance calculator.
