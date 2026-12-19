package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.AnnouncementComment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link AnnouncementComment}. */
@Repository
public interface AnnouncementCommentRepository extends JpaRepository<AnnouncementComment, String> {

    List<AnnouncementComment> findByTenantIdAndAnnouncementIdOrderByCreatedAtAsc(
            String tenantId, String announcementId);

    Optional<AnnouncementComment> findByIdAndTenantIdAndAnnouncementId(
            String id, String tenantId, String announcementId);

    long countByTenantIdAndAnnouncementId(String tenantId, String announcementId);

    @org.springframework.data.jpa.repository.Query("""
            select c.announcementId, count(c)
            from AnnouncementComment c
            where c.tenantId = :tenantId and c.announcementId in :announcementIds
            group by c.announcementId
            """)
    java.util.List<Object[]> countByAnnouncementIds(@org.springframework.data.repository.query.Param("tenantId") String tenantId,
                                                    @org.springframework.data.repository.query.Param("announcementIds") java.util.List<String> announcementIds);
}
