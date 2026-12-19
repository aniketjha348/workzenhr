package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Implementation of {@link LeaveTypeService} — port of TS
 * {@code services/leave-type.service.server.ts}.
 *
 * <p>Rules mirrored: tenant taken ONLY from the actor context; list =
 * non-deleted types of the tenant ordered by name; create applies the TS
 * defaults ({@code annualQuota 12, isPaid true, requiresApproval true,
 * carryForward false, carryForwardCap null, accrualModel UPFRONT,
 * accrualAmount 0, accrualCeiling null, colorKey "emerald"}) to absent fields;
 * patch applies only present (non-null) fields — a Java record cannot
 * distinguish absent from explicit JSON null, so null-clearable fields
 * ({@code code, carryForwardCap, accrualCeiling, description}) are NOT cleared
 * by a null patch value (documented limitation, see {@code PatchLeaveTypeRequest});
 * delete is soft ({@code deletedAt}) and blocked while any leave request uses
 * the type (TS 409 LEAVE_TYPE_IN_USE → {@link BusinessException}).
 * Duplicate type name within the tenant is rejected on create and on rename
 * (mirrors the {@code @@unique([tenantId, name])} constraint).
 *
 * <p>Tenant audit writes (TS {@code leave.type.*}) and route permission /
 * maintenance / feature gates are cross-module (auth/audit foundation) and are
 * deferred — not faked here.
 */
@Service
public class LeaveTypeServiceImpl implements LeaveTypeService {

    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveRequestRepository leaveRequestRepository;

    public LeaveTypeServiceImpl(LeaveTypeRepository leaveTypeRepository,
                                LeaveRequestRepository leaveRequestRepository) {
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public LeaveTypeListResponse listLeaveTypes(LeaveActorContext ctx) {
        String tenantId = requireTenant(ctx);
        List<LeaveType> rows = leaveTypeRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        List<LeaveTypeDTO> dtos = new ArrayList<>();
        if (rows != null) {
            for (LeaveType row : rows) {
                if (row != null) {
                    dtos.add(toDTO(row));
                }
            }
        }
        return new LeaveTypeListResponse(dtos);
    }

    @Override
    @Transactional
    public LeaveTypeResponse createLeaveType(LeaveActorContext ctx, CreateLeaveTypeRequest body) {
        String tenantId = requireTenant(ctx);
        if (body == null || body.name() == null || body.name().isBlank()) {
            throw new BusinessException("Leave type name is required.");
        }
        String name = body.name().trim();
        if (leaveTypeRepository.findByTenantIdAndName(tenantId, name).isPresent()) {
            throw new BusinessException("A leave type with this name already exists.");
        }

        LeaveType entity = new LeaveType();
        entity.setTenantId(tenantId);
        entity.setName(name);
        entity.setCode(body.code());
        entity.setAnnualQuota(body.annualQuota() != null ? body.annualQuota() : 12);
        entity.setIsPaid(body.isPaid() != null ? body.isPaid() : Boolean.TRUE);
        entity.setRequiresApproval(body.requiresApproval() != null ? body.requiresApproval() : Boolean.TRUE);
        entity.setCarryForward(body.carryForward() != null ? body.carryForward() : Boolean.FALSE);
        entity.setCarryForwardCap(body.carryForwardCap());
        entity.setAccrualModel(body.accrualModel() != null ? body.accrualModel() : "UPFRONT");
        entity.setAccrualAmount(body.accrualAmount() != null ? body.accrualAmount() : BigDecimal.ZERO);
        entity.setAccrualCeiling(body.accrualCeiling());
        entity.setColorKey(body.colorKey() != null ? body.colorKey() : "emerald");
        entity.setDescription(body.description());
        // V16 policy layer: eligibility is parse/validate -> canonical JSON
        // (invalid -> BusinessException 400); other fields default to the
        // pre-V16 behaviour (NONE / not encashable / no negative balance).
        entity.setEligibilityJson(LeaveEligibilityPolicy.parse(body.eligibilityJson()).toCanonicalJson());
        entity.setSandwichPolicy(normalizeSandwichPolicy(body.sandwichPolicy()));
        entity.setSandwichMaxDays(body.sandwichMaxDays());
        entity.setEncashmentEligible(body.encashmentEligible() != null ? body.encashmentEligible() : Boolean.FALSE);
        entity.setEncashmentMinBalanceDays(body.encashmentMinBalanceDays());
        entity.setEncashmentMaxDays(body.encashmentMaxDays());
        entity.setCarryForwardExpiryMonths(body.carryForwardExpiryMonths());
        entity.setAllowNegativeBalance(body.allowNegativeBalance() != null ? body.allowNegativeBalance() : Boolean.FALSE);
        entity.setFutureAccrualAdjust(body.futureAccrualAdjust() != null ? body.futureAccrualAdjust() : Boolean.FALSE);
        entity.setDocumentRequiredAfterDays(body.documentRequiredAfterDays());

        LeaveType saved = leaveTypeRepository.save(entity);
        return new LeaveTypeResponse(toDTO(saved != null ? saved : entity));
    }

    @Override
    @Transactional
    public LeaveTypeResponse patchLeaveType(LeaveActorContext ctx, String id, PatchLeaveTypeRequest body) {
        String tenantId = requireTenant(ctx);
        LeaveType existing = findActive(id, tenantId);
        if (body != null) {
            if (body.name() != null) {
                String newName = body.name().trim();
                if (!newName.equals(existing.getName())) {
                    Optional<LeaveType> clash = leaveTypeRepository.findByTenantIdAndName(tenantId, newName);
                    if (clash.isPresent() && !clash.get().getId().equals(existing.getId())) {
                        throw new BusinessException("A leave type with this name already exists.");
                    }
                }
                existing.setName(newName);
            }
            if (body.code() != null) {
                existing.setCode(body.code());
            }
            if (body.annualQuota() != null) {
                existing.setAnnualQuota(body.annualQuota());
            }
            if (body.isPaid() != null) {
                existing.setIsPaid(body.isPaid());
            }
            if (body.requiresApproval() != null) {
                existing.setRequiresApproval(body.requiresApproval());
            }
            if (body.carryForward() != null) {
                existing.setCarryForward(body.carryForward());
            }
            if (body.carryForwardCap() != null) {
                existing.setCarryForwardCap(body.carryForwardCap());
            }
            if (body.accrualModel() != null) {
                existing.setAccrualModel(body.accrualModel());
            }
            if (body.accrualAmount() != null) {
                existing.setAccrualAmount(body.accrualAmount());
            }
            if (body.accrualCeiling() != null) {
                existing.setAccrualCeiling(body.accrualCeiling());
            }
            if (body.colorKey() != null) {
                existing.setColorKey(body.colorKey());
            }
            if (body.description() != null) {
                existing.setDescription(body.description());
            }
            if (body.eligibilityJson() != null) {
                // Blank clears the restriction (stored null = unrestricted).
                existing.setEligibilityJson(LeaveEligibilityPolicy.parse(body.eligibilityJson()).toCanonicalJson());
            }
            if (body.sandwichPolicy() != null) {
                existing.setSandwichPolicy(normalizeSandwichPolicy(body.sandwichPolicy()));
            }
            if (body.sandwichMaxDays() != null) {
                existing.setSandwichMaxDays(body.sandwichMaxDays());
            }
            if (body.encashmentEligible() != null) {
                existing.setEncashmentEligible(body.encashmentEligible());
            }
            if (body.encashmentMinBalanceDays() != null) {
                existing.setEncashmentMinBalanceDays(body.encashmentMinBalanceDays());
            }
            if (body.encashmentMaxDays() != null) {
                existing.setEncashmentMaxDays(body.encashmentMaxDays());
            }
            if (body.carryForwardExpiryMonths() != null) {
                existing.setCarryForwardExpiryMonths(body.carryForwardExpiryMonths());
            }
            if (body.allowNegativeBalance() != null) {
                existing.setAllowNegativeBalance(body.allowNegativeBalance());
            }
            if (body.futureAccrualAdjust() != null) {
                existing.setFutureAccrualAdjust(body.futureAccrualAdjust());
            }
            if (body.documentRequiredAfterDays() != null) {
                existing.setDocumentRequiredAfterDays(body.documentRequiredAfterDays());
            }
        }
        LeaveType saved = leaveTypeRepository.save(existing);
        return new LeaveTypeResponse(toDTO(saved != null ? saved : existing));
    }

    @Override
    @Transactional
    public DeleteLeaveTypeResponse deleteLeaveType(LeaveActorContext ctx, String id) {
        String tenantId = requireTenant(ctx);
        LeaveType existing = findActive(id, tenantId);
        long inUse = leaveRequestRepository.countByTenantIdAndLeaveTypeId(tenantId, existing.getId());
        if (inUse > 0) {
            throw new BusinessException("This leave type has existing requests and cannot be deleted.");
        }
        existing.setDeletedAt(Instant.now());
        leaveTypeRepository.save(existing);
        return new DeleteLeaveTypeResponse(true);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private LeaveType findActive(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Leave type not found.");
        }
        return leaveTypeRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Leave type not found."));
    }

    static String requireTenant(LeaveActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException("Tenant context is required.");
        }
        return ctx.tenantId();
    }

    static LeaveTypeDTO toDTO(LeaveType t) {
        return new LeaveTypeDTO(
                t.getId(),
                t.getTenantId(),
                t.getName(),
                t.getCode(),
                t.getAnnualQuota(),
                t.getIsPaid(),
                t.getRequiresApproval(),
                t.getCarryForward(),
                t.getCarryForwardCap(),
                t.getAccrualModel(),
                t.getAccrualAmount(),
                t.getAccrualCeiling(),
                t.getColorKey(),
                t.getDescription(),
                t.getCreatedAt(),
                t.getUpdatedAt(),
                t.getDeletedAt(),
                t.getEligibilityJson(),
                t.getSandwichPolicy() == null ? "NONE" : t.getSandwichPolicy(),
                t.getSandwichMaxDays(),
                t.getEncashmentEligible(),
                t.getEncashmentMinBalanceDays(),
                t.getEncashmentMaxDays(),
                t.getCarryForwardExpiryMonths(),
                t.getAllowNegativeBalance(),
                t.getFutureAccrualAdjust(),
                t.getDocumentRequiredAfterDays());
    }

    /** NONE | INCLUDE_WEEKENDS | INCLUDE_HOLIDAYS | INCLUDE_BOTH; null = NONE. Invalid -> 400. */
    static String normalizeSandwichPolicy(String policy) {
        if (policy == null || policy.isBlank()) {
            return "NONE";
        }
        String normalized = policy.trim().toUpperCase();
        return switch (normalized) {
            case "NONE", "INCLUDE_WEEKENDS", "INCLUDE_HOLIDAYS", "INCLUDE_BOTH" -> normalized;
            default -> throw new BusinessException(
                    "sandwichPolicy must be one of NONE, INCLUDE_WEEKENDS, INCLUDE_HOLIDAYS, INCLUDE_BOTH.");
        };
    }
}
