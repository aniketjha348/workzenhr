package com.workzenhr.modules.notifications.workflow.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.workzenhr.modules.notifications.application.NotificationDeliveryService;
import com.workzenhr.modules.notifications.application.NotifyEmployeeUserRequest;
import com.workzenhr.modules.notifications.application.NotifyPermissionHoldersRequest;
import com.workzenhr.modules.notifications.infrastructure.DirectUserNotificationSender;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecution;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecutionStatus;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowRule;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowExecutionRepository;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowRuleRepository;
import com.workzenhr.platform.tenant.EmployeeFieldUpdatePort;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Synchronous evaluator for tenant workflow rules (V23; reused unchanged as
 * the worker core since V26).
 *
 * <p><b>Evaluation semantics.</b> {@link #evaluate} joins the caller's
 * transaction. Since V26 the caller is the {@code workflow-evaluate} worker's
 * drain batch — NOT the producer: {@code WorkflowTriggerPort.fire()} only
 * enqueues a {@code workflow_event_queue} row in the producer transaction,
 * and this engine runs later on the worker thread (see the port javadoc for
 * the semantics change). Per rule, in stored order:
 * <ul>
 *   <li>conditions JSON malformed → execution row
 *       {@code SKIPPED_NO_MATCH} (detail carries the parse problem), rule
 *       skipped. This is the ONLY producer of SKIPPED_NO_MATCH rows.</li>
 *   <li>conditions do not match (missing field never matches) → no row,
 *       no actions. Valid non-matches are deliberately not audited.</li>
 *   <li>conditions match → actions are parsed; a malformed actions document
 *       is again a SKIPPED_NO_MATCH row. Otherwise each action runs in
 *       isolation: its failure (unknown type, blank recipient after
 *       substitution, {@code MailPort} not-configured/failed, webhook port
 *       validation, runtime exception) is recorded and the remaining
 *       actions still run. Zero configured actions → {@code EVALUATED};
 *       all succeed → {@code ACTIONS_DONE}; any failure →
 *       {@code PARTIAL_FAILURE}.</li>
 * </ul>
 * Rule/action problems are caught inside this class and never thrown, so
 * they cannot roll back the calling (worker-batch) transaction. The one
 * honest exception: a JPA failure of the execution insert itself can mark
 * the surrounding transaction rollback-only before any catch can run — the
 * drain service isolates batches per tenant and such a failure rolls the
 * batch back to PENDING for a later retry. Blank tenant/event/payload, or a
 * payload that is not a JSON object, evaluates nothing and writes nothing
 * (no-op), matching the port contract. Every execution row stamps the
 * evaluated rule's {@code version_no} (V26 snapshot). Payloads are never
 * logged (they are producer-supplied business facts).
 *
 * <p><b>Action dispatch.</b> String params support {@code ${field}}
 * substitution from flat payload fields (missing → empty):
 * <ul>
 *   <li>{@code EMAIL}: {@code to} (required after substitution; aliases
 *       {@code email}/{@code recipient}), {@code subject} (default
 *       "{eventType} notification"), {@code textBody} (alias {@code body};
 *       default the original payload when no body/htmlBody is given),
 *       {@code htmlBody}, {@code category} (default {@code WORKFLOW}).
 *       Sent via {@link MailPort}; only a {@code SENT} result is success —
 *       NOT_CONFIGURED/FAILED/INVALID are recorded failures.</li>
 *   <li>{@code WEBHOOK}: enqueues a NEW outbox event named by {@code eventType}
 *       (alias {@code event}) or, absent that,
 *       "{rule.eventType}.outbound", with the ORIGINAL payload verbatim,
 *       via {@link WebhookOutboxPort}. Delivery itself stays the webhook
 *       worker's job.</li>
 *   <li>{@code NOTIFY}: in-app notification through the module's existing
 *       delivery paths, exactly one recipient mode by precedence:
 *       {@code permission} → {@code notifyPermissionHolders};
 *       {@code userId} (alias {@code userRecipient}) →
 *       {@link DirectUserNotificationSender#deliverToUser} (preference-muted
 *       counts as failed); {@code employeeId} (alias {@code employee}, else a
 *       flat payload {@code employeeId} field) → {@code notifyEmployeeUser}.
 *       {@code title} default = rule name, {@code body} alias
 *       {@code textBody}, {@code kind} default {@code SYSTEM}, {@code link}
 *       default {@code #/app/ess}. The employee/permission paths are
 *       best-effort by their own contracts (no login / muted = silent no-op),
 *       so a completed call there counts as dispatched.</li>
 *   <li>{@code FIELD_UPDATE} (V26): sets one org-assignment field of one
 *       employee via the foundation {@link EmployeeFieldUpdatePort}
 *       (resolved lazily through an {@link ObjectProvider}; absent bean =
 *       recorded action failure). Params: {@code employeeId} (alias
 *       {@code employee}; else a flat payload {@code employeeId} field),
 *       {@code field} (allowlist — the port's
 *       {@code departmentId|designationId|managerId|locationId}; anything
 *       else is rejected here before the port is called), {@code value}
 *       (new raw id; literal or {@code ${field}} substitution, must be
 *       non-blank after substitution — blank never clears a field). The
 *       engine passes a {@code null} actor because a rule firing has no
 *       human actor; the adapter records its system marker. A port
 *       rejection is a recorded failure carrying the port's payload-free
 *       reason; a port exception is isolated like every other action.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class WorkflowRuleEngineImpl implements WorkflowRuleEngine {

    private static final Logger log = LoggerFactory.getLogger(WorkflowRuleEngineImpl.class);

    static final int MAX_DETAIL_LENGTH = 1000;

    private final WorkflowRuleRepository ruleRepository;
    private final WorkflowExecutionRepository executionRepository;
    private final MailPort mailPort;
    private final WebhookOutboxPort webhookOutboxPort;
    private final NotificationDeliveryService notificationDelivery;
    private final DirectUserNotificationSender directUserNotificationSender;
    /** FIELD_UPDATE target port (V26); null provider (legacy ctors) = action unavailable. */
    private final ObjectProvider<EmployeeFieldUpdatePort> employeeFieldUpdatePortProvider;
    private final ObjectMapper objectMapper;

    /** Legacy construction (no FIELD_UPDATE port): FIELD_UPDATE actions fail recorded, as absent. */
    public WorkflowRuleEngineImpl(WorkflowRuleRepository ruleRepository,
                                  WorkflowExecutionRepository executionRepository,
                                  MailPort mailPort,
                                  WebhookOutboxPort webhookOutboxPort,
                                  NotificationDeliveryService notificationDelivery,
                                  DirectUserNotificationSender directUserNotificationSender,
                                  ObjectMapper objectMapper) {
        this(ruleRepository, executionRepository, mailPort, webhookOutboxPort,
                notificationDelivery, directUserNotificationSender, null, objectMapper);
    }

    @Autowired
    public WorkflowRuleEngineImpl(WorkflowRuleRepository ruleRepository,
                                  WorkflowExecutionRepository executionRepository,
                                  MailPort mailPort,
                                  WebhookOutboxPort webhookOutboxPort,
                                  NotificationDeliveryService notificationDelivery,
                                  DirectUserNotificationSender directUserNotificationSender,
                                  ObjectProvider<EmployeeFieldUpdatePort> employeeFieldUpdatePortProvider,
                                  ObjectMapper objectMapper) {
        this.ruleRepository = ruleRepository;
        this.executionRepository = executionRepository;
        this.mailPort = mailPort;
        this.webhookOutboxPort = webhookOutboxPort;
        this.notificationDelivery = notificationDelivery;
        this.directUserNotificationSender = directUserNotificationSender;
        this.employeeFieldUpdatePortProvider = employeeFieldUpdatePortProvider;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
    }

    @Override
    @Transactional
    public WorkflowEvaluationResult evaluate(String tenantId, String eventType, String payloadJson) {
        if (WorkflowJsonSupport.isBlank(tenantId) || WorkflowJsonSupport.isBlank(eventType)
                || WorkflowJsonSupport.isBlank(payloadJson)) {
            return WorkflowEvaluationResult.empty();
        }
        String tenant = tenantId.trim();
        String type = eventType.trim();
        JsonNode payload;
        try {
            payload = objectMapper.readTree(payloadJson);
        } catch (Exception e) {
            // Not a JSON object we can match flat fields against: documented no-op.
            return WorkflowEvaluationResult.empty();
        }
        if (payload == null || !payload.isObject()) {
            return WorkflowEvaluationResult.empty();
        }

        List<WorkflowRule> rules = ruleRepository
                .findByTenantIdAndEventTypeAndEnabledTrueAndDeletedAtIsNull(tenant, type);
        if (rules == null || rules.isEmpty()) {
            return WorkflowEvaluationResult.empty();
        }

        int matched = 0;
        int persisted = 0;
        int succeeded = 0;
        int failed = 0;
        int malformed = 0;

        for (WorkflowRule rule : rules) {
            if (rule == null || rule.getId() == null
                    || !tenant.equals(rule.getTenantId())
                    || !rule.isEnabled() || rule.getDeletedAt() != null
                    || !type.equals(rule.getEventType())) {
                // Defence in depth beyond the query + RLS (worker/fixture rows).
                continue;
            }
            try {
                List<WorkflowJsonSupport.Condition> conditions;
                try {
                    conditions = WorkflowJsonSupport.parseConditions(objectMapper, rule.getConditionsJson());
                } catch (WorkflowJsonSupport.MalformedRuleException e) {
                    malformed++;
                    if (persist(tenant, rule, type, payloadJson, WorkflowExecutionStatus.SKIPPED_NO_MATCH,
                            malformedDetail("malformed conditions_json: " + e.getMessage()))) {
                        persisted++;
                    }
                    continue;
                }
                if (!WorkflowJsonSupport.matches(conditions, payload)) {
                    continue;
                }
                matched++;

                List<JsonNode> actions;
                try {
                    actions = WorkflowJsonSupport.parseActions(objectMapper, rule.getActionsJson());
                } catch (WorkflowJsonSupport.MalformedRuleException e) {
                    malformed++;
                    if (persist(tenant, rule, type, payloadJson, WorkflowExecutionStatus.SKIPPED_NO_MATCH,
                            malformedDetail("malformed actions_json: " + e.getMessage()))) {
                        persisted++;
                    }
                    continue;
                }
                if (actions.isEmpty()) {
                    if (persist(tenant, rule, type, payloadJson, WorkflowExecutionStatus.EVALUATED,
                            malformedDetail("matched; no actions configured"))) {
                        persisted++;
                    }
                    continue;
                }

                List<ActionOutcome> outcomes = new ArrayList<>();
                for (JsonNode action : actions) {
                    ActionOutcome outcome = dispatchQuietly(tenant, rule, type, payloadJson, payload, action);
                    outcomes.add(outcome);
                    if (outcome.success()) {
                        succeeded++;
                    } else {
                        failed++;
                    }
                }
                WorkflowExecutionStatus status = outcomes.stream().allMatch(ActionOutcome::success)
                        ? WorkflowExecutionStatus.ACTIONS_DONE
                        : WorkflowExecutionStatus.PARTIAL_FAILURE;
                if (persist(tenant, rule, type, payloadJson, status, actionsDetail(outcomes))) {
                    persisted++;
                }
            } catch (RuntimeException e) {
                // Per-rule isolation for anything unexpected above (never the
                // producer's problem): try to audit the skip, then move on.
                log.warn("workflow rule evaluation failed for tenant {} event {} rule {}: {}",
                        tenant, type, rule.getId(), e.getClass().getSimpleName());
                malformed++;
                try {
                    if (persist(tenant, rule, type, payloadJson, WorkflowExecutionStatus.SKIPPED_NO_MATCH,
                            malformedDetail("rule evaluation error: " + e.getClass().getSimpleName()))) {
                        persisted++;
                    }
                } catch (RuntimeException ignored) {
                    // Audit persistence itself failed (e.g. flush); nothing safe left to do
                    // in this transaction — the producer-facing contract (port) still holds
                    // for everything except a rollback-only marking, documented on the port.
                }
            }
        }
        return new WorkflowEvaluationResult(matched, persisted, succeeded, failed, malformed);
    }

    // -------------------------------------------------------------- dispatch

    private record ActionOutcome(String type, boolean success, String detail) {
    }

    private ActionOutcome dispatchQuietly(String tenantId, WorkflowRule rule, String eventType,
                                          String payloadJson, JsonNode payload, JsonNode action) {
        String type = WorkflowJsonSupport.actionType(action);
        try {
            return switch (type) {
                case "EMAIL" -> dispatchEmail(tenantId, eventType, payloadJson, payload, action);
                case "WEBHOOK" -> dispatchWebhook(tenantId, rule, eventType, payloadJson, payload, action);
                case "NOTIFY" -> dispatchNotify(tenantId, rule, payload, action);
                case "FIELD_UPDATE" -> dispatchFieldUpdate(tenantId, payload, action);
                default -> new ActionOutcome(type.isEmpty() ? "(missing)" : type, false,
                        "unknown action type");
            };
        } catch (RuntimeException e) {
            return new ActionOutcome(type.isEmpty() ? "(missing)" : type, false,
                    truncate(e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage())));
        }
    }

    private ActionOutcome dispatchEmail(String tenantId, String eventType, String payloadJson,
                                        JsonNode payload, JsonNode action) {
        if (mailPort == null) {
            return new ActionOutcome("EMAIL", false, "mail port unavailable");
        }
        String to = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "to", "email", "recipient"), payload);
        if (WorkflowJsonSupport.isBlank(to)) {
            return new ActionOutcome("EMAIL", false,
                    "EMAIL action requires a non-blank 'to' after substitution");
        }
        String subject = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "subject"), payload);
        if (WorkflowJsonSupport.isBlank(subject)) {
            subject = eventType + " notification";
        }
        String textBody = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "textBody", "body"), payload);
        String htmlBody = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "htmlBody"), payload);
        if (WorkflowJsonSupport.isBlank(textBody) && WorkflowJsonSupport.isBlank(htmlBody)) {
            textBody = payloadJson;
        }
        String category = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "category"), payload);
        if (WorkflowJsonSupport.isBlank(category)) {
            category = "WORKFLOW";
        }
        MailPort.MailResult result = mailPort.send(new MailPort.MailRequest(
                tenantId, to.trim(), subject, htmlBody, textBody, category));
        if (result == null) {
            return new ActionOutcome("EMAIL", false, "mail port returned no result");
        }
        if (result.isSent()) {
            return new ActionOutcome("EMAIL", true, "SENT");
        }
        return new ActionOutcome("EMAIL", false,
                truncate("mail " + result.status() + ": " + String.valueOf(result.detail())));
    }

    private ActionOutcome dispatchWebhook(String tenantId, WorkflowRule rule, String eventType,
                                          String payloadJson, JsonNode payload, JsonNode action) {
        if (webhookOutboxPort == null) {
            return new ActionOutcome("WEBHOOK", false, "webhook outbox port unavailable");
        }
        String outbound = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "eventType", "event"), payload);
        if (WorkflowJsonSupport.isBlank(outbound)) {
            String base = rule.getEventType() == null || rule.getEventType().isBlank()
                    ? eventType : rule.getEventType();
            outbound = base + ".outbound";
        }
        webhookOutboxPort.enqueue(tenantId, outbound.trim(), payloadJson);
        return new ActionOutcome("WEBHOOK", true, truncate("enqueued " + outbound.trim()));
    }

    private ActionOutcome dispatchNotify(String tenantId, WorkflowRule rule,
                                         JsonNode payload, JsonNode action) {
        String title = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "title"), payload);
        if (WorkflowJsonSupport.isBlank(title)) {
            title = rule.getName();
        }
        String body = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "body", "textBody"), payload);
        String kind = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "kind"), payload);
        if (WorkflowJsonSupport.isBlank(kind)) {
            kind = "SYSTEM";
        }
        String link = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "link"), payload);
        if (WorkflowJsonSupport.isBlank(link)) {
            link = "#/app/ess";
        }

        String permission = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "permission"), payload);
        if (!WorkflowJsonSupport.isBlank(permission)) {
            if (notificationDelivery == null) {
                return new ActionOutcome("NOTIFY", false, "notification delivery unavailable");
            }
            notificationDelivery.notifyPermissionHolders(new NotifyPermissionHoldersRequest(
                    tenantId, permission.trim(), title, body, kind.trim(), link.trim(), null));
            return new ActionOutcome("NOTIFY", true, "permission holders notified");
        }

        String userId = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "userId", "userRecipient"), payload);
        if (!WorkflowJsonSupport.isBlank(userId)) {
            if (directUserNotificationSender == null) {
                return new ActionOutcome("NOTIFY", false, "direct user notification unavailable");
            }
            boolean delivered = directUserNotificationSender.deliverToUser(
                    tenantId, userId.trim(), title, body, kind.trim(), link.trim());
            return delivered
                    ? new ActionOutcome("NOTIFY", true, "user notified")
                    : new ActionOutcome("NOTIFY", false,
                            "user notification not delivered (muted or invalid recipient)");
        }

        String employeeId = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "employeeId", "employee"), payload);
        if (WorkflowJsonSupport.isBlank(employeeId)) {
            employeeId = WorkflowJsonSupport.payloadScalarText(payload, "employeeId");
        }
        if (WorkflowJsonSupport.isBlank(employeeId)) {
            return new ActionOutcome("NOTIFY", false,
                    "NOTIFY action requires employeeId, userId or permission");
        }
        if (notificationDelivery == null) {
            return new ActionOutcome("NOTIFY", false, "notification delivery unavailable");
        }
        notificationDelivery.notifyEmployeeUser(new NotifyEmployeeUserRequest(
                tenantId, employeeId.trim(), title, body, kind.trim(), link.trim(), null));
        return new ActionOutcome("NOTIFY", true, "employee user notified");
    }

    private ActionOutcome dispatchFieldUpdate(String tenantId, JsonNode payload, JsonNode action) {
        EmployeeFieldUpdatePort port = employeeFieldUpdatePortProvider == null
                ? null : employeeFieldUpdatePortProvider.getIfAvailable();
        if (port == null) {
            return new ActionOutcome("FIELD_UPDATE", false, "employee field update port unavailable");
        }
        String employeeId = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "employeeId", "employee"), payload);
        if (WorkflowJsonSupport.isBlank(employeeId)) {
            employeeId = WorkflowJsonSupport.payloadScalarText(payload, "employeeId");
        }
        if (WorkflowJsonSupport.isBlank(employeeId)) {
            return new ActionOutcome("FIELD_UPDATE", false,
                    "FIELD_UPDATE action requires a non-blank 'employeeId' after substitution");
        }
        String field = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "field"), payload);
        if (WorkflowJsonSupport.isBlank(field)
                || !EmployeeFieldUpdatePort.ALLOWED_FIELDS.contains(field.trim())) {
            // The field name is rule configuration (not a payload value), so
            // naming the rejected value in the audit detail is safe.
            return new ActionOutcome("FIELD_UPDATE", false,
                    truncate("FIELD_UPDATE field '" + String.valueOf(field == null ? "" : field.trim())
                            + "' is not allowed (use departmentId, designationId, managerId or locationId)"));
        }
        String value = WorkflowJsonSupport.substitute(
                WorkflowJsonSupport.textParam(action, "value"), payload);
        if (WorkflowJsonSupport.isBlank(value)) {
            // Blank never clears an org assignment: a substitution that
            // resolves empty (missing payload field) fails the action.
            return new ActionOutcome("FIELD_UPDATE", false,
                    "FIELD_UPDATE action requires a non-blank 'value' after substitution");
        }
        // A rule firing has no human actor: null actorEmail is the port's
        // documented system-initiated marker (the adapter records it as such
        // on the history/event rows; this engine invents no person).
        EmployeeFieldUpdatePort.UpdateResult result = port.updateField(
                tenantId, employeeId.trim(), field.trim(), value.trim(), null);
        if (result == null) {
            return new ActionOutcome("FIELD_UPDATE", false, "employee field update port returned no result");
        }
        if (result.success()) {
            return new ActionOutcome("FIELD_UPDATE", true, "field updated");
        }
        return new ActionOutcome("FIELD_UPDATE", false,
                truncate("employee field update rejected: " + result.detail()));
    }

    // ------------------------------------------------------------ persistence

    private boolean persist(String tenantId, WorkflowRule rule, String eventType,
                            String payloadJson, WorkflowExecutionStatus status, String detailJson) {
        // V26: snapshot the rule revision being evaluated (normalised so a
        // pre-V26/legacy row reading versionNo 0 still stamps revision 1).
        Integer ruleVersionNo = rule.getVersionNo() < 1 ? 1 : rule.getVersionNo();
        WorkflowExecution execution = new WorkflowExecution(
                tenantId, rule.getId(), ruleVersionNo, eventType, payloadJson, status, detailJson);
        WorkflowExecution saved = executionRepository.save(execution);
        return saved != null;
    }

    private String malformedDetail(String reason) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("reason", truncate(reason));
        node.put("malformed", true);
        return node.toString();
    }

    private String actionsDetail(List<ActionOutcome> outcomes) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("matched", true);
        ArrayNode array = root.putArray("actions");
        for (ActionOutcome outcome : outcomes) {
            ObjectNode entry = array.addObject();
            entry.put("type", outcome.type().toLowerCase(Locale.ROOT));
            entry.put("status", outcome.success() ? "OK" : "FAILED");
            entry.put("detail", truncate(outcome.detail()));
        }
        return root.toString();
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= MAX_DETAIL_LENGTH ? value : value.substring(0, MAX_DETAIL_LENGTH);
    }
}
