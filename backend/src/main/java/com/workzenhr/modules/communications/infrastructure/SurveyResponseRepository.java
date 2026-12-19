package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.SurveyResponse;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link SurveyResponse}. */
@Repository
public interface SurveyResponseRepository extends JpaRepository<SurveyResponse, String> {

    boolean existsBySurveyIdAndUserId(String surveyId, String userId);

    long countByTenantIdAndSurveyId(String tenantId, String surveyId);

    List<SurveyResponse> findByTenantIdAndSurveyId(String tenantId, String surveyId);
}
