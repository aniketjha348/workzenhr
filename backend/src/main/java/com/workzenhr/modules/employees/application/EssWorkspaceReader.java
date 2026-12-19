package com.workzenhr.modules.employees.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Read-only data source for the self-service workspace (ESS) sections owned
 * by other modules. The employees module must not import attendance, leave,
 * payroll or communications (ArchUnit), so this is a tenant + employee scoped
 * SQL projection implemented in this module's infrastructure (same precedent
 * as reports/leave cross-module readers).
 *
 * <p>Every method is strictly scoped to the caller's {@code tenantId} and
 * {@code employeeId} (or the tenant's own active data for announcements /
 * holidays) and excludes soft-deleted rows. A missing row is empty/absent,
 * never fabricated.
 */
public interface EssWorkspaceReader {

    /** Today's attendance record for the employee (columns of attendance_record). */
    record AttendanceRow(
            String id,
            String employeeId,
            String date,
            String checkIn,
            String checkOut,
            Integer workedMinutes,
            String status,
            Integer lateMinutes,
            Integer overtimeMinutes,
            String correctionStatus,
            String source) {
    }

    /** One of the employee's leave requests with the leave type display fields. */
    record LeaveRow(
            String id,
            String employeeId,
            String leaveTypeId,
            String leaveTypeName,
            String colorKey,
            String startDate,
            String endDate,
            BigDecimal days,
            String reason,
            String status,
            String reviewerEmail,
            String reviewNote,
            String reviewedAt,
            String createdAt) {
    }

    /** One payslip row joined with its run's period and status. */
    record PayslipRow(
            String id,
            String payrollRunId,
            String runStatus,
            Integer periodMonth,
            Integer periodYear,
            String employeeId,
            BigDecimal workingDays,
            BigDecimal paidDays,
            BigDecimal lopDays,
            BigDecimal basic,
            BigDecimal hra,
            BigDecimal allowances,
            BigDecimal variablePay,
            BigDecimal gross,
            BigDecimal pfEmployee,
            BigDecimal pfWages,
            BigDecimal epsWages,
            BigDecimal employerPf,
            BigDecimal esiEmployee,
            BigDecimal esiWages,
            BigDecimal employerEsi,
            BigDecimal edli,
            BigDecimal tds,
            BigDecimal professionalTax,
            BigDecimal otherDeductions,
            BigDecimal totalDeductions,
            BigDecimal net,
            BigDecimal gratuityProvision,
            BigDecimal statutoryBonus,
            String ruleVersion) {
    }

    /** Active announcement for the employee's audience (ALL or their department). */
    record AnnouncementRow(
            String id,
            String title,
            String body,
            String audience,
            String departmentId,
            String priority,
            String publishedBy,
            String publishedAt,
            String expiresAt) {
    }

    /** Upcoming tenant holiday. */
    record HolidayRow(String id, String name, String date, String type) {
    }

    /**
     * One direct report in the manager's team pulse: basic directory fields
     * plus today's attendance status, any approved leave covering today, and
     * how many leave requests are still pending. Attendance is filled only
     * when the caller holds {@code attendance:read_all}; the service blanks it
     * otherwise.
     */
    record TeamMemberRow(
            String employeeId,
            String name,
            String employeeCode,
            String designationTitle,
            String departmentName,
            String employmentStatus,
            String attendanceStatus,
            String onLeaveTypeName,
            int pendingLeaveCount) {
    }

    Optional<AttendanceRow> attendanceOn(String tenantId, String employeeId, String date);

    List<LeaveRow> recentLeaveRequests(String tenantId, String employeeId, int limit);

    List<PayslipRow> recentPayslips(String tenantId, String employeeId, int limit);

    List<AnnouncementRow> activeAnnouncements(String tenantId, String departmentId, String today,
                                              String nowIso, int limit);

    List<HolidayRow> upcomingHolidays(String tenantId, String fromDate, int limit);

    /**
     * Direct reports of {@code managerEmployeeId} with today's attendance,
     * approved leave covering today and pending leave counts. Default empty
     * so pre-MSS test doubles stay source-compatible.
     */
    default List<TeamMemberRow> teamMembers(String tenantId, String managerEmployeeId, String today) {
        return List.of();
    }
}
