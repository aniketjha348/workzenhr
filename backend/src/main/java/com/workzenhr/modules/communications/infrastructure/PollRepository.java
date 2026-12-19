package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.Poll;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link Poll} - mirrors poll.repository.server.ts (MAX_LIST=50 applied by the service via Pageable). */
@Repository
public interface PollRepository extends JpaRepository<Poll, String> {

    Optional<Poll> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /**
     * Visible to the caller: ALL audience, DEPARTMENT targeting the caller's
     * own department, or CUSTOM matching one of the caller's org dimensions
     * (department / location / designation), newest first.
     */
    @Query("""
            select p from Poll p
            where p.tenantId = :tenantId
              and p.deletedAt is null
              and (p.audience = 'ALL'
                   or (p.audience = 'DEPARTMENT' and p.departmentId = :departmentId)
                   or (p.audience = 'CUSTOM' and exists (
                        select t from AudienceTarget t
                        where t.ownerType = 'POLL' and t.ownerId = p.id
                          and ((t.targetType = 'DEPARTMENT' and t.targetId = :departmentId)
                            or (t.targetType = 'LOCATION' and t.targetId = :locationId)
                            or (t.targetType = 'DESIGNATION' and t.targetId = :designationId)))))
            order by p.createdAt desc
            """)
    List<Poll> findVisiblePolls(@Param("tenantId") String tenantId,
                                @Param("departmentId") String departmentId,
                                @Param("locationId") String locationId,
                                @Param("designationId") String designationId,
                                Pageable pageable);
}
