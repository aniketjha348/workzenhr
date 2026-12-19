package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import com.workzenhr.modules.documents.domain.DocumentVersion;
import com.workzenhr.modules.documents.infrastructure.DocumentAccessLogRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentVersionRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentVersionServiceImplTest {

    private DocumentRepository documentRepository;
    private DocumentVersionRepository versionRepository;
    private DocumentAccessLogRepository accessLogRepository;
    private DocumentStorageService storage;
    private DocumentVersionServiceImpl service;

    @BeforeEach
    void setUp() {
        documentRepository = mock(DocumentRepository.class);
        versionRepository = mock(DocumentVersionRepository.class);
        accessLogRepository = mock(DocumentAccessLogRepository.class);
        storage = mock(DocumentStorageService.class);
        service = new DocumentVersionServiceImpl(
                documentRepository, versionRepository, accessLogRepository, storage);
        when(versionRepository.save(any(DocumentVersion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(storage.generateKey(any(), any())).thenReturn("tenant-1/new-version.pdf");
    }

    private static byte[] pdfBytes() {
        return "%PDF-1.7 version".getBytes(StandardCharsets.UTF_8);
    }

    private static DocumentActorContext hrCtx() {
        return new DocumentActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr",
                List.of("documents:write"), null);
    }

    private static DocumentActorContext employeeCtx() {
        return new DocumentActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-emp",
                List.of(), "emp-1");
    }

    private Document document(int currentVersion, String employeeId, String visibility) {
        Document doc = new Document();
        doc.setId("doc-1");
        doc.setTenantId("tenant-1");
        doc.setEmployeeId(employeeId);
        doc.setName("Contract");
        doc.setCategory("CONTRACT");
        doc.setStoragePath("tenant-1/old.pdf");
        doc.setSizeBytes(10);
        doc.setMimeType("application/pdf");
        doc.setVisibility(visibility);
        doc.setUploadedBy("hr@example.com");
        doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        doc.setCurrentVersion(currentVersion);
        return doc;
    }

    @Test
    void uploadNewVersionAppendsAndMovesPointer() {
        Document doc = document(2, "emp-1", "HR");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));

        DocumentVersionDTO dto = service.uploadNewVersion(
                hrCtx(), "doc-1", "contract.pdf", "application/pdf", pdfBytes(), "  Updated terms  ");

        ArgumentCaptor<DocumentVersion> captor = ArgumentCaptor.forClass(DocumentVersion.class);
        verify(versionRepository).save(captor.capture());
        DocumentVersion version = captor.getValue();
        assertEquals(3, version.getVersionNumber());
        assertEquals("doc-1", version.getDocumentId());
        assertEquals("Updated terms", version.getNote());
        assertEquals("hr@example.com", version.getUploadedBy());
        assertEquals("tenant-1/new-version.pdf", version.getStoragePath());

        assertEquals(3, doc.getCurrentVersion());
        assertEquals("tenant-1/new-version.pdf", doc.getStoragePath());
        assertEquals(pdfBytes().length, doc.getSizeBytes());
        verify(documentRepository).save(doc);

        assertEquals(3, dto.versionNumber());
    }

    @Test
    void uploadNewVersionRejectsUnsupportedTypeAndCleansNothing() {
        Document doc = document(1, null, "ALL");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadNewVersion(
                hrCtx(), "doc-1", "x.html", "text/html",
                "<html>hi</html>".getBytes(StandardCharsets.UTF_8), null));

        assertEquals("UNSUPPORTED_TYPE", ex.errorCode());
        verify(storage, never()).put(any(), any(), any());
    }

    @Test
    void uploadNewVersionRespectsVisibility() {
        Document doc = document(1, "emp-9", "HR");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadNewVersion(
                employeeCtx(), "doc-1", "contract.pdf", "application/pdf", pdfBytes(), null));

        assertEquals("FORBIDDEN", ex.errorCode());
        verify(storage, never()).put(any(), any(), any());
    }

    @Test
    void listVersionsMarksCurrentAndNewestFirst() {
        Document doc = document(2, "emp-1", "ALL");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));
        DocumentVersion v2 = version("v2", 2, "tenant-1/v2.pdf");
        DocumentVersion v1 = version("v1", 1, "tenant-1/v1.pdf");
        when(versionRepository.findByTenantIdAndDocumentIdOrderByVersionNumberDesc("tenant-1", "doc-1"))
                .thenReturn(List.of(v2, v1));

        List<DocumentVersionDTO> rows = service.listVersions(employeeCtx(), "doc-1");

        assertEquals(2, rows.size());
        assertEquals("v2", rows.get(0).id());
        assertEquals(true, rows.get(0).current());
        assertEquals(false, rows.get(1).current());
    }

    @Test
    void downloadVersionChecksAccessAndLogsVersionId() {
        Document doc = document(2, "emp-1", "HR");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));
        DocumentVersion v1 = version("v1", 1, "tenant-1/v1.pdf");
        when(versionRepository.findByIdAndTenantIdAndDocumentId("v1", "tenant-1", "doc-1"))
                .thenReturn(Optional.of(v1));
        when(storage.get("tenant-1/v1.pdf"))
                .thenReturn(new StoredObject("tenant-1/v1.pdf", pdfBytes(), "application/pdf", 15));
        when(storage.presignDownloadUrl("tenant-1/v1.pdf", 300))
                .thenThrow(new BusinessException("STORAGE_NOT_CONFIGURED", 501, "no signer"));

        DocumentDownloadResult result = service.downloadVersion(employeeCtx(), "doc-1", "v1", "10.0.0.1");

        assertNull(result.downloadUrl());
        assertEquals("Contract-v1", result.filename());
        ArgumentCaptor<DocumentAccessLog> logCaptor = ArgumentCaptor.forClass(DocumentAccessLog.class);
        verify(accessLogRepository).save(logCaptor.capture());
        assertEquals("DOWNLOAD_VERSION", logCaptor.getValue().getAction());
        assertEquals("v1", logCaptor.getValue().getDocumentVersionId());
        assertEquals("10.0.0.1", logCaptor.getValue().getIp());
    }

    @Test
    void downloadVersionForbiddenForInvisibleDocument() {
        Document doc = document(2, "emp-9", "HR");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.downloadVersion(employeeCtx(), "doc-1", "v1", null));

        assertEquals("FORBIDDEN", ex.errorCode());
        verify(storage, never()).get(any());
        verify(accessLogRepository, never()).save(any());
    }

    @Test
    void versionFromAnotherTenantIsNotFound() {
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-2"))
                .thenReturn(Optional.empty());
        DocumentActorContext otherTenant = new DocumentActorContext("tenant-2", "x@example.com",
                "HR_ADMIN", "user-x", List.of("documents:write"), null);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadNewVersion(
                otherTenant, "doc-1", "a.pdf", "application/pdf", pdfBytes(), null));
        assertEquals("DOCUMENT_NOT_FOUND", ex.errorCode());
        verify(storage, never()).put(any(), any(), any());
    }

    @Test
    void storagePutFailureDoesNotWriteRows() {
        Document doc = document(1, null, "ALL");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));
        org.mockito.Mockito.doThrow(new RuntimeException("storage down"))
                .when(storage).put(any(), any(), any());

        assertThrows(RuntimeException.class, () -> service.uploadNewVersion(
                hrCtx(), "doc-1", "a.pdf", "application/pdf", pdfBytes(), null));

        verify(versionRepository, never()).save(any());
        verify(documentRepository, never()).save(any());
    }

    private static DocumentVersion version(String id, int number, String path) {
        DocumentVersion version = new DocumentVersion();
        version.setId(id);
        version.setTenantId("tenant-1");
        version.setDocumentId("doc-1");
        version.setVersionNumber(number);
        version.setName("Contract");
        version.setStoragePath(path);
        version.setSizeBytes(15);
        version.setMimeType("application/pdf");
        version.setUploadedBy("hr@example.com");
        version.setCreatedAt(Instant.parse("2026-01-0" + number + "T00:00:00Z"));
        return version;
    }
}
