package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import com.workzenhr.modules.documents.domain.DocumentVersion;
import com.workzenhr.modules.documents.infrastructure.DocumentAccessLogRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentVersionRepository;
import com.workzenhr.modules.documents.infrastructure.LocalDocumentStorageService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentServiceImplTest {

    @TempDir
    private Path tempDir;

    private DocumentRepository documentRepository;
    private DocumentAccessLogRepository accessLogRepository;
    private DocumentStorageService storage;
    private DocumentVersionRepository versionRepository;
    private DocumentServiceImpl service;

    @BeforeEach
    void setUp() {
        documentRepository = mock(DocumentRepository.class);
        accessLogRepository = mock(DocumentAccessLogRepository.class);
        storage = mock(DocumentStorageService.class);
        versionRepository = mock(DocumentVersionRepository.class);
        service = new DocumentServiceImpl(documentRepository, accessLogRepository, storage, versionRepository);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));
        when(storage.generateKey(any(), any())).thenReturn("tenant-1/fixed-key.pdf");
    }

    private static DocumentActorContext hrCtx() {
        return new DocumentActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr",
                List.of("documents:write"), null);
    }

    private static DocumentActorContext employeeCtx() {
        return new DocumentActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-emp",
                List.of(), "emp-1");
    }

    private static byte[] pdfBytes() {
        return "%PDF-1.7 fake-but-magical".getBytes(StandardCharsets.UTF_8);
    }

    private Document document(String id, String employeeId, String visibility) {
        Document doc = new Document();
        doc.setId(id);
        doc.setTenantId("tenant-1");
        doc.setEmployeeId(employeeId);
        doc.setName("Offer Letter");
        doc.setCategory("OFFER_LETTER");
        doc.setStoragePath("tenant-1/" + id + ".pdf");
        doc.setSizeBytes(24);
        doc.setMimeType("application/pdf");
        doc.setVisibility(visibility);
        doc.setUploadedBy("hr@example.com");
        doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return doc;
    }

    // ------------------------------------------------------------------
    // Upload
    // ------------------------------------------------------------------

    @Test
    void uploadStoresObjectAndCreatesTenantRow() {
        byte[] content = pdfBytes();
        DocumentUploadInput fields = new DocumentUploadInput(
                "  Offer Letter  ", "CONTRACT", "emp-1", null, "2027-01-01");

        DocumentDTO dto = service.uploadDocument(hrCtx(), "offer.pdf", "application/pdf", content, fields);

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        ArgumentCaptor<String> mimeCaptor = ArgumentCaptor.forClass(String.class);
        verify(storage).put(keyCaptor.capture(), bytesCaptor.capture(), mimeCaptor.capture());
        assertEquals("tenant-1/fixed-key.pdf", keyCaptor.getValue());
        assertEquals("application/pdf", mimeCaptor.getValue());

        ArgumentCaptor<Document> docCaptor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository).save(docCaptor.capture());
        Document saved = docCaptor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("Offer Letter", saved.getName());
        assertEquals("CONTRACT", saved.getCategory());
        assertEquals("emp-1", saved.getEmployeeId());
        assertEquals("HR", saved.getVisibility()); // secure default (TS zod)
        assertEquals("application/pdf", saved.getMimeType());
        assertEquals(content.length, saved.getSizeBytes().intValue());
        assertEquals("hr@example.com", saved.getUploadedBy());
        assertEquals("2027-01-01", saved.getExpiresAt());

        assertEquals("Offer Letter", dto.name());
        assertEquals("HR", dto.visibility());
        assertNull(dto.employeeName()); // employees-module join deferred

        ArgumentCaptor<DocumentVersion> versionCaptor = ArgumentCaptor.forClass(DocumentVersion.class);
        verify(versionRepository).save(versionCaptor.capture());
        DocumentVersion version = versionCaptor.getValue();
        assertEquals(1, version.getVersionNumber());
        assertEquals(saved.getId(), version.getDocumentId());
        assertEquals("tenant-1/fixed-key.pdf", version.getStoragePath());
        assertEquals("Initial upload", version.getNote());
    }

    @Test
    void uploadSniffsRealTypeOverClaimedType() {
        // Claimed HTML, bytes are a PDF: magic bytes win (TS media-sniff).
        DocumentDTO dto = service.uploadDocument(hrCtx(), "evil.html", "text/html", pdfBytes(),
                new DocumentUploadInput("Doc", "OTHER", null, "ALL", null));
        assertEquals("application/pdf", dto.mimeType());
    }

    @Test
    void uploadRejectsMarkupDisguisedAsText() {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadDocument(
                hrCtx(), "x.txt", "text/plain", html,
                new DocumentUploadInput("Doc", "OTHER", null, "ALL", null)));
        assertEquals("UNSUPPORTED_TYPE", ex.errorCode());
        assertEquals(422, ex.status());
        verify(storage, never()).put(any(), any(), any());
        verify(documentRepository, never()).save(any(Document.class));
    }

    @Test
    void uploadOrphanObjectRemovedWhenInsertFails() {
        when(documentRepository.save(any(Document.class)))
                .thenThrow(new RuntimeException("db down"));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.uploadDocument(
                hrCtx(), "offer.pdf", "application/pdf", pdfBytes(),
                new DocumentUploadInput("Offer", "CONTRACT", null, "HR", null)));
        assertEquals("db down", ex.getMessage());
        verify(storage).delete("tenant-1/fixed-key.pdf");
    }

    @Test
    void uploadValidatesCategoryExpiryAndSize() {
        assertThrows(BusinessException.class, () -> service.uploadDocument(
                hrCtx(), "a.pdf", "application/pdf", pdfBytes(),
                new DocumentUploadInput("Doc", "NOPE", null, "HR", null)));
        assertThrows(BusinessException.class, () -> service.uploadDocument(
                hrCtx(), "a.pdf", "application/pdf", pdfBytes(),
                new DocumentUploadInput("Doc", "OTHER", null, "HR", "2026-02-30")));
        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(pdfBytes(), 0, oversized, 0, 5);
        assertThrows(BusinessException.class, () -> service.uploadDocument(
                hrCtx(), "a.pdf", "application/pdf", oversized,
                new DocumentUploadInput("Doc", "OTHER", null, "HR", null)));
        verify(storage, never()).put(any(), any(), any());
    }

    // ------------------------------------------------------------------
    // Delete
    // ------------------------------------------------------------------

    @Test
    void deleteSoftDeletesRowAndPurgesStorage() {
        Document doc = document("doc-1", "emp-1", "HR");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));

        service.deleteDocument(hrCtx(), "doc-1");

        assertNotNull(doc.getDeletedAt());
        verify(documentRepository).save(doc);
        verify(storage).delete("tenant-1/doc-1.pdf");
    }

    @Test
    void deleteOtherTenantsDocumentIsNotFound() {
        // Repository is tenant-scoped: another tenant's id resolves to empty.
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-2"))
                .thenReturn(Optional.empty());
        DocumentActorContext otherTenant = new DocumentActorContext("tenant-2", "x@example.com",
                "HR_ADMIN", "user-x", List.of("documents:write"), null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteDocument(otherTenant, "doc-1"));
        assertEquals("DOCUMENT_NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
        verify(storage, never()).delete(any());
    }

    // ------------------------------------------------------------------
    // Download + access logs
    // ------------------------------------------------------------------

    @Test
    void downloadChecksVisibilitySignsAndWritesAccessLog() {
        Document doc = document("doc-1", null, "ALL");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));
        when(storage.get("tenant-1/doc-1.pdf"))
                .thenReturn(new StoredObject("tenant-1/doc-1.pdf", pdfBytes(), "application/pdf", 25));
        when(storage.presignDownloadUrl("tenant-1/doc-1.pdf", 300))
                .thenReturn("https://signed.example/doc-1");

        DocumentDownloadResult result = service.downloadDocument(employeeCtx(), "doc-1", "203.0.113.9");

        assertEquals("Offer_Letter", result.filename());
        assertEquals("application/pdf", result.mimeType());
        assertEquals("https://signed.example/doc-1", result.downloadUrl());
        assertEquals(25, result.sizeBytes());
        assertArrayEquals(pdfBytes(), result.bytes());

        ArgumentCaptor<DocumentAccessLog> logCaptor = ArgumentCaptor.forClass(DocumentAccessLog.class);
        verify(accessLogRepository).save(logCaptor.capture());
        DocumentAccessLog log = logCaptor.getValue();
        assertEquals("tenant-1", log.getTenantId());
        assertEquals("doc-1", log.getDocumentId());
        assertEquals("user-emp", log.getUserId());
        assertEquals("DOWNLOAD", log.getAction());
        assertEquals("203.0.113.9", log.getIp());
        assertNotNull(log.getCreatedAt());
    }

    @Test
    void downloadHrDocumentForbiddenWithoutHrPermission() {
        Document doc = document("doc-1", "emp-9", "HR");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.downloadDocument(employeeCtx(), "doc-1", null));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(storage, never()).get(any());
        verify(accessLogRepository, never()).save(any(DocumentAccessLog.class));
    }

    @Test
    void downloadOwnHrDocumentAllowed() {
        Document doc = document("doc-1", "emp-1", "HR");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));
        when(storage.get(any())).thenReturn(new StoredObject("tenant-1/doc-1.pdf", pdfBytes(), "application/pdf", 3));
        when(storage.presignDownloadUrl(any(), eq(300))).thenReturn("https://signed.example/own");

        DocumentDownloadResult result = service.downloadDocument(employeeCtx(), "doc-1", null);
        assertEquals("https://signed.example/own", result.downloadUrl());
    }

    @Test
    void downloadMissingStoredFileMapsToFileMissing() {
        Document doc = document("doc-1", null, "ALL");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));
        when(storage.get(any())).thenThrow(new BusinessException("NOT_FOUND", 404, "Object not found: k"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.downloadDocument(employeeCtx(), "doc-1", null));
        assertEquals("FILE_MISSING", ex.errorCode());
        assertEquals(404, ex.status());
    }

    @Test
    void downloadWithLocalStorageStreamsBytesInsteadOfFailing() {
        // Local (non-signing) storage cannot presign, so the service must fall
        // back to streaming the already-read bytes — never a 501 for a file the
        // caller is allowed to download, and never a fake URL.
        LocalDocumentStorageService local = new LocalDocumentStorageService(tempDir);
        DocumentServiceImpl localService = new DocumentServiceImpl(
                documentRepository, accessLogRepository, local, versionRepository);
        Document doc = document("doc-1", null, "ALL");
        doc.setStoragePath("tenant-1/real.pdf");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));
        local.put("tenant-1/real.pdf", pdfBytes(), "application/pdf");

        DocumentDownloadResult result = localService.downloadDocument(employeeCtx(), "doc-1", null);

        assertNull(result.downloadUrl());
        assertArrayEquals(pdfBytes(), result.bytes());
        assertEquals(pdfBytes().length, result.sizeBytes());
        verify(accessLogRepository).save(any(DocumentAccessLog.class));
    }

    @Test
    void accessLogsRequireManagementPermissionAndMapRows() {
        Document doc = document("doc-1", null, "ALL");
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(doc));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listDocumentAccessLogs(employeeCtx(), "doc-1"));
        assertEquals("FORBIDDEN", ex.errorCode());

        DocumentAccessLog row = new DocumentAccessLog();
        row.setId("log-1");
        row.setTenantId("tenant-1");
        row.setDocumentId("doc-1");
        row.setUserId("user-emp");
        row.setAction("DOWNLOAD");
        row.setIp("198.51.100.2");
        row.setCreatedAt(Instant.parse("2026-02-01T10:00:00Z"));
        when(accessLogRepository.findByTenantIdAndDocumentIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("doc-1"), any(Pageable.class))).thenReturn(List.of(row));

        List<DocumentAccessLogDTO> logs = service.listDocumentAccessLogs(hrCtx(), "doc-1");
        assertEquals(1, logs.size());
        assertEquals("log-1", logs.get(0).id());
        assertEquals("user-emp", logs.get(0).userId());
        assertEquals("198.51.100.2", logs.get(0).ip());
        assertTrue(logs.get(0).createdAt().startsWith("2026-02-01T10:00:00"));
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Test
    void listUsesDatabaseFilteredPageForVisibilityAndAccurateTotals() {
        Document all = document("doc-all", "emp-9", "ALL");
        Document ownHr = document("doc-own", "emp-1", "HR");
        when(documentRepository.findVisibleByFilters(
                eq("tenant-1"), isNull(), isNull(), isNull(), eq("emp-1"),
                eq(false), eq(false), eq(false), eq(false), any(String.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(all, ownHr),
                        org.springframework.data.domain.PageRequest.of(0, 24), 2));

        DocumentListResponse response = service.listDocuments(employeeCtx(),
                new DocumentListQuery(null, null, null, null, null, null));

        assertEquals(2, response.rows().size());
        assertEquals(List.of("doc-all", "doc-own"),
                response.rows().stream().map(DocumentDTO::id).toList());
        assertEquals(2L, response.total());
        assertEquals(1, response.page());
        assertEquals(24, response.pageSize());
        verify(documentRepository).findVisibleByFilters(
                eq("tenant-1"), eq(null), eq(null), eq(null), eq("emp-1"),
                eq(false), eq(false), eq(false), eq(false), any(String.class), any(Pageable.class));
    }

    @Test
    void listPushesCombinedFiltersAndPermissionTiersIntoDatabaseQuery() {
        DocumentActorContext filteredActor = new DocumentActorContext(
                "tenant-1", "hr@example.com", "HR_ADMIN", "user-hr",
                List.of("documents:write", "performance:read_all"), "emp-1");
        when(documentRepository.findVisibleByFilters(
                eq("tenant-1"), eq("CONTRACT"), eq("emp-2"), eq("offer"),
                eq("emp-1"), eq(true), eq(true), eq(false), eq(true),
                any(String.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(),
                        org.springframework.data.domain.PageRequest.of(1, 10), 0));

        DocumentListResponse response = service.listDocuments(filteredActor,
                new DocumentListQuery(" CONTRACT ", " emp-2 ", "1", " Offer ", 2, 10));

        assertTrue(response.rows().isEmpty());
        assertEquals(0L, response.total());
        assertEquals(2, response.page());
        assertEquals(10, response.pageSize());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(documentRepository).findVisibleByFilters(
                eq("tenant-1"), eq("CONTRACT"), eq("emp-2"), eq("offer"),
                eq("emp-1"), eq(true), eq(true), eq(false), eq(true),
                any(String.class), pageable.capture());
        assertEquals(1, pageable.getValue().getPageNumber());
        assertEquals(10, pageable.getValue().getPageSize());
    }
}
