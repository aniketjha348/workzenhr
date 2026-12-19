package com.workzenhr.modules.attendance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.PayrollPeriodLockPort;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payroll period-lock indicator (issue #109): reads finalized payroll runs
 * through {@link PayrollPeriodLockPort} so attendance can warn (and the UI can
 * block) edits after payroll cut-off. When no payroll adapter is deployed the
 * lock list is empty rather than guessed.
 */
@Service
@Transactional(readOnly = true)
public class AttendancePeriodLockServiceImpl implements AttendancePeriodLockService {

    private static final int MAX_WINDOW_DAYS = 366;

    private final Clock clock;
    private PayrollPeriodLockPort payrollPeriodLockPort;

    @Autowired
    public AttendancePeriodLockServiceImpl(Clock clock) {
        this.clock = clock;
    }

    @Autowired(required = false)
    public void setPayrollPeriodLockPort(PayrollPeriodLockPort payrollPeriodLockPort) {
        this.payrollPeriodLockPort = payrollPeriodLockPort;
    }

    @Override
    public AttendancePeriodLockResponse periodLocks(String tenantId, LocalDate from, LocalDate to) {
        String requiredTenant = AttendanceShiftCalculator.requireTenantId(tenantId);
        LocalDate today = AttendanceShiftCalculator.businessToday(requiredTenant, clock);
        LocalDate windowFrom = from != null ? from : today;
        LocalDate windowTo = to != null ? to : today;
        if (windowTo.isBefore(windowFrom)) {
            throw new BusinessException("'from' must not be after 'to'.");
        }
        if (windowFrom.plusDays(MAX_WINDOW_DAYS - 1L).isBefore(windowTo)) {
            throw new BusinessException("Period-lock range cannot exceed " + MAX_WINDOW_DAYS + " days.");
        }
        List<AttendancePeriodLockDTO> locks = new ArrayList<>();
        if (payrollPeriodLockPort != null) {
            for (PayrollPeriodLockPort.PeriodLock lock :
                    payrollPeriodLockPort.locksBetween(requiredTenant, windowFrom, windowTo)) {
                if (lock != null) {
                    locks.add(new AttendancePeriodLockDTO(
                            lock.periodMonth(), lock.periodYear(), lock.status(),
                            lock.lockedAt(), lock.payGroupId()));
                }
            }
        }
        return new AttendancePeriodLockResponse(windowFrom, windowTo, locks);
    }
}
