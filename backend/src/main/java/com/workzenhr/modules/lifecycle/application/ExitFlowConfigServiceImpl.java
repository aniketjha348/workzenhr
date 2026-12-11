package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.ExitFlowConfig;
import com.workzenhr.modules.lifecycle.infrastructure.ExitFlowConfigRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exit-flow config CRUD (V14). Single-active rule: at most one active flow
 * per (tenant, exitType) — activating deactivates the incumbent. Steps are
 * stored verbatim as a JSON array string and lightly validated (must look
 * like a JSON array); step parsing at seeding time lives in
 * {@code ExitServiceImpl.parseClearanceSteps}.
 */
@Service
public class ExitFlowConfigServiceImpl implements ExitFlowConfigService {

    static final Set<String> EXIT_TYPES =
            Set.of("RESIGNATION", "TERMINATION", "DECEASED", "RETIREMENT", "CONTRACT_END");

    private final ExitFlowConfigRepository flowRepository;

    public ExitFlowConfigServiceImpl(ExitFlowConfigRepository flowRepository) {
        this.flowRepository = flowRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public ExitFlowConfigListResponseDto listFlows(LifecycleActorContext ctx) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        List<ExitFlowConfig> rows = flowRepository.findByTenantIdAndDeletedAtIsNullOrderByExitTypeAscNameAsc(tenantId);
        List<ExitFlowConfigDto> dtos = new ArrayList<>();
        if (rows != null) {
            for (ExitFlowConfig row : rows) {
                if (row != null) {
                    dtos.add(toDTO(row));
                }
            }
        }
        return new ExitFlowConfigListResponseDto(dtos);
    }

    @Override
    @Transactional
    public ExitFlowConfigResponseDto createFlow(LifecycleActorContext ctx, ExitFlowConfigCreateRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        if (body == null || body.name() == null || body.name().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Flow name is required.");
        }
        String exitType = body.exitType();
        if (exitType == null || !EXIT_TYPES.contains(exitType)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Exit type must be one of RESIGNATION, TERMINATION, DECEASED, RETIREMENT, CONTRACT_END.");
        }
        validateSteps(body.clearanceSteps());
        boolean active = body.isActive() == null || Boolean.TRUE.equals(body.isActive());
        ExitFlowConfig entity = new ExitFlowConfig();
        entity.setTenantId(tenantId);
        entity.setExitType(exitType);
        entity.setName(body.name().trim());
        entity.setClearanceSteps(body.clearanceSteps());
        entity.setIsActive(active);
        entity.setCreatedBy(ctx.actorEmail());
        ExitFlowConfig saved = flowRepository.save(entity);
        ExitFlowConfig persisted = saved != null ? saved : entity;
        if (active) {
            deactivateOtherActives(tenantId, exitType, persisted.getId());
        }
        return new ExitFlowConfigResponseDto(toDTO(persisted));
    }

    @Override
    @Transactional
    public ExitFlowConfigResponseDto patchFlow(LifecycleActorContext ctx, String id,
                                               ExitFlowConfigPatchRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        ExitFlowConfig existing = findActive(id, tenantId);
        if (body != null) {
            if (body.exitType() != null) {
                if (!EXIT_TYPES.contains(body.exitType())) {
                    throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                            "Exit type must be one of RESIGNATION, TERMINATION, DECEASED, RETIREMENT, CONTRACT_END.");
                }
                existing.setExitType(body.exitType());
            }
            if (body.name() != null) {
                existing.setName(body.name());
            }
            if (body.clearanceSteps() != null) {
                validateSteps(body.clearanceSteps());
                existing.setClearanceSteps(body.clearanceSteps());
            }
            if (body.isActive() != null) {
                existing.setIsActive(body.isActive());
            }
        }
        ExitFlowConfig saved = flowRepository.save(existing);
        ExitFlowConfig persisted = saved != null ? saved : existing;
        if (Boolean.TRUE.equals(persisted.getIsActive())) {
            deactivateOtherActives(tenantId, persisted.getExitType(), persisted.getId());
        }
        return new ExitFlowConfigResponseDto(toDTO(persisted));
    }

    @Override
    @Transactional
    public OkDto deleteFlow(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        ExitFlowConfig existing = findActive(id, tenantId);
        existing.setDeletedAt(Instant.now());
        flowRepository.save(existing);
        return new OkDto(true);
    }

    private void deactivateOtherActives(String tenantId, String exitType, String keepId) {
        List<ExitFlowConfig> actives = flowRepository
                .findByTenantIdAndExitTypeAndIsActiveTrueAndDeletedAtIsNull(tenantId, exitType);
        if (actives == null) {
            return;
        }
        for (ExitFlowConfig other : actives) {
            if (other != null && !other.getId().equals(keepId)) {
                other.setIsActive(false);
                flowRepository.save(other);
            }
        }
    }

    private static void validateSteps(String steps) {
        if (steps == null || steps.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Clearance steps are required (a JSON array string).");
        }
        String trimmed = steps.trim();
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Clearance steps must be a JSON array string.");
        }
    }

    private ExitFlowConfig findActive(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Exit flow not found.");
        }
        return flowRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Exit flow not found."));
    }

    static ExitFlowConfigDto toDTO(ExitFlowConfig f) {
        return new ExitFlowConfigDto(f.getId(), f.getExitType(), f.getName(), f.getClearanceSteps(),
                f.getIsActive(), f.getCreatedBy(), f.getCreatedAt(), f.getUpdatedAt());
    }
}
