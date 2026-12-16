package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Prisma {@code EmployeeEvent} — employees-owned audit/history row written by
 * the employee create/patch/lifecycle/import services.
 * Type: HIRED | STATUS_CHANGE | PROMOTION | SALARY_REVISION | EXIT | NOTE.
 * SALARY_REVISION detail text embeds rupee amounts: the detail endpoint only
 * exposes it to salary-permitted callers or the employee themself.
 */
@Entity
@Table(name = "employee_event")
public class EmployeeEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    /** FK-by-id to Employee (this module). */
    @Column(name = "employee_id", length = 64, nullable = false)
    private String employeeId;

    @Column(name = "type", length = 64, nullable = false)
    private String type;

    @Column(name = "detail", length = 2000)
    private String detail;

    @Column(name = "actor_email", length = 255)
    private String actorEmail;

    @Column(name = "created_at")
    private Instant createdAt;

    public EmployeeEvent() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public String getActorEmail() { return actorEmail; }
    public void setActorEmail(String actorEmail) { this.actorEmail = actorEmail; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
