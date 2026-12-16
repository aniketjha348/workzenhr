-- =============================================================================
-- WorkZenHR -- V8: Vendor direct-push receivers (Wave BG)
-- =============================================================================
-- No new tables (SchemaBaselineTest scans combined SQL; entity tables already
-- exist from V7). Catalogue status upgrades only + one global serial index.
--
-- Design (locked, docs/biometric/BIOMETRIC_VENDOR_COMPATIBILITY.md):
--   * Each vendor device pushes itself to a server URL set on the device --
--     the SaaS model. We implement OFFICIAL PROTOCOL receivers; customers
--     point their device at our URL. No physical units needed here.
--   * PRIMARY mode: prefixed /api/v1/vendors/{connectorToken}/... reuses the
--     existing connector bearer token (SHA-256 hash at rest); tenant is
--     derived server-side from the connector row ONLY.
--   * ROOT mode fallback: /iclock/** (ADMS firmware fixes this path) and the
--     Matrix root paths are resolved by device serial -- serials are unique
--     per tenant, NOT globally, so an ambiguous/unknown serial is REJECTED,
--     never guessed. Caveat: serial knowledge is weaker than the token.
--   * Root-mode devices bind to a per-tenant system connector lazily created
--     by DirectPushService (name 'Direct push', ACTIVE, no token hash).
--   * Status PROTOCOL_DOCUMENTED = receiver implemented + official-format
--     fixture tests pass. It is NEVER hardware-verified evidence: no lab
--     unit exists in this environment (see V7 header honesty rule).
--   * No enrollment/template handling: OPERLOG/BIODATA/FINGERTMP payloads are
--     ACKed and discarded, never stored.
-- =============================================================================

UPDATE biometric_device_models
   SET verification_status = 'PROTOCOL_DOCUMENTED',
       firmware_support = 'ADMS push firmware (model specific) -- protocol documented, hardware unverified',
       notes = 'Official ZKTeco "Attendance PUSH Communication Protocol" (2024-07-12): /iclock/cdata handshake + ATTLOG tab-separated push, OK: <stamp> ACKs. Workzen receiver implemented (Wave BG); fixture-replayed in tests. NOT hardware verified -- first-live-punch acceptance still open.',
       updated_at = now()
 WHERE id = 'bio-model-zkteco-adms';

UPDATE biometric_device_models
   SET verification_status = 'PROTOCOL_DOCUMENTED',
       firmware_support = 'eSSL OEM ADMS firmware (model specific) -- protocol documented, hardware unverified',
       notes = 'eSSL OEM terminals speak the same ADMS push protocol as ZKTeco (official ADMS protocol doc). Workzen receiver implemented (Wave BG); fixture-replayed in tests. NOT hardware verified -- OEM firmware quirks per model remain an open acceptance item.',
       updated_at = now()
 WHERE id = 'bio-model-essl-adms';

UPDATE biometric_device_models
   SET verification_status = 'PROTOCOL_DOCUMENTED',
       firmware_support = 'COSEC series firmware (series specific) -- protocol documented, hardware unverified',
       notes = 'Official Matrix "COSEC DEVICES PUSH API GUIDE" (v1, July 2019): /login (format=0 text forced), /poll, /setevent with appendix field mapping (Field-1=Event ID, Field-2=User ID, Field-3=Special Code, Field-4=Entry/Exit, Field-5=Door); attendance only for allowed events 101/105. Workzen receiver implemented (Wave BG); fixture-replayed in tests. XML format is a documented limitation. NOT hardware verified.',
       updated_at = now()
 WHERE id = 'bio-model-matrix-http';

-- Global serial lookup support for root-mode pre-auth resolution
-- (non-unique by design: serials are per-tenant unique only).
CREATE INDEX IF NOT EXISTS idx_biometric_devices_serial_global
    ON biometric_devices (serial_number);
