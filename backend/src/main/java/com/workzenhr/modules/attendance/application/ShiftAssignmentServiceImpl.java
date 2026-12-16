package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Effective-dated assignment writes (V13). The target shift must be live in
 * the tenant (same rule as the legacy assign endpoint). EMPLOYEE rows mirror
 * sourceId into employeeId (DB CHECK + composite FK); a missing employee then
 * fails the FK and is reported as "Employee not found." Group source ids are
 * polymorphic — no single-table FK can backstop them (see V13 header) — so
 * their existence is the caller's responsibility, isolated by RLS here.
 * Delete is a hard delete of the row (correcting a wrong assignment); the
 * audit trail of decisions sits on swap requests, which are never deleted.
 */
@Service
@Transactional(readOnly = true)
public class ShiftAssignmentServiceImpl implements ShiftAssignmentService {

    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftAssignmentResolver resolver;
    private final Clock clock;

    @Autowired
    public ShiftAssignmentServiceImpl(ShiftAssignmentRepository assignmentRepository,
                                      ShiftRepository shiftRepository,
                                      ShiftAssignmentResolver resolver,
                                      Clock clock) {
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
        this.resolver = resolver;
        this.clock = clock;
    }

    @Override
    @Transactional
    public EffectiveShiftAssignmentDTO createAssignment(
            ShiftActorContext context, EffectiveShiftAssignmentCreateRequest request) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        if (request.effectiveTo() != null && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new BusinessException("effectiveTo must not be before effectiveFrom.");
        }
        findLiveShiftOrThrow(tenantId, request.shiftId());

        LocalDateTime now = LocalDateTime.now(clock);
        ShiftAssignment row = new ShiftAssignment(
                tenantId, request.sourceType(), request.sourceId().trim(), request.shiftId(),
                request.effectiveFrom());
        row.setEffectiveTo(request.effectiveTo());
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        try {
            row = assignmentRepository.save(row);
        } catch (DataIntegrityViolationException ex) {
            if (request.sourceType() == ShiftAssignmentSourceType.EMPLOYEE) {
                throw new BusinessException("Employee not found.");
            }
            throw new BusinessException("Shift assignment target not found.");
        }
        return toDTO(row);
    }

    @Override
    public EffectiveShiftAssignmentListResponse listAssignments(
            ShiftActorContext context, EffectiveShiftAssignmentQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        int page = query.page() != null ? query.page() : 1;
        int pageSize = query.pageSize() != null ? query.pageSize() : 15;
        if (page < 1) {
            throw new BusinessException("page must be at least 1.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new BusinessException("pageSize must be between 1 and 100.");
        }
        Specification<ShiftAssignment> specification = (root, criteriaQuery, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(criteriaBuilder.equal(root.get("tenantId"), tenantId));
            if (query.sourceType() != null) {
                predicates.add(criteriaBuilder.equal(root.get("sourceType"), query.sourceType()));
            }
            if (query.sourceId() != null && !query.sourceId().isBlank()) {
                predicates.add(criteriaBuilder.equal(root.get("sourceId"), query.sourceId()));
            }
            if (query.shiftId() != null && !query.shiftId().isBlank()) {
                predicates.add(criteriaBuilder.equal(root.get("shiftId"), query.shiftId()));
            }
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
        Page<ShiftAssignment> result = assignmentRepository.findAll(
                specification,
                PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "effectiveFrom")));
        List<EffectiveShiftAssignmentDTO> rows = result.getContent().stream()
                .map(ShiftAssignmentServiceImpl::toDTO)
                .toList();
        return new EffectiveShiftAssignmentListResponse(rows, result.getTotalElements(), page, pageSize);
    }

    @Override
    @Transactional
    public boolean deleteAssignment(ShiftActorContext context, String id) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        ShiftAssignment row = assignmentRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("Shift assignment not found."));
        assignmentRepository.delete(row);
        return true;
    }

    @Override
    public ShiftResolutionDTO resolvePreview(
            ShiftActorContext context, EmployeeAssignmentContext employee, LocalDate date) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        LocalDate effectiveDate = date != null ? date
                : AttendanceShiftCalculator.businessToday(tenantId, clock);
        ShiftAssignmentResolver.Resolution resolution = resolver.resolve(tenantId, employee, effectiveDate);
        return new ShiftResolutionDTO(
                AttendanceShiftCalculator.toShiftDTO(resolution.shift(), null),
                resolution.source(),
                resolution.assignmentId());
    }

    static EffectiveShiftAssignmentDTO toDTO(ShiftAssignment row) {
        return new EffectiveShiftAssignmentDTO(
                row.getId(), row.getTenantId(), row.getEmployeeId(), row.getSourceType(), row.getSourceId(),
                row.getShiftId(), row.getEffectiveFrom(), row.getEffectiveTo(), row.getCreatedAt(),
                row.getUpdatedAt());
    }

    private Shift findLiveShiftOrThrow(String tenantId, String shiftId) {
        if (shiftId == null || shiftId.isBlank()) {
            throw new BusinessException("Shift not found.");
        }
        return shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull(shiftId, tenantId)
                .orElseThrow(() -> new BusinessException("Shift not found."));
    }
}
