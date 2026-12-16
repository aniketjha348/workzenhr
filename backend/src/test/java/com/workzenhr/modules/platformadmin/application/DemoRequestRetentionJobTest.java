package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Demo-request PII retention sweep: eligibility, anonymise/delete modes, audit trail. */
class DemoRequestRetentionJobTest {

    private final PlatformSettingsService settingsService = mock(PlatformSettingsService.class);
    private final DemoRequestRepository demoRepo = mock(DemoRequestRepository.class);
    private final PlatformAuditLogRepository auditRepo = mock(PlatformAuditLogRepository.class);
    private final DemoRequestRetentionJob job =
            new DemoRequestRetentionJob(settingsService, demoRepo, auditRepo);

    private void policy(boolean enabled, Integer days, String mode) {
        PlatformSettingsDto settings = new PlatformSettingsDto(
                "WorkZen HR", "support@workzenhr.example", "workzenhr.example",
                null, null, Map.of(), null,
                new PlatformSettingsDto.DemoRetentionSettingsDto(enabled, days, mode));
        when(settingsService.getPlatformSettings())
                .thenReturn(new PlatformSettingsResponseDto(settings));
    }

    private static DemoRequest demo(String id, String status, boolean legalHold,
                                    Instant anonymisedAt, Instant createdAt) {
        DemoRequest request = new DemoRequest();
        request.setId(id);
        request.setName("Lead " + id);
        request.setEmail("lead@example.com");
        request.setCompany("Acme");
        request.setCompanySize("50-200");
        request.setMessage("Need a demo");
        request.setStatus(status);
        request.setLegalHold(legalHold);
        request.setAnonymisedAt(anonymisedAt);
        request.setCreatedAt(createdAt);
        return request;
    }

    @Test
    void disabledPolicyIsANoOp() {
        policy(false, 180, "ANONYMIZE");

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertEquals(DemoRequestRetentionJob.JOB_NAME, result.jobName());
        assertTrue(result.message().contains("disabled"));
        verify(demoRepo, never()).findAllByCreatedAtBeforeAndLegalHoldFalseAndAnonymisedAtIsNullAndStatusNotIn(
                any(), anyList());
        verify(auditRepo, never()).save(any());
    }

    @Test
    void anonymiseModeKeepsAnalyticsAndWritesAuditPerRow() {
        policy(true, 180, "ANONYMIZE");
        DemoRequest old = demo("d1", "CLOSED", false, null, Instant.parse("2026-01-01T00:00:00Z"));
        when(demoRepo.findAllByCreatedAtBeforeAndLegalHoldFalseAndAnonymisedAtIsNullAndStatusNotIn(
                any(Instant.class), eq(DemoRequestRetentionJob.ACTIVE_DEMO_STATUSES)))
                .thenReturn(List.of(old));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertEquals("anonymised=1, deleted=0", result.message());
        assertEquals("Anonymised", old.getName());
        assertEquals("anon-d1@invalid.local", old.getEmail());
        assertEquals("Anonymised", old.getCompany());
        assertNull(old.getMessage());
        assertNotNull(old.getAnonymisedAt());
        assertEquals("CLOSED", old.getStatus(), "analytical status survives");
        assertEquals("50-200", old.getCompanySize(), "company size survives");
        verify(demoRepo).save(old);
        verify(demoRepo, never()).delete(any());

        ArgumentCaptor<com.workzenhr.modules.platformadmin.domain.PlatformAuditLog> captor =
                ArgumentCaptor.forClass(com.workzenhr.modules.platformadmin.domain.PlatformAuditLog.class);
        verify(auditRepo).save(captor.capture());
        var log = captor.getValue();
        assertEquals("demo_request.anonymised", log.getAction());
        assertEquals("DEMO_REQUEST", log.getEntityType());
        assertEquals("d1", log.getEntityId());
        assertEquals(DemoRequestRetentionJob.RETENTION_ACTOR_EMAIL, log.getActorEmail());
        assertNotNull(log.getMetadata());
        assertTrue(log.getMetadata().contains("\"retentionDays\":180"));
        assertTrue(log.getMetadata().contains("\"mode\":\"ANONYMIZE\""));
    }

    @Test
    void deleteModeDeletesRowsAndAuditsThem() {
        policy(true, 90, "DELETE");
        DemoRequest old = demo("d2", "CLOSED", false, null, Instant.parse("2026-01-01T00:00:00Z"));
        when(demoRepo.findAllByCreatedAtBeforeAndLegalHoldFalseAndAnonymisedAtIsNullAndStatusNotIn(
                any(Instant.class), eq(DemoRequestRetentionJob.ACTIVE_DEMO_STATUSES)))
                .thenReturn(List.of(old));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertEquals("anonymised=0, deleted=1", result.message());
        verify(demoRepo).delete(old);
        verify(demoRepo, never()).save(any());
        verify(auditRepo).save(org.mockito.ArgumentMatchers.argThat(
                log -> "demo_request.deleted".equals(log.getAction())
                        && "d2".equals(log.getEntityId())));
    }

    @Test
    void eligibilityRuleSkipsActiveLeadsLegalHoldsAnonymisedAndFreshRows() {
        Instant now = Instant.parse("2026-12-16T00:00:00Z");
        Instant cutoff = DemoRequestRetentionJob.retentionCutoff(180, now);
        Instant old = cutoff.minusSeconds(60);
        Instant fresh = now.minusSeconds(60);

        assertTrue(DemoRequestRetentionJob.isEligibleForRetention("CLOSED", false, null, old, cutoff));
        assertFalse(DemoRequestRetentionJob.isEligibleForRetention("NEW", false, null, old, cutoff));
        assertFalse(DemoRequestRetentionJob.isEligibleForRetention("CONTACTED", false, null, old, cutoff));
        assertFalse(DemoRequestRetentionJob.isEligibleForRetention("CLOSED", true, null, old, cutoff));
        assertFalse(DemoRequestRetentionJob.isEligibleForRetention(
                "CLOSED", false, old, old, cutoff));
        assertFalse(DemoRequestRetentionJob.isEligibleForRetention("CLOSED", false, null, fresh, cutoff));
        assertFalse(DemoRequestRetentionJob.isEligibleForRetention("CLOSED", false, null, null, cutoff));
    }

    @Test
    void defaultRetentionWindowIs180DaysWhenUnset() {
        Instant now = Instant.parse("2026-12-16T00:00:00Z");
        assertEquals(now.minus(java.time.Duration.ofDays(180)),
                DemoRequestRetentionJob.retentionCutoff(180, now));
        assertEquals(now, DemoRequestRetentionJob.retentionCutoff(-5, now));
    }
}
