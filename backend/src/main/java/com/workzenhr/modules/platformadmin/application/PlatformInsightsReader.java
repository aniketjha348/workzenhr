package com.workzenhr.modules.platformadmin.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Platform-console cross-module read projection (dashboard KPIs, monitoring
 * usage, tenant list/detail enrichment). Implemented in the platformadmin
 * infrastructure package with tenant-scoped SQL over tables owned by billing,
 * employees, attendance, documents and the tenant audit trail, so the
 * platformadmin module never imports another business module and never
 * fabricates a number (a source that fails degrades to zero/empty and is
 * surfaced as a failure, not a guess).
 *
 * <p>Semantics mirror the TS platform-admin services:
 * <ul>
 *   <li>{@code live*} excludes soft-deleted rows and tenants whose status is
 *       {@code DELETED};</li>
 *   <li>employee counts are {@code deleted_at is null} (all live employees,
 *       exited included — TS {@code countEmployeesForTenant});</li>
 *   <li>MRR uses the deprecated rupee plan columns exactly as TS did:
 *       {@code (billingCycle == YEARLY ? priceYearly / 12 : priceMonthly) * seats}
 *       over {@code ACTIVE} subscriptions of live tenants;</li>
 *   <li>monthly revenue is the sum of {@code PAID} payments with
 *       {@code paid_at >= since};</li>
 *   <li>storage bytes sum {@code document_file.size_bytes} for live files.</li>
 * </ul>
 */
public interface PlatformInsightsReader {

    record SubscriptionInfo(String tenantId, String planName, String planKey, String status,
                            String billingCycle, int seats, int priceMonthly, int priceYearly,
                            Instant currentPeriodEnd) {
    }

    record PaymentInfo(String id, String tenantId, String invoiceNumber, BigDecimal amount,
                       String currency, String status, String method, String provider,
                       String providerRef, Integer periodMonth, Integer periodYear,
                       String failureReason, Instant paidAt, Instant createdAt,
                       Integer seats, String planName) {
    }

    record TenantAuditInfo(String id, String actorEmail, String actorRole, String action,
                           String entityType, String entityId, String summary, Instant createdAt) {
    }

    record ContentCounts(long employees, long attendanceRecords, long storageBytes) {
        public static final ContentCounts ZERO = new ContentCounts(0, 0, 0);
    }

    record EmployeeBirth(String tenantId, Instant createdAt) {
    }

    record PlanMixRow(String planKey, String planName, long count) {
    }

    /** Linked employee state for the reset-admin guard (null row = employee not found). */
    record EmployeeStatus(boolean deleted, String employmentStatus) {
    }

    /** Live employee count per tenant (tenantId -> count), tenants not DELETED. */
    Map<String, Long> liveEmployeesByTenant();

    /** (tenantId, createdAt) of every live employee in a non-deleted tenant. */
    List<EmployeeBirth> liveEmployeeBirths();

    /** Live tenant users (deleted_at is null) across non-deleted tenants. */
    long countLiveTenantUsers();

    /** Subscriptions with status {@code TRIAL} belonging to non-deleted tenants. */
    long countTrialSubscriptions();

    /** Monthly recurring revenue in rupees (see class javadoc for the formula). */
    double mrrRupees();

    /** Sum of PAID payments with {@code paid_at >= since} (rupees). */
    double paidRevenueSince(Instant since);

    /** Subscription count per plan (active + past) across non-deleted tenants. */
    List<PlanMixRow> planMix();

    /** Subscriptions with plan details; empty collection = every live tenant. */
    Map<String, SubscriptionInfo> subscriptionsByTenant(Collection<String> tenantIds);

    /** Latest payments for one tenant, newest first, joined with plan/seats. */
    List<PaymentInfo> recentPayments(String tenantId, int limit);

    /** Content counts for one tenant (employees / attendance rows / storage bytes). */
    ContentCounts contentCounts(String tenantId);

    /** Content counts for every tenant that has rows (tenantId -> counts). */
    Map<String, ContentCounts> contentCountsByTenant();

    /** Latest tenant audit activity timestamp, or null when none. */
    Instant lastTenantAuditActivity(String tenantId);

    /** Latest tenant audit rows for one tenant, newest first. */
    List<TenantAuditInfo> recentTenantAudit(String tenantId, int limit);

    /** PostgreSQL database size in bytes (0 when the query fails / not Postgres). */
    long databaseSizeBytes();

    /**
     * Tenant-scoped employee row state (soft-delete flag + employment status),
     * or null when no employee row matches the tenant. Used to refuse a
     * password reset that would resurrect a deleted or EXITED employee's login.
     */
    EmployeeStatus employeeStatus(String tenantId, String employeeId);
}
