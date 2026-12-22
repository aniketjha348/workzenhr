package com.workzenhr.modules.platformadmin.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Platform-owned role template catalog (V75). */
@Entity
@Table(name = "platform_role_template")
public class PlatformRoleTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "slug", length = 64, nullable = false, unique = true)
    private String slug;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Column(name = "description", length = 512)
    private String description;

    @Column(name = "role_type", length = 48, nullable = false)
    private String roleType = "CUSTOM";

    @Column(name = "permissions_csv", nullable = false)
    private String permissionsCsv = "";

    @Column(name = "is_system", nullable = false)
    private boolean isSystem = false;

    @Column(name = "is_active", nullable = false)
    private boolean isActive = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getRoleType() { return roleType; }
    public void setRoleType(String roleType) { this.roleType = roleType; }
    public String getPermissionsCsv() { return permissionsCsv; }
    public void setPermissionsCsv(String permissionsCsv) { this.permissionsCsv = permissionsCsv; }
    public boolean isSystem() { return isSystem; }
    public void setSystem(boolean system) { isSystem = system; }
    public boolean isActive() { return isActive; }
    public void setActive(boolean active) { isActive = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
