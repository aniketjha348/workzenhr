package com.workzenhr.modules.attendance.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

/**
 * Payroll LOP feed policy: only ABSENT (1.0) and HALF_DAY (0.5) count. An
 * approved WFH marker must never be deducted, so the query must not include
 * the WFH status.
 */
class AttendanceLopPortAdapterTest {

    @Test
    void lopQueryCountsOnlyAbsentAndHalfDay() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AttendanceLopPortAdapter adapter = new AttendanceLopPortAdapter(jdbc);
        LocalDate from = LocalDate.parse("2026-12-01");
        LocalDate to = LocalDate.parse("2026-12-31");

        adapter.lopDaysByEmployee("tenant-1", from, to);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowCallbackHandler.class),
                eq("tenant-1"), eq(from), eq(to));
        assertThat(sql.getValue())
                .contains("status in ('ABSENT', 'HALF_DAY')")
                .doesNotContain("WFH");
    }
}
