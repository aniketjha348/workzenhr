package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.PayrollPeriodLockPort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Period-lock indicator: finalized payroll runs pass through, absent port stays empty. */
@ExtendWith(MockitoExtension.class)
class AttendancePeriodLockServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @Mock
    private PayrollPeriodLockPort payrollPeriodLockPort;

    private AttendancePeriodLockServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AttendancePeriodLockServiceImpl(
                Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void periodLocksMapsFinalizedPayrollRuns() {
        service.setPayrollPeriodLockPort(payrollPeriodLockPort);
        when(payrollPeriodLockPort.locksBetween(TENANT, TODAY, TODAY.plusDays(30)))
                .thenReturn(List.of(new PayrollPeriodLockPort.PeriodLock(
                        6, 2026, "PAID", LocalDateTime.of(2026, 6, 10, 12, 0), null)));

        AttendancePeriodLockResponse response =
                service.periodLocks(TENANT, TODAY, TODAY.plusDays(30));

        assertThat(response.from()).isEqualTo(TODAY);
        assertThat(response.to()).isEqualTo(TODAY.plusDays(30));
        assertThat(response.locks()).hasSize(1);
        assertThat(response.locks().get(0).periodMonth()).isEqualTo(6);
        assertThat(response.locks().get(0).periodYear()).isEqualTo(2026);
        assertThat(response.locks().get(0).status()).isEqualTo("PAID");
    }

    @Test
    void periodLocksWithoutPayrollPortIsEmptyAndDefaultsToToday() {
        AttendancePeriodLockResponse response = service.periodLocks(TENANT, null, null);

        assertThat(response.from()).isEqualTo(TODAY);
        assertThat(response.to()).isEqualTo(TODAY);
        assertThat(response.locks()).isEmpty();
    }

    @Test
    void periodLocksRejectsInvertedAndOversizedWindows() {
        assertThatThrownBy(() -> service.periodLocks(TENANT, TODAY, TODAY.minusDays(1)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must not be after");
        assertThatThrownBy(() -> service.periodLocks(TENANT, TODAY, TODAY.plusDays(400)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot exceed");
    }
}
