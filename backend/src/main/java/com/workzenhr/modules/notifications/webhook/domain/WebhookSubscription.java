package com.workzenhr.modules.notifications.webhook.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Tenant-owned webhook subscription (V12): an event type plus a receiver URL.
 * Active subscriptions receive one {@link WebhookDelivery} outbox row per
 * enqueued event.
 *
 * <p><b>Secret:</b> {@code signingSecret} holds the shared HMAC secret in
 * recoverable form — unlike biometric connector tokens (hash-only, because the
 * server only verifies them), webhook signing needs the key itself to produce
 * {@code HMAC-SHA256(payload)} signatures the receiver verifies. It is never
 * exposed by the read DTOs; it is returned exactly once, in the create
 * response. See the V12 migration header for the full tradeoff and the
 * rotation consequence of a database dump.
 */
@Entity
@Table(
        name = "webhook_subscription",
        indexes = {
                @Index(name = "idx_webhook_subscription_tenant_event_active",
                        columnList = "tenant_id, event_type, is_active")
        }
)
public class WebhookSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "name", length = 128)
    private String name;

    @Column(name = "event_type", nullable = false, length = 128)
    private String eventType;

    @Column(name = "target_url", nullable = false, length = 1024)
    private String targetUrl;

    /** Shared HMAC secret, server-side only; never serialised after create. */
    @Column(name = "signing_secret", nullable = false)
    private String signingSecret;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public WebhookSubscription() {
    }

    public WebhookSubscription(String tenantId, String name, String eventType,
                               String targetUrl, String signingSecret, String createdBy) {
        this.tenantId = tenantId;
        this.name = name;
        this.eventType = eventType;
        this.targetUrl = targetUrl;
        this.signingSecret = signingSecret;
        this.createdBy = createdBy;
        this.active = true;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PrePersist
    void onPrePersist() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void onPreUpdate() {
        updatedAt = Instant.now();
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public void setTargetUrl(String targetUrl) {
        this.targetUrl = targetUrl;
    }

    public String getSigningSecret() {
        return signingSecret;
    }

    public void setSigningSecret(String signingSecret) {
        this.signingSecret = signingSecret;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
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
