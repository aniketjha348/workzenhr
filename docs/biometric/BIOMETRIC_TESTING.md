# Biometric Testing

Wave BF. Evidence standard: every layer below runs in this repo; a simulator
pass proves the **platform contract**, never physical-device compatibility
(see `BIOMETRIC_VENDOR_COMPATIBILITY.md`).

## Unit tests (offline, mocked repositories)

| Test | Covers |
|---|---|
| `EventNormalizerTest` | offset parsing, unknown kind/method never guessed, invalid/future/stale rejection, payload-hash stability + method sensitivity |
| `PunchInterpreterTest` | EXPLICIT_ONLY / FIRST_IN_THEN_OUT / ALTERNATING, explicit kinds always win, null-policy default |
| `ConnectorTokenServiceTest` | mint prefix/uniqueness, stable SHA-256 hash (plaintext never stored), blank handling, bearer extraction order |
| `BiometricDeviceServiceImplTest` | create + audit, duplicate serial 409, unknown model, cross-tenant connector reject, honest test-connection (PENDING_VERIFICATION vs simulator-only REACHABLE) |
| `BiometricConnectorServiceImplTest` | hash-only storage, plaintext-once, rotate kills old token, revoke clears hash + refuses mint, ACTIVE-only authenticate |
| `BiometricMappingServiceImplTest` | create, reassignment closes prior row (history), same-employee idempotence, cross-tenant employee reject, CSV partial success with per-row errors |
| `BiometricEventServiceImplTest` | apply-once with source BIOMETRIC, duplicate replay, unmapped, auto-map, invalid-timestamp FAILED row, foreign-device whole-batch 403, EXPLICIT_ONLY unknown -> CONFLICT, FIRST_IN unknown -> check-in, checkout claim, missing machine context fails loud |
| `SchemaBaselineTest` (guard) | every entity table exists in some migration (V1 frozen; V2+ additive) |
| `AdmsAttlogParserTest` (Wave BG) | official-format ATTLOG lines, status 0–5 → IN/OUT/UNKNOWN table, verify-code table (palm 25 → UNKNOWN), malformed-line skipping counted, extra columns ignored |
| `MatrixSetEventParserTest` (Wave BG) | allowed events 101/105 only; denied/system events skipped; field-4 entry/exit; seq-rollover external-id uniqueness; malformed params |
| `DirectPushServiceImplTest` (Wave BG) | serial resolution (unique/disabled/ambiguous reject), lazy “Direct push” system connector create+link, prefixed-mode binding (unbound link / other-connector 403 / disabled 403), tenant-zone resolution, touch throttling |
| `VendorAuthFilterTest` (Wave BG) | prefixed token: valid → machine holders set/cleared; wrong token → ADMS 403 `ERROR` / Matrix 200 `status=0`; root serial: unknown → reject, known → holders set; host-tenant context restored after global lookup |
| `HikvisionEventParserTest` (Wave BH, 7) | official ISAPI shapes: notification JSON (major=5 minor=75 face + attendanceStatus), AcsEvent search filtering (success minors 1/22/38/75/113 only; denied/door/stranger skipped counted), XML notification tags, offset-less time → tenant-zone conversion, numeric `employeeNo` fallback, combo verify modes stay UNKNOWN, malformed counted never guessed |
| Connector `test_hikvision_fetcher.py` (Wave BH, 11 checks, pure-function) | AcsEvent normalizer: success-minor filtering, attendanceStatus direction, external id `hik-{serialNo}`, persisted serialNo cursor prevents replays, Digest header RFC 2617 shape |

## Integration tests (live PostgreSQL 16, opt-in)

Env contract (same as the other suites):

```text
docker run -d --rm --name workzenhr-it-db \
  -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5547:5432 postgres:16-alpine
export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr
export WORKZENHR_VERIFY_DB_USERNAME=postgres
export WORKZENHR_VERIFY_DB_PASSWORD=verify
```

| Test | Proves |
|---|---|
| `SchemaMigrationVerificationTest` | Flyway V1–V9 on a **fresh** DB + Hibernate validate against all entities (Wave BG: V8 = catalogue status updates + global serial index, no new table; Wave BH: V9 = catalogue updates only, no new table) |
| `BiometricIntegrationTest` | full pipeline: register device+connector -> link -> mint -> authenticate -> ingest APPLIED (one BIOMETRIC attendance row) -> replay DUPLICATE -> UNMAPPED -> map -> reprocess CONFLICT (no overwrite) -> machine-binding cross-tenant invisibility at the DB layer |
| `VendorPushIntegrationTest` (4, Wave BG+BH) | ADMS ATTLOG applies once via root serial binding (lazy system connector) -> replay DUPLICATE, still one BIOMETRIC row; Matrix setevent applies via prefixed token binding (real connector row); Hikvision notification (official-format JSON, prefixed mode + real connector/token) applies once -> replay DUPLICATE via `hik-{serialNo}` external id; same serial in two tenants -> root resolution rejects (ambiguous, never guessed) |
| `RlsTenantIsolationIntegrationTest` (8) | V2 RLS regressions still green with V7 present |
| `TenantHostBindingIntegrationTest` (18), `PayrollAuthorizationIntegrationTest` (4), `TenantScopedFlowsIntegrationTest` (8) | identity/payroll/tenant-flow regressions |

Without the env vars the live suites skip (45 skipped in the default unit
run — Wave BH total: **1015 run / 0 failures / 0 errors / 45 skipped**;
live regression on fresh PG16: SchemaMigration 1 + RLS 8 + host-binding 18
+ payroll-auth 4 + tenant-scoped 8 + biometric 2 + vendor-push 4 = **45/45**);
they are never silently counted as passed.

Connector fetcher evidence (Wave BH): `python test_hikvision_fetcher.py`
— 11/11 PASS pure-function checks (no device needed); a live Digest poll
against a physical terminal remains the first-punch acceptance lap.

## Connector / simulator (manual evidence)

```text
python simulator.py --config connector.json --employees EMP001
python connector.py --config connector.json --once
```

Expected: ingested batch reports applied=2 (IN+OUT), a second run reports
duplicates=2, and the dashboard counts move without any double-apply.
Offline behaviour: start the connector with the backend down — punches queue
in `outbox.sqlite3`; bring the backend up and they flush with backoff.

## Not covered (honest gaps)

- No physical device: vendor payload shapes are implemented from the
  vendors' official published protocols and proven with official-format
  fixtures + live pipeline tests, but real firmware quirks (field variance,
  TLS dial-out, clock behaviour) remain **unverified** — hence
  `PROTOCOL_DOCUMENTED`, never `HARDWARE_VERIFIED`.
- Vendor enrollment/template flows (ADMS OPERLOG/BIODATA/FINGERTMP, Matrix
  getcmd/updatecmd) are ACK-and-discard by design; enrolling users on the
  device stays a device-side/manual step.
- ConnectorAuthFilter rate-limit + 401/429 paths are covered by unit tests
  (`VendorAuthFilterTest` for the vendor filters) + the integration pipeline
  rather than a dedicated MockMvc suite in this wave.
- Browser-level UI verification of the Biometric tab was not performed;
  frontend evidence is typecheck + production build only.
