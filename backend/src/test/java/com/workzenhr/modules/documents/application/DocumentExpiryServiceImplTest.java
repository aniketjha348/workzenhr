package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentExpiryServiceImplTest {

    private DocumentRepository documentRepository;
    private EmployeeNotificationPort notificationPort;
    private DocumentExpiryServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        documentRepository = mock(DocumentRepository.class);
        notificationPort = mock(EmployeeNotificationPort.class);
        ObjectProvider<EmployeeNotificationPort> notifications = mock(ObjectProvider.class);
        when(notifications.getIfAvailable()).thenReturn(notificationPort);
        ObjectProvider<com.workzenhr.platform.tenant.EmployeeProfilePort> profiles = mock(ObjectProvider.class);
        when(profiles.getIfAvailable()).thenReturn(null);
        service = new DocumentExpiryServiceImpl(documentRepository, notifications, profiles);
    }

    private static DocumentActorContext hrCtx() {
        return new DocumentActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr",
                List.of("documents:write"), null);
    }

    private static DocumentActorContext employeeCtx() {
        return new DocumentActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-emp",
                List.of(), "emp-1");
    }

    private static Document document(String id, String employeeId, LocalDate expiry) {
        Document doc = new Document();
        doc.setId(id);
        doc.setTenantId("tenant-1");
        doc.setEmployeeId(employeeId);
        doc.setName("Doc " + id);
        doc.setCategory("CERTIFICATE");
        doc.setStoragePath("tenant-1/" + id + ".pdf");
        doc.setSizeBytes(10);
        doc.setMimeType("application/pdf");
        doc.setVisibility("ALL");
        doc.setUploadedBy("hr@example.com");
        doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        doc.setCurrentVersion(1);
        doc.setExpiresAt(expiry == null ? null : expiry.toString());
        return doc;
    }

    @SuppressWarnings("unchecked")
    private void scanned(List<Document> documents) {
        org.springframework.data.domain.Page<Document> page = new PageImpl<>(documents);
        when(documentRepository.findVisibleByFilters(
                anyString(), isNull(), isNull(), isNull(), any(), anyBoolean(),
                anyBoolean(), anyBoolean(), anyBoolean(), anyString(), any()))
                .thenReturn(page);
    }

    @Test
    void summaryBucketsRowsByDistanceToExpiry() {
        LocalDate today = LocalDate.now();
        scanned(List.of(
                document("expired", "emp-1", today.minusDays(2)),
                document("due7", "emp-1", today.plusDays(3)),
                document("due30", "emp-1", today.plusDays(20)),
                document("due60", "emp-1", today.plusDays(45))));

        DocumentExpirySummaryDTO summary = service.summary(hrCtx(), 60);

        assertEquals(1, summary.expired());
        assertEquals(1, summary.dueIn7Days());
        assertEquals(1, summary.dueIn30Days());
        assertEquals(1, summary.dueIn60Days());
        assertEquals(4, summary.rows().size());
        assertEquals("EXPIRED", summary.rows().get(0).bucket());
        assertEquals(-2, summary.rows().get(0).daysUntilExpiry());
        assertEquals("DUE_60", summary.rows().get(3).bucket());
    }

    @Test
    void remindersNotifyLinkedEmployeesAndSkipUnlinked() {
        scanned(List.of(
                document("linked", "emp-1", LocalDate.now().plusDays(5)),
                document("unlinked", null, LocalDate.now().plusDays(5))));

        DocumentExpiryReminderResult result = service.sendReminders(hrCtx(), null);

        assertEquals(1, result.notified());
        assertEquals(1, result.skipped());
        assertEquals(List.of("unlinked"), result.skippedDocumentIds());
        ArgumentCaptor<EmployeeNotification> captor = ArgumentCaptor.forClass(EmployeeNotification.class);
        verify(notificationPort).notifyEmployee(captor.capture());
        assertEquals("emp-1", captor.getValue().employeeId());
        assertEquals("DOCUMENTS", captor.getValue().kind());
        assertEquals("#/app/documents", captor.getValue().link());
    }

    @Test
    void remindersRequireDocumentsWrite() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.sendReminders(employeeCtx(), null));
        assertEquals("FORBIDDEN", ex.errorCode());
        verify(notificationPort, never()).notifyEmployee(any());
    }

    @Test
    void remindersCanTargetSpecificDocuments() {
        Document doc = document("doc-1", "emp-1", LocalDate.now().plusDays(2));
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(java.util.Optional.of(doc));

        DocumentExpiryReminderResult result = service.sendReminders(hrCtx(),
                new DocumentExpiryReminderRequest(List.of("doc-1"), 30));

        assertEquals(1, result.notified());
        verify(notificationPort).notifyEmployee(any());
    }
}
