package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.Announcement;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link Announcement} - mirrors announcement.repository.server.ts. */
@Repository
public interface AnnouncementRepository extends JpaRepository<Announcement, String> {

    Optional<Announcement> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /**
     * Visible to the caller: ALL audience, DEPARTMENT targeting the caller's
     * own department, or CUSTOM matching one of the caller's org dimensions
     * (department / location / designation). Future-scheduled rows are hidden
     * until due. Ordered pinned-first, then newest published.
     */
    @Query("""
            select a from Announcement a
            where a.tenantId = :tenantId
              and a.deletedAt is null
              and (a.scheduledAt is null or a.scheduledAt <= :now)
              and (a.audience = 'ALL'
                   or (a.audience = 'DEPARTMENT' and a.departmentId = :departmentId)
                   or (a.audience = 'CUSTOM' and exists (
                        select t from AudienceTarget t
                        where t.ownerType = 'ANNOUNCEMENT' and t.ownerId = a.id
                          and ((t.targetType = 'DEPARTMENT' and t.targetId = :departmentId)
                            or (t.targetType = 'LOCATION' and t.targetId = :locationId)
                            or (t.targetType = 'DESIGNATION' and t.targetId = :designationId)))))
            order by a.pinned desc, a.publishedAt desc
            """)
    Page<Announcement> findVisibleAnnouncements(@Param("tenantId") String tenantId,
                                                @Param("departmentId") String departmentId,
                                                @Param("locationId") String locationId,
                                                @Param("designationId") String designationId,
                                                @Param("now") Instant now,
                                                Pageable pageable);
}
