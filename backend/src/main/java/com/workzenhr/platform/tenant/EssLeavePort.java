package com.workzenhr.platform.tenant;

import java.util.List;

/**
 * Foundation port: leave-module read access for the ESS (My Workspace) page.
 * Implemented by an adapter in {@code modules/leave/infrastructure}; consumed
 * by {@code modules/employees} (EssServiceImpl) so the employee self-service
 * landing page can show the caller's leave balances without a business-to-
 * business import.
 */
public interface EssLeavePort {

    /**
     * Returns the caller's leave balances for {@code year} (null → current
     * leave year in the tenant zone). Never returns null; empty list when
     * the employee has no balances or no profile.
     */
    List<EssLeaveBalanceData> getLeaveBalances(String tenantId, String employeeId, Integer year);
}
