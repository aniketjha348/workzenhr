package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

/** Spring Data port of {@code demo-request.repository.server.ts} (+ retention/dash/MON queries). */
public interface DemoRequestRepository extends JpaRepository<DemoRequest, String> {

    List<DemoRequest> findTop50ByOrderByCreatedAtDesc();

    List<DemoRequest> findTop5ByOrderByCreatedAtDesc();

    /** Inbox triage count for the dashboard. */
    long countByStatus(String status);

    /** Retention sweep candidates (TS: older than cutoff, no legal hold, not anonymised, not active lead). */
    List<DemoRequest> findAllByCreatedAtBeforeAndLegalHoldFalseAndAnonymisedAtIsNullAndStatusNotIn(
            Instant cutoff, List<String> excludedStatuses);
}
