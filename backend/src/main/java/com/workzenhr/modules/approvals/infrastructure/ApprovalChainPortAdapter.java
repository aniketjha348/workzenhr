package com.workzenhr.modules.approvals.infrastructure;

import com.workzenhr.modules.approvals.application.ApprovalChainService;
import com.workzenhr.modules.approvals.application.ApprovalContext;
import com.workzenhr.modules.approvals.application.RecordStepDecisionInput;
import com.workzenhr.modules.approvals.application.RecordStepDecisionResult;
import com.workzenhr.modules.approvals.application.StartChainInput;
import com.workzenhr.modules.approvals.application.StartChainResult;
import com.workzenhr.modules.approvals.application.ApprovalDecisionAction;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import com.workzenhr.modules.approvals.infrastructure.ApprovalStepRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Approvals-owned adapter for {@link ApprovalChainPort}: exposes the chain
 * engine to request-owning modules without a business-to-business import.
 *
 * <p>Runs inside the caller's transaction (leave create/decide), so chain rows
 * and the business decision commit or roll back together. The engine enforces
 * step-level authorization; this adapter only translates.
 */
@Component
public class ApprovalChainPortAdapter implements ApprovalChainPort {

    private final ApprovalChainService approvalChainService;
    private final ApprovalStepRepository stepRepository;

    public ApprovalChainPortAdapter(ApprovalChainService approvalChainService,
                                    ApprovalStepRepository stepRepository) {
        this.approvalChainService = approvalChainService;
        this.stepRepository = stepRepository;
    }

    @Override
    @Transactional
    public StartResult start(StartRequest request) {
        if (request == null || request.tenantId() == null) {
            return new StartResult(false, null, null);
        }
        ApprovalModule module;
        try {
            module = ApprovalModule.valueOf(
                    request.module() == null ? "" : request.module().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            // Unknown module key (e.g. a module with no chain support yet):
            // behave exactly like "no workflow configured".
            return new StartResult(false, null, null);
        }
        StartChainResult result = approvalChainService.startApprovalChain(new StartChainInput(
                request.tenantId(),
                module,
                request.entityType(),
                request.entityId(),
                request.employeeId(),
                new ApprovalContext(request.days(), request.leaveTypeId(), request.departmentId(), null)));
        if (!result.started()) {
            return new StartResult(false, null, null);
        }
        ApprovalStep current = approvalChainService.currentStep(result.steps());
        return new StartResult(true,
                current == null ? null : current.getLevel(),
                current == null ? null : current.getLevel());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasChain(String tenantId, String entityType, String entityId) {
        if (tenantId == null || entityType == null || entityId == null) {
            return false;
        }
        return !stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                tenantId, entityType, entityId).isEmpty();
    }

    @Override
    @Transactional
    public DecisionResult decide(DecisionRequest request) {
        List<ApprovalStep> steps = stepRepository
                .findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                        request.tenantId(), request.entityType(), request.entityId());
        ApprovalStep current = approvalChainService.currentStep(steps);
        if (current == null) {
            return new DecisionResult(Outcome.NONE, null);
        }
        ApprovalDecisionAction action = "reject".equalsIgnoreCase(
                request.action() == null ? "" : request.action().trim())
                ? ApprovalDecisionAction.REJECT
                : ApprovalDecisionAction.APPROVE;
        // requesterUserId is not part of the port: the self-assignment guard is
        // enforced where the requester login is known (leave owns the request),
        // and the engine still enforces "only the current step's approver".
        RecordStepDecisionResult result = approvalChainService.recordStepDecision(
                new RecordStepDecisionInput(
                        request.tenantId(),
                        current.getId(),
                        request.actorUserId(),
                        request.actorEmail(),
                        request.actorRole(),
                        action,
                        request.note(),
                        null));
        ApprovalStep next = result.nextStep();
        Outcome outcome = switch (result.outcome()) {
            case APPROVED -> Outcome.APPROVED;
            case REJECTED -> Outcome.REJECTED;
            case CONTINUE -> Outcome.CONTINUE;
        };
        return new DecisionResult(outcome, next == null ? null : next.getLevel());
    }

    @Override
    @Transactional
    public void cancel(String tenantId, String entityType, String entityId) {
        List<ApprovalStep> steps = stepRepository
                .findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(tenantId, entityType, entityId);
        for (ApprovalStep step : steps) {
            if (step.getStatus() == ApprovalStepStatus.PENDING) {
                step.setStatus(ApprovalStepStatus.SKIPPED);
                stepRepository.save(step);
            }
        }
    }
}
