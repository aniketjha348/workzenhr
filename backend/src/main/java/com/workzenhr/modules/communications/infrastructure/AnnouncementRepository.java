package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.Announcement;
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
     * Visible to the caller: ALL audience, or DEPARTMENT targeting the
     * caller's own department. Ordered pinned-first, then newest published.
     */
    @Query("""
            select a from Announcement a
            where a.tenantId = :tenantId
              and a.deletedAt is null
              and (a.audience = 'ALL'
                   or (a.audience = 'DEPARTMENT' and a.departmentId = :departmentId))
            order by a.pinned desc, a.publishedAt desc
            """)
    Page<Announcement> findVisibleAnnouncements(@Param("tenantId") String tenantId,
                                                @Param("departmentId") String departmentId,
                                                Pageable pageable);
}
