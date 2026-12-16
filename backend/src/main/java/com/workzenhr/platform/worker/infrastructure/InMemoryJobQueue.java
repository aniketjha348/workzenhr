package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.JobQueuePort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Process-local {@link JobQueuePort} used when Redis is not configured (unit
 * tests, single-process dev). Same contract as {@link RedisJobQueue}: one
 * claim per job, bounded retries, dead-letter after exhaustion, and per-worker
 * processing lists so {@link #recoverStalled} can be exercised in tests.
 *
 * <p>Not durable across restarts by design — that is exactly what the Redis
 * implementation buys in production.
 */
public class InMemoryJobQueue implements JobQueuePort {

    private final Object lock = new Object();
    private final Map<String, JobEnvelope> payloads = new HashMap<>();
    private final Deque<String> pending = new ArrayDeque<>();
    private final Map<String, Deque<String>> processing = new HashMap<>();
    private final Deque<String> dead = new ArrayDeque<>();
    private final Map<String, Instant> claimedAt = new HashMap<>();
    private final Duration stallTimeout;
    private final Clock clock;

    public InMemoryJobQueue() {
        this(Duration.ofMinutes(15));
    }

    public InMemoryJobQueue(Duration stallTimeout) {
        this(stallTimeout, Clock.systemUTC());
    }

    public InMemoryJobQueue(Duration stallTimeout, Clock clock) {
        this.stallTimeout = stallTimeout == null ? Duration.ofMinutes(15) : stallTimeout;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    public JobEnvelope enqueue(String jobName, String trigger, String tenantId) {
        if (jobName == null || jobName.isBlank()) {
            throw new IllegalArgumentException("jobName must not be blank");
        }
        synchronized (lock) {
            JobEnvelope job = new JobEnvelope(UUID.randomUUID().toString(), jobName.trim(),
                    trigger == null || trigger.isBlank() ? "queued" : trigger.trim(), Instant.now(), 0,
                    blankToNull(tenantId));
            payloads.put(job.id(), job);
            pending.addLast(job.id());
            return job;
        }
    }

    @Override
    public JobEnvelope reserve(String workerId) {
        synchronized (lock) {
            while (!pending.isEmpty()) {
                String id = pending.pollFirst();
                JobEnvelope job = payloads.get(id);
                if (job == null) {
                    continue; // orphaned id
                }
                processing.computeIfAbsent(workerId, k -> new ArrayDeque<>()).addLast(id);
                claimedAt.put(id, clock.instant());
                return job;
            }
            return null;
        }
    }

    @Override
    public void ack(String workerId, JobEnvelope job) {
        synchronized (lock) {
            removeFromProcessing(workerId, job.id());
            claimedAt.remove(job.id());
            payloads.remove(job.id());
        }
    }

    @Override
    public boolean nack(String workerId, JobEnvelope job, int maxAttempts) {
        synchronized (lock) {
            int attempts = job.attempts() + 1;
            removeFromProcessing(workerId, job.id());
            claimedAt.remove(job.id());
            if (attempts >= Math.max(maxAttempts, 1)) {
                dead.addLast(job.id());
                payloads.put(job.id(), new JobEnvelope(job.id(), job.jobName(), job.trigger(),
                        job.enqueuedAt(), attempts, job.tenantId()));
                return false;
            }
            payloads.put(job.id(), new JobEnvelope(job.id(), job.jobName(), job.trigger(),
                    job.enqueuedAt(), attempts, job.tenantId()));
            pending.addLast(job.id());
            return true;
        }
    }

    @Override
    public Map<String, Long> depths() {
        synchronized (lock) {
            long processingCount = processing.values().stream().mapToLong(Deque::size).sum();
            Map<String, Long> depths = new LinkedHashMap<>();
            depths.put("pending", (long) pending.size());
            depths.put("processing", processingCount);
            depths.put("dead", (long) dead.size());
            return depths;
        }
    }

    @Override
    public List<JobEnvelope> deadLetters(int limit) {
        synchronized (lock) {
            List<JobEnvelope> out = new ArrayList<>();
            int bounded = Math.max(limit, 1);
            int i = 0;
            for (String id : dead) {
                if (i++ >= bounded) {
                    break;
                }
                JobEnvelope job = payloads.get(id);
                if (job != null) {
                    out.add(job);
                }
            }
            return out;
        }
    }

    @Override
    public int recoverStalled(String workerId) {
        synchronized (lock) {
            Deque<String> stranded = processing.remove(workerId);
            if (stranded == null || stranded.isEmpty()) {
                return 0;
            }
            int recovered = 0;
            while (!stranded.isEmpty()) {
                String id = stranded.pollLast();
                pending.addFirst(id);
                recovered++;
            }
            return recovered;
        }
    }

    @Override
    public int recoverAbandoned() {
        synchronized (lock) {
            Instant cutoff = clock.instant().minus(stallTimeout);
            int recovered = 0;
            for (Map.Entry<String, Deque<String>> entry : processing.entrySet()) {
                Deque<String> list = entry.getValue();
                if (list == null || list.isEmpty()) {
                    continue;
                }
                var iterator = list.iterator();
                while (iterator.hasNext()) {
                    String id = iterator.next();
                    Instant claimed = claimedAt.get(id);
                    boolean expired = claimed == null || !claimed.isAfter(cutoff);
                    if (expired) {
                        iterator.remove();
                        claimedAt.remove(id);
                        if (payloads.containsKey(id)) {
                            pending.addFirst(id);
                            recovered++;
                        }
                    }
                }
            }
            return recovered;
        }
    }

    @Override
    public Duration stallTimeout() {
        return stallTimeout;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void removeFromProcessing(String workerId, String id) {
        Deque<String> list = processing.get(workerId);
        if (list != null) {
            list.remove(id);
        }
    }
}
