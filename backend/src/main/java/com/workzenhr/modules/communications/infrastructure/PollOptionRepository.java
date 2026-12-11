package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.PollOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link PollOption}. */
@Repository
public interface PollOptionRepository extends JpaRepository<PollOption, String> {

    List<PollOption> findByTenantIdAndPollIdOrderByPositionAsc(String tenantId, String pollId);

    List<PollOption> findByPollIdOrderByPositionAsc(String pollId);

    void deleteByPollId(String pollId);
}
