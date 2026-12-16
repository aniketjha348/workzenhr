package com.workzenhr.platform.tenant;

/**
 * Foundation sink for recent unhandled API errors surfaced on the platform
 * monitoring screen. Implemented by the platformadmin module's in-memory ring
 * buffer; the shared exception handler ({@code common.api.GlobalExceptionHandler})
 * publishes to it when a bean is wired, and never blocks or fails a response
 * if recording throws.
 */
public interface ApiErrorRecorder {

    /**
     * Record one unexpected API failure.
     *
     * @param method HTTP method (e.g. {@code POST})
     * @param path   request path (no query string, no body)
     * @param code   stable error code (e.g. {@code INTERNAL})
     * @param message short server-side message (may be null → "Unknown error")
     */
    void record(String method, String path, String code, String message);
}
