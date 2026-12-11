package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.application.DocumentStorageService;
import com.workzenhr.modules.documents.application.StoredObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Local-filesystem implementation of {@link DocumentStorageService} �?" port of
 * the TS local driver ({@code LocalDriver} in
 * {@code infrastructure/storage/storage-drivers.server.ts}).
 *
 * <p><b>Storage decisions (master prompt �'3.14: private storage, signed URLs
 * only after checks, access logs):</b>
 * <ul>
 *   <li>Base directory comes from the system property
 *       {@code workzenhr.documents.storage-dir}, defaulting to
 *       {@code ${java.io.tmpdir}/workzenhr-documents}. Objects live under
 *       tenant-prefixed keys ({@code {tenantId}/{uuid}-{safeName}}); there is
 *       no public HTTP surface for the local driver.</li>
 *   <li><b>Path-traversal guard:</b> keys are validated TS-style (no blank,
 *       absolute, backslash, empty or {@code ..} segments) and the resolved
 *       path is normalized and required to stay under the base directory.
 *       Any escape is rejected with a coded {@link BusinessException}
 *       ({@code INVALID_KEY}, 400) before any filesystem access.</li>
 *   <li><b>No fake signed URLs:</b> the local driver cannot sign, so
 *       {@link #presignDownloadUrl} throws {@code STORAGE_NOT_CONFIGURED}
 *       (501) instead of returning an unsigned/empty URL. Callers stream the
 *       bytes through the API (TS behaviour) or configure an S3 driver.
 *       The key is still validated first, so traversal keys are rejected
 *       with {@code INVALID_KEY} rather than masked as not-configured.</li>
 *   <li>{@code delete} of a missing key is not an error (TS swallows
 *       ENOENT); {@code get} of a missing key throws {@code NOT_FOUND} (404).</li>
 * </ul>
 *
 * <p>Content types are not persisted by the local driver (TS local {@code get}
 * returns body+size only); {@link #get} reports the probed content type when
 * the platform provides one, otherwise {@code null} �?" the {@code Document}
 * row remains the authority for the served media type.
 */
@Service
public class LocalDocumentStorageService implements DocumentStorageService {

    /** System property selecting the local storage root. */
    public static final String STORAGE_DIR_PROPERTY = "workzenhr.documents.storage-dir";

    private final Path baseDir;

    /** Spring entry point: base dir from the {@code workzenhr.documents.storage-dir} system property. */
    @Autowired
    public LocalDocumentStorageService() {
        this(resolveBaseDirFromSystemProperty());
    }

    /** Explicit-root constructor (tests with {@code @TempDir}, embedding callers). */
    public LocalDocumentStorageService(Path baseDir) {
        if (baseDir == null) {
            throw new BusinessException("INVALID_KEY", 400, "Invalid storage key: storage base directory is required");
        }
        this.baseDir = baseDir.toAbsolutePath().normalize();
    }

    /** Convenience overload accepting the base directory as a string path. */
    public LocalDocumentStorageService(String baseDir) {
        this(baseDir == null || baseDir.isBlank() ? null : Path.of(baseDir));
    }

    /** Resolved (absolute, normalized) storage root; exposed for tests/diagnostics. */
    public Path baseDir() {
        return baseDir;
    }

    private static Path resolveBaseDirFromSystemProperty() {
        String configured = System.getProperty(STORAGE_DIR_PROPERTY);
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        String tmpDir = System.getProperty("java.io.tmpdir");
        if (tmpDir == null || tmpDir.isBlank()) {
            tmpDir = ".";
        }
        return Path.of(tmpDir, "workzenhr-documents");
    }

    @Override
    public StoredObject put(String key, byte[] content, String contentType) {
        Path target = resolveKey(key);
        if (content == null) {
            throw new BusinessException("Content is required to store an object.");
        }
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(target, content);
        } catch (IOException e) {
            throw new BusinessException("STORAGE_IO", 500, "Failed to store object: " + key);
        }
        return new StoredObject(key, content, contentType, content.length);
    }

    @Override
    public StoredObject get(String key) {
        Path target = resolveKey(key);
        byte[] content;
        try {
            content = Files.readAllBytes(target);
        } catch (NoSuchFileException e) {
            throw new BusinessException("NOT_FOUND", 404, "Object not found: " + key);
        } catch (IOException e) {
            throw new BusinessException("STORAGE_IO", 500, "Failed to read object: " + key);
        }
        String probed = null;
        try {
            probed = Files.probeContentType(target);
        } catch (IOException ignored) {
            // Content-type probing is best-effort; the Document row is authoritative.
        }
        return new StoredObject(key, content, probed, content.length);
    }

    @Override
    public void delete(String key) {
        Path target = resolveKey(key);
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new BusinessException("STORAGE_IO", 500, "Failed to delete object: " + key);
        }
    }

    @Override
    public String presignDownloadUrl(String key, int expiresInSeconds) {
        // Validate the key first (TS S3 driver asserts safe keys before signing),
        // then refuse honestly: local storage has no signing capability and a
        // fake/empty URL must never be handed out (PRD �'3.14).
        resolveKey(key);
        throw new BusinessException(
                "STORAGE_NOT_CONFIGURED",
                501,
                "Signed download URLs are not configured for local storage; "
                        + "the file must be streamed through the API or an S3 storage driver configured.");
    }

    @Override
    public String generateKey(String tenantId, String fileName) {
        if (tenantId == null || tenantId.isBlank()
                || tenantId.contains("/") || tenantId.contains("\\") || tenantId.contains("..")) {
            throw new BusinessException("INVALID_KEY", 400, "Invalid storage key: tenant id is required");
        }
        String safe = fileName == null ? "" : fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safe.isBlank() || safe.equals(".") || safe.equals("..")) {
            safe = "file";
        }
        // TS: file.name.replace(...).slice(-80) �?" keep the last 80 chars.
        if (safe.length() > 80) {
            safe = safe.substring(safe.length() - 80);
        }
        return tenantId + "/" + UUID.randomUUID() + "-" + safe;
    }

    /**
     * Resolve {@code key} under the base directory with the traversal guard:
     * reject blank/absolute/backslash keys and {@code ""}/{@code ..} segments
     * (TS {@code assertSafeKey}), then require the normalized path to start
     * with the normalized base directory.
     */
    private Path resolveKey(String key) {
        if (key == null || key.isBlank() || key.contains("\\")) {
            throw invalidKey(key);
        }
        Path relative;
        try {
            relative = Path.of(key);
        } catch (RuntimeException e) {
            throw invalidKey(key);
        }
        if (relative.isAbsolute()) {
            throw invalidKey(key);
        }
        for (String segment : key.split("/")) {
            if (segment.isEmpty() || segment.equals("..")) {
                throw invalidKey(key);
            }
        }
        Path resolved = baseDir.resolve(relative).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw invalidKey(key);
        }
        return resolved;
    }

    private static BusinessException invalidKey(String key) {
        return new BusinessException("INVALID_KEY", 400, "Invalid storage key: " + key);
    }
}
