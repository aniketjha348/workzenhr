package com.workzenhr.platform.tenant;

/**
 * One employee on probation, as the employees module sees it: the raw
 * projection fields only. Date arithmetic and presentation stay with the
 * lifecycle module (the business rule owner), exactly as the ported TS
 * {@code probation.service.server.ts} does.
 *
 * @param employeeId        live employee id
 * @param employeeName      first + last name, trimmed
 * @param employeeCode      tenant employee code (e.g. {@code EMP-0007})
 * @param designationTitle  designation title, or {@code null}
 * @param departmentName    department name, or {@code null}
 * @param joiningDate       ISO {@code yyyy-MM-dd} joining date (may be null for legacy rows)
 * @param probationMonths   configured probation length, or {@code null}
 * @param confirmed         whether a confirmation timestamp is already stamped
 */
public record ProbationCandidate(
        String employeeId,
        String employeeName,
        String employeeCode,
        String designationTitle,
        String departmentName,
        String joiningDate,
        Integer probationMonths,
        boolean confirmed) {
}
