package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricSyncCheckpoint;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Sync checkpoints (tenant-scoped; one row per connector+device pair). */
@Repository
public interface BiometricSyncCheckpointRepository extends JpaRepository<BiometricSyncCheckpoint, String> {

    Optional<BiometricSyncCheckpoint> findByTenantIdAndConnectorIdAndDeviceId(
            String tenantId, String connectorId, String deviceId);

    List<BiometricSyncCheckpoint> findByTenantIdOrderByUpdatedAtDesc(String tenantId);
}
