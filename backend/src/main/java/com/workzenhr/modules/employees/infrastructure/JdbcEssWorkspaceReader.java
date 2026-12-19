package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.application.EssWorkspaceReader;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Tenant + employee scoped SQL projections over the attendance, leave,
 * payroll and communications tables for the ESS workspace. Read-only; no
 * business module is imported. All queries filter by {@code tenant_id} and
 * exclude soft-deleted rows, and the tenant RLS binding still applies to the
 * connection transaction.
 */
@Component
public class JdbcEssWorkspaceReader implements EssWorkspaceReader {

    private final JdbcTemplate jdbc;

    public JdbcEssWorkspaceReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AttendanceRow> attendanceOn(String tenantId, String employeeId, String date) {
        if (blank(tenantId) || blank(employeeId) || blank(date)) {
            return Optional.empty();
        }
        List<AttendanceRow> rows = jdbc.query("""
                select id, employee_id, date, check_in, check_out, worked_minutes, status,
                       late_minutes, overtime_minutes, correction_status, source
                  from attendance_record
                 where tenant_id = ? and employee_id = ? and date = ?
                 order by created_at desc
                 limit 1
                """,
                (rs, i) -> new AttendanceRow(
                        rs.getString("id"),
                        rs.getString("employee_id"),
                        dateString(rs),
                        localDateTimeString(rs, "check_in"),
                        localDateTimeString(rs, "check_out"),
                        integerOrNull(rs, "worked_minutes"),
                        rs.getString("status"),
                        integerOrNull(rs, "late_minutes"),
                        integerOrNull(rs, "overtime_minutes"),
                        rs.getString("correction_status"),
                        rs.getString("source")),
                tenantId, employeeId, date);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    @Override
    public List<LeaveRow> recentLeaveRequests(String tenantId, String employeeId, int limit) {
        if (blank(tenantId) || blank(employeeId) || limit <= 0) {
            return List.of();
        }
        return jdbc.query("""
                select lr.id, lr.employee_id, lr.leave_type_id, lt.name as leave_type_name,
                       lt.color_key, lr.start_date, lr.end_date, lr.days, lr.reason, lr.status,
                       lr.reviewer_email, lr.review_note, lr.reviewed_at, lr.created_at
                  from leave_request lr
                  left join leave_type lt
                    on lt.id = lr.leave_type_id and lt.tenant_id = lr.tenant_id and lt.deleted_at is null
                 where lr.tenant_id = ? and lr.employee_id = ?
                 order by lr.created_at desc
                 limit ?
                """,
                (rs, i) -> new LeaveRow(
                        rs.getString("id"),
                        rs.getString("employee_id"),
                        rs.getString("leave_type_id"),
                        rs.getString("leave_type_name"),
                        rs.getString("color_key"),
                        rs.getString("start_date"),
                        rs.getString("end_date"),
                        decimalOrNull(rs, "days"),
                        rs.getString("reason"),
                        rs.getString("status"),
                        rs.getString("reviewer_email"),
                        rs.getString("review_note"),
                        instantString(rs, "reviewed_at"),
                        instantString(rs, "created_at")),
                tenantId, employeeId, limit);
    }

    @Override
    public List<PayslipRow> recentPayslips(String tenantId, String employeeId, int limit) {
        if (blank(tenantId) || blank(employeeId) || limit <= 0) {
            return List.of();
        }
        return jdbc.query("""
                select p.id, p.payroll_run_id, r.status as run_status, r.period_month, r.period_year,
                       p.employee_id, p.working_days, p.paid_days, p.lop_days, p.basic, p.hra,
                       p.allowances, p.variable_pay, p.gross, p.pf_employee, p.pf_wages, p.eps_wages,
                       p.employer_pf, p.esi_employee, p.esi_wages, p.employer_esi, p.edli, p.tds,
                       p.professional_tax, p.other_deductions, p.total_deductions, p.net,
                       p.gratuity_provision, p.statutory_bonus, p.rule_version
                  from payroll_payslips p
                  left join payroll_runs r
                    on r.id = p.payroll_run_id and r.tenant_id = p.tenant_id
                 where p.tenant_id = ? and p.employee_id = ?
                 order by r.period_year desc nulls last, r.period_month desc nulls last, p.created_at desc
                 limit ?
                """,
                (rs, i) -> new PayslipRow(
                        rs.getString("id"),
                        rs.getString("payroll_run_id"),
                        rs.getString("run_status"),
                        integerOrNull(rs, "period_month"),
                        integerOrNull(rs, "period_year"),
                        rs.getString("employee_id"),
                        decimalOrNull(rs, "working_days"),
                        decimalOrNull(rs, "paid_days"),
                        decimalOrNull(rs, "lop_days"),
                        decimalOrNull(rs, "basic"),
                        decimalOrNull(rs, "hra"),
                        decimalOrNull(rs, "allowances"),
                        decimalOrNull(rs, "variable_pay"),
                        decimalOrNull(rs, "gross"),
                        decimalOrNull(rs, "pf_employee"),
                        decimalOrNull(rs, "pf_wages"),
                        decimalOrNull(rs, "eps_wages"),
                        decimalOrNull(rs, "employer_pf"),
                        decimalOrNull(rs, "esi_employee"),
                        decimalOrNull(rs, "esi_wages"),
                        decimalOrNull(rs, "employer_esi"),
                        decimalOrNull(rs, "edli"),
                        decimalOrNull(rs, "tds"),
                        decimalOrNull(rs, "professional_tax"),
                        decimalOrNull(rs, "other_deductions"),
                        decimalOrNull(rs, "total_deductions"),
                        decimalOrNull(rs, "net"),
                        decimalOrNull(rs, "gratuity_provision"),
                        decimalOrNull(rs, "statutory_bonus"),
                        rs.getString("rule_version")),
                tenantId, employeeId, limit);
    }

    @Override
    public List<AnnouncementRow> activeAnnouncements(String tenantId, String departmentId, String today,
                                                     String nowIso, int limit) {
        if (blank(tenantId) || limit <= 0) {
            return List.of();
        }
        // Visibility: ALL audience, or DEPARTMENT matching the caller's
        // department; not expired (expires_at is a YYYY-MM-DD string).
        return jdbc.query("""
                select id, title, body, audience, department_id, priority, published_by,
                       published_at, expires_at
                  from announcements
                 where tenant_id = ?
                   and deleted_at is null
                   and published_at <= cast(? as timestamptz)
                   and (expires_at is null or expires_at = '' or expires_at >= ?)
                   and (audience = 'ALL'
                        or (audience = 'DEPARTMENT' and department_id is not null and department_id = ?))
                 order by pinned desc, published_at desc
                 limit ?
                """,
                (rs, i) -> new AnnouncementRow(
                        rs.getString("id"),
                        rs.getString("title"),
                        rs.getString("body"),
                        rs.getString("audience"),
                        rs.getString("department_id"),
                        rs.getString("priority"),
                        rs.getString("published_by"),
                        instantString(rs, "published_at"),
                        rs.getString("expires_at")),
                tenantId, nowIso, today, departmentId == null ? "" : departmentId, limit);
    }

    @Override
    public List<HolidayRow> upcomingHolidays(String tenantId, String fromDate, int limit) {
        if (blank(tenantId) || blank(fromDate) || limit <= 0) {
            return List.of();
        }
        return jdbc.query("""
                select id, name, date, type
                  from holiday
                 where tenant_id = ? and deleted_at is null and date >= cast(? as date)
                 order by date asc
                 limit ?
                """,
                (rs, i) -> new HolidayRow(
                        rs.getString("id"),
                        rs.getString("name"),
                        dateString(rs),
                        rs.getString("type")),
                tenantId, fromDate, limit);
    }

    @Override
    public List<TeamMemberRow> teamMembers(String tenantId, String managerEmployeeId, String today) {
        if (blank(tenantId) || blank(managerEmployeeId) || blank(today)) {
            return List.of();
        }
        return jdbc.query("""
                select e.id, e.first_name, e.last_name, e.employee_code, e.employment_status,
                       d.title as designation_title, dep.name as department_name,
                       a.status as attendance_status,
                       (select lt.name
                          from leave_request lr
                          left join leave_type lt
                            on lt.id = lr.leave_type_id and lt.tenant_id = lr.tenant_id
                         where lr.tenant_id = e.tenant_id and lr.employee_id = e.id
                           and lr.status = 'APPROVED' and lr.start_date <= ? and lr.end_date >= ?
                         order by lr.start_date desc
                         limit 1) as on_leave_type,
                       (select count(*)
                          from leave_request lr2
                         where lr2.tenant_id = e.tenant_id and lr2.employee_id = e.id
                           and lr2.status = 'PENDING') as pending_leave_count
                  from employee e
                  left join designation d
                    on d.id = e.designation_id and d.tenant_id = e.tenant_id and d.deleted_at is null
                  left join department dep
                    on dep.id = e.department_id and dep.tenant_id = e.tenant_id and dep.deleted_at is null
                  left join attendance_record a
                    on a.tenant_id = e.tenant_id and a.employee_id = e.id and a.date = ?
                 where e.tenant_id = ? and e.manager_id = ? and e.deleted_at is null
                 order by e.first_name, e.last_name
                """,
                (rs, i) -> new TeamMemberRow(
                        rs.getString("id"),
                        joinName(rs.getString("first_name"), rs.getString("last_name")),
                        rs.getString("employee_code"),
                        rs.getString("designation_title"),
                        rs.getString("department_name"),
                        rs.getString("employment_status"),
                        rs.getString("attendance_status"),
                        rs.getString("on_leave_type"),
                        rs.getInt("pending_leave_count")),
                today, today, today, tenantId, managerEmployeeId);
    }

    private static String joinName(String first, String last) {
        String value = ((first == null ? "" : first.trim()) + " "
                + (last == null ? "" : last.trim())).trim();
        return value.isEmpty() ? null : value;
    }

    private static String dateString(ResultSet rs) throws SQLException {
        java.sql.Date date = rs.getDate("date");
        return date == null ? null : date.toLocalDate().toString();
    }

    private static String localDateTimeString(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toLocalDateTime().toString();
    }

    private static String instantString(ResultSet rs, String column) throws SQLException {
        java.time.OffsetDateTime odt = rs.getObject(column, java.time.OffsetDateTime.class);
        if (odt != null) {
            return odt.toInstant().toString();
        }
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toInstant().toString();
    }

    private static Integer integerOrNull(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static BigDecimal decimalOrNull(ResultSet rs, String column) throws SQLException {
        return rs.getBigDecimal(column);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
