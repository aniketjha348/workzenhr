package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.WfhPolicy;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data repository for {@link WfhPolicy} (V52). Tenant-scoped. */
public interface WfhPolicyRepository extends JpaRepository<WfhPolicy, String> {

    Optional<WfhPolicy> findByTenantId(String tenantId);
}
