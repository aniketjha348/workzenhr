package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveAccrualService;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.platform.tenant.LeaveEncashmentPort;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Leave-owned adapter for {@link LeaveEncashmentPort}: the ported TS
 * {@code computeExitNumbers} encashment rule.
 *
 * <p>For the leave year of the given date (tenant policy: CALENDAR /
 * FINANCIAL / CUSTOM start month), sum
 * {@code max(0, entitled + carry - used - pending)} across every PAID leave
 * type, where {@code carry} follows the shared carry-forward rule
 * ({@code min(max(0, prev.entitled + prev.carriedForward - prev.used), cap)}).
 * Pending days are never encashed, and unpaid types are ignored.
 *
 * <p>V16 note: per-type encashment eligibility/min-balance/cap and
 * carry-forward expiry now exist on LeaveType and preview on the balance
 * response; this legacy FNF port intentionally keeps its pre-V16 sum
 * (a type with no opt-in would otherwise silently stop encashing at exit).
 * Consuming the V16 preview here is a deliberate follow-up.
 */
@Component
@Transactional(readOnly = true)
public class LeaveEncashmentPortAdapter implements LeaveEncashmentPort {

    private static final String DEFAULT_LEAVE_YEAR_TYPE = "CALENDAR";
    private static final int DEFAULT_START_MONTH = 1;

    private final LeaveBalanceRepository balanceRepository;
    private final LeaveAccrualService accrualService;
    private final TenantProfilePort tenantProfilePort;

    public LeaveEncashmentPortAdapter(LeaveBalanceRepository balanceRepository,
                                      LeaveAccrualService accrualService,
                                      TenantProfilePort tenantProfilePort) {
        this.balanceRepository = balanceRepository;
        this.accrualService = accrualService;
        this.tenantProfilePort = tenantProfilePort;
    }

    @Override
    public BigDecimal encashableDays(String tenantId, String employeeId, String onDate) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()
                || onDate == null || onDate.isBlank()) {
            return BigDecimal.ZERO;
        }
        TenantProfile profile = tenantProfilePort == null
                ? null
                : tenantProfilePort.findById(tenantId).orElse(null);
        String leaveYearType = profile == null || profile.leaveYearType() == null
                ? DEFAULT_LEAVE_YEAR_TYPE : profile.leaveYearType();
        Integer startMonth = profile == null || profile.leaveYearStartMonth() == null
                ? DEFAULT_START_MONTH : profile.leaveYearStartMonth();
        int leaveYear = accrualService.leaveYearOf(onDate, leaveYearType, startMonth);
        if (leaveYear <= 0) {
            return BigDecimal.ZERO;
        }

        List<LeaveBalance> balances = balanceRepository
                .findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(tenantId, leaveYear, employeeId);
        if (balances == null || balances.isEmpty()) {
            return BigDecimal.ZERO;
        }
        List<LeaveBalance> paid = new ArrayList<>();
        List<String> paidTypeIds = new ArrayList<>();
        for (LeaveBalance balance : balances) {
            if (balance == null || balance.getLeaveType() == null) {
                continue;
            }
            LeaveType type = balance.getLeaveType();
            if (!Boolean.TRUE.equals(type.getIsPaid())) {
                continue;
            }
            paid.add(balance);
            if (balance.getLeaveTypeId() != null) {
                paidTypeIds.add(balance.getLeaveTypeId());
            }
        }
        if (paid.isEmpty()) {
            return BigDecimal.ZERO;
        }

        Map<String, LeaveBalance> previousByType = new HashMap<>();
        if (!paidTypeIds.isEmpty()) {
            List<LeaveBalance> previous = balanceRepository
                    .findByTenantIdAndYearAndEmployeeIdAndLeaveTypeIdIn(
                            tenantId, leaveYear - 1, employeeId, paidTypeIds);
            if (previous != null) {
                for (LeaveBalance prior : previous) {
                    if (prior != null && prior.getLeaveTypeId() != null) {
                        previousByType.put(prior.getLeaveTypeId(), prior);
                    }
                }
            }
        }

        BigDecimal encashable = BigDecimal.ZERO;
        for (LeaveBalance balance : paid) {
            LeaveType type = balance.getLeaveType();
            BigDecimal carry = Boolean.TRUE.equals(type.getCarryForward())
                    ? carryForwardDays(previousByType.get(balance.getLeaveTypeId()), type.getCarryForwardCap())
                    : BigDecimal.ZERO;
            BigDecimal available = decimal(balance.getEntitled())
                    .add(carry)
                    .subtract(decimal(balance.getUsed()))
                    .subtract(decimal(balance.getPending()));
            if (available.signum() > 0) {
                encashable = encashable.add(available);
            }
        }
        return encashable;
    }

    /** Shared carry-forward rule ({@code carryForwardDays} in TS hr-logic). */
    static BigDecimal carryForwardDays(LeaveBalance previous, Integer cap) {
        if (previous == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal remaining = decimal(previous.getEntitled())
                .add(decimal(previous.getCarriedForward()))
                .subtract(decimal(previous.getUsed()));
        if (remaining.signum() < 0) {
            remaining = BigDecimal.ZERO;
        }
        if (cap != null && cap >= 0) {
            BigDecimal capped = BigDecimal.valueOf(cap);
            if (remaining.compareTo(capped) > 0) {
                return capped;
            }
        }
        return remaining;
    }

    private static BigDecimal decimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
