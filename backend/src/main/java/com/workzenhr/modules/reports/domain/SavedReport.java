package com.workzenhr.modules.reports.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * A named, re-runnable custom-report definition (issue #114, V67).
 *
 * <p>{@code definitionJson} is the validated builder definition. It is
 * re-validated against the field allowlist on every run, so a saved row can
 * never widen what a field is allowed to read (the allowlist is code, not
 * data). {@code sharedRoles} is a comma-separated list of tenant role codes;
 * null/blank means the report is private to its creator. {@code pinned}
 * drives the pinned strip that stands in for scheduled delivery until a
 * scheduler exists.
 */
@Entity
@Table(name = "saved_report")
public class SavedReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "name")
    private String name;

    @Column(name = "description")
    private String description;

    @Column(name = "definition_json")
    private String definitionJson;

    @Column(name = "shared_roles")
    private String sharedRoles;

    @Column(name = "pinned")
    private boolean pinned;

    @Column(name = "created_by_user_id")
    private String createdByUserId;

    @Column(name = "created_by_email")
    private String createdByEmail;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public SavedReport() {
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDefinitionJson() {
        return definitionJson;
    }

    public void setDefinitionJson(String definitionJson) {
        this.definitionJson = definitionJson;
    }

    public String getSharedRoles() {
        return sharedRoles;
    }

    public void setSharedRoles(String sharedRoles) {
        this.sharedRoles = sharedRoles;
    }

    public boolean isPinned() {
        return pinned;
    }

    public void setPinned(boolean pinned) {
        this.pinned = pinned;
    }

    public String getCreatedByUserId() {
        return createdByUserId;
    }

    public void setCreatedByUserId(String createdByUserId) {
        this.createdByUserId = createdByUserId;
    }

    public String getCreatedByEmail() {
        return createdByEmail;
    }

    public void setCreatedByEmail(String createdByEmail) {
        this.createdByEmail = createdByEmail;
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
