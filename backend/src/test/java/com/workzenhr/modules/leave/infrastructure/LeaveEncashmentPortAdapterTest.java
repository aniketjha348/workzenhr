package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveAccrualService;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LeaveEncashmentPortAdapterTest {

    private LeaveBalanceRepository balanceRepository;
    private LeaveAccrualService accrualService;
    private TenantProfilePort tenantProfilePort;
    private LeaveEncashmentPortAdapter adapter;

    @BeforeEach
    void setUp() {
        balanceRepository = mock(LeaveBalanceRepository.class);
        accrualService = mock(LeaveAccrualService.class);
        tenantProfilePort = mock(TenantProfilePort.class);
        adapter = new LeaveEncashmentPortAdapter(balanceRepository, accrualService, tenantProfilePort);
        when(accrualService.leaveYearOf(anyString(), anyString(), anyInt())).thenReturn(2026);
        when(tenantProfilePort.findById("tenant-1")).thenReturn(Optional.of(new TenantProfile(
                "tenant-1", "Acme", null, null, List.of(0), "Asia/Kolkata",
                "FINANCIAL", 4, true)));
    }

    private static LeaveType type(String id, boolean paid, boolean carryForward, Integer cap) {
        LeaveType type = new LeaveType();
        type.setId(id);
        type.setIsPaid(paid);
        type.setCarryForward(carryForward);
        type.setCarryForwardCap(cap);
        return type;
    }

    private static LeaveBalance balance(LeaveType type, String entitled, int used, int pending, int carried) {
        LeaveBalance balance = new LeaveBalance();
        balance.setLeaveType(type);
        balance.setLeaveTypeId(type.getId());
        balance.setEntitled(new BigDecimal(entitled));
        balance.setUsed(BigDecimal.valueOf(used));
        balance.setPending(BigDecimal.valueOf(pending));
        balance.setCarriedForward(BigDecimal.valueOf(carried));
        balance.setYear(2026);
        return balance;
    }

    @Test
    void sumsUnusedPaidDaysAndIgnoresUnpaidTypesAndPendingDays() {
        LeaveType paid = type("lt-1", true, false, null);
        LeaveType unpaid = type("lt-2", false, false, null);
        LeaveBalance paidBalance = balance(paid, "12", 4, 2, 0); // 12 - 4 - 2 = 6
        LeaveBalance unpaidBalance = balance(unpaid, "30", 0, 0, 0);
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1"))
                .thenReturn(List.of(paidBalance, unpaidBalance));

        BigDecimal days = adapter.encashableDays("tenant-1", "emp-1", "2026-07-15");

        assertEquals(0, days.compareTo(new BigDecimal("6")));
    }

    @Test
    void carryForwardUsesThePreviousYearRemainingCappedByTheTypeCap() {
        LeaveType paid = type("lt-1", true, true, 3);
        LeaveBalance current = balance(paid, "10", 0, 0, 0);
        LeaveBalance previous = balance(paid, "8", 2, 0, 1); // remaining 7 -> capped at 3
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1"))
                .thenReturn(List.of(current));
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdAndLeaveTypeIdIn(
                "tenant-1", 2025, "emp-1", List.of("lt-1")))
                .thenReturn(List.of(previous));

        BigDecimal days = adapter.encashableDays("tenant-1", "emp-1", "2026-07-15");

        assertEquals(0, days.compareTo(new BigDecimal("13"))); // 10 + 3
    }

    @Test
    void negativeAvailableDaysNeverReduceTheTotal() {
        LeaveType paid = type("lt-1", true, false, null);
        LeaveBalance overdrawn = balance(paid, "5", 9, 0, 0); // -4 -> 0
        LeaveBalance healthy = balance(type("lt-2", true, false, null), "4", 0, 0, 0);
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1"))
                .thenReturn(List.of(overdrawn, healthy));

        assertEquals(0, adapter.encashableDays("tenant-1", "emp-1", "2026-07-15")
                .compareTo(new BigDecimal("4")));
    }

    @Test
    void noBalancesMeansZero() {
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(any(), any(), any()))
                .thenReturn(List.of());

        assertEquals(0, adapter.encashableDays("tenant-1", "emp-1", "2026-07-15").signum());
        assertEquals(0, adapter.encashableDays(null, "emp-1", "2026-07-15").signum());
        assertEquals(0, adapter.encashableDays("tenant-1", "emp-1", null).signum());
    }
}
