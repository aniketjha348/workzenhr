package com.workzenhr.platform.infrastructure.mail;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access to the V81 mail outbox. */
public interface MailOutboxRepository extends JpaRepository<MailOutboxEntry, String> {

    /** Due PENDING rows, oldest first, bounded for one worker pass. */
    List<MailOutboxEntry> findTop50ByStatusAndNextAttemptAtBeforeOrderByCreatedAtAsc(
            String status, Instant now);

    /**
     * Atomic per-row claim: leases a still-due PENDING row to one worker by
     * moving {@code nextAttemptAt} forward (the same mechanism as the webhook
     * delivery outbox). Returns 1 only for the caller that won the row; every
     * other concurrent worker gets 0 and must skip it. A crashed worker's
     * lease expires with the timestamp, making the row due again (at-least-
     * once delivery).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update MailOutboxEntry m set m.nextAttemptAt = :leaseUntil, m.updatedAt = :now "
            + "where m.id = :id and m.status = :status and m.nextAttemptAt < :now")
    int claim(@Param("id") String id,
              @Param("status") String status,
              @Param("now") Instant now,
              @Param("leaseUntil") Instant leaseUntil);
}
