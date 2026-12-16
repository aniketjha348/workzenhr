package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Tenant-scoped connector reads + machine-token hash lookup (device surface). */
@Repository
public interface BiometricConnectorRepository extends JpaRepository<BiometricConnector, String> {

    List<BiometricConnector> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<BiometricConnector> findByIdAndTenantId(String id, String tenantId);

    /** Machine auth: resolve a presented token hash to its connector row (tenant derived server-side). */
    Optional<BiometricConnector> findByApiTokenHash(String apiTokenHash);

    /** Direct-push system connector lookup (Wave BG root mode; name = "Direct push"). */
    Optional<BiometricConnector> findByTenantIdAndName(String tenantId, String name);

    long countByTenantId(String tenantId);
}
