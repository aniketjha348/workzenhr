package com.workzenhr.modules.notifications.workflow.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Tenant-configured workflow rule (V23): when {@code eventType} fires and
 * {@code conditionsJson} matches the flat event payload, the engine runs
 * {@code actionsJson}.
 *
 * <p>{@code conditionsJson} is nullable TEXT (null/blank = match-all).
 * {@code actionsJson} is a TEXT JSON array of
 * {@code {"type":"EMAIL|WEBHOOK|NOTIFY|FIELD_UPDATE", ...params}} objects.
 * Both shapes are defined by {@code WorkflowJsonSupport}; the admin service
 * validates them at write time, and the engine re-validates defensively at
 * evaluation time (a malformed stored rule is skipped, never fails the
 * producer).
 *
 * <p>{@code versionNo} (V26) is the rule revision: 1 at create, incremented
 * by the admin service on substantive patches only (event/conditions/
 * actions/effective-enabled changes — see {@code WorkflowRuleServiceImpl}).
 * Executions snapshot it into {@code workflow_execution.rule_version_no}.
 *
 * <p>Soft delete only: {@code deletedAt} set + {@code enabled} cleared. The
 * row stays so {@code workflow_execution} composite FKs keep their audit
 * trail. This entity is a NEW layer next to approvals — approval chains are
 * untouched and remain the multi-step decision workflow.
 */
@Entity
@Table(
        name = "workflow_rule",
        indexes = {
                @Index(name = "idx_workflow_rule_tenant_event_enabled",
                        columnList = "tenant_id, event_type, is_enabled")
        }
)
public class WorkflowRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "event_type", nullable = false, length = 128)
    private String eventType;

    /** Nullable: null/blank means match-all. TEXT, validated by the service. */
    @Column(name = "conditions_json", columnDefinition = "TEXT")
    private String conditionsJson;

    /** Required JSON array of action objects. TEXT, validated by the service. */
    @Column(name = "actions_json", nullable = false, columnDefinition = "TEXT")
    private String actionsJson;

    @Column(name = "is_enabled", nullable = false)
    private boolean enabled = true;

    /** Rule revision (V26): 1 at create; +1 per substantive admin patch. */
    @Column(name = "version_no", nullable = false)
    private int versionNo = 1;

    /** Soft-delete marker; non-null rows are invisible to list/evaluate. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public WorkflowRule() {
    }

    public WorkflowRule(String tenantId, String name, String eventType,
                          String conditionsJson, String actionsJson,
                          boolean enabled, String createdBy) {
        this.tenantId = tenantId;
        this.name = name;
        this.eventType = eventType;
        this.conditionsJson = conditionsJson;
        this.actionsJson = actionsJson;
        this.enabled = enabled;
        this.createdBy = createdBy;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PrePersist
    void onPrePersist() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void onPreUpdate() {
        updatedAt = Instant.now();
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getConditionsJson() {
        return conditionsJson;
    }

    public void setConditionsJson(String conditionsJson) {
        this.conditionsJson = conditionsJson;
    }

    public String getActionsJson() {
        return actionsJson;
    }

    public void setActionsJson(String actionsJson) {
        this.actionsJson = actionsJson;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(int versionNo) {
        this.versionNo = versionNo;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
