package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.platform.tenant.AttendanceLopPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * DB-backed {@link AttendanceLopPort} over the attendance-owned
 * {@code attendance_record} table (Wave AC; fractional HALF_DAY since
 * Wave AD). Lives here so the tenant foundation never imports a business
 * module and payroll never imports attendance. {@code ABSENT} counts 1.0
 * and {@code HALF_DAY} counts 0.5 (see the port javadoc for the policy);
 * {@code ON_LEAVE} is paid leave and counts 0. The table has exactly one
 * row per (tenant, employee, date), so a half day can never double-count.
 * Note: {@code attendance_record} carries no {@code deleted_at} column, so
 * no soft-delete filter applies here.
 */
@Component
public class AttendanceLopPortAdapter implements AttendanceLopPort {

    private final JdbcTemplate jdbc;

    public AttendanceLopPortAdapter(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public Map<String, BigDecimal> lopDaysByEmployee(String tenantId, LocalDate from, LocalDate to) {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        if (tenantId == null || tenantId.isBlank() || from == null || to == null) {
            return result;
        }
        jdbc.query("""
                select employee_id,
                       sum(case when status = 'ABSENT' then 1.0
                                when status = 'HALF_DAY' then 0.5
                                else 0 end) as lop_days
                  from attendance_record
                 where tenant_id = ? and status in ('ABSENT', 'HALF_DAY')
                   and date between ? and ?
                 group by employee_id""",
                rs -> {
                    String employeeId = rs.getString(1);
                    BigDecimal days = rs.getBigDecimal(2);
                    if (employeeId != null && days != null && days.signum() > 0) {
                        result.put(employeeId, days);
                    }
                },
                tenantId, from, to);
        return result;
    }
}
