package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * Prisma {@code Department} — employees-owned (organization kind
 * {@code departments}). {@code headEmployeeId} is a FK-by-id to Employee;
 * {@code location} is free text in the source schema, NOT an OfficeLocation FK.
 */
@Entity
@Table(name = "department", uniqueConstraints = @UniqueConstraint(name = "uk_department_tenant_name", columnNames = {"tenant_id", "name"}))
public class Department {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "description", length = 512)
    private String description;

    /** FK-by-id to Employee (department head, this module). */
    @Column(name = "head_employee_id", length = 255)
    private String headEmployeeId;

    /** Free-text location label (Prisma String), not an FK. */
    @Column(name = "location", length = 512)
    private String location;

    /**
     * FK-by-id to the parent Department (this module, V15). Null = root
     * department; every pre-V15 row is a root, so the flat list is unchanged.
     * Length 64 matches department.id (V1 family, see V15 migration note).
     */
    @Column(name = "parent_id", length = 64)
    private String parentId;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Department() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getHeadEmployeeId() { return headEmployeeId; }
    public void setHeadEmployeeId(String headEmployeeId) { this.headEmployeeId = headEmployeeId; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getParentId() { return parentId; }
    public void setParentId(String parentId) { this.parentId = parentId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
