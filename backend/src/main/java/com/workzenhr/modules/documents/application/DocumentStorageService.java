package com.workzenhr.modules.documents.application;

/**
 * Storage abstraction ported from {@code StorageDriver}
 * (src/infrastructure/storage/storage-drivers.server.ts): local filesystem
 * driver by default, S3-compatible driver when configured. Keys are
 * tenant-prefixed logical paths ({@code "{tenantId}/{uuid}-{name}"}) and
 * implementations MUST reject traversal ({@code ..}, absolute paths,
 * backslashes).
 * <p>
 * Interface only in this port — no S3/local implementation yet. The
 * integrator picks the driver (env {@code STORAGE_DRIVER=local|s3},
 * {@code S3_BUCKET}, {@code S3_REGION}, SSE options) and decides whether
 * downloads stream bytes through the API or redirect to a presigned URL
 * (local driver has no presigning: TS streams bytes; S3 signedUrl TTL is
 * clamped to 60..3600s, default 300s).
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
    String generateKey(String tenantId, String fileName);
}
