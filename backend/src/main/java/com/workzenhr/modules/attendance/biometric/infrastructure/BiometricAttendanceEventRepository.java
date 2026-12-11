package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricAttendanceEvent;
import com.workzenhr.modules.attendance.biometric.domain.EventStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Normalized event rows (tenant-scoped; sync history + failed/unmapped views). */
@Repository
public interface BiometricAttendanceEventRepository extends JpaRepository<BiometricAttendanceEvent, String> {

    Optional<BiometricAttendanceEvent> findByIdAndTenantId(String id, String tenantId);

    Optional<BiometricAttendanceEvent> findByTenantIdAndRawEventId(String tenantId, String rawEventId);

    Page<BiometricAttendanceEvent> findByTenantIdOrderByOccurredAtDesc(String tenantId, Pageable pageable);

    Page<BiometricAttendanceEvent> findByTenantIdAndStatusOrderByOccurredAtDesc(
            String tenantId, EventStatus status, Pageable pageable);

    Page<BiometricAttendanceEvent> findByTenantIdAndDeviceIdOrderByOccurredAtDesc(
            String tenantId, String deviceId, Pageable pageable);

    /** Distinct device employee codes with UNMAPPED events (quick-remap queue). */
    List<BiometricAttendanceEvent> findByTenantIdAndStatusOrderByOccurredAtDesc(
            String tenantId, EventStatus status);

    long countByTenantIdAndStatus(String tenantId, EventStatus status);

    long countByTenantIdAndStatusAndEmployeeId(String tenantId, EventStatus status, String employeeId);

    long countByTenantId(String tenantId);
}
