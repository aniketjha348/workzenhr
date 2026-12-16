package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.attendance.domain.ShiftSwapRequest;
import com.workzenhr.modules.attendance.domain.ShiftSwapStatus;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftSwapRequestRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Swap lifecycle (V13):
 * <ul>
 *   <li>Create: session employee only; swap date must not be in the past; a
 *       target employee or a requested shift is required; self-swap refused;
 *       a requested shift must be live in the tenant; one PENDING request per
 *       (requester, date) is kept (second create for the same day refused).</li>
 *   <li>Decide approve: resolves both employees' shifts on the swap date via
 *       {@link ShiftAssignmentResolver} and writes single-day EMPLOYEE
 *       assignments exchanging them (or assigning the requested shift when no
 *       target employee is involved). Unresolvable either side refuses the
 *       approval honestly instead of half-applying. The status claim is the
 *       atomic PENDING-&gt;decided update, in the same transaction as the
 *       assignment writes.</li>
 *   <li>Decide reject: status + note only, no assignments.</li>
 * </ul>
 * Neither party may decide their own request (requester or target), mirroring
 * the correction self-review guard. List self-scopes to requests where the
 * caller is requester or target unless they hold
 * {@code attendance:manage_shifts} or {@code attendance:read_all}.
 */
@Service
@Transactional(readOnly = true)
public class ShiftSwapServiceImpl implements ShiftSwapService {

    private static final String MANAGE_SHIFTS_PERMISSION = "attendance:manage_shifts";
    private static final String READ_ALL_PERMISSION = "attendance:read_all";

    private final ShiftSwapRequestRepository swapRepository;
    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftAssignmentResolver resolver;
    private final Clock clock;
    /** Optional org-context hook; null in the legacy 5-arg construction (employee-only contexts). */
    private final ObjectProvider<EmployeeShiftContextPort> shiftContext;

    @Autowired
    public ShiftSwapServiceImpl(ShiftSwapRequestRepository swapRepository,
                                ShiftAssignmentRepository assignmentRepository,
                                ShiftRepository shiftRepository,
                                ShiftAssignmentResolver resolver,
                                Clock clock,
                                ObjectProvider<EmployeeShiftContextPort> shiftContext) {
        this.swapRepository = swapRepository;
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
        this.resolver = resolver;
        this.clock = clock;
        this.shiftContext = shiftContext;
    }

    /** Legacy construction without the shift-context port: employee-only resolver contexts. */
    public ShiftSwapServiceImpl(ShiftSwapRequestRepository swapRepository,
                                ShiftAssignmentRepository assignmentRepository,
                                ShiftRepository shiftRepository,
                                ShiftAssignmentResolver resolver,
                                Clock clock) {
        this(swapRepository, assignmentRepository, shiftRepository, resolver, clock, null);
    }

    @Override
    @Transactional
    public ShiftSwapDTO createSwap(SwapActorContext context, ShiftSwapCreateRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        String requesterId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());
        String targetEmployeeId = blankToNull(request.targetEmployeeId());
        String requestedShiftId = blankToNull(request.requestedShiftId());

        if (request.swapDate() == null) {
            throw new BusinessException("swapDate is required.");
        }
        if (request.swapDate().isBefore(AttendanceShiftCalculator.businessToday(tenantId, clock))) {
            throw new BusinessException("Swap date cannot be in the past.");
        }
        if (targetEmployeeId == null && requestedShiftId == null) {
            throw new BusinessException("A target employee or a requested shift is required.");
        }
        if (requesterId.equals(targetEmployeeId)) {
            throw new BusinessException("You cannot swap a shift with yourself.");
        }
        if (requestedShiftId != null) {
            findLiveShiftOrThrow(tenantId, requestedShiftId);
        }
        if (swapRepository.existsByTenantIdAndRequesterEmployeeIdAndSwapDateAndStatus(
                tenantId, requesterId, request.swapDate(), ShiftSwapStatus.PENDING)) {
            throw new BusinessException("You already have a pending swap request for this date.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        ShiftSwapRequest swap = new ShiftSwapRequest(tenantId, requesterId, request.swapDate());
        swap.setTargetEmployeeId(targetEmployeeId);
        swap.setRequestedShiftId(requestedShiftId);
        swap.setReason(request.reason());
        swap.setStatus(ShiftSwapStatus.PENDING);
        swap.setCreatedAt(now);
        swap.setUpdatedAt(now);
        try {
            swap = swapRepository.save(swap);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("Swap target employee not found.");
        }
        return toDTO(swap);
    }

    @Override
    @Transactional
    public ShiftSwapDTO decideSwap(SwapActorContext context, String id, ShiftSwapDecideRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        ShiftSwapRequest swap = swapRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("Shift swap request not found."));
        if (swap.getStatus() != ShiftSwapStatus.PENDING) {
            throw new BusinessException("This swap request has already been decided.");
        }
        if (context.employeeId() != null
                && (context.employeeId().equals(swap.getRequesterEmployeeId())
                        || context.employeeId().equals(swap.getTargetEmployeeId()))) {
            throw new BusinessException("You cannot decide your own shift swap request.");
        }
        boolean approve;
        if ("approve".equals(request.action())) {
            approve = true;
        } else if ("reject".equals(request.action())) {
            approve = false;
        } else {
            throw new BusinessException("action must be approve or reject.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (approve) {
            applyApproval(tenantId, swap, now);
        }
        int claimed = swapRepository.claimDecide(
                swap.getId(), tenantId, ShiftSwapStatus.PENDING,
                approve ? ShiftSwapStatus.APPROVED : ShiftSwapStatus.REJECTED,
                context.actorEmail(), request.note(), now, now);
        if (claimed != 1) {
            throw new BusinessException("This swap request has already been decided.");
        }
        ShiftSwapRequest updated = swapRepository.findByIdAndTenantId(swap.getId(), tenantId)
                .orElseThrow(() -> new BusinessException("Shift swap request not found."));
        return toDTO(updated);
    }

    @Override
    public ShiftSwapListResponse listSwaps(SwapActorContext context, ShiftSwapQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        int page = query.page() != null ? query.page() : 1;
        int pageSize = query.pageSize() != null ? query.pageSize() : 15;
        if (page < 1) {
            throw new BusinessException("page must be at least 1.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new BusinessException("pageSize must be between 1 and 100.");
        }
        boolean seesAll = context.permissions() != null
                && (context.permissions().contains(MANAGE_SHIFTS_PERMISSION)
                        || context.permissions().contains(READ_ALL_PERMISSION));
        // Self-scope sentinel: a caller without an employee profile matches nothing.
        String employeeFilter = seesAll ? null : (context.employeeId() != null ? context.employeeId() : "none");

        Specification<ShiftSwapRequest> specification = (root, criteriaQuery, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(criteriaBuilder.equal(root.get("tenantId"), tenantId));
            if (employeeFilter != null) {
                predicates.add(criteriaBuilder.or(
                        criteriaBuilder.equal(root.get("requesterEmployeeId"), employeeFilter),
                        criteriaBuilder.equal(root.get("targetEmployeeId"), employeeFilter)));
            }
            if (query.status() != null) {
                predicates.add(criteriaBuilder.equal(root.get("status"), query.status()));
            }
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
        Page<ShiftSwapRequest> result = swapRepository.findAll(
                specification,
                PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt")));
        List<ShiftSwapDTO> rows = result.getContent().stream().map(ShiftSwapServiceImpl::toDTO).toList();
        return new ShiftSwapListResponse(rows, result.getTotalElements(), page, pageSize);
    }

    /**
     * Materialises the approved swap as single-day EMPLOYEE assignments.
     * Runs before the status claim in the same transaction: any refusal
     * (unresolvable shift on either side) rolls back everything.
     */
    private void applyApproval(String tenantId, ShiftSwapRequest swap, LocalDateTime now) {
        Shift requesterShift = resolver.resolveShift(tenantId,
                assignmentContextFor(tenantId, swap.getRequesterEmployeeId()), swap.getSwapDate());
        String requesterNewShiftId;
        String targetNewShiftId = null;
        if (swap.getTargetEmployeeId() != null) {
            Shift targetShift = resolver.resolveShift(tenantId,
                    assignmentContextFor(tenantId, swap.getTargetEmployeeId()), swap.getSwapDate());
            if (swap.getRequestedShiftId() != null) {
                requesterNewShiftId = swap.getRequestedShiftId();
            } else {
                requesterNewShiftId = liveShiftId(targetShift);
            }
            targetNewShiftId = liveShiftId(requesterShift);
            if (requesterNewShiftId == null || targetNewShiftId == null) {
                throw new BusinessException(
                        "Cannot resolve both employees' shifts for " + swap.getSwapDate()
                                + "; a tenant default or assigned shift is required on both sides.");
            }
        } else {
            // Requested-shift-only change: create-check guarantees requestedShiftId present.
            requesterNewShiftId = swap.getRequestedShiftId();
            findLiveShiftOrThrow(tenantId, requesterNewShiftId);
        }
        createSingleDayAssignment(tenantId, swap.getRequesterEmployeeId(), requesterNewShiftId, swap.getSwapDate(), now);
        if (swap.getTargetEmployeeId() != null) {
            createSingleDayAssignment(tenantId, swap.getTargetEmployeeId(), targetNewShiftId, swap.getSwapDate(), now);
        }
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

    private void createSingleDayAssignment(
            String tenantId, String employeeId, String shiftId, LocalDate date, LocalDateTime now) {
        ShiftAssignment row = new ShiftAssignment(
                tenantId, ShiftAssignmentSourceType.EMPLOYEE, employeeId, shiftId, date);
        row.setEffectiveTo(date);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        assignmentRepository.save(row);
    }

    private static String liveShiftId(Shift shift) {
        // The static fallback shift has no id: it is not a persistable assignment target.
        return shift == null || shift.getId() == null ? null : shift.getId();
    }

    private Shift findLiveShiftOrThrow(String tenantId, String shiftId) {
        return shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull(shiftId, tenantId)
                .orElseThrow(() -> new BusinessException("Shift not found."));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static ShiftSwapDTO toDTO(ShiftSwapRequest swap) {
        return new ShiftSwapDTO(
                swap.getId(), swap.getTenantId(), swap.getRequesterEmployeeId(), swap.getTargetEmployeeId(),
                swap.getRequestedShiftId(), swap.getSwapDate(), swap.getReason(), swap.getStatus(),
                swap.getApproverEmail(), swap.getReviewNote(), swap.getDecidedAt(), swap.getCreatedAt(),
                swap.getUpdatedAt());
    }
}
