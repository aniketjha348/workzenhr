package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.AudienceTarget;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for the shared {@link AudienceTarget} table. */
@Repository
public interface AudienceTargetRepository extends JpaRepository<AudienceTarget, String> {

    List<AudienceTarget> findByTenantIdAndOwnerTypeAndOwnerIdOrderByCreatedAtAsc(
            String tenantId, String ownerType, String ownerId);

    List<AudienceTarget> findByTenantIdAndOwnerTypeAndOwnerIdInOrderByCreatedAtAsc(
            String tenantId, String ownerType, List<String> ownerIds);

    void deleteByTenantIdAndOwnerTypeAndOwnerId(String tenantId, String ownerType, String ownerId);
}
