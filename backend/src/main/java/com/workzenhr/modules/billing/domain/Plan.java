package com.workzenhr.modules.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Prisma {@code Plan} (schema.prisma:133-158). No {@code @@map}, so the table
 * uses the snake_case name {@code plans}; columns are snake_case too.
 * JSON columns ({@code tiersJson}, {@code features}, {@code modules}) stay
 * {@code String} TEXT, exactly as stored by Prisma.
 */
@Entity
@Table(name = "plans")
public class Plan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, unique = true)
    private String key;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "price_monthly", nullable = false)
    private int priceMonthly;

    @Column(name = "price_yearly", nullable = false)
    private int priceYearly;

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

    @Column(nullable = false)
    private int version;

    @Column(name = "max_employees", nullable = false)
    private int maxEmployees;

    @Column(nullable = true, columnDefinition = "TEXT")
    private String modules;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String features;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "is_popular", nullable = false)
    private boolean isPopular;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Plan() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public int getPriceMonthly() {
        return priceMonthly;
    }

    public void setPriceMonthly(int priceMonthly) {
        this.priceMonthly = priceMonthly;
    }

    public int getPriceYearly() {
        return priceYearly;
    }

    public void setPriceYearly(int priceYearly) {
        this.priceYearly = priceYearly;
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

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public int getMaxEmployees() {
        return maxEmployees;
    }

    public void setMaxEmployees(int maxEmployees) {
        this.maxEmployees = maxEmployees;
    }

    public String getModules() {
        return modules;
    }

    public void setModules(String modules) {
        this.modules = modules;
    }

    public String getFeatures() {
        return features;
    }

    public void setFeatures(String features) {
        this.features = features;
    }

    public boolean isActive() {
        return isActive;
    }

    public void setActive(boolean active) {
        isActive = active;
    }

    public boolean isPopular() {
        return isPopular;
    }

    public void setPopular(boolean popular) {
        isPopular = popular;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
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
