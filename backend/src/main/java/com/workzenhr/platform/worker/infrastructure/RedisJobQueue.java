package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.JobQueuePort;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis-backed {@link JobQueuePort} (reliable-queue pattern over Redis lists).
 *
 * <p>Payloads are stored as hashes under {@code workzenhr:jobs:payload:<id>};
 * the pending and processing channels hold only ids, so {@code BRPOPLPUSH}
 * gives an atomic claim with crash recovery. TTLs bound how long an orphaned
 * payload can linger if a worker dies between reserve and ack.
 */
@Component
public class RedisJobQueue implements JobQueuePort {

    private final StringRedisTemplate redis;
    private final Duration stallTimeout;

    /** Spring entry point when this queue is the primary bean. */
    @org.springframework.beans.factory.annotation.Autowired
    public RedisJobQueue(ObjectProvider<StringRedisTemplate> redisProvider,
                         @Value("${workzenhr.worker.queue.stall-timeout:PT15M}") Duration stallTimeout) {
        this(requireTemplate(redisProvider), stallTimeout);
    }

    /** Explicit-template constructor (used by the consumer's fail-soft wiring and tests). */
    public RedisJobQueue(StringRedisTemplate redis, Duration stallTimeout) {
        if (redis == null) {
            throw new IllegalStateException(
                    "RedisJobQueue requires a StringRedisTemplate; use InMemoryJobQueue when Redis is absent");
        }
        this.redis = redis;
        this.stallTimeout = stallTimeout == null || stallTimeout.isNegative() || stallTimeout.isZero()
                ? Duration.ofMinutes(15)
                : stallTimeout;
    }

    @Override
    public JobEnvelope enqueue(String jobName, String trigger, String tenantId) {
        if (jobName == null || jobName.isBlank()) {
            throw new IllegalArgumentException("jobName must not be blank");
        }
        String tenant = blankToNull(tenantId);
        JobEnvelope job = new JobEnvelope(UUID.randomUUID().toString(), jobName.trim(),
                trigger == null || trigger.isBlank() ? "queued" : trigger.trim(), Instant.now(), 0, tenant);
        writePayload(job);
        redis.opsForList().leftPush(PENDING_KEY, token(job));
        return job;
    }

    @Override
    public JobEnvelope reserve(String workerId) {
        String processingKey = processingKey(workerId);
        String token = redis.opsForList().rightPopAndLeftPush(PENDING_KEY, processingKey);
        if (token == null) {
            return null;
        }
        JobEnvelope job = readPayload(token);
        if (job == null) {
            // Payload vanished (expired/orphaned): drop the token so it never blocks the channel.
            redis.opsForList().remove(processingKey, 1, token);
            return reserve(workerId);
        }
        return job;
    }

    @Override
    public void ack(String workerId, JobEnvelope job) {
        redis.opsForList().remove(processingKey(workerId), 1, token(job));
        redis.delete(payloadKey(token(job)));
    }

    @Override
    public boolean nack(String workerId, JobEnvelope job, int maxAttempts) {
        int attempts = job.attempts() + 1;
        int limit = Math.max(maxAttempts, 1);
        String token = token(job);
        if (attempts >= limit) {
            redis.opsForList().remove(processingKey(workerId), 1, token);
            redis.opsForList().leftPush(DEAD_LETTER_KEY, token);
            redis.expire(payloadKey(token), Duration.ofDays(30));
            return false;
        }
        JobEnvelope retry = new JobEnvelope(job.id(), job.jobName(), job.trigger(),
                job.enqueuedAt(), attempts, job.tenantId());
        writePayload(retry);
        redis.opsForList().remove(processingKey(workerId), 1, token);
        // Re-queue at the tail so a poison job does not starve healthy ones.
        redis.opsForList().leftPush(PENDING_KEY, token);
        return true;
    }

    @Override
    public Map<String, Long> depths() {
        Map<String, Long> depths = new LinkedHashMap<>();
        depths.put("pending", sizeOf(PENDING_KEY));
        // The processing channel is per-worker; sum every worker's list.
        // SCAN, not KEYS: KEYS is O(keyspace) and can stall ElastiCache.
        Long processing = redis.execute((RedisConnection connection) -> {
            long total = 0;
            try (Cursor<byte[]> cursor = connection.keyCommands().scan(
                    ScanOptions.scanOptions().match(PROCESSING_KEY + ":*").count(100).build())) {
                while (cursor.hasNext()) {
                    total += sizeOf(new String(cursor.next(), StandardCharsets.UTF_8));
                }
            }
            return total;
        });
        depths.put("processing", processing == null ? 0L : processing);
        depths.put("dead", sizeOf(DEAD_LETTER_KEY));
        return depths;
    }

    @Override
    public List<JobEnvelope> deadLetters(int limit) {
        List<String> ids = redis.opsForList().range(DEAD_LETTER_KEY, 0, Math.max(limit, 1) - 1L);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<JobEnvelope> out = new ArrayList<>();
        for (String id : ids) {
            JobEnvelope job = readPayload(id);
            if (job != null) {
                out.add(job);
            }
        }
        return out;
    }

    @Override
    public int recoverStalled(String workerId) {
        String processingKey = processingKey(workerId);
        List<String> ids = redis.opsForList().range(processingKey, 0, -1);
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        int recovered = 0;
        for (String id : ids) {
            redis.opsForList().remove(processingKey, 1, id);
            redis.opsForList().leftPush(PENDING_KEY, id);
            recovered++;
        }
        return recovered;
    }

    @Override
    public Duration stallTimeout() {
        return stallTimeout;
    }

    // ------------------------------------------------------------------

    private void writePayload(JobEnvelope job) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("id", job.id());
        fields.put("jobName", job.jobName());
        fields.put("trigger", job.trigger());
        fields.put("enqueuedAt", job.enqueuedAt().toString());
        fields.put("attempts", Integer.toString(job.attempts()));
        fields.put("tenantId", job.tenantId() == null ? "" : job.tenantId());
        redis.opsForHash().putAll(payloadKey(token(job)), fields);
        redis.expire(payloadKey(token(job)), stallTimeout.multipliedBy(4));
    }

    private JobEnvelope readPayload(String token) {
        Map<Object, Object> raw = redis.opsForHash().entries(payloadKey(token));
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return new JobEnvelope(
                    str(raw.get("id")),
                    str(raw.get("jobName")),
                    str(raw.get("trigger")),
                    Instant.parse(str(raw.get("enqueuedAt"))),
                    Integer.parseInt(str(raw.get("attempts"))),
                    blankToNull(str(raw.get("tenantId"))));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /**
     * Channel token: {@code <tenantId>:<jobId>} for a tenant job, {@code _global:<jobId>}
     * for a global job. The tenant segment is what keeps one workspace's job
     * ids (and any accidental id collision) from ever naming another
     * workspace's payload.
     */
    static String token(JobEnvelope job) {
        return token(job.tenantId(), job.id());
    }

    static String token(String tenantId, String jobId) {
        String segment = tenantId == null || tenantId.isBlank() ? "_global" : tenantId;
        return segment + ":" + jobId;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private long sizeOf(String key) {
        Long size = redis.opsForList().size(key);
        return size == null ? 0L : size;
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }

    private static StringRedisTemplate requireTemplate(ObjectProvider<StringRedisTemplate> provider) {
        StringRedisTemplate template = provider == null ? null : provider.getIfAvailable();
        if (template == null) {
            throw new IllegalStateException(
                    "RedisJobQueue requires a StringRedisTemplate bean; use InMemoryJobQueue when Redis is absent");
        }
        return template;
    }

    private static String processingKey(String workerId) {
        return PROCESSING_KEY + ":" + (workerId == null || workerId.isBlank() ? "default" : workerId);
    }

    private static String payloadKey(String id) {
        return PAYLOAD_KEY_PREFIX + id;
    }
}
