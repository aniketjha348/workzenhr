package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.domain.Payment;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.infrastructure.PaymentRepository;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Billing tenant-name search and tenant display fields now resolve through the
 * foundation {@link TenantDirectoryPort} instead of answering 501.
 */
class BillingDirectorySearchTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC"));

    private SubscriptionRepository subscriptionRepository;
    private PaymentRepository paymentRepository;
    private PlanRepository planRepository;
    private TenantDirectoryPort tenantDirectoryPort;
    private SubscriptionServiceImpl subscriptionService;
    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        planRepository = mock(PlanRepository.class);
        tenantDirectoryPort = mock(TenantDirectoryPort.class);
        subscriptionService = new SubscriptionServiceImpl(subscriptionRepository, planRepository,
                mock(SubscriptionSnapshotRepository.class), mock(PlanConfigService.class),
                tenantDirectoryPort, CLOCK);
        paymentService = new PaymentServiceImpl(paymentRepository, subscriptionRepository,
                planRepository, tenantDirectoryPort);
    }

    private static Subscription subscription(String id, String tenantId) {
        Subscription sub = new Subscription();
        sub.setId(id);
        sub.setTenantId(tenantId);
        sub.setPlanId("plan-1");
        sub.setStatus("ACTIVE");
        sub.setBillingCycle("MONTHLY");
        sub.setSeats(10);
        return sub;
    }

    private static Payment payment(String id, String tenantId) {
        Payment payment = new Payment();
        payment.setId(id);
        payment.setTenantId(tenantId);
        payment.setInvoiceNumber("INV-1");
        payment.setAmount(new BigDecimal("1490.00"));
        payment.setCurrency("INR");
        payment.setStatus("PAID");
        payment.setPeriodMonth(6);
        payment.setPeriodYear(2026);
        return payment;
    }

    private static TenantDirectoryEntry entry(String id, String name) {
        return new TenantDirectoryEntry(id, name, name.toLowerCase(), "AC", "#059669");
    }

    @Test
    void subscriptionSearchFiltersByResolvedTenantIdsAndShowsTenantNames() {
        when(tenantDirectoryPort.findIdsByNameContains("acme", 200)).thenReturn(List.of("tenant-1"));
        Page<Subscription> page = new PageImpl<>(List.of(subscription("sub-1", "tenant-1")),
                PageRequest.of(0, 15), 1);
        when(subscriptionRepository.findAllByTenantIdIn(eq(List.of("tenant-1")), any(Pageable.class)))
                .thenReturn(page);
        when(tenantDirectoryPort.findByIds(any()))
                .thenReturn(List.of(entry("tenant-1", "Acme Corp")));

        SubscriptionListResponseDTO result = subscriptionService.listSubscriptions(
                new SubscriptionListQueryDTO(null, "acme", 1, 15));

        assertThat(result.rows()).hasSize(1);
        assertThat(result.rows().get(0).tenantId()).isEqualTo("tenant-1");
        assertThat(result.rows().get(0).tenantName()).isEqualTo("Acme Corp");
        assertThat(result.rows().get(0).tenantSlug()).isEqualTo("acme corp");
        assertThat(result.total()).isEqualTo(1);
    }

    @Test
    void subscriptionSearchWithNoTenantMatchReturnsAnEmptyPageNotTheWholeList() {
        when(tenantDirectoryPort.findIdsByNameContains("nobody", 200)).thenReturn(List.of());

        SubscriptionListResponseDTO result = subscriptionService.listSubscriptions(
                new SubscriptionListQueryDTO(null, "nobody", 1, 15));

        assertThat(result.rows()).isEmpty();
        assertThat(result.total()).isZero();
        verify(subscriptionRepository, never()).findAll(any(Pageable.class));
        verify(subscriptionRepository, never()).findAllByTenantIdIn(any(), any());
    }

    @Test
    void paymentSearchIntersectsWithAnExplicitTenantFilter() {
        Page<Payment> page = new PageImpl<>(List.of(payment("pay-1", "tenant-1")),
                PageRequest.of(0, 15), 1);
        when(tenantDirectoryPort.findIdsByNameContains("acme", 200))
                .thenReturn(List.of("tenant-1", "tenant-2"));
        when(paymentRepository.findAllByTenantIdIn(eq(List.of("tenant-1")), any(Pageable.class)))
                .thenReturn(page);
        when(tenantDirectoryPort.findByIds(any()))
                .thenReturn(List.of(entry("tenant-1", "Acme Corp")));

        PaymentListResponseDTO result = paymentService.listPayments(
                new PaymentListQueryDTO(null, "acme", "tenant-1", 1, 15));

        assertThat(result.rows()).hasSize(1);
        assertThat(result.rows().get(0).tenantName()).isEqualTo("Acme Corp");
        assertThat(result.rows().get(0).tenantSlug()).isEqualTo("acme corp");
    }

    @Test
    void paymentSearchForATenantOutsideTheMatchSetIsEmpty() {
        when(tenantDirectoryPort.findIdsByNameContains("acme", 200)).thenReturn(List.of("tenant-2"));

        PaymentListResponseDTO result = paymentService.listPayments(
                new PaymentListQueryDTO(null, "acme", "tenant-1", 1, 15));

        assertThat(result.rows()).isEmpty();
        verify(paymentRepository, never()).findAllByTenantIdIn(any(), any());
    }

    @Test
    void paymentDetailCarriesTenantBranding() {
        Payment stored = payment("pay-1", "tenant-1");
        when(paymentRepository.findById("pay-1")).thenReturn(Optional.of(stored));
        when(tenantDirectoryPort.findById("tenant-1"))
                .thenReturn(Optional.of(new TenantDirectoryEntry(
                        "tenant-1", "Acme Corp", "acme", "AC", "#123456")));

        PaymentDetailDTO detail = paymentService.getPayment("pay-1");

        assertThat(detail.tenant()).isNotNull();
        assertThat(detail.tenant().name()).isEqualTo("Acme Corp");
        assertThat(detail.tenant().logoText()).isEqualTo("AC");
        assertThat(detail.tenant().brandColor()).isEqualTo("#123456");
        assertThat(detail.payment().tenantName()).isEqualTo("Acme Corp");
    }

    @Test
    void missingTenantRowKeepsTheTsFallback() {
        Payment stored = payment("pay-1", "tenant-1");
        when(paymentRepository.findById("pay-1")).thenReturn(Optional.of(stored));
        when(tenantDirectoryPort.findById("tenant-1")).thenReturn(Optional.empty());

        PaymentDetailDTO detail = paymentService.getPayment("pay-1");

        assertThat(detail.tenant()).isNull();
        assertThat(detail.payment().tenantName()).isEqualTo(PaymentServiceImpl.TENANT_FALLBACK);
    }

    @Test
    void paymentListBatchesSubscriptionAndPlanLookups() {
        Payment first = payment("pay-1", "tenant-1");
        first.setSubscriptionId("sub-1");
        Payment second = payment("pay-2", "tenant-1");
        second.setSubscriptionId("sub-2");
        Page<Payment> page = new PageImpl<>(List.of(first, second), PageRequest.of(0, 15), 2);
        when(paymentRepository.findAll(any(Pageable.class))).thenReturn(page);

        Subscription sub1 = subscription("sub-1", "tenant-1");
        sub1.setPlanId("plan-1");
        Subscription sub2 = subscription("sub-2", "tenant-1");
        sub2.setPlanId("plan-1");
        when(subscriptionRepository.findAllById(any())).thenReturn(List.of(sub1, sub2));
        Plan plan = new Plan();
        plan.setId("plan-1");
        plan.setKey("growth");
        plan.setName("Growth");
        when(planRepository.findAllById(any())).thenReturn(List.of(plan));

        PaymentListResponseDTO result = paymentService.listPayments(
                new PaymentListQueryDTO(null, null, null, 1, 15));

        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows()).allSatisfy(row -> assertThat(row.planName()).isEqualTo("Growth"));
        // one batch query per relation for the whole page, never per row
        verify(subscriptionRepository, org.mockito.Mockito.times(1)).findAllById(any());
        verify(planRepository, org.mockito.Mockito.times(1)).findAllById(any());
        verify(subscriptionRepository, never()).findById(any());
        verify(planRepository, never()).findById(any());
    }
}
