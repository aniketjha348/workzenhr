package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.HolidayType;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftType;
import com.workzenhr.platform.tenant.AttendanceDefaultsPort;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attendance-owned adapter for {@link AttendanceDefaultsPort}: a default
 * 09:00–18:00 shift (Sunday off) and the current year's three national
 * holidays, so check-in/out and the holiday calendar work immediately.
 *
 * <p>Non-destructive: an existing shift set is reused (default shift first),
 * and holidays are seeded only when the tenant has none in the current year.
 */
@Component
public class AttendanceDefaultsPortAdapter implements AttendanceDefaultsPort {

    private final ShiftRepository shiftRepository;
    private final HolidayRepository holidayRepository;

    public AttendanceDefaultsPortAdapter(ShiftRepository shiftRepository,
                                         HolidayRepository holidayRepository) {
        this.shiftRepository = shiftRepository;
        this.holidayRepository = holidayRepository;
    }

    @Override
    @Transactional
    public ShiftDefaults seedDefaults(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return new ShiftDefaults(null, null);
        }
        Shift shift = defaultShift(tenantId);
        seedNationalHolidays(tenantId);
        return new ShiftDefaults(shift.getId(), shift.getName());
    }

    private Shift defaultShift(String tenantId) {
        List<Shift> shifts = shiftRepository
                .findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(tenantId);
        if (!shifts.isEmpty()) {
            return shifts.get(0);
        }
        LocalDateTime now = LocalDateTime.now();
        Shift shift = new Shift();
        shift.setTenantId(tenantId);
        shift.setName("General Shift");
        shift.setStartTime("09:00");
        shift.setEndTime("18:00");
        shift.setBreakMinutes(60);
        shift.setGraceMinutes(15);
        shift.setOvertimeAfterMinutes(45);
        shift.setIsDefault(Boolean.TRUE);
        shift.setShiftType(ShiftType.FIXED);
        shift.setAutoCheckOutMode(com.workzenhr.modules.attendance.domain.AutoCheckOutMode.NONE);
        shift.setExpectedHoursMinutes(480);
        shift.setWeeklyOffDays(new Integer[] {0});
        shift.setCreatedAt(now);
        shift.setUpdatedAt(now);
        return shiftRepository.save(shift);
    }

    /**
     * National holidays (India) for the current year — fixed-date only, so no
     * lunar-calendar guessing: Republic Day, Independence Day, Gandhi Jayanti.
     * HR edits/extends the calendar per workspace.
     */
    private void seedNationalHolidays(String tenantId) {
        int year = com.workzenhr.platform.tenant.TenantDates.today(tenantId).getYear();
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        if (!holidayRepository
                .findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(tenantId, from, to)
                .isEmpty()) {
            return;
        }
        createHoliday(tenantId, "Republic Day", LocalDate.of(year, 1, 26));
        createHoliday(tenantId, "Independence Day", LocalDate.of(year, 8, 15));
        createHoliday(tenantId, "Gandhi Jayanti", LocalDate.of(year, 10, 2));
    }

    private void createHoliday(String tenantId, String name, LocalDate date) {
        LocalDateTime now = LocalDateTime.now();
        Holiday holiday = new Holiday();
        holiday.setTenantId(tenantId);
        holiday.setName(name);
        holiday.setDate(date);
        holiday.setType(HolidayType.PUBLIC);
        holiday.setCreatedAt(now);
        holiday.setUpdatedAt(now);
        holidayRepository.save(holiday);
    }
}
