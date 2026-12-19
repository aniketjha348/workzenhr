package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.SurveyQuestion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link SurveyQuestion}. */
@Repository
public interface SurveyQuestionRepository extends JpaRepository<SurveyQuestion, String> {

    List<SurveyQuestion> findByTenantIdAndSurveyIdOrderByPositionAsc(String tenantId, String surveyId);
}
