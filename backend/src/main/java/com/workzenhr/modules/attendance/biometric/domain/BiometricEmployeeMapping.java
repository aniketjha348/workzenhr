package com.workzenhr.modules.attendance.biometric.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Device employee code -> Workzen employee mapping (Wave BF). History is
 * preserved: reassignment closes the current row ({@code validTo}) and opens
 * a new one; the partial unique index guarantees at most one open row per
 * (tenant, device, device_employee_code).
 */
@Entity
@Table(name = "biometric_employee_mappings")
public class BiometricEmployeeMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "device_id", nullable = false)
    private String deviceId;

    @Column(name = "device_employee_code", nullable = false)
    private String deviceEmployeeCode;

    @Column(name = "employee_id", nullable = false)
    private String employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false)
    private MappingSource source = MappingSource.MANUAL;

    @Column(name = "valid_from", nullable = false, updatable = false)
    private Instant validFrom;

    @Column(name = "valid_to")
    private Instant validTo;

    @Column(name = "note")
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public BiometricEmployeeMapping() {
    }

    public BiometricEmployeeMapping(
            String tenantId, String deviceId, String deviceEmployeeCode, String employeeId) {
        this.tenantId = tenantId;
        this.deviceId = deviceId;
        this.deviceEmployeeCode = deviceEmployeeCode;
        this.employeeId = employeeId;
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

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getDeviceEmployeeCode() {
        return deviceEmployeeCode;
    }

    public void setDeviceEmployeeCode(String deviceEmployeeCode) {
        this.deviceEmployeeCode = deviceEmployeeCode;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public MappingSource getSource() {
        return source;
    }

    public void setSource(MappingSource source) {
        this.source = source;
    }

    public Instant getValidFrom() {
        return validFrom;
    }

    public void setValidFrom(Instant validFrom) {
        this.validFrom = validFrom;
    }

    public Instant getValidTo() {
        return validTo;
    }

    public void setValidTo(Instant validTo) {
        this.validTo = validTo;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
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
