package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.PollVote;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link PollVote} - one vote per user per poll (unique poll_id + user_id). */
@Repository
public interface PollVoteRepository extends JpaRepository<PollVote, String> {

    Optional<PollVote> findByPollIdAndUserId(String pollId, String userId);

    List<PollVote> findByPollIdInAndUserId(List<String> pollIds, String userId);

    /** Rows are {@code [optionId, voteCount]}. */
    @Query("""
            select v.optionId, count(v) from PollVote v
            where v.tenantId = :tenantId and v.pollId = :pollId
            group by v.optionId
            """)
    List<Object[]> countVotesByOptionForPoll(@Param("tenantId") String tenantId, @Param("pollId") String pollId);

    /** Rows are {@code [optionId, voteCount]} across the given polls. */
    @Query("""
            select v.optionId, count(v) from PollVote v
            where v.tenantId = :tenantId and v.pollId in :pollIds
            group by v.optionId
            """)
    List<Object[]> countVotesByOptionForPolls(@Param("tenantId") String tenantId, @Param("pollIds") List<String> pollIds);

    long countByPollId(String pollId);
}
