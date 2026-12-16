package com.workzenhr.modules.assets.infrastructure;

import com.workzenhr.platform.tenant.AssetCustodyPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assets-owned adapter for {@link AssetCustodyPort}: counts open assignments
 * (no return timestamp) for one employee in one tenant.
 */
@Component
@Transactional(readOnly = true)
public class AssetCustodyPortAdapter implements AssetCustodyPort {

    private final AssetAssignmentRepository assignmentRepository;

    public AssetCustodyPortAdapter(AssetAssignmentRepository assignmentRepository) {
        this.assignmentRepository = assignmentRepository;
    }

    @Override
    public long unreturnedAssignmentCount(String tenantId, String employeeId) {
        if (tenantId == null || employeeId == null) {
            return 0;
        }
        return assignmentRepository.countByTenantIdAndEmployeeIdAndReturnedAtIsNull(tenantId, employeeId);
    }
}
