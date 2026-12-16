package com.workzenhr.modules.attendance.biometric.application;

import java.time.ZoneId;
import java.util.Optional;

/**
 * Vendor direct-push binding resolution (Wave BG). Devices push themselves
 * to official-format receiver endpoints; this service answers the two
 * authentication shapes without ever trusting a client-supplied tenant:
 *
 * <ul>
 *   <li><b>Prefixed mode</b> ({@code /api/v1/vendors/{connectorToken}/...}):
 *       the connector token already fixed tenant+connector (machine context);
 *       {@link #ensurePrefixedBinding} binds an unbound same-tenant device to
 *       that connector, and rejects a device bound to another connector.</li>
 *   <li><b>Root mode</b> ({@code /iclock/**}, Matrix root paths):
 *       {@link #resolveBySerial} resolves the device GLOBALLY by serial under
 *       platform scope (before any tenant binding exists) and derives the
 *       tenant from the device row. Serials are per-tenant unique only —
 *       zero or multiple enabled matches means reject, never guess.</li>
 * </ul>
 */
public interface DirectPushService {

    /** Server-derived machine binding for one resolved device. */
    record DirectPushBinding(MachineAuthContext machine, String deviceId) {
    }

    /**
     * Root mode: resolve a device serial globally. Returns empty when the
     * serial is unknown, disabled everywhere, or ambiguous across tenants.
     * On success the device is bound to its existing connector/link, or to a
     * lazily-created per-tenant system connector ("Direct push").
     */
    Optional<DirectPushBinding> resolveBySerial(String serialNumber);

    /**
     * Prefixed mode: verify (and if needed create) the binding between the
     * token-derived connector and the named same-tenant device.
     *
     * @throws com.workzenhr.common.BusinessException 403 when the device is
     *         unknown in this tenant, disabled, or bound to another connector
     */
    DirectPushBinding ensurePrefixedBinding(MachineAuthContext machine, String serialNumber);

    /** Tenant zone for vendor-local timestamps (EventNormalizer needs ISO-offset). */
    ZoneId zoneOf(String tenantId);

    /** Last-seen touch for handshake/poll paths (throttled to 60s per device). */
    void touchBySerial(MachineAuthContext machine, String serialNumber);
}
