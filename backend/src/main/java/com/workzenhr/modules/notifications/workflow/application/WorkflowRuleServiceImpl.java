package com.workzenhr.modules.notifications.workflow.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecution;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecutionStatus;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowRule;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowExecutionRepository;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowRuleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Workflow-rule admin CRUD (V23). Validation reuses
 * {@link WorkflowJsonSupport} — the same parser the engine evaluates with —
 * so a rule accepted here cannot be malformed at evaluation time (unless the
 * stored TEXT is later edited out-of-band; the engine still skips it safely).
 * Every read/write is tenant-scoped; foreign and soft-deleted ids are 404.
 *
 * <p><b>Rule versioning (V26).</b> {@code version_no} starts at 1 and bumps
 * by one on <em>substantive</em> changes only: a change to the effective
 * {@code eventType}, {@code conditionsJson} (null/blank-normalised),
 * {@code actionsJson}, or the effective {@code enabled} value — whether via
 * the full-replace update or the dedicated enable/disable flip. A name-only
 * edit, a resubmitted identical rule, leading/trailing-whitespace JSON
 * differences (values are trimmed at validation before comparison; inner
 * formatting differences count as a change), and soft delete
 * (terminal; {@code deleted_at} is its own audit) do NOT bump. Executions
 * snapshot the version they evaluated, so bump decisions stay auditable.
 */
@Service
@Transactional(readOnly = true)
public class WorkflowRuleServiceImpl implements WorkflowRuleService {

    /** Same dotted-event rule as webhook subscriptions (V12). */
    private static final Pattern EVENT_TYPE_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9_\\-.]*$");
    private static final int MAX_EVENT_TYPE_LENGTH = 128;
    private static final int MAX_NAME_LENGTH = 255;

    static final int DEFAULT_EXECUTION_LIST = 50;
    static final int MAX_EXECUTION_LIST = 200;

    private final WorkflowRuleRepository ruleRepository;
    private final WorkflowExecutionRepository executionRepository;
    private final ObjectMapper objectMapper;

    @Autowired
    public WorkflowRuleServiceImpl(WorkflowRuleRepository ruleRepository,
                                   WorkflowExecutionRepository executionRepository,
                                   ObjectMapper objectMapper) {
        this.ruleRepository = ruleRepository;
        this.executionRepository = executionRepository;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
    }

    @Override
    public List<WorkflowRuleView> listRules(String tenantId) {
        requireTenant(tenantId);
        List<WorkflowRule> rows = ruleRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenantId);
        if (rows == null) {
            return List.of();
        }
        return rows.stream()
                .filter(row -> row != null && tenantId.equals(row.getTenantId()) && row.getDeletedAt() == null)
                .map(WorkflowRuleServiceImpl::toView)
                .toList();
    }

    @Override
    @Transactional
    public WorkflowRuleView createRule(String tenantId, String createdBy,
                                       UpsertWorkflowRuleRequest request) {
        requireTenant(tenantId);
        if (WorkflowJsonSupport.isBlank(createdBy)) {
            throw validation("createdBy is required.");
        }
        Validated validated = validate(request);
        boolean enabled = request.enabled() == null || request.enabled();
        WorkflowRule saved = ruleRepository.save(new WorkflowRule(
                tenantId, validated.name(), validated.eventType(),
                validated.conditionsJson(), validated.actionsJson(), enabled, createdBy.trim()));
        return toView(saved);
    }

    @Override
    @Transactional
    public WorkflowRuleView updateRule(String tenantId, String ruleId,
                                       UpsertWorkflowRuleRequest request) {
        requireTenant(tenantId);
        WorkflowRule rule = requireRule(tenantId, ruleId);
        Validated validated = validate(request);
        boolean newEnabled = request.enabled() == null ? rule.isEnabled() : request.enabled();
        // Decide BEFORE mutating: only an effective change to one of the
        // four substantive inputs bumps the revision (name does not).
        boolean substantive = !validated.eventType().equals(normalize(rule.getEventType()))
                || !Objects.equals(normalizeConditions(validated.conditionsJson()),
                        normalizeConditions(rule.getConditionsJson()))
                || !validated.actionsJson().equals(normalize(rule.getActionsJson()))
                || newEnabled != rule.isEnabled();
        rule.setName(validated.name());
        rule.setEventType(validated.eventType());
        rule.setConditionsJson(validated.conditionsJson());
        rule.setActionsJson(validated.actionsJson());
        rule.setEnabled(newEnabled);
        if (substantive) {
            rule.setVersionNo(currentVersion(rule) + 1);
        }
        return toView(ruleRepository.save(rule));
    }

    @Override
    @Transactional
    public WorkflowRuleView setEnabled(String tenantId, String ruleId, boolean enabled) {
        requireTenant(tenantId);
        WorkflowRule rule = requireRule(tenantId, ruleId);
        if (rule.isEnabled() != enabled) {
            rule.setEnabled(enabled);
            // An enable/disable flip changes what the engine will run, so
            // it is substantive (V26); an idempotent no-flip is not.
            rule.setVersionNo(currentVersion(rule) + 1);
            ruleRepository.save(rule);
        }
        return toView(rule);
    }

    @Override
    @Transactional
    public WorkflowRuleView deleteRule(String tenantId, String ruleId) {
        requireTenant(tenantId);
        WorkflowRule rule = requireRule(tenantId, ruleId);
        // Soft delete is terminal (deleted_at is its own audit): the
        // enabled=false here does not bump version_no (V26 bump rule).
        rule.setEnabled(false);
        rule.setDeletedAt(Instant.now());
        ruleRepository.save(rule);
        return toView(rule);
    }

    @Override
    public List<WorkflowExecutionView> listExecutions(String tenantId, int limit) {
        return listExecutions(tenantId, null, null, limit);
    }

    @Override
    public List<WorkflowExecutionView> listExecutions(String tenantId, String ruleId,
                                                      String status, int limit) {
        requireTenant(tenantId);
        String rule = WorkflowJsonSupport.isBlank(ruleId) ? null : ruleId.trim();
        WorkflowExecutionStatus parsedStatus = parseStatus(status);
        int bounded = limit <= 0 ? DEFAULT_EXECUTION_LIST : Math.min(limit, MAX_EXECUTION_LIST);
        PageRequest page = PageRequest.of(0, bounded);
        List<WorkflowExecution> rows;
        if (rule != null && parsedStatus != null) {
            rows = executionRepository.findByTenantIdAndRuleIdAndStatusOrderByCreatedAtDesc(
                    tenantId, rule, parsedStatus, page);
        } else if (rule != null) {
            rows = executionRepository.findByTenantIdAndRuleIdOrderByCreatedAtDesc(tenantId, rule, page);
        } else if (parsedStatus != null) {
            rows = executionRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                    tenantId, parsedStatus, page);
        } else {
            rows = executionRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, page);
        }
        if (rows == null) {
            return List.of();
        }
        // Defence in depth beyond the tenant-scoped query + RLS (same
        // posture as the other list reads): re-check tenant and the
        // requested filters row by row.
        return rows.stream()
                .filter(row -> row != null && tenantId.equals(row.getTenantId()))
                .filter(row -> rule == null || rule.equals(row.getRuleId()))
                .filter(row -> parsedStatus == null || parsedStatus == row.getStatus())
                .map(WorkflowRuleServiceImpl::toExecutionView)
                .toList();
    }

    /** Optional status filter: blank = absent; unknown name = 400 (never a silent empty page). */
    private static WorkflowExecutionStatus parseStatus(String status) {
        if (WorkflowJsonSupport.isBlank(status)) {
            return null;
        }
        try {
            return WorkflowExecutionStatus.valueOf(status.trim());
        } catch (IllegalArgumentException e) {
            throw validation("status must be one of EVALUATED, SKIPPED_NO_MATCH, ACTIONS_DONE,"
                    + " PARTIAL_FAILURE.");
        }
    }

    // ------------------------------------------------------------- validation

    private record Validated(String name, String eventType, String conditionsJson, String actionsJson) {
    }

    private Validated validate(UpsertWorkflowRuleRequest request) {
        if (request == null) {
            throw validation("workflow rule request is required.");
        }
        if (WorkflowJsonSupport.isBlank(request.name())) {
            throw validation("name is required.");
        }
        String name = request.name().trim();
        if (name.length() > MAX_NAME_LENGTH) {
            throw validation("name must be at most " + MAX_NAME_LENGTH + " characters.");
        }
        String eventType = validateEventType(request.eventType());

        String conditionsJson = null;
        if (!WorkflowJsonSupport.isBlank(request.conditionsJson())) {
            try {
                WorkflowJsonSupport.parseConditions(objectMapper, request.conditionsJson());
            } catch (WorkflowJsonSupport.MalformedRuleException e) {
                throw validation("conditionsJson is invalid: " + e.getMessage());
            }
            conditionsJson = request.conditionsJson().trim();
        }

        List<com.fasterxml.jackson.databind.JsonNode> actions;
        try {
            actions = WorkflowJsonSupport.parseActions(objectMapper, request.actionsJson());
        } catch (WorkflowJsonSupport.MalformedRuleException e) {
            throw validation("actionsJson is invalid: " + e.getMessage());
        }
        if (actions.isEmpty()) {
            throw validation("actionsJson must configure at least one action.");
        }
        for (com.fasterxml.jackson.databind.JsonNode action : actions) {
            String type = WorkflowJsonSupport.actionType(action);
            if (!WorkflowJsonSupport.ACTION_TYPES.contains(type)) {
                throw validation("unknown action type '" + type
                        + "' (use EMAIL, WEBHOOK, NOTIFY or FIELD_UPDATE).");
            }
        }
        return new Validated(name, eventType, conditionsJson, request.actionsJson().trim());
    }

    static String validateEventType(String rawEventType) {
        if (WorkflowJsonSupport.isBlank(rawEventType)) {
            throw validation("eventType is required.");
        }
        String eventType = rawEventType.trim();
        if (eventType.length() > MAX_EVENT_TYPE_LENGTH
                || !EVENT_TYPE_PATTERN.matcher(eventType).matches()) {
            throw validation("eventType must match [a-zA-Z][a-zA-Z0-9_\\-.]* and be at most "
                    + MAX_EVENT_TYPE_LENGTH + " characters (e.g. leave.decided).");
        }
        return eventType;
    }

    private WorkflowRule requireRule(String tenantId, String ruleId) {
        if (WorkflowJsonSupport.isBlank(ruleId)) {
            throw validation("ruleId is required.");
        }
        return ruleRepository.findByIdAndTenantIdAndDeletedAtIsNull(ruleId.trim(), tenantId)
                .filter(row -> tenantId.equals(row.getTenantId()) && row.getDeletedAt() == null)
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.NOT_FOUND, 404, "Workflow rule not found."));
    }

    private static WorkflowRuleView toView(WorkflowRule rule) {
        return new WorkflowRuleView(
                rule.getId(), rule.getName(), rule.getEventType(), rule.getConditionsJson(),
                rule.getActionsJson(), rule.isEnabled(), currentVersion(rule), rule.getCreatedBy(),
                rule.getCreatedAt(), rule.getUpdatedAt());
    }

    private static WorkflowExecutionView toExecutionView(WorkflowExecution row) {
        return new WorkflowExecutionView(
                row.getId(), row.getRuleId(), row.getRuleVersionNo(), row.getEventType(),
                row.getStatus() == null ? null : row.getStatus().name(),
                row.getPayloadJson(), row.getDetailJson(), row.getCreatedAt());
    }

    /** Stored revision, normalised so pre-V26/legacy rows reading 0 surface as 1. */
    private static int currentVersion(WorkflowRule rule) {
        return rule.getVersionNo() < 1 ? 1 : rule.getVersionNo();
    }

    /** Null/blank-equivalent normalisation for stored-vs-validated comparisons. */
    private static String normalize(String value) {
        return WorkflowJsonSupport.isBlank(value) ? null : value.trim();
    }

    /** Conditions compare null/blank-equivalently (blank stored = match-all = null). */
    private static String normalizeConditions(String conditionsJson) {
        return normalize(conditionsJson);
    }

    private static void requireTenant(String tenantId) {
        if (WorkflowJsonSupport.isBlank(tenantId)) {
            throw validation("tenantId is required.");
        }
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }
}
