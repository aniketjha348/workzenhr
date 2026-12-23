package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.domain.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;

/** Spring Data port of {@code repositories/payment.repository.server.ts}. */
public interface PaymentRepository extends JpaRepository<Payment, String> {

    Page<Payment> findAllByStatus(String status, Pageable pageable);

    Page<Payment> findAllByTenantIdIn(Iterable<String> tenantIds, Pageable pageable);

    Page<Payment> findAllByStatusAndTenantIdIn(String status, Iterable<String> tenantIds, Pageable pageable);

    /** Pending invoices of one subscription (superseded before a new link). */
    java.util.List<Payment> findAllBySubscriptionIdAndStatus(String subscriptionId, String status);

    /**
     * Atomic retry claim (TS {@code claimPaymentRetry}): only a still-FAILED
     * row flips to PAID. Returns the number of rows updated (0 = lost race).
     */
    @Modifying
    @Query("""
            UPDATE Payment p
            SET p.status = 'PAID',
                p.paidAt = :paidAt,
                p.providerRef = :providerRef,
                p.failureReason = NULL
            WHERE p.id = :id AND p.status = 'FAILED'
            """)
    int claimPaymentRetry(@Param("id") String id,
                          @Param("paidAt") Instant paidAt,
                          @Param("providerRef") String providerRef);

    /** Sum helper kept for parity with dashboard revenue reads (impl decides use). */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.status = 'PAID'")
    BigDecimal sumPaidAmount();

    /** Pending renewal invoice for a gateway order (settlement lookup). */
    java.util.Optional<Payment> findFirstByProviderOrderId(String providerOrderId);

    /** Settlement evidence for a gateway payment id (replay detection). */
    java.util.Optional<Payment> findFirstByProviderPaymentId(String providerPaymentId);

    /** Pending invoice for a hosted payment link (payment-link settlement lookup). */
    java.util.Optional<Payment> findFirstByProviderLinkId(String providerLinkId);

    /**
     * Idempotent verified settlement: only a still-PENDING row is marked PAID,
     * with the gateway payment id as evidence. Returns rows updated
     * (0 = already settled or lost race); the unique payment-id index is the
     * second guard against double settlement.
     */
    @Modifying
    @Query("""
            UPDATE Payment p
            SET p.status = 'PAID',
                p.providerPaymentId = :providerPaymentId,
                p.paidAt = :paidAt,
                p.failureReason = NULL
            WHERE p.id = :id AND p.status = 'PENDING'
            """)
    int claimVerifiedPayment(@Param("id") String id,
                             @Param("providerPaymentId") String providerPaymentId,
                             @Param("paidAt") Instant paidAt);

    /** Marks a still-PENDING renewal row FAILED with a reason (gateway failure/mismatch). */
    @Modifying
    @Query("""
            UPDATE Payment p
            SET p.status = 'FAILED', p.failureReason = :reason
            WHERE p.id = :id AND p.status = 'PENDING'
            """)
    int markPendingPaymentFailed(@Param("id") String id, @Param("reason") String reason);
}
