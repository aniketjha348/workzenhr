package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AttendanceCorrection;
import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceCorrectionRepository;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Correction operations — port of TS {@code correction-create} /
 * {@code correction-review} / {@code correction-list} services.
 *
 * <p>Mirrored rules: create targets only the caller's OWN record
 * (tenant+employee scoped); the <em>effective</em> punch pair (requested values
 * overlaid on the record) is validated — future punches rejected, a record
 * with no effective check-in rejected, check-out must be after check-in after
 * overnight normalization, and both punches must sit in the generous
 * record-date window (date−1d … date+2d); one pending correction per record
 * (pending lookup + atomic correctionStatus claim). Review: nobody decides
 * their own correction (TS {@code isSelfReview}); already-reviewed requests
 * are rejected; approve re-validates the effective pair and recomputes
 * status/late/worked/overtime from the shift via {@code attendanceFromShift}
 * before applying both writes atomically; reject changes only the correction
 * and record correctionStatus.
 *
 * <p>DTO {@code employeeName} is enriched through the optional
 * {@code EmployeeProfilePort} (batched; null when the port is absent or the
 * employee is unknown — never fabricated). Still deferred: notifications to
 * approvers, the TS payroll-period lock on approve (payroll module owns
 * payroll runs) and the employees-owned assigned shift in resolution (tenant
 * default → static fallback, as in {@link AttendanceShiftCalculator}).
 * Correction punch times are wall-clock {@link LocalDateTime} values; "now"
 * for future-punch checks uses the injected Clock zone.
 */
@Service
@Transactional(readOnly = true)
public class AttendanceCorrectionServiceImpl implements AttendanceCorrectionService {

    private static final String READ_ALL_LIST_PERMISSION = "attendance:read_all";
    private static final String ENTITY_TYPE = "ATTENDANCE_CORRECTION";

    private final AttendanceCorrectionRepository correctionRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final ShiftRepository shiftRepository;
    private final Clock clock;
    /** Workflow producer (Wave T4); null provider (legacy 4-arg ctor) = no fire. */
    private final ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider;
    /** Approval chain (ATTENDANCE_CORRECTION); null/empty = pre-engine behaviour. */
    private final ObjectProvider<ApprovalChainPort> approvalChainPortProvider;
    /** Employee directory for department-scoped approval criteria; null = no criteria context. */
    private final ObjectProvider<EmployeeDirectoryPort> employeeDirectory;
    /** Optional employees-module profile facts: enriches employeeName on rows. */
    private com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort;
    /** ATTEND-01: payroll period lock (APPROVED/PAID/LOCKED run blocks corrections). */
    private com.workzenhr.platform.tenant.PayrollPeriodLockPort payrollPeriodLockPort;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPayrollPeriodLockPort(com.workzenhr.platform.tenant.PayrollPeriodLockPort payrollPeriodLockPort) {
        this.payrollPeriodLockPort = payrollPeriodLockPort;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeProfilePort(com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    private com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile(String tenantId, String employeeId) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeId == null || employeeId.isBlank()) {
            return null;
        }
        try {
            return employeeProfilePort.profileById(tenantId, employeeId).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profilesById(
            String tenantId, java.util.List<String> employeeIds) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeIds == null || employeeIds.isEmpty()) {
            return java.util.Map.of();
        }
        try {
            java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> found =
                    employeeProfilePort.profilesById(tenantId, employeeIds);
            return found == null ? java.util.Map.of() : found;
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    private static String profileName(com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile) {
        return profile == null || profile.displayName() == null || profile.displayName().isBlank()
                ? null : profile.displayName();
    }

    @Autowired
    public AttendanceCorrectionServiceImpl(
            AttendanceCorrectionRepository correctionRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            ShiftRepository shiftRepository,
            Clock clock,
            ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider,
            ObjectProvider<ApprovalChainPort> approvalChainPortProvider,
            ObjectProvider<EmployeeDirectoryPort> employeeDirectory) {
        this.correctionRepository = correctionRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.shiftRepository = shiftRepository;
        this.clock = clock;
        this.workflowTriggerPortProvider = workflowTriggerPortProvider;
        this.approvalChainPortProvider = approvalChainPortProvider;
        this.employeeDirectory = employeeDirectory;
    }

    /** Legacy construction (existing tests): no workflow producer or chain engine wired. */
    public AttendanceCorrectionServiceImpl(
            AttendanceCorrectionRepository correctionRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            ShiftRepository shiftRepository,
            Clock clock) {
        this(correctionRepository, attendanceRecordRepository, shiftRepository, clock, null, null, null);
    }

    /** Workflow-producer construction without the approvals engine (existing callers). */
    public AttendanceCorrectionServiceImpl(
            AttendanceCorrectionRepository correctionRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            ShiftRepository shiftRepository,
            Clock clock,
            ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider) {
        this(correctionRepository, attendanceRecordRepository, shiftRepository, clock,
                workflowTriggerPortProvider, null, null);
    }

    @Override
    public CorrectionListResponse listCorrections(CorrectionActorContext context, CorrectionListQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        int page = query.page() != null ? query.page() : 1;
        int pageSize = query.pageSize() != null ? query.pageSize() : 15;
        if (page < 1) {
            throw new BusinessException("page must be at least 1.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new BusinessException("pageSize must be between 1 and 100.");
        }

        boolean readAll =
                context.permissions() != null && context.permissions().contains(READ_ALL_LIST_PERMISSION);
        // Self-scope without read_all (TS sentinel "none" when no employee profile).
        String employeeFilter = readAll ? null : (context.employeeId() != null ? context.employeeId() : "none");

        Specification<AttendanceCorrection> specification = (root, criteriaQuery, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(criteriaBuilder.equal(root.get("tenantId"), tenantId));
            if (employeeFilter != null) {
                predicates.add(criteriaBuilder.equal(root.get("employeeId"), employeeFilter));
            }
            if (query.status() != null) {
                predicates.add(criteriaBuilder.equal(root.get("status"), query.status()));
            }
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };

        Page<AttendanceCorrection> result = correctionRepository.findAll(
                specification,
                PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt")));

        Map<String, LocalDate> dateByAttendanceId = attendanceDateById(
                tenantId,
                result.getContent().stream().map(AttendanceCorrection::getAttendanceId).distinct().toList());
        java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profiles =
                profilesById(tenantId, result.getContent().stream()
                        .map(AttendanceCorrection::getEmployeeId)
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .toList());
        List<AttendanceCorrectionDTO> rows = result.getContent().stream()
                .map(correction -> {
                    com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile =
                            correction.getEmployeeId() == null ? null : profiles.get(correction.getEmployeeId());
                    return AttendanceShiftCalculator.toCorrectionDTO(
                            correction, dateByAttendanceId.get(correction.getAttendanceId()), null, null,
                            profileName(profile));
                })
                .toList();
        return new CorrectionListResponse(rows, result.getTotalElements(), page, pageSize);
    }

    @Override
    @Transactional
    public AttendanceCorrectionDTO createCorrection(CorrectionActorContext context, CorrectionCreateRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        String employeeId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());

        if (request.requestedCheckIn() == null && request.requestedCheckOut() == null) {
            throw new BusinessException("At least one of requestedCheckIn or requestedCheckOut is required.");
        }
        // Pure request validation first: an invalid evidence link never reaches the DB.
        String evidenceUrl = normalizeEvidenceUrl(request.evidenceUrl());

        // Only the caller's OWN record — tenant- and employee-scoped.
        AttendanceRecord record = attendanceRecordRepository
                .findByIdAndTenantIdAndEmployeeId(request.attendanceId(), tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Attendance record not found."));

        Shift shift = AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);
        LocalDateTime now = LocalDateTime.now(clock);
        EffectivePair pair = validateEffectivePair(record, request.requestedCheckIn(), request.requestedCheckOut(), shift, now);
        LocalDateTime requestedIn = request.requestedCheckIn();
        LocalDateTime requestedOutRaw = request.requestedCheckOut();
        LocalDateTime effectiveOut = pair.checkOut();

        boolean pendingExists = correctionRepository
                .findFirstByTenantIdAndAttendanceIdAndStatus(tenantId, record.getId(), CorrectionStatus.PENDING)
                .isPresent();
        if (pendingExists) {
            throw new BusinessException("A correction request for this record is already awaiting review.");
        }

        int claimed = attendanceRecordRepository.claimCorrectionPending(
                record.getId(), tenantId, CorrectionStatus.PENDING, CorrectionStatus.PENDING, now);
        if (claimed != 1) {
            throw new BusinessException("A correction request for this record is already awaiting review.");
        }

        AttendanceCorrection correction = new AttendanceCorrection(tenantId, record.getId(), employeeId, request.reason());
        correction.setRequestedCheckIn(requestedIn);
        // Store the overnight-normalized check-out (next day for night shifts), as in TS.
        correction.setRequestedCheckOut(requestedOutRaw != null ? effectiveOut : null);
        correction.setEvidenceUrl(evidenceUrl);
        correction.setStatus(CorrectionStatus.PENDING);
        correction.setCreatedAt(now);
        correction = correctionRepository.save(correction);
        // Workflow producer (Wave U4): clean single hook — the correction
        // row is persisted above, still inside this transaction, so the
        // durable queue row commits/rolls back with the create.
        fireCorrectionRequested(tenantId, correction, record.getDate());
        // Approval chain (only when the tenant configured one for
        // ATTENDANCE_CORRECTION): the request is PENDING and the inbox owes a
        // decision. No workflow = no rows and unchanged behaviour.
        startApprovalChainIfConfigured(tenantId, correction);
        AttendanceCorrectionDTO created = AttendanceShiftCalculator.toCorrectionDTO(correction, record.getDate(),
                null, null, profileName(profile(tenantId, correction.getEmployeeId())));
        return created;
    }

    @Override
    public CorrectionPreviewResponse previewCorrection(
            CorrectionActorContext context, CorrectionPreviewRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        String employeeId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());
        AttendanceRecord record = attendanceRecordRepository
                .findByIdAndTenantIdAndEmployeeId(request.attendanceId(), tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Attendance record not found."));

        Shift shift = AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);
        EffectivePair pair = validateEffectivePair(
                record, request.requestedCheckIn(), request.requestedCheckOut(),
                shift, LocalDateTime.now(clock));
        AttendanceShiftCalculator.Facts facts =
                AttendanceShiftCalculator.attendanceFromShift(shift, pair.checkIn(), pair.checkOut());
        int expectedMinutes = expectedMinutes(shift);
        java.math.BigDecimal currentLop = lopDays(record.getStatus());
        java.math.BigDecimal newLop = lopDays(facts.status());
        int shortfall = facts.workedMinutes() == null
                ? 0 : Math.max(0, expectedMinutes - facts.workedMinutes());
        return new CorrectionPreviewResponse(
                record.getId(),
                record.getDate(),
                record.getStatus() == null ? null : record.getStatus().name(),
                record.getWorkedMinutes(),
                facts.status().name(),
                facts.workedMinutes(),
                facts.lateMinutes(),
                facts.overtimeMinutes(),
                expectedMinutes,
                currentLop,
                newLop,
                newLop.subtract(currentLop),
                shortfall);
    }

    /** Effective punch pair after overnight normalization, shared by create and preview. */
    private record EffectivePair(LocalDateTime checkIn, LocalDateTime checkOut) {
    }

    /**
     * Validates the punch pair the correction would leave on the record
     * (requested values overlaid on the record): no future punches, a
     * check-in must exist, check-out strictly after check-in after overnight
     * normalization, and both punches inside date−1d .. date+2d.
     */
    private EffectivePair validateEffectivePair(
            AttendanceRecord record,
            LocalDateTime requestedIn,
            LocalDateTime requestedOutRaw,
            Shift shift,
            LocalDateTime now) {
        if ((requestedIn != null && requestedIn.isAfter(now))
                || (requestedOutRaw != null && requestedOutRaw.isAfter(now))) {
            throw new BusinessException("Requested punch times cannot be in the future.");
        }
        LocalDateTime effectiveIn = requestedIn != null ? requestedIn : record.getCheckIn();
        if (effectiveIn == null) {
            throw new BusinessException(
                    "This record has no check-in. Request a corrected check-in "
                            + "(with a check-out if you were present) instead.");
        }
        LocalDateTime effectiveOut;
        if (requestedOutRaw != null) {
            effectiveOut =
                    AttendanceShiftCalculator.normalizeOvernightCheckOut(effectiveIn, requestedOutRaw, shift);
        } else if (record.getCheckOut() != null) {
            effectiveOut =
                    AttendanceShiftCalculator.normalizeOvernightCheckOut(effectiveIn, record.getCheckOut(), shift);
        } else {
            effectiveOut = null;
        }
        if (effectiveOut != null && !effectiveOut.isAfter(effectiveIn)) {
            throw new BusinessException("The corrected check-out must be after the check-in.");
        }
        // Generous window around the record date (date−1d .. date+2d).
        LocalDateTime windowStart = record.getDate().atStartOfDay().minusDays(1);
        LocalDateTime windowEnd = record.getDate().atStartOfDay().plusDays(2);
        if (effectiveIn.isBefore(windowStart)
                || effectiveIn.isAfter(windowEnd)
                || (effectiveOut != null
                        && (effectiveOut.isBefore(windowStart) || effectiveOut.isAfter(windowEnd)))) {
            throw new BusinessException("The corrected punch times do not belong to this attendance date.");
        }
        return new EffectivePair(effectiveIn, effectiveOut);
    }

    /** HTTP(S)-only evidence link; binary upload is deferred (see docs/modules/attendance.md). */
    private static String normalizeEvidenceUrl(String evidenceUrl) {
        if (evidenceUrl == null || evidenceUrl.isBlank()) {
            return null;
        }
        String trimmed = evidenceUrl.trim();
        if (trimmed.length() > 500 || !trimmed.matches("^https?://\\S+$")) {
            throw new BusinessException("Evidence must be an http(s) link of at most 500 characters.");
        }
        return trimmed;
    }

    /** Expected shift minutes: explicit management value, else scheduled length minus break. */
    private static int expectedMinutes(Shift shift) {
        if (shift.getExpectedHoursMinutes() != null) {
            return shift.getExpectedHoursMinutes();
        }
        int breakMinutes = shift.getBreakMinutes() != null ? shift.getBreakMinutes() : 60;
        return Math.max(0, AttendanceShiftCalculator.shiftDurationMinutes(shift) - breakMinutes);
    }

    /** Same LOP mapping as the payroll LOP port: ABSENT 1.0, HALF_DAY 0.5, else 0. */
    private static java.math.BigDecimal lopDays(com.workzenhr.modules.attendance.domain.AttendanceStatus status) {
        if (status == null) {
            return java.math.BigDecimal.ZERO;
        }
        return switch (status) {
            case ABSENT -> java.math.BigDecimal.ONE;
            case HALF_DAY -> new java.math.BigDecimal("0.5");
            default -> java.math.BigDecimal.ZERO;
        };
    }

    @Override
    @Transactional
    public AttendanceCorrectionDTO reviewCorrection(
            CorrectionActorContext context, String id, CorrectionReviewRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());

        AttendanceCorrection correction = correctionRepository
                .findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("Correction request not found."));
        if (correction.getStatus() != CorrectionStatus.PENDING) {
            throw new BusinessException("This correction request has already been reviewed.");
        }
        // Separation of duties (TS isSelfReview): nobody decides their own correction.
        if (context.employeeId() != null && context.employeeId().equals(correction.getEmployeeId())) {
            throw new BusinessException("You cannot approve or reject your own attendance correction.");
        }

        AttendanceRecord record = attendanceRecordRepository
                .findByIdAndTenantId(correction.getAttendanceId(), tenantId)
                .orElseThrow(() -> new BusinessException("Attendance record not found."));

        boolean approve;
        if ("approve".equals(request.action())) {
            approve = true;
        } else if ("reject".equals(request.action())) {
            approve = false;
        } else {
            throw new BusinessException("action must be approve or reject.");
        }

        // Approval chain: record the decision on the current step first. A
        // non-final approval leaves the request PENDING (and the record's
        // correctionStatus untouched) until the chain finishes.
        ApprovalChainPort chainPort = approvalChainPort();
        if (chainPort != null && chainPort.hasChain(tenantId, ENTITY_TYPE, correction.getId())) {
            ApprovalChainPort.DecisionResult chain = chainPort.decide(
                    new ApprovalChainPort.DecisionRequest(tenantId, ENTITY_TYPE, correction.getId(),
                            context.actorUserId(), context.actorEmail(), context.actorRole(),
                            approve ? "approve" : "reject", request.note()));
            if (chain.outcome() == ApprovalChainPort.Outcome.CONTINUE) {
                return AttendanceShiftCalculator.toCorrectionDTO(
                        correction, record.getDate(), true, chain.nextLevel());
            }
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (approve) {
            approveCorrection(context, tenantId, correction, record, request, now);
        } else {
            rejectCorrection(context, tenantId, correction, record, request, now);
        }

        AttendanceCorrection updated = correctionRepository
                .findByIdAndTenantId(correction.getId(), tenantId)
                .orElseThrow(() -> new BusinessException("Correction request not found."));
        // Status is persisted (claimReview won) and still inside this
        // transaction: fire the workflow event next to the write so the
        // durable queue row commits/rolls back with the decision.
        fireCorrectionDecided(tenantId, updated, record.getDate());
        return AttendanceShiftCalculator.toCorrectionDTO(updated, record.getDate());
    }

    private void approveCorrection(
            CorrectionActorContext context,
            String tenantId,
            AttendanceCorrection correction,
            AttendanceRecord record,
            CorrectionReviewRequest request,
            LocalDateTime now) {
        Shift shift = AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);

        LocalDateTime newCheckIn =
                correction.getRequestedCheckIn() != null ? correction.getRequestedCheckIn() : record.getCheckIn();
        LocalDateTime newCheckOutRaw =
                correction.getRequestedCheckOut() != null ? correction.getRequestedCheckOut() : record.getCheckOut();
        // Re-validate the effective pair at approval time (record may have changed).
        if (newCheckIn == null) {
            throw new BusinessException(
                    "This record has no check-in to correct against. Reject the request and ask the "
                            + "employee to request a corrected check-in.");
        }
        LocalDateTime newCheckOut = newCheckOutRaw != null
                ? AttendanceShiftCalculator.normalizeOvernightCheckOut(newCheckIn, newCheckOutRaw, shift)
                : null;
        if (newCheckOut != null && !newCheckOut.isAfter(newCheckIn)) {
            throw new BusinessException("The corrected check-out must be after the check-in.");
        }
        if (newCheckIn.isAfter(now) || (newCheckOut != null && newCheckOut.isAfter(now))) {
            throw new BusinessException("The corrected punch times cannot be in the future.");
        }
        // ATTEND-01: refuse approval when the record's month has an APPROVED,
        // PAID or LOCKED payroll run (read through the foundation port).
        if (payrollPeriodLockPort != null && payrollPeriodLockPort.isLocked(tenantId, record.getDate())) {
            throw new BusinessException("PAYROLL_LOCKED", 409,
                    "This attendance date belongs to a payroll period that is already approved, paid or locked.");
        }

        AttendanceShiftCalculator.Facts facts =
                AttendanceShiftCalculator.attendanceFromShift(shift, newCheckIn, newCheckOut);

        int claimed = correctionRepository.claimReview(
                correction.getId(),
                tenantId,
                CorrectionStatus.PENDING,
                CorrectionStatus.APPROVED,
                context.actorEmail(),
                request.note(),
                now);
        if (claimed != 1) {
            throw new BusinessException("This correction request has already been reviewed.");
        }
        int applied = attendanceRecordRepository.applyApprovedCorrection(
                record.getId(),
                tenantId,
                newCheckIn,
                newCheckOut,
                facts.status(),
                facts.lateMinutes(),
                facts.workedMinutes(),
                facts.overtimeMinutes(),
                CorrectionStatus.APPROVED,
                now);
        if (applied != 1) {
            throw new BusinessException("Attendance record not found.");
        }
    }

    private void rejectCorrection(
            CorrectionActorContext context,
            String tenantId,
            AttendanceCorrection correction,
            AttendanceRecord record,
            CorrectionReviewRequest request,
            LocalDateTime now) {
        int claimed = correctionRepository.claimReview(
                correction.getId(),
                tenantId,
                CorrectionStatus.PENDING,
                CorrectionStatus.REJECTED,
                context.actorEmail(),
                request.note(),
                now);
        if (claimed != 1) {
            throw new BusinessException("This correction request has already been reviewed.");
        }
        // Reject changes only the statuses — punch times on the record stay as they were.
        attendanceRecordRepository.updateCorrectionStatus(
                record.getId(), tenantId, CorrectionStatus.REJECTED, now);
    }

    /**
     * Workflow producer (Wave U4): {@code attendance.correction.requested}
     * after the PENDING correction row is persisted at create. Absent
     * provider/port = no-op (legacy constructions); the port itself never
     * throws for rule problems. Payload carries ids/date/status only,
     * mirroring {@link #fireCorrectionDecided}.
     */
    private ApprovalChainPort approvalChainPort() {
        return approvalChainPortProvider == null ? null : approvalChainPortProvider.getIfAvailable();
    }

    /** Starts the configured ATTENDANCE_CORRECTION chain for a new request (no workflow = no-op). */
    private void startApprovalChainIfConfigured(String tenantId, AttendanceCorrection correction) {
        ApprovalChainPort port = approvalChainPort();
        if (port == null || correction.getId() == null) {
            return;
        }
        EmployeeDirectoryPort directory = employeeDirectory == null ? null : employeeDirectory.getIfAvailable();
        String departmentId = directory == null || correction.getEmployeeId() == null
                ? null
                : directory.departmentIdOf(tenantId, correction.getEmployeeId()).orElse(null);
        port.start(new ApprovalChainPort.StartRequest(tenantId, "ATTENDANCE_CORRECTION", ENTITY_TYPE,
                correction.getId(), correction.getEmployeeId(), null, null, departmentId));
    }

    private void fireCorrectionRequested(String tenantId, AttendanceCorrection correction, LocalDate date) {
        if (workflowTriggerPortProvider == null || correction == null) {
            return;
        }
        WorkflowTriggerPort port = workflowTriggerPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        String status = correction.getStatus() == null ? null : correction.getStatus().name();
        String payload = "{\"correctionId\":" + jsonString(correction.getId())
                + ",\"employeeId\":" + jsonString(correction.getEmployeeId())
                + ",\"date\":" + jsonString(date == null ? null : date.toString())
                + ",\"status\":" + jsonString(status) + "}";
        port.fire(tenantId, "attendance.correction.requested", payload);
    }

    /**
     * Workflow producer (Wave T4): {@code attendance.correction.decided}
     * after the decided status is persisted. Absent provider/port = no-op
     * (legacy constructions); the port itself never throws for rule
     * problems. Payload carries ids/status/date only. {@code requestedBy}
     * is the correction's employeeId — create is self-scoped, so the
     * requester IS the employee the correction belongs to (the entity has
     * no separate requested-by field). {@code reviewerEmail} is the
     * reviewer stamped by the claim.
     */
    private void fireCorrectionDecided(String tenantId, AttendanceCorrection correction, LocalDate date) {
        if (workflowTriggerPortProvider == null || correction == null) {
            return;
        }
        WorkflowTriggerPort port = workflowTriggerPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        String status = correction.getStatus() == null ? null : correction.getStatus().name();
        String payload = "{\"correctionId\":" + jsonString(correction.getId())
                + ",\"employeeId\":" + jsonString(correction.getEmployeeId())
                + ",\"date\":" + jsonString(date == null ? null : date.toString())
                + ",\"status\":" + jsonString(status)
                + ",\"requestedBy\":" + jsonString(correction.getEmployeeId())
                + ",\"reviewerEmail\":" + jsonString(correction.getReviewerEmail()) + "}";
        port.fire(tenantId, "attendance.correction.decided", payload);
    }

    /** Minimal JSON string literal (null → {@code null}), escaping quotes/backslashes/controls. */
    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
        return out.toString();
    }

    private Map<String, LocalDate> attendanceDateById(String tenantId, List<String> attendanceIds) {
        if (attendanceIds == null || attendanceIds.isEmpty()) {
            return Map.of();
        }
        return attendanceRecordRepository.findByTenantIdAndIdIn(tenantId, attendanceIds).stream()
                .collect(Collectors.toMap(
                        AttendanceRecord::getId,
                        AttendanceRecord::getDate,
                        (first, ignored) -> first,
                        LinkedHashMap::new));
    }
}
