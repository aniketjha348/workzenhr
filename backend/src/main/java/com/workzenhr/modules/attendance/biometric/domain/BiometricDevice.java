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
 * Tenant-owned biometric device (Wave BF). {@code modelId} references the
 * global catalogue (plain FK); {@code connectorId} is the optional current
 * connector binding (composite FK to the same tenant's connectors, so a
 * device can never bind cross-tenant). Serial numbers are unique per tenant.
 */
@Entity
@Table(name = "biometric_devices")
public class BiometricDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "model_id", nullable = false)
    private String modelId;

    @Column(name = "connector_id")
    private String connectorId;

    @Column(name = "serial_number", nullable = false)
    private String serialNumber;

    @Column(name = "label")
    private String label;

    @Column(name = "location_label")
    private String locationLabel;

    @Column(name = "ip_address")
    private String ipAddress;

    @Column(name = "port")
    private Integer port;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DeviceStatus status = DeviceStatus.REGISTERED;

    @Enumerated(EnumType.STRING)
    @Column(name = "punch_policy", nullable = false)
    private PunchPolicy punchPolicy = PunchPolicy.FIRST_IN_THEN_OUT;

    @Column(name = "auto_map_by_employee_code", nullable = false)
    private Boolean autoMapByEmployeeCode = Boolean.FALSE;

    @Column(name = "capabilities", columnDefinition = "text")
    private String capabilities;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public BiometricDevice() {
    }

    public BiometricDevice(String tenantId, String modelId, String serialNumber) {
        this.tenantId = tenantId;
        this.modelId = modelId;
        this.serialNumber = serialNumber;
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

    public String getModelId() {
        return modelId;
    }

    public void setModelId(String modelId) {
        this.modelId = modelId;
    }

    public String getConnectorId() {
        return connectorId;
    }

    public void setConnectorId(String connectorId) {
        this.connectorId = connectorId;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public void setSerialNumber(String serialNumber) {
        this.serialNumber = serialNumber;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getLocationLabel() {
        return locationLabel;
    }

    public void setLocationLabel(String locationLabel) {
        this.locationLabel = locationLabel;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public Integer getPort() {
        return port;
    }

    public void setPort(Integer port) {
        this.port = port;
    }

    public DeviceStatus getStatus() {
        return status;
    }

    public void setStatus(DeviceStatus status) {
        this.status = status;
    }

    public PunchPolicy getPunchPolicy() {
        return punchPolicy;
    }

    public void setPunchPolicy(PunchPolicy punchPolicy) {
        this.punchPolicy = punchPolicy;
    }

    public Boolean getAutoMapByEmployeeCode() {
        return autoMapByEmployeeCode;
    }

    public void setAutoMapByEmployeeCode(Boolean autoMapByEmployeeCode) {
        this.autoMapByEmployeeCode = autoMapByEmployeeCode;
    }

    public String getCapabilities() {
        return capabilities;
    }

    public void setCapabilities(String capabilities) {
        this.capabilities = capabilities;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public void setLastSyncAt(Instant lastSyncAt) {
        this.lastSyncAt = lastSyncAt;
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
