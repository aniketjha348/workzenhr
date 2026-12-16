package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Tenant-defined custom field definition (V24, employee-scoped v1).
 * {@code entityType} is CHECKed to {@code EMPLOYEE} in the database until
 * other entity types are admitted. {@code optionsJson} holds the SELECT
 * options as a JSON string array (null for every other field type, enforced
 * by a DB CHECK as well as the service). {@code fieldKey} is immutable once
 * created. Delete is soft ({@code deletedAt}); a deleted key may be reused.
 */
@Entity
@Table(name = "custom_field_def")
public class CustomFieldDef {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Column(name = "entity_type", length = 32, nullable = false)
    private String entityType = "EMPLOYEE";

    @Column(name = "field_key", length = 64, nullable = false)
    private String fieldKey;

    @Column(name = "label", length = 255, nullable = false)
    private String label;

    /** TEXT | NUMBER | DATE | BOOLEAN | SELECT | TEXTAREA (DB CHECK). */
    @Column(name = "field_type", length = 32, nullable = false)
    private String fieldType;

    /** JSON string array of SELECT options; null unless fieldType is SELECT. */
    @Column(name = "options_json", columnDefinition = "TEXT")
    private String optionsJson;

    @Column(name = "is_required", nullable = false)
    private Boolean required = Boolean.FALSE;

    @Column(name = "is_sensitive", nullable = false)
    private Boolean sensitive = Boolean.FALSE;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(name = "is_active", nullable = false)
    private Boolean active = Boolean.TRUE;

    /**
     * Presentation grouping label (V33); null = no explicit section (clients
     * fall back to a default "Details" heading). Backend ordering is
     * unaffected ({@code sortOrder}/{@code fieldKey}); clients group by this.
     */
    @Column(name = "section", length = 255)
    private String section;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public CustomFieldDef() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }
    public String getFieldKey() { return fieldKey; }
    public void setFieldKey(String fieldKey) { this.fieldKey = fieldKey; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public String getFieldType() { return fieldType; }
    public void setFieldType(String fieldType) { this.fieldType = fieldType; }
    public String getOptionsJson() { return optionsJson; }
    public void setOptionsJson(String optionsJson) { this.optionsJson = optionsJson; }
    public Boolean getRequired() { return required; }
    public void setRequired(Boolean required) { this.required = required; }
    public Boolean getSensitive() { return sensitive; }
    public void setSensitive(Boolean sensitive) { this.sensitive = sensitive; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public String getSection() { return section; }
    public void setSection(String section) { this.section = section; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
