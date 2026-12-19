package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import com.workzenhr.modules.documents.infrastructure.DocumentAccessLogRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentAccessTrailServiceImplTest {

    private DocumentAccessLogRepository accessLogRepository;
    private DocumentRepository documentRepository;
    private DocumentAccessTrailServiceImpl service;

    @BeforeEach
    void setUp() {
        accessLogRepository = mock(DocumentAccessLogRepository.class);
        documentRepository = mock(DocumentRepository.class);
        service = new DocumentAccessTrailServiceImpl(accessLogRepository, documentRepository);
    }

    private static DocumentActorContext ctx(String... permissions) {
        return new DocumentActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr",
                List.of(permissions), null);
    }

    @Test
    void requiresManagementPermission() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.search(
                ctx(), new DocumentAccessTrailQuery(null, null, null, 1, 25)));
        assertEquals("FORBIDDEN", ex.errorCode());
    }

    @Test
    void mapsRowsAndResolvesDocumentNames() {
        DocumentAccessLog log = new DocumentAccessLog();
        log.setId("log-1");
        log.setTenantId("tenant-1");
        log.setDocumentId("doc-1");
        log.setDocumentVersionId("v2");
        log.setUserId("user-1");
        log.setActorEmail("hr@example.com");
        log.setAction("DOWNLOAD_VERSION");
        log.setIp("10.0.0.1");
        log.setCreatedAt(Instant.parse("2026-01-02T03:04:05Z"));
        when(accessLogRepository.searchTenantLogs(eq("tenant-1"), isNull(), isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(log), PageRequest.of(0, 25), 1));
        Document document = new Document();
        document.setId("doc-1");
        document.setTenantId("tenant-1");
        document.setName("Contract");
        when(documentRepository.findAllById(List.of("doc-1"))).thenReturn(List.of(document));

        DocumentAccessTrailPageResponse response = service.search(
                ctx("documents:read_all"), new DocumentAccessTrailQuery(null, null, null, 1, 25));

        assertEquals(1, response.total());
        assertEquals(1, response.rows().size());
        DocumentAccessTrailRowDTO row = response.rows().get(0);
        assertEquals("doc-1", row.documentId());
        assertEquals("Contract", row.documentName());
        assertEquals("v2", row.documentVersionId());
        assertEquals("DOWNLOAD_VERSION", row.action());
        assertEquals("hr@example.com", row.actorEmail());
    }

    @Test
    void filtersAreNormalizedAndForwarded() {
        when(accessLogRepository.searchTenantLogs(eq("tenant-1"), eq("doc-1"), eq("DOWNLOAD"),
                eq("hr@"), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 10), 0));

        DocumentAccessTrailPageResponse response = service.search(
                ctx("documents:write"),
                new DocumentAccessTrailQuery(" doc-1 ", " DOWNLOAD ", " HR@ ", 2, 10));

        assertEquals(0, response.total());
        assertEquals(2, response.page());
        assertEquals(10, response.pageSize());
        verify(accessLogRepository).searchTenantLogs(eq("tenant-1"), eq("doc-1"), eq("DOWNLOAD"),
                eq("hr@"), any());
    }

    @Test
    void pageSizeIsClamped() {
        when(accessLogRepository.searchTenantLogs(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        DocumentAccessTrailPageResponse response = service.search(
                ctx("documents:write"), new DocumentAccessTrailQuery(null, null, null, null, 500));
        assertEquals(100, response.pageSize());
        assertEquals(1, response.page());
        assertTrue(response.rows().isEmpty());
    }
}
