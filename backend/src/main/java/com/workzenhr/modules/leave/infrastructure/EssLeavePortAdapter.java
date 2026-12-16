package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.modules.leave.application.LeaveBalanceQuery;
import com.workzenhr.modules.leave.application.LeaveBalanceService;
import com.workzenhr.modules.leave.application.LeaveBalanceDTO;
import com.workzenhr.platform.tenant.EssLeaveBalanceData;
import com.workzenhr.platform.tenant.EssLeavePort;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Adapter: exposes leave balances to the ESS page via the foundation port.
 * Leaves the tenant/employee scoping to the underlying service (which enforces
 * "mine only" for non-read_all callers), so the adapter is a thin mapper.
 */
@Component
public class EssLeavePortAdapter implements EssLeavePort {

    private final LeaveBalanceService leaveBalanceService;

    public EssLeavePortAdapter(LeaveBalanceService leaveBalanceService) {
        this.leaveBalanceService = leaveBalanceService;
    }

    @Override
    public List<EssLeaveBalanceData> getLeaveBalances(String tenantId, String employeeId, Integer year) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return List.of();
        }
        String timezone = com.workzenhr.platform.tenant.TenantContextHolder.get()
                .map(com.workzenhr.platform.tenant.TenantContext::timezone)
                .map(java.time.ZoneId::toString)
                .orElse("Asia/Kolkata");
        LeaveActorContext ctx = new LeaveActorContext(tenantId, "ess@internal", "SYSTEM", "ess", employeeId,
                List.of(), List.of(0), timezone, "CALENDAR", 1, Boolean.TRUE);
        var response = leaveBalanceService.getLeaveBalances(ctx, new LeaveBalanceQuery(year, null));
        if (response == null || response.rows() == null) {
            return List.of();
        }
        return response.rows().stream()
                .map(b -> new EssLeaveBalanceData(
                        b.leaveTypeId(),
                        b.leaveTypeName(),
                        b.colorKey(),
                        b.year(),
                        b.entitled(),
                        b.used(),
                        b.pending(),
                        b.carriedForward(),
                        b.available()))
                .toList();
    }
}
