package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.application.DocumentStorageService;
import com.workzenhr.modules.documents.application.StoredObject;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import org.springframework.stereotype.Component;

/**
 * Documents-owned adapter for the foundation {@link ObjectStoragePort}
 * (Task 12, audit §7b C4/C5): payroll (and any other business module)
 * stores/downloads certificate bytes through this port because ArchUnit
 * forbids a direct payroll -&gt; documents dependency; the precedent is
 * {@code LetterTemplateSnapshotAdapter} / the settlement payslip port.
 *
 * <p>Delegates verbatim to {@link DocumentStorageService} (tenant-prefixed
 * keys, traversal guard, {@code NOT_FOUND} on a missing {@code get} —
 * passed through unchanged as the port contract requires);
 * {@link #get} unwraps {@link StoredObject#content()} because the
 * foundation port speaks plain {@code byte[]}.
 */
@Component
public class ObjectStoragePortAdapter implements ObjectStoragePort {

    private final DocumentStorageService documentStorageService;

    public ObjectStoragePortAdapter(DocumentStorageService documentStorageService) {
        this.documentStorageService = documentStorageService;
    }

    @Override
    public String generateKey(String tenantId, String fileName) {
        return documentStorageService.generateKey(tenantId, fileName);
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        documentStorageService.put(key, content, contentType);
    }

    @Override
    public byte[] get(String key) {
        StoredObject stored = documentStorageService.get(key);
        return stored == null ? null : stored.content();
    }

    @Override
    public void delete(String key) {
        documentStorageService.delete(key);
    }
}
