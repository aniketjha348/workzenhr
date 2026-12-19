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
        if ("mine".equals(plan.scope())) {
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
        LeaveRequestValidator.requirePending(request);
        LeaveRequestValidator.requireRejectionReason(action, body.note());

        if ("cancel".equals(action)) {
            LeaveRequestValidator.requireRequesterCanCancel(ctx, request);
            request.setStatus("CANCELLED");
            request.setReviewedAt(Instant.now());
            leaveRequestRepository.save(request);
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
        request.setReviewerEmail(ctx.actorEmail());
        request.setReviewNote(body.note());
        request.setReviewedAt(now);

        if ("approve".equals(action)) {
            request.setStatus("APPROVED");
            leaveRequestRepository.save(request);
            approveBalanceMove(ctx, tenantId, request);
        } else {
            request.setStatus("REJECTED");
            leaveRequestRepository.save(request);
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
