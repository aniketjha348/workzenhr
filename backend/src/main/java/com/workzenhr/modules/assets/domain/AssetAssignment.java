package com.workzenhr.modules.assets.domain;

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

import java.time.LocalDateTime;

/**
 * One hand-over of an {@link Asset} to an employee — ported from Prisma model
 * {@code AssetAssignment} (no {@code @@map}, table {@code asset_assignment}).
 * Tenant-scoped via {@code tenantId}. An open assignment has
 * {@code returnedAt == null}. The {@code employee} relation belongs to the
 * employees module and is therefore kept as a scalar {@code employeeId} only;
 * the {@code asset} relation is likewise kept as scalar {@code assetId}.
 */
@Entity
@Table(name = "asset_assignment", indexes = {
        @Index(name = "idx_asset_assignment_tenant_employee", columnList = "tenant_id, employee_id"),
        @Index(name = "idx_asset_assignment_tenant_asset", columnList = "tenant_id, asset_id")
})
public class AssetAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    @Column(name = "asset_id", length = 255, nullable = false)
    private String assetId;

    @Column(name = "employee_id", length = 64, nullable = false)
    private String employeeId;

    @Column(name = "assigned_at")
    private LocalDateTime assignedAt;

    @Column(name = "assigned_by", length = 64, nullable = false)
    private String assignedBy;

    @Column(name = "returned_at")
    private LocalDateTime returnedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "return_condition", length = 32)
    private AssetReturnCondition returnCondition;

    @Column(name = "note", length = 300)
    private String note;

    public AssetAssignment() {
    }

    public AssetAssignment(String id, String tenantId, String assetId, String employeeId,
                           LocalDateTime assignedAt, String assignedBy, LocalDateTime returnedAt,
                           AssetReturnCondition returnCondition, String note) {
        this.id = id;
        this.tenantId = tenantId;
        this.assetId = assetId;
        this.employeeId = employeeId;
        this.assignedAt = assignedAt;
        this.assignedBy = assignedBy;
        this.returnedAt = returnedAt;
        this.returnCondition = returnCondition;
        this.note = note;
    }

    @PrePersist
    void onCreate() {
        if (assignedAt == null) {
            assignedAt = LocalDateTime.now();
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

    public String getAssetId() {
        return assetId;
    }

    public void setAssetId(String assetId) {
        this.assetId = assetId;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public LocalDateTime getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(LocalDateTime assignedAt) {
        this.assignedAt = assignedAt;
    }

    public String getAssignedBy() {
        return assignedBy;
    }

    public void setAssignedBy(String assignedBy) {
        this.assignedBy = assignedBy;
    }

    public LocalDateTime getReturnedAt() {
        return returnedAt;
    }

    public void setReturnedAt(LocalDateTime returnedAt) {
        this.returnedAt = returnedAt;
    }

    public AssetReturnCondition getReturnCondition() {
        return returnCondition;
    }

    public void setReturnCondition(AssetReturnCondition returnCondition) {
        this.returnCondition = returnCondition;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
