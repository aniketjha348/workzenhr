package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One typed custom-field value (V24). {@code entityId} is the employee id in
 * v1 ({@code entityType} is CHECKed to {@code EMPLOYEE}); {@code fieldDefId}
 * references the definition inside the same tenant (composite FK in DB).
 * Exactly one typed column is non-null per row (DB CHECK); the column chosen
 * follows the definition's field type (TEXT/TEXTAREA/SELECT share
 * {@code valueText}). Clearing a value deletes the row — there is
 * deliberately no soft-delete here.
 *
 * <p>Sensitive values live in these same columns; masking is enforced on
 * read by the service layer, not by storage shape.
 */
@Entity
@Table(name = "custom_field_value")
public class CustomFieldValue {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Column(name = "entity_type", length = 32, nullable = false)
    private String entityType = "EMPLOYEE";

    /** Employee id in v1 (plain FK-by-id, composite tenant FK in DB). */
    @Column(name = "entity_id", length = 255, nullable = false)
    private String entityId;

    /** FK-by-id to CustomFieldDef (composite tenant FK in DB). */
    @Column(name = "field_def_id", length = 255, nullable = false)
    private String fieldDefId;

    /** TEXT (max 255), TEXTAREA (max 2000) and SELECT (option) values. */
    @Column(name = "value_text", columnDefinition = "TEXT")
    private String valueText;

    @Column(name = "value_number", precision = 19, scale = 4)
    private BigDecimal valueNumber;

    @Column(name = "value_date")
    private LocalDate valueDate;

    @Column(name = "value_bool")
    private Boolean valueBool;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public CustomFieldValue() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }
    public String getEntityId() { return entityId; }
    public void setEntityId(String entityId) { this.entityId = entityId; }
    public String getFieldDefId() { return fieldDefId; }
    public void setFieldDefId(String fieldDefId) { this.fieldDefId = fieldDefId; }
    public String getValueText() { return valueText; }
    public void setValueText(String valueText) { this.valueText = valueText; }
    public BigDecimal getValueNumber() { return valueNumber; }
    public void setValueNumber(BigDecimal valueNumber) { this.valueNumber = valueNumber; }
    public LocalDate getValueDate() { return valueDate; }
    public void setValueDate(LocalDate valueDate) { this.valueDate = valueDate; }
    public Boolean getValueBool() { return valueBool; }
    public void setValueBool(Boolean valueBool) { this.valueBool = valueBool; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
