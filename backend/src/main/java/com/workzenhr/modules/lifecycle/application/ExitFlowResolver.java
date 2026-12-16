package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.ExitFlowConfig;
import com.workzenhr.modules.lifecycle.infrastructure.ExitFlowConfigRepository;
import java.util.List;

/**
 * Exit-flow resolution, extracted from {@code ExitServiceImpl} (mechanical
 * move, no behaviour change): an explicit flowId must exist, be active and
 * match the exit type (honest refusals, never a silent fallback); without
 * one, the single active flow for the type (if any) is auto-resolved. Plain
 * helper (not a Spring bean, no transaction demarcation of its own) called
 * from the facade's {@code @Transactional} initiate.
 */
final class ExitFlowResolver {

    private final ExitFlowConfigRepository exitFlowRepository;

    ExitFlowResolver(ExitFlowConfigRepository exitFlowRepository) {
        this.exitFlowRepository = exitFlowRepository;
    }

    ExitFlowConfig resolve(String tenantId, String exitType, String flowId) {
        if (flowId != null && !flowId.isBlank()) {
            if (exitFlowRepository == null) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Exit flows are not configured in this deployment; omit flowId.");
            }
            ExitFlowConfig flow = exitFlowRepository.findByIdAndTenantIdAndDeletedAtIsNull(flowId, tenantId)
                    .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Exit flow not found."));
            if (!Boolean.TRUE.equals(flow.getIsActive())) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Exit flow '" + flow.getName() + "' is not active.");
            }
            if (!exitType.equals(flow.getExitType())) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Exit flow '" + flow.getName() + "' is for " + flow.getExitType()
                                + ", not " + exitType + ".");
            }
            return flow;
        }
        if (exitFlowRepository == null) {
            return null;
        }
        List<ExitFlowConfig> actives = exitFlowRepository
                .findByTenantIdAndExitTypeAndIsActiveTrueAndDeletedAtIsNull(tenantId, exitType);
        return actives != null && !actives.isEmpty() ? actives.get(0) : null;
    }

    /** TS {@code EXIT_TYPE_LABELS}; unknown types fall back to the raw code. */
    static String exitTypeLabel(String type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case "RESIGNATION" -> "Resignation";
            case "TERMINATION" -> "Termination";
            case "DECEASED" -> "Deceased";
            case "RETIREMENT" -> "Retirement";
            case "CONTRACT_END" -> "Contract end";
            case "ABSCONDING" -> "Absconding";
            case "LAYOFF" -> "Layoff";
            default -> type;
        };
    }
}
