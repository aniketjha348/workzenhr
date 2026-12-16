package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Demo-request PII retention sweep (port of TS
 * {@code demo-request-retention.server.ts}), registered as a daily-ops
 * handler. Policy comes from platform settings {@code demoRetention}:
 *
 * <ul>
 *   <li>Only processed leads are eligible: {@code NEW}/{@code CONTACTED} are
 *       active leads and are always excluded, as are legal holds and already
 *       anonymised rows.</li>
 *   <li>Default 180 days after creation, then ANONYMIZE (analytical fields
 *       survive: status, company size, dates). {@code DELETE} mode removes the
 *       row.</li>
 *   <li>Every operation writes one {@code platform_audit_log} row with the
 *       policy parameters, so anonymisations/deletions are reconstructable
 *       from the audit trail.</li>
 * </ul>
 */
@Component
public class DemoRequestRetentionJob implements WorkerJobPort {

    public static final String JOB_NAME = "demo-request-retention";
    public static final String RETENTION_ACTOR_EMAIL = "system@workzenhr.example";
    /** Lead statuses still being worked: never touched by retention. */
    public static final List<String> ACTIVE_DEMO_STATUSES = List.of("NEW", "CONTACTED");
    public static final int DEFAULT_RETENTION_DAYS = 180;
    public static final String MODE_ANONYMIZE = "ANONYMIZE";
    public static final String MODE_DELETE = "DELETE";

    private static final PlatformActorContextDto SYSTEM_ACTOR =
            new PlatformActorContextDto(null, RETENTION_ACTOR_EMAIL, "SYSTEM");

    private final PlatformSettingsService settingsService;
    private final DemoRequestRepository demoRequestRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;

    public DemoRequestRetentionJob(PlatformSettingsService settingsService,
                                   DemoRequestRepository demoRequestRepository,
                                   PlatformAuditLogRepository platformAuditLogRepository) {
        this.settingsService = settingsService;
        this.demoRequestRepository = demoRequestRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    /** Pure eligibility rule (TS {@code isEligibleForRetention}). */
    public static boolean isEligibleForRetention(String status, boolean legalHold,
                                                 Instant anonymisedAt, Instant createdAt, Instant cutoff) {
        if (legalHold || anonymisedAt != null || cutoff == null || createdAt == null) {
            return false;
        }
        if (status != null && ACTIVE_DEMO_STATUSES.contains(status)) {
            return false;
        }
        return createdAt.isBefore(cutoff);
    }

    /** Cutoff instant for a retention window ending at {@code now}. */
    public static Instant retentionCutoff(int retentionDays, Instant now) {
        int days = Math.max(retentionDays, 0);
        return now.minus(Duration.ofDays(days));
    }

    @Override
    @Transactional
    public WorkerJobResult run(WorkerJobContext ctx) {
        Instant now = Instant.now();
        PlatformSettingsDto.DemoRetentionSettingsDto policy = currentPolicy();
        if (policy == null || !Boolean.TRUE.equals(policy.enabled())) {
            return WorkerJobResult.ok(JOB_NAME, "demo retention disabled", Instant.now());
        }
        int retentionDays = policy.retentionDays() == null
                ? DEFAULT_RETENTION_DAYS : policy.retentionDays();
        String mode = MODE_DELETE.equalsIgnoreCase(policy.mode()) ? MODE_DELETE : MODE_ANONYMIZE;
        Instant cutoff = retentionCutoff(retentionDays, now);

        List<DemoRequest> candidates = demoRequestRepository
                .findAllByCreatedAtBeforeAndLegalHoldFalseAndAnonymisedAtIsNullAndStatusNotIn(
                        cutoff, ACTIVE_DEMO_STATUSES);
        int anonymised = 0;
        int deleted = 0;
        for (DemoRequest row : candidates == null ? List.<DemoRequest>of() : candidates) {
            if (row == null || row.getId() == null) {
                continue;
            }
            if (!isEligibleForRetention(row.getStatus(), row.isLegalHold(),
                    row.getAnonymisedAt(), row.getCreatedAt(), cutoff)) {
                continue;
            }
            String metadata = auditMetadata(policy, row, retentionDays, mode, cutoff);
            if (MODE_DELETE.equals(mode)) {
                demoRequestRepository.delete(row);
                PlatformAuditLogs.write(platformAuditLogRepository, SYSTEM_ACTOR,
                        "demo_request.deleted", "DEMO_REQUEST", row.getId(),
                        "Demo request " + row.getId() + " deleted by the " + retentionDays
                                + "-day retention policy.",
                        metadata, null);
                deleted++;
            } else {
                row.setName("Anonymised");
                row.setEmail("anon-" + row.getId() + "@invalid.local");
                row.setCompany("Anonymised");
                row.setMessage(null);
                row.setAnonymisedAt(now);
                demoRequestRepository.save(row);
                PlatformAuditLogs.write(platformAuditLogRepository, SYSTEM_ACTOR,
                        "demo_request.anonymised", "DEMO_REQUEST", row.getId(),
                        "Demo request " + row.getId() + " anonymised by the " + retentionDays
                                + "-day retention policy.",
                        metadata, null);
                anonymised++;
            }
        }
        return WorkerJobResult.ok(JOB_NAME,
                "anonymised=" + anonymised + ", deleted=" + deleted, Instant.now());
    }

    private PlatformSettingsDto.DemoRetentionSettingsDto currentPolicy() {
        PlatformSettingsResponseDto response = settingsService.getPlatformSettings();
        if (response == null || response.settings() == null) {
            return null;
        }
        return response.settings().demoRetention();
    }

    private static String auditMetadata(PlatformSettingsDto.DemoRetentionSettingsDto policy,
                                        DemoRequest row, int retentionDays, String mode,
                                        Instant cutoff) {
        Map<String, Object> entries = new LinkedHashMap<>();
        entries.put("retentionDays", retentionDays);
        entries.put("mode", mode);
        entries.put("status", row.getStatus());
        entries.put("companySizeKept", row.getCompanySize() != null);
        entries.put("recordCreatedAt", row.getCreatedAt() == null ? null : row.getCreatedAt().toString());
        entries.put("cutoff", cutoff.toString());
        return PlatformAuditLogs.metadata(entries);
    }
}
