package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Employee facts the lifecycle module needs to initiate/cancel/settle an exit
 * and to render exit DTOs. Resolved by the employees-owned adapter; never
 * carries salary/bank secrets beyond the already-exposed monthly salary.
 *
 * @param employeeId      employee id
 * @param employeeName    first + last name, trimmed
 * @param employeeCode    tenant employee code
 * @param employmentStatus current status (PROBATION | ACTIVE | NOTICE_PERIOD | EXITED)
 * @param probationMonths configured probation length (null when not set)
 * @param confirmedAt     probation-confirmation instant (null when never confirmed)
 * @param salaryMonthly   employee-level monthly salary fallback (null when unset)
 * @param designationTitle designation title (null when unset)
 * @param departmentName  department name (null when unset)
 * @param joiningDate     ISO joining date (null when unset)
 */
public record ExitEmployeeFacts(
        String employeeId,
        String employeeName,
        String employeeCode,
        String employmentStatus,
        Integer probationMonths,
        Instant confirmedAt,
        BigDecimal salaryMonthly,
        String designationTitle,
        String departmentName,
        String joiningDate) {

    /** TS restore rule: back to PROBATION when confirmation never happened. */
    public String restoreStatus() {
        return probationMonths != null && confirmedAt == null ? "PROBATION" : "ACTIVE";
    }
}
