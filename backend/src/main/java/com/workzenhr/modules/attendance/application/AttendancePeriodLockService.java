package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/** Payroll period-lock indicator for attendance screens (issue #109). */
public interface AttendancePeriodLockService {

    /** Locking payroll runs overlapping [from, to]; both dates default to today. */
    AttendancePeriodLockResponse periodLocks(String tenantId, LocalDate from, LocalDate to);
}
