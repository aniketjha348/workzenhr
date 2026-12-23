package com.workzenhr.modules.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Prisma {@code Payment} (schema.prisma:207-227). No {@code @@map}, so the
 * table is {@code payments}. {@code amount} is Prisma
 * {@code Decimal @db.Decimal(14,2)} (rupees) -&gt; {@link BigDecimal};
 * {@code subscriptionId} is nullable (legacy/console rows may have none).
 */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "subscription_id")
    private String subscriptionId;

    @Column(name = "invoice_number", nullable = false, unique = true)
    private String invoiceNumber;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private String currency;

    @Column(nullable = false)
    private String status;

    @Column(nullable = false)
    private String method;

    @Column(nullable = false)
    private String provider;

    @Column(name = "provider_ref")
    private String providerRef;

    /** Gateway order id (Razorpay {@code order_x}) created when the renewal was priced. */
    @Column(name = "provider_order_id")
    private String providerOrderId;

    /** Gateway payment id (Razorpay {@code pay_x}); unique when set (V55). */
    @Column(name = "provider_payment_id")
    private String providerPaymentId;

    /** Gateway payment-link id (Razorpay {@code plink_x}); unique when set (V79). */
    @Column(name = "provider_link_id")
    private String providerLinkId;

    /** Plan change this invoice pays for; applied only after verified settlement. */
    @Column(name = "pending_plan_id")
    private String pendingPlanId;

    @Column(name = "pending_seats")
    private Integer pendingSeats;

    @Column(name = "pending_billing_cycle")
    private String pendingBillingCycle;

    @Column(name = "period_month", nullable = false)
    private int periodMonth;

    @Column(name = "period_year", nullable = false)
    private int periodYear;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Payment() {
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

    public String getSubscriptionId() {
        return subscriptionId;
    }

    public void setSubscriptionId(String subscriptionId) {
        this.subscriptionId = subscriptionId;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getProviderRef() {
        return providerRef;
    }

    public void setProviderRef(String providerRef) {
        this.providerRef = providerRef;
    }

    public String getProviderOrderId() {
        return providerOrderId;
    }

    public void setProviderOrderId(String providerOrderId) {
        this.providerOrderId = providerOrderId;
    }

    public String getProviderPaymentId() {
        return providerPaymentId;
    }

    public void setProviderPaymentId(String providerPaymentId) {
        this.providerPaymentId = providerPaymentId;
    }

    public int getPeriodMonth() {
        return periodMonth;
    }

    public void setPeriodMonth(int periodMonth) {
        this.periodMonth = periodMonth;
    }

    public int getPeriodYear() {
        return periodYear;
    }

    public void setPeriodYear(int periodYear) {
        this.periodYear = periodYear;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(Instant paidAt) {
        this.paidAt = paidAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getProviderLinkId() {
        return providerLinkId;
    }

    public void setProviderLinkId(String providerLinkId) {
        this.providerLinkId = providerLinkId;
    }

    public String getPendingPlanId() {
        return pendingPlanId;
    }

    public void setPendingPlanId(String pendingPlanId) {
        this.pendingPlanId = pendingPlanId;
    }

    public Integer getPendingSeats() {
        return pendingSeats;
    }

    public void setPendingSeats(Integer pendingSeats) {
        this.pendingSeats = pendingSeats;
    }

    public String getPendingBillingCycle() {
        return pendingBillingCycle;
    }

    public void setPendingBillingCycle(String pendingBillingCycle) {
        this.pendingBillingCycle = pendingBillingCycle;
    }
}
