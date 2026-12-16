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
 * Normalized biometric event (Wave BF) — the auditable outcome of one raw
 * punch: APPLIED to an attendance_record, DUPLICATE of an earlier ingest,
 * UNMAPPED (no employee), FAILED validation, or CONFLICT (would require
 * overwriting finalized/corrected attendance or has no open session).
 * {@code employee_id} is nullable exactly for UNMAPPED rows.
 */
@Entity
@Table(name = "biometric_attendance_events")
public class BiometricAttendanceEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "raw_event_id", nullable = false)
    private String rawEventId;

    @Column(name = "device_id", nullable = false)
    private String deviceId;

    @Column(name = "employee_id")
    private String employeeId;

    @Column(name = "device_employee_code", nullable = false)
    private String deviceEmployeeCode;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false)
    private PunchKind eventType = PunchKind.UNKNOWN;

    @Column(name = "verification_method", nullable = false)
    private String verificationMethod = VerificationMethod.UNKNOWN.name();

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private EventStatus status;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "attendance_record_id")
    private String attendanceRecordId;

    @Column(name = "interpreter_version", nullable = false)
    private Integer interpreterVersion = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public BiometricAttendanceEvent() {
    }

    public BiometricAttendanceEvent(
            String tenantId, String rawEventId, String deviceId, String deviceEmployeeCode, Instant occurredAt) {
        this.tenantId = tenantId;
        this.rawEventId = rawEventId;
        this.deviceId = deviceId;
        this.deviceEmployeeCode = deviceEmployeeCode;
        this.occurredAt = occurredAt;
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

    public String getRawEventId() {
        return rawEventId;
    }

    public void setRawEventId(String rawEventId) {
        this.rawEventId = rawEventId;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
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

    public PunchKind getEventType() {
        return eventType;
    }

    public void setEventType(PunchKind eventType) {
        this.eventType = eventType;
    }

    public String getVerificationMethod() {
        return verificationMethod;
    }

    public void setVerificationMethod(String verificationMethod) {
        this.verificationMethod = verificationMethod;
    }

    public EventStatus getStatus() {
        return status;
    }

    public void setStatus(EventStatus status) {
        this.status = status;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
    }

    public String getAttendanceRecordId() {
        return attendanceRecordId;
    }

    public void setAttendanceRecordId(String attendanceRecordId) {
        this.attendanceRecordId = attendanceRecordId;
    }

    public Integer getInterpreterVersion() {
        return interpreterVersion;
    }

    public void setInterpreterVersion(Integer interpreterVersion) {
        this.interpreterVersion = interpreterVersion;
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
