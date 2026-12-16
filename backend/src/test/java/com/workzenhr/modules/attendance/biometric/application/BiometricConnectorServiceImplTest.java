package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.TokenMintedDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.modules.attendance.biometric.domain.ConnectorStatus;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BiometricConnectorServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneOffset.UTC);
    private static final BiometricActorContext ACTOR = new BiometricActorContext(TENANT, "hr@example.com", "HR_ADMIN");

    @Mock private BiometricConnectorRepository connectorRepository;
    @Mock private BiometricConnectorDeviceRepository connectorDeviceRepository;
    @Mock private BiometricDeviceRepository deviceRepository;
    @Mock private TenantAuditPort tenantAuditPort;

    private BiometricConnectorServiceImpl service;
    private final ConnectorTokenService tokenService = new ConnectorTokenService();

    @BeforeEach
    void setUp() {
        service = new BiometricConnectorServiceImpl(
                connectorRepository, connectorDeviceRepository, deviceRepository,
                tokenService, tenantAuditPort, CLOCK);
    }

    private BiometricConnector connector(String id, ConnectorStatus status) {
        BiometricConnector connector = new BiometricConnector(TENANT, "Gate-PC");
        connector.setId(id);
        connector.setStatus(status);
        connector.setCreatedAt(CLOCK.instant());
        connector.setUpdatedAt(CLOCK.instant());
        return connector;
    }

    @Test
    void mintStoresOnlyHashAndReturnsPlaintextOnce() {
        BiometricConnector connector = connector("conn-1", ConnectorStatus.ACTIVE);
        when(connectorRepository.findByIdAndTenantId("conn-1", TENANT)).thenReturn(Optional.of(connector));
        when(connectorRepository.save(any(BiometricConnector.class))).thenAnswer(inv -> inv.getArgument(0));

        TokenMintedDto minted = service.mintToken(ACTOR, "conn-1");

        assertThat(minted.token()).startsWith(ConnectorTokenService.TOKEN_PREFIX);
        assertThat(connector.getApiTokenHash()).isEqualTo(tokenService.hashToken(minted.token()));
        assertThat(connector.getApiTokenHash()).doesNotContain(minted.token());
        ArgumentCaptor<String> summary = ArgumentCaptor.forClass(String.class);
        verify(tenantAuditPort).write(org.mockito.ArgumentMatchers.eq(TENANT), any(), any(),
                org.mockito.ArgumentMatchers.eq("biometric.connector.token_minted"),
                org.mockito.ArgumentMatchers.eq("BIOMETRIC_CONNECTOR"),
                org.mockito.ArgumentMatchers.eq("conn-1"), summary.capture(), any());
        assertThat(summary.getValue()).doesNotContain(minted.token());
    }

    @Test
    void rotateReplacesHashSoOldTokenStopsWorking() {
        BiometricConnector connector = connector("conn-1", ConnectorStatus.ACTIVE);
        connector.setApiTokenHash(tokenService.hashToken("old-token"));
        when(connectorRepository.findByIdAndTenantId("conn-1", TENANT)).thenReturn(Optional.of(connector));
        when(connectorRepository.save(any(BiometricConnector.class))).thenAnswer(inv -> inv.getArgument(0));

        TokenMintedDto rotated = service.rotateToken(ACTOR, "conn-1");

        assertThat(connector.getApiTokenHash()).isNotEqualTo(tokenService.hashToken("old-token"));
        assertThat(connector.getApiTokenHash()).isEqualTo(tokenService.hashToken(rotated.token()));
    }

    @Test
    void revokedConnectorCannotMintAndDoesNotAuthenticate() {
        BiometricConnector connector = connector("conn-1", ConnectorStatus.REVOKED);
        when(connectorRepository.findByIdAndTenantId("conn-1", TENANT)).thenReturn(Optional.of(connector));

        assertThatThrownBy(() -> service.mintToken(ACTOR, "conn-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("revoked");

        BiometricConnector revokedWithHash = connector("conn-9", ConnectorStatus.REVOKED);
        revokedWithHash.setApiTokenHash(tokenService.hashToken("tok"));
        when(connectorRepository.findByApiTokenHash(tokenService.hashToken("tok")))
                .thenReturn(Optional.of(revokedWithHash));
        assertThat(service.authenticateByTokenHash(tokenService.hashToken("tok"))).isEmpty();
    }

    @Test
    void revokeClearsHashAndFlipsStatus() {
        BiometricConnector connector = connector("conn-1", ConnectorStatus.ACTIVE);
        connector.setApiTokenHash(tokenService.hashToken("tok"));
        when(connectorRepository.findByIdAndTenantId("conn-1", TENANT)).thenReturn(Optional.of(connector));
        when(connectorRepository.save(any(BiometricConnector.class))).thenAnswer(inv -> inv.getArgument(0));

        var dto = service.revokeConnector(ACTOR, "conn-1");

        assertThat(dto.status()).isEqualTo("REVOKED");
        assertThat(dto.hasToken()).isFalse();
        assertThat(connector.getApiTokenHash()).isNull();
        verify(connectorRepository).save(connector);
    }

    @Test
    void authenticateByHashReturnsOnlyActiveConnector() {
        BiometricConnector connector = connector("conn-1", ConnectorStatus.ACTIVE);
        connector.setApiTokenHash("hash-1");
        when(connectorRepository.findByApiTokenHash("hash-1")).thenReturn(Optional.of(connector));

        assertThat(service.authenticateByTokenHash("hash-1")).contains(connector);
        assertThat(service.authenticateByTokenHash(" ")).isEmpty();
        verify(connectorRepository, never()).findByApiTokenHash("");
    }
}
