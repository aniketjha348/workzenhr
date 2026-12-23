package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Punch operations — port of TS {@code punch.service.server.ts} (check-in /
 * check-out, overnight shift-date attribution, open-session guard and the
 * conditional punch claims).
 *
 * <p>Tenant and employee come only from {@link PunchActorContext}. TS resolves
 * the employee's <em>assigned</em> shift first and the tenant timezone from the
 * tenant row; the timezone comes via the actor context (tenant profile port in
 * the controller) and the assigned shift via {@link ShiftAssignmentResolver}
 * when injected (EMPLOYEE &gt; DEPARTMENT &gt; TEAM &gt; LOCATION &gt; DESIGNATION
 * &gt; legacy &gt; tenant default &gt; static TS fallback 09:00–18:00/60/15/45).
 * The org dimensions for the group/legacy tiers come from the optional
 * {@link EmployeeShiftContextPort} (employees-owned adapter; {@code teamIds}
 * is empty until an employee-to-team membership model exists); when no port
 * is wired or it returns empty, resolution is employee-only exactly as
 * before. Without a resolver (legacy 3-arg construction, existing unit
 * tests) resolution is exactly the historical tenant-default behaviour. The
 * actor-context timezone → injected {@link Clock} zone chain is unchanged.
 * Late/worked/overtime
 * derivation follows TS {@code attendanceFromShift} (grace from the shift,
 * worked = raw span − break, overtime = raw span − scheduled length when past
 * the shift's overtime-after threshold).
 *
 * <p>V13 auto check-out: an open session on a previous date normally blocks
 * check-in (TS OPEN_SHIFT guard). When the applicable shift configured an
 * auto check-out mode and the computed candidate is due, the open record is
 * closed first through the same atomic {@code claimCheckOut} — never for
 * BIOMETRIC-sourced records, whose raw punches stay canonical.
 */
@Service
@Transactional
public class PunchServiceImpl implements PunchService {

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final ShiftRepository shiftRepository;
    private final Clock clock;
    /** Null in the legacy 3-arg construction: resolution then matches pre-V13 exactly. */
    private final ShiftAssignmentResolver resolver;
    /**
     * Optional org-context hook (employees adapter). Null in the legacy 3-/4-arg
     * constructions (direct unit-test instantiation) and absent in any
     * deployment without the employees module — the resolver context is then
     * employee-only, exactly as before this wiring.
     */
    private final ObjectProvider<EmployeeShiftContextPort> shiftContext;

    @Autowired
    public PunchServiceImpl(
            AttendanceRecordRepository attendanceRecordRepository,
            ShiftRepository shiftRepository,
            Clock clock,
            ShiftAssignmentResolver resolver,
            ObjectProvider<EmployeeShiftContextPort> shiftContext) {
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.shiftRepository = shiftRepository;
        this.clock = clock;
        this.resolver = resolver;
        this.shiftContext = shiftContext;
    }

    /** Legacy construction without the shift-context port: employee-only resolver context. */
    public PunchServiceImpl(
            AttendanceRecordRepository attendanceRecordRepository,
            ShiftRepository shiftRepository,
            Clock clock,
            ShiftAssignmentResolver resolver) {
        this(attendanceRecordRepository, shiftRepository, clock, resolver, null);
    }

    public PunchServiceImpl(
            AttendanceRecordRepository attendanceRecordRepository,
            ShiftRepository shiftRepository,
            Clock clock) {
        this(attendanceRecordRepository, shiftRepository, clock, null);
    }

    @Override
    public AttendanceRecordDTO checkIn(PunchActorContext context, PunchGeo geo) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        String employeeId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());
        ZoneId zone = AttendanceShiftCalculator.resolveZone(context.timezone(), clock);

        // Base shift only attributes the punch to a shift date (overnight
        // rule); the employee's effective-dated assignment for that date wins.
        Shift baseShift = AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);
        LocalDateTime now = AttendanceShiftCalculator.nowInZone(clock, zone);
        LocalDate baseDate = AttendanceShiftCalculator.shiftDateForPunch(now, baseShift);
        Shift shift = resolveShiftFor(tenantId, employeeId, baseDate);
        LocalDate today = AttendanceShiftCalculator.shiftDateForPunch(now, shift);

        AttendanceRecord existing =
                attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(tenantId, employeeId, today).orElse(null);
        if (existing != null && existing.getCheckIn() != null) {
            throw new BusinessException("You have already checked in today.");
        }

        // An open session on the previous date (forgotten punch-out) must be
        // closed before a new one starts (TS OPEN_SHIFT guard).
        LocalDate yesterday = now.toLocalDate().minusDays(1);
        Set<LocalDate> otherDates = new LinkedHashSet<>(List.of(yesterday));
        otherDates.remove(today);
        if (!otherDates.isEmpty()) {
            List<AttendanceRecord> openOther =
                    attendanceRecordRepository
                            .findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                                    tenantId, employeeId, otherDates);
            // V13: close forgotten punch-outs first when the applicable shift
            // configured auto check-out and its candidate is due; anything
            // still open afterwards blocks check-in exactly as before.
            AttendanceRecord stillOpen = null;
            for (AttendanceRecord open : openOther) {
                if (!tryAutoCloseOpenRecord(tenantId, open, now) && stillOpen == null) {
                    stillOpen = open;
                }
            }
            if (stillOpen != null) {
                throw new BusinessException(
                        "You still have an open shift from " + stillOpen.getDate()
                                + ". Please check out before checking in again.");
            }
        }

        AttendanceShiftCalculator.Facts facts = AttendanceShiftCalculator.attendanceFromShift(shift, now, null);

        AttendanceRecord record;
        if (existing != null) {
            // Conditional claim (TS updateMany where checkIn IS NULL): a
            // concurrent punch-in on the same row must lose, not overwrite.
            // Punching in also clears the stale system note on
            // ABSENT/ON_LEAVE/HOLIDAY rows, as in TS.
            boolean clearNote = existing.getStatus() == AttendanceStatus.ABSENT
                    || existing.getStatus() == AttendanceStatus.ON_LEAVE
                    || existing.getStatus() == AttendanceStatus.WFH
                    || existing.getStatus() == AttendanceStatus.HOLIDAY;
            int claimed = attendanceRecordRepository.claimCheckIn(
                    existing.getId(),
                    tenantId,
                    now,
                    facts.status(),
                    facts.lateMinutes(),
                    "WEB",
                    clearNote ? null : existing.getNote(),
                    now);
            if (claimed != 1) {
                throw new BusinessException("You have already checked in today.");
            }
            record = attendanceRecordRepository
                    .findByIdAndTenantId(existing.getId(), tenantId)
                    .orElseThrow(() -> new BusinessException("Attendance record not found."));
            if (geo != null) {
                record.setCheckInLatitude(geo.latitude());
                record.setCheckInLongitude(geo.longitude());
                record.setCheckInAccuracyMeters(geo.accuracyMeters());
                record = attendanceRecordRepository.save(record);
            }
        } else {
            AttendanceRecord created = new AttendanceRecord(tenantId, employeeId, today);
            created.setCheckIn(now);
            created.setStatus(facts.status());
            created.setLateMinutes(facts.lateMinutes());
            created.setSource("WEB");
            if (geo != null) {
                created.setCheckInLatitude(geo.latitude());
                created.setCheckInLongitude(geo.longitude());
                created.setCheckInAccuracyMeters(geo.accuracyMeters());
            }
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            try {
                record = attendanceRecordRepository.save(created);
            } catch (DataIntegrityViolationException ex) {
                // Lost the create race against a concurrent punch — the
                // (tenant, employee, date) unique backstop fired (TS P2002).
                throw new BusinessException("You have already checked in today.");
            }
        }
        return AttendanceShiftCalculator.toRecordDTO(record);
    }

    @Override
    public AttendanceRecordDTO checkOut(PunchActorContext context, PunchGeo geo) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        String employeeId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());
        ZoneId zone = AttendanceShiftCalculator.resolveZone(context.timezone(), clock);

        Shift baseShift = AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);
        LocalDateTime now = AttendanceShiftCalculator.nowInZone(clock, zone);

        // The open session may live on the previous date's record (22:00
        // check-in, 06:00 next-morning check-out), so consider the punch's
        // shift date plus today/yesterday (TS check-out lookup).
        LocalDate wallToday = now.toLocalDate();
        Set<LocalDate> candidateDates = new LinkedHashSet<>(List.of(
                AttendanceShiftCalculator.shiftDateForPunch(now, baseShift),
                wallToday,
                wallToday.minusDays(1)));
        List<AttendanceRecord> candidates =
                attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(
                        tenantId, employeeId, new ArrayList<>(candidateDates));

        AttendanceRecord open = null;
        boolean alreadyCheckedOut = false;
        for (AttendanceRecord candidate : candidates) {
            if (candidate.getCheckIn() != null && candidate.getCheckOut() == null) {
                open = candidate;
                break;
            }
            if (candidate.getCheckIn() != null && candidate.getCheckOut() != null) {
                alreadyCheckedOut = true;
            }
        }
        if (open == null) {
            if (alreadyCheckedOut) {
                throw new BusinessException("You have already checked out today.");
            }
            throw new BusinessException("You have not checked in today.");
        }

        // As in TS, check-out recomputes only worked/overtime from the
        // check-in; status/lateMinutes stay as derived at check-in. The shift
        // is the one effective on the open record's date, not today's.
        Shift shift = resolveShiftFor(tenantId, employeeId, open.getDate());
        AttendanceShiftCalculator.Facts facts =
                AttendanceShiftCalculator.attendanceFromShift(shift, open.getCheckIn(), now);
        int claimed = attendanceRecordRepository.claimCheckOut(
                open.getId(), tenantId, now, facts.workedMinutes(), facts.overtimeMinutes(), now);
        if (claimed != 1) {
            throw new BusinessException("You have already checked out today.");
        }
        AttendanceRecord updated = attendanceRecordRepository
                .findByIdAndTenantId(open.getId(), tenantId)
                .orElseThrow(() -> new BusinessException("Attendance record not found."));
        if (geo != null) {
            updated.setCheckOutLatitude(geo.latitude());
            updated.setCheckOutLongitude(geo.longitude());
            updated.setCheckOutAccuracyMeters(geo.accuracyMeters());
            updated = attendanceRecordRepository.save(updated);
        }
        return AttendanceShiftCalculator.toRecordDTO(updated);
    }

    /** Employee-effective shift for a date; tenant default → static fallback when no resolver is wired. */
    private Shift resolveShiftFor(String tenantId, String employeeId, LocalDate date) {
        if (resolver == null) {
            return AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);
        }
        return resolver.resolveShift(tenantId, assignmentContextFor(tenantId, employeeId), date);
    }

    /**
     * Resolver context enriched with the employee's org dimensions via the
     * optional {@link EmployeeShiftContextPort}; employee-only when the port
     * is not wired or the employee is absent in the tenant (the pre-wiring
     * behaviour). The EMPLOYEE tier keys on the requested {@code employeeId},
     * never on the port's echo.
     */
    private EmployeeAssignmentContext assignmentContextFor(String tenantId, String employeeId) {
        EmployeeShiftContextPort port = shiftContext == null ? null : shiftContext.getIfAvailable();
        if (port == null) {
            return EmployeeAssignmentContext.forEmployee(employeeId);
        }
        java.util.Optional<EmployeeShiftContextPort.EmployeeShiftContext> fetched = port.fetch(tenantId, employeeId);
        if (fetched == null || fetched.isEmpty()) {
            return EmployeeAssignmentContext.forEmployee(employeeId);
        }
        EmployeeShiftContextPort.EmployeeShiftContext facts = fetched.get();
        return new EmployeeAssignmentContext(
                employeeId,
                facts.departmentId(),
                facts.teamIds(),
                facts.locationId(),
                facts.designationId(),
                facts.legacyShiftId());
    }

    /**
     * Closes a forgotten punch-out via the shift's auto check-out mode when
     * the candidate is due. Returns false (record stays open, blocking
     * check-in as before) when no resolver/mode applies, the candidate is in
     * the future, the record is BIOMETRIC-sourced, or a concurrent check-out
     * won the claim.
     */
    private boolean tryAutoCloseOpenRecord(String tenantId, AttendanceRecord open, LocalDateTime now) {
        if (resolver == null || open.getCheckIn() == null || AutoCheckoutServiceImpl.BIOMETRIC_SOURCE.equals(open.getSource())) {
            return false;
        }
        Shift shift = resolveShiftFor(tenantId, open.getEmployeeId(), open.getDate());
        java.util.Optional<LocalDateTime> candidate = AttendanceShiftCalculator.computeAutoCheckOut(
                shift, open.getDate(), open.getCheckIn());
        if (candidate.isEmpty() || candidate.get().isAfter(now)) {
            return false;
        }
        AttendanceShiftCalculator.Facts facts = AttendanceShiftCalculator.attendanceFromShift(
                shift, open.getCheckIn(), candidate.get());
        int claimed = attendanceRecordRepository.claimCheckOut(
                open.getId(), tenantId, candidate.get(), facts.workedMinutes(), facts.overtimeMinutes(), now);
        return claimed == 1;
    }
}
