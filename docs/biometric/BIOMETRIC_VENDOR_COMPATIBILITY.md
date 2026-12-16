# Biometric Vendor Compatibility Matrix

Honesty rule (master prompt §4/§15.6): a vendor/model is **VERIFIED** only
after a physical unit of that exact model+firmware passes the recorded
end-to-end procedure in `BIOMETRIC_TESTING.md`. Everything else is
`PENDING` (needs lab verification) or `UNSUPPORTED` (documented reason).
The in-repo simulator verifies the *platform contract* (registration →
ingestion → normalization → mapping → attendance → audit). It is **never**
evidence of hardware compatibility.

Verification statuses used below:

- `PENDING` — protocol family known from vendor-public documentation; no physical unit tested in our lab yet.
- `CONNECTOR_REQUIRED` — device cannot reach the cloud directly from the office LAN (or should not); local connector required.
- `PROTOCOL_DOCUMENTED` — receiver implemented to the vendor's official published wire protocol, with official-format fixture tests + live `VendorPushIntegrationTest` passing. **Not** `HARDWARE_VERIFIED`: no physical unit of that model+firmware has been run yet (SaaS practicality — a SaaS cannot procure every vendor's hardware). The first live punch on a real device is the remaining acceptance lap.
- `HARDWARE_VERIFIED` — a physical unit passed the recorded end-to-end procedure. Never claimed in this matrix yet.
- `UNSUPPORTED` — documented reason.

## Matrix

| Vendor | Family / models (examples) | Protocol (documented) | Verification | Verified operations | Limitations / notes |
|---|---|---|---|---|---|
| ZKTeco | K40 / iClock series, MB20/VL face terminals (verify exact model+firmware at lab time) | ADMS push (device HTTP push to server), ZKBioTime CV; local SDK `zkemkeeper` (Windows COM) | **PROTOCOL_DOCUMENTED** (ADMS receiver) + CONNECTOR_REQUIRED (SDK mode) | on hardware: none yet; platform: handshake/options/ping/getrequest/devicecmd + ATTLOG ingestion/dedup/apply (unit fixtures + live VendorPushIntegrationTest) | ADMS receiver targets the official “Attendance PUSH Communication Protocol” doc (2024-07-12): `/iclock/cdata` GET handshake (options=all), POST ATTLOG tab-lines `Pin\tTime\tStatus\tVerify\tWorkcode`, ACK `OK: <stamp>`, `/iclock/ping`, `/iclock/getrequest`, `/iclock/devicecmd`. Status 0,4 → IN; 1,5 → OUT; 2,3 (break) → UNKNOWN (device punchPolicy decides). Verify 0=PIN, 1=FINGER, 4=CARD, 15=FACE, 20=FACE_OR_CARD; 25 (palm) and anything else → UNKNOWN, raw line preserved. Encrypted `/iclock/exchange` is NOT supported (handshake advertises `Encrypt=None`). Firmware variance changes field sets; first real-device punch still required before any HARDWARE_VERIFIED claim. |
| eSSL | eSSL-branded ZKTeco OEM terminals (same protocol families as above, different firmware builds) | ADMS / ZKBioTime | **PROTOCOL_DOCUMENTED** (same ADMS receiver) | on hardware: none yet; platform: same ATTLOG contract as ZKTeco row | OEM firmware ≠ ZKTeco firmware; treat as separate model rows. Same ADMS receiver code path; per-model first-punch acceptance still required. |
| Matrix | COSEC panels/readers | HTTP push (`/login`, `/poll`, `/setevent`, `/getcmd`, `/getconfig`, `/updatecmd`, `/updateconfig`) per official COSEC PUSH API GUIDE v1 (July 2019) | **PROTOCOL_DOCUMENTED** (prefixed mode recommended) | on hardware: none yet; platform: login (format=0 forced), poll cmd-avlbl=0, setevent ingestion of allowed events 101/105 only, getconfig datetime | Appendix “User Events” field mapping confirmed from the official PDF: Field-1=Event ID, Field-2=User ID, Field-3=Special Code, Field-4=Entry/Exit, Field-5=Door. Attendance is created ONLY from allowed events 101/105; denied (151+) and system/door events are ACKed and skipped (counted). Field-3 credential bits are NOT decoded this wave (method=UNKNOWN, raw query preserved). XML format is not implemented (text format=0 is forced at login). Enrollment/template commands are never issued (cmd-avlbl stays 0). |
| Mantra | BioFace MSD-series face+fingerprint terminals (MFS lineage) | Advertised “Auto Push” — wire format NOT published (SDK on-request) | PENDING (documented reason) + CONNECTOR_REQUIRED | none yet | Specs advertise Auto Push over TCP/IP, but Mantra publishes neither paths/fields/ACKs nor an open API definition, so no receiver is faked for it (master-prompt rule). Integration path: the LAN connector fetcher extension point (`fetchers` registry) once the format is captured from a lab unit or published; REST/ERP claims in marketing material are undocumented/unverified. |
| Realtime | Biometric attendance terminals, two families (ADMS-board models + T-series cloud-mode models) | ADMS push on some boards; proprietary FkWeb cloud mode on others (format unpublished) | PENDING (ADMS subset covered) | none yet | **Partial coverage via ADMS**: Realtime-branded ZKTeco-family terminals speak the standard ADMS protocol (`/iclock/**`) and are covered by the Wave BG ADMS receiver — register those units under the ZKTeco/eSSL ADMS rows. T304F/T52F-class terminals use a proprietary cloud mode whose wire format is not publicly documented — intentionally not implemented; never invent a protocol. Per-model confirmation required. |
| Hikvision | DS-K1T series face terminals | ISAPI event push (HTTP-host notification, JSON/XML) + AcsEvent search (`POST /ISAPI/AccessControl/AcsEvent?format=json`, HTTP Digest auth, major=5) | **PROTOCOL_DOCUMENTED** (prefixed receiver + LAN connector fetcher) | on hardware: none yet; platform: notification parse (JSON+XML), success minors 1/22/38/75/113 → punches, attendanceStatus direction, serialNo dedup (unit fixtures + live VendorPushIntegrationTest) | ISAPI fields vary by firmware generation; handler accepts documented field aliases (`employeeNoString`→numeric `employeeNo`, `majorEventType/minor`, combined `currentVerifyMode` strings stay UNKNOWN — never guessed). Device password for the connector fetcher lives only in the connector config on the office LAN — never on WorkzenHR servers, never expose the device to WAN. |
| Other / generic HTTP push | Any device that can POST JSON punches over HTTPS | Workzen generic push (`/api/v1/device/connectors/{id}/events`) | **PLATFORM VERIFIED (simulator)** | register, ingest, dedup, normalize, map, apply, audit — proven with `tools/biometric-simulator`, not with hardware | This is the integration contract every future adapter normalizes into. |

## First-verified-hardware procedure (rollout gate)

1. Procure one unit of a named model + record firmware version.
2. Capture the device's raw push/pull payloads against a lab server; add them (sanitized) as adapter fixtures + normalizer tests.
3. Implement the adapter behind the capability interface; record which of
   `connect/testConnection/getDeviceInformation/fetchAttendanceLogs/
   subscribeToEvents/getDeviceStatus/synchronizeTime/getCapabilities`
   actually work on that firmware — the rest stay explicitly unsupported.
4. Run `BIOMETRIC_TESTING.md` end-to-end on the physical unit; attach the
   run log (timestamps, event ids, resulting `attendance_record` row) to
   this matrix row and flip status to VERIFIED with date + tester.
5. Repeat per model+firmware. A VERIFIED row never implies siblings.

## Deliberately not claimed

- No fingerprint/face template sync, enrolment push, or device user-management is implemented or verified for any vendor. Default integration moves punch logs only. Vendor enrollment commands (ADMS `OPERLOG`/`BIODATA`/`FINGERTMP`, Matrix `getcmd`) are ACKed and discarded — never stored.
- No vendor SDK is bundled (Windows COM SDKs cannot run in this Linux/container environment and must not be faked).
- Cloud-direct device modes (device → WAN) are discouraged for every vendor; the connector pattern is the supported topology in `BIOMETRIC_CONNECTOR_SETUP.md`. The vendor receivers added in Wave BG still work best when the device can reach the server over HTTPS; the local connector remains the LAN-only fallback.

## Wave BG direct-push receivers (official vendor protocols, no hardware purchase)

A SaaS cannot buy and lab-test every vendor's physical terminal. Wave BG therefore implements receivers that speak each vendor's **official published push protocol** exactly as the device speaks it; the customer simply points the device's server URL at WorkZenHR. Authentication reuses the existing connector tokens (prefixed mode) or the registered device serial (root mode, see `BIOMETRIC_ARCHITECTURE.md`).

| Receiver | Official protocol source | Endpoints | Status |
|---|---|---|---|
| ZKTeco / eSSL ADMS | “Attendance PUSH Communication Protocol” (document dated 2024-07-12): GET `/iclock/cdata?SN=<serial>&options=all` handshake; POST `/iclock/cdata?SN=<serial>&table=ATTLOG&Stamp=` with tab-separated `PIN\tTime\tStatus\tVerify\tWorkcode`; ACKs `OK` / `OK: <stamp>`; GET `/iclock/ping`, `/iclock/getrequest`; POST `/iclock/devicecmd` | root `/iclock/**` and prefixed `/api/v1/vendors/{connectorToken}/iclock/**` | PROTOCOL_DOCUMENTED |
| Matrix COSEC PUSH | “COSEC DEVICES PUSH API GUIDE”, Version 1 (July 2019): GET `/login?device-type=&serial-no=` → `poll-interval=5 poll-duration=5 poll-count=3 status=1 format=0`; GET `/poll` → `cmd-avlbl=0 status=1`; GET `/setevent?…&evt_id=&date-…&time-…&field-1..5` → `status=1`; `/getconfig` config-id=1 datetime; minimal ACKs for getcmd/updatecmd/updateconfig | root `/login`, `/poll`, `/setevent`, … and prefixed `/api/v1/vendors/{connectorToken}/…` | PROTOCOL_DOCUMENTED |
| Hikvision ISAPI (Wave BH) | Official Hikvision ISAPI: AccessControllerEvent HTTP-host notification (`/ISAPI/Event/notification/httpHosts`, parameterFormatType JSON/XML, Digest or none) + AcsEvent search (`POST /ISAPI/AccessControl/AcsEvent?format=json`, major=5, fields `major/minor`, `time`, `employeeNoString`, `currentVerifyMode`, `serialNo`, `attendanceStatus`) | prefixed-only: `POST /api/v1/vendors/{connectorToken}/hikvision/events?serial=<device-serial>` → `200 status=1` (failures `status=0`); connector `hikvision-isapi` fetcher polls AcsEvent over the LAN with stdlib Digest auth + serialNo cursor file | PROTOCOL_DOCUMENTED |

Wave BH note on fidelity: notification/search payloads vary across firmware generations in *spelling of a few fields*; the parser accepts the official aliases and preserves the raw payload verbatim, so an unexpected variant degrades to a counted skip — never to a guessed punch. |

Both receivers feed the unchanged canonical pipeline (device-binding → normalize → dedup → map → interpret → attendance apply → checkpoint/audit). Malformed-only batches are still ACKed (poison-event isolation) and counted, never silently dropped. Responses are vendor-exact plain text — devices do not parse JSON. Root mode (`/iclock/**`) resolves devices by serial globally; a serial registered in two tenants is rejected as ambiguous rather than guessed. Prefixed mode (connector token in the URL path) is the preferred binding whenever the firmware accepts a full server URL with path.
