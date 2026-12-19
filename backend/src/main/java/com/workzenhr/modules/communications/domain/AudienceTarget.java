package com.workzenhr.modules.communications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * One custom-audience target shared by announcements and polls.
 * {@code ownerType} names the aggregate ({@code ANNOUNCEMENT} | {@code POLL}),
 * {@code ownerId} its id, and {@code targetType}/{@code targetId} point at an
 * organization row ({@code DEPARTMENT} | {@code LOCATION} | {@code DESIGNATION}).
 * No cross-module FK: org rows are employees-owned.
 */
@Entity
@Table(name = "audience_targets",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_audience_targets_owner_target",
                        columnNames = {"owner_type", "owner_id", "target_type", "target_id"})
        },
        indexes = {
                @Index(name = "idx_audience_targets_tenant_owner",
                        columnList = "tenant_id, owner_type, owner_id")
        })
public class AudienceTarget {

    public static final String OWNER_ANNOUNCEMENT = "ANNOUNCEMENT";
    public static final String OWNER_POLL = "POLL";
    public static final String TYPE_DEPARTMENT = "DEPARTMENT";
    public static final String TYPE_LOCATION = "LOCATION";
    public static final String TYPE_DESIGNATION = "DESIGNATION";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "owner_type", nullable = false)
    private String ownerType;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Column(name = "target_type", nullable = false)
    private String targetType;

    @Column(name = "target_id", nullable = false)
    private String targetId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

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

    public String getOwnerType() {
        return ownerType;
    }

    public void setOwnerType(String ownerType) {
        this.ownerType = ownerType;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public String getTargetType() {
        return targetType;
    }

    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    public String getTargetId() {
        return targetId;
    }

    public void setTargetId(String targetId) {
        this.targetId = targetId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
