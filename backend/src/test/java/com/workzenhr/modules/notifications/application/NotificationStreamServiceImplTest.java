package com.workzenhr.modules.notifications.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Realtime push contract: per-user scoping, persist-then-push payloads, the
 * per-user stream cap and dead-stream cleanup. The emitter is captured through
 * the {@code createEmitter()} seam so no servlet container is needed.
 */
class NotificationStreamServiceImplTest {

    private TestStreamService service;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        service = new TestStreamService(mapper);
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    void subscribeRegistersOneStreamAndSendsConnectedEvent() {
        service.subscribe("tenant-1", "user-1");

        assertEquals(1, service.activeStreamCount("tenant-1", "user-1"));
        assertEquals(1, service.activeStreamCount());
        RecordingEmitter emitter = service.created.get(0);
        assertEquals(1, emitter.events.size());
        assertTrue(text(emitter.events.get(0)).contains("connected"));
    }

    @Test
    void publishPushesToThatUsersStreamsOnly() {
        service.subscribe("tenant-1", "user-1");
        RecordingEmitter mine = service.created.get(0);
        service.subscribe("tenant-1", "user-2");
        RecordingEmitter other = service.created.get(1);
        service.subscribe("tenant-2", "user-1");
        RecordingEmitter otherTenant = service.created.get(2);

        NotificationDTO dto = new NotificationDTO(
                "n-1", "Leave approved", "Enjoy", "LEAVE", "/leave/42", null, Instant.parse("2026-12-10T00:00:00Z"));
        service.publish("tenant-1", "user-1", dto);

        assertEquals(2, mine.events.size()); // connected + notification
        String pushed = text(mine.events.get(1));
        assertTrue(pushed.contains("n-1"), pushed);
        assertTrue(pushed.contains("Leave approved"), pushed);
        assertTrue(pushed.contains("event:notification"), pushed);
        assertEquals(1, other.events.size(), "another user in the same tenant must not receive it");
        assertEquals(1, otherTenant.events.size(), "same user id in another tenant must not receive it");
    }

    @Test
    void publishToUserWithNoStreamIsANoOp() {
        NotificationDTO dto = new NotificationDTO("n-1", "t", "b", "SYSTEM", null, null, Instant.now());

        service.publish("tenant-x", "user-x", dto);

        assertEquals(0, service.activeStreamCount());
    }

    @Test
    void publishDropsDeadStreamsInsteadOfThrowing() {
        service.subscribe("tenant-1", "user-1");
        RecordingEmitter emitter = service.created.get(0);
        emitter.failAfterConnected = true;

        service.publish("tenant-1", "user-1",
                new NotificationDTO("n-1", "t", "b", "SYSTEM", null, null, Instant.now()));

        assertEquals(0, service.activeStreamCount("tenant-1", "user-1"));
    }

    @Test
    void streamCapEvictsTheOldestStreamPerUser() {
        for (int i = 0; i < NotificationStreamService.MAX_STREAMS_PER_USER + 1; i++) {
            service.subscribe("tenant-1", "user-1");
        }

        assertEquals(NotificationStreamService.MAX_STREAMS_PER_USER,
                service.activeStreamCount("tenant-1", "user-1"));
        assertTrue(service.created.get(0).completed, "the oldest stream is closed, not leaked");
        assertEquals(NotificationStreamService.MAX_STREAMS_PER_USER, service.created.stream()
                .filter(emitter -> !emitter.completed).count());
    }

    @Test
    void heartbeatDropsDeadStreamsAndKeepsLiveOnes() {
        service.subscribe("tenant-1", "user-1");
        RecordingEmitter live = service.created.get(0);
        service.subscribe("tenant-1", "user-2");
        RecordingEmitter dead = service.created.get(1);
        dead.failAlways = true;
        int liveEventsBefore = live.events.size();

        service.heartbeat();

        assertTrue(live.events.size() > liveEventsBefore, "live stream receives the keepalive comment");
        assertEquals(0, service.activeStreamCount("tenant-1", "user-2"));
        assertEquals(1, service.activeStreamCount("tenant-1", "user-1"));
    }

    @Test
    void heartbeatClearsStreamsWhoseEmitterWasCompletedByTheContainer() {
        service.subscribe("tenant-1", "user-1");
        RecordingEmitter emitter = service.created.get(0);
        emitter.completed = true; // container completed it without firing our callback

        service.heartbeat();

        assertEquals(0, service.activeStreamCount());
    }

    @Test
    void shutdownClosesEveryStream() {
        service.subscribe("tenant-1", "user-1");
        service.subscribe("tenant-1", "user-2");

        service.shutdown();

        assertTrue(service.created.stream().allMatch(emitter -> emitter.completed));
        assertEquals(0, service.activeStreamCount());
    }

    @Test
    void nullArgumentsAreIgnored() {
        service.publish(null, "user-1", null);
        service.publish("tenant-1", null, null);
        service.publish("tenant-1", "user-1", null);
        assertEquals(0, service.activeStreamCount());
    }

    // ---- helpers -----------------------------------------------------------

    private static String text(SseEmitter.SseEventBuilder builder) {
        StringBuilder out = new StringBuilder();
        Set<ResponseBodyEmitter.DataWithMediaType> parts = builder.build();
        for (ResponseBodyEmitter.DataWithMediaType part : parts) {
            out.append(part.getData());
        }
        return out.toString();
    }

    private static final class RecordingEmitter extends SseEmitter {

        private final List<SseEmitter.SseEventBuilder> events = new CopyOnWriteArrayList<>();
        private boolean completed;
        private boolean failAfterConnected;
        private boolean failAlways;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (completed) {
                // mirrors the container: a completed emitter rejects further sends
                throw new IllegalStateException("ResponseBodyEmitter has already completed");
            }
            if (failAlways) {
                throw new IOException("dead stream");
            }
            if (failAfterConnected && events.size() >= 1) {
                throw new IOException("dead stream");
            }
            events.add(builder);
        }

        @Override
        public void complete() {
            completed = true;
        }
    }

    private static final class TestStreamService extends NotificationStreamServiceImpl {

        private final List<RecordingEmitter> created = new ArrayList<>();

        private TestStreamService(ObjectMapper mapper) {
            super(mapper);
        }

        @Override
        protected SseEmitter createEmitter() {
            RecordingEmitter emitter = new RecordingEmitter();
            created.add(emitter);
            return emitter;
        }
    }
}
