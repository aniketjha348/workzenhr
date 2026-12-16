package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code ProbationDTO} in {@code D:\hrms\src\modules\lifecycle\types.ts}.
 * There is NO probation table in Prisma: this is a read projection over the
 * employees module's Employee (employmentStatus = PROBATION, probationMonths,
 * joiningDate, confirmedAt), with probationEndDate = joiningDate +
 * probationMonths and daysRemaining computed at read time.
 */
public record ProbationDto(
        String employeeId,
        String employeeName,
        String employeeCode,
        String designationTitle,
        String departmentName,
        String joiningDate,
        Integer probationMonths,
        String probationEndDate,
        Long daysRemaining,
        Boolean confirmed) {
}
