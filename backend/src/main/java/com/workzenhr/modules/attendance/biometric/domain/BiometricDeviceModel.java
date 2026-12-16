package com.workzenhr.modules.attendance.biometric.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * Global vendor/model catalogue row (no tenant_id) — seeded by
 * V7__biometric_integration.sql. Verification is honest: physical vendors
 * stay {@code PENDING} until a named model+firmware passes the lab e2e in
 * BIOMETRIC_TESTING.md; the generic-push row is {@code SIMULATOR_VERIFIED}
 * (platform contract only, never hardware evidence).
 */
@Entity
@Table(
        name = "biometric_device_models",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_biometric_device_models_vendor_model_protocol",
                columnNames = {"vendor", "model", "protocol"}))
public class BiometricDeviceModel {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "vendor", nullable = false)
    private String vendor;

    @Column(name = "model", nullable = false)
    private String model;

    @Column(name = "protocol", nullable = false)
    private String protocol;

    @Column(name = "supported_methods")
    private String supportedMethods;

    @Column(name = "firmware_support")
    private String firmwareSupport;

    @Column(name = "verification_status", nullable = false)
    private String verificationStatus;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BiometricDeviceModel() {
    }

    public BiometricDeviceModel(
            String id,
            String vendor,
            String model,
            String protocol,
            String supportedMethods,
            String firmwareSupport,
            String verificationStatus,
            String notes) {
        this.id = id;
        this.vendor = vendor;
        this.model = model;
        this.protocol = protocol;
        this.supportedMethods = supportedMethods;
        this.firmwareSupport = firmwareSupport;
        this.verificationStatus = verificationStatus;
        this.notes = notes;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getVendor() {
        return vendor;
    }

    public void setVendor(String vendor) {
        this.vendor = vendor;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    public String getSupportedMethods() {
        return supportedMethods;
    }

    public void setSupportedMethods(String supportedMethods) {
        this.supportedMethods = supportedMethods;
    }

    public String getFirmwareSupport() {
        return firmwareSupport;
    }

    public void setFirmwareSupport(String firmwareSupport) {
        this.firmwareSupport = firmwareSupport;
    }

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(String verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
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
