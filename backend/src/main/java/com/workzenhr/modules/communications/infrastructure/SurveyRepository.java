package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.Survey;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link Survey}. */
@Repository
public interface SurveyRepository extends JpaRepository<Survey, String> {

    Optional<Survey> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    List<Survey> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId);
}
