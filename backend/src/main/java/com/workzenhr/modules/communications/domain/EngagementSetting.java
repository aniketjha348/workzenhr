package com.workzenhr.modules.communications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Tenant-level engagement feed settings (issue #117). Missing row = defaults. */
@Entity
@Table(name = "engagement_settings")
public class EngagementSetting {

    @Id
    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "greetings_enabled", nullable = false)
    private boolean greetingsEnabled = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public EngagementSetting() {
    }

    public EngagementSetting(String tenantId, boolean greetingsEnabled, Instant updatedAt) {
        this.tenantId = tenantId;
        this.greetingsEnabled = greetingsEnabled;
        this.updatedAt = updatedAt;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public boolean isGreetingsEnabled() {
        return greetingsEnabled;
    }

    public void setGreetingsEnabled(boolean greetingsEnabled) {
        this.greetingsEnabled = greetingsEnabled;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
