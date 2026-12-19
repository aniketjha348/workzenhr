package com.workzenhr.modules.approvals.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.domain.ApprovalWorkflow;
import com.workzenhr.modules.approvals.domain.ApproverType;
import com.workzenhr.modules.approvals.infrastructure.ApprovalWorkflowRepository;
import com.workzenhr.modules.approvals.infrastructure.ApprovalsDirectoryReadModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link ApprovalWorkflowService} — port of TS
 * {@code approval-workflow.server.ts} + {@code -validation} + {@code -notify}
 * + {@code -guards} helpers that act on workflow definitions.
 *
 * <p>Rules mirrored: only {@code LEAVE} workflows may be created until other
 * modules consume chains (422); levels are normalised (max 5, ROLE needs a
 * role, USER needs an existing user, MANAGER depth clamped 1..5), criteria
 * ranges are checked ({@code minDays <= maxDays}, {@code minAmount <=
 * maxAmount}), referenced leave types/departments must exist, and deletes are
 * soft deletes. Borrowed directory data comes from
 * {@link ApprovalsDirectoryReadModel} (SQL), never a cross-module import.
 *
 * <p>Deferred (documented, not faked): tenant audit writes
 * ({@code approval.workflow.*}) and email/notification fan-out — both need
 * owners that do not exist yet; the actor email/role parameters are kept for
 * that wiring.
 */
@Service
@Transactional(readOnly = true)
public class ApprovalWorkflowServiceImpl implements ApprovalWorkflowService {

    /**
     * Modules whose routes start chains and finalise on the engine's answer.
     * Keep in step with {@code WIRED_APPROVAL_MODULES} in the frontend
     * {@code approval-chain.ts}; configuring a workflow for any other module
     * would never fire.
     */
    private static final java.util.Set<ApprovalModule> WIRED_MODULES =
            java.util.EnumSet.of(ApprovalModule.LEAVE, ApprovalModule.EXPENSE,
                    ApprovalModule.ATTENDANCE_CORRECTION, ApprovalModule.WFH,
                    ApprovalModule.EMPLOYEE_PROFILE);

    private static final int MAX_LEVELS = 5;
    private static final List<ModuleOption> ROLE_OPTIONS = List.of(
            new ModuleOption("TENANT_ADMIN", "Tenant Admin"),
            new ModuleOption("HR", "HR"),
            new ModuleOption("MANAGER", "Manager"),
            new ModuleOption("EMPLOYEE", "Employee"));
    private static final Map<ApprovalModule, String> MODULE_LABELS = Map.of(
            ApprovalModule.LEAVE, ApprovalModuleLabels.of(ApprovalModule.LEAVE),
            ApprovalModule.WFH, ApprovalModuleLabels.of(ApprovalModule.WFH),
            ApprovalModule.ATTENDANCE_CORRECTION, ApprovalModuleLabels.of(ApprovalModule.ATTENDANCE_CORRECTION),
            ApprovalModule.EXPENSE, ApprovalModuleLabels.of(ApprovalModule.EXPENSE),
            ApprovalModule.LETTER, ApprovalModuleLabels.of(ApprovalModule.LETTER),
            ApprovalModule.EXIT, ApprovalModuleLabels.of(ApprovalModule.EXIT),
            ApprovalModule.EMPLOYEE_PROFILE, ApprovalModuleLabels.of(ApprovalModule.EMPLOYEE_PROFILE));

    private final ApprovalWorkflowRepository workflowRepository;
    private final ApprovalsDirectoryReadModel directory;
    private final ObjectMapper objectMapper;

    public ApprovalWorkflowServiceImpl(ApprovalWorkflowRepository workflowRepository,
                                       ApprovalsDirectoryReadModel directory,
                                       ObjectMapper objectMapper) {
        this.workflowRepository = workflowRepository;
        this.directory = directory;
        this.objectMapper = objectMapper;
    }

    @Override
    public ApprovalWorkflowListResponse listWorkflows(String tenantId) {
        List<WorkflowRow> rows = workflowRepository
                .findByTenantIdAndDeletedAtIsNullOrderByModuleAscCreatedAtAsc(tenantId).stream()
                .map(workflow -> new WorkflowRow(
                        workflow.getId(),
                        workflow.getModule(),
                        MODULE_LABELS.getOrDefault(workflow.getModule(), String.valueOf(workflow.getModule())),
                        workflow.getName(),
                        workflow.getDescription(),
                        parseLevelsOrEmpty(workflow.getLevels()),
                        workflow.getIsActive(),
                        workflow.getCreatedAt()))
                .toList();
        List<ModuleOption> modules = new ArrayList<>();
        for (ApprovalModule module : ApprovalModule.values()) {
            modules.add(new ModuleOption(module.name(), MODULE_LABELS.getOrDefault(module, module.name())));
        }
        return new ApprovalWorkflowListResponse(rows, modules);
    }

    @Override
    @Transactional
    public ApprovalWorkflowCreatedResponse createWorkflow(String tenantId, CreateApprovalWorkflowRequest request,
                                                         String actorEmail, String actorRole) {
        // Modules whose request routes actually consume chains (leave, expenses).
        // Others would configure a workflow that never fires — refuse instead of
        // silently accepting a no-op.
        if (!WIRED_MODULES.contains(request.module())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Approval workflows are supported for leave, WFH, expense claims, attendance corrections "
                            + "and employee profile changes until other modules consume chains.");
        }
        String name = requireText(request.name(), "Workflow name is required.");
        List<ApprovalWorkflowLevel> levels = validateLevels(tenantId, request.levels());
        Boolean active = request.isActive() == null ? Boolean.TRUE : request.isActive();

        ApprovalWorkflow workflow = new ApprovalWorkflow();
        workflow.setTenantId(tenantId);
        workflow.setModule(request.module());
        workflow.setName(name);
        workflow.setDescription(trimToNull(request.description()));
        workflow.setLevels(writeLevels(levels));
        workflow.setIsActive(active);
        return new ApprovalWorkflowCreatedResponse(workflowRepository.save(workflow).getId());
    }

    @Override
    @Transactional
    public ApprovalWorkflowUpdatedResponse updateWorkflow(String tenantId, String workflowId,
                                                          UpdateApprovalWorkflowRequest request,
                                                          String actorEmail, String actorRole) {
        ApprovalWorkflow workflow = find(tenantId, workflowId);
        if (request.name() != null) {
            workflow.setName(requireText(request.name(), "Workflow name cannot be blank."));
        }
        if (request.description() != null) {
            workflow.setDescription(trimToNull(request.description()));
        }
        if (request.levels() != null) {
            workflow.setLevels(writeLevels(validateLevels(tenantId, request.levels())));
        }
        if (request.isActive() != null) {
            workflow.setIsActive(request.isActive());
        }
        ApprovalWorkflow saved = workflowRepository.save(workflow);
        return new ApprovalWorkflowUpdatedResponse(saved.getId(), saved.getIsActive());
    }

    @Override
    @Transactional
    public ApprovalWorkflowDeleteResponse deleteWorkflow(String tenantId, String workflowId,
                                                         String actorEmail, String actorRole) {
        ApprovalWorkflow workflow = find(tenantId, workflowId);
        workflow.setDeletedAt(LocalDateTime.now());
        workflowRepository.save(workflow);
        return new ApprovalWorkflowDeleteResponse(true);
    }

    @Override
    public ApproverOptions listApprovers(String tenantId) {
        List<ApproverOptionUser> users = directory.activeUsers(tenantId).stream()
                .map(user -> new ApproverOptionUser(user.id(), user.email(), user.role()))
                .toList();
        return new ApproverOptions(users, ROLE_OPTIONS);
    }

    @Override
    public void assertLevelsResolvable(String tenantId, List<ApprovalWorkflowLevel> levels) {
        validateLevels(tenantId, levels);
    }

    @Override
    public ResolvedApprover resolveApprover(String tenantId, String employeeId, ApprovalWorkflowLevel level) {
        if (level == null) {
            return null;
        }
        if (level.approverType() == ApproverType.MANAGER) {
            int depth = level.managerDepth() == null ? 1 : level.managerDepth();
            return directory.managerChain(tenantId, employeeId, depth).stream()
                    .findFirst()
                    .flatMap(id -> directory.user(tenantId, id))
                    .map(user -> new ResolvedApprover(user.id(), user.email(), user.role()))
                    .orElse(null);
        }
        if (level.approverType() == ApproverType.USER) {
            return directory.user(tenantId, level.approverUserId())
                    .map(user -> new ResolvedApprover(user.id(), user.email(), user.role()))
                    .orElse(null);
        }
        if (level.approverType() == ApproverType.ROLE) {
            return directory.firstRoleHolder(tenantId, level.approverRole())
                    .map(user -> new ResolvedApprover(user.id(), user.email(), user.role()))
                    .orElse(null);
        }
        return null;
    }

    @Override
    public List<ResolvedApprover> resolveApprovers(String tenantId, String employeeId,
                                                   ApprovalWorkflowLevel level) {
        if (level == null) {
            return List.of();
        }
        if (level.approverType() == ApproverType.ROLE) {
            List<String> holderIds = roleHolderIds(tenantId, level.approverRole());
            List<ResolvedApprover> resolved = new ArrayList<>();
            for (String holderId : holderIds) {
                directory.user(tenantId, holderId)
                        .map(user -> new ResolvedApprover(user.id(), user.email(), user.role()))
                        .ifPresent(resolved::add);
            }
            return resolved;
        }
        // USER / MANAGER resolve to exactly one approver.
        ResolvedApprover single = resolveApprover(tenantId, employeeId, level);
        return single == null ? List.of() : List.of(single);
    }

    @Override
    public List<String> roleHolderIds(String tenantId, String role) {
        return directory.roleHolderIds(tenantId, role);
    }

    private ApprovalWorkflow find(String tenantId, String workflowId) {
        return workflowRepository.findByIdAndTenantIdAndDeletedAtIsNull(workflowId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Workflow not found."));
    }

    /** Normalisation + resolvability in one pass; throws 422 on the first problem set. */
    private List<ApprovalWorkflowLevel> validateLevels(String tenantId, List<ApprovalWorkflowLevel> levels) {
        if (levels == null || levels.isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "At least one approval level is required.");
        }
        if (levels.size() > MAX_LEVELS) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "A workflow can have at most " + MAX_LEVELS + " levels.");
        }
        List<ApprovalWorkflowLevel> normalized = new ArrayList<>();
        for (int i = 0; i < levels.size(); i++) {
            ApprovalWorkflowLevel level = levels.get(i);
            if (level == null) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Level " + (i + 1) + " is empty.");
            }
            if (level.approverType() == null) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Level " + (i + 1) + " needs an approver type.");
            }
            if (level.approverType() == ApproverType.ROLE
                    && (level.approverRole() == null || level.approverRole().isBlank())) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Level " + (i + 1) + " needs a role.");
            }
            if (level.approverType() == ApproverType.USER) {
                if (level.approverUserId() == null || level.approverUserId().isBlank()) {
                    throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                            "Level " + (i + 1) + " needs a user.");
                }
                if (directory.user(tenantId, level.approverUserId()).isEmpty()) {
                    throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                            "Level " + (i + 1) + " references an unknown user.");
                }
            }
            Integer depth = level.managerDepth();
            if (level.approverType() == ApproverType.MANAGER) {
                depth = depth == null ? 1 : Math.max(1, Math.min(5, depth));
            }
            ApprovalWorkflowLevelCriteria criteria = level.criteria();
            if (criteria != null) {
                requireOrdered(criteria.minDays(), criteria.maxDays(), "days", i);
                requireOrdered(criteria.minAmount(), criteria.maxAmount(), "amount", i);
                if (criteria.leaveTypeIds() != null) {
                    for (String leaveTypeId : criteria.leaveTypeIds()) {
                        if (!directory.leaveTypeExists(tenantId, leaveTypeId)) {
                            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                                    "Level " + (i + 1) + " references an unknown leave type.");
                        }
                    }
                }
                if (criteria.departmentIds() != null) {
                    for (String departmentId : criteria.departmentIds()) {
                        if (!directory.departmentExists(tenantId, departmentId)) {
                            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                                    "Level " + (i + 1) + " references an unknown department.");
                        }
                    }
                }
            }
            normalized.add(new ApprovalWorkflowLevel(
                    i + 1, level.approverType(), trimToNull(level.approverRole()),
                    trimToNull(level.approverUserId()), depth, trimToNull(level.label()), criteria));
        }
        return normalized;
    }

    private static void requireOrdered(BigDecimal min, BigDecimal max, String field, int index) {
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Level " + (index + 1) + " " + field + " range is inverted.");
        }
    }

    private List<ApprovalWorkflowLevel> parseLevelsOrEmpty(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<ApprovalWorkflowLevel>>() {
            });
        } catch (Exception ex) {
            // Malformed stored levels mean "no usable chain", exactly as TS.
            return List.of();
        }
    }

    private String writeLevels(List<ApprovalWorkflowLevel> levels) {
        try {
            return objectMapper.writeValueAsString(levels);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 500,
                    "Could not store the workflow levels.");
        }
    }

    private static String requireText(String value, String message) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, message);
        }
        return trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
