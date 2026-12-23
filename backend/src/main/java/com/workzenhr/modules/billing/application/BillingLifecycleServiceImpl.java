package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.calculators.PlanPricingFacts;
import com.workzenhr.modules.billing.calculators.SubscriptionPeriodCalculator;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.TenantContactPort;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Billing lifecycle state machine (builder-check resolution 6):
 *
 * <ul>
 *   <li>Starter (any zero-priced plan) stays ACTIVE with no trial and a
 *       perpetual period: it can never be locked out.</li>
 *   <li>A paid trial ends into PAST_DUE and a 7-day grace, then downgrades to
 *       Starter (never a permanent lockout).</li>
 *   <li>Cancel and scheduled downgrades take effect at period end.</li>
 *   <li>An unpaid paid period becomes PAST_DUE and dunning mail starts.</li>
 *   <li>Reminder timestamps are set only after {@link MailPort} reports
 *       {@code SENT}, so a mail outage retries instead of losing mail.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class BillingLifecycleServiceImpl implements BillingLifecycleService {

    public static final String TRIAL_ENDING = "TRIAL_ENDING";
    public static final String PAYMENT_FAILED = "PAYMENT_FAILED";
    public static final String PLAN_EXPIRED = "PLAN_EXPIRED";
    public static final String RENEWAL_DUE = "RENEWAL_DUE";

    private static final Logger log = LoggerFactory.getLogger(BillingLifecycleServiceImpl.class);
    private static final long PERPETUAL_DAYS = 3650;
    private static final long GRACE_DAYS = 7;
    private static final long TRIAL_REMINDER_DAYS = 3;
    private static final long RENEWAL_REMINDER_DAYS = 7;
    private static final String FREE_PLAN_KEY = "starter";

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final TenantContactPort tenantContactPort;
    private final MailPort mailPort;
    private final SubscriptionSnapshotWriter snapshotWriter;
    private final Clock clock;
    private final String tenantSuffix;

    @Autowired
    public BillingLifecycleServiceImpl(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            TenantContactPort tenantContactPort,
            MailPort mailPort,
            SubscriptionSnapshotWriter snapshotWriter,
            Clock clock,
            @Value("${workzenhr.tenant.suffix:example.com}") String tenantSuffix) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.tenantContactPort = tenantContactPort;
        this.mailPort = mailPort;
        this.snapshotWriter = snapshotWriter;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.tenantSuffix = tenantSuffix == null ? "" : tenantSuffix.trim();
    }

    @Override
    @Transactional
    public BillingLifecycleSummary runForTenant(String tenantId, Instant now) {
        if (tenantId == null || tenantId.isBlank()) {
            return new BillingLifecycleSummary(1, 0, 0, 0, 0, 0, 0, 0);
        }
        Instant at = now != null ? now : Instant.now(clock);
        Subscription sub = subscriptionRepository.findByTenantId(tenantId).orElse(null);
        if (sub == null) {
            return new BillingLifecycleSummary(1, 0, 0, 0, 0, 0, 0, 0);
        }
        Plan plan = planOf(sub);
        boolean free = PlanPricingFacts.isFree(plan);
        TenantContactPort.OwnerContact contact = contact(tenantId);

        // 1. Dunning first: a PAST_DUE row is governed by its grace window,
        //    not by another period-end transition.
        if ("PAST_DUE".equals(sub.getStatus())) {
            return handlePastDue(sub, contact, at);
        }

        // 2. Period-end transitions for whatever is still live. A free plan
        //    never "downgrades" or expires: step 3 repairs it instead.
        if (sub.getCurrentPeriodEnd() != null && !sub.getCurrentPeriodEnd().isAfter(at)) {
            if (!free && sub.isCancelAtPeriodEnd()) {
                downgradeToStarter(sub, contact, at);
                return new BillingLifecycleSummary(1, 0, 0, 1, 0, 0, 0, 0);
            }
            if (sub.getScheduledPlanId() != null) {
                applyScheduled(sub, at);
                return new BillingLifecycleSummary(1, 0, 0, 0, 1, 0, 0, 0);
            }
            boolean livePaid = !free
                    && ("ACTIVE".equals(sub.getStatus()) || "TRIAL".equals(sub.getStatus()));
            if (livePaid) {
                sub.setStatus("PAST_DUE");
                sub.setGraceEndsAt(sub.getCurrentPeriodEnd().plus(GRACE_DAYS, ChronoUnit.DAYS));
                boolean sent = remindPaymentFailed(sub, contact, at);
                sub.setUpdatedAt(at);
                subscriptionRepository.save(sub);
                return new BillingLifecycleSummary(1, 0, 1, 0, 0, sent ? 1 : 0, sent ? 0 : 1, 0);
            }
        }

        // 3. Starter is perpetual: repair state and top up the horizon.
        if (free) {
            return keepFreePlanHealthy(sub, at);
        }

        // 4. Trial window.
        if ("TRIAL".equals(sub.getStatus())) {
            return handleTrial(sub, contact, at);
        }

        // 5. Active paid plan approaching its period end: renewal reminder.
        int reminder = 0;
        int skipped = 0;
        if ("ACTIVE".equals(sub.getStatus())
                && sub.getCurrentPeriodEnd() != null
                && !sub.getCurrentPeriodEnd().isAfter(at.plus(RENEWAL_REMINDER_DAYS, ChronoUnit.DAYS))
                && sub.getRenewalReminderSentAt() == null) {
            if (mail(contact, RENEWAL_DUE, "Your WorkZen HR renewal is due",
                    body(contact, "Your subscription renews on "
                            + sub.getCurrentPeriodEnd() + ". Pay from Billing to keep your paid features."))) {
                sub.setRenewalReminderSentAt(at);
                sub.setUpdatedAt(at);
                subscriptionRepository.save(sub);
                reminder = 1;
            } else {
                skipped = 1;
            }
        }
        return new BillingLifecycleSummary(1, 0, 0, 0, 0, reminder, skipped, 0);
    }

    private BillingLifecycleSummary handleTrial(Subscription sub,
                                                TenantContactPort.OwnerContact contact,
                                                Instant at) {
        Instant trialEnd = sub.getTrialEndsAt();
        int sent = 0;
        int skipped = 0;
        if (trialEnd != null && !trialEnd.isAfter(at)) {
            sub.setStatus("PAST_DUE");
            if (sub.getGraceEndsAt() == null) {
                sub.setGraceEndsAt(at.plus(GRACE_DAYS, ChronoUnit.DAYS));
            }
            if (remindPaymentFailed(sub, contact, at)) {
                sent = 1;
            } else {
                skipped = 1;
            }
            sub.setUpdatedAt(at);
            subscriptionRepository.save(sub);
            return new BillingLifecycleSummary(1, 1, 1, 0, 0, sent, skipped, 0);
        }
        if (trialEnd != null
                && !trialEnd.isAfter(at.plus(TRIAL_REMINDER_DAYS, ChronoUnit.DAYS))
                && sub.getTrialReminderSentAt() == null) {
            if (mail(contact, TRIAL_ENDING, "Your WorkZen HR trial is ending",
                    body(contact, "Your trial ends on " + trialEnd
                            + ". Choose a plan from Billing to keep your paid features."))) {
                sub.setTrialReminderSentAt(at);
                sub.setUpdatedAt(at);
                subscriptionRepository.save(sub);
                sent = 1;
            } else {
                skipped = 1;
            }
        }
        return new BillingLifecycleSummary(1, 0, 0, 0, 0, sent, skipped, 0);
    }

    private BillingLifecycleSummary handlePastDue(Subscription sub,
                                                  TenantContactPort.OwnerContact contact,
                                                  Instant at) {
        Instant graceEnd = sub.getGraceEndsAt();
        if (graceEnd == null) {
            graceEnd = sub.getCurrentPeriodEnd() != null
                    ? sub.getCurrentPeriodEnd().plus(GRACE_DAYS, ChronoUnit.DAYS)
                    : at.plus(GRACE_DAYS, ChronoUnit.DAYS);
            sub.setGraceEndsAt(graceEnd);
        }
        if (!graceEnd.isAfter(at)) {
            downgradeToStarter(sub, contact, at);
            return new BillingLifecycleSummary(1, 0, 0, 1, 0, 0, 0, 0);
        }
        int sent = 0;
        int skipped = 0;
        if (sub.getPaymentFailedReminderSentAt() == null) {
            if (remindPaymentFailed(sub, contact, at)) {
                sent = 1;
            } else {
                skipped = 1;
            }
        }
        sub.setUpdatedAt(at);
        subscriptionRepository.save(sub);
        return new BillingLifecycleSummary(1, 0, 1, 0, 0, sent, skipped, 0);
    }

    private BillingLifecycleSummary keepFreePlanHealthy(Subscription sub, Instant at) {
        boolean changed = false;
        if (!"ACTIVE".equals(sub.getStatus())) {
            sub.setStatus("ACTIVE");
            changed = true;
        }
        if (sub.getTrialEndsAt() != null) {
            sub.setTrialEndsAt(null);
            changed = true;
        }
        if (sub.getGraceEndsAt() != null) {
            sub.setGraceEndsAt(null);
            changed = true;
        }
        if (sub.isCancelAtPeriodEnd()) {
            sub.setCancelAtPeriodEnd(false);
            changed = true;
        }
        if (sub.getTrialReminderSentAt() != null || sub.getRenewalReminderSentAt() != null
                || sub.getPaymentFailedReminderSentAt() != null
                || sub.getExpiryReminderSentAt() != null) {
            clearReminders(sub);
            changed = true;
        }
        if (sub.getCurrentPeriodEnd() == null
                || sub.getCurrentPeriodEnd().isBefore(at.plus(30, ChronoUnit.DAYS))) {
            sub.setCurrentPeriodEnd(at.plus(PERPETUAL_DAYS, ChronoUnit.DAYS));
            changed = true;
        }
        if (changed) {
            sub.setUpdatedAt(at);
            subscriptionRepository.save(sub);
        }
        return new BillingLifecycleSummary(1, 0, 0, 0, 0, 0, 0, 0);
    }

    /**
     * End of the paid relationship: move to the free plan. Data is kept; the
     * tenant only loses paid modules. A missing free plan row never locks the
     * workspace out (it stays ACTIVE on its current plan for 30 more days).
     */
    private void downgradeToStarter(Subscription sub,
                                   TenantContactPort.OwnerContact contact,
                                   Instant at) {
        boolean sent = mail(contact, PLAN_EXPIRED, "Your WorkZen HR plan ended",
                body(contact, "Your paid plan ended, so your workspace moved to the free "
                        + "Starter plan. Your data is safe and nothing was deleted."));
        Plan starter = planRepository.findByKey(FREE_PLAN_KEY)
                .filter(Plan::isActive)
                .orElse(null);
        if (starter == null) {
            log.error("billing-lifecycle: no active '{}' plan; keeping tenant {} on its "
                            + "current plan to avoid a lockout",
                    FREE_PLAN_KEY, sub.getTenantId());
            sub.setStatus("ACTIVE");
            sub.setCurrentPeriodEnd(at.plus(30, ChronoUnit.DAYS));
        } else {
            sub.setPlanId(starter.getId());
            sub.setStatus("ACTIVE");
            sub.setBillingCycle("MONTHLY");
            sub.setSeats(starter.getMaxSeats() > 0
                    ? starter.getMaxSeats() : Math.max(1, starter.getIncludedSeats()));
            sub.setTrialEndsAt(null);
            sub.setCurrentPeriodEnd(at.plus(PERPETUAL_DAYS, ChronoUnit.DAYS));
        }
        sub.setGraceEndsAt(null);
        sub.setCancelAtPeriodEnd(false);
        sub.setScheduledPlanId(null);
        sub.setScheduledSeats(null);
        sub.setScheduledBillingCycle(null);
        clearReminders(sub);
        if (sent) {
            sub.setExpiryReminderSentAt(at);
        }
        sub.setUpdatedAt(at);
        subscriptionRepository.save(sub);
        if (starter != null && snapshotWriter != null) {
            // The free terms now govern (old paid modules/caps drop).
            snapshotWriter.writeMigrationSnapshot(sub, starter, at);
        }
    }

    private void applyScheduled(Subscription sub, Instant at) {
        Plan target = sub.getScheduledPlanId() == null
                ? null
                : planRepository.findById(sub.getScheduledPlanId()).orElse(null);
        if (target == null) {
            sub.setStatus("ACTIVE");
        } else {
            String cycle = sub.getScheduledBillingCycle() != null
                    ? sub.getScheduledBillingCycle() : sub.getBillingCycle();
            sub.setPlanId(target.getId());
            if (sub.getScheduledSeats() != null && sub.getScheduledSeats() > 0) {
                sub.setSeats(sub.getScheduledSeats());
            }
            sub.setBillingCycle(cycle);
            sub.setTrialEndsAt(null);
            if (PlanPricingFacts.isFree(target)) {
                sub.setStatus("ACTIVE");
                sub.setCurrentPeriodEnd(at.plus(PERPETUAL_DAYS, ChronoUnit.DAYS));
            } else {
                // The new cycle is not paid yet: dunning, never a free cycle.
                sub.setStatus("PAST_DUE");
                sub.setCurrentPeriodEnd(at);
                sub.setGraceEndsAt(at.plus(GRACE_DAYS, ChronoUnit.DAYS));
            }
        }
        sub.setCancelAtPeriodEnd(false);
        sub.setScheduledPlanId(null);
        sub.setScheduledSeats(null);
        sub.setScheduledBillingCycle(null);
        clearReminders(sub);
        sub.setUpdatedAt(at);
        subscriptionRepository.save(sub);
        if (target != null && snapshotWriter != null) {
            snapshotWriter.writeMigrationSnapshot(sub, target, at);
        }
    }

    private static void clearReminders(Subscription sub) {
        sub.setTrialReminderSentAt(null);
        sub.setRenewalReminderSentAt(null);
        sub.setPaymentFailedReminderSentAt(null);
        sub.setExpiryReminderSentAt(null);
    }

    private boolean remindPaymentFailed(Subscription sub,
                                        TenantContactPort.OwnerContact contact,
                                        Instant at) {
        if (sub.getPaymentFailedReminderSentAt() != null) {
            return false;
        }
        boolean sent = mail(contact, PAYMENT_FAILED, "Your WorkZen HR payment failed",
                body(contact, "We could not renew your subscription. Pay from Billing within "
                        + GRACE_DAYS + " days to keep your paid features."));
        if (sent) {
            sub.setPaymentFailedReminderSentAt(at);
        }
        return sent;
    }

    private boolean mail(TenantContactPort.OwnerContact contact, String category,
                         String subject, String text) {
        if (mailPort == null || contact == null
                || contact.ownerEmail() == null || contact.ownerEmail().isBlank()) {
            return false;
        }
        try {
            MailPort.MailResult result = mailPort.send(new MailPort.MailRequest(
                    contact.tenantId(), contact.ownerEmail(), subject, null, text, category));
            return result != null && result.isSent();
        } catch (RuntimeException ex) {
            log.warn("billing-lifecycle: mail {} failed for tenant {}",
                    category, contact.tenantId(), ex);
            return false;
        }
    }

    private String body(TenantContactPort.OwnerContact contact, String lead) {
        String url = billingUrl(contact);
        return url == null ? lead : lead + "\n\nManage your plan: " + url;
    }

    private String billingUrl(TenantContactPort.OwnerContact contact) {
        if (contact == null || contact.tenantSlug() == null
                || contact.tenantSlug().isBlank() || tenantSuffix.isEmpty()) {
            return null;
        }
        return "https://" + contact.tenantSlug().trim().toLowerCase(Locale.ROOT)
                + "." + tenantSuffix + "/app/billing";
    }

    private TenantContactPort.OwnerContact contact(String tenantId) {
        if (tenantContactPort == null) {
            return null;
        }
        try {
            return tenantContactPort.ownerOf(tenantId).orElse(null);
        } catch (RuntimeException ex) {
            log.warn("billing-lifecycle: tenant contact lookup failed for {}", tenantId, ex);
            return null;
        }
    }

    private Plan planOf(Subscription sub) {
        return sub.getPlanId() == null
                ? null : planRepository.findById(sub.getPlanId()).orElse(null);
    }
}
