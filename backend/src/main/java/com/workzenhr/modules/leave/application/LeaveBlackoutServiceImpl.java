package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBlackout;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBlackoutRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * V16 blackout administration. Tenant always from the actor context.
 * Validation mirrors leave style: BusinessException (HTTP 400) for unreal
 * or reversed ranges and blank reasons; a referenced leave type must exist
 * (non-deleted) in the tenant. Overlapping blackouts are allowed (different
 * types/reasons may legitimately coincide).
 */
@Service
public class LeaveBlackoutServiceImpl implements LeaveBlackoutService {

    private final LeaveBlackoutRepository blackoutRepository;
    private final LeaveTypeRepository leaveTypeRepository;

    public LeaveBlackoutServiceImpl(LeaveBlackoutRepository blackoutRepository,
                                    LeaveTypeRepository leaveTypeRepository) {
        this.blackoutRepository = blackoutRepository;
        this.leaveTypeRepository = leaveTypeRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LeaveBlackoutDTO> listBlackouts(LeaveActorContext ctx) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        List<LeaveBlackout> rows = blackoutRepository.findByTenantIdOrderByDateFromAsc(tenantId);
        List<LeaveBlackoutDTO> out = new ArrayList<>();
        if (rows != null) {
            for (LeaveBlackout row : rows) {
                if (row != null) {
                    out.add(toDTO(row));
                }
            }
        }
        return out;
    }

    @Override
    @Transactional
    public LeaveBlackoutDTO createBlackout(LeaveActorContext ctx, CreateLeaveBlackoutRequest body) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        if (body == null) {
            throw new BusinessException("Blackout dates are required.");
        }
        validateRange(body.dateFrom(), body.dateTo());
        String reason = requireReason(body.reason());
        LeaveBlackout entity = new LeaveBlackout();
        entity.setTenantId(tenantId);
        entity.setLeaveType(resolveType(body.leaveTypeId(), tenantId));
        entity.setDateFrom(body.dateFrom().trim());
        entity.setDateTo(body.dateTo().trim());
        entity.setReason(reason);
        LeaveBlackout saved = blackoutRepository.save(entity);
        return toDTO(saved != null ? saved : entity);
    }

    @Override
    @Transactional
    public LeaveBlackoutDTO patchBlackout(LeaveActorContext ctx, String id, PatchLeaveBlackoutRequest body) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        LeaveBlackout existing = findBlackout(id, tenantId);
        if (body != null) {
            if (body.leaveTypeId() != null) {
                // Blank clears the restriction (all types), per patch DTO docs.
                existing.setLeaveType(body.leaveTypeId().isBlank()
                        ? null : resolveType(body.leaveTypeId(), tenantId));
                if (body.leaveTypeId().isBlank()) {
                    existing.setLeaveTypeId(null);
                }
            }
            String from = body.dateFrom() != null ? body.dateFrom() : existing.getDateFrom();
            String to = body.dateTo() != null ? body.dateTo() : existing.getDateTo();
            if (body.dateFrom() != null || body.dateTo() != null) {
                validateRange(from, to);
                existing.setDateFrom(from.trim());
                existing.setDateTo(to.trim());
            }
            if (body.reason() != null) {
                existing.setReason(requireReason(body.reason()));
            }
        }
        LeaveBlackout saved = blackoutRepository.save(existing);
        return toDTO(saved != null ? saved : existing);
    }

    @Override
    @Transactional
    public DeleteLeaveTypeResponse deleteBlackout(LeaveActorContext ctx, String id) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        LeaveBlackout existing = findBlackout(id, tenantId);
        blackoutRepository.delete(existing);
        return new DeleteLeaveTypeResponse(true);
    }

    // ------------------------------------------------------------------

    private LeaveBlackout findBlackout(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Blackout not found.");
        }
        return blackoutRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("Blackout not found."));
    }

    private LeaveType resolveType(String leaveTypeId, String tenantId) {
        if (leaveTypeId == null || leaveTypeId.isBlank()) {
            return null;
        }
        return leaveTypeRepository.findByIdAndTenantIdAndDeletedAtIsNull(leaveTypeId.trim(), tenantId)
                .orElseThrow(() -> new BusinessException("Leave type not found."));
    }

    static void validateRange(String dateFrom, String dateTo) {
        LocalDate from = LeaveEligibilityPolicy.parseDateOrNull(dateFrom == null ? null : dateFrom.trim());
        LocalDate to = LeaveEligibilityPolicy.parseDateOrNull(dateTo == null ? null : dateTo.trim());
        if (from == null || to == null || from.isAfter(to)) {
            throw new BusinessException("dateFrom and dateTo must be real YYYY-MM-DD dates, dateFrom not after dateTo.");
        }
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException("Blackout reason is required.");
        }
        String trimmed = reason.trim();
        if (trimmed.length() > 300) {
            throw new BusinessException("Blackout reason must be at most 300 characters.");
        }
        return trimmed;
    }

    static LeaveBlackoutDTO toDTO(LeaveBlackout b) {
        return new LeaveBlackoutDTO(
                b.getId(), b.getTenantId(), b.getLeaveTypeId(),
                b.getDateFrom(), b.getDateTo(), b.getReason(),
                b.getCreatedAt(), b.getUpdatedAt());
    }
}
