package com.workzenhr.modules.attendance.biometric.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Immutable vendor payload as received (Wave BF) — written BEFORE
 * normalization so every normalized row is auditable back to its source.
 * Dedup backstops: partial unique on (tenant, device, external_event_id) and
 * unique on (tenant, device, payload_hash). No template data is ever stored.
 */
@Entity
@Table(name = "biometric_raw_events")
public class BiometricRawEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "device_id", nullable = false)
    private String deviceId;

    @Column(name = "connector_id")
    private String connectorId;

    @Column(name = "external_event_id")
    private String externalEventId;

    @Column(name = "device_employee_code", nullable = false)
    private String deviceEmployeeCode;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "verification_method", nullable = false)
    private String verificationMethod = VerificationMethod.UNKNOWN.name();

    @Column(name = "raw_payload", columnDefinition = "text")
    private String rawPayload;

    @Column(name = "payload_hash", nullable = false)
    private String payloadHash;

    @Column(name = "normalized_event_id")
    private String normalizedEventId;

    public BiometricRawEvent() {
    }

    public BiometricRawEvent(
            String tenantId,
            String deviceId,
            String deviceEmployeeCode,
            Instant occurredAt,
            String payloadHash) {
        this.tenantId = tenantId;
        this.deviceId = deviceId;
        this.deviceEmployeeCode = deviceEmployeeCode;
        this.occurredAt = occurredAt;
        this.payloadHash = payloadHash;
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

    public String getConnectorId() {
        return connectorId;
    }

    public void setConnectorId(String connectorId) {
        this.connectorId = connectorId;
    }

    public String getExternalEventId() {
        return externalEventId;
    }

    public void setExternalEventId(String externalEventId) {
        this.externalEventId = externalEventId;
    }

    public String getDeviceEmployeeCode() {
        return deviceEmployeeCode;
    }

    public void setDeviceEmployeeCode(String deviceEmployeeCode) {
        this.deviceEmployeeCode = deviceEmployeeCode;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public String getVerificationMethod() {
        return verificationMethod;
    }

    public void setVerificationMethod(String verificationMethod) {
        this.verificationMethod = verificationMethod;
    }

    public String getRawPayload() {
        return rawPayload;
    }

    public void setRawPayload(String rawPayload) {
        this.rawPayload = rawPayload;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public void setPayloadHash(String payloadHash) {
        this.payloadHash = payloadHash;
    }

    public String getNormalizedEventId() {
        return normalizedEventId;
    }

    public void setNormalizedEventId(String normalizedEventId) {
        this.normalizedEventId = normalizedEventId;
    }
}
