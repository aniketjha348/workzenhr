package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.FeedPost;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Tenant-scoped feed post access (issue #117). */
@Repository
public interface FeedPostRepository extends JpaRepository<FeedPost, String> {

    Page<FeedPost> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Optional<FeedPost> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);
}
