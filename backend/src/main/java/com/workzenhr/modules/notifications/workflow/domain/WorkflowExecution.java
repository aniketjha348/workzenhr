package com.workzenhr.modules.notifications.workflow.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One engine audit row (V23 {@code workflow_execution}): a matched rule's
 * action attempt, or a malformed rule skipped during evaluation. Valid
 * non-matching rules write no row (see {@link WorkflowExecutionStatus}).
 *
 * <p>{@code payloadJson} is the fired payload stored verbatim (admin debug
 * surface, tenant-scoped + settings-gated). {@code detailJson} is the
 * engine-built outcome: {@code {reason, actions:[{type,status,detail}]}} —
 * per-action details carry result names only, never recipients or payload
 * values.
 *
 * <p>{@code ruleVersionNo} (V26) snapshots the rule's {@code version_no} at
 * evaluation time so the audit trail stays attributable after later rule
 * edits. Nullable: rows written before V26 have no snapshot.
 */
@Entity
@Table(
        name = "workflow_execution",
        indexes = {
                @Index(name = "idx_workflow_execution_tenant_created",
                        columnList = "tenant_id, created_at"),
                @Index(name = "idx_workflow_execution_tenant_rule_created",
                        columnList = "tenant_id, rule_id, created_at")
        }
)
public class WorkflowExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "rule_id", nullable = false)
    private String ruleId;

    /** Rule {@code version_no} snapshot at evaluation (V26); null for pre-V26 rows. */
    @Column(name = "rule_version_no")
    private Integer ruleVersionNo;

    @Column(name = "event_type", nullable = false, length = 128)
    private String eventType;

    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private WorkflowExecutionStatus status;

    @Column(name = "detail_json", columnDefinition = "TEXT")
    private String detailJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public WorkflowExecution() {
    }

    public WorkflowExecution(String tenantId, String ruleId, String eventType,
                               String payloadJson, WorkflowExecutionStatus status,
                               String detailJson) {
        this(tenantId, ruleId, null, eventType, payloadJson, status, detailJson);
    }

    /** V26 construction: stamps the rule version that was evaluated. */
    public WorkflowExecution(String tenantId, String ruleId, Integer ruleVersionNo, String eventType,
                               String payloadJson, WorkflowExecutionStatus status,
                               String detailJson) {
        this.tenantId = tenantId;
        this.ruleId = ruleId;
        this.ruleVersionNo = ruleVersionNo;
        this.eventType = eventType;
        this.payloadJson = payloadJson;
        this.status = status;
        this.detailJson = detailJson;
        this.createdAt = Instant.now();
    }

    @PrePersist
    void onPrePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getRuleId() {
        return ruleId;
    }

    public void setRuleId(String ruleId) {
        this.ruleId = ruleId;
    }

    public Integer getRuleVersionNo() {
        return ruleVersionNo;
    }

    public void setRuleVersionNo(Integer ruleVersionNo) {
        this.ruleVersionNo = ruleVersionNo;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public void setPayloadJson(String payloadJson) {
        this.payloadJson = payloadJson;
    }

    public WorkflowExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(WorkflowExecutionStatus status) {
        this.status = status;
    }

    public String getDetailJson() {
        return detailJson;
    }

    public void setDetailJson(String detailJson) {
        this.detailJson = detailJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
