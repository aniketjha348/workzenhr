package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveBlackout;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveRequestSegment;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveBlackoutRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveLedgerEntryRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestSegmentRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import com.workzenhr.platform.tenant.LeaveAttendanceMarkingPort;
import com.workzenhr.platform.tenant.LeaveDecisionNotificationPort;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Implementation of {@link LeaveRequestService} — port of TS
 * {@code leave-request-create / -query}, {@code leave-decision-*} services.
 *
 * <p>Facade only: keeps the transactional create/decide/cancel flows and
 * every repository write, in the original order; pure gates, segment
 * planning, balance/ledger row building, list planning, DTO mapping and
 * decision side effects live in package-private helpers
 * ({@link LeaveRequestValidator}, {@link LeaveSegmentBuilder},
 * {@link BalanceEffects}, {@link LeaveRequestListSupport},
 * {@link LeaveRequestDtoMapper}, {@link LeaveDecisionEffects}), extracted
 * without behaviour change. Semantics (TS, mirrored exactly): create
 * RESERVES pending per leave-year segment (REQUESTED/PENDING ledger);
 * approval moves pending→used clamped (APPROVED pair); reject/cancel
 * release clamped (one REJECTED|CANCELLED/PENDING row); window
 * [-365d, +730d]; overlap guard; decide from PENDING only, no
 * self-approval, cancel = requester only; legacy segment fallback to the
 * start-date leave year. Deferred cross-module notes are on the helpers.
 */
@Service
public class LeaveRequestServiceImpl implements LeaveRequestService {

    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveRequestSegmentRepository leaveRequestSegmentRepository;
    private final LeaveLedgerEntryRepository leaveLedgerEntryRepository;
    private final LeaveAccrualService leaveAccrualService;
    private final ObjectProvider<EmployeeDirectoryPort> employeeDirectory; // null provider: team = caller-only
    private final LeaveBlackoutRepository blackoutRepository; // null = no blackout gate (plain unit tests)
    private final LeaveEmployeeFactsReader employeeFactsReader; // null = pre-V16 behaviour (eligible)
    private final LeaveHolidayDatesReader holidayDatesReader; // null = no holidays known
    private final LeaveDecisionEffects decisionEffects; // notification + attendance ports may be absent
    private final ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider; // null provider (legacy ctors) = no enqueue
    private final ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider; // null provider (legacy ctors) = no fire
    private final ObjectProvider<ApprovalChainPort> approvalChainPortProvider; // null/empty = approvals engine unused (pre-chain behaviour)
    /** Optional employees-module profile facts: enriches employeeName/employeeCode on DTOs. */
    private EmployeeProfilePort employeeProfilePort;
    /** LEAVE-01: transaction-scoped advisory lock provider (null in plain unit tests). */
    private jakarta.persistence.EntityManager entityManager;

    @Autowired(required = false)
    public void setEntityManager(jakarta.persistence.EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Autowired(required = false)
    public void setEmployeeProfilePort(EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    @Autowired
    public LeaveRequestServiceImpl(LeaveRequestRepository leaveRequestRepository,
                                   LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveRequestSegmentRepository leaveRequestSegmentRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository,
                                   LeaveAccrualService leaveAccrualService,
                                   ObjectProvider<LeaveDecisionNotificationPort> decisionNotifier,
                                   ObjectProvider<LeaveAttendanceMarkingPort> attendanceMarking,
                                   ObjectProvider<EmployeeDirectoryPort> employeeDirectory,
                                   LeaveBlackoutRepository blackoutRepository,
                                   LeaveEmployeeFactsReader employeeFactsReader,
                                   LeaveHolidayDatesReader holidayDatesReader,
                                   ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider,
                                   ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider,
                                   ObjectProvider<ApprovalChainPort> approvalChainPortProvider) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leaveRequestSegmentRepository = leaveRequestSegmentRepository;
        this.leaveLedgerEntryRepository = leaveLedgerEntryRepository;
        this.leaveAccrualService = leaveAccrualService;
        this.employeeDirectory = employeeDirectory;
        this.blackoutRepository = blackoutRepository;
        this.employeeFactsReader = employeeFactsReader;
        this.holidayDatesReader = holidayDatesReader;
        this.decisionEffects = new LeaveDecisionEffects(decisionNotifier, attendanceMarking);
        this.webhookOutboxPortProvider = webhookOutboxPortProvider;
        this.workflowTriggerPortProvider = workflowTriggerPortProvider;
        this.approvalChainPortProvider = approvalChainPortProvider;
    }

    /** 14-arg construction without the approvals engine (existing callers/tests). */
    public LeaveRequestServiceImpl(LeaveRequestRepository leaveRequestRepository,
                                   LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveRequestSegmentRepository leaveRequestSegmentRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository,
                                   LeaveAccrualService leaveAccrualService,
                                   ObjectProvider<LeaveDecisionNotificationPort> decisionNotifier,
                                   ObjectProvider<LeaveAttendanceMarkingPort> attendanceMarking,
                                   ObjectProvider<EmployeeDirectoryPort> employeeDirectory,
                                   LeaveBlackoutRepository blackoutRepository,
                                   LeaveEmployeeFactsReader employeeFactsReader,
                                   LeaveHolidayDatesReader holidayDatesReader,
                                   ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider,
                                   ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider) {
        this(leaveRequestRepository, leaveTypeRepository, leaveBalanceRepository,
                leaveRequestSegmentRepository, leaveLedgerEntryRepository, leaveAccrualService,
                decisionNotifier, attendanceMarking, employeeDirectory, blackoutRepository,
                employeeFactsReader, holidayDatesReader, webhookOutboxPortProvider,
                workflowTriggerPortProvider, null);
    }

    /** 9-arg construction with direct-report resolution (kept for existing callers). */
    public LeaveRequestServiceImpl(LeaveRequestRepository leaveRequestRepository,
                                   LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveRequestSegmentRepository leaveRequestSegmentRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository,
                                   LeaveAccrualService leaveAccrualService,
                                   ObjectProvider<LeaveDecisionNotificationPort> decisionNotifier,
                                   ObjectProvider<LeaveAttendanceMarkingPort> attendanceMarking,
                                   ObjectProvider<EmployeeDirectoryPort> employeeDirectory) {
        this(leaveRequestRepository, leaveTypeRepository, leaveBalanceRepository,
                leaveRequestSegmentRepository, leaveLedgerEntryRepository, leaveAccrualService,
                decisionNotifier, attendanceMarking, employeeDirectory, null, null, null, null, null, null);
    }

    /** 8-arg construction (kept for existing callers; no direct-report resolution). */
    public LeaveRequestServiceImpl(LeaveRequestRepository leaveRequestRepository,
                                   LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveRequestSegmentRepository leaveRequestSegmentRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository,
                                   LeaveAccrualService leaveAccrualService,
                                   ObjectProvider<LeaveDecisionNotificationPort> decisionNotifier,
                                   ObjectProvider<LeaveAttendanceMarkingPort> attendanceMarking) {
        this(leaveRequestRepository, leaveTypeRepository, leaveBalanceRepository,
                leaveRequestSegmentRepository, leaveLedgerEntryRepository, leaveAccrualService,
                decisionNotifier, attendanceMarking, null, null, null, null, null, null, null);
    }

    /** Notification-only construction (kept for existing callers; no attendance hook). */
    public LeaveRequestServiceImpl(LeaveRequestRepository leaveRequestRepository,
                                   LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveRequestSegmentRepository leaveRequestSegmentRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository,
                                   LeaveAccrualService leaveAccrualService,
                                   ObjectProvider<LeaveDecisionNotificationPort> decisionNotifier) {
        this(leaveRequestRepository, leaveTypeRepository, leaveBalanceRepository,
                leaveRequestSegmentRepository, leaveLedgerEntryRepository, leaveAccrualService,
                decisionNotifier, null);
    }

    /** No-hook construction (direct unit-test instantiation; Spring uses the 8-arg constructor). */
    public LeaveRequestServiceImpl(LeaveRequestRepository leaveRequestRepository,
                                   LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveRequestSegmentRepository leaveRequestSegmentRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository,
                                   LeaveAccrualService leaveAccrualService) {
        this(leaveRequestRepository, leaveTypeRepository, leaveBalanceRepository,
                leaveRequestSegmentRepository, leaveLedgerEntryRepository, leaveAccrualService,
                (ObjectProvider<LeaveDecisionNotificationPort>) null, null);
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public LeaveRequestListResponse listLeaveRequests(
            LeaveActorContext ctx, String mineEmployeeId, LeaveRequestListQuery query) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        var plan = LeaveRequestListSupport.plan(tenantId, ctx, mineEmployeeId, query, employeeDirectory);
        PageRequest pageable = PageRequest.of(plan.page() - 1, plan.pageSize());

        Page<LeaveRequest> result;
        // mine scope, or a read_all team/all list narrowed to one employee
        // via ?employeeId= (plan.mineEmployeeId carries the filter id).
        if ("mine".equals(plan.scope()) || plan.mineEmployeeId() != null) {
            result = plan.status() != null
                    ? leaveRequestRepository.findByTenantIdAndEmployeeIdAndStatusOrderByCreatedAtDesc(
                            tenantId, plan.mineEmployeeId(), plan.status(), pageable)
                    : leaveRequestRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                            tenantId, plan.mineEmployeeId(), pageable);
        } else if (plan.teamIds() != null) {
            result = plan.status() != null
                    ? leaveRequestRepository.findByTenantIdAndEmployeeIdInAndStatusOrderByCreatedAtDesc(
                            tenantId, plan.teamIds(), plan.status(), pageable)
                    : leaveRequestRepository.findByTenantIdAndEmployeeIdInOrderByCreatedAtDesc(
                            tenantId, plan.teamIds(), pageable);
        } else {
            // scope=all, or team without an employee profile (TS: degenerates to all).
            result = plan.status() != null
                    ? leaveRequestRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, plan.status(), pageable)
                    : leaveRequestRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable);
        }

        List<LeaveRequest> content = result == null ? null : result.getContent();
        List<LeaveRequestDTO> rows = LeaveRequestDtoMapper.toDTOs(content,
                profilesById(tenantId, content == null ? null : content.stream()
                        .filter(java.util.Objects::nonNull)
                        .map(LeaveRequest::getEmployeeId)
                        .filter(java.util.Objects::nonNull)
                        .toList()));
        long total = result == null ? 0 : result.getTotalElements();
        return new LeaveRequestListResponse(rows, total, plan.page(), plan.pageSize());
    }

    // ------------------------------------------------------------------
    // Preview (read-only mirror of the create gates)
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public LeavePreviewResponse previewLeaveRequest(
            LeaveActorContext ctx, String callerEmployeeId, LeavePreviewRequest body) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        if (body == null) {
            throw new BusinessException("Leave request dates are required.");
        }
        String targetEmployeeId = body.employeeId() == null || body.employeeId().isBlank()
                ? callerEmployeeId : body.employeeId().trim();
        boolean crossUser = callerEmployeeId == null || !targetEmployeeId.equals(callerEmployeeId);
        if (crossUser && !LeaveBalanceServiceImpl.hasPermission(ctx, "leave:read_all")
                && !LeaveBalanceServiceImpl.hasPermission(ctx, "leave:approve")) {
            throw new BusinessException(com.workzenhr.common.ErrorCodes.FORBIDDEN, 403,
                    "You do not have permission to preview leave for another employee.");
        }
        if (targetEmployeeId == null || targetEmployeeId.isBlank()) {
            throw new BusinessException("Your account is not linked to an employee profile.");
        }
        LeaveType leaveType = leaveTypeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(body.leaveTypeId(), tenantId)
                .orElseThrow(() -> new BusinessException("Leave type not found."));

        java.time.LocalDate start = LeaveAccrualServiceImpl.parseOrNull(body.startDate());
        java.time.LocalDate end = LeaveAccrualServiceImpl.parseOrNull(body.endDate());
        if (start == null || end == null || start.isAfter(end)) {
            throw new BusinessException(
                    "startDate and endDate must be real calendar dates, startDate not after endDate.");
        }

        List<String> blocking = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        java.time.LocalDate today = LeaveBalanceServiceImpl.todayInZone(ctx.timezone());
        if (start.isBefore(today.minusDays(365)) || end.isAfter(today.plusDays(730))) {
            blocking.add("Leave dates must be within the last 12 months and the next 24 months.");
        }
        boolean halfDay = Boolean.TRUE.equals(body.halfDay());
        String halfDaySession = null;
        try {
            halfDaySession = LeaveRequestValidator.normalizeHalfDaySession(halfDay, body.halfDaySession());
        } catch (BusinessException ex) {
            blocking.add(ex.getMessage());
        }
        if (halfDay && !start.equals(end)) {
            blocking.add("Half-day leave can only be applied for a single day.");
        }

        // Eligibility as of the requested start date (same gate as create).
        LeaveEmployeeFacts facts = null;
        if (employeeFactsReader != null) {
            Map<String, LeaveEmployeeFacts> byId =
                    employeeFactsReader.findByIds(tenantId, List.of(targetEmployeeId));
            facts = byId == null ? null : byId.get(targetEmployeeId);
        }
        LeaveEligibilityPolicy eligibility = LeaveEligibilityPolicy.parseLenient(leaveType.getEligibilityJson());
        boolean eligibilityRestricted = !eligibility.isUnrestricted();
        Boolean eligible = null;
        if (eligibilityRestricted) {
            if (facts != null) {
                eligible = eligibility.isEligible(facts, start);
                if (!eligible) {
                    blocking.add("You are not eligible for this leave type.");
                }
            } else {
                warnings.add("Eligibility for this leave type could not be checked (no employee facts found).");
            }
        } else {
            eligible = true;
        }

        // Blackout ranges (same repository gate as create).
        List<LeaveBlackout> overlappingBlackouts = blackoutRepository == null ? List.of()
                : blackoutRepository.findOverlapping(tenantId, leaveType.getId(), body.startDate(), body.endDate());
        List<LeavePreviewBlackoutDTO> blackouts = new ArrayList<>();
        if (overlappingBlackouts != null) {
            for (LeaveBlackout blackout : overlappingBlackouts) {
                if (blackout == null) {
                    continue;
                }
                blackouts.add(new LeavePreviewBlackoutDTO(
                        blackout.getDateFrom(), blackout.getDateTo(), blackout.getReason()));
                String suffix = blackout.getReason() == null || blackout.getReason().isBlank()
                        ? "" : " (" + blackout.getReason().trim() + ")";
                blocking.add("A blackout from " + blackout.getDateFrom() + " to " + blackout.getDateTo()
                        + " blocks these dates" + suffix + ".");
            }
        }

        // Per-leave-year split + cross-year policy.
        List<LeaveYearSegmentRange> segmentRanges = leaveAccrualService.splitDateRangeByLeaveYear(
                body.startDate(), body.endDate(), ctx.leaveYearType(), ctx.leaveYearStartMonth());
        if (segmentRanges.size() > 1 && !Boolean.TRUE.equals(ctx.allowCrossYearLeave())) {
            blocking.add("This request spans two leave years and your organisation does not allow "
                    + "cross-year leave. Please apply separately for each leave year.");
        }

        List<Integer> weeklyOffDays = LeaveSegmentBuilder.normalizeWeeklyOffDays(ctx.weeklyOffDays());
        String sandwichPolicy = LeaveSegmentBuilder.sandwichPolicyOf(leaveType);
        boolean sandwichOn = !"NONE".equalsIgnoreCase(sandwichPolicy);
        List<String> holidaysInRange = List.of();
        if (holidayDatesReader != null) {
            List<String> found = holidayDatesReader.holidayDates(tenantId, body.startDate(), body.endDate());
            if (found != null) {
                holidaysInRange = found;
            }
        }
        // Same counting input as create: holidays are only known to the counter
        // for a non-NONE sandwich policy (pre-V16 NONE semantics preserved).
        List<String> holidaysForCounting = sandwichOn ? holidaysInRange : List.of();
        LeaveSegmentBuilder.PlannedLeave plannedLeave = LeaveSegmentBuilder.plan(segmentRanges,
                leaveAccrualService, holidaysForCounting, weeklyOffDays, sandwichPolicy,
                leaveType.getSandwichMaxDays(), halfDay);
        List<LeaveSegmentBuilder.PlannedSegment> planned = plannedLeave.segments();
        BigDecimal totalDays = plannedLeave.totalDays();
        if (totalDays.signum() == 0) {
            blocking.add("The selected range contains no working days "
                    + "(weekly off days and holidays are excluded).");
        }

        // Overlap guard.
        var overlap = leaveRequestRepository.findOverlappingRequest(
                tenantId, targetEmployeeId, List.of("PENDING", "APPROVED"), body.startDate(), body.endDate());
        boolean overlapsExistingRequest = overlap != null && overlap.isPresent();
        if (overlapsExistingRequest) {
            blocking.add("You already have a pending or approved leave request overlapping these dates.");
        }

        // Balance context per segment + exceed-balance behaviour.
        List<LeavePreviewSegmentDTO> segmentDtos = new ArrayList<>();
        String exceedBalance = "WITHIN";
        for (LeaveSegmentBuilder.PlannedSegment segment : planned) {
            LeaveBalance balance = leaveBalanceRepository
                    .findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYear(
                            tenantId, targetEmployeeId, leaveType.getId(), segment.year())
                    .orElse(null);
            BigDecimal entitled = balance == null
                    ? BigDecimal.valueOf(leaveType.getAnnualQuota() == null ? 0 : leaveType.getAnnualQuota())
                    : (balance.getEntitled() == null ? BigDecimal.ZERO : balance.getEntitled());
            BigDecimal carriedForward = carriedForwardAllowance(tenantId, targetEmployeeId, leaveType, segment.year());
            BigDecimal used = balance == null || balance.getUsed() == null ? BigDecimal.ZERO : balance.getUsed();
            BigDecimal pending = balance == null || balance.getPending() == null ? BigDecimal.ZERO : balance.getPending();
            BigDecimal available = entitled.add(carriedForward).subtract(used).subtract(pending);
            BigDecimal remainingAfter = available.subtract(segment.days());
            segmentDtos.add(new LeavePreviewSegmentDTO(segment.year(), segment.startDate(), segment.endDate(),
                    segment.days(), entitled, carriedForward, used, pending, available, remainingAfter));
            if (remainingAfter.signum() < 0) {
                String requested = plain(segment.days());
                String availableLabel = plain(available.max(BigDecimal.ZERO));
                if (!Boolean.TRUE.equals(leaveType.getIsPaid())) {
                    if (!"BLOCKED".equals(exceedBalance)) {
                        exceedBalance = "UNPAID_LOP";
                    }
                    warnings.add("Unpaid leave: " + plain(segment.days().subtract(available.max(BigDecimal.ZERO)))
                            + " day(s) beyond your balance become loss of pay for " + segment.year() + ".");
                } else if (Boolean.TRUE.equals(leaveType.getAllowNegativeBalance())) {
                    if ("WITHIN".equals(exceedBalance)) {
                        exceedBalance = "NEGATIVE_ALLOWED";
                    }
                    warnings.add("This type allows a negative balance: " + segment.year()
                            + " will go to " + plain(remainingAfter) + " day(s).");
                } else {
                    exceedBalance = "BLOCKED";
                    blocking.add("Not enough leave balance for " + segment.year() + ": " + requested
                            + " day(s) requested but only " + availableLabel + " available ("
                            + plain(used) + " used, " + plain(pending) + " pending of "
                            + plain(entitled.add(carriedForward)) + " entitled).");
                }
            }
        }

        // V64 document rule.
        Integer documentThreshold = leaveType.getDocumentRequiredAfterDays();
        boolean documentRequired = documentThreshold != null
                && totalDays.compareTo(BigDecimal.valueOf(documentThreshold)) > 0;
        boolean documentProvided = body.documentNote() != null && !body.documentNote().isBlank();
        if (documentRequired && !documentProvided) {
            blocking.add("A supporting document is required for requests longer than "
                    + documentThreshold + " days.");
        }

        // Day classification for the inline holiday/sandwich note.
        Set<Integer> weeklyOffSet = new HashSet<>(weeklyOffDays);
        Set<String> holidaySet = new HashSet<>(holidaysInRange);
        Set<String> countingHolidaySet = new HashSet<>(holidaysForCounting);
        int weeklyOffDaysInRange = 0;
        int baseWorkingDays = 0;
        for (java.time.LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            int dow = d.getDayOfWeek().getValue() % 7;
            boolean weeklyOff = weeklyOffSet.contains(dow);
            if (weeklyOff) {
                weeklyOffDaysInRange++;
            }
            if (!weeklyOff && !countingHolidaySet.contains(d.toString())) {
                baseWorkingDays++;
            }
        }

        return new LeavePreviewResponse(
                leaveType.getId(), targetEmployeeId, body.startDate(), body.endDate(), totalDays,
                baseWorkingDays, halfDay, halfDaySession, segmentDtos, exceedBalance,
                blocking, warnings, blackouts, overlapsExistingRequest, weeklyOffDaysInRange,
                holidaysInRange, sandwichPolicy, documentRequired, documentThreshold, documentProvided,
                eligibilityRestricted, eligible,
                staffingPreview(tenantId, targetEmployeeId, facts, body.startDate(), body.endDate()));
    }

    /** Two-decimal plain label without trailing zeros (messages only). */
    private static String plain(BigDecimal value) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        return v.stripTrailingZeros().toPlainString();
    }

    /**
     * Department staffing for the previewed range: APPROVED leave overlapping
     * [start, end] held by employees of the same department (target employee
     * excluded). Empty when the target's department is unknown.
     */
    private LeavePreviewStaffingDTO staffingPreview(String tenantId, String employeeId,
                                                    LeaveEmployeeFacts facts, String startDate, String endDate) {
        if (employeeFactsReader == null || facts == null || facts.departmentId() == null) {
            return new LeavePreviewStaffingDTO(0, List.of());
        }
        List<LeaveRequest> approved = leaveRequestRepository.findApprovedInRange(
                tenantId, "APPROVED", startDate, endDate);
        if (approved == null || approved.isEmpty()) {
            return new LeavePreviewStaffingDTO(0, List.of());
        }
        Set<String> otherIds = new HashSet<>();
        for (LeaveRequest request : approved) {
            if (request != null && request.getEmployeeId() != null
                    && !request.getEmployeeId().equals(employeeId)) {
                otherIds.add(request.getEmployeeId());
            }
        }
        if (otherIds.isEmpty()) {
            return new LeavePreviewStaffingDTO(0, List.of());
        }
        Map<String, LeaveEmployeeFacts> factsById = employeeFactsReader.findByIds(tenantId, otherIds);
        if (factsById == null) {
            factsById = Map.of();
        }
        List<String> departmentIds = new ArrayList<>();
        for (String id : otherIds) {
            LeaveEmployeeFacts otherFacts = factsById.get(id);
            if (otherFacts != null && facts.departmentId().equals(otherFacts.departmentId())) {
                departmentIds.add(id);
            }
        }
        if (departmentIds.isEmpty()) {
            return new LeavePreviewStaffingDTO(0, List.of());
        }
        Map<String, EmployeeProfilePort.EmployeeProfile> profiles = profilesById(tenantId, departmentIds);
        List<String> names = new ArrayList<>();
        for (String id : departmentIds) {
            EmployeeProfilePort.EmployeeProfile profile = profiles.get(id);
            if (profile != null && profile.displayName() != null && !profile.displayName().isBlank()) {
                names.add(profile.displayName());
            }
        }
        return new LeavePreviewStaffingDTO(departmentIds.size(), names);
    }

    // ------------------------------------------------------------------
    // Create (reserve pending)
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public CreateLeaveRequestResponse createLeaveRequest(
            LeaveActorContext ctx, String employeeId, CreateLeaveRequestRequest body) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        var inputs = LeaveRequestValidator.validateCreateInputs(ctx, employeeId, body);

        LeaveType leaveType = leaveTypeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(body.leaveTypeId(), tenantId)
                .orElseThrow(() -> new BusinessException("Leave type not found."));

        // V16 eligibility gate (as of the requested start date): facade reads
        // facts only when a restricting policy needs them, then decides.
        LeaveEmployeeFacts facts = null;
        if (employeeFactsReader != null && LeaveRequestValidator.eligibilityLookupRequired(leaveType)) {
            Map<String, LeaveEmployeeFacts> byId = employeeFactsReader.findByIds(tenantId, List.of(employeeId));
            facts = byId == null ? null : byId.get(employeeId);
        }
        LeaveRequestValidator.requireEligible(leaveType, facts, inputs.start());

        // V16 blackout gate: facade reads overlapping ranges, validator rejects.
        List<LeaveBlackout> overlapping = blackoutRepository == null ? List.of()
                : blackoutRepository.findOverlapping(tenantId, leaveType.getId(), body.startDate(), body.endDate());
        LeaveRequestValidator.requireNotBlackedOut(overlapping);

        boolean halfDay = Boolean.TRUE.equals(body.halfDay());
        LeaveRequestValidator.requireSingleDayForHalfDay(halfDay, inputs.start(), inputs.end());
        // V64: AM/PM is optional metadata on a half-day (legacy clients send none).
        String halfDaySession = LeaveRequestValidator.normalizeHalfDaySession(halfDay, body.halfDaySession());

        List<LeaveYearSegmentRange> segmentRanges = leaveAccrualService.splitDateRangeByLeaveYear(
                body.startDate(), body.endDate(), ctx.leaveYearType(), ctx.leaveYearStartMonth());
        LeaveRequestValidator.requireCrossYearAllowed(segmentRanges.size(), ctx.allowCrossYearLeave());

        List<Integer> weeklyOffDays = LeaveSegmentBuilder.normalizeWeeklyOffDays(ctx.weeklyOffDays());
        // V16 sandwich/holiday counting: NONE (default) preserves pre-V16
        // semantics exactly -- holidays are not fetched, weekly-offs are the
        // only exclusion. Non-NONE policies fetch tenant holidays through the
        // SQL read-model (reports precedent, read-only).
        String sandwichPolicy = LeaveSegmentBuilder.sandwichPolicyOf(leaveType);
        List<String> holidayDates = LeaveSegmentBuilder.fetchHolidays(sandwichPolicy, holidayDatesReader)
                ? holidayDatesReader.holidayDates(tenantId, body.startDate(), body.endDate())
                : List.of();
        if (holidayDates == null) {
            holidayDates = List.of();
        }
        var plannedLeave = LeaveSegmentBuilder.plan(segmentRanges, leaveAccrualService, holidayDates,
                weeklyOffDays, sandwichPolicy, leaveType.getSandwichMaxDays(), halfDay);
        List<LeaveSegmentBuilder.PlannedSegment> planned = plannedLeave.segments();
        BigDecimal totalDays = plannedLeave.totalDays();
        LeaveRequestValidator.requireNonZeroTotalDays(totalDays);
        // V64: long requests need a supporting-document reference when the type asks for one.
        LeaveRequestValidator.requireDocumentForLongRequest(leaveType, totalDays, body.documentNote());

        // LEAVE-01: serialize creates per tenant + employee for the rest of
        // this transaction, so a concurrent request waits and then sees this
        // request's row in the overlap check and pending balance.
        lockEmployeeLeaveRequests(tenantId, employeeId);
        var overlap = leaveRequestRepository.findOverlappingRequest(
                tenantId, employeeId, List.of("PENDING", "APPROVED"), body.startDate(), body.endDate());
        LeaveRequestValidator.requireNoOverlap(overlap);

        // Per-segment balance validation + pending reservation. Each balance row
        // is read FOR UPDATE (findForUpdate): concurrent requests for the same
        // (employee, type, year) serialize here, so the second one re-reads the
        // pending count the first committed instead of overwriting it (the
        // overdraw/lost-update race). A later segment failure rolls back every
        // earlier reservation in this transaction. The lock is taken in
        // segment (year) order, which is the only order any caller uses.
        List<LeaveSegmentBuilder.PlannedSegment> reserved = new ArrayList<>();
        for (LeaveSegmentBuilder.PlannedSegment segment : planned) {
            LeaveBalance balance = leaveBalanceRepository
                    .findForUpdate(tenantId, employeeId, leaveType.getId(), segment.year())
                    .orElse(null);
            if (balance == null) {
                balance = BalanceEffects.newBalanceForCreate(tenantId, employeeId, leaveType, segment.year());
                balance = leaveBalanceRepository.save(balance);
                if (balance == null) {
                    throw new BusinessException("Could not create a leave balance for this request.");
                }
            }

            BigDecimal carriedForward = carriedForwardAllowance(tenantId, employeeId, leaveType, segment.year());
            BigDecimal entitled = balance.getEntitled() == null ? BigDecimal.ZERO : balance.getEntitled();
            BigDecimal allowance = entitled.add(carriedForward);
            BigDecimal used = balance.getUsed() == null ? BigDecimal.ZERO : balance.getUsed();
            BigDecimal pending = balance.getPending() == null ? BigDecimal.ZERO : balance.getPending();
            // V16 exceed-balance gate: futureAccrualAdjust is persisted but its
            // Zoho future-credit behaviour is deferred (LeaveType docs) -- it
            // does not bypass this block in this slice.
            LeaveRequestValidator.requireWithinAllowance(leaveType, used, pending, segment.days(), allowance, segment.year());
            balance.setPending(pending.add(segment.days()));
            leaveBalanceRepository.save(balance);
            reserved.add(segment);
        }

        LeaveRequest request = LeaveSegmentBuilder.newPendingRequest(tenantId, employeeId, leaveType,
                body.startDate(), body.endDate(), totalDays, halfDay, inputs.reason());
        request.setHalfDaySession(halfDaySession);
        request.setDocumentNote(body.documentNote() == null || body.documentNote().isBlank()
                ? null : body.documentNote().trim());
        LeaveRequest savedRequest = leaveRequestRepository.save(request);
        if (savedRequest != null) {
            request = savedRequest;
        }

        List<LeaveRequestSegment> segments = LeaveSegmentBuilder.buildSegments(tenantId, request, reserved);
        leaveRequestSegmentRepository.saveAll(segments);
        request.setSegments(segments);

        for (var entry : BalanceEffects.requestedEntries(tenantId, employeeId, leaveType.getId(),
                reserved, request.getId(), ctx.actorEmail())) {
            leaveLedgerEntryRepository.save(entry);
        }

        // Workflow producer (Wave U4): request + segments + pending
        // reservation + REQUESTED ledger are persisted above, still inside
        // this transaction, so the durable queue row commits/rolls back
        // with the create. Payload ids/dates/counts only, same discipline
        // as leave.decided below.
        String requestedPayload = "{\"leaveRequestId\":\"" + request.getId() + "\",\"employeeId\":\"" + request.getEmployeeId()
                + "\",\"leaveTypeId\":\"" + (request.getLeaveTypeId() == null ? leaveType.getId() : request.getLeaveTypeId())
                + "\",\"startDate\":\"" + request.getStartDate()
                + "\",\"endDate\":\"" + request.getEndDate() + "\",\"days\":"
                + (request.getDays() == null ? "null" : request.getDays().toPlainString())
                + ",\"halfDay\":" + Boolean.TRUE.equals(request.getHalfDay()) + "}";
        fireWorkflow(tenantId, "leave.requested", requestedPayload);

        // Approval chain (approvals engine, only when an ACTIVE workflow is
        // configured for LEAVE): materialise level steps in this transaction so
        // the inbox owes the decision the request just created. No workflow =
        // no rows and unchanged pre-engine behaviour.
        startApprovalChainIfConfigured(tenantId, request, leaveType, facts, totalDays);

        return new CreateLeaveRequestResponse(LeaveRequestDtoMapper.toDTO(request,
                profileById(tenantId, request.getEmployeeId())));
    }

    // ------------------------------------------------------------------
    // Decide (approve / reject / cancel)
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public LeaveRequestDecisionResponse decideLeaveRequest(
            LeaveActorContext ctx, String id, LeaveRequestActionRequest body) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        String action = LeaveRequestValidator.normalizeAction(body);
        LeaveRequest request = findRequest(id, tenantId);
        // The final decision mutates balance/attendance through nested helpers;
        // force the lazy leave-type fields the response DTO reads while this
        // persistence context is still open, so mapping can never touch a
        // detached proxy (LazyInitializationException in the DB acceptance
        // suite). findRequest itself is tenant-scoped.
        if (request.getLeaveType() != null) {
            request.getLeaveType().getName();
            request.getLeaveType().getColorKey();
        }
        LeaveRequestValidator.requirePending(request);
        LeaveRequestValidator.requireRejectionReason(action, body.note());

        if ("cancel".equals(action)) {
            LeaveRequestValidator.requireRequesterCanCancel(ctx, request);
            Instant cancelledAt = Instant.now();
            int cancelled = leaveRequestRepository.claimDecision(request.getId(), tenantId,
                    "PENDING", "CANCELLED", request.getReviewerEmail(), request.getReviewNote(), cancelledAt);
            if (cancelled != 1) {
                throw new BusinessException(com.workzenhr.common.ErrorCodes.CONFLICT, 409,
                        "This leave request has already been decided.");
            }
            request.setStatus("CANCELLED");
            request.setReviewedAt(cancelledAt);
            releasePendingDays(ctx, tenantId, request, "CANCELLED");
            cancelApprovalChain(tenantId, request.getId());
            return new LeaveRequestDecisionResponse(LeaveRequestDtoMapper.toDTO(request,
                    profileById(tenantId, request.getEmployeeId())), null, null);
        }

        // approve / reject authority (see class docs for the deferred manager branch).
        LeaveRequestValidator.requireApproverAuthority(ctx, request);

        // Approval chain: when this request has materialised steps, the engine
        // owns "who decides next". A non-final approval keeps the request
        // PENDING and reports the level still owed; only the engine's final
        // APPROVED (or any REJECTED) advances the business status below.
        ApprovalChainPort chainPort = approvalChainPort();
        if (chainPort != null && chainPort.hasChain(tenantId, "LEAVE_REQUEST", request.getId())) {
            ApprovalChainPort.DecisionResult chain = chainPort.decide(
                    new ApprovalChainPort.DecisionRequest(tenantId, "LEAVE_REQUEST", request.getId(),
                            ctx.actorUserId(), ctx.actorEmail(), ctx.actorRole(), action, body.note()));
            if (chain.outcome() == ApprovalChainPort.Outcome.CONTINUE) {
                LeaveRequest current = leaveRequestRepository
                        .findByIdAndTenantId(request.getId(), tenantId).orElse(request);
                return new LeaveRequestDecisionResponse(LeaveRequestDtoMapper.toDTO(current,
                        profileById(tenantId, current.getEmployeeId())), true, chain.nextLevel());
            }
            // APPROVED / REJECTED: fall through and finalise. NONE (chain rows
            // removed underneath us): fall back to direct approval, as before.
        }

        Instant now = Instant.now();
        String newStatus = "approve".equals(action) ? "APPROVED" : "REJECTED";
        // LEAVE-02: atomic PENDING → decided claim; a concurrent/duplicate
        // decision gets 409 before any balance or ledger movement.
        int claimed = leaveRequestRepository.claimDecision(request.getId(), tenantId,
                "PENDING", newStatus, ctx.actorEmail(), body.note(), now);
        if (claimed != 1) {
            throw new BusinessException(com.workzenhr.common.ErrorCodes.CONFLICT, 409,
                    "This leave request has already been decided.");
        }
        request.setReviewerEmail(ctx.actorEmail());
        request.setReviewNote(body.note());
        request.setReviewedAt(now);
        request.setStatus(newStatus);

        if ("approve".equals(action)) {
            approveBalanceMove(ctx, tenantId, request);
        } else {
            releasePendingDays(ctx, tenantId, request, "REJECTED");
        }
        // After the decision is persisted, still inside this @Transactional
        // method: the notification adapter inserts its row in the same
        // transaction (rolls back with the decision), then ON_LEAVE marking
        // runs for approvals. Cancellation sends nothing, mirroring TS.
        decisionEffects.publishDecisionNotification(tenantId, request);
        if ("approve".equals(action)) {
            decisionEffects.markApprovedLeaveOnAttendance(tenantId, request);
        }
        String decidedPayload = "{\"leaveRequestId\":\"" + request.getId() + "\",\"employeeId\":\"" + request.getEmployeeId()
                + "\",\"status\":\"" + request.getStatus() + "\",\"startDate\":\"" + request.getStartDate()
                + "\",\"endDate\":\"" + request.getEndDate() + "\",\"days\":"
                + (request.getDays() == null ? "null" : request.getDays().toPlainString()) + "}";
        enqueueWebhook(tenantId, "leave.decided", decidedPayload);
        fireWorkflow(tenantId, "leave.decided", decidedPayload);
        return new LeaveRequestDecisionResponse(LeaveRequestDtoMapper.toDTO(request,
                profileById(tenantId, request.getEmployeeId())), null, null);
    }

    /** LEAVE-01: per tenant + employee transaction advisory lock (no-op without an EntityManager). */
    private void lockEmployeeLeaveRequests(String tenantId, String employeeId) {
        if (entityManager == null || tenantId == null || employeeId == null) {
            return;
        }
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:key))")
                .setParameter("key", "leave-request:" + tenantId + ":" + employeeId)
                .getSingleResult();
    }

    /** One employee's profile facts for DTO enrichment; null when unknown/port absent. */
    private EmployeeProfilePort.EmployeeProfile profileById(String tenantId, String employeeId) {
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

    /** Batched profile facts for a page; empty map when unknown/port absent. */
    private java.util.Map<String, EmployeeProfilePort.EmployeeProfile> profilesById(
            String tenantId, java.util.List<String> employeeIds) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeIds == null || employeeIds.isEmpty()) {
            return java.util.Map.of();
        }
        try {
            java.util.Map<String, EmployeeProfilePort.EmployeeProfile> found =
                    employeeProfilePort.profilesById(tenantId, employeeIds);
            return found == null ? java.util.Map.of() : found;
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    /** Webhook producer (transactional outbox): absent provider/port = no-op; port validation propagates per its contract. */
    private void enqueueWebhook(String tenantId, String eventType, String payloadJson) {
        if (webhookOutboxPortProvider == null) {
            return;
        }
        WebhookOutboxPort port = webhookOutboxPortProvider.getIfAvailable();
        if (port != null) {
            port.enqueue(tenantId, eventType, payloadJson);
        }
    }

    /** Workflow producer (Wave R5 hook, integrator wiring): absent provider/port = no-op; the port never throws for rule problems. */
    private void fireWorkflow(String tenantId, String eventType, String payloadJson) {
        if (workflowTriggerPortProvider == null) {
            return;
        }
        WorkflowTriggerPort port = workflowTriggerPortProvider.getIfAvailable();
        if (port != null) {
            port.fire(tenantId, eventType, payloadJson);
        }
    }

    private ApprovalChainPort approvalChainPort() {
        return approvalChainPortProvider == null ? null : approvalChainPortProvider.getIfAvailable();
    }

    /**
     * Starts the configured LEAVE approval chain for a freshly created request.
     * No port (plain unit tests / legacy wiring) or no active workflow = no-op,
     * signalled by {@code started=false} from the engine.
     */
    private void startApprovalChainIfConfigured(String tenantId, LeaveRequest request,
                                                LeaveType leaveType, LeaveEmployeeFacts facts,
                                                BigDecimal totalDays) {
        ApprovalChainPort port = approvalChainPort();
        if (port == null || request.getId() == null) {
            return;
        }
        String departmentId = facts == null ? null : facts.departmentId();
        if (departmentId == null && employeeFactsReader != null && request.getEmployeeId() != null) {
            Map<String, LeaveEmployeeFacts> byId =
                    employeeFactsReader.findByIds(tenantId, List.of(request.getEmployeeId()));
            LeaveEmployeeFacts loaded = byId == null ? null : byId.get(request.getEmployeeId());
            departmentId = loaded == null ? null : loaded.departmentId();
        }
        port.start(new ApprovalChainPort.StartRequest(tenantId, "LEAVE", "LEAVE_REQUEST",
                request.getId(), request.getEmployeeId(), totalDays,
                leaveType == null ? request.getLeaveTypeId() : leaveType.getId(), departmentId));
    }

    /** Requester cancelled: pending steps are closed so no approver is still owed a decision. */
    private void cancelApprovalChain(String tenantId, String requestId) {
        ApprovalChainPort port = approvalChainPort();
        if (port != null && requestId != null) {
            port.cancel(tenantId, "LEAVE_REQUEST", requestId);
        }
    }

    // ------------------------------------------------------------------
    // Balance moves per segment (facade persists; BalanceEffects builds)
    // ------------------------------------------------------------------

    /** Approve: pending → used per segment, with the APPROVED ledger pair (TS). */
    private void approveBalanceMove(LeaveActorContext ctx, String tenantId, LeaveRequest request) {
        String typeId = BalanceEffects.requestTypeId(request);
        for (LeaveSegmentBuilder.SegmentPart part : segmentParts(ctx, tenantId, request)) {
            LeaveBalance balance = leaveBalanceRepository
                    .findForUpdate(tenantId, request.getEmployeeId(), typeId, part.year())
                    .orElse(null);
            if (balance == null) {
                // Drift path (TS): create the row from zero counters, quota = type annualQuota.
                balance = BalanceEffects.driftBalance(tenantId, request, typeId, part.year());
                var effect = BalanceEffects.approvedEffect(leaveAccrualService, tenantId,
                        request.getEmployeeId(), typeId, part, BigDecimal.ZERO, BigDecimal.ZERO,
                        request.getId(), ctx.actorEmail());
                balance.setPending(effect.move().nextPending());
                balance.setUsed(effect.move().nextUsed());
                balance.setCarriedForward(BigDecimal.ZERO);
                balance = leaveBalanceRepository.save(balance);
                if (balance == null) {
                    continue;
                }
                effect.ledgerEntries().forEach(leaveLedgerEntryRepository::save);
            } else {
                BigDecimal pending = balance.getPending() == null ? BigDecimal.ZERO : balance.getPending();
                BigDecimal used = balance.getUsed() == null ? BigDecimal.ZERO : balance.getUsed();
                var effect = BalanceEffects.approvedEffect(leaveAccrualService, tenantId,
                        request.getEmployeeId(), typeId, part, pending, used,
                        request.getId(), ctx.actorEmail());
                balance.setPending(effect.move().nextPending());
                balance.setUsed(effect.move().nextUsed());
                leaveBalanceRepository.save(balance);
                effect.ledgerEntries().forEach(leaveLedgerEntryRepository::save);
            }
        }
    }

    /** Reject/cancel: release reserved pending per segment (TS releasePendingDays). */
    private void releasePendingDays(LeaveActorContext ctx, String tenantId, LeaveRequest request, String ledgerType) {
        String typeId = BalanceEffects.requestTypeId(request);
        for (LeaveSegmentBuilder.SegmentPart part : segmentParts(ctx, tenantId, request)) {
            LeaveBalance balance = leaveBalanceRepository
                    .findForUpdate(tenantId, request.getEmployeeId(), typeId, part.year())
                    .orElse(null);
            if (balance == null) {
                // TS: nothing was reserved against a counter — no ledger row (BE-N10c).
                continue;
            }
            BigDecimal pending = balance.getPending() == null ? BigDecimal.ZERO : balance.getPending();
            var effect = BalanceEffects.releaseEffect(leaveAccrualService, tenantId, request.getEmployeeId(),
                    typeId, part, pending, request.getId(), ledgerType, ctx.actorEmail());
            balance.setPending(effect.release().nextPending());
            leaveBalanceRepository.save(balance);
            leaveLedgerEntryRepository.save(effect.ledgerEntry());
        }
    }

    private List<LeaveSegmentBuilder.SegmentPart> segmentParts(LeaveActorContext ctx, String tenantId, LeaveRequest request) {
        List<LeaveRequestSegment> segments = leaveRequestSegmentRepository
                .findByLeaveRequestIdOrderByYearAsc(request.getId());
        return LeaveSegmentBuilder.segmentParts(segments,
                () -> leaveAccrualService.leaveYearOf(
                        request.getStartDate(), ctx.leaveYearType(), ctx.leaveYearStartMonth()),
                request.getDays() == null ? BigDecimal.ZERO : request.getDays());
    }

    private BigDecimal carriedForwardAllowance(String tenantId, String employeeId, LeaveType leaveType, int year) {
        if (!Boolean.TRUE.equals(leaveType.getCarryForward())) {
            return BigDecimal.ZERO.setScale(2);
        }
        Set<Integer> years = new HashSet<>();
        for (int back = 1; back <= LeaveAccrualService.CARRY_FORWARD_MAX_YEARS_BACK; back++) {
            years.add(year - back);
        }
        Collection<Integer> yearParam = years;
        List<LeaveBalance> rows = leaveBalanceRepository
                .findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearInOrderByYearDesc(
                        tenantId, employeeId, leaveType.getId(), yearParam);
        List<CarryForwardChainRow> chain = BalanceEffects.chainRows(rows);
        // V16: subtract EXPIRED carry-forward written by the expiry job.
        Set<Integer> expiryYears = new HashSet<>(years);
        expiryYears.add(year);
        return leaveAccrualService.carriedForwardFromChain(
                chain, year, leaveType.getCarryForwardCap(), LeaveAccrualService.CARRY_FORWARD_MAX_YEARS_BACK,
                leaveAccrualService.expiredCarryForwardByYear(tenantId, employeeId, leaveType.getId(), expiryYears));
    }

    private LeaveRequest findRequest(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Leave request not found.");
        }
        return leaveRequestRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("Leave request not found."));
    }
}
