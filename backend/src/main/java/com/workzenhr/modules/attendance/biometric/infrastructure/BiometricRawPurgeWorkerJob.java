package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricRawEvent;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 30-day raw-payload retention purge (Wave BI) — implements the policy
 * documented in {@code BIOMETRIC_SECURITY.md}/{@code BIOMETRIC_ARCHITECTURE.md}.
 *
 * <p>Only {@code raw_payload} is cleared: the
 * {@code biometric_attendance_events.raw_event_id} FK is NOT NULL, so the
 * raw row must survive — normalized/audit rows and the dedup hashes are
 * preserved. Runs inside the daily-ops batch (declared bean = registered)
 * on the worker thread, i.e. platform scope (BYPASSRLS), so it fans out
 * across every tenant; the {@code @Transactional} boundary keeps each
 * batch atomic.
 */
@Component
public class BiometricRawPurgeWorkerJob implements WorkerJobPort {

    public static final String JOB_NAME = "biometric-raw-purge";
    static final Duration RETENTION = Duration.ofDays(30);
    static final int BATCH_SIZE = 500;

    private static final Logger log = LoggerFactory.getLogger(BiometricRawPurgeWorkerJob.class);

    private final BiometricRawEventRepository rawEventRepository;

    public BiometricRawPurgeWorkerJob(BiometricRawEventRepository rawEventRepository) {
        this.rawEventRepository = rawEventRepository;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    @Transactional
    public WorkerJobResult run(WorkerJobContext ctx) {
        Instant cutoff = ctx.startedAt().minus(RETENTION);
        long purged = 0;
        while (true) {
            List<BiometricRawEvent> candidates =
                    rawEventRepository.findPurgeCandidates(cutoff, PageRequest.of(0, BATCH_SIZE));
            if (candidates == null || candidates.isEmpty()) {
                break;
            }
            List<String> ids = candidates.stream().map(BiometricRawEvent::getId).toList();
            int cleared = rawEventRepository.clearRawPayloads(ids, cutoff);
            if (cleared == 0) {
                // Defensive: rows vanished between select and update; stop
                // rather than loop forever on the same page.
                log.warn("biometric-raw-purge: batch cleared 0 of {} candidate(s) (correlationId={})",
                        ids.size(), ctx.correlationId());
                break;
            }
            purged += cleared;
            if (cleared < BATCH_SIZE) {
                break;
            }
        }
        String message = "purged raw payloads older than 30d: " + purged;
        log.info("biometric-raw-purge {} (correlationId={})", message, ctx.correlationId());
        return WorkerJobResult.ok(JOB_NAME, message);
    }
}
