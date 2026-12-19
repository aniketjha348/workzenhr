package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.SurveyOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link SurveyOption}. */
@Repository
public interface SurveyOptionRepository extends JpaRepository<SurveyOption, String> {

    List<SurveyOption> findByTenantIdAndQuestionIdOrderByPositionAsc(String tenantId, String questionId);
}
