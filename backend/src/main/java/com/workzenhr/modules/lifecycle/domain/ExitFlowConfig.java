package com.workzenhr.modules.lifecycle.domain;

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
 * Per-exit-type configurable offboarding flow (lifecycle-owned): one active
 * config per exit type seeds the EXIT clearance {@code HrTask}s when an exit
 * is initiated (explicit {@code flowId} or auto-resolved by type). Activating
 * a config deactivates the previously active config of the same type (the
 * service enforces the single-active rule; existing {@code ExitRecord}s keep
 * their {@code flowId} snapshot link).
 *
 * <p>{@code clearanceSteps} is a JSON array string of step objects:
 * {@code [{"title":"IT clearance","category":"IT","offsetDays":-2,
 * "assigneeEmail":"it@x","mandatory":true,"remindBeforeDays":3}]}.
 * Exit types: RESIGNATION | TERMINATION | DECEASED | RETIREMENT | CONTRACT_END.</p>
 */
@Entity
@Table(name = "exit_flow_config",
       indexes = @Index(name = "idx_exit_flow_config_tenant_type_active",
                        columnList = "tenant_id, exit_type, is_active"))
public class ExitFlowConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    /** RESIGNATION | TERMINATION | DECEASED | RETIREMENT | CONTRACT_END */
    @Column(name = "exit_type", length = 32, nullable = false)
    private String exitType = "RESIGNATION";

    @Column(name = "name", length = 255, nullable = false)
    private String name;

    /** JSON array string of clearance steps (see class Javadoc). */
    @Column(name = "clearance_steps", columnDefinition = "TEXT", nullable = false)
    private String clearanceSteps;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_by", length = 255)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getExitType() { return exitType; }
    public void setExitType(String exitType) { this.exitType = exitType; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getClearanceSteps() { return clearanceSteps; }
    public void setClearanceSteps(String clearanceSteps) { this.clearanceSteps = clearanceSteps; }
    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean isActive) { this.isActive = isActive; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
