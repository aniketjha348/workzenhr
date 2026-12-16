package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorCreateRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.TokenMintedDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnectorDevice;
import com.workzenhr.modules.attendance.biometric.domain.ConnectorStatus;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Connector CRUD + token lifecycle (Wave BF). Tokens are minted/rotated
 * server-side and stored only as SHA-256 hashes; plaintext crosses the API
 * exactly once per mint/rotate. Revocation clears the hash and flips status
 * so {@link #authenticateByTokenHash} fails closed.
 */
@Service
@Transactional
public class BiometricConnectorServiceImpl implements BiometricConnectorService {

    private final BiometricConnectorRepository connectorRepository;
    private final BiometricConnectorDeviceRepository connectorDeviceRepository;
    private final BiometricDeviceRepository deviceRepository;
    private final ConnectorTokenService tokenService;
    private final TenantAuditPort tenantAuditPort;
    private final Clock clock;

    public BiometricConnectorServiceImpl(
            BiometricConnectorRepository connectorRepository,
            BiometricConnectorDeviceRepository connectorDeviceRepository,
            BiometricDeviceRepository deviceRepository,
            ConnectorTokenService tokenService,
            TenantAuditPort tenantAuditPort,
            Clock clock) {
        this.connectorRepository = Objects.requireNonNull(connectorRepository);
        this.connectorDeviceRepository = Objects.requireNonNull(connectorDeviceRepository);
        this.deviceRepository = Objects.requireNonNull(deviceRepository);
        this.tokenService = Objects.requireNonNull(tokenService);
        this.tenantAuditPort = Objects.requireNonNull(tenantAuditPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConnectorDto> listConnectors(BiometricActorContext context) {
        String tenantId = requireTenantId(context);
        return connectorRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(ConnectorDto::from)
                .toList();
    }

    @Override
    public ConnectorDto createConnector(BiometricActorContext context, ConnectorCreateRequest request) {
        String tenantId = requireTenantId(context);
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Connector name is required.");
        }
        BiometricConnector connector = new BiometricConnector(tenantId, request.name().trim());
        connector.setVersion(request.version() == null || request.version().isBlank()
                ? null : request.version().trim());
        if (request.pollIntervalSeconds() != null) {
            if (request.pollIntervalSeconds() < 5 || request.pollIntervalSeconds() > 3600) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "pollIntervalSeconds must be between 5 and 3600.");
            }
            connector.setPollIntervalSeconds(request.pollIntervalSeconds());
        }
        Instant now = clock.instant();
        connector.setCreatedAt(now);
        connector.setUpdatedAt(now);
        BiometricConnector saved = connectorRepository.save(connector);
        audit(context, "biometric.connector.created", saved.getId(),
                "Created biometric connector " + saved.getName() + ".");
        return ConnectorDto.from(saved);
    }

    @Override
    public TokenMintedDto mintToken(BiometricActorContext context, String connectorId) {
        return issueToken(context, connectorId, "biometric.connector.token_minted", "Minted connector token for ");
    }

    @Override
    public TokenMintedDto rotateToken(BiometricActorContext context, String connectorId) {
        return issueToken(context, connectorId, "biometric.connector.token_rotated", "Rotated connector token for ");
    }

    private TokenMintedDto issueToken(
            BiometricActorContext context, String connectorId, String action, String summaryPrefix) {
        String tenantId = requireTenantId(context);
        BiometricConnector connector = requireConnector(tenantId, connectorId);
        if (connector.getStatus() == ConnectorStatus.REVOKED) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Connector is revoked; create a new connector instead of minting a token.");
        }
        String token = tokenService.mintToken();
        Instant now = clock.instant();
        connector.setApiTokenHash(tokenService.hashToken(token));
        connector.setTokenRotatedAt(now);
        connector.setUpdatedAt(now);
        connectorRepository.save(connector);
        audit(context, action, connector.getId(), summaryPrefix + connector.getName() + ".");
        return new TokenMintedDto(connector.getId(), token, now);
    }

    @Override
    public ConnectorDto revokeConnector(BiometricActorContext context, String connectorId) {
        String tenantId = requireTenantId(context);
        BiometricConnector connector = requireConnector(tenantId, connectorId);
        connector.setStatus(ConnectorStatus.REVOKED);
        connector.setApiTokenHash(null);
        connector.setUpdatedAt(clock.instant());
        BiometricConnector saved = connectorRepository.save(connector);
        audit(context, "biometric.connector.revoked", saved.getId(),
                "Revoked biometric connector " + saved.getName() + ".");
        return ConnectorDto.from(saved);
    }

    @Override
    public void linkDevice(BiometricActorContext context, String connectorId, String deviceId) {
        String tenantId = requireTenantId(context);
        requireConnector(tenantId, connectorId);
        if (deviceId == null || deviceId.isBlank()
                || deviceRepository.findByIdAndTenantId(deviceId.trim(), tenantId).isEmpty()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Biometric device not found.");
        }
        if (!connectorDeviceRepository.existsByTenantIdAndConnectorIdAndDeviceId(
                tenantId, connectorId, deviceId.trim())) {
            BiometricConnectorDevice link = new BiometricConnectorDevice(tenantId, connectorId, deviceId.trim());
            link.setCreatedAt(clock.instant());
            connectorDeviceRepository.save(link);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BiometricConnector> authenticateByTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.isBlank()) {
            return Optional.empty();
        }
        return connectorRepository.findByApiTokenHash(tokenHash)
                .filter(connector -> connector.getStatus() == ConnectorStatus.ACTIVE);
    }

    private BiometricConnector requireConnector(String tenantId, String connectorId) {
        if (connectorId == null || connectorId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "connectorId is required.");
        }
        return connectorRepository.findByIdAndTenantId(connectorId.trim(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Connector not found."));
    }

    private void audit(BiometricActorContext context, String action, String entityId, String summary) {
        tenantAuditPort.write(context.tenantId(), context.actorEmail(), context.actorRole(),
                action, "BIOMETRIC_CONNECTOR", entityId, summary, null);
    }

    private static String requireTenantId(BiometricActorContext context) {
        if (context == null || context.tenantId() == null || context.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return context.tenantId().trim();
    }
}
