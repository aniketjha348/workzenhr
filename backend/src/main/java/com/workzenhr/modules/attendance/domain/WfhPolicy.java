package com.workzenhr.modules.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * Tenant-level Work From Home policy (V52, issue #64). One row per tenant;
 * tenants that never saved a policy are served the service defaults
 * ({@code enabled=true, maxDaysPerRequest=5, maxDaysPerMonth=10,
 * minNoticeDays=0, allowHalfDay=true, requireReason=true}) without forcing a
 * write on first read.
 */
@Entity
@Table(name = "wfh_policy")
public class WfhPolicy {

    public static final int DEFAULT_MAX_DAYS_PER_REQUEST = 5;
    public static final int DEFAULT_MAX_DAYS_PER_MONTH = 10;
    public static final int DEFAULT_MIN_NOTICE_DAYS = 0;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false, unique = true)
    private String tenantId;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "max_days_per_request", nullable = false)
    private int maxDaysPerRequest = DEFAULT_MAX_DAYS_PER_REQUEST;

    @Column(name = "max_days_per_month", nullable = false)
    private int maxDaysPerMonth = DEFAULT_MAX_DAYS_PER_MONTH;

    @Column(name = "min_notice_days", nullable = false)
    private int minNoticeDays = DEFAULT_MIN_NOTICE_DAYS;

    @Column(name = "allow_half_day", nullable = false)
    private boolean allowHalfDay = true;

    @Column(name = "require_reason", nullable = false)
    private boolean requireReason = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public WfhPolicy() {
    }

    public WfhPolicy(String tenantId) {
        this.tenantId = tenantId;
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

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxDaysPerRequest() {
        return maxDaysPerRequest;
    }

    public void setMaxDaysPerRequest(int maxDaysPerRequest) {
        this.maxDaysPerRequest = maxDaysPerRequest;
    }

    public int getMaxDaysPerMonth() {
        return maxDaysPerMonth;
    }

    public void setMaxDaysPerMonth(int maxDaysPerMonth) {
        this.maxDaysPerMonth = maxDaysPerMonth;
    }

    public int getMinNoticeDays() {
        return minNoticeDays;
    }

    public void setMinNoticeDays(int minNoticeDays) {
        this.minNoticeDays = minNoticeDays;
    }

    public boolean isAllowHalfDay() {
        return allowHalfDay;
    }

    public void setAllowHalfDay(boolean allowHalfDay) {
        this.allowHalfDay = allowHalfDay;
    }

    public boolean isRequireReason() {
        return requireReason;
    }

    public void setRequireReason(boolean requireReason) {
        this.requireReason = requireReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
