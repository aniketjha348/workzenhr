package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.FeedPostReaction;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Feed post reactions, unique per (post, user, emoji). */
@Repository
public interface FeedPostReactionRepository extends JpaRepository<FeedPostReaction, String> {

    List<FeedPostReaction> findByTenantIdAndPostIdIn(String tenantId, List<String> postIds);

    List<FeedPostReaction> findByTenantIdAndPostId(String tenantId, String postId);

    Optional<FeedPostReaction> findByPostIdAndUserIdAndEmoji(String postId, String userId, String emoji);
}
