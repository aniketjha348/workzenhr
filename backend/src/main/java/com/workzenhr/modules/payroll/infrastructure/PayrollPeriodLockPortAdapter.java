package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.platform.tenant.PayrollPeriodLockPort;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Payroll-owned adapter for {@link PayrollPeriodLockPort} over
 * {@code payroll_runs}. One tenant-scoped query per range (RLS applies); rows
 * are filtered to the requested months in Java so the SQL stays a simple
 * year-bounded read. Statuses APPROVED/PAID/LOCKED are the finalized ones.
 */
@Component
public class PayrollPeriodLockPortAdapter implements PayrollPeriodLockPort {

    private static final String LOCKING_STATUSES_SQL = "('APPROVED', 'PAID', 'LOCKED')";

    private final JdbcTemplate jdbc;

    public PayrollPeriodLockPortAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PeriodLock> locksBetween(String tenantId, LocalDate from, LocalDate to) {
        if (tenantId == null || tenantId.isBlank() || from == null || to == null || to.isBefore(from)) {
            return List.of();
        }
        List<PeriodLock> found = jdbc.query("""
                select period_month, period_year, status, locked_at, pay_group_id
                  from payroll_runs
                 where tenant_id = ?
                   and status in """ + LOCKING_STATUSES_SQL + """
                   and period_year between ? and ?
                 order by period_year, period_month""",
                (rs, index) -> new PeriodLock(
                        rs.getInt("period_month"),
                        rs.getInt("period_year"),
                        rs.getString("status"),
                        rs.getObject("locked_at", LocalDateTime.class),
                        rs.getString("pay_group_id")),
                tenantId, from.getYear(), to.getYear());
        List<PeriodLock> inRange = new ArrayList<>();
        for (PeriodLock lock : found) {
            LocalDate periodStart = LocalDate.of(lock.periodYear(), lock.periodMonth(), 1);
            LocalDate periodEnd = periodStart.plusMonths(1).minusDays(1);
            if (!periodEnd.isBefore(from) && !periodStart.isAfter(to)) {
                inRange.add(lock);
            }
        }
        return inRange;
    }
}
