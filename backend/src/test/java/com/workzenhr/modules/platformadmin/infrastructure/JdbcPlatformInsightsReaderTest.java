package com.workzenhr.modules.platformadmin.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.platformadmin.application.PlatformInsightsReader;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

/** Mapping-level tests for the platform insights SQL projections (mocked JDBC). */
class JdbcPlatformInsightsReaderTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final JdbcPlatformInsightsReader reader = new JdbcPlatformInsightsReader(jdbc);

    private static ResultSet resultSet(String... columnsAndValues) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        for (int i = 0; i + 1 < columnsAndValues.length; i += 2) {
            String column = columnsAndValues[i];
            String value = columnsAndValues[i + 1];
            if (value == null) {
                when(rs.getString(column)).thenReturn(null);
                when(rs.getObject(column, java.time.OffsetDateTime.class)).thenReturn(null);
            } else {
                when(rs.getString(column)).thenReturn(value);
            }
        }
        return rs;
    }

    @Test
    void mrrUsesTsFormulaYearlyOverTwelveAndMonthlyTimesSeats() throws Exception {
        ResultSet yearly = mock(ResultSet.class);
        when(yearly.getString("billing_cycle")).thenReturn("YEARLY");
        when(yearly.getInt("seats")).thenReturn(2);
        when(yearly.getInt("price_monthly")).thenReturn(499);
        when(yearly.getInt("price_yearly")).thenReturn(4990);
        ResultSet monthly = mock(ResultSet.class);
        when(monthly.getString("billing_cycle")).thenReturn("MONTHLY");
        when(monthly.getInt("seats")).thenReturn(3);
        when(monthly.getInt("price_monthly")).thenReturn(149);
        when(monthly.getInt("price_yearly")).thenReturn(1490);

        doAnswer(inv -> {
            RowCallbackHandler handler = inv.getArgument(1);
            handler.processRow(yearly);
            handler.processRow(monthly);
            return null;
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.any(RowCallbackHandler.class));

        double mrr = reader.mrrRupees();
        // 4990/12*2 = 831.666..., + 3*149 = 447 => 1278.666...
        assertEquals(1278.6667, mrr, 0.001);
    }

    @Test
    void planMixMapsRowsInOrder() throws Exception {
        ResultSet row = mock(ResultSet.class);
        when(row.getString("key")).thenReturn("professional");
        when(row.getString("name")).thenReturn("Professional");
        when(row.getLong("c")).thenReturn(4L);
        doAnswer(inv -> {
            RowCallbackHandler handler = inv.getArgument(1);
            handler.processRow(row);
            return null;
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.any(RowCallbackHandler.class));

        List<PlatformInsightsReader.PlanMixRow> mix = reader.planMix();
        assertEquals(1, mix.size());
        assertEquals("professional", mix.get(0).planKey());
        assertEquals("Professional", mix.get(0).planName());
        assertEquals(4L, mix.get(0).count());
    }

    @Test
    void liveEmployeesByTenantMapsCounts() throws Exception {
        ResultSet row = resultSet("tenant_id", "t1");
        when(row.getLong("c")).thenReturn(5L);
        doAnswer(inv -> {
            RowCallbackHandler handler = inv.getArgument(1);
            handler.processRow(row);
            return null;
        }).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.any(RowCallbackHandler.class));

        Map<String, Long> counts = reader.liveEmployeesByTenant();
        assertEquals(Map.of("t1", 5L), counts);
    }

    @Test
    void trialSubscriptionsAndLiveUsersReturnCounts() {
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("s.status = 'TRIAL'"), eq(Long.class)))
                .thenReturn(2L);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("u.deleted_at is null"), eq(Long.class)))
                .thenReturn(9L);

        assertEquals(2L, reader.countTrialSubscriptions());
        assertEquals(9L, reader.countLiveTenantUsers());
    }

    @Test
    void paidRevenueSinceConvertsNullAndDecimal() {
        Instant since = Instant.parse("2026-12-01T00:00:00Z");
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("sum(amount)"), eq(BigDecimal.class),
                org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(new BigDecimal("1500.50"));
        assertEquals(1500.50, reader.paidRevenueSince(since), 0.0001);

        // Null since short-circuits without touching the database.
        assertEquals(0.0, reader.paidRevenueSince(null), 0.0001);
    }

    @Test
    void databaseSizeFallsBackToZeroWhenTheQueryFails() {
        when(jdbc.queryForObject(eq("select pg_database_size(current_database())"), eq(Long.class)))
                .thenReturn(4096L);
        assertEquals(4096L, reader.databaseSizeBytes());

        JdbcTemplate failing = mock(JdbcTemplate.class);
        when(failing.queryForObject(anyString(), eq(Long.class)))
                .thenThrow(new IllegalStateException("not postgres"));
        assertEquals(0L, new JdbcPlatformInsightsReader(failing).databaseSizeBytes());
    }

    @Test
    void blankScopeShortCircuitsWithoutDatabaseCalls() {
        assertTrue(reader.recentPayments(null, 10).isEmpty());
        assertTrue(reader.recentTenantAudit("", 5).isEmpty());
        assertEquals(PlatformInsightsReader.ContentCounts.ZERO, reader.contentCounts(" "));
        assertEquals(0L, reader.databaseSizeBytes());
    }
}
