package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.JobQueuePort.JobEnvelope;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Contract tests for the Redis queue using a mocked template. Behaviour that
 * needs a real Redis (BRPOPLPUSH atomicity) is exercised against the live
 * container by the integration job-queue test.
 */
class RedisJobQueueTest {

    private StringRedisTemplate redis;
    private ListOperations<String, String> lists;
    private HashOperations<String, Object, Object> hashes;
    private RedisJobQueue queue;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        lists = mock(ListOperations.class);
        hashes = mock(HashOperations.class);
        when(redis.opsForList()).thenReturn(lists);
        when(redis.opsForHash()).thenReturn(hashes);
        queue = new RedisJobQueue(redis, Duration.ofMinutes(15));
    }

    @Test
    void enqueueWritesPayloadAndPushesId() {
        JobEnvelope job = queue.enqueue("leave-accrual", "manual", "tenant-1");

        assertNotNull(job.id());
        assertEquals("leave-accrual", job.jobName());
        verify(hashes).putAll(eq(JobQueuePortKeys.payload("tenant-1:" + job.id())), any());
        verify(lists).leftPush(eq(JobQueuePortKeys.PENDING), eq("tenant-1:" + job.id()));
    }

    @Test
    void reserveReturnsNullWhenQueueEmpty() {
        when(lists.rightPopAndLeftPush(anyString(), anyString())).thenReturn(null);
        assertNull(queue.reserve("w1"));
    }

    @Test
    void reserveReadsPayloadForClaimedId() {
        Map<Object, Object> fields = new HashMap<>();
        fields.put("id", "job-1");
        fields.put("jobName", "leave-accrual");
        fields.put("trigger", "manual");
        fields.put("enqueuedAt", "2026-01-01T00:00:00Z");
        fields.put("attempts", "0");
        when(lists.rightPopAndLeftPush(anyString(), anyString())).thenReturn("job-1");
        when(hashes.entries(anyString())).thenReturn(fields);

        JobEnvelope job = queue.reserve("w1");

        assertNotNull(job);
        assertEquals("job-1", job.id());
        assertEquals("leave-accrual", job.jobName());
        verify(hashes).put(eq(JobQueuePortKeys.payload("job-1")), eq("claimedAt"), anyString());
    }

    @Test
    void recoverAbandonedReturnsZeroWhenScanIsUnavailable() {
        when(redis.execute(any(org.springframework.data.redis.core.RedisCallback.class))).thenReturn(null);
        assertEquals(0, queue.recoverAbandoned());
    }

    @Test
    void ackRemovesIdAndDeletesPayload() {
        JobEnvelope job = new JobEnvelope("job-1", "x", "t", java.time.Instant.now(), 0, "tenant-1");
        queue.ack("w1", job);

        verify(lists).remove(eq(JobQueuePortKeys.PROCESSING + ":w1"), eq(1L), eq("tenant-1:job-1"));
        verify(redis).delete(eq(JobQueuePortKeys.payload("tenant-1:job-1")));
    }

    @Test
    void nackRequeuesUntilMaxAttempts() {
        JobEnvelope job = new JobEnvelope("job-1", "x", "t", java.time.Instant.now(), 0, "tenant-1");

        assertTrue(queue.nack("w1", job, 3));
        verify(lists).leftPush(eq(JobQueuePortKeys.PENDING), eq("tenant-1:job-1"));

        JobEnvelope last = new JobEnvelope("job-1", "x", "t", java.time.Instant.now(), 2, "tenant-1");
        assertFalse(queue.nack("w1", last, 3));
        verify(lists).leftPush(eq(JobQueuePortKeys.DEAD), eq("tenant-1:job-1"));
    }

    @Test
    void recoverStalledMovesProcessingBackToPending() {
        when(lists.range(anyString(), anyLong(), anyLong())).thenReturn(new ArrayList<>(List.of("a", "b")));

        int recovered = queue.recoverStalled("w1");

        assertEquals(2, recovered);
        verify(lists).leftPush(JobQueuePortKeys.PENDING, "a");
        verify(lists).leftPush(JobQueuePortKeys.PENDING, "b");
    }

    @Test
    void depthsReportsPendingProcessingDead() {
        when(lists.size(anyString())).thenReturn(0L);
        when(redis.keys(anyString())).thenReturn(new java.util.HashSet<>());

        Map<String, Long> depths = queue.depths();

        assertEquals(0L, depths.get("pending"));
        assertEquals(0L, depths.get("dead"));
        assertEquals(0L, depths.get("processing"));
    }

    private static final class JobQueuePortKeys {
        static final String PENDING = "workzenhr:jobs:pending";
        static final String PROCESSING = "workzenhr:jobs:processing";
        static final String DEAD = "workzenhr:jobs:dead";

        static String payload(String id) {
            return "workzenhr:jobs:payload:" + id;
        }
    }
}
