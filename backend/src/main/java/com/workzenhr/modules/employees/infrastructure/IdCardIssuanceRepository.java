package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.IdCardIssuance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface IdCardIssuanceRepository extends JpaRepository<IdCardIssuance, String> {
    List<IdCardIssuance> findByTenantIdOrderByIssuedAtDesc(String tenantId);
    List<IdCardIssuance> findByTenantIdAndEmployeeIdOrderByIssuedAtDesc(String tenantId, String employeeId);
    Optional<IdCardIssuance> findByIdAndTenantId(String id, String tenantId);
    long countByTenantId(String tenantId);
}
