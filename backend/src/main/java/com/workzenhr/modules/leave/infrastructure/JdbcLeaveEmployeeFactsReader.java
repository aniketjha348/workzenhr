package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveEmployeeFacts;
import com.workzenhr.modules.leave.application.LeaveEmployeeFactsReader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SQL read-model over the employees-owned {@code employee} table
 * (reports-module precedent: reports reads employee rows the same way).
 * Tenant-scoped by the server-derived tenant id; soft-deleted rows excluded.
 * Only the eligibility attributes are selected — no salary/bank/statutory
 * columns ever leave the employees module through this reader.
 */
@Component
public class JdbcLeaveEmployeeFactsReader implements LeaveEmployeeFactsReader {

    private final JdbcTemplate jdbc;

    public JdbcLeaveEmployeeFactsReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, LeaveEmployeeFacts> findByIds(String tenantId, Collection<String> employeeIds) {
        Map<String, LeaveEmployeeFacts> out = new LinkedHashMap<>();
        if (jdbc == null || tenantId == null || tenantId.isBlank()
                || employeeIds == null || employeeIds.isEmpty()) {
            return out;
        }
        List<String> ids = new ArrayList<>();
        for (String id : employeeIds) {
            if (id != null && !id.isBlank() && !ids.contains(id)) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            return out;
        }
        String placeholders = String.join(",", ids.stream().map(id -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(ids);
        jdbc.query("""
                select id, department_id, designation_id, location_id, employment_type,
                       joining_date, exit_date, employment_status, probation_months, confirmed_at
                  from employee
                 where tenant_id = ? and deleted_at is null and id in (%s)
                """.formatted(placeholders),
                rs -> {
                    Timestamp confirmed = rs.getTimestamp(10);
                    Instant confirmedAt = confirmed == null ? null : confirmed.toInstant();
                    LeaveEmployeeFacts facts = new LeaveEmployeeFacts(
                            rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                            rs.getObject(9, Integer.class), confirmedAt);
                    out.put(facts.id(), facts);
                },
                args.toArray());
        return out;
    }
}
