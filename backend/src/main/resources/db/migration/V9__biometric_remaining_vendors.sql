-- =============================================================================
-- WorkZenHR -- V9: Remaining vendors (Wave BH) -- Hikvision, Mantra, Realtime
-- =============================================================================
-- No new tables (entity tables exist from V7; SchemaBaselineTest scans the
-- combined SQL). Catalogue status/notes updates only, driven by official
-- vendor documentation evidence:
--
--   * Hikvision DS-K1T (>= official ISAPI): receivers speak the documented
--     AccessControllerEvent notification + AcsEvent search formats ->
--     PROTOCOL_DOCUMENTED. NOT hardware verified (no lab unit here).
--   * Realtime: two documented families exist. ZKTeco-family models speak
--     ADMS push (/iclock/**) and are ALREADY covered by the Wave BG ADMS
--     receiver (register those units under the ZKTeco/eSSL ADMS model rows).
--     T-series models use Realtime's proprietary FkWeb cloud mode whose wire
--     format is NOT publicly documented -- no receiver is faked for it.
--   * Mantra: BioFace terminals advertise "Auto Push Technology", but neither
--     the push wire format (paths/fields/ACK) nor an open API spec is
--     published; the SDK is provided "on request". Inventing a protocol is
--     forbidden by the master prompt, so the row stays PENDING with the
--     documented reason below; the LAN connector fetcher extension point is
--     the integration path once Mantra publishes (or a lab unit is captured).
-- =============================================================================

UPDATE biometric_device_models
   SET verification_status = 'PROTOCOL_DOCUMENTED',
       protocol = 'HTTP_API',
       firmware_support = 'DS-K1T series (firmware generation specific) -- protocol documented, hardware unverified',
       notes = 'Official Hikvision ISAPI: AccessControllerEvent HTTP-host notification push (parameterFormatType JSON/XML) + AcsEvent search (/ISAPI/AccessControl/AcsEvent?format=json, major=5). Workzen prefixed receiver /api/v1/vendors/{connectorToken}/hikvision/events implemented (Wave BH); LAN connector fetcher polls AcsEvent with HTTP Digest auth. Success minors 1/22/38/75/113 become punches; direction from official attendanceStatus when sent, else device punchPolicy. NOT hardware verified -- first-live-punch acceptance still open.',
       updated_at = now()
 WHERE id = 'bio-model-hikvision-isapi';

UPDATE biometric_device_models
   SET verification_status = 'PENDING',
       firmware_support = 'OEM board specific -- ADMS subset documented, proprietary modes undocumented',
       notes = 'PARTIAL COVERAGE VIA ADMS: Realtime-branded ZKTeco-family terminals speak the standard ADMS push protocol (/iclock/**) -- those units are covered by the Wave BG ADMS receiver; register them under bio-model-zkteco-adms / bio-model-essl-adms. T304F/T52F-class models use a proprietary cloud mode (FkWeb) whose wire format is not publicly documented -- intentionally NOT implemented (no invented protocol). Per-model confirmation required.',
       updated_at = now()
 WHERE id = 'bio-model-realtime-push';

UPDATE biometric_device_models
   SET verification_status = 'PENDING',
       firmware_support = 'model specific -- push wire format not publicly documented',
       notes = 'BioFace terminals advertise Auto Push over TCP/IP, but Mantra does not publish the push wire format (paths/fields/ACKs); SDK is provided on request. No receiver faked: integration path is the LAN connector fetcher once the format is captured from a lab unit or published. Mantra REST/ERP adapters mentioned in marketing material are undocumented and unverified.',
       updated_at = now()
 WHERE id = 'bio-model-mantra-http';
