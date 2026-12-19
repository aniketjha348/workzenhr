package com.workzenhr.modules.performance.infrastructure;

import com.workzenhr.modules.performance.domain.CycleParticipant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Tenant-scoped cycle participant reads for the cycle engine (V65). */
public interface CycleParticipantRepository extends JpaRepository<CycleParticipant, String> {

    Optional<CycleParticipant> findByIdAndTenantId(String id, String tenantId);

    List<CycleParticipant> findByTenantIdAndCycleIdOrderByCreatedAtAsc(String tenantId, String cycleId);

    Optional<CycleParticipant> findByTenantIdAndCycleIdAndEmployeeId(String tenantId, String cycleId,
                                                                     String employeeId);

    List<CycleParticipant> findByTenantIdAndEmployeeId(String tenantId, String employeeId);

    List<CycleParticipant> findByTenantIdAndReviewerId(String tenantId, String reviewerId);
}
