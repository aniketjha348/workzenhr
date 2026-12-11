package com.workzenhr.modules.attendance.biometric.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Per (connector, device) sync position (Wave BF): last applied event time,
 * counters and last error. One row per pair (unique constraint in V7).
 */
@Entity
@Table(name = "biometric_sync_checkpoints")
public class BiometricSyncCheckpoint {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "connector_id", nullable = false)
    private String connectorId;

    @Column(name = "device_id", nullable = false)
    private String deviceId;

    @Column(name = "last_event_at")
    private Instant lastEventAt;

    @Column(name = "events_received", nullable = false)
    private Long eventsReceived = 0L;

    @Column(name = "events_applied", nullable = false)
    private Long eventsApplied = 0L;

    @Column(name = "last_error", columnDefinition = "text")
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public BiometricSyncCheckpoint() {
    }

    public BiometricSyncCheckpoint(String tenantId, String connectorId, String deviceId) {
        this.tenantId = tenantId;
        this.connectorId = connectorId;
        this.deviceId = deviceId;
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

    public String getConnectorId() {
        return connectorId;
    }

    public void setConnectorId(String connectorId) {
        this.connectorId = connectorId;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public Instant getLastEventAt() {
        return lastEventAt;
    }

    public void setLastEventAt(Instant lastEventAt) {
        this.lastEventAt = lastEventAt;
    }

    public Long getEventsReceived() {
        return eventsReceived;
    }

    public void setEventsReceived(Long eventsReceived) {
        this.eventsReceived = eventsReceived;
    }

    public Long getEventsApplied() {
        return eventsApplied;
    }

    public void setEventsApplied(Long eventsApplied) {
        this.eventsApplied = eventsApplied;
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
