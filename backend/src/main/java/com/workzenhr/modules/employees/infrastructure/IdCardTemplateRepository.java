package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.IdCardTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface IdCardTemplateRepository extends JpaRepository<IdCardTemplate, String> {
    List<IdCardTemplate> findByTenantIdOrderByCreatedAtDesc(String tenantId);
    Optional<IdCardTemplate> findByIdAndTenantId(String id, String tenantId);
    Optional<IdCardTemplate> findFirstByTenantIdAndIsDefaultTrue(String tenantId);
}
