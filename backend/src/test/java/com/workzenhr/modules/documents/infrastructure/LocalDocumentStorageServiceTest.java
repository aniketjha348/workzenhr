package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.application.StoredObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalDocumentStorageServiceTest {

    @TempDir
    private Path tempDir;

    private LocalDocumentStorageService storage;

    @BeforeEach
    void setUp() {
        storage = new LocalDocumentStorageService(tempDir);
    }

    @Test
    void putGetDeleteRoundtrip() throws Exception {
        byte[] content = "hello documents".getBytes(StandardCharsets.UTF_8);

        StoredObject stored = storage.put("tenant-1/nested/key.txt", content, "text/plain");

        assertEquals("tenant-1/nested/key.txt", stored.key());
        assertEquals(content.length, stored.size());
        assertEquals("text/plain", stored.contentType());
        assertArrayEquals(content, Files.readAllBytes(tempDir.resolve("tenant-1/nested/key.txt")));

        StoredObject loaded = storage.get("tenant-1/nested/key.txt");
        assertArrayEquals(content, loaded.content());
        assertEquals(content.length, loaded.size());

        storage.delete("tenant-1/nested/key.txt");
        assertFalse(Files.exists(tempDir.resolve("tenant-1/nested/key.txt")));
    }

    @Test
    void getMissingKeyThrowsNotFound() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> storage.get("tenant-1/missing.txt"));
        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
    }

    @Test
    void deleteMissingKeyIsNotAnError() {
        storage.delete("tenant-1/nope.txt");
        storage.delete("tenant-1/nope.txt");
    }

    @Test
    void traversalKeysAreRejectedEverywhere() {
        Path escaped = tempDir.resolve("../evil-secret.txt").normalize();

        BusinessException putEx = assertThrows(BusinessException.class,
                () -> storage.put("../evil-secret.txt", "x".getBytes(StandardCharsets.UTF_8), "text/plain"));
        assertEquals("INVALID_KEY", putEx.errorCode());
        assertFalse(Files.exists(escaped));

        assertThrows(BusinessException.class, () -> storage.get("../evil-secret.txt"));
        assertThrows(BusinessException.class, () -> storage.delete("../evil-secret.txt"));
        assertThrows(BusinessException.class,
                () -> storage.put("tenant-1/../../evil-secret.txt", "x".getBytes(StandardCharsets.UTF_8), "text/plain"));
        assertThrows(BusinessException.class,
                () -> storage.put("tenant-1\\..\\evil-secret.txt", "x".getBytes(StandardCharsets.UTF_8), "text/plain"));
        assertThrows(BusinessException.class,
                () -> storage.put(tempDir.resolve("abs.txt").toString(), "x".getBytes(StandardCharsets.UTF_8), "text/plain"));
        assertThrows(BusinessException.class, () -> storage.get(""));
        assertFalse(Files.exists(escaped));
    }

    @Test
    void presignThrowsCodedNotConfiguredNeverFakesUrl() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> storage.presignDownloadUrl("tenant-1/key.txt", 300));
        assertEquals("STORAGE_NOT_CONFIGURED", ex.errorCode());
        assertEquals(501, ex.status());
    }

    @Test
    void presignStillRejectsTraversalKeys() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> storage.presignDownloadUrl("../evil.txt", 300));
        assertEquals("INVALID_KEY", ex.errorCode());
    }

    @Test
    void generateKeyIsTenantPrefixedAndSanitized() {
        String key = storage.generateKey("tenant-1", "My Offer (final).pdf");
        assertTrue(key.startsWith("tenant-1/"));
        assertTrue(key.contains("My_Offer__final_.pdf"));
        assertFalse(key.equals(storage.generateKey("tenant-1", "My Offer (final).pdf")));
    }

    @Test
    void baseDirComesFromSystemProperty() throws Exception {
        System.setProperty("workzenhr.documents.storage-dir", tempDir.toString());
        try {
            LocalDocumentStorageService fromProperty = new LocalDocumentStorageService();
            byte[] content = "via property".getBytes(StandardCharsets.UTF_8);
            fromProperty.put("tenant-9/a.txt", content, "text/plain");
            assertArrayEquals(content, Files.readAllBytes(tempDir.resolve("tenant-9/a.txt")));
        } finally {
            System.clearProperty("workzenhr.documents.storage-dir");
        }
    }
}
