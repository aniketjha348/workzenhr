package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.HolidayType;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Holiday operations — port of TS {@code holiday.service.server.ts}.
 *
 * <p>Tenant-scoped CRUD with soft deletes. Duplicate rule mirrors the TS DB
 * partial unique index {@code (tenantId, date, name) WHERE deletedAt IS NULL}:
 * the same name on the same date for the tenant is rejected (a different name
 * on the same date is a different holiday, as in TS). Type defaults to PUBLIC.
 * List year defaults to the current year (Clock zone; the TS tenant-timezone
 * lookup is deferred to the integrator). Tenant audits from TS are deferred
 * to the common audit writer — not faked here.
 */
@Service
@Transactional(readOnly = true)
public class HolidayServiceImpl implements HolidayService {

    private final HolidayRepository holidayRepository;
    private final Clock clock;

    @Autowired
    public HolidayServiceImpl(HolidayRepository holidayRepository, Clock clock) {
        this.holidayRepository = holidayRepository;
        this.clock = clock;
    }

    @Override
    public HolidayListResponse listHolidays(HolidayActorContext context, HolidayListQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        int year = query.year() != null ? query.year()
                : AttendanceShiftCalculator.businessToday(tenantId, clock).getYear();
        if (year < 2000 || year > 2200) {
            throw new BusinessException("year must be between 2000 and 2200.");
        }
        List<Holiday> holidays = holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                tenantId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        List<HolidayDTO> rows = holidays.stream().map(AttendanceShiftCalculator::toHolidayDTO).toList();
        return new HolidayListResponse(rows, year);
    }

    @Override
    @Transactional
    public HolidayDTO createHoliday(HolidayActorContext context, HolidayCreateRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        if (request.name() == null || request.name().isBlank()) {
            throw new BusinessException("Holiday name is required.");
        }
        if (request.date() == null) {
            throw new BusinessException("Holiday date is required.");
        }
        assertNotDuplicate(tenantId, request.date(), request.name(), null);

        LocalDateTime now = LocalDateTime.now(clock);
        Holiday holiday = new Holiday(
                tenantId,
                request.name(),
                request.date(),
                request.type() != null ? request.type() : HolidayType.PUBLIC);
        holiday.setCreatedAt(now);
        holiday.setUpdatedAt(now);
        try {
            holiday = holidayRepository.save(holiday);
        } catch (DataIntegrityViolationException ex) {
            // Partial-unique-index backstop (concurrent create).
            throw new BusinessException("A holiday with this name already exists on this date.");
        }
        return AttendanceShiftCalculator.toHolidayDTO(holiday);
    }

    @Override
    @Transactional
    public HolidayDTO patchHoliday(HolidayActorContext context, String id, HolidayPatchRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        Holiday existing = findActiveOrThrow(tenantId, id);

        String mergedName = request.name() != null ? request.name() : existing.getName();
        LocalDate mergedDate = request.date() != null ? request.date() : existing.getDate();
        assertNotDuplicate(tenantId, mergedDate, mergedName, existing.getId());

        if (request.name() != null) {
            existing.setName(request.name());
        }
        if (request.date() != null) {
            existing.setDate(request.date());
        }
        if (request.type() != null) {
            existing.setType(request.type());
        }
        existing.setUpdatedAt(LocalDateTime.now(clock));
        try {
            existing = holidayRepository.save(existing);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("A holiday with this name already exists on this date.");
        }
        return AttendanceShiftCalculator.toHolidayDTO(existing);
    }

    @Override
    @Transactional
    public boolean deleteHoliday(HolidayActorContext context, String id) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        Holiday existing = findActiveOrThrow(tenantId, id);
        existing.setDeletedAt(LocalDateTime.now(clock));
        holidayRepository.save(existing);
        return true;
    }

    private Holiday findActiveOrThrow(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Holiday not found.");
        }
        return holidayRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Holiday not found."));
    }

    private void assertNotDuplicate(String tenantId, LocalDate date, String name, String excludeId) {
        holidayRepository
                .findByTenantIdAndDateAndNameAndDeletedAtIsNull(tenantId, date, name)
                .filter(other -> excludeId == null || !excludeId.equals(other.getId()))
                .ifPresent(other -> {
                    throw new BusinessException("A holiday with this name already exists on this date.");
                });
    }
}
