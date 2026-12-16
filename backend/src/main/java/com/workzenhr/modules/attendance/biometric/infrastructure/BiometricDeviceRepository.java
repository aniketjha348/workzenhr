package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Tenant-scoped device reads. Every finder carries the tenant predicate. */
@Repository
public interface BiometricDeviceRepository extends JpaRepository<BiometricDevice, String> {

    List<BiometricDevice> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<BiometricDevice> findByIdAndTenantId(String id, String tenantId);

    Optional<BiometricDevice> findByTenantIdAndSerialNumber(String tenantId, String serialNumber);

    /**
     * GLOBAL serial lookup (Wave BG root-mode direct push, pre-auth only).
     * Serial numbers are unique per tenant, not globally, so callers MUST use
     * this only before any tenant binding exists (platform scope) and must
     * reject when the result is not exactly one enabled device — never guess
     * a tenant from a duplicate serial.
     */
    List<BiometricDevice> findBySerialNumber(String serialNumber);

    List<BiometricDevice> findByTenantIdAndConnectorId(String tenantId, String connectorId);

    List<BiometricDevice> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    boolean existsByTenantIdAndSerialNumber(String tenantId, String serialNumber);

    long countByTenantId(String tenantId);

    long countByTenantIdAndStatus(String tenantId, String status);
}
