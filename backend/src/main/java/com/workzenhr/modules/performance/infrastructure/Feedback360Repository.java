package com.workzenhr.modules.performance.infrastructure;

import com.workzenhr.modules.performance.domain.Feedback360;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Tenant-scoped 360 feedback reads for the cycle engine (V65). */
public interface Feedback360Repository extends JpaRepository<Feedback360, String> {

    Optional<Feedback360> findByIdAndTenantId(String id, String tenantId);

    List<Feedback360> findByTenantIdAndParticipantIdOrderByCreatedAtAsc(String tenantId, String participantId);

    List<Feedback360> findByTenantIdAndRaterEmployeeIdAndStatusOrderByCreatedAtAsc(String tenantId,
                                                                                  String raterEmployeeId,
                                                                                  String status);

    List<Feedback360> findByTenantIdAndCycleId(String tenantId, String cycleId);

    Optional<Feedback360> findByTenantIdAndParticipantIdAndRaterEmployeeId(String tenantId, String participantId,
                                                                           String raterEmployeeId);
}
