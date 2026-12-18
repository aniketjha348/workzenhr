package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftType;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.EmployeeShiftAssignmentPort;
import com.workzenhr.platform.tenant.EmployeeShiftAssignmentPort.EmployeeShiftAssignment;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shift operations — port of TS {@code shift.service.server.ts} (list / create
 * / patch / delete / assign, incl. the single-default rule).
 *
 * <p>Mirrored invariants: at most one default shift per tenant (creating or
 * promoting a default demotes the others); start/end times must differ
 * (merged-value check on patch, TS schema+service rule); deleting the
 * tenant's only/default shift is refused while it is the sole shift, and
 * deleting a default promotes the oldest remaining shift (TS
 * {@code firstDefaultCandidate} — never leave real shifts with no default, or
 * resolution silently falls back to the static shift); soft delete clears
 * {@code isDefault}; duplicate active name per tenant rejected (TS partial
 * unique index {@code (tenantId, name) WHERE deletedAt IS NULL}). Defaults
 * 60/15/45/false mirror the TS create schema.
 *
 * <p>V13 management fields (shift type, core hours, auto check-out
 * mode/value, expected/half-day minutes, weekly off days) are additive on
 * create/patch with merged-value validation in
 * {@link AttendanceShiftCalculator}; pre-V13 payloads (all null) keep the
 * historical defaults FIXED/NONE/null.
 *
 * <p>Employees-module boundary: {@link #assignShift} writes {@code Employee
 * .shiftId} through the {@link EmployeeShiftAssignmentPort} hook (employees-owned
 * adapter); when no adapter is deployed the assignment is refused honestly.
 * Effective-dated/group assignments are {@link ShiftAssignmentService} rows.
 * <p>{@link #listShifts} roster rows, headcounts, {@code assignedCount} and
 * assignment names are filled from the optional {@code EmployeeRosterPort}
 * (batched; unknown/absent port leaves counts null and the roster empty rather
 * than inventing zeros). Still deferred: tenant audits from TS.
 */
@Service
@Transactional(readOnly = true)
public class ShiftServiceImpl implements ShiftService {

    private final ShiftRepository shiftRepository;
    private final Clock clock;
    /**
     * Optional foundation hook (employees adapter). Absent in the plain
     * unit-test construction path and in any deployment without the employees
     * module — assignment then fails honestly instead of faking success.
     */
    private final ObjectProvider<EmployeeShiftAssignmentPort> shiftAssignment;
    /** Optional employees-module roster facts: roster rows + per-shift assigned counts + assignment names. */
    private com.workzenhr.platform.tenant.EmployeeRosterPort rosterPort;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRosterPort(com.workzenhr.platform.tenant.EmployeeRosterPort rosterPort) {
        this.rosterPort = rosterPort;
    }

    @Autowired
    public ShiftServiceImpl(ShiftRepository shiftRepository, Clock clock,
                            ObjectProvider<EmployeeShiftAssignmentPort> shiftAssignment) {
        this.shiftRepository = shiftRepository;
        this.clock = clock;
        this.shiftAssignment = shiftAssignment;
    }

    /** No-hook construction (direct unit-test instantiation; Spring uses the 3-arg constructor). */
    public ShiftServiceImpl(ShiftRepository shiftRepository, Clock clock) {
        this(shiftRepository, clock, null);
    }

    @Override
    public ShiftListResponse listShifts(ShiftActorContext context) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        List<Shift> shifts = shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(tenantId);
        List<com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember> members = List.of();
        // SEC-02: the roster block lists every employee (name, code, department,
        // shift). Shift definitions stay readable for ESS pickers, but the
        // roster is only disclosed to workspace-wide attendance readers/managers.
        boolean canSeeRoster = hasPermission(context, "attendance:read_all")
                || hasPermission(context, "attendance:manage_shifts");
        boolean rosterKnown = rosterPort != null && canSeeRoster;
        if (rosterPort != null && canSeeRoster) {
            try {
                List<com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember> found = rosterPort.roster(tenantId);
                members = found == null ? List.of() : found;
            } catch (RuntimeException ignored) {
                // Roster enrichment only: shifts still list without counts.
                rosterKnown = false;
            }
        }
        java.util.Map<String, String> shiftNames = new java.util.HashMap<>();
        Shift defaultShift = null;
        for (Shift shift : shifts) {
            if (shift.getId() != null) {
                shiftNames.put(shift.getId(), shift.getName());
            }
            if (Boolean.TRUE.equals(shift.getIsDefault())) {
                defaultShift = shift;
            }
        }
        java.util.Map<String, Integer> assignedCounts = new java.util.HashMap<>();
        for (com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember member : members) {
            if (member == null) {
                continue;
            }
            String targetId = member.shiftId() != null && shiftNames.containsKey(member.shiftId())
                    ? member.shiftId()
                    : (member.shiftId() == null && defaultShift != null ? defaultShift.getId() : null);
            if (targetId != null) {
                assignedCounts.merge(targetId, 1, Integer::sum);
            }
        }
        List<ShiftDTO> rows = shifts.stream()
                .map(shift -> AttendanceShiftCalculator.toShiftDTO(shift, assignedCounts.get(shift.getId())))
                .toList();
        List<RosterEmployeeDTO> rosterRows = new java.util.ArrayList<>(members.size());
        for (com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember member : members) {
            if (member == null) {
                continue;
            }
            String explicitShiftId = member.shiftId() != null && shiftNames.containsKey(member.shiftId())
                    ? member.shiftId() : null;
            rosterRows.add(new RosterEmployeeDTO(
                    member.employeeId(),
                    member.name(),
                    member.employeeCode(),
                    member.departmentName(),
                    explicitShiftId,
                    explicitShiftId == null ? null : shiftNames.get(explicitShiftId)));
        }
        return new ShiftListResponse(rows, rosterKnown
                ? new ShiftRoster(rosterRows, (long) rosterRows.size())
                : new ShiftRoster(List.of(), null));
    }

    @Override
    @Transactional
    public ShiftDTO createShift(ShiftActorContext context, ShiftCreateRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        if (Objects.equals(request.startTime(), request.endTime())) {
            throw new BusinessException("Shift end time must differ from start time.");
        }
        if (request.name() != null
                && shiftRepository.existsByTenantIdAndNameAndDeletedAtIsNull(tenantId, request.name())) {
            throw new BusinessException("A shift with this name already exists.");
        }

        AttendanceShiftCalculator.validateShiftManagementFields(
                request.coreStartTime(), request.coreEndTime(),
                request.expectedHoursMinutes(), request.halfDayThresholdMinutes());
        String autoCheckOutValue = AttendanceShiftCalculator.normalizeAutoCheckOut(
                request.autoCheckOutMode(), request.autoCheckOutValue());

        boolean isDefault = request.isDefault() != null && request.isDefault();
        if (isDefault) {
            demoteAllDefaults(tenantId);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        Shift shift = new Shift(tenantId, request.name(), request.startTime(), request.endTime());
        shift.setBreakMinutes(request.breakMinutes() != null ? request.breakMinutes() : 60);
        shift.setGraceMinutes(request.graceMinutes() != null ? request.graceMinutes() : 15);
        shift.setOvertimeAfterMinutes(
                request.overtimeAfterMinutes() != null ? request.overtimeAfterMinutes() : 45);
        shift.setIsDefault(isDefault);
        shift.setShiftType(request.shiftType() != null ? request.shiftType() : ShiftType.FIXED);
        shift.setCoreStartTime(request.coreStartTime());
        shift.setCoreEndTime(request.coreEndTime());
        shift.setAutoCheckOutMode(
                request.autoCheckOutMode() != null ? request.autoCheckOutMode() : AutoCheckOutMode.NONE);
        shift.setAutoCheckOutValue(autoCheckOutValue);
        shift.setExpectedHoursMinutes(request.expectedHoursMinutes());
        shift.setHalfDayThresholdMinutes(request.halfDayThresholdMinutes());
        shift.setWeeklyOffDays(AttendanceShiftCalculator.normalizeWeeklyOffDays(request.weeklyOffDays()));
        shift.setCreatedAt(now);
        shift.setUpdatedAt(now);
        try {
            shift = shiftRepository.save(shift);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("A shift with this name already exists.");
        }
        return AttendanceShiftCalculator.toShiftDTO(shift, null);
    }

    @Override
    @Transactional
    public ShiftDTO patchShift(ShiftActorContext context, String id, ShiftPatchRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        Shift existing = findActiveOrThrow(tenantId, id);

        String mergedStart = request.startTime() != null ? request.startTime() : existing.getStartTime();
        String mergedEnd = request.endTime() != null ? request.endTime() : existing.getEndTime();
        if (Objects.equals(mergedStart, mergedEnd)) {
            throw new BusinessException("Shift end time must differ from start time.");
        }
        if (request.name() != null
                && !request.name().equals(existing.getName())
                && shiftRepository.existsByTenantIdAndNameAndDeletedAtIsNull(tenantId, request.name())) {
            throw new BusinessException("A shift with this name already exists.");
        }

        String mergedCoreStart = request.coreStartTime() != null ? request.coreStartTime() : existing.getCoreStartTime();
        String mergedCoreEnd = request.coreEndTime() != null ? request.coreEndTime() : existing.getCoreEndTime();
        Integer mergedExpected = request.expectedHoursMinutes() != null
                ? request.expectedHoursMinutes() : existing.getExpectedHoursMinutes();
        Integer mergedHalfDay = request.halfDayThresholdMinutes() != null
                ? request.halfDayThresholdMinutes() : existing.getHalfDayThresholdMinutes();
        AttendanceShiftCalculator.validateShiftManagementFields(
                mergedCoreStart, mergedCoreEnd, mergedExpected, mergedHalfDay);
        AutoCheckOutMode mergedMode = request.autoCheckOutMode() != null
                ? request.autoCheckOutMode()
                : (existing.getAutoCheckOutMode() != null ? existing.getAutoCheckOutMode() : AutoCheckOutMode.NONE);
        String mergedValue = request.autoCheckOutValue() != null
                ? request.autoCheckOutValue() : existing.getAutoCheckOutValue();
        String normalizedValue = AttendanceShiftCalculator.normalizeAutoCheckOut(mergedMode, mergedValue);

        if (Boolean.TRUE.equals(request.isDefault())) {
            demoteAllDefaults(tenantId);
        }
        if (request.name() != null) {
            existing.setName(request.name());
        }
        if (request.startTime() != null) {
            existing.setStartTime(request.startTime());
        }
        if (request.endTime() != null) {
            existing.setEndTime(request.endTime());
        }
        if (request.breakMinutes() != null) {
            existing.setBreakMinutes(request.breakMinutes());
        }
        if (request.graceMinutes() != null) {
            existing.setGraceMinutes(request.graceMinutes());
        }
        if (request.overtimeAfterMinutes() != null) {
            existing.setOvertimeAfterMinutes(request.overtimeAfterMinutes());
        }
        if (request.isDefault() != null) {
            existing.setIsDefault(request.isDefault());
        }
        if (request.shiftType() != null) {
            existing.setShiftType(request.shiftType());
        }
        if (request.coreStartTime() != null) {
            existing.setCoreStartTime(request.coreStartTime());
        }
        if (request.coreEndTime() != null) {
            existing.setCoreEndTime(request.coreEndTime());
        }
        // Mode/value are applied as the merged, normalized pair: switching to
        // NONE/AT_SHIFT_END clears the stored value even when the patch
        // carries no value field.
        existing.setAutoCheckOutMode(mergedMode);
        existing.setAutoCheckOutValue(normalizedValue);
        if (request.expectedHoursMinutes() != null) {
            existing.setExpectedHoursMinutes(request.expectedHoursMinutes());
        }
        if (request.halfDayThresholdMinutes() != null) {
            existing.setHalfDayThresholdMinutes(request.halfDayThresholdMinutes());
        }
        if (request.weeklyOffDays() != null) {
            existing.setWeeklyOffDays(AttendanceShiftCalculator.normalizeWeeklyOffDays(request.weeklyOffDays()));
        }
        existing.setUpdatedAt(LocalDateTime.now(clock));
        try {
            existing = shiftRepository.save(existing);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("A shift with this name already exists.");
        }
        return AttendanceShiftCalculator.toShiftDTO(existing, null);
    }

    @Override
    @Transactional
    public boolean deleteShift(ShiftActorContext context, String id) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        Shift existing = findActiveOrThrow(tenantId, id);

        boolean wasDefault = Boolean.TRUE.equals(existing.getIsDefault());
        if (wasDefault && shiftRepository.countByTenantIdAndDeletedAtIsNull(tenantId) <= 1) {
            throw new BusinessException(
                    "This is the only shift and it is the default; create another shift first.");
        }

        // Soft delete clears isDefault (the single-default partial unique index
        // has no deletedAt condition); promote-on-delete in the same
        // transaction (TS firstDefaultCandidate: existing default wins,
        // otherwise the oldest remaining shift).
        existing.setDeletedAt(LocalDateTime.now(clock));
        existing.setIsDefault(Boolean.FALSE);
        shiftRepository.save(existing);

        if (wasDefault) {
            List<Shift> remaining =
                    shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId);
            String promoteId = firstDefaultCandidate(remaining);
            if (promoteId != null) {
                remaining.stream()
                        .filter(shift -> shift.getId().equals(promoteId))
                        .findFirst()
                        .ifPresent(shift -> {
                            shift.setIsDefault(Boolean.TRUE);
                            shiftRepository.save(shift);
                        });
            }
        }
        return true;
    }

    /**
     * Assigns (or, with a {@code null} {@code shiftId}, clears) an employee's
     * explicit shift. The target shift is validated here (live, same tenant);
     * the {@code Employee.shiftId} write is delegated to the employees-owned
     * {@link EmployeeShiftAssignmentPort}, which also re-checks the employee is
     * live and not exited. Without that adapter the assignment is refused
     * honestly rather than reported as done.
     */
    @Override
    @Transactional
    public ShiftAssignmentDTO assignShift(ShiftActorContext context, ShiftAssignRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        if (request.employeeId() == null || request.employeeId().isBlank()) {
            throw new BusinessException("Employee not found.");
        }
        Shift target = null;
        if (request.shiftId() != null) {
            target = findActiveOrThrow(tenantId, request.shiftId());
        }
        EmployeeShiftAssignmentPort port = shiftAssignment == null ? null : shiftAssignment.getIfAvailable();
        if (port == null) {
            throw new BusinessException("Shift assignment unavailable in this deployment.");
        }
        port.assignShift(new EmployeeShiftAssignment(tenantId, request.employeeId(), request.shiftId()));
        String employeeName = null;
        String employeeCode = null;
        if (rosterPort != null) {
            try {
                for (com.workzenhr.platform.tenant.EmployeeRosterPort.RosterMember member : rosterPort.roster(tenantId)) {
                    if (member != null && request.employeeId().equals(member.employeeId())) {
                        employeeName = member.name();
                        employeeCode = member.employeeCode();
                        break;
                    }
                }
            } catch (RuntimeException ignored) {
                // Name enrichment only.
            }
        }
        return new ShiftAssignmentDTO(
                request.employeeId(), employeeName, employeeCode,
                target == null ? null : target.getId(),
                target == null ? null : target.getName());
    }

    /** TS {@code firstDefaultCandidate}: existing default wins (null), else first (oldest) id. */
    private static String firstDefaultCandidate(List<Shift> remainingShifts) {
        boolean anyDefault = remainingShifts.stream().anyMatch(shift -> Boolean.TRUE.equals(shift.getIsDefault()));
        if (anyDefault || remainingShifts.isEmpty()) {
            return null;
        }
        return remainingShifts.get(0).getId();
    }

    private void demoteAllDefaults(String tenantId) {
        List<Shift> shifts = shiftRepository.findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(tenantId);
        for (Shift shift : shifts) {
            if (Boolean.TRUE.equals(shift.getIsDefault())) {
                shift.setIsDefault(Boolean.FALSE);
                shiftRepository.save(shift);
            }
        }
    }

    private Shift findActiveOrThrow(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Shift not found.");
        }
        return shiftRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Shift not found."));
    }

    /** Wildcard-aware permission check (OWNER sessions carry {@code "*"}). */
    private static boolean hasPermission(ShiftActorContext context, String permission) {
        List<String> permissions = context == null ? null : context.permissions();
        return permissions != null
                && (permissions.contains("*") || permissions.contains(permission));
    }
}
