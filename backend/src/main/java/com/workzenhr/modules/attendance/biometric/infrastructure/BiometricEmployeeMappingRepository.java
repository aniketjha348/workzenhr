package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricEmployeeMapping;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Tenant-scoped employee mapping reads (current row = validTo IS NULL). */
@Repository
public interface BiometricEmployeeMappingRepository extends JpaRepository<BiometricEmployeeMapping, String> {

    Optional<BiometricEmployeeMapping> findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(
            String tenantId, String deviceId, String deviceEmployeeCode);

    List<BiometricEmployeeMapping> findByTenantIdAndDeviceIdOrderByDeviceEmployeeCodeAsc(
            String tenantId, String deviceId);

    /** Full history for one device code (reassignment audit). */
    List<BiometricEmployeeMapping> findByTenantIdAndDeviceIdAndDeviceEmployeeCodeOrderByValidFromDesc(
            String tenantId, String deviceId, String deviceEmployeeCode);

    Page<BiometricEmployeeMapping> findByTenantIdAndValidToIsNullOrderByDeviceEmployeeCodeAsc(
            String tenantId, Pageable pageable);

    boolean existsByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(
            String tenantId, String deviceId, String deviceEmployeeCode);
}
