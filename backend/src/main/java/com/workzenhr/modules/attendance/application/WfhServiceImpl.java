package com.workzenhr.modules.attendance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.WfhPolicy;
import com.workzenhr.modules.attendance.domain.WfhRequest;
import com.workzenhr.modules.attendance.domain.WfhStatus;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.modules.attendance.infrastructure.WfhPolicyRepository;
import com.workzenhr.modules.attendance.infrastructure.WfhRequestRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeeLeaveOverlapPort;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.EmployeeWfhRequestLockPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import com.workzenhr.platform.tenant.WfhAttendanceMarkingPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Work From Home lifecycle (V52, issue #64).
 *
 * <p>Create: session employee only; dates must not be in the past and must
 * respect the tenant policy (disabled flag, per-request cap, per-calendar-month
 * cap, minimum notice, half-day single-date rule, optional reason). Working
 * days exclude the tenant's weekly off days and holidays; a range with no
 * working days is refused. Date conflicts are validated server-side against
 * the employee's own PENDING/APPROVED WFH requests and, through
 * {@link EmployeeLeaveOverlapPort}, overlapping leave. An ACTIVE
 * {@code WFH} approval workflow materialises steps in the approvals engine
 * ({@code entity_type = "WFH_REQUEST"}); without a configured workflow a direct
 * decision is allowed only for holders of {@code attendance:approve_wfh}.
 * Nobody approves or rejects their own request; the requester may cancel a
 * PENDING request. Every mutation writes a tenant audit row and best-effort
 * employee notifications use the existing notification port.
 */
@Service
@Transactional(readOnly = true)
public class WfhServiceImpl implements WfhService {

    private static final String ENTITY_TYPE = "WFH_REQUEST";
    private static final String MODULE = "WFH";
    private static final String APPROVE_PERMISSION = "attendance:approve_wfh";
    private static final String READ_ALL_PERMISSION = "attendance:read_all";
    private static final String LINK = "/app/attendance?tab=wfh";

    private final WfhRequestRepository requestRepository;
    private final WfhPolicyRepository policyRepository;
    private final HolidayRepository holidayRepository;
    private final Clock clock;
    private final ObjectProvider<EmployeeWfhRequestLockPort> employeeWfhLockProvider;
    private final ObjectProvider<ApprovalChainPort> chainProvider;
    private final ObjectProvider<EmployeeDirectoryPort> directoryProvider;
    private final ObjectProvider<EmployeeLeaveOverlapPort> leaveOverlapProvider;
    private final ObjectProvider<TenantAuditPort> auditProvider;
    private final ObjectProvider<EmployeeNotificationPort> notificationProvider;
    private final ObjectProvider<TenantProfilePort> tenantProfileProvider;
    /** Optional attendance marker for approved WFH days (setter-injected). */
    private WfhAttendanceMarkingPort wfhAttendanceMarkingPort;

    @Autowired
    public WfhServiceImpl(WfhRequestRepository requestRepository,
                          WfhPolicyRepository policyRepository,
                          HolidayRepository holidayRepository,
                          Clock clock,
                          ObjectProvider<EmployeeWfhRequestLockPort> employeeWfhLockProvider,
                          ObjectProvider<ApprovalChainPort> chainProvider,
                          ObjectProvider<EmployeeDirectoryPort> directoryProvider,
                          ObjectProvider<EmployeeLeaveOverlapPort> leaveOverlapProvider,
                          ObjectProvider<TenantAuditPort> auditProvider,
                          ObjectProvider<EmployeeNotificationPort> notificationProvider,
                          ObjectProvider<TenantProfilePort> tenantProfileProvider) {
        this.requestRepository = requestRepository;
        this.policyRepository = policyRepository;
        this.holidayRepository = holidayRepository;
        this.clock = clock;
        this.employeeWfhLockProvider = employeeWfhLockProvider;
        this.chainProvider = chainProvider;
        this.directoryProvider = directoryProvider;
        this.leaveOverlapProvider = leaveOverlapProvider;
        this.auditProvider = auditProvider;
        this.notificationProvider = notificationProvider;
        this.tenantProfileProvider = tenantProfileProvider;
    }

    /** Direct-dependency construction for unit tests (no Spring providers). */
    public WfhServiceImpl(WfhRequestRepository requestRepository,
                          WfhPolicyRepository policyRepository,
                          HolidayRepository holidayRepository,
                          Clock clock,
                          EmployeeWfhRequestLockPort employeeWfhLockPort,
                          ApprovalChainPort chainPort,
                          EmployeeDirectoryPort directory,
                          EmployeeLeaveOverlapPort leaveOverlap,
                          TenantAuditPort auditPort,
                          EmployeeNotificationPort notificationPort,
                          TenantProfilePort tenantProfilePort) {
        this(requestRepository, policyRepository, holidayRepository, clock,
                provider(employeeWfhLockPort), provider(chainPort), provider(directory), provider(leaveOverlap),
                provider(auditPort), provider(notificationPort), provider(tenantProfilePort));
    }

    private static <T> ObjectProvider<T> provider(T value) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(Object... args) {
                return value;
            }

            @Override
            public T getIfAvailable() {
                return value;
            }

            @Override
            public T getIfUnique() {
                return value;
            }
        };
    }

    /** Optional WFH attendance marker; absent keeps the workflow unchanged. */
    @Autowired(required = false)
    public void setWfhAttendanceMarkingPort(WfhAttendanceMarkingPort wfhAttendanceMarkingPort) {
        this.wfhAttendanceMarkingPort = wfhAttendanceMarkingPort;
    }

    private <T> T port(ObjectProvider<T> provider) {
        return provider == null ? null : provider.getIfAvailable();
    }

    // ------------------------------------------------------------------ policy

    @Override
    public WfhPolicyResponse getPolicy(WfhActorContext context) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        return new WfhPolicyResponse(toPolicyDTO(loadPolicy(tenantId)));
    }

    @Override
    @Transactional
    public WfhPolicyResponse updatePolicy(WfhActorContext context, WfhPolicyUpdateRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        WfhPolicy policy = policyRepository.findByTenantId(tenantId).orElseGet(() -> new WfhPolicy(tenantId));
        LocalDateTime now = LocalDateTime.now(clock);
        if (request != null) {
            if (request.enabled() != null) {
                policy.setEnabled(request.enabled());
            }
            if (request.maxDaysPerRequest() != null) {
                policy.setMaxDaysPerRequest(request.maxDaysPerRequest());
            }
            if (request.maxDaysPerMonth() != null) {
                policy.setMaxDaysPerMonth(request.maxDaysPerMonth());
            }
            if (request.minNoticeDays() != null) {
                policy.setMinNoticeDays(request.minNoticeDays());
            }
            if (request.allowHalfDay() != null) {
                policy.setAllowHalfDay(request.allowHalfDay());
            }
            if (request.requireReason() != null) {
                policy.setRequireReason(request.requireReason());
            }
        }
        if (policy.getMaxDaysPerMonth() < 1) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "maxDaysPerMonth must be at least 1.");
        }
        if (policy.getMaxDaysPerRequest() < 1) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "maxDaysPerRequest must be at least 1.");
        }
        if (policy.getMinNoticeDays() < 0) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "minNoticeDays cannot be negative.");
        }
        if (policy.getId() == null) {
            policy.setCreatedAt(now);
        }
        policy.setUpdatedAt(now);
        WfhPolicy saved = policyRepository.save(policy);
        audit(context, "wfh.policy.updated", saved.getId(),
                "Work from home policy updated (enabled=" + saved.isEnabled()
                        + ", max/request=" + saved.getMaxDaysPerRequest()
                        + ", max/month=" + saved.getMaxDaysPerMonth() + ")");
        return new WfhPolicyResponse(toPolicyDTO(saved));
    }

    private WfhPolicy loadPolicy(String tenantId) {
        return policyRepository.findByTenantId(tenantId).orElseGet(() -> new WfhPolicy(tenantId));
    }

    // ------------------------------------------------------------------ create

    @Override
    @Transactional
    public WfhRequestResponse createRequest(WfhActorContext context, WfhCreateRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        String employeeId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());
        WfhPolicy policy = loadPolicy(tenantId);
        if (!policy.isEnabled()) {
            throw new BusinessException("Work from home requests are disabled for this workspace.");
        }
        if (request == null || request.startDate() == null || request.endDate() == null) {
            throw new BusinessException("startDate and endDate are required.");
        }
        LocalDate start = request.startDate();
        LocalDate end = request.endDate();
        if (end.isBefore(start)) {
            throw new BusinessException("End date cannot be before start date.");
        }
        LocalDate today = AttendanceShiftCalculator.businessToday(tenantId, clock);
        if (start.isBefore(today)) {
            throw new BusinessException("Work from home dates cannot be in the past.");
        }
        LocalDate earliest = today.plusDays(policy.getMinNoticeDays());
        if (start.isBefore(earliest)) {
            throw new BusinessException("Work from home requests need at least "
                    + policy.getMinNoticeDays() + " day(s) notice.");
        }
        boolean halfDay = Boolean.TRUE.equals(request.halfDay());
        if (halfDay) {
            if (!policy.isAllowHalfDay()) {
                throw new BusinessException("Half-day work from home is not allowed by your workspace policy.");
            }
            if (!start.equals(end)) {
                throw new BusinessException("Half-day work from home must be a single date.");
            }
        }
        Set<LocalDate> holidays = holidaysInRange(tenantId, start, end);
        Set<Integer> weeklyOff = weeklyOffDays(tenantId);
        BigDecimal days = halfDay
                ? new BigDecimal("0.50")
                : BigDecimal.valueOf(countWorkingDays(start, end, holidays, weeklyOff));
        if (days.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("The selected range has no working days.");
        }
        if (days.compareTo(BigDecimal.valueOf(policy.getMaxDaysPerRequest())) > 0) {
            throw new BusinessException("Work from home cannot exceed "
                    + policy.getMaxDaysPerRequest() + " day(s) per request.");
        }
        // Serialize all WFH reservations for this employee while calculating
        // monthly usage and saving the new request. The lock is tenant-scoped
        // and held until this @Transactional method commits or rolls back.
        EmployeeWfhRequestLockPort lockPort = port(employeeWfhLockProvider);
        if (lockPort == null || !lockPort.lockEmployeeForWfhRequest(tenantId, employeeId)) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404,
                    "Your employee profile could not be found.");
        }

        List<WfhRequest> overlapping = requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        tenantId, employeeId, List.of(WfhStatus.PENDING, WfhStatus.APPROVED), end, start);
        if (!overlapping.isEmpty()) {
            throw new BusinessException("You already have a work from home request for these dates.");
        }
        enforceMonthlyCap(tenantId, employeeId, start, end, halfDay, days,
                policy.getMaxDaysPerMonth(), holidays, weeklyOff);
        EmployeeLeaveOverlapPort leaveOverlap = port(leaveOverlapProvider);
        if (leaveOverlap != null && leaveOverlap.hasActiveLeave(tenantId, employeeId, start, end)) {
            throw new BusinessException("You already have leave that overlaps these dates.");
        }
        String reason = trimToNull(request.reason());
        if (policy.isRequireReason() && reason == null) {
            throw new BusinessException("A reason is required for work from home requests.");
        }
        if (reason != null && reason.length() > 500) {
            throw new BusinessException("Reason cannot exceed 500 characters.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        WfhRequest entity = new WfhRequest(tenantId, employeeId, start, end);
        entity.setDays(days);
        entity.setHalfDay(halfDay);
        entity.setReason(reason);
        entity.setStatus(WfhStatus.PENDING);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            entity = requestRepository.save(entity);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("Your employee profile could not be found.");
        }
        startApprovalChainIfConfigured(tenantId, entity);
        audit(context, "wfh.request.created", entity.getId(),
                "Work from home requested " + start + " to " + end + " (" + formatDays(days) + ")");
        notifyEmployee(tenantId, employeeId, "Work from home request submitted",
                "Your work from home request for " + rangeLabel(entity) + " is pending approval.");
        return new WfhRequestResponse(toDTO(entity, displayName(tenantId, employeeId)));
    }

    // ------------------------------------------------------------------ decide

    @Override
    @Transactional
    public WfhDecisionResponse decideRequest(WfhActorContext context, String id, WfhActionRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        WfhRequest entity = requestRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Work from home request not found."));
        String action = request == null || request.action() == null
                ? "" : request.action().trim().toLowerCase(java.util.Locale.ROOT);
        if ("cancel".equals(action)) {
            return cancel(context, tenantId, entity);
        }
        if (!"approve".equals(action) && !"reject".equals(action)) {
            throw new BusinessException("action must be approve, reject or cancel.");
        }
        if (entity.getStatus() != WfhStatus.PENDING) {
            throw new BusinessException("This work from home request has already been decided.");
        }
        if (context.employeeId() != null && context.employeeId().equals(entity.getEmployeeId())) {
            throw new BusinessException("You cannot approve or reject your own work from home request.");
        }
        boolean approve = "approve".equals(action);
        String note = trimToNull(request.note());
        if (!approve && note == null) {
            throw new BusinessException("A rejection reason is required.");
        }
        if (note != null && note.length() > 512) {
            throw new BusinessException("Note cannot exceed 512 characters.");
        }

        ApprovalChainPort chainPort = port(chainProvider);
        if (chainPort != null && chainPort.hasChain(tenantId, ENTITY_TYPE, entity.getId())) {
            ApprovalChainPort.DecisionResult chain = chainPort.decide(new ApprovalChainPort.DecisionRequest(
                    tenantId, ENTITY_TYPE, entity.getId(), context.actorUserId(),
                    context.actorEmail(), context.actorRole(), action, note));
            if (chain.outcome() == ApprovalChainPort.Outcome.CONTINUE) {
                WfhRequest latest = requestRepository.findByIdAndTenantId(entity.getId(), tenantId)
                        .orElse(entity);
                return new WfhDecisionResponse(
                        toDTO(latest, displayName(tenantId, latest.getEmployeeId())),
                        true, chain.nextLevel());
            }
            if (chain.outcome() == ApprovalChainPort.Outcome.APPROVED) {
                approve = true;
            } else if (chain.outcome() == ApprovalChainPort.Outcome.REJECTED) {
                approve = false;
            }
        } else if (!canApproveDirectly(context)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You do not have permission to review work from home requests.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        int claimed = requestRepository.claimDecide(
                entity.getId(), tenantId, WfhStatus.PENDING,
                approve ? WfhStatus.APPROVED : WfhStatus.REJECTED,
                context.actorEmail(), note, now, now);
        if (claimed != 1) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This work from home request has already been decided.");
        }
        WfhRequest updated = requestRepository.findByIdAndTenantId(entity.getId(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Work from home request not found."));
        if (approve) {
            markApprovedWfh(updated);
        }
        String label = approve ? "approved" : "rejected";
        audit(context, "wfh.request." + label, updated.getId(),
                "Work from home request " + label + " for " + rangeLabel(updated));
        notifyEmployee(tenantId, updated.getEmployeeId(),
                "Work from home request " + label,
                "Your work from home request for " + rangeLabel(updated) + " was " + label
                        + (note == null ? "." : ": " + note));
        return new WfhDecisionResponse(toDTO(updated, displayName(tenantId, updated.getEmployeeId())), false, null);
    }

    private WfhDecisionResponse cancel(WfhActorContext context, String tenantId, WfhRequest entity) {
        if (context.employeeId() == null || !context.employeeId().equals(entity.getEmployeeId())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Only the requester can cancel a work from home request.");
        }
        if (entity.getStatus() != WfhStatus.PENDING) {
            throw new BusinessException("This work from home request has already been decided.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int claimed = requestRepository.claimCancel(
                entity.getId(), tenantId, entity.getEmployeeId(),
                WfhStatus.PENDING, WfhStatus.CANCELLED, now);
        if (claimed != 1) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This work from home request has already been decided.");
        }
        ApprovalChainPort chainPort = port(chainProvider);
        if (chainPort != null) {
            chainPort.cancel(tenantId, ENTITY_TYPE, entity.getId());
        }
        WfhRequest updated = requestRepository.findByIdAndTenantId(entity.getId(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Work from home request not found."));
        audit(context, "wfh.request.cancelled", updated.getId(),
                "Work from home request cancelled for " + rangeLabel(updated));
        return new WfhDecisionResponse(toDTO(updated, displayName(tenantId, updated.getEmployeeId())), false, null);
    }

    // -------------------------------------------------------------------- list

    @Override
    public WfhListResponse listRequests(WfhActorContext context, WfhQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        int page = query != null && query.page() != null ? query.page() : 1;
        int pageSize = query != null && query.pageSize() != null ? query.pageSize() : 15;
        if (page < 1) {
            throw new BusinessException("page must be at least 1.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new BusinessException("pageSize must be between 1 and 100.");
        }
        String scope = query == null || query.scope() == null || query.scope().isBlank()
                ? "mine" : query.scope().trim().toLowerCase(java.util.Locale.ROOT);
        WfhStatus status = query == null ? null : query.status();
        PageRequest pageable = PageRequest.of(page - 1, pageSize);
        Page<WfhRequest> result;
        if ("all".equals(scope)) {
            if (!canSeeAll(context)) {
                throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "You do not have permission to view all work from home requests.");
            }
            result = status == null
                    ? requestRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable)
                    : requestRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status, pageable);
        } else {
            String employeeId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());
            result = status == null
                    ? requestRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                            tenantId, employeeId, pageable)
                    : requestRepository.findByTenantIdAndEmployeeIdAndStatusOrderByCreatedAtDesc(
                            tenantId, employeeId, status, pageable);
        }
        Map<String, String> names = displayNames(tenantId, result.getContent());
        List<WfhRequestDTO> rows = result.getContent().stream()
                .map(row -> toDTO(row, names.get(row.getEmployeeId())))
                .toList();
        return new WfhListResponse(rows, result.getTotalElements(), page, pageSize);
    }

    // ----------------------------------------------------------------- helpers

    private boolean canApproveDirectly(WfhActorContext context) {
        List<String> permissions = context.permissions();
        if (permissions == null) {
            return false;
        }
        return permissions.contains("*") || permissions.contains(APPROVE_PERMISSION);
    }

    private boolean canSeeAll(WfhActorContext context) {
        List<String> permissions = context.permissions();
        if (permissions == null) {
            return false;
        }
        return permissions.contains("*")
                || permissions.contains(READ_ALL_PERMISSION)
                || permissions.contains(APPROVE_PERMISSION);
    }

    /**
     * Apply the monthly cap to every calendar month touched by the new request.
     * Existing pending/approved requests are selected by date-range overlap,
     * then their stored working-day total is apportioned across the months by
     * the working days that fall in each month.
     */
    private void enforceMonthlyCap(String tenantId, String employeeId,
                                   LocalDate start, LocalDate end, boolean halfDay,
                                   BigDecimal requestDays, int maxDaysPerMonth,
                                   Set<LocalDate> requestHolidays, Set<Integer> weeklyOff) {
        BigDecimal limit = BigDecimal.valueOf(maxDaysPerMonth);
        YearMonth month = YearMonth.from(start);
        YearMonth lastMonth = YearMonth.from(end);
        while (!month.isAfter(lastMonth)) {
            LocalDate monthStart = month.atDay(1);
            LocalDate monthEnd = month.atEndOfMonth();
            LocalDate segmentStart = start.isAfter(monthStart) ? start : monthStart;
            LocalDate segmentEnd = end.isBefore(monthEnd) ? end : monthEnd;

            BigDecimal requestedInMonth = halfDay
                    ? requestDays
                    : BigDecimal.valueOf(countWorkingDays(
                            segmentStart, segmentEnd, requestHolidays, weeklyOff));
            if (requestedInMonth.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal usedInMonth = monthlyUsedDays(tenantId, employeeId, month, weeklyOff);
                if (usedInMonth.add(requestedInMonth).compareTo(limit) > 0) {
                    throw new BusinessException("Work from home cannot exceed "
                            + maxDaysPerMonth + " day(s) per month.");
                }
            }
            month = month.plusMonths(1);
        }
    }

    /**
     * Includes existing requests that overlap any day in the month, even when
     * they started in the previous month. Cross-month requests are allocated
     * proportionally using the stored total days and working-day distribution.
     */
    private BigDecimal monthlyUsedDays(String tenantId, String employeeId,
                                       YearMonth month, Set<Integer> weeklyOff) {
        List<WfhRequest> existing = requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        tenantId, employeeId, List.of(WfhStatus.PENDING, WfhStatus.APPROVED),
                        month.atEndOfMonth(), month.atDay(1));
        BigDecimal total = BigDecimal.ZERO;
        if (existing == null) {
            return total;
        }
        for (WfhRequest row : existing) {
            total = total.add(allocatedDaysInMonth(tenantId, row, month, weeklyOff));
        }
        return total;
    }

    private BigDecimal allocatedDaysInMonth(String tenantId, WfhRequest request,
                                            YearMonth month, Set<Integer> weeklyOff) {
        if (request == null || request.getDays() == null
                || request.getStartDate() == null || request.getEndDate() == null) {
            return BigDecimal.ZERO;
        }
        if (request.isHalfDay()) {
            return YearMonth.from(request.getStartDate()).equals(month)
                    ? request.getDays() : BigDecimal.ZERO;
        }

        LocalDate fullStart = request.getStartDate();
        LocalDate fullEnd = request.getEndDate();
        LocalDate monthStart = month.atDay(1);
        LocalDate monthEnd = month.atEndOfMonth();
        LocalDate segmentStart = fullStart.isAfter(monthStart) ? fullStart : monthStart;
        LocalDate segmentEnd = fullEnd.isBefore(monthEnd) ? fullEnd : monthEnd;
        if (segmentEnd.isBefore(segmentStart)) {
            return BigDecimal.ZERO;
        }

        Set<LocalDate> holidays = holidaysInRange(tenantId, fullStart, fullEnd);
        long totalWorkingDays = countWorkingDays(fullStart, fullEnd, holidays, weeklyOff);
        if (totalWorkingDays <= 0) {
            return BigDecimal.ZERO;
        }
        long workingDaysInMonth = countWorkingDays(segmentStart, segmentEnd, holidays, weeklyOff);
        if (workingDaysInMonth <= 0) {
            return BigDecimal.ZERO;
        }
        return request.getDays()
                .multiply(BigDecimal.valueOf(workingDaysInMonth))
                .divide(BigDecimal.valueOf(totalWorkingDays), java.math.MathContext.DECIMAL128);
    }

    private Set<LocalDate> holidaysInRange(String tenantId, LocalDate start, LocalDate end) {
        Set<LocalDate> dates = new HashSet<>();
        if (holidayRepository == null) {
            return dates;
        }
        List<Holiday> holidays = holidayRepository
                .findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(tenantId, start, end);
        if (holidays != null) {
            for (Holiday holiday : holidays) {
                if (holiday.getDate() != null) {
                    dates.add(holiday.getDate());
                }
            }
        }
        return dates;
    }

    private Set<Integer> weeklyOffDays(String tenantId) {
        Set<Integer> off = new HashSet<>();
        TenantProfilePort port = port(tenantProfileProvider);
        if (port == null) {
            return off;
        }
        TenantProfile profile = port.findById(tenantId).orElse(null);
        if (profile == null || profile.weeklyOffDays() == null) {
            return off;
        }
        off.addAll(profile.weeklyOffDays());
        return off;
    }

    private static long countWorkingDays(LocalDate start, LocalDate end, Set<LocalDate> holidays,
                                         Set<Integer> weeklyOffDays) {
        long working = 0;
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            if (holidays.contains(day)) {
                continue;
            }
            if (weeklyOffDays.contains(day.getDayOfWeek().getValue() % 7)) {
                continue;
            }
            working++;
        }
        return working;
    }

    /**
     * Best-effort attendance marker for an approved WFH range: working dates
     * only (holidays and weekly offs excluded). Marking never rolls back the
     * already-approved decision.
     */
    private void markApprovedWfh(WfhRequest entity) {
        if (wfhAttendanceMarkingPort == null || entity == null
                || entity.getStartDate() == null || entity.getEndDate() == null) {
            return;
        }
        try {
            Set<LocalDate> holidays = holidaysInRange(
                    entity.getTenantId(), entity.getStartDate(), entity.getEndDate());
            Set<Integer> weeklyOff = weeklyOffDays(entity.getTenantId());
            List<String> dates = new ArrayList<>();
            for (LocalDate day = entity.getStartDate();
                    !day.isAfter(entity.getEndDate()); day = day.plusDays(1)) {
                if (holidays.contains(day)
                        || weeklyOff.contains(day.getDayOfWeek().getValue() % 7)) {
                    continue;
                }
                dates.add(day.toString());
            }
            if (!dates.isEmpty()) {
                wfhAttendanceMarkingPort.markApprovedWfh(new WfhAttendanceMarkingPort.WfhAttendanceNotice(
                        entity.getTenantId(), entity.getEmployeeId(), dates,
                        entity.isHalfDay(), entity.getId()));
            }
        } catch (RuntimeException ignored) {
            // Attendance marking is best-effort; the decision is persisted.
        }
    }

    private void startApprovalChainIfConfigured(String tenantId, WfhRequest entity) {
        ApprovalChainPort port = port(chainProvider);
        if (port == null || entity.getId() == null) {
            return;
        }
        EmployeeDirectoryPort directory = port(directoryProvider);
        String departmentId = directory == null
                ? null : directory.departmentIdOf(tenantId, entity.getEmployeeId()).orElse(null);
        port.start(new ApprovalChainPort.StartRequest(tenantId, MODULE, ENTITY_TYPE, entity.getId(),
                entity.getEmployeeId(), entity.getDays(), null, departmentId));
    }

    private void audit(WfhActorContext context, String action, String entityId, String summary) {
        TenantAuditPort port = port(auditProvider);
        if (port == null) {
            return;
        }
        try {
            port.write(context.tenantId(), context.actorEmail(), context.actorRole(), action,
                    ENTITY_TYPE, entityId, summary, null);
        } catch (RuntimeException ignored) {
            // Audit is best-effort; the request mutation already persisted.
        }
    }

    private void notifyEmployee(String tenantId, String employeeId, String title, String body) {
        EmployeeNotificationPort port = port(notificationProvider);
        if (port == null || employeeId == null) {
            return;
        }
        try {
            port.notifyEmployee(new EmployeeNotification(
                    tenantId, employeeId, title, body, "ATTENDANCE", LINK));
        } catch (RuntimeException ignored) {
            // Notification is best-effort; the request mutation already persisted.
        }
    }

    private String displayName(String tenantId, String employeeId) {
        if (employeeId == null) {
            return null;
        }
        EmployeeDirectoryPort directory = port(directoryProvider);
        if (directory == null) {
            return null;
        }
        try {
            EmployeeDirectoryPort.EmployeeSummary summary = directory
                    .summariesById(tenantId, List.of(employeeId)).get(employeeId);
            return summary == null ? null : summary.displayName();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private Map<String, String> displayNames(String tenantId, List<WfhRequest> rows) {
        Map<String, String> names = new HashMap<>();
        EmployeeDirectoryPort directory = port(directoryProvider);
        if (directory == null || rows.isEmpty()) {
            return names;
        }
        Set<String> ids = new HashSet<>();
        for (WfhRequest row : rows) {
            if (row.getEmployeeId() != null) {
                ids.add(row.getEmployeeId());
            }
        }
        try {
            Map<String, EmployeeDirectoryPort.EmployeeSummary> summaries =
                    directory.summariesById(tenantId, new ArrayList<>(ids));
            for (Map.Entry<String, EmployeeDirectoryPort.EmployeeSummary> entry : summaries.entrySet()) {
                if (entry.getValue() != null && entry.getValue().displayName() != null) {
                    names.put(entry.getKey(), entry.getValue().displayName());
                }
            }
        } catch (RuntimeException ignored) {
            // Names are decoration; rows stay readable without them.
        }
        return names;
    }

    private static WfhPolicyDTO toPolicyDTO(WfhPolicy policy) {
        return new WfhPolicyDTO(
                policy.isEnabled(),
                policy.getMaxDaysPerRequest(),
                policy.getMaxDaysPerMonth(),
                policy.getMinNoticeDays(),
                policy.isAllowHalfDay(),
                policy.isRequireReason());
    }

    private static WfhRequestDTO toDTO(WfhRequest entity, String employeeName) {
        return new WfhRequestDTO(
                entity.getId(),
                entity.getTenantId(),
                entity.getEmployeeId(),
                employeeName,
                entity.getStartDate(),
                entity.getEndDate(),
                entity.getDays(),
                entity.isHalfDay(),
                entity.getReason(),
                entity.getStatus(),
                entity.getApproverEmail(),
                entity.getReviewNote(),
                entity.getDecidedAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static String rangeLabel(WfhRequest entity) {
        String base = entity.isHalfDay()
                ? entity.getStartDate() + " (half day)"
                : entity.getStartDate().equals(entity.getEndDate())
                        ? String.valueOf(entity.getStartDate())
                        : entity.getStartDate() + " to " + entity.getEndDate();
        return base + ", " + formatDays(entity.getDays());
    }

    private static String formatDays(BigDecimal days) {
        if (days == null) {
            return "0 days";
        }
        BigDecimal stripped = days.stripTrailingZeros();
        String number = stripped.scale() <= 0 ? stripped.toBigInteger().toString() : stripped.toPlainString();
        boolean singular = BigDecimal.ONE.compareTo(stripped) == 0;
        return number + (singular ? " day" : " days");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
