package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.HolidayType;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Holiday rules mirror TS: tenant-scoped CRUD, soft delete on delete, type
 * defaults to PUBLIC, and the (tenant, date, name) duplicate rule from the TS
 * partial unique index.
 */
@ExtendWith(MockitoExtension.class)
class HolidayServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

    @Mock
    private HolidayRepository holidayRepository;

    private HolidayServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new HolidayServiceImpl(
                holidayRepository, Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC")));
    }

    private HolidayActorContext ctx() {
        return new HolidayActorContext(TENANT, "hr@example.com", "HR");
    }

    @Test
    void createDefaultsTypeToPublicAndStampsTenantContext() {
        when(holidayRepository.findByTenantIdAndDateAndNameAndDeletedAtIsNull(TENANT, DATE, "Founders Day"))
                .thenReturn(Optional.empty());
        when(holidayRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        HolidayDTO dto = service.createHoliday(ctx(), new HolidayCreateRequest("Founders Day", DATE, null));

        ArgumentCaptor<Holiday> captor = ArgumentCaptor.forClass(Holiday.class);
        verify(holidayRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getType()).isEqualTo(HolidayType.PUBLIC);
        assertThat(dto.type()).isEqualTo(HolidayType.PUBLIC);
        assertThat(dto.tenantId()).isEqualTo(TENANT);
        assertThat(dto.date()).isEqualTo(DATE);
        assertThat(dto.createdAt()).isEqualTo(LocalDateTime.of(2026, 6, 15, 4, 0));
    }

    @Test
    void duplicateDateAndNameIsRejected() {
        Holiday existing = new Holiday(TENANT, "Founders Day", DATE, HolidayType.PUBLIC);
        existing.setId("holiday-1");
        when(holidayRepository.findByTenantIdAndDateAndNameAndDeletedAtIsNull(TENANT, DATE, "Founders Day"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.createHoliday(ctx(), new HolidayCreateRequest("Founders Day", DATE, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already exists");
        verify(holidayRepository, never()).save(any());
    }

    @Test
    void patchRejectsMovingOntoAnotherHolidaysDateAndName() {
        Holiday target = new Holiday(TENANT, "Picnic", LocalDate.of(2026, 6, 16), HolidayType.COMPANY);
        target.setId("holiday-2");
        Holiday clash = new Holiday(TENANT, "Founders Day", DATE, HolidayType.PUBLIC);
        clash.setId("holiday-1");
        when(holidayRepository.findByIdAndTenantIdAndDeletedAtIsNull("holiday-2", TENANT))
                .thenReturn(Optional.of(target));
        when(holidayRepository.findByTenantIdAndDateAndNameAndDeletedAtIsNull(TENANT, DATE, "Founders Day"))
                .thenReturn(Optional.of(clash));

        assertThatThrownBy(() -> service.patchHoliday(
                        ctx(), "holiday-2", new HolidayPatchRequest("Founders Day", DATE, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already exists");
        verify(holidayRepository, never()).save(any());
    }

    @Test
    void listUsesRequestedYearWindowTenantScoped() {
        Holiday holiday = new Holiday(TENANT, "Founders Day", DATE, HolidayType.PUBLIC);
        holiday.setId("holiday-1");
        when(holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                        TENANT, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(holiday));

        HolidayListResponse response = service.listHolidays(ctx(), new HolidayListQuery(null));

        assertThat(response.year()).isEqualTo(2026);
        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).name()).isEqualTo("Founders Day");
    }

    @Test
    void deleteSoftDeletesAndReturnsTrue() {
        Holiday holiday = new Holiday(TENANT, "Founders Day", DATE, HolidayType.PUBLIC);
        holiday.setId("holiday-1");
        when(holidayRepository.findByIdAndTenantIdAndDeletedAtIsNull("holiday-1", TENANT))
                .thenReturn(Optional.of(holiday));
        when(holidayRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        boolean ok = service.deleteHoliday(ctx(), "holiday-1");

        assertThat(ok).isTrue();
        assertThat(holiday.getDeletedAt()).isEqualTo(LocalDateTime.of(2026, 6, 15, 4, 0));
    }

    @Test
    void patchMissingHolidayIsRejected() {
        when(holidayRepository.findByIdAndTenantIdAndDeletedAtIsNull("missing", TENANT))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.patchHoliday(ctx(), "missing", new HolidayPatchRequest("X", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Holiday not found");
    }
}
