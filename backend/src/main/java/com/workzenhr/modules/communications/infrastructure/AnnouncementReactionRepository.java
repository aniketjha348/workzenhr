package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.AnnouncementReaction;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link AnnouncementReaction}. */
@Repository
public interface AnnouncementReactionRepository extends JpaRepository<AnnouncementReaction, String> {

    List<AnnouncementReaction> findByTenantIdAndAnnouncementId(String tenantId, String announcementId);

    List<AnnouncementReaction> findByTenantIdAndAnnouncementIdIn(String tenantId, List<String> announcementIds);

    Optional<AnnouncementReaction> findByAnnouncementIdAndUserIdAndEmoji(
            String announcementId, String userId, String emoji);
}
