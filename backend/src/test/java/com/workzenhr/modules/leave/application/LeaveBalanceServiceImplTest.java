package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveLedgerEntryRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaveBalanceServiceImplTest {

    private LeaveBalanceRepository balanceRepository;
    private LeaveBalanceServiceImpl service;

    @BeforeEach
    void setUp() {
        balanceRepository = mock(LeaveBalanceRepository.class);
        LeaveAccrualServiceImpl accrual = new LeaveAccrualServiceImpl(
                mock(LeaveTypeRepository.class), balanceRepository, mock(LeaveLedgerEntryRepository.class));
        service = new LeaveBalanceServiceImpl(balanceRepository, accrual);
    }

    private static LeaveActorContext selfCtx() {
        return new LeaveActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of(), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private LeaveType type(boolean carryForward, Integer cap) {
        LeaveType t = new LeaveType();
        t.setId("type-1");
        t.setTenantId("tenant-1");
        t.setName("Casual");
        t.setColorKey("emerald");
        t.setCarryForward(carryForward);
        t.setCarryForwardCap(cap);
        return t;
    }

    private LeaveBalance balance(LeaveType type, int year, String entitled, int used, int pending) {
        LeaveBalance b = new LeaveBalance();
        b.setTenantId("tenant-1");
        b.setEmployeeId("emp-1");
        b.setLeaveType(type);
        b.setYear(year);
        b.setEntitled(new BigDecimal(entitled));
        b.setUsed(BigDecimal.valueOf(used));
        b.setPending(BigDecimal.valueOf(pending));
        b.setCarriedForward(BigDecimal.ZERO);
        return b;
    }

    @Test
    void selfBalancesIgnoreQueryEmployeeWithoutReadAll() {
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1")).thenReturn(List.of(balance(type(false, null), 2026, "10", 2, 1)));

        LeaveBalancesResponse response = service.getLeaveBalances(selfCtx(), new LeaveBalanceQuery(2026, "emp-other"));

        verify(balanceRepository).findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc("tenant-1", 2026, "emp-1");
        assertEquals(2026, response.year());
        assertEquals(1, response.rows().size());
        LeaveBalanceDTO row = response.rows().get(0);
        assertEquals(new BigDecimal("10"), row.entitled());
        assertEquals(0, row.carriedForward().intValue());
        // available = max(0, 10 + 0 - 2 - 1) = 7
        assertEquals(7, row.available().intValue());
    }

    @Test
    void carryForwardAllowanceComputedFromPriorYearChain() {
        LeaveType cfType = type(true, 5);
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1")).thenReturn(List.of(balance(cfType, 2026, "10", 2, 1)));
        LeaveBalance prev = balance(cfType, 2025, "10", 8, 3);
        when(balanceRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearInOrderByYearDesc(
                eq("tenant-1"), eq("emp-1"), eq("type-1"), any(Collection.class)))
                .thenReturn(List.of(prev));

        LeaveBalancesResponse response = service.getLeaveBalances(selfCtx(), new LeaveBalanceQuery(2026, null));

        LeaveBalanceDTO row = response.rows().get(0);
        // CF = leftover 10-8 = 2 (pending of prior year ignored); available = 10+2-2-1 = 9
        assertEquals(2, row.carriedForward().intValue());
        assertEquals(9, row.available().intValue());
    }

    @Test
    void noEmployeeProfileWithoutReadAllRejected() {
        LeaveActorContext noProfile = new LeaveActorContext("tenant-1", "x@example.com", "EMPLOYEE", "user-9",
                null, List.of(), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
        assertThrows(BusinessException.class,
                () -> service.getLeaveBalances(noProfile, new LeaveBalanceQuery(2026, null)));
    }

    @Test
    void readAllWithoutTargetListsTenantYear() {
        LeaveActorContext hr = new LeaveActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr",
                "emp-hr", List.of("leave:read_all"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
        when(balanceRepository.findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc("tenant-1", 2026))
                .thenReturn(List.of(balance(type(false, null), 2026, "10", 0, 0)));

        LeaveBalancesResponse response = service.getLeaveBalances(hr, new LeaveBalanceQuery(2026, null));

        assertEquals(1, response.rows().size());
        assertTrue(response.rows().get(0).available().compareTo(new BigDecimal("10")) == 0);
    }
}
