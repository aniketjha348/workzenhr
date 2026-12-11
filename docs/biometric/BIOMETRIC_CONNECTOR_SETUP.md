# Biometric Connector Setup

Wave BF + BH. The connector is a small Python service (stdlib only, Python 3.10+)
that runs on the office LAN next to the biometric terminals. It pulls punch
logs from devices, queues them in a durable local SQLite outbox, and pushes
batches to Workzen HR over outbound HTTPS. Devices are **never** exposed to
the public internet.

## 1. In Workzen HR (admin UI -> Attendance -> Biometric)

1. **Register the device** — catalogue model (vendor + model), serial number,
   optional connector link, punch policy, auto-map flag. Physical vendor rows
   are labelled "Not lab-verified" until lab verification completes.
2. **Add a connector** — name the LAN machine that will run the service.
3. **Mint (or rotate) the connector token** — shown **once**; Workzen stores
   only its SHA-256 hash. Copy it immediately.
4. **Link device <-> connector** — either at device registration
   (connectorId) or via `POST /connectors/{connectorId}/devices/{deviceId}`.
5. **Map employees** — manual mapping, CSV bulk import, or enable
   auto-map-by-employee-code on the device.

## 2. On the LAN machine

```text
tools/biometric-connector/
  connector.py           the service (outbox + push + heartbeat)
  simulator.py           synthetic punches for lab testing (no hardware)
  connector.example.json copy to connector.json and fill in
  install-windows.ps1    Windows Service installer (elevated PowerShell)
  install-linux.sh       systemd installer (root)
```

```json
{
  "base_url": "https://hr.example.com",
  "connector_id": "<connector uuid from admin UI>",
  "token": "bzk_conn_...",
  "poll_seconds": 60,
  "batch_size": 100,
  "outbox_path": "outbox.sqlite3",
  "devices": [
    { "device_id": "<device uuid>", "fetcher": "generic-push" }
  ]
}
```

Keep `connector.json` permission-restricted (`chmod 600` on Linux) — it holds
the token.

Windows: `powershell -ExecutionPolicy Bypass -File .\install-windows.ps1`
Linux: `sudo bash install-linux.sh` (then `journalctl -u workzen-biometric-connector -f`)

## 3. Device fetchers (`generic-push`, `hikvision-isapi`)

The shipped fetchers:

- **`generic-push`** reads punch lines dropped by a device **bridge** into a
  JSONL inbox file (`inbox_path` per device; consumed into the outbox):

```json
{"deviceEmployeeCode":"7","occurredAt":"2026-12-08T09:15:00+05:30","eventType":"IN","verificationMethod":"FINGERPRINT","externalEventId":"dev-12345"}
```

- **`hikvision-isapi`** (Wave BH) polls a Hikvision terminal's official ISAPI
  AcsEvent search endpoint over the LAN (`POST /ISAPI/AccessControl/AcsEvent?format=json`,
  HTTP Digest auth, major=5) and forwards only successful access events
  (minors 1/22/38/75/113) as canonical punches. A sidecar state file
  (`state_path`, default `hikvision-state.json` next to the connector) stores
  the last `serialNo` cursor so restarts never re-forward. The device
  **password lives only in this local config** — never in WorkzenHR.

```json
{
  "device_id": "<device uuid>", "fetcher": "hikvision-isapi",
  "ip": "192.168.1.64", "port": 80,
  "username": "admin", "password": "<device password>",
  "window_hours": 2, "state_path": "hikvision-state.json"
}
```

Vendor-specific fetchers beyond these must be built from official vendor
documentation or payloads captured from a lab unit of that exact
model/firmware — see `BIOMETRIC_VENDOR_COMPATIBILITY.md`. Do not invent endpoints.

## 4. Behaviour guarantees

- **Offline-safe:** punches land in the SQLite outbox first; the connector
  keeps polling devices while the office internet is down.
- **Retry:** failed batches back off exponentially (per-row, jittered, capped
  at 5 min) and never lose rows.
- **Idempotency:** replays (same `externalEventId`, or same payload hash)
  are reported DUPLICATE by the server and never re-apply attendance.
- **Heartbeat:** every cycle; the UI shows connected/stale from `last_seen_at`.
- **Graceful stop:** SIGINT/SIGTERM finish the current cycle, then exit.

## 5. No-hardware smoke test (simulator)

```text
python simulator.py --config connector.json --employees EMP001
python connector.py --config connector.json --once
```

Then check Attendance -> Biometric for the applied punches and the Records
tab for `source = BIOMETRIC` rows. Re-running step 2 must return DUPLICATEs.

## 6. Troubleshooting pointers

- 401 from server: token rotated/revoked in UI, or wrong `connector_id`.
- 403 whole batch: an event names a device not linked to this connector.
- Events stuck UNMAPPED: create the mapping, then Reprocess in the UI.
- See `BIOMETRIC_TROUBLESHOOTING.md` for the full symptom table.
