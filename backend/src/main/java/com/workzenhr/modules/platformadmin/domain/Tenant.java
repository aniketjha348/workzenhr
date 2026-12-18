package com.workzenhr.modules.platformadmin.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Port of Prisma {@code Tenant} ({@code D:\hrms\prisma\schema.prisma}).
 * No {@code @@map} in the Prisma schema, so the table name is snake_case
 * per the port convention (see docs/modules/platform-admin.md — physical
 * naming vs the existing PascalCase Postgres tables is a migration risk).
 * <p>
 * {@code Plan}/{@code Subscription}/{@code Payment} are billing-owned and
 * deliberately absent here; this entity is referenced by id only.
 */
@Entity
@Table(name = "tenant", indexes = @Index(name = "idx_tenant_status", columnList = "status"))
public class Tenant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "slug", nullable = false, unique = true)
    private String slug;

    /** ACTIVE | SUSPENDED | DELETED */
    @Column(name = "status", nullable = false)
    private String status = "ACTIVE";

    @Column(name = "owner_name", nullable = false)
    private String ownerName;

    @Column(name = "owner_email", nullable = false)
    private String ownerEmail;

    @Column(name = "industry")
    private String industry;

    @Column(name = "company_size")
    private String companySize;

    @Column(name = "about", columnDefinition = "TEXT")
    private String about;

    @Column(name = "logo_text")
    private String logoText;

    @Column(name = "brand_color", nullable = false)
    private String brandColor = "#059669";

    @Column(name = "custom_domain")
    private String customDomain;

    @Column(name = "domain_verified", nullable = false)
    private boolean domainVerified = false;

    /** Weekday numbers 0=Sun..6=Sat excluded from working-day counts; empty = 7-day week. */
    @Column(name = "weekly_off_days", columnDefinition = "integer[]")
    private Integer[] weeklyOffDays = new Integer[] {0};

    @Column(name = "timezone", nullable = false)
    private String timezone = "Asia/Kolkata";

    /** CALENDAR | FINANCIAL | CUSTOM */
    @Column(name = "leave_year_type", nullable = false)
    private String leaveYearType = "CALENDAR";

    @Column(name = "leave_year_start_month", nullable = false)
    private int leaveYearStartMonth = 1;

    @Column(name = "allow_cross_year_leave", nullable = false)
    private boolean allowCrossYearLeave = true;

    /** ESS tax-declaration lock as "MM-DD" in the financial year's END year. Null = open. */
    @Column(name = "tax_declaration_lock_day_month")
    private String taxDeclarationLockDayMonth;

    /**
     * Per-tenant feature overrides as a JSON object of module feature-flag key
     * -> boolean (V54). Narrow-only: a module is enabled only when the global
     * platform switch is not false AND this override is not false. Null/empty
     * = no overrides.
     */
    @Column(name = "feature_overrides", columnDefinition = "TEXT")
    private String featureOverrides;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Tenant() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public String getOwnerEmail() {
        return ownerEmail;
    }

    public void setOwnerEmail(String ownerEmail) {
        this.ownerEmail = ownerEmail;
    }

    public String getIndustry() {
        return industry;
    }

    public void setIndustry(String industry) {
        this.industry = industry;
    }

    public String getCompanySize() {
        return companySize;
    }

    public void setCompanySize(String companySize) {
        this.companySize = companySize;
    }

    public String getAbout() {
        return about;
    }

    public void setAbout(String about) {
        this.about = about;
    }

    public String getLogoText() {
        return logoText;
    }

    public void setLogoText(String logoText) {
        this.logoText = logoText;
    }

    public String getBrandColor() {
        return brandColor;
    }

    public void setBrandColor(String brandColor) {
        this.brandColor = brandColor;
    }

    public String getCustomDomain() {
        return customDomain;
    }

    public void setCustomDomain(String customDomain) {
        this.customDomain = customDomain;
    }

    public boolean isDomainVerified() {
        return domainVerified;
    }

    public void setDomainVerified(boolean domainVerified) {
        this.domainVerified = domainVerified;
    }

    public Integer[] getWeeklyOffDays() {
        return weeklyOffDays;
    }

    public void setWeeklyOffDays(Integer[] weeklyOffDays) {
        this.weeklyOffDays = weeklyOffDays;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getLeaveYearType() {
        return leaveYearType;
    }

    public void setLeaveYearType(String leaveYearType) {
        this.leaveYearType = leaveYearType;
    }

    public int getLeaveYearStartMonth() {
        return leaveYearStartMonth;
    }

    public void setLeaveYearStartMonth(int leaveYearStartMonth) {
        this.leaveYearStartMonth = leaveYearStartMonth;
    }

    public boolean isAllowCrossYearLeave() {
        return allowCrossYearLeave;
    }

    public void setAllowCrossYearLeave(boolean allowCrossYearLeave) {
        this.allowCrossYearLeave = allowCrossYearLeave;
    }

    public String getTaxDeclarationLockDayMonth() {
        return taxDeclarationLockDayMonth;
    }

    public void setTaxDeclarationLockDayMonth(String taxDeclarationLockDayMonth) {
        this.taxDeclarationLockDayMonth = taxDeclarationLockDayMonth;
    }

    public String getFeatureOverrides() {
        return featureOverrides;
    }

    public void setFeatureOverrides(String featureOverrides) {
        this.featureOverrides = featureOverrides;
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

    public Instant getSuspendedAt() {
        return suspendedAt;
    }

    public void setSuspendedAt(Instant suspendedAt) {
        this.suspendedAt = suspendedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
