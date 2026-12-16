package com.workzenhr.modules.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Effective-dated assignment of a shift to one employee or to a group source
 * (department/team/location/designation), V13. {@code sourceId} is the group
 * id for group sources and mirrors {@code employeeId} for EMPLOYEE rows (the
 * DB CHECK pins that shape; the employee column carries the composite FK).
 * Cross-module relations stay plain id columns, as everywhere in this module.
 */
@Entity
@Table(name = "shift_assignment")
public class ShiftAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "employee_id")
    private String employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false)
    private ShiftAssignmentSourceType sourceType;

    @Column(name = "source_id", nullable = false)
    private String sourceId;

    @Column(name = "shift_id", nullable = false)
    private String shiftId;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public ShiftAssignment() {
    }

    public ShiftAssignment(String tenantId, ShiftAssignmentSourceType sourceType, String sourceId,
                           String shiftId, LocalDate effectiveFrom) {
        this.tenantId = tenantId;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.shiftId = shiftId;
        this.effectiveFrom = effectiveFrom;
        this.employeeId = sourceType == ShiftAssignmentSourceType.EMPLOYEE ? sourceId : null;
    }

    /** True when {@code date} falls in [effectiveFrom, effectiveTo] (open-ended when effectiveTo is null). */
    public boolean isEffectiveOn(LocalDate date) {
        return date != null
                && effectiveFrom != null
                && !date.isBefore(effectiveFrom)
                && (effectiveTo == null || !date.isAfter(effectiveTo));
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

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public ShiftAssignmentSourceType getSourceType() {
        return sourceType;
    }

    public void setSourceType(ShiftAssignmentSourceType sourceType) {
        this.sourceType = sourceType;
    }

    public String getSourceId() {
        return sourceId;
    }

    public void setSourceId(String sourceId) {
        this.sourceId = sourceId;
    }

    public String getShiftId() {
        return shiftId;
    }

    public void setShiftId(String shiftId) {
        this.shiftId = shiftId;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public void setEffectiveFrom(LocalDate effectiveFrom) {
        this.effectiveFrom = effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
    }

    public void setEffectiveTo(LocalDate effectiveTo) {
        this.effectiveTo = effectiveTo;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
