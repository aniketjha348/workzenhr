# Biometric Security

Wave BF. Threat model in one line: an attacker who can talk to either surface
must not be able to (a) read or write another tenant's attendance, (b) forge
punches for a tenant they do not serve, or (c) extract anything biometric.

## Machine surface (`/api/v1/device/**`)

- **Connector bearer token**, minted in the admin UI, shown **once**,
  prefixed `bzk_conn_`. Only its SHA-256 hex hash is stored
  (`biometric_connectors.api_token_hash`, unique partial index).
- Lookup is hash-only; a revoked connector authenticates nothing (revoke
  clears the hash). Rotation replaces the hash — the old token dies at once.
- Tenant + connector come **only** from the token row
  (`MachineTenantContextHolder`); the filter clears it in a `finally`.
  Payload `tenantId` is never trusted; a URL/token connector mismatch is 403.
- `TenantScopedTransactionManager` checks the machine context **first**, so
  ingestion runs under TENANT scope (`workzenhr_app` + `app.tenant_id`
  set_config) and PostgreSQL RLS (ENABLE + FORCE) confines every read/write.
  Without this check machine requests would fall through to the platform
  BYPASSRLS binding — the ordering is a security invariant, covered by the
  live cross-tenant test.
- **Rate limiting:** per-connector token bucket (burst 600, refill 60/s) in
  `ConnectorAuthFilter` -> 429 + `Retry-After: 1`.
- Responses never echo the presented token.

## Admin surface

- Behind `ServerIdentityBoundaryFilter` (verified session + host tenant).
- Mutations and device/connector/token endpoints require
  `attendance:manage_devices` (OWNER wildcard; HR_ADMIN + HR_MANAGER by
  default role). Enforced server-side via `CurrentUserProvider.requireTenantUser`.
- Connector DTOs expose `hasToken` only — never the hash, never a token.
- Token mint/rotate/revoke and device/mapping changes write `tenant_audit_log`
  rows (actor email + opaque summary; **never** the token).

## Database layer (V7)

- 7 tenant tables: ENABLE + FORCE RLS, deny-by-default policy on
  `app.tenant_id`, CRUD grants to `workzenhr_app` (and platform).
- **Composite FKs** `(tenant_id, parent_id)` reference parent
  `(tenant_id, id)` unique indexes — cross-tenant device/connector/employee/
  attendance references are impossible even for the migrator role.
- Idempotency backstops: partial unique on `(tenant, device,
  external_event_id)`, unique on `(tenant, device, payload_hash)`, partial
  unique on the open mapping row per (tenant, device, code).
- Global catalogue (`biometric_device_models`): read-all SELECT policy for
  `workzenhr_app` (non-sensitive public vendor data); writes platform-only.

## Biometric data minimization

- **No fingerprint/face templates anywhere** — not in the schema, not in the
  connector, not in payloads. Punch logs only (`verificationMethod` is a label).
- Raw vendor payloads are kept verbatim in `biometric_raw_events` for audit
  and replay; they contain punch metadata, not templates.
- **Retention (Wave BI, scheduled):** raw payloads older than 30 days are
  purged by `BiometricRawPurgeWorkerJob` in the daily-ops batch (declared
  `WorkerJobPort` bean; same daily cron as every other handler). Only the
  `raw_payload` *text* is cleared — the raw rows survive (normalized rows
  hold a NOT NULL FK to them) together with the dedup hashes and audit
  metadata, so normalized/audit history is never lost. The job runs in
  platform scope (worker thread, BYPASSRLS), batches of 500, and reports
  the cleared count in its result message.

## Network

- Connector -> cloud is outbound HTTPS only; devices stay on the LAN.
- Device IPs/ports recorded at registration are labels for the admin —
  the platform never dials devices directly (vendor fetchers run in the
  connector on the LAN when built).

## Known gaps (honest list)

- Connector token bucket is in-process (per-instance); multi-instance
  deployments should move it to the shared Redis limiter.
- No mTLS/IP allowlist for connectors in Wave BF; token + TLS + rate limit
  carry the surface. Add per-connector IP allowlists if a deployment needs them.
- Token expiry is manual (rotate/revoke); no automatic TTL yet.
