package com.workzenhr.modules.documents.application;

import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentSignatureRequest;
import com.workzenhr.modules.documents.domain.DocumentSignatureSigner;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureRequestRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureSignerRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmployeeDocumentVaultServiceImplTest {

    private DocumentRepository documentRepository;
    private LetterRequestService letterRequestService;
    private DocumentSignatureRequestRepository signatureRequestRepository;
    private DocumentSignatureSignerRepository signerRepository;
    private EmployeeDocumentVaultServiceImpl service;

    @BeforeEach
    void setUp() {
        documentRepository = mock(DocumentRepository.class);
        letterRequestService = mock(LetterRequestService.class);
        signatureRequestRepository = mock(DocumentSignatureRequestRepository.class);
        signerRepository = mock(DocumentSignatureSignerRepository.class);
        service = new EmployeeDocumentVaultServiceImpl(
                documentRepository, letterRequestService, signatureRequestRepository, signerRepository);
    }

    private static DocumentActorContext employeeCtx() {
        return new DocumentActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-emp",
                List.of(), "emp-1");
    }

    @Test
    void withoutEmployeeProfileReturnsEmptyVault() {
        DocumentActorContext ctx = new DocumentActorContext("tenant-1", "x@example.com", "HR_ADMIN",
                "user-x", List.of("documents:write"), null);

        EmployeeDocumentVaultDTO vault = service.vault(ctx);

        assertTrue(vault.documents().isEmpty());
        assertTrue(vault.letters().isEmpty());
        assertTrue(vault.signatureRequests().isEmpty());
        verify(documentRepository, never()).findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                any(), any(), any());
    }

    @Test
    void returnsOwnDocumentsLettersAndEnvelopes() {
        Document document = new Document();
        document.setId("doc-1");
        document.setTenantId("tenant-1");
        document.setEmployeeId("emp-1");
        document.setName("ID proof");
        document.setCategory("ID_PROOF");
        document.setStoragePath("tenant-1/id.pdf");
        document.setSizeBytes(10);
        document.setMimeType("application/pdf");
        document.setVisibility("HR");
        document.setUploadedBy("hr@example.com");
        document.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        document.setCurrentVersion(1);
        when(documentRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                eq("tenant-1"), eq("emp-1"), any()))
                .thenReturn(new PageImpl<>(List.of(document), PageRequest.of(0, 100), 1));

        LetterRequestDTO letter = new LetterRequestDTO("letter-1", "emp-1", "Asha", "EMP-1",
                "tpl-1", "Experience", "EXPERIENCE", false, "ISSUED", null, "hr@example.com",
                null, null, "body", "LTR-2026-0001", "2026-01-02T00:00:00Z", "2026-01-02T00:00:00Z");
        when(letterRequestService.listLetterRequests(any(), any()))
                .thenReturn(new LetterRequestListResponse(List.of(letter), 1, 1, 100));

        DocumentSignatureRequest signature = new DocumentSignatureRequest();
        signature.setId("sig-1");
        signature.setTenantId("tenant-1");
        signature.setSubjectType("LETTER_REQUEST");
        signature.setSubjectId("letter-1");
        signature.setLetterRequestId("letter-1");
        signature.setProvider("MANUAL");
        signature.setEnvelopeId("MANUAL-1");
        signature.setStatus("SENT");
        signature.setSubject("Experience letter");
        signature.setCreatedAt(Instant.parse("2026-01-03T00:00:00Z"));
        signature.setUpdatedAt(Instant.parse("2026-01-03T00:00:00Z"));
        when(signatureRequestRepository.findByTenantIdAndLetterRequestIdInOrderByCreatedAtDesc(
                "tenant-1", List.of("letter-1"))).thenReturn(List.of(signature));
        DocumentSignatureSigner signer = new DocumentSignatureSigner();
        signer.setId("signer-1");
        signer.setTenantId("tenant-1");
        signer.setRequestId("sig-1");
        signer.setSignerName("Asha");
        signer.setSignerEmail("asha@example.com");
        signer.setSignerOrder(1);
        signer.setStatus("PENDING");
        when(signerRepository.findByTenantIdAndRequestIdInOrderBySignerOrderAsc(
                eq("tenant-1"), any())).thenReturn(List.of(signer));

        EmployeeDocumentVaultDTO vault = service.vault(employeeCtx());

        assertEquals(1, vault.documents().size());
        assertEquals("doc-1", vault.documents().get(0).id());
        assertEquals(1, vault.letters().size());
        assertEquals(1, vault.signatureRequests().size());
        assertEquals("sig-1", vault.signatureRequests().get(0).id());
        assertEquals(1, vault.signatureRequests().get(0).signers().size());
        assertEquals("asha@example.com", vault.signatureRequests().get(0).signers().get(0).signerEmail());
    }
}
