package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricConnectorDevice;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Connector<->device link rows (tenant-scoped). */
@Repository
public interface BiometricConnectorDeviceRepository extends JpaRepository<BiometricConnectorDevice, String> {

    List<BiometricConnectorDevice> findByTenantIdAndConnectorId(String tenantId, String connectorId);

    List<BiometricConnectorDevice> findByTenantIdAndDeviceId(String tenantId, String deviceId);

    Optional<BiometricConnectorDevice> findByTenantIdAndConnectorIdAndDeviceId(
            String tenantId, String connectorId, String deviceId);

    boolean existsByTenantIdAndConnectorIdAndDeviceId(String tenantId, String connectorId, String deviceId);
}
