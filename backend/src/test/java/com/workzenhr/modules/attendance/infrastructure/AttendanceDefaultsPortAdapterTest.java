package com.workzenhr.modules.attendance.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.HolidayType;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.platform.tenant.AttendanceDefaultsPort;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Attendance baseline seeding: a default 09:00–18:00 shift (Sunday off) and
 * the current year's national holidays; nothing is duplicated on replay.
 */
class AttendanceDefaultsPortAdapterTest {

    private ShiftRepository shiftRepository;
    private HolidayRepository holidayRepository;
    private AttendanceDefaultsPortAdapter adapter;

    @BeforeEach
    void setUp() {
        shiftRepository = mock(ShiftRepository.class);
        holidayRepository = mock(HolidayRepository.class);
        adapter = new AttendanceDefaultsPortAdapter(shiftRepository, holidayRepository);
        when(shiftRepository.save(any(Shift.class))).thenAnswer(inv -> {
            Shift shift = inv.getArgument(0);
            shift.setId("shift-1");
            return shift;
        });
        when(holidayRepository.save(any(Holiday.class))).thenAnswer(inv -> inv.getArgument(0));
        when(holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                eq("t1"), any(), any())).thenReturn(List.of());
    }

    @Test
    void emptyTenantGetsGeneralShiftAndThreeNationalHolidays() {
        AttendanceDefaultsPort.ShiftDefaults defaults = adapter.seedDefaults("t1");

        assertEquals("shift-1", defaults.shiftId());
        assertEquals("General Shift", defaults.shiftName());

        ArgumentCaptor<Shift> shift = ArgumentCaptor.forClass(Shift.class);
        verify(shiftRepository).save(shift.capture());
        assertEquals("09:00", shift.getValue().getStartTime());
        assertEquals("18:00", shift.getValue().getEndTime());
        assertEquals(60, shift.getValue().getBreakMinutes());
        assertEquals(Boolean.TRUE, shift.getValue().getIsDefault());
        assertEquals(480, shift.getValue().getExpectedHoursMinutes());
        assertNotNull(shift.getValue().getWeeklyOffDays());
        assertEquals(1, shift.getValue().getWeeklyOffDays().length);
        assertEquals(0, shift.getValue().getWeeklyOffDays()[0]);

        ArgumentCaptor<Holiday> holiday = ArgumentCaptor.forClass(Holiday.class);
        verify(holidayRepository, times(3)).save(holiday.capture());
        List<Holiday> saved = holiday.getAllValues();
        int year = LocalDate.now().getYear();
        assertEquals(LocalDate.of(year, 1, 26), saved.get(0).getDate());
        assertEquals("Republic Day", saved.get(0).getName());
        assertEquals(HolidayType.PUBLIC, saved.get(0).getType());
        assertEquals(LocalDate.of(year, 8, 15), saved.get(1).getDate());
        assertEquals(LocalDate.of(year, 10, 2), saved.get(2).getDate());
    }

    @Test
    void existingShiftAndHolidayYearAreNotDuplicated() {
        Shift existing = new Shift();
        existing.setId("shift-existing");
        existing.setName("Night Shift");
        when(shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc("t1"))
                .thenReturn(List.of(existing));
        when(holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                eq("t1"), any(), any())).thenReturn(List.of(new Holiday()));

        AttendanceDefaultsPort.ShiftDefaults defaults = adapter.seedDefaults("t1");

        assertEquals("shift-existing", defaults.shiftId());
        assertEquals("Night Shift", defaults.shiftName());
        verify(shiftRepository, never()).save(any());
        verify(holidayRepository, never()).save(any());
    }

    @Test
    void blankTenantIsANoOp() {
        AttendanceDefaultsPort.ShiftDefaults defaults = adapter.seedDefaults(" ");

        assertEquals(null, defaults.shiftId());
        verify(shiftRepository, never()).save(any());
        verify(holidayRepository, never()).save(any());
    }
}
