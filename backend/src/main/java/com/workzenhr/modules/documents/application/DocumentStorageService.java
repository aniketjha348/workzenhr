package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import java.util.UUID;

/**
 * Storage abstraction ported from {@code StorageDriver}
 * (src/infrastructure/storage/storage-drivers.server.ts): local filesystem
 * driver by default, S3-compatible driver when configured. Keys are
 * tenant-prefixed logical paths ({@code "{tenantId}/{uuid}-{name}"}) and
 * implementations MUST reject traversal ({@code ..}, absolute paths,
 * backslashes).
 * <p>
 * Two drivers ship today: the local filesystem driver (default) and the S3
 * driver. The integrator picks the driver via env {@code STORAGE_DRIVER=local|s3},
 * {@code S3_BUCKET}, {@code S3_REGION}; S3 downloads can redirect to a presigned
 * URL (TTL clamped to 60..3600s, default 300s) while the local driver streams
 * bytes through the API.
 */
public interface DocumentStorageService {

    /** Store {@code content} under {@code key}; returns the stored object metadata. */
    StoredObject put(String key, byte[] content, String contentType);

    /** Read the object at {@code key}; throws if missing (TS StorageError NOT_FOUND). */
    StoredObject get(String key);

    /** Delete the object at {@code key}; missing keys are not an error (TS local driver swallows ENOENT). */
    void delete(String key);

    /**
     * Presigned download URL for {@code key} (S3 only; local driver returns
     * "" in TS because routes stream bytes instead).
     */
    String presignDownloadUrl(String key, int expiresInSeconds);

    /** Build a tenant-prefixed storage key for an upload ({@code "{tenantId}/{uuid}-{safeName}"}). */
    default String generateKey(String tenantId, String fileName) {
        if (tenantId == null || tenantId.isBlank()
                || tenantId.contains("/") || tenantId.contains("\\") || tenantId.contains("..")) {
            throw new BusinessException("INVALID_KEY", 400, "Invalid storage key: tenant id is required");
        }
        String safe = fileName == null ? "" : fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safe.isBlank() || safe.equals(".") || safe.equals("..")) {
            safe = "file";
        }
        // TS: file.name.replace(...).slice(-80) - keep the last 80 chars.
        if (safe.length() > 80) {
            safe = safe.substring(safe.length() - 80);
        }
        return tenantId + "/" + UUID.randomUUID() + "-" + safe;
    }

    /** Reject blank/absolute/backslash keys and empty or {@code ..} segments. */
    static String assertSafeKey(String key) {
        if (key == null || key.isBlank() || key.contains("\\") || key.startsWith("/")) {
            throw new BusinessException("INVALID_KEY", 400, "Invalid storage key: " + key);
        }
        for (String segment : key.split("/")) {
            if (segment.isEmpty() || segment.equals("..")) {
                throw new BusinessException("INVALID_KEY", 400, "Invalid storage key: " + key);
            }
        }
        return key;
    }
}
