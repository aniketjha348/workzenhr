package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.AnnouncementRead;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link AnnouncementRead} (read receipts). */
@Repository
public interface AnnouncementReadRepository extends JpaRepository<AnnouncementRead, String> {

    boolean existsByAnnouncementIdAndUserId(String announcementId, String userId);

    long countByAnnouncementId(String announcementId);

    List<AnnouncementRead> findByTenantIdAndAnnouncementIdIn(String tenantId, List<String> announcementIds);
}
