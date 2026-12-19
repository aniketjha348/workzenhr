package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.application.OnboardingCountsReader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Tenant-scoped SQL projection over the setup tables owned by the employees,
 * attendance, leave and payroll modules (soft-deleted rows excluded; payroll
 * rules and salary structures are keyed only by tenant). No business module
 * is imported.
 */
@Component
public class JdbcOnboardingCountsReader implements OnboardingCountsReader {

    private final JdbcTemplate jdbc;

    public JdbcOnboardingCountsReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public SetupCounts counts(String tenantId) {
        if (jdbc == null || tenantId == null || tenantId.isBlank()) {
            return new SetupCounts(0, 0, 0, 0, 0, 0, 0, 0);
        }
        return new SetupCounts(
                count("select count(*) from department where tenant_id = ? and deleted_at is null", tenantId),
                count("select count(*) from employee where tenant_id = ? and deleted_at is null", tenantId),
                count("select count(*) from leave_type where tenant_id = ? and deleted_at is null", tenantId),
                count("select count(*) from payroll_rules where tenant_id = ?", tenantId),
                count("select count(*) from office_location where tenant_id = ? and deleted_at is null", tenantId),
                count("select count(*) from shift where tenant_id = ? and deleted_at is null", tenantId),
                count("select count(*) from holiday where tenant_id = ? and deleted_at is null", tenantId),
                count("select count(*) from payroll_salary_structures where tenant_id = ?", tenantId));
    }

    private long count(String sql, String tenantId) {
        Long value = jdbc.queryForObject(sql, Long.class, tenantId);
        return value == null ? 0L : value;
    }
}
