package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Employee dependant/nominee row (V15 profile child section).
 * {@code nominee} + {@code nomineePct} (0..100, DB-checked) carry the
 * nomination share; multiple nominees per employee are allowed and their
 * percentages are not summed-enforced here. Soft-deleted via
 * {@code deletedAt}.
 */
@Entity
@Table(name = "employee_dependant")
public class EmployeeDependant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Column(name = "employee_id", length = 255, nullable = false)
    private String employeeId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "relation", length = 64)
    private String relation;

    @Column(name = "date_of_birth", length = 32)
    private String dateOfBirth;

    @Column(name = "is_nominee", nullable = false)
    private Boolean nominee = Boolean.FALSE;

    @Column(name = "nominee_pct")
    private Integer nomineePct;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public EmployeeDependant() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRelation() { return relation; }
    public void setRelation(String relation) { this.relation = relation; }
    public String getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(String dateOfBirth) { this.dateOfBirth = dateOfBirth; }
    public Boolean getNominee() { return nominee; }
    public void setNominee(Boolean nominee) { this.nominee = nominee; }
    public Integer getNomineePct() { return nomineePct; }
    public void setNomineePct(Integer nomineePct) { this.nomineePct = nomineePct; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
