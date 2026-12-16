package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.domain.Payment;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.PaymentRepository;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import com.workzenhr.common.BusinessException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Plan duplicate/version rules, subscription patch seat-cap + MIGRATION
 * snapshot, fail-closed renew/retry, and snapshot history — mirroring TS
 * {@code plan.service.server.ts}, {@code subscription-*.service.server.ts},
 * {@code payment.service.server.ts} and the integration oracle
 * {@code tests/integration/platform-billing.integration.spec.ts}
 * (renew stays 503 PAYMENTS_NOT_CONFIGURED and writes nothing).
 */
@ExtendWith(MockitoExtension.class)
class PlanSubscriptionPaymentServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private PlanRepository planRepository;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private SubscriptionSnapshotRepository snapshotRepository;
    @Mock
    private PaymentRepository paymentRepository;

    private PlanConfigService planConfigService;
    private PlanServiceImpl planService;
    private SubscriptionServiceImpl subscriptionService;
    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneId.of("UTC"));
        ModuleCatalogService catalog = new ModuleCatalogServiceImpl();
        planConfigService = new PlanConfigServiceImpl(new PricingServiceImpl(), catalog);
        planService = new PlanServiceImpl(planRepository, planConfigService, catalog, clock);
        subscriptionService = new SubscriptionServiceImpl(
                subscriptionRepository, planRepository, snapshotRepository, planConfigService, clock);
        paymentService = new PaymentServiceImpl(paymentRepository, subscriptionRepository, planRepository);
    }

    // ---------------------------------------------------------------
    // Fixtures
    // ---------------------------------------------------------------

    private static Plan plan(String id, String key, int version, int maxSeats) {
        Plan plan = new Plan();
        plan.setId(id);
        plan.setKey(key);
        plan.setName(key);
        plan.setDescription(key + " plan");
        plan.setPriceMonthly(149);
        plan.setPriceYearly(1490);
        plan.setPricingModel("FIXED_PER_SEAT");
        plan.setPerSeatMonthlyPaise(14_900);
        plan.setPerSeatYearlyPaise(149_000);
        plan.setIncludedSeats(0);
        plan.setMaxSeats(maxSeats);
        plan.setAnnualPolicy("TWELVE_MONTHS");
        plan.setTiersJson("[]");
        plan.setVersion(version);
        plan.setMaxEmployees(maxSeats);
        plan.setModules("[\"leave\"]");
        plan.setFeatures("[\"feature-x\"]");
        plan.setActive(true);
        plan.setPopular(false);
        plan.setSortOrder(0);
        plan.setCreatedAt(NOW);
        plan.setUpdatedAt(NOW);
        return plan;
    }

    private static Subscription subscription(String id, String planId, String status, int seats) {
        Subscription sub = new Subscription();
        sub.setId(id);
        sub.setTenantId("tenant-1");
        sub.setPlanId(planId);
        sub.setStatus(status);
        sub.setBillingCycle("MONTHLY");
        sub.setSeats(seats);
        sub.setStartedAt(NOW.minusSeconds(86_400));
        sub.setCurrentPeriodEnd(Instant.parse("2026-07-15T04:00:00Z"));
        sub.setCreatedAt(NOW);
        sub.setUpdatedAt(NOW);
        return sub;
    }

    private static PlanCreateRequest createRequest(String key) {
        return new PlanCreateRequest(
                key, "QA Plan", "integration suite plan",
                null, 10_000, null, null, null, null,
                null, List.of("leave"),
                null, null, null,
                List.of("integration"), null, null);
    }

    private static PlanPatchRequest patchRequest(
            String name, Integer perSeatMonthlyPaise, List<String> modules) {
        return new PlanPatchRequest(
                name, null, null, perSeatMonthlyPaise, null, null, null, null,
                null, modules, null, null, null, null, null, null, null);
    }

    // ---------------------------------------------------------------
    // Plans
    // ---------------------------------------------------------------

    @Test
    void createPlanRejectsDuplicateKeyWith409() {
        when(planRepository.existsByKey("qa-plan")).thenReturn(true);

        assertThatThrownBy(() -> planService.createPlan(createRequest("QA-Plan")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("PLAN_KEY_TAKEN");
                    assertThat(be.status()).isEqualTo(409);
                    assertThat(be.getMessage()).contains("\"qa-plan\"");
                });
        verify(planRepository, never()).save(any());
    }

    @Test
    void createPlanWritesLegacyAndCanonicalTogether() {
        when(planRepository.existsByKey("qa-plan")).thenReturn(false);
        when(planRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PlanDTO dto = planService.createPlan(createRequest("qa-plan"));

        ArgumentCaptor<Plan> captor = ArgumentCaptor.forClass(Plan.class);
        verify(planRepository).save(captor.capture());
        Plan saved = captor.getValue();
        assertThat(saved.getKey()).isEqualTo("qa-plan");
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getVersion()).isEqualTo(1);
        assertThat(saved.getPerSeatMonthlyPaise()).isEqualTo(10_000);
        assertThat(saved.getPriceMonthly()).isEqualTo(100);
        assertThat(saved.getModules()).contains("\"leave\"").contains("\"dashboard\"");
        assertThat(dto.key()).isEqualTo("qa-plan");
        assertThat(dto.modulesInitialized()).isTrue();
    }

    @Test
    void patchPlanNameOnlyDoesNotBumpVersion() {
        Plan existing = plan("plan-1", "pro", 3, 500);
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(existing));
        when(planRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PlanDTO dto = planService.patchPlan("plan-1", patchRequest("QA Plan v2", null, null));

        assertThat(dto.name()).isEqualTo("QA Plan v2");
        assertThat(dto.version()).isEqualTo(3);
        verify(planRepository, never()).incrementVersion(any());
    }

    @Test
    void patchPlanResubmittedSamePricingDoesNotBumpVersion() {
        Plan existing = plan("plan-1", "pro", 3, 500);
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(existing));
        when(planRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Editor resubmits every pricing field; identical terms must not mint a version.
        PlanDTO dto = planService.patchPlan("plan-1", patchRequest(null, 14_900, null));

        assertThat(dto.version()).isEqualTo(3);
        verify(planRepository, never()).incrementVersion(any());
    }

    @Test
    void patchPlanPricingChangeBumpsVersionAtomically() {
        Plan existing = plan("plan-1", "pro", 3, 500);
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(existing));
        when(planRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(planRepository.incrementVersion("plan-1")).thenReturn(1);

        PlanDTO dto = planService.patchPlan("plan-1", patchRequest(null, 19_900, null));

        assertThat(dto.perSeatMonthlyPaise()).isEqualTo(19_900);
        assertThat(dto.priceMonthly()).isEqualTo(199);
        assertThat(dto.version()).isEqualTo(4);
        verify(planRepository).incrementVersion("plan-1");
    }

    @Test
    void patchMissingPlanIs404() {
        when(planRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> planService.patchPlan("missing", patchRequest("Nope", null, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("NOT_FOUND");
                    assertThat(be.status()).isEqualTo(404);
                });
    }

    @Test
    void publicPlansOnlyActive() {
        Plan active = plan("plan-1", "pro", 1, 500);
        when(planRepository.findAllByIsActiveTrueOrderBySortOrderAsc()).thenReturn(List.of(active));

        PublicPlanListResponseDTO response = planService.listPublicPlans();

        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).isActive()).isTrue();
    }

    // ---------------------------------------------------------------
    // Subscriptions
    // ---------------------------------------------------------------

    @Test
    void renewCancelledSubscriptionIs409BeforeGatewayGate() {
        Subscription cancelled = subscription("sub-1", "plan-1", "CANCELLED", 10);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(cancelled));

        assertThatThrownBy(() -> subscriptionService.renewSubscription("sub-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("INVALID_STATE");
                    assertThat(be.status()).isEqualTo(409);
                });
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void renewActiveSubscriptionFailsClosed503AndWritesNothing() {
        Subscription active = subscription("sub-1", "plan-1", "ACTIVE", 10);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(active));

        assertThatThrownBy(() -> subscriptionService.renewSubscription("sub-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("PAYMENTS_NOT_CONFIGURED");
                    assertThat(be.status()).isEqualTo(503);
                });
        verify(subscriptionRepository, never()).save(any());
        verify(snapshotRepository, never()).save(any());
        assertThat(active.getCurrentPeriodEnd())
                .isEqualTo(Instant.parse("2026-07-15T04:00:00Z"));
    }

    @Test
    void patchPlanChangeCreatesMigrationSnapshot() {
        Subscription sub = subscription("sub-1", "plan-1", "ACTIVE", 10);
        Plan target = plan("plan-2", "business", 2, 500);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(planRepository.findByKey("business")).thenReturn(Optional.of(target));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(snapshotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(planRepository.findById("plan-2")).thenReturn(Optional.of(target));

        SubscriptionDTO dto = subscriptionService.patchSubscription(
                "sub-1", new SubscriptionPatchRequest("business", null, null, null));

        assertThat(dto.planId()).isEqualTo("plan-2");
        ArgumentCaptor<SubscriptionSnapshot> captor = ArgumentCaptor.forClass(SubscriptionSnapshot.class);
        verify(snapshotRepository).save(captor.capture());
        assertThat(captor.getValue().getReason()).isEqualTo("MIGRATION");
        assertThat(captor.getValue().getPlanId()).isEqualTo("plan-2");
        assertThat(captor.getValue().getPlanVersion()).isEqualTo(2);
        assertThat(captor.getValue().getTenantId()).isEqualTo("tenant-1");
    }

    @Test
    void patchSeatsAboveSnapshotCapIs422() {
        Subscription sub = subscription("sub-1", "plan-1", "ACTIVE", 10);
        SubscriptionSnapshot snapshot = new SubscriptionSnapshot();
        snapshot.setMaxSeats(50);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(snapshotRepository.findTopBySubscriptionIdOrderByCreatedAtDesc("sub-1"))
                .thenReturn(Optional.of(snapshot));

        assertThatThrownBy(() -> subscriptionService.patchSubscription(
                        "sub-1", new SubscriptionPatchRequest(null, null, null, 51)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("SEAT_LIMIT");
                    assertThat(be.status()).isEqualTo(422);
                });
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void repriceCreatesSnapshotFromCurrentPlan() {
        Subscription sub = subscription("sub-1", "plan-1", "ACTIVE", 10);
        Plan current = plan("plan-1", "pro", 7, 500);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(current));
        when(snapshotRepository.save(any())).thenAnswer(inv -> {
            SubscriptionSnapshot snapshot = inv.getArgument(0);
            snapshot.setId("snap-1");
            return snapshot;
        });

        RepriceResultDTO result = subscriptionService.repriceSubscription("sub-1");

        assertThat(result.snapshot().reason()).isEqualTo("REPRICE");
        assertThat(result.snapshot().planVersion()).isEqualTo(7);
        assertThat(result.snapshot().perSeatMonthlyPaise()).isEqualTo(14_900);
    }

    @Test
    void listSnapshotsMissingSubscriptionIs404() {
        when(subscriptionRepository.existsById("missing")).thenReturn(false);

        assertThatThrownBy(() -> subscriptionService.listSnapshots("missing"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(404));
    }

    @Test
    void tenantNameSearchIsDeferredNotIgnored() {
        assertThatThrownBy(() -> subscriptionService.listSubscriptions(
                        new SubscriptionListQueryDTO(null, "acme", 1, 15)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("NOT_IMPLEMENTED");
                    assertThat(be.status()).isEqualTo(501);
                });
    }

    // ---------------------------------------------------------------
    // Payments
    // ---------------------------------------------------------------

    private static Payment payment(String id, String status) {
        Payment payment = new Payment();
        payment.setId(id);
        payment.setTenantId("tenant-1");
        payment.setInvoiceNumber("INV-2026-0001");
        payment.setAmount(new BigDecimal("1490.00"));
        payment.setCurrency("INR");
        payment.setStatus(status);
        payment.setMethod("UPI");
        payment.setProvider("console");
        payment.setPeriodMonth(6);
        payment.setPeriodYear(2026);
        payment.setCreatedAt(NOW);
        return payment;
    }

    @Test
    void retryFailedPaymentFailsClosed503() {
        when(paymentRepository.findById("pay-1")).thenReturn(Optional.of(payment("pay-1", "FAILED")));

        assertThatThrownBy(() -> paymentService.retryPayment("pay-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("PAYMENTS_NOT_CONFIGURED");
                    assertThat(be.status()).isEqualTo(503);
                });
        verify(paymentRepository, never()).claimPaymentRetry(any(), any(), any());
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void retryNonFailedPaymentIs409() {
        when(paymentRepository.findById("pay-1")).thenReturn(Optional.of(payment("pay-1", "PAID")));

        assertThatThrownBy(() -> paymentService.retryPayment("pay-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("INVALID_STATE");
                    assertThat(be.status()).isEqualTo(409);
                });
    }

    @Test
    void getMissingPaymentIs404() {
        when(paymentRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.getPayment("missing"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(404));
    }

    @Test
    void listPaymentsByExactTenantIdUsesBillingFilter() {
        when(paymentRepository.findAllByTenantIdIn(anyIterable(), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));
        // The exact-tenant filter needs no tenant lookup and works today.
        PaymentListResponseDTO response = paymentService.listPayments(
                new PaymentListQueryDTO(null, null, "tenant-9", 1, 15));
        assertThat(response.rows()).isEmpty();
        assertThat(response.total()).isZero();
    }
}
