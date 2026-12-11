package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.domain.Payment;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.infrastructure.PaymentRepository;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payment/invoice operations — port of TS
 * {@code services/payment.service.server.ts} ({@code listPayments},
 * {@code getPayment}, {@code retryPayment}).
 *
 * <p>Retry is fail-closed ({@code PAYMENTS_NOT_CONFIGURED} 503): the TS
 * console gateway driver fabricates a PAID record with a synthetic
 * reference and moves no money, so until a verified gateway confirmation
 * path exists a retry must never mark anything paid. The atomic
 * {@code claimPaymentRetry} repository claim is therefore deliberately not
 * invoked.
 *
 * <p>Tenant name/slug/branding come from the foundation
 * {@link TenantDirectoryPort} (the TS {@code "—"} / {@code null} fallbacks
 * still apply when the tenant row is gone), and tenant-name search resolves
 * through that port instead of being refused. Still deferred (never faked):
 * the deleted-tenant retry guard and platform audits.
 */
@Service
@Transactional(readOnly = true)
public class PaymentServiceImpl implements PaymentService {

    /** TS null-tenant display fallback (em dash, U+2014). */
    static final String TENANT_FALLBACK = "\u2014";

    private final PaymentRepository paymentRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final TenantDirectoryPort tenantDirectoryPort; // null = display fallbacks (unit tests)

    @org.springframework.beans.factory.annotation.Autowired
    public PaymentServiceImpl(PaymentRepository paymentRepository,
                              SubscriptionRepository subscriptionRepository,
                              PlanRepository planRepository,
                              TenantDirectoryPort tenantDirectoryPort) {
        this.paymentRepository = paymentRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.tenantDirectoryPort = tenantDirectoryPort;
    }

    /** Legacy/testing constructor: display fallbacks, search refused when no port exists. */
    public PaymentServiceImpl(PaymentRepository paymentRepository,
                              SubscriptionRepository subscriptionRepository,
                              PlanRepository planRepository) {
        this(paymentRepository, subscriptionRepository, planRepository, null);
    }

    @Override
    public PaymentListResponseDTO listPayments(PaymentListQueryDTO query) {
        PaymentListQueryDTO safeQuery = query != null
                ? query
                : new PaymentListQueryDTO(null, null, null, 1, 15);
        int page = Math.max(1, safeQuery.page());
        int pageSize = safeQuery.pageSize() < 1 ? 15 : Math.min(safeQuery.pageSize(), 100);
        Pageable pageable = PageRequest.of(page - 1, pageSize, Sort.by("createdAt").descending());

        boolean hasStatus = safeQuery.status() != null && !safeQuery.status().isBlank();
        boolean hasTenant = safeQuery.tenantId() != null && !safeQuery.tenantId().isBlank();
        boolean hasSearch = safeQuery.search() != null && !safeQuery.search().isBlank();

        // Tenant scope: explicit tenantId, search-derived ids, or their intersection.
        List<String> tenantScope = null;
        if (hasSearch) {
            List<String> matched = resolveTenantSearch(safeQuery.search());
            if (hasTenant) {
                tenantScope = matched.contains(safeQuery.tenantId())
                        ? List.of(safeQuery.tenantId()) : List.of();
            } else {
                tenantScope = matched;
            }
            if (tenantScope.isEmpty()) {
                return new PaymentListResponseDTO(List.of(), 0, page, pageSize);
            }
        } else if (hasTenant) {
            tenantScope = List.of(safeQuery.tenantId());
        }

        Page<Payment> result;
        if (hasStatus && tenantScope != null) {
            result = paymentRepository.findAllByStatusAndTenantIdIn(
                    safeQuery.status(), tenantScope, pageable);
        } else if (hasStatus) {
            result = paymentRepository.findAllByStatus(safeQuery.status(), pageable);
        } else if (tenantScope != null) {
            result = paymentRepository.findAllByTenantIdIn(tenantScope, pageable);
        } else {
            result = paymentRepository.findAll(pageable);
        }

        List<Payment> content = result.getContent();
        java.util.Map<String, TenantDirectoryEntry> tenants = tenantsById(content);
        java.util.Map<String, Subscription> subscriptions = subscriptionsById(content);
        java.util.Map<String, Plan> plans = plansById(subscriptions.values());
        List<PaymentDTO> rows = content.stream()
                .map(payment -> toDTO(payment, tenants, subscriptions, plans))
                .toList();
        return new PaymentListResponseDTO(rows, result.getTotalElements(), page, pageSize);
    }

    @Override
    public PaymentDetailDTO getPayment(String id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Payment not found."));

        Subscription subscription = payment.getSubscriptionId() != null
                ? subscriptionRepository.findById(payment.getSubscriptionId()).orElse(null)
                : null;
        Plan plan = subscription != null
                ? planRepository.findById(subscription.getPlanId()).orElse(null)
                : null;

        SubscriptionDTO subscriptionDTO = subscription != null
                ? SubscriptionServiceImpl.toDTO(subscription, plan)
                : null;
        PlanDTO planDTO = plan != null ? PlanServiceImpl.toDTO(plan) : null;

        TenantDirectoryEntry tenant = tenantDirectoryPort == null || payment.getTenantId() == null
                ? null
                : tenantDirectoryPort.findById(payment.getTenantId()).orElse(null);
        java.util.Map<String, Subscription> singleSub = payment.getSubscriptionId() == null
                ? java.util.Map.of()
                : java.util.Map.of(payment.getSubscriptionId(), subscription);
        java.util.Map<String, Plan> singlePlan = plan == null
                ? java.util.Map.of()
                : java.util.Map.of(plan.getId(), plan);
        PaymentDTO paymentDTO = toDTO(payment, tenant == null
                ? java.util.Map.of() : java.util.Map.of(tenant.id(), tenant), singleSub, singlePlan);
        TenantBrandingDTO branding = tenant == null
                ? null
                : new TenantBrandingDTO(tenant.name(), tenant.slug(), tenant.logoText(), tenant.brandColor());
        return new PaymentDetailDTO(paymentDTO, branding, subscriptionDTO, planDTO);
    }

    @Override
    public PaymentDTO retryPayment(String id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Payment not found."));
        if (!"FAILED".equals(payment.getStatus())) {
            throw new BusinessException(
                    "INVALID_STATE", 409, "Only failed payments can be retried.");
        }
        // TS checks the deleted-tenant guard before this gate; that lookup
        // needs the tenant module and is deferred (see class javadoc).
        // Fail closed: never fabricate a PAID retry without a verified
        // gateway confirmation path.
        throw new BusinessException(
                "PAYMENTS_NOT_CONFIGURED",
                503,
                "Verified gateway confirmation is not wired for retries yet, "
                        + "so production payments cannot be marked paid here.");
    }

    /**
     * TS {@code toPaymentDTO} with tenant name/slug from the directory
     * (fallbacks when absent). Subscription and plan come from the caller's
     * batch maps, so a 100-row page costs a fixed number of queries instead
     * of two per row.
     */
    private PaymentDTO toDTO(Payment payment, java.util.Map<String, TenantDirectoryEntry> tenants,
                             java.util.Map<String, Subscription> subscriptions,
                             java.util.Map<String, Plan> plans) {
        Subscription subscription = payment.getSubscriptionId() != null
                ? subscriptions.get(payment.getSubscriptionId())
                : null;
        Plan plan = subscription != null && subscription.getPlanId() != null
                ? plans.get(subscription.getPlanId())
                : null;
        TenantDirectoryEntry tenant = payment.getTenantId() == null ? null : tenants.get(payment.getTenantId());
        return new PaymentDTO(
                payment.getId(),
                payment.getTenantId(),
                tenant != null && tenant.name() != null ? tenant.name() : TENANT_FALLBACK,
                tenant != null && tenant.slug() != null ? tenant.slug() : TENANT_FALLBACK,
                payment.getInvoiceNumber(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getMethod(),
                payment.getProvider(),
                payment.getProviderRef(),
                payment.getPeriodMonth(),
                payment.getPeriodYear(),
                payment.getFailureReason(),
                payment.getPaidAt(),
                payment.getCreatedAt(),
                subscription != null ? subscription.getSeats() : null,
                plan != null ? plan.getName() : null);
    }

    /** Tenant ids matching a directory-name search; a missing port fails closed. */
    private java.util.List<String> resolveTenantSearch(String search) {
        if (tenantDirectoryPort == null) {
            throw new BusinessException("NOT_IMPLEMENTED", 501,
                    "Tenant-name search needs the tenant directory port.");
        }
        return tenantDirectoryPort.findIdsByNameContains(search, 200);
    }

    private java.util.Map<String, TenantDirectoryEntry> tenantsById(List<Payment> rows) {
        if (tenantDirectoryPort == null || rows == null || rows.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (Payment row : rows) {
            if (row.getTenantId() != null) {
                ids.add(row.getTenantId());
            }
        }
        java.util.Map<String, TenantDirectoryEntry> byId = new java.util.HashMap<>();
        for (TenantDirectoryEntry entry : tenantDirectoryPort.findByIds(ids)) {
            if (entry != null && entry.id() != null) {
                byId.put(entry.id(), entry);
            }
        }
        return byId;
    }

    /** One query for every subscription referenced by the page. */
    private java.util.Map<String, Subscription> subscriptionsById(List<Payment> rows) {
        if (rows == null || rows.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (Payment row : rows) {
            if (row.getSubscriptionId() != null) {
                ids.add(row.getSubscriptionId());
            }
        }
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<String, Subscription> byId = new java.util.HashMap<>();
        for (Subscription subscription : subscriptionRepository.findAllById(ids)) {
            if (subscription != null && subscription.getId() != null) {
                byId.put(subscription.getId(), subscription);
            }
        }
        return byId;
    }

    /** One query for every plan referenced by the page's subscriptions. */
    private java.util.Map<String, Plan> plansById(java.util.Collection<Subscription> subscriptions) {
        if (subscriptions == null || subscriptions.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (Subscription subscription : subscriptions) {
            if (subscription != null && subscription.getPlanId() != null) {
                ids.add(subscription.getPlanId());
            }
        }
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<String, Plan> byId = new java.util.HashMap<>();
        for (Plan plan : planRepository.findAllById(ids)) {
            if (plan != null && plan.getId() != null) {
                byId.put(plan.getId(), plan);
            }
        }
        return byId;
    }
}
