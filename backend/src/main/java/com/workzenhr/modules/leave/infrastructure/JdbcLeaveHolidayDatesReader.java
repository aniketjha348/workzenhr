package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveHolidayDatesReader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.util.List;

/**
 * Read-only SQL projection over the attendance-owned {@code holiday} table
 * (reports precedent, {@code OverviewServiceImpl.upcomingHolidays}):
 * tenant-scoped, soft-deleted rows excluded. No attendance code imported.
 */
@Component
public class JdbcLeaveHolidayDatesReader implements LeaveHolidayDatesReader {

    private final JdbcTemplate jdbc;

    public JdbcLeaveHolidayDatesReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> holidayDates(String tenantId, String fromDate, String toDate) {
        if (jdbc == null || tenantId == null || tenantId.isBlank()
                || fromDate == null || toDate == null) {
            return List.of();
        }
        return jdbc.query("""
                select date from holiday
                 where tenant_id = ? and deleted_at is null and date >= ? and date <= ?
                 order by date
                """,
                (rs, i) -> {
                    Date date = rs.getDate(1);
                    return date == null ? null : date.toLocalDate().toString();
                },
                tenantId, fromDate, toDate);
    }

    @Override
    public java.util.Map<String, String> holidayNames(String tenantId, String fromDate, String toDate) {
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        if (jdbc == null || tenantId == null || tenantId.isBlank()
                || fromDate == null || toDate == null) {
            return names;
        }
        jdbc.query("""
                select date, name from holiday
                 where tenant_id = ? and deleted_at is null and date >= ? and date <= ?
                 order by date
                """,
                rs -> {
                    Date date = rs.getDate(1);
                    String name = rs.getString(2);
                    if (date != null && name != null && !name.isBlank()) {
                        names.putIfAbsent(date.toLocalDate().toString(), name);
                    }
                },
                tenantId, fromDate, toDate);
        return names;
    }
}
