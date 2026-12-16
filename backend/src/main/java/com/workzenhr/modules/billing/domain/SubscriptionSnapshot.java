package com.workzenhr.modules.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Prisma {@code SubscriptionSnapshot} (schema.prisma:184-205). Immutable
 * entitlement/terms freeze for a subscription; table
 * {@code subscription_snapshots} (no {@code @@map} in Prisma).
 */
@Entity
@Table(name = "subscription_snapshots")
public class SubscriptionSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "subscription_id", nullable = false)
    private String subscriptionId;

    @Column(name = "plan_id", nullable = false)
    private String planId;

    @Column(name = "plan_version", nullable = false)
    private int planVersion;

    @Column(name = "pricing_model", nullable = false)
    private String pricingModel;

    @Column(name = "per_seat_monthly_paise", nullable = false)
    private int perSeatMonthlyPaise;

    @Column(name = "per_seat_yearly_paise", nullable = false)
    private int perSeatYearlyPaise;

    @Column(name = "included_seats", nullable = false)
    private int includedSeats;

    @Column(name = "max_seats", nullable = false)
    private int maxSeats;

    @Column(name = "annual_policy", nullable = false)
    private String annualPolicy;

    @Column(name = "tiers_json", nullable = false, columnDefinition = "TEXT")
    private String tiersJson;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String modules;

    @Column(nullable = false)
    private String reason;

    @Column(name = "created_by_email")
    private String createdByEmail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public SubscriptionSnapshot() {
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

    public String getSubscriptionId() {
        return subscriptionId;
    }

    public void setSubscriptionId(String subscriptionId) {
        this.subscriptionId = subscriptionId;
    }

    public String getPlanId() {
        return planId;
    }

    public void setPlanId(String planId) {
        this.planId = planId;
    }

    public int getPlanVersion() {
        return planVersion;
    }

    public void setPlanVersion(int planVersion) {
        this.planVersion = planVersion;
    }

    public String getPricingModel() {
        return pricingModel;
    }

    public void setPricingModel(String pricingModel) {
        this.pricingModel = pricingModel;
    }

    public int getPerSeatMonthlyPaise() {
        return perSeatMonthlyPaise;
    }

    public void setPerSeatMonthlyPaise(int perSeatMonthlyPaise) {
        this.perSeatMonthlyPaise = perSeatMonthlyPaise;
    }

    public int getPerSeatYearlyPaise() {
        return perSeatYearlyPaise;
    }

    public void setPerSeatYearlyPaise(int perSeatYearlyPaise) {
        this.perSeatYearlyPaise = perSeatYearlyPaise;
    }

    public int getIncludedSeats() {
        return includedSeats;
    }

    public void setIncludedSeats(int includedSeats) {
        this.includedSeats = includedSeats;
    }

    public int getMaxSeats() {
        return maxSeats;
    }

    public void setMaxSeats(int maxSeats) {
        this.maxSeats = maxSeats;
    }

    public String getAnnualPolicy() {
        return annualPolicy;
    }

    public void setAnnualPolicy(String annualPolicy) {
        this.annualPolicy = annualPolicy;
    }

    public String getTiersJson() {
        return tiersJson;
    }

    public void setTiersJson(String tiersJson) {
        this.tiersJson = tiersJson;
    }

    public String getModules() {
        return modules;
    }

    public void setModules(String modules) {
        this.modules = modules;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getCreatedByEmail() {
        return createdByEmail;
    }

    public void setCreatedByEmail(String createdByEmail) {
        this.createdByEmail = createdByEmail;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
