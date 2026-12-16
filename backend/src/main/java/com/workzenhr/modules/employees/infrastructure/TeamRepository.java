package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Team;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the Team reads/writes in {@code organization.repository.server.ts}. */
@Repository
public interface TeamRepository extends JpaRepository<Team, String> {

    List<Team> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);

    Optional<Team> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    boolean existsByTenantIdAndNameAndDeletedAtIsNull(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(String tenantId, String name, String id);
}
