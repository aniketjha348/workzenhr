package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.TenantContactPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Billing lifecycle: Starter is perpetual and never locked out, paid trials
 * expire into PAST_DUE then downgrade after grace, cancel/scheduled changes
 * apply at period end, and reminders are idempotent and retried on mail
 * failure.
 */
class BillingLifecycleServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");
    private static final String TENANT = "tenant-1";

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private TenantContactPort tenantContactPort;
    private MailPort mailPort;
    private SubscriptionSnapshotWriter snapshotWriter;
    private BillingLifecycleServiceImpl service;
    private Subscription subscription;
    private Plan pro;
    private Plan starter;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        planRepository = mock(PlanRepository.class);
        tenantContactPort = mock(TenantContactPort.class);
        mailPort = mock(MailPort.class);
        snapshotWriter = mock(SubscriptionSnapshotWriter.class);

        pro = plan("plan-pro", "professional", 10_000, 100, 100);
        starter = plan("plan-starter", "starter", 0, 10, 10);
        when(planRepository.findById("plan-pro")).thenReturn(Optional.of(pro));
        when(planRepository.findById("plan-starter")).thenReturn(Optional.of(starter));
        when(planRepository.findByKey("starter")).thenReturn(Optional.of(starter));
        when(subscriptionRepository.save(any(Subscription.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(tenantContactPort.ownerOf(TENANT)).thenReturn(Optional.of(
                new TenantContactPort.OwnerContact(TENANT, "Acme", "acme", "Owner", "owner@acme.test")));
        when(mailPort.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());

        subscription = new Subscription();
        subscription.setId("sub-1");
        subscription.setTenantId(TENANT);
        subscription.setPlanId("plan-pro");
        subscription.setStatus("TRIAL");
        subscription.setBillingCycle("MONTHLY");
        subscription.setSeats(10);
        subscription.setStartedAt(NOW.minus(10, ChronoUnit.DAYS));
        subscription.setTrialEndsAt(NOW.plus(2, ChronoUnit.DAYS));
        subscription.setCurrentPeriodEnd(NOW.plus(20, ChronoUnit.DAYS));
        subscription.setUpdatedAt(NOW.minus(1, ChronoUnit.DAYS));
        when(subscriptionRepository.findByTenantId(TENANT)).thenReturn(Optional.of(subscription));

        service = new BillingLifecycleServiceImpl(subscriptionRepository, planRepository,
                tenantContactPort, mailPort, snapshotWriter,
                Clock.fixed(NOW, ZoneOffset.UTC), "workzenhr.in");
    }

    private static Plan plan(String id, String key, int monthlyPaise, int maxSeats, int maxEmployees) {
        Plan plan = new Plan();
        plan.setId(id);
        plan.setKey(key);
        plan.setName(key);
        plan.setPerSeatMonthlyPaise(monthlyPaise);
        plan.setPriceMonthly(monthlyPaise / 100);
        plan.setIncludedSeats(0);
        plan.setMaxSeats(maxSeats);
        plan.setMaxEmployees(maxEmployees);
        plan.setActive(true);
        return plan;
    }

    private MailPort.MailRequest lastMail() {
        ArgumentCaptor<MailPort.MailRequest> mail =
                ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mailPort, org.mockito.Mockito.atLeastOnce()).send(mail.capture());
        return mail.getAllValues().get(mail.getAllValues().size() - 1);
    }

    @Test
    void starterIsKeptActivePerpetualAndUncancelled() {
        subscription.setPlanId("plan-starter");
        subscription.setStatus("TRIAL");
        subscription.setTrialEndsAt(NOW.minus(1, ChronoUnit.DAYS));
        subscription.setCurrentPeriodEnd(NOW.minus(1, ChronoUnit.DAYS));
        subscription.setCancelAtPeriodEnd(true);
        subscription.setGraceEndsAt(NOW.minus(1, ChronoUnit.DAYS));

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getStatus()).isEqualTo("ACTIVE");
        assertThat(subscription.getTrialEndsAt()).isNull();
        assertThat(subscription.getGraceEndsAt()).isNull();
        assertThat(subscription.isCancelAtPeriodEnd()).isFalse();
        assertThat(subscription.getCurrentPeriodEnd())
                .isAfter(NOW.plus(3000, ChronoUnit.DAYS));
        verify(mailPort, never()).send(any());
    }

    @Test
    void trialEndingReminderIsSentOnce() {
        service.runForTenant(TENANT, NOW);
        service.runForTenant(TENANT, NOW);

        ArgumentCaptor<MailPort.MailRequest> mail =
                ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mailPort, times(1)).send(mail.capture());
        assertThat(mail.getValue().category()).isEqualTo(BillingLifecycleServiceImpl.TRIAL_ENDING);
        assertThat(mail.getValue().to()).isEqualTo("owner@acme.test");
        assertThat(subscription.getTrialReminderSentAt()).isEqualTo(NOW);
    }

    @Test
    void trialExpiryMovesToPastDueAndStartsGrace() {
        subscription.setTrialEndsAt(NOW.minus(1, ChronoUnit.HOURS));

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getStatus()).isEqualTo("PAST_DUE");
        assertThat(subscription.getGraceEndsAt()).isEqualTo(NOW.plus(7, ChronoUnit.DAYS));
        assertThat(subscription.getPaymentFailedReminderSentAt()).isEqualTo(NOW);
        assertThat(lastMail().category()).isEqualTo(BillingLifecycleServiceImpl.PAYMENT_FAILED);
    }

    @Test
    void graceExpiryDowngradesToStarter() {
        subscription.setStatus("PAST_DUE");
        subscription.setGraceEndsAt(NOW.minus(1, ChronoUnit.HOURS));

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getPlanId()).isEqualTo("plan-starter");
        assertThat(subscription.getStatus()).isEqualTo("ACTIVE");
        assertThat(subscription.getSeats()).isEqualTo(10);
        assertThat(subscription.getGraceEndsAt()).isNull();
        assertThat(subscription.getCurrentPeriodEnd())
                .isAfter(NOW.plus(3000, ChronoUnit.DAYS));
        assertThat(lastMail().category()).isEqualTo(BillingLifecycleServiceImpl.PLAN_EXPIRED);
        // The free-plan terms become the governing snapshot (old paid modules/caps drop).
        verify(snapshotWriter).writeMigrationSnapshot(subscription, starter, NOW);
    }

    @Test
    void cancelAtPeriodEndDowngradesAtPeriodEnd() {
        subscription.setStatus("ACTIVE");
        subscription.setPlanId("plan-pro");
        subscription.setCurrentPeriodEnd(NOW.minus(1, ChronoUnit.HOURS));
        subscription.setCancelAtPeriodEnd(true);

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getPlanId()).isEqualTo("plan-starter");
        assertThat(subscription.getStatus()).isEqualTo("ACTIVE");
        assertThat(subscription.isCancelAtPeriodEnd()).isFalse();
    }

    @Test
    void scheduledDowngradeAppliesAtPeriodEnd() {
        subscription.setStatus("ACTIVE");
        subscription.setCurrentPeriodEnd(NOW.minus(1, ChronoUnit.HOURS));
        subscription.setScheduledPlanId("plan-starter");
        subscription.setScheduledSeats(8);
        subscription.setScheduledBillingCycle("MONTHLY");

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getPlanId()).isEqualTo("plan-starter");
        assertThat(subscription.getSeats()).isEqualTo(8);
        assertThat(subscription.getStatus()).isEqualTo("ACTIVE");
        assertThat(subscription.getScheduledPlanId()).isNull();
        verify(snapshotWriter).writeMigrationSnapshot(subscription, starter, NOW);
    }

    @Test
    void paidPeriodEndWithoutPaymentBecomesPastDue() {
        subscription.setStatus("ACTIVE");
        subscription.setCurrentPeriodEnd(NOW.minus(1, ChronoUnit.HOURS));

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getStatus()).isEqualTo("PAST_DUE");
        assertThat(subscription.getGraceEndsAt())
                .isEqualTo(subscription.getCurrentPeriodEnd().plus(7, ChronoUnit.DAYS));
        assertThat(lastMail().category()).isEqualTo(BillingLifecycleServiceImpl.PAYMENT_FAILED);
    }

    @Test
    void mailFailureLeavesTheStampForRetry() {
        when(mailPort.send(any(MailPort.MailRequest.class)))
                .thenReturn(MailPort.MailResult.failed("smtp down"));

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getTrialReminderSentAt()).isNull();

        when(mailPort.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());
        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getTrialReminderSentAt()).isEqualTo(NOW);
    }

    @Test
    void missingStarterPlanNeverLocksOut() {
        subscription.setStatus("PAST_DUE");
        subscription.setGraceEndsAt(NOW.minus(1, ChronoUnit.HOURS));
        when(planRepository.findByKey("starter")).thenReturn(Optional.empty());

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getStatus()).isEqualTo("ACTIVE");
        assertThat(subscription.getCurrentPeriodEnd()).isAfter(NOW);
    }

    @Test
    void renewalReminderIsQueuedOnceForAnActivePaidPlan() {
        subscription.setStatus("ACTIVE");
        subscription.setCurrentPeriodEnd(NOW.plus(3, ChronoUnit.DAYS));

        service.runForTenant(TENANT, NOW);
        service.runForTenant(TENANT, NOW);

        ArgumentCaptor<MailPort.MailRequest> mail =
                ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mailPort, times(1)).send(mail.capture());
        assertThat(mail.getValue().category()).isEqualTo(BillingLifecycleServiceImpl.RENEWAL_DUE);
        assertThat(subscription.getRenewalReminderSentAt()).isEqualTo(NOW);
    }

    @Test
    void scheduledPaidPlanAtPeriodEndStartsDunningInsteadOfAFreeCycle() {
        subscription.setStatus("ACTIVE");
        subscription.setCurrentPeriodEnd(NOW.minus(1, ChronoUnit.HOURS));
        subscription.setScheduledPlanId("plan-pro");
        subscription.setScheduledSeats(5);
        subscription.setScheduledBillingCycle("MONTHLY");

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getSeats()).isEqualTo(5);
        assertThat(subscription.getStatus()).isEqualTo("PAST_DUE");
        assertThat(subscription.getGraceEndsAt()).isEqualTo(NOW.plus(7, ChronoUnit.DAYS));
        // The unpaid cycle is not granted: no future period end.
        assertThat(subscription.getCurrentPeriodEnd()).isBeforeOrEqualTo(NOW);
        assertThat(subscription.getScheduledPlanId()).isNull();
    }

    @Test
    void freePlanRepairClearsStaleReminderStamps() {
        subscription.setPlanId("plan-starter");
        subscription.setStatus("ACTIVE");
        subscription.setTrialReminderSentAt(NOW.minus(5, ChronoUnit.DAYS));
        subscription.setPaymentFailedReminderSentAt(NOW.minus(5, ChronoUnit.DAYS));

        service.runForTenant(TENANT, NOW);

        assertThat(subscription.getTrialReminderSentAt()).isNull();
        assertThat(subscription.getPaymentFailedReminderSentAt()).isNull();
    }
}
