package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Auto check-out recompute (V13), one closed record at a time. Guards, in
 * order: tenant-scoped record exists; BIOMETRIC-sourced records are refused
 * outright (their raw punches are the canonical biometric pipeline's and are
 * never overwritten here — the biometric subpackage is untouched by this
 * recompute); the record must have a check-in and no check-out; the record
 * date must be closed (strictly before today on the injected clock); the
 * resolved shift must configure a mode whose candidate is after the check-in
 * and not in the future. The resolver context is enriched via the optional
 * {@link EmployeeShiftContextPort} when wired (current org facts; see
 * {@code PunchServiceImpl}), and employee-only when the port is absent/empty.
 * The result is applied with the same atomic
 * {@code claimCheckOut} the manual punch uses, so a concurrent real
 * check-out always wins and this path loses cleanly.
 */
@Service
@Transactional(readOnly = true)
public class AutoCheckoutServiceImpl implements AutoCheckoutService {

    static final String BIOMETRIC_SOURCE = "BIOMETRIC";

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final ShiftAssignmentResolver resolver;
    private final Clock clock;
    /** Optional org-context hook; null in the legacy 3-arg construction (employee-only context). */
    private final ObjectProvider<EmployeeShiftContextPort> shiftContext;

    @Autowired
    public AutoCheckoutServiceImpl(AttendanceRecordRepository attendanceRecordRepository,
                                   ShiftAssignmentResolver resolver,
                                   Clock clock,
                                   ObjectProvider<EmployeeShiftContextPort> shiftContext) {
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.resolver = resolver;
        this.clock = clock;
        this.shiftContext = shiftContext;
    }

    /** Legacy construction without the shift-context port: employee-only resolver context. */
    public AutoCheckoutServiceImpl(AttendanceRecordRepository attendanceRecordRepository,
                                   ShiftAssignmentResolver resolver,
                                   Clock clock) {
        this(attendanceRecordRepository, resolver, clock, null);
    }

    @Override
    @Transactional
    public AttendanceRecordDTO applyAutoCheckout(ShiftActorContext context, String attendanceRecordId) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        AttendanceRecord record = attendanceRecordRepository.findByIdAndTenantId(attendanceRecordId, tenantId)
                .orElseThrow(() -> new BusinessException("Attendance record not found."));

        if (BIOMETRIC_SOURCE.equals(record.getSource())) {
            throw new BusinessException("Auto check-out cannot overwrite biometric punch records.");
        }
        if (record.getCheckIn() == null) {
            throw new BusinessException("This record has no check-in to auto check out.");
        }
        if (record.getCheckOut() != null) {
            throw new BusinessException("This record already has a check-out.");
        }
        // Business "today" is the tenant's local date, not the UTC date
        // (otherwise an IST tenant cannot close yesterday until 05:30 local).
        LocalDate today = AttendanceShiftCalculator.businessToday(tenantId, clock);
        if (!record.getDate().isBefore(today)) {
            throw new BusinessException("Attendance day is not closed yet.");
        }

        Shift shift = resolver.resolveShift(tenantId,
                assignmentContextFor(tenantId, record.getEmployeeId()), record.getDate());
        Optional<LocalDateTime> candidate = AttendanceShiftCalculator.computeAutoCheckOut(
                shift, record.getDate(), record.getCheckIn());
        if (candidate.isEmpty()) {
            throw new BusinessException("The applicable shift has no auto check-out configured.");
        }
        LocalDateTime now = AttendanceShiftCalculator.businessNow(tenantId, clock);
        if (candidate.get().isAfter(now)) {
            throw new BusinessException("Computed auto check-out is in the future.");
        }

        AttendanceShiftCalculator.Facts facts = AttendanceShiftCalculator.attendanceFromShift(
                shift, record.getCheckIn(), candidate.get());
        int claimed = attendanceRecordRepository.claimCheckOut(
                record.getId(), tenantId, candidate.get(), facts.workedMinutes(), facts.overtimeMinutes(), now);
        if (claimed != 1) {
            throw new BusinessException("This record already has a check-out.");
        }
        AttendanceRecord updated = attendanceRecordRepository.findByIdAndTenantId(record.getId(), tenantId)
                .orElseThrow(() -> new BusinessException("Attendance record not found."));
        return AttendanceShiftCalculator.toRecordDTO(updated);
    }

    /**
     * Resolver context enriched via the optional {@link EmployeeShiftContextPort};
     * employee-only when the port is not wired or returns empty. The EMPLOYEE
     * tier keys on the requested {@code employeeId}, never on the port's echo.
     */
    private EmployeeAssignmentContext assignmentContextFor(String tenantId, String employeeId) {
        EmployeeShiftContextPort port = shiftContext == null ? null : shiftContext.getIfAvailable();
        if (port == null) {
            return EmployeeAssignmentContext.forEmployee(employeeId);
        }
        Optional<EmployeeShiftContextPort.EmployeeShiftContext> fetched = port.fetch(tenantId, employeeId);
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
}
