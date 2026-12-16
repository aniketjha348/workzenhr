package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.AnnouncementAck;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link AnnouncementAck} - idempotent ack upsert target. */
@Repository
public interface AnnouncementAckRepository extends JpaRepository<AnnouncementAck, String> {

    Optional<AnnouncementAck> findByAnnouncementIdAndUserId(String announcementId, String userId);

    boolean existsByAnnouncementIdAndUserId(String announcementId, String userId);

    long countByAnnouncementId(String announcementId);

    List<AnnouncementAck> findByTenantIdAndAnnouncementIdIn(String tenantId, List<String> announcementIds);
}
