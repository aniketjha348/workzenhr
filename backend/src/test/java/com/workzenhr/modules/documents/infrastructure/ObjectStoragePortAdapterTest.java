package com.workzenhr.modules.documents.infrastructure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Task 12: the documents-owned {@link ObjectStoragePort} adapter over the
 * real {@link LocalDocumentStorageService} ({@code @TempDir} rooted):
 * generateKey shape, put/get round-trip of the unwrapped bytes, delete,
 * and NOT_FOUND pass-through from the underlying driver.
 */
class ObjectStoragePortAdapterTest {

    @TempDir
    private Path tempDir;

    @Test
    void putGetDeleteRoundTripAndGenerateKeyShape() {
        ObjectStoragePort adapter =
                new ObjectStoragePortAdapter(new LocalDocumentStorageService(tempDir));
        byte[] pdf = "%PDF-1.7 adapter".getBytes(StandardCharsets.UTF_8);

        String key = adapter.generateKey("tenant-1", "My Cert.pdf");
        assertTrue(key.startsWith("tenant-1/"), key);
        assertTrue(key.contains("My_Cert.pdf"), key);
        assertNotEquals(key, adapter.generateKey("tenant-1", "My Cert.pdf"));

        adapter.put(key, pdf, "application/pdf");
        assertArrayEquals(pdf, adapter.get(key));

        adapter.delete(key);
        BusinessException ex = assertThrows(BusinessException.class, () -> adapter.get(key));
        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
    }
}
