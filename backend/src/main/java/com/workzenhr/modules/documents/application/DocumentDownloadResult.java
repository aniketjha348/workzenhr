package com.workzenhr.modules.documents.application;

/**
 * Visibility-checked download outcome. Carries both ways to serve a file so
 * the caller picks without another storage round-trip:
 * <ul>
 *   <li>{@code bytes} — the object already read (and existence-proven) by the
 *       service; the controller streams these for the local driver, matching
 *       the TS stream path ({@code Content-Disposition: attachment}).</li>
 *   <li>{@code downloadUrl} — a presigned S3 URL when a signing driver is
 *       configured; {@code null} otherwise (the local driver cannot sign, so
 *       it never returns a fake/empty URL).</li>
 * </ul>
 */
public record DocumentDownloadResult(
        String filename, String mimeType, String downloadUrl, long sizeBytes, byte[] bytes) {
}
