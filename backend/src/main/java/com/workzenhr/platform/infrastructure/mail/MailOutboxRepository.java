package com.workzenhr.platform.infrastructure.mail;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to the V81 mail outbox. */
public interface MailOutboxRepository extends JpaRepository<MailOutboxEntry, String> {

    /** Due PENDING rows, oldest first, bounded for one worker pass. */
    List<MailOutboxEntry> findTop50ByStatusAndNextAttemptAtBeforeOrderByCreatedAtAsc(
            String status, Instant now);
}
