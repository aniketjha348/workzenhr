package com.workzenhr.modules.approvals.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * A time-boxed handover of approval decisions from one tenant user to another
 * (out-of-office delegation, issue #111). Port of the Prisma
 * {@code ApprovalDelegation} model introduced with V58.
 *
 * <p>The approval step keeps its original approver; the chain engine consults
 * an active delegation when authorising a decision, so the audit trail still
 * names the person the step was assigned to. {@code module} narrows the
 * handover to one approval module; null means every module. Revocation is a
 * soft {@code revokedAt} stamp, never a delete.
 */
@Entity
@Table(name = "approval_delegation")
public class ApprovalDelegation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "delegator_user_id")
    private String delegatorUserId;

    @Column(name = "delegator_email")
    private String delegatorEmail;

    @Column(name = "delegate_user_id")
    private String delegateUserId;

    @Column(name = "delegate_email")
    private String delegateEmail;

    /** Optional module scope (an {@link ApprovalModule} name); null = all modules. */
    @Column(name = "module")
    private String module;

    @Column(name = "note")
    private String note;

    @Column(name = "starts_at")
    private LocalDateTime startsAt;

    @Column(name = "ends_at")
    private LocalDateTime endsAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public ApprovalDelegation() {
    }

    /** True when the window contains {@code at} and the row was not revoked. */
    public boolean isActiveAt(LocalDateTime at) {
        return revokedAt == null
                && startsAt != null && endsAt != null
                && !at.isBefore(startsAt) && at.isBefore(endsAt);
    }

    /** True when this delegation covers the given approval module. */
    public boolean coversModule(ApprovalModule candidate) {
        return module == null || module.isBlank()
                || (candidate != null && module.equals(candidate.name()));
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

    public String getDelegatorUserId() {
        return delegatorUserId;
    }

    public void setDelegatorUserId(String delegatorUserId) {
        this.delegatorUserId = delegatorUserId;
    }

    public String getDelegatorEmail() {
        return delegatorEmail;
    }

    public void setDelegatorEmail(String delegatorEmail) {
        this.delegatorEmail = delegatorEmail;
    }

    public String getDelegateUserId() {
        return delegateUserId;
    }

    public void setDelegateUserId(String delegateUserId) {
        this.delegateUserId = delegateUserId;
    }

    public String getDelegateEmail() {
        return delegateEmail;
    }

    public void setDelegateEmail(String delegateEmail) {
        this.delegateEmail = delegateEmail;
    }

    public String getModule() {
        return module;
    }

    public void setModule(String module) {
        this.module = module;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public LocalDateTime getStartsAt() {
        return startsAt;
    }

    public void setStartsAt(LocalDateTime startsAt) {
        this.startsAt = startsAt;
    }

    public LocalDateTime getEndsAt() {
        return endsAt;
    }

    public void setEndsAt(LocalDateTime endsAt) {
        this.endsAt = endsAt;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(LocalDateTime revokedAt) {
        this.revokedAt = revokedAt;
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
