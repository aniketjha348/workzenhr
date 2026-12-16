package com.workzenhr.modules.documents.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.platform.tenant.EmployeeDocumentHistoryPort;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;

class EmployeeDocumentHistoryAdapterTest {

    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final EmployeeProfilePort profilePort = mock(EmployeeProfilePort.class);
    private final EmployeeDocumentHistoryAdapter adapter = new EmployeeDocumentHistoryAdapter(repository);

    static Document document(String id, String visibility, String name) {
        Document d = new Document();
        d.setId(id);
        d.setTenantId("tenant-1");
        d.setEmployeeId("emp-1");
        d.setName(name);
        d.setCategory("ID_PROOF");
        d.setVisibility(visibility);
        d.setSizeBytes(2048);
        d.setMimeType("application/pdf");
        d.setExpiresAt("2027-01-01");
        d.setUploadedBy("hr@acme.test");
        d.setCreatedAt(Instant.parse("2026-05-01T09:00:00Z"));
        return d;
    }

    @Test
    void hrViewerSeesHrAndAllDocumentsWithEmployeeName() {
        adapter.setEmployeeProfilePort(profilePort);
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(eq("tenant-1"), eq("emp-1"), any()))
                .thenReturn(new PageImpl<>(List.of(
                        document("d-1", "HR", "Offer letter"),
                        document("d-2", "ALL", "Policy ack"),
                        document("d-3", "PAYROLL", "Payslip"))));
        when(profilePort.profileById("tenant-1", "emp-1")).thenReturn(Optional.of(
                new EmployeeProfilePort.EmployeeProfile("emp-1", "Asha Rao", "EMP-1", "asha@acme.test",
                        "Engineer", "Eng", "2026-01-05", null, null, null, "ACTIVE")));

        List<EmployeeDocumentHistoryPort.DocumentFact> facts = adapter.documentsForEmployee(
                "tenant-1", "emp-1", null, List.of("documents:write"));

        assertEquals(List.of("d-1", "d-2"), facts.stream().map(EmployeeDocumentHistoryPort.DocumentFact::id).toList());
        EmployeeDocumentHistoryPort.DocumentFact first = facts.get(0);
        assertEquals("Asha Rao", first.employeeName());
        assertEquals(2048L, first.sizeBytes());
        assertEquals("2026-05-01T09:00:00Z", first.createdAt());
        assertEquals("2027-01-01", first.expiresAt());
    }

    @Test
    void employeeWithoutPermissionsOnlySeesOwnDocuments() {
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(eq("tenant-1"), eq("emp-1"), any()))
                .thenReturn(new PageImpl<>(List.of(
                        document("d-1", "HR", "Offer letter"),
                        document("d-4", "ALL", "Handbook"))));

        List<EmployeeDocumentHistoryPort.DocumentFact> own = adapter.documentsForEmployee(
                "tenant-1", "emp-1", "emp-1", List.of());
        assertEquals(List.of("d-1", "d-4"), own.stream().map(EmployeeDocumentHistoryPort.DocumentFact::id).toList());
        assertNull(own.get(0).employeeName(), "no profile port wired -> name stays null");

        List<EmployeeDocumentHistoryPort.DocumentFact> other = adapter.documentsForEmployee(
                "tenant-1", "emp-1", "emp-9", List.of());
        assertEquals(List.of("d-4"), other.stream().map(EmployeeDocumentHistoryPort.DocumentFact::id).toList());
    }

    @Test
    void blanksYieldEmptyWithoutQuerying() {
        assertTrue(adapter.documentsForEmployee(null, "emp-1", null, List.of()).isEmpty());
        assertTrue(adapter.documentsForEmployee("tenant-1", "", null, List.of()).isEmpty());
        verifyNoInteractions(repository);
    }
}
