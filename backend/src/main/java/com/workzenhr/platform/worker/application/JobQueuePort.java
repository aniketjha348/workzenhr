package com.workzenhr.platform.worker.application;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Durable background-job queue (master prompt §14: queue in Redis, workers
 * pick up jobs, retries and a dead-letter channel for exhausted messages).
 *
 * <p><b>Why a queue at all:</b> the cron-only scheduler runs every handler
 * exactly once at 02:00 and keeps results in memory. A durable queue makes a
 * job <i>survive a restart</i>, lets more than one app instance share the work
 * (a job is claimed by exactly one worker), and gives failed jobs a bounded
 * retry plus a dead-letter trail instead of a single log line.
 *
 * <p><b>Design:</b> Redis lists + a processing list (BRPOPLPUSH reliability
 * pattern):
 * <ul>
 *   <li>{@code enqueue} pushes a job id onto the pending list; the full job
 *       payload lives in a hash.</li>
 *   <li>{@code reserve} atomically moves the oldest pending id onto the
 *       per-worker processing list, so a crash mid-run leaves it recoverable.</li>
 *   <li>{@code ack} removes the id from processing and deletes the payload.</li>
 *   <li>{@code nack} re-queues (with an incremented attempt count) until
 *       {@code maxAttempts}, then moves the payload to the dead-letter list.</li>
 *   <li>{@code recoverStalled} returns ids stranded on a dead worker's
 *       processing list to the pending list.</li>
 * </ul>
 * Every method is implemented by {@code RedisJobQueue}; an in-memory
 * {@code InMemoryJobQueue} is used when no Redis bean is present (tests and
 * single-process dev), so the worker framework never hard-depends on Redis
 * being reachable at boot — same fail-soft posture as {@code LoginRateLimiter}.
 */
public interface JobQueuePort {

    /** Names used in Redis; exposed for operator tooling and shutdown recovery. */
    String PENDING_KEY = "workzenhr:jobs:pending";
    String PROCESSING_KEY = "workzenhr:jobs:processing";
    String DEAD_LETTER_KEY = "workzenhr:jobs:dead";
    String PAYLOAD_KEY_PREFIX = "workzenhr:jobs:payload:";

    /**
     * A queued job: stable id, owning tenant, handler name, trigger and
     * enqueue time.
     *
     * <p>{@code tenantId} is the server-derived tenant the job belongs to. It
     * travels with the job so the consumer can re-verify tenant state
     * (ACTIVE) before running a tenant-scoped handler, and it is the key
     * segment for per-tenant Redis channels. {@code null} is reserved for
     * genuinely global jobs (the daily-ops sweep), never for a tenant job.
     */
    record JobEnvelope(String id, String jobName, String trigger, java.time.Instant enqueuedAt,
                       int attempts, String tenantId) {
        public JobEnvelope {
            if (id == null || id.isBlank() || jobName == null || jobName.isBlank()) {
                throw new IllegalArgumentException("job id and name must not be blank");
            }
            attempts = Math.max(attempts, 0);
        }
    }

    /**
     * Pushes a job for a handler. Returns the envelope (with its generated id).
     *
     * @param tenantId server-derived owning tenant, or {@code null} only for a
     *                 global job
     */
    JobEnvelope enqueue(String jobName, String trigger, String tenantId);

    /**
     * Atomically claims the oldest pending job, moving it onto this worker's
     * processing list. Returns {@code null} when the queue is empty.
     */
    JobEnvelope reserve(String workerId);

    /** Acknowledges a finished job (success or unrecoverable failure handled by caller). */
    void ack(String workerId, JobEnvelope job);

    /**
     * Returns a failed job to the pending list for a retry, or moves it to the
     * dead-letter channel once {@code job.attempts() + 1 >= maxAttempts}.
     * Returns {@code true} when the job was re-queued, {@code false} when it
     * was dead-lettered.
     */
    boolean nack(String workerId, JobEnvelope job, int maxAttempts);

    /** Depth of each queue channel, for monitoring. */
    Map<String, Long> depths();

    /** Dead-lettered envelopes, oldest first (bounded by {@code limit}). */
    List<JobEnvelope> deadLetters(int limit);

    /**
     * Moves ids stranded on {@code workerId}'s processing list back to the
     * pending list (called on startup for this worker's own prior id, and by
     * operators for a crashed instance). Returns the number recovered.
     */
    int recoverStalled(String workerId);

    /**
     * Scans every worker's processing list and returns jobs whose claim is
     * older than {@link #stallTimeout()} (or whose payload is gone) to the
     * pending list. Unlike {@link #recoverStalled(String)}, this finds jobs
     * stranded by a dead process whose random worker id is no longer known.
     * Implementations that cannot tell claim age return 0.
     */
    default int recoverAbandoned() {
        return 0;
    }

    /** How long a worker may hold a job before {@code recoverStalled} is expected to run. */
    Duration stallTimeout();
}
