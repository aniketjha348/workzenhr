package com.workzenhr.modules.communications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * Prisma {@code Ticket} - employee support ticket (helpdesk). Table keeps
 * the Prisma-derived snake_case name {@code tickets}. The requester is a
 * plain employee-id column (cross-module Employee relation in Prisma is not
 * imported here); requester name/code are DTO-only fields resolved by the
 * future service implementation. No soft delete in Prisma.
 */
@Entity
@Table(name = "tickets",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_tickets_tenant_code", columnNames = {"tenant_id", "code"})
        },
        indexes = {
                @Index(name = "idx_tickets_tenant_status_created", columnList = "tenant_id, status, created_at"),
                @Index(name = "idx_tickets_tenant_requester", columnList = "tenant_id, requester_employee_id"),
                @Index(name = "idx_tickets_tenant_assignee_status", columnList = "tenant_id, assignee_user_id, status")
        })
public class HelpdeskTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    /** Per-tenant sequence, e.g. #1042. Unique with tenantId. */
    @Column(name = "code", nullable = false)
    private int code;

    @Column(name = "subject", nullable = false)
    private String subject;

    @Column(name = "body", nullable = false, columnDefinition = "TEXT")
    private String body;

    /** GENERAL | PAYROLL | LEAVE | IT | HR_POLICY | FACILITIES */
    @Column(name = "category", nullable = false)
    private String category = "GENERAL";

    /** LOW | NORMAL | HIGH */
    @Column(name = "priority", nullable = false)
    private String priority = "NORMAL";

    /** OPEN | IN_PROGRESS | RESOLVED | CLOSED */
    @Column(name = "status", nullable = false)
    private String status = "OPEN";

    @Column(name = "requester_employee_id", nullable = false)
    private String requesterEmployeeId;

    /** TenantUser id (plain ref, mirrors Notification.userId in Prisma). */
    @Column(name = "assignee_user_id")
    private String assigneeUserId;

    @Column(name = "assignee_email")
    private String assigneeEmail;

    @Column(name = "resolution", columnDefinition = "TEXT")
    private String resolution;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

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

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getRequesterEmployeeId() {
        return requesterEmployeeId;
    }

    public void setRequesterEmployeeId(String requesterEmployeeId) {
        this.requesterEmployeeId = requesterEmployeeId;
    }

    public String getAssigneeUserId() {
        return assigneeUserId;
    }

    public void setAssigneeUserId(String assigneeUserId) {
        this.assigneeUserId = assigneeUserId;
    }

    public String getAssigneeEmail() {
        return assigneeEmail;
    }

    public void setAssigneeEmail(String assigneeEmail) {
        this.assigneeEmail = assigneeEmail;
    }

    public String getResolution() {
        return resolution;
    }

    public void setResolution(String resolution) {
        this.resolution = resolution;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(Instant closedAt) {
        this.closedAt = closedAt;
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
