package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.AnnouncementAttachment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link AnnouncementAttachment}. */
@Repository
public interface AnnouncementAttachmentRepository extends JpaRepository<AnnouncementAttachment, String> {

    List<AnnouncementAttachment> findByTenantIdAndAnnouncementIdOrderByCreatedAtAsc(
            String tenantId, String announcementId);

    List<AnnouncementAttachment> findByTenantIdAndAnnouncementIdInOrderByCreatedAtAsc(
            String tenantId, List<String> announcementIds);

    Optional<AnnouncementAttachment> findByIdAndTenantIdAndAnnouncementId(
            String id, String tenantId, String announcementId);
}
