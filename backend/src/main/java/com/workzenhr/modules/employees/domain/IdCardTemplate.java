package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Tenant-scoped employee ID card design template (V73). */
@Entity
@Table(name = "id_card_template")
public class IdCardTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Column(name = "subtitle", length = 160)
    private String subtitle;

    @Column(name = "accent_color", length = 16, nullable = false)
    private String accentColor = "#2563EB";

    @Column(name = "validity_months", nullable = false)
    private int validityMonths = 24;

    @Column(name = "show_department", nullable = false)
    private boolean showDepartment = true;

    @Column(name = "show_designation", nullable = false)
    private boolean showDesignation = true;

    @Column(name = "show_blood_group", nullable = false)
    private boolean showBloodGroup = false;

    @Column(name = "show_phone", nullable = false)
    private boolean showPhone = true;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSubtitle() { return subtitle; }
    public void setSubtitle(String subtitle) { this.subtitle = subtitle; }
    public String getAccentColor() { return accentColor; }
    public void setAccentColor(String accentColor) { this.accentColor = accentColor; }
    public int getValidityMonths() { return validityMonths; }
    public void setValidityMonths(int validityMonths) { this.validityMonths = validityMonths; }
    public boolean isShowDepartment() { return showDepartment; }
    public void setShowDepartment(boolean showDepartment) { this.showDepartment = showDepartment; }
    public boolean isShowDesignation() { return showDesignation; }
    public void setShowDesignation(boolean showDesignation) { this.showDesignation = showDesignation; }
    public boolean isShowBloodGroup() { return showBloodGroup; }
    public void setShowBloodGroup(boolean showBloodGroup) { this.showBloodGroup = showBloodGroup; }
    public boolean isShowPhone() { return showPhone; }
    public void setShowPhone(boolean showPhone) { this.showPhone = showPhone; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean aDefault) { isDefault = aDefault; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
