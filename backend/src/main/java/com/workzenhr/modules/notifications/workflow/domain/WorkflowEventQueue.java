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
 * One queued workflow event (V26 {@code workflow_event_queue}): the durable
 * hand-off between a producer's {@code WorkflowTriggerPort.fire()} call (which
 * only INSERTs this row, in the producer transaction) and the
 * {@code workflow-evaluate} worker job (which drains PENDING rows oldest
 * first through the synchronous rule engine).
 *
 * <p>{@code payloadJson} is stored verbatim — it is the exact string the
 * engine will match conditions against and stamp onto execution rows.
 * {@code attempts} counts drain attempts already started (incremented when a
 * row is claimed); the drain service turns a row terminally {@code FAILED}
 * once the attempt cap (5) is spent on failures, recording the last engine
 * failure (exception class + message, no payload) in {@code lastError}.
 * {@code processedAt} is when the most recent attempt finished (either
 * outcome), null until the first drain touches the row. DONE/FAILED rows are
 * retained as the ops audit trail; there is no delete path in this slice.
 */
@Entity
@Table(
        name = "workflow_event_queue",
        indexes = {
                @Index(name = "idx_workflow_event_queue_tenant_status_created",
                        columnList = "tenant_id, status, created_at")
        }
)
public class WorkflowEventQueue {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "event_type", nullable = false, length = 128)
    private String eventType;

    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private WorkflowEventQueueStatus status = WorkflowEventQueueStatus.PENDING;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Last attempt completion (DONE/FAILED/retry); null until first drain. */
    @Column(name = "processed_at")
    private Instant processedAt;

    public WorkflowEventQueue() {
    }

    public WorkflowEventQueue(String tenantId, String eventType, String payloadJson) {
        this.tenantId = tenantId;
        this.eventType = eventType;
        this.payloadJson = payloadJson;
        this.status = WorkflowEventQueueStatus.PENDING;
        this.attempts = 0;
        this.createdAt = Instant.now();
    }

    @PrePersist
    void onPrePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (status == null) {
            status = WorkflowEventQueueStatus.PENDING;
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

    public WorkflowEventQueueStatus getStatus() {
        return status;
    }

    public void setStatus(WorkflowEventQueueStatus status) {
        this.status = status;
    }

    public int getAttempts() {
        return attempts;
    }

    public void setAttempts(int attempts) {
        this.attempts = attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(Instant processedAt) {
        this.processedAt = processedAt;
    }
}
