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
}
