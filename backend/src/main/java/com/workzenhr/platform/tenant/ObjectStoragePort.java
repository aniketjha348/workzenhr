package com.workzenhr.platform.tenant;

/**
 * Foundation object-storage port (Task 12, audit §7b C4/C5): the minimal
 * byte-storage surface business modules need without importing the
 * documents module (ArchUnit forbids payroll -&gt; documents). The
 * documents-owned adapter in {@code documents.infrastructure} delegates
 * to {@code DocumentStorageService}; this port deliberately carries its
 * own types only ({@code String}/{@code byte[]}) so {@code platform.tenant}
 * stays foundation-clean.
 *
 * <p>Keys are tenant-prefixed logical paths minted by
 * {@link #generateKey(String, String)}; implementations validate them
 * (traversal rejection lives in the driver). {@link #get} of a missing
 * key lets the driver's {@code NOT_FOUND} {@code BusinessException}
 * pass through unchanged — callers that need a domain-specific 404
 * translate it themselves.
 */
public interface ObjectStoragePort {

    /** Build a tenant-prefixed storage key for an upload ({@code "{tenantId}/{uuid}-{safeName}"}). */
    String generateKey(String tenantId, String fileName);

    /** Store {@code content} under {@code key} with the given content type. */
    void put(String key, byte[] content, String contentType);

    /**
     * Read the bytes at {@code key}. A missing object surfaces as the
     * driver's {@code NOT_FOUND} (404) {@code BusinessException},
     * passed through unchanged.
     */
    byte[] get(String key);

    /** Delete the object at {@code key}; missing keys are not an error. */
    void delete(String key);
}
