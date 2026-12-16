package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorCreateRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.TokenMintedDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import java.util.List;
import java.util.Optional;

/** Connector CRUD + token lifecycle (Wave BF). Tenant always from the session actor. */
public interface BiometricConnectorService {

    List<ConnectorDto> listConnectors(BiometricActorContext context);

    ConnectorDto createConnector(BiometricActorContext context, ConnectorCreateRequest request);

    /** Mints (or re-mints) the connector token; plaintext returned exactly once. */
    TokenMintedDto mintToken(BiometricActorContext context, String connectorId);

    /** Rotates the token (old token stops working immediately). */
    TokenMintedDto rotateToken(BiometricActorContext context, String connectorId);

    /** Revokes the connector: token cleared, status REVOKED, machine auth fails from now on. */
    ConnectorDto revokeConnector(BiometricActorContext context, String connectorId);

    /** Links a device to a connector of the same tenant (idempotent). */
    void linkDevice(BiometricActorContext context, String connectorId, String deviceId);

    /** Machine surface: resolve a presented token hash to its ACTIVE connector row. */
    Optional<BiometricConnector> authenticateByTokenHash(String tokenHash);
}
