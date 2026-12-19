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
 * Read receipt for an announcement: one row per member who has seen it.
 * Distinct from {@link AnnouncementAck} (an explicit acknowledgement) so
 * admins can compare read vs acknowledged.
 */
@Entity
@Table(name = "announcement_reads",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_announcement_reads_announcement_user",
                        columnNames = {"announcement_id", "user_id"})
        },
        indexes = {
                @Index(name = "idx_announcement_reads_tenant_announcement",
                        columnList = "tenant_id, announcement_id")
        })
public class AnnouncementRead {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "announcement_id", nullable = false)
    private String announcementId;

    /** TenantUser id. */
    @Column(name = "user_id", nullable = false)
    private String userId;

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

    public String getAnnouncementId() {
        return announcementId;
    }

    public void setAnnouncementId(String announcementId) {
        this.announcementId = announcementId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
