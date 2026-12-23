package com.workzenhr.modules.billing.application;

/**
 * Aggregate outcome of one billing-lifecycle pass.
 *
 * @param scanned          tenants/subscriptions examined
 * @param trialsExpired    trials moved to PAST_DUE
 * @param pastDue          subscriptions that entered/healed the PAST_DUE state
 * @param downgraded       subscriptions moved to the free Starter plan
 * @param scheduledApplied scheduled plan changes applied at period end
 * @param remindersSent    reminder mails accepted by the transport
 * @param remindersSkipped reminder mails not sent (mail missing/failed; retried next run)
 * @param failed           tenants that threw and were isolated
 */
public record BillingLifecycleSummary(
        int scanned,
        int trialsExpired,
        int pastDue,
        int downgraded,
        int scheduledApplied,
        int remindersSent,
        int remindersSkipped,
        int failed) {

    public static BillingLifecycleSummary empty() {
        return new BillingLifecycleSummary(0, 0, 0, 0, 0, 0, 0, 0);
    }

    /** Add another tenant's summary (job aggregation). */
    public BillingLifecycleSummary plus(BillingLifecycleSummary other) {
        if (other == null) {
            return this;
        }
        return new BillingLifecycleSummary(
                scanned + other.scanned,
                trialsExpired + other.trialsExpired,
                pastDue + other.pastDue,
                downgraded + other.downgraded,
                scheduledApplied + other.scheduledApplied,
                remindersSent + other.remindersSent,
                remindersSkipped + other.remindersSkipped,
                failed + other.failed);
    }
}
