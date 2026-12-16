package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;

/**
 * Server-derived machine identity for the device surface (Wave BF).
 *
 * <p>Populated by {@code ConnectorAuthFilter} from the connector token hash
 * lookup — {@code tenantId} and {@code connectorId} come ONLY from the
 * connector row, never from a request body/header. {@code actorEmail} is the
 * machine actor used in audit rows (e.g. {@code connector:<connectorId>}).
 */
public record MachineAuthContext(String tenantId, String connectorId, String actorEmail) {

    /** Builds the machine actor label used for audit rows. */
    public static MachineAuthContext of(String tenantId, String connectorId) {
        return new MachineAuthContext(tenantId, connectorId, "connector:" + connectorId);
    }

    /** Fails loudly when a device controller runs without machine auth (filter mis-wiring). */
    public static MachineAuthContext require(MachineAuthContext context) {
        if (context == null || context.tenantId() == null || context.tenantId().isBlank()
                || context.connectorId() == null || context.connectorId().isBlank()) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Connector authentication is required.");
        }
        return context;
    }
}
