package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.application.PlatformInsightsReader;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Tenant-scoped SQL projection for the platform console. Runs under the
 * platform transaction binding (owner role, BYPASSRLS) when called from a
 * platform-admin request; never imports another business module. Read-only:
 * only SELECT statements, no writes.
 */
@Component
public class JdbcPlatformInsightsReader implements PlatformInsightsReader {

    private final JdbcTemplate jdbc;

    public JdbcPlatformInsightsReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, Long> liveEmployeesByTenant() {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("select e.tenant_id, count(*) as c from employee e "
                        + "join tenant t on t.id = e.tenant_id and t.status <> 'DELETED' "
                        + "where e.deleted_at is null group by e.tenant_id",
                rs -> {
                    result.put(rs.getString("tenant_id"), rs.getLong("c"));
                });
        return result;
    }

    @Override
    public List<EmployeeBirth> liveEmployeeBirths() {
        List<EmployeeBirth> rows = new ArrayList<>();
        jdbc.query("select e.tenant_id, e.created_at from employee e "
                        + "join tenant t on t.id = e.tenant_id and t.status <> 'DELETED' "
                        + "where e.deleted_at is null",
                rs -> {
                    rows.add(new EmployeeBirth(rs.getString("tenant_id"), instant(rs, "created_at")));
                });
        return rows;
    }

    @Override
    public long countLiveTenantUsers() {
        Long value = jdbc.queryForObject("select count(*) from tenant_user u "
                + "join tenant t on t.id = u.tenant_id and t.status <> 'DELETED' "
                + "where u.deleted_at is null", Long.class);
        return value == null ? 0L : value;
    }

    @Override
    public long countTrialSubscriptions() {
        Long value = jdbc.queryForObject("select count(*) from subscriptions s "
                + "join tenant t on t.id = s.tenant_id and t.status <> 'DELETED' "
                + "where s.status = 'TRIAL'", Long.class);
        return value == null ? 0L : value;
    }

    @Override
    public double mrrRupees() {
        // TS formula: (billingCycle === "YEARLY" ? plan.priceYearly / 12 : plan.priceMonthly) * seats
        // over ACTIVE subscriptions of live tenants. Integer division on yearly/12
        // is kept in floating point as TS does (priceYearly / 12 is a JS number).
        double[] total = {0.0};
        jdbc.query("select s.billing_cycle, s.seats, p.price_monthly, p.price_yearly "
                        + "from subscriptions s "
                        + "join tenant t on t.id = s.tenant_id and t.status <> 'DELETED' "
                        + "join plans p on p.id = s.plan_id "
                        + "where s.status = 'ACTIVE'",
                rs -> {
                    String cycle = rs.getString("billing_cycle");
                    int seats = rs.getInt("seats");
                    double monthly = rs.getInt("price_monthly");
                    double yearly = rs.getInt("price_yearly");
                    total[0] += (("YEARLY".equals(cycle)) ? yearly / 12.0 : monthly) * seats;
                });
        return total[0];
    }

    @Override
    public double paidRevenueSince(Instant since) {
        if (since == null) {
            return 0.0;
        }
        BigDecimal value = jdbc.queryForObject("select coalesce(sum(amount), 0) from payments "
                + "where status = 'PAID' and paid_at >= ?", BigDecimal.class, java.sql.Timestamp.from(since));
        return value == null ? 0.0 : value.doubleValue();
    }

    @Override
    public List<PlanMixRow> planMix() {
        List<PlanMixRow> rows = new ArrayList<>();
        jdbc.query("select p.key, p.name, count(*) as c from subscriptions s "
                        + "join tenant t on t.id = s.tenant_id and t.status <> 'DELETED' "
                        + "join plans p on p.id = s.plan_id "
                        + "group by p.key, p.name order by c desc, p.key asc",
                rs -> {
                    rows.add(new PlanMixRow(rs.getString("key"), rs.getString("name"), rs.getLong("c")));
                });
        return rows;
    }

    @Override
    public Map<String, SubscriptionInfo> subscriptionsByTenant(Collection<String> tenantIds) {
        Map<String, SubscriptionInfo> result = new LinkedHashMap<>();
        List<Object> args = new ArrayList<>();
        String sql = "select s.tenant_id, p.name, p.key, s.status, s.billing_cycle, s.seats, "
                + "p.price_monthly, p.price_yearly, s.current_period_end "
                + "from subscriptions s join plans p on p.id = s.plan_id";
        if (tenantIds != null && !tenantIds.isEmpty()) {
            StringBuilder in = new StringBuilder();
            for (String id : tenantIds) {
                if (id == null || id.isBlank()) {
                    continue;
                }
                if (in.length() > 0) {
                    in.append(',');
                }
                in.append('?');
                args.add(id);
            }
            if (in.length() == 0) {
                return result;
            }
            sql += " where s.tenant_id in (" + in + ")";
        }
        jdbc.query(sql, rs -> {
            SubscriptionInfo info = new SubscriptionInfo(
                    rs.getString("tenant_id"),
                    rs.getString("name"),
                    rs.getString("key"),
                    rs.getString("status"),
                    rs.getString("billing_cycle"),
                    rs.getInt("seats"),
                    rs.getInt("price_monthly"),
                    rs.getInt("price_yearly"),
                    instant(rs, "current_period_end"));
            result.put(info.tenantId(), info);
        }, args.toArray());
        return result;
    }

    @Override
    public List<PaymentInfo> recentPayments(String tenantId, int limit) {
        if (tenantId == null || tenantId.isBlank() || limit <= 0) {
            return List.of();
        }
        List<PaymentInfo> rows = new ArrayList<>();
        jdbc.query("select p.id, p.tenant_id, p.invoice_number, p.amount, p.currency, p.status, "
                        + "p.method, p.provider, p.provider_ref, p.period_month, p.period_year, "
                        + "p.failure_reason, p.paid_at, p.created_at, s.seats, pl.name as plan_name "
                        + "from payments p "
                        + "left join subscriptions s on s.id = p.subscription_id "
                        + "left join plans pl on pl.id = s.plan_id "
                        + "where p.tenant_id = ? order by p.created_at desc limit ?",
                rs -> {
                    rows.add(new PaymentInfo(
                            rs.getString("id"),
                            rs.getString("tenant_id"),
                            rs.getString("invoice_number"),
                            rs.getBigDecimal("amount"),
                            rs.getString("currency"),
                            rs.getString("status"),
                            rs.getString("method"),
                            rs.getString("provider"),
                            rs.getString("provider_ref"),
                            nullableInt(rs, "period_month"),
                            nullableInt(rs, "period_year"),
                            rs.getString("failure_reason"),
                            instant(rs, "paid_at"),
                            instant(rs, "created_at"),
                            nullableInt(rs, "seats"),
                            rs.getString("plan_name")));
                }, tenantId, limit);
        return rows;
    }

    @Override
    public ContentCounts contentCounts(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return ContentCounts.ZERO;
        }
        long employees = count("select count(*) from employee where tenant_id = ? and deleted_at is null",
                tenantId);
        long attendance = count("select count(*) from attendance_record where tenant_id = ?", tenantId);
        long storage = count("select coalesce(sum(size_bytes), 0) from document_file "
                + "where tenant_id = ? and deleted_at is null", tenantId);
        return new ContentCounts(employees, attendance, storage);
    }

    @Override
    public Map<String, ContentCounts> contentCountsByTenant() {
        Map<String, long[]> raw = new LinkedHashMap<>();
        accumulate(raw, "employee", "select tenant_id, count(*) as c from employee "
                + "where deleted_at is null group by tenant_id", 0);
        accumulate(raw, "attendance_record", "select tenant_id, count(*) as c from attendance_record "
                + "group by tenant_id", 1);
        accumulate(raw, "document_file", "select tenant_id, coalesce(sum(size_bytes), 0) as c "
                + "from document_file where deleted_at is null group by tenant_id", 2);
        Map<String, ContentCounts> result = new LinkedHashMap<>();
        raw.forEach((tenantId, values) -> result.put(tenantId,
                new ContentCounts(values[0], values[1], values[2])));
        return result;
    }

    @Override
    public Instant lastTenantAuditActivity(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        List<Instant> rows = jdbc.query("select max(created_at) as m from tenant_audit_log "
                        + "where tenant_id = ?",
                (rs, rowNum) -> instant(rs, "m"), tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public List<TenantAuditInfo> recentTenantAudit(String tenantId, int limit) {
        if (tenantId == null || tenantId.isBlank() || limit <= 0) {
            return List.of();
        }
        List<TenantAuditInfo> rows = new ArrayList<>();
        jdbc.query("select id, actor_email, actor_role, action, entity_type, entity_id, summary, created_at "
                        + "from tenant_audit_log where tenant_id = ? order by created_at desc limit ?",
                rs -> {
                    rows.add(new TenantAuditInfo(
                            rs.getString("id"),
                            rs.getString("actor_email"),
                            rs.getString("actor_role"),
                            rs.getString("action"),
                            rs.getString("entity_type"),
                            rs.getString("entity_id"),
                            rs.getString("summary"),
                            instant(rs, "created_at")));
                }, tenantId, limit);
        return rows;
    }

    @Override
    public long databaseSizeBytes() {
        try {
            Long size = jdbc.queryForObject("select pg_database_size(current_database())", Long.class);
            return size == null ? 0L : Math.max(size, 0L);
        } catch (RuntimeException ex) {
            // Non-Postgres datasource or missing privilege: report 0, never fail monitoring.
            return 0L;
        }
    }

    @Override
    public EmployeeStatus employeeStatus(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return null;
        }
        List<EmployeeStatus> rows = jdbc.query(
                "select deleted_at, employment_status from employee where id = ? and tenant_id = ?",
                (rs, rowNum) -> new EmployeeStatus(
                        instant(rs, "deleted_at") != null,
                        rs.getString("employment_status")),
                employeeId, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private long count(String sql, String tenantId) {
        Long value = jdbc.queryForObject(sql, Long.class, tenantId);
        return value == null ? 0L : value;
    }

    private void accumulate(Map<String, long[]> target, String table, String sql, int index) {
        jdbc.query(sql, rs -> {
            String tenantId = rs.getString("tenant_id");
            if (tenantId == null) {
                return;
            }
            long[] values = target.computeIfAbsent(tenantId, key -> new long[3]);
            values[index] = rs.getLong("c");
        });
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static Instant instant(ResultSet rs, String column) {
        try {
            OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
            if (value != null) {
                return value.toInstant();
            }
        } catch (SQLException | RuntimeException ignored) {
            // Fall through to the timestamp reader for other drivers.
        }
        try {
            java.sql.Timestamp value = rs.getTimestamp(column);
            return value == null ? null : value.toInstant();
        } catch (SQLException ex) {
            return null;
        }
    }
}
