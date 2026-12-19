package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.SurveyAnswer;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link SurveyAnswer}. */
@Repository
public interface SurveyAnswerRepository extends JpaRepository<SurveyAnswer, String> {

    List<SurveyAnswer> findByTenantIdAndResponseIdIn(String tenantId, List<String> responseIds);

    long countByTenantIdAndQuestionId(String tenantId, String questionId);
}
