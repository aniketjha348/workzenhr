package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.platform.tenant.ApiErrorRecorder;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Bounded in-memory ring buffer of the most recent unhandled API errors
 * (newest first, max 60 entries — same cap as the TS platform console).
 * Process-local by design: the monitoring screen shows recent failures of
 * this instance, exactly like the TS server.
 */
@Component
public class InMemoryApiErrorRecorder implements ApiErrorRecorder {

    /** Maximum retained entries (TS {@code errorBuffer.length > 60}). */
    public static final int MAX_ENTRIES = 60;

    public record Entry(String method, String path, String code, String message, String at) {
    }

    private final Deque<Entry> entries = new ArrayDeque<>();

    @Override
    public synchronized void record(String method, String path, String code, String message) {
        Entry entry = new Entry(
                method == null ? "" : method,
                path == null ? "" : path,
                code == null || code.isBlank() ? "INTERNAL" : code,
                message == null || message.isBlank() ? "Unknown error" : message,
                Instant.now().toString());
        entries.addFirst(entry);
        while (entries.size() > MAX_ENTRIES) {
            entries.removeLast();
        }
    }

    /** Snapshot of the retained entries, newest first. */
    public synchronized List<Entry> recent() {
        return List.copyOf(new ArrayList<>(entries));
    }

    /** Test helper: drop all retained entries. */
    public synchronized void clear() {
        entries.clear();
    }
}
