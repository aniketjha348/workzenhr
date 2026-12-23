package com.workzenhr.modules.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Prisma {@code Subscription} (schema.prisma:160-180). No {@code @@map}, so
 * the table is {@code subscriptions}. {@code planId} is kept as a scalar FK
 * column (Prisma {@code planId}); {@code tenantId} is unique (one subscription
 * per tenant). Tenant/plan display fields are stitched into DTOs by the
 * service layer, not stored here.
 */
@Entity
@Table(name = "subscriptions")
public class Subscription {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false, unique = true)
    private String tenantId;

    @Column(name = "plan_id", nullable = false)
    private String planId;

    @Column(nullable = false)
    private String status;

    @Column(name = "billing_cycle", nullable = false)
    private String billingCycle;

    @Column(nullable = false)
    private int seats;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "trial_ends_at")
    private Instant trialEndsAt;

    @Column(name = "current_period_end", nullable = false)
    private Instant currentPeriodEnd;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    /** Cancel requested: access continues until the period ends, then Starter. */
    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd;

    /** Downgrade scheduled for the end of the current period. */
    @Column(name = "scheduled_plan_id")
    private String scheduledPlanId;

    @Column(name = "scheduled_seats")
    private Integer scheduledSeats;

    @Column(name = "scheduled_billing_cycle")
    private String scheduledBillingCycle;

    /** End of the dunning grace window after a failed/expired payment. */
    @Column(name = "grace_ends_at")
    private Instant graceEndsAt;

    @Column(name = "trial_reminder_sent_at")
    private Instant trialReminderSentAt;

    @Column(name = "renewal_reminder_sent_at")
    private Instant renewalReminderSentAt;

    @Column(name = "payment_failed_reminder_sent_at")
    private Instant paymentFailedReminderSentAt;

    @Column(name = "expiry_reminder_sent_at")
    private Instant expiryReminderSentAt;

    /** How the current plan was assigned: null = self-serve/legacy, MANUAL or COMPED. */
    @Column(name = "assignment_source")
    private String assignmentSource;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Subscription() {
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

    public String getPlanId() {
        return planId;
    }

    public void setPlanId(String planId) {
        this.planId = planId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getBillingCycle() {
        return billingCycle;
    }

    public void setBillingCycle(String billingCycle) {
        this.billingCycle = billingCycle;
    }

    public int getSeats() {
        return seats;
    }

    public void setSeats(int seats) {
        this.seats = seats;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getTrialEndsAt() {
        return trialEndsAt;
    }

    public void setTrialEndsAt(Instant trialEndsAt) {
        this.trialEndsAt = trialEndsAt;
    }

    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    public void setCurrentPeriodEnd(Instant currentPeriodEnd) {
        this.currentPeriodEnd = currentPeriodEnd;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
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

    public boolean isCancelAtPeriodEnd() {
        return cancelAtPeriodEnd;
    }

    public void setCancelAtPeriodEnd(boolean cancelAtPeriodEnd) {
        this.cancelAtPeriodEnd = cancelAtPeriodEnd;
    }

    public String getScheduledPlanId() {
        return scheduledPlanId;
    }

    public void setScheduledPlanId(String scheduledPlanId) {
        this.scheduledPlanId = scheduledPlanId;
    }

    public Integer getScheduledSeats() {
        return scheduledSeats;
    }

    public void setScheduledSeats(Integer scheduledSeats) {
        this.scheduledSeats = scheduledSeats;
    }

    public String getScheduledBillingCycle() {
        return scheduledBillingCycle;
    }

    public void setScheduledBillingCycle(String scheduledBillingCycle) {
        this.scheduledBillingCycle = scheduledBillingCycle;
    }

    public Instant getGraceEndsAt() {
        return graceEndsAt;
    }

    public void setGraceEndsAt(Instant graceEndsAt) {
        this.graceEndsAt = graceEndsAt;
    }

    public Instant getTrialReminderSentAt() {
        return trialReminderSentAt;
    }

    public void setTrialReminderSentAt(Instant trialReminderSentAt) {
        this.trialReminderSentAt = trialReminderSentAt;
    }

    public Instant getRenewalReminderSentAt() {
        return renewalReminderSentAt;
    }

    public void setRenewalReminderSentAt(Instant renewalReminderSentAt) {
        this.renewalReminderSentAt = renewalReminderSentAt;
    }

    public Instant getPaymentFailedReminderSentAt() {
        return paymentFailedReminderSentAt;
    }

    public void setPaymentFailedReminderSentAt(Instant paymentFailedReminderSentAt) {
        this.paymentFailedReminderSentAt = paymentFailedReminderSentAt;
    }

    public Instant getExpiryReminderSentAt() {
        return expiryReminderSentAt;
    }

    public void setExpiryReminderSentAt(Instant expiryReminderSentAt) {
        this.expiryReminderSentAt = expiryReminderSentAt;
    }

    public String getAssignmentSource() {
        return assignmentSource;
    }

    public void setAssignmentSource(String assignmentSource) {
        this.assignmentSource = assignmentSource;
    }
}
