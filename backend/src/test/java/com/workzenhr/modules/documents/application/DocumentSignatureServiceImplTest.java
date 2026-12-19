package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentSignatureRequest;
import com.workzenhr.modules.documents.domain.DocumentSignatureSigner;
import com.workzenhr.modules.documents.domain.LetterRequest;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureRequestRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureSignerRepository;
import com.workzenhr.modules.documents.infrastructure.LetterRequestRepository;
import com.workzenhr.modules.documents.infrastructure.LetterTemplateRepository;
import com.workzenhr.platform.tenant.OfferEsignPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentSignatureServiceImplTest {

    private DocumentSignatureRequestRepository requestRepository;
    private DocumentSignatureSignerRepository signerRepository;
    private DocumentRepository documentRepository;
    private LetterRequestRepository letterRequestRepository;
    private DocumentService documentService;
    private ESignatureProvider provider;
    private OfferEsignPort offerEsignPort;
    private DocumentSignatureServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        requestRepository = mock(DocumentSignatureRequestRepository.class);
        signerRepository = mock(DocumentSignatureSignerRepository.class);
        documentRepository = mock(DocumentRepository.class);
        letterRequestRepository = mock(LetterRequestRepository.class);
        documentService = mock(DocumentService.class);
        provider = mock(ESignatureProvider.class);
        offerEsignPort = mock(OfferEsignPort.class);
        ObjectProvider<OfferEsignPort> offerProvider = mock(ObjectProvider.class);
        when(offerProvider.getIfAvailable()).thenReturn(offerEsignPort);
        ObjectProvider<TenantAuditPort> auditProvider = mock(ObjectProvider.class);
        when(auditProvider.getIfAvailable()).thenReturn(null);

        service = new DocumentSignatureServiceImpl(
                requestRepository, signerRepository, documentRepository,
                letterRequestRepository, mock(LetterTemplateRepository.class),
                documentService, provider, offerProvider, auditProvider);

        when(provider.providerName()).thenReturn("MANUAL");
        when(provider.send(any(), any(), any())).thenReturn("MANUAL-ENV-1");
        when(requestRepository.save(any(DocumentSignatureRequest.class))).thenAnswer(inv -> {
            DocumentSignatureRequest request = inv.getArgument(0);
            if (request.getId() == null) {
                request.setId("sig-1");
            }
            return request;
        });
        when(signerRepository.save(any(DocumentSignatureSigner.class))).thenAnswer(inv -> {
            DocumentSignatureSigner signer = inv.getArgument(0);
            if (signer.getId() == null) {
                signer.setId("signer-" + signer.getSignerOrder());
            }
            return signer;
        });
    }

    private static DocumentActorContext hrCtx() {
        return new DocumentActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr",
                List.of("documents:write", "letters:manage", "lifecycle:manage"), null);
    }

    private static DocumentActorContext employeeCtx() {
        return new DocumentActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-emp",
                List.of(), "emp-1");
    }

    private Document document() {
        Document doc = new Document();
        doc.setId("doc-1");
        doc.setTenantId("tenant-1");
        doc.setEmployeeId("emp-1");
        doc.setName("Appointment letter");
        doc.setCategory("OFFER_LETTER");
        doc.setStoragePath("tenant-1/offer.pdf");
        doc.setSizeBytes(10);
        doc.setMimeType("application/pdf");
        doc.setVisibility("ALL");
        doc.setUploadedBy("hr@example.com");
        doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        doc.setCurrentVersion(1);
        return doc;
    }

    private static SignatureRequestCreateInput documentInput() {
        return new SignatureRequestCreateInput("document", "doc-1", "Appointment letter", "Please sign",
                List.of(new SignatureSignerInput(" Asha ", "ASHA@example.com"),
                        new SignatureSignerInput("Ravi", "ravi@example.com")));
    }

    @Test
    void createForDocumentRequiresDocumentsWrite() {
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(document()));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSignatureRequest(employeeCtx(), documentInput()));

        assertEquals("FORBIDDEN", ex.errorCode());
        verify(requestRepository, never()).save(any());
    }

    @Test
    void createForDocumentMintsEnvelopeAndOrdersSigners() {
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(document()));
        when(requestRepository.findFirstByTenantIdAndSubjectTypeAndSubjectIdOrderByCreatedAtDesc(
                "tenant-1", "DOCUMENT", "doc-1")).thenReturn(Optional.empty());

        DocumentSignatureRequestDTO dto = service.createSignatureRequest(hrCtx(), documentInput());

        assertEquals("MANUAL-ENV-1", dto.envelopeId());
        assertEquals("SENT", dto.status());
        assertEquals("MANUAL", dto.provider());
        assertEquals("doc-1", dto.documentId());
        assertEquals(2, dto.signers().size());
        assertEquals("asha@example.com", dto.signers().get(0).signerEmail());
        assertEquals(1, dto.signers().get(0).signerOrder());
        assertEquals(2, dto.signers().get(1).signerOrder());
        assertNotNull(dto.sentAt());
        // No offer involved: the mirror port is untouched.
        verify(offerEsignPort, never()).update(any(), any(), any(), any(), any());
    }

    @Test
    void secondActiveEnvelopeConflicts() {
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(document()));
        DocumentSignatureRequest sent = new DocumentSignatureRequest();
        sent.setId("sig-old");
        sent.setStatus("SENT");
        when(requestRepository.findFirstByTenantIdAndSubjectTypeAndSubjectIdOrderByCreatedAtDesc(
                "tenant-1", "DOCUMENT", "doc-1")).thenReturn(Optional.of(sent));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSignatureRequest(hrCtx(), documentInput()));

        assertEquals("SIGNATURE_ALREADY_SENT", ex.errorCode());
        verify(provider, never()).send(any(), any(), any());
    }

    @Test
    void duplicateSignerEmailRejected() {
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(document()));
        SignatureRequestCreateInput input = new SignatureRequestCreateInput("DOCUMENT", "doc-1", "T", null,
                List.of(new SignatureSignerInput("A", "a@example.com"),
                        new SignatureSignerInput("B", "A@example.com")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSignatureRequest(hrCtx(), input));

        assertEquals("Each signer needs a unique email address.", ex.getMessage());
        verify(provider, never()).send(any(), any(), any());
    }

    @Test
    void createForLetterRequiresIssuedStatus() {
        LetterRequest letter = new LetterRequest();
        letter.setId("letter-1");
        letter.setTenantId("tenant-1");
        letter.setEmployeeId("emp-1");
        letter.setTemplateId("tpl-1");
        letter.setStatus("PENDING");
        when(letterRequestRepository.findByIdAndTenantId("letter-1", "tenant-1"))
                .thenReturn(Optional.of(letter));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSignatureRequest(hrCtx(), new SignatureRequestCreateInput(
                        "LETTER_REQUEST", "letter-1", "Experience letter", null,
                        List.of(new SignatureSignerInput("Asha", "asha@example.com")))));

        assertEquals("LETTER_NOT_ISSUED", ex.errorCode());
    }

    @Test
    void signAdvancesSignerAndCompletesWhenAllSigned() {
        DocumentSignatureRequest request = sentRequest();
        when(requestRepository.findByIdAndTenantId("sig-1", "tenant-1")).thenReturn(Optional.of(request));
        DocumentSignatureSigner first = signer("signer-1", 1, "PENDING");
        DocumentSignatureSigner second = signer("signer-2", 2, "PENDING");
        when(signerRepository.findByTenantIdAndRequestIdOrderBySignerOrderAsc("tenant-1", "sig-1"))
                .thenReturn(List.of(first, second));

        DocumentSignatureRequestDTO afterFirst = service.updateSignatureRequest(
                hrCtx(), "sig-1", new SignatureRequestActionInput("sign", null, null));
        assertEquals("SENT", afterFirst.status());
        assertEquals("SIGNED", first.getStatus());
        assertEquals("PENDING", second.getStatus());

        // Second signature completes the envelope.
        when(signerRepository.findByTenantIdAndRequestIdOrderBySignerOrderAsc("tenant-1", "sig-1"))
                .thenReturn(List.of(first, second));
        DocumentSignatureRequestDTO afterSecond = service.updateSignatureRequest(
                hrCtx(), "sig-1", new SignatureRequestActionInput("SIGN", null, null));
        assertEquals("SIGNED", afterSecond.status());
        assertNotNull(afterSecond.completedAt());
        verify(offerEsignPort, never()).update(any(), any(), any(), any(), any());
    }

    @Test
    void signingOrderIsEnforced() {
        DocumentSignatureRequest request = sentRequest();
        when(requestRepository.findByIdAndTenantId("sig-1", "tenant-1")).thenReturn(Optional.of(request));
        when(signerRepository.findByTenantIdAndRequestIdOrderBySignerOrderAsc("tenant-1", "sig-1"))
                .thenReturn(List.of(signer("signer-1", 1, "PENDING"), signer("signer-2", 2, "PENDING")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateSignatureRequest(
                hrCtx(), "sig-1", new SignatureRequestActionInput("sign", "signer2@example.com", null)));

        assertEquals("SIGNER_NOT_PENDING", ex.errorCode());
    }

    @Test
    void declineClosesEnvelope() {
        DocumentSignatureRequest request = sentRequest();
        when(requestRepository.findByIdAndTenantId("sig-1", "tenant-1")).thenReturn(Optional.of(request));
        DocumentSignatureSigner first = signer("signer-1", 1, "PENDING");
        when(signerRepository.findByTenantIdAndRequestIdOrderBySignerOrderAsc("tenant-1", "sig-1"))
                .thenReturn(List.of(first));

        DocumentSignatureRequestDTO dto = service.updateSignatureRequest(
                hrCtx(), "sig-1", new SignatureRequestActionInput("decline", "signer1@example.com", "wrong name"));

        assertEquals("DECLINED", dto.status());
        assertEquals("DECLINED", first.getStatus());
    }

    @Test
    void voidClosesEnvelopeAndCallsProvider() {
        DocumentSignatureRequest request = sentRequest();
        when(requestRepository.findByIdAndTenantId("sig-1", "tenant-1")).thenReturn(Optional.of(request));
        when(signerRepository.findByTenantIdAndRequestIdOrderBySignerOrderAsc("tenant-1", "sig-1"))
                .thenReturn(List.of());

        DocumentSignatureRequestDTO dto = service.updateSignatureRequest(
                hrCtx(), "sig-1", new SignatureRequestActionInput("void", null, null));

        assertEquals("VOIDED", dto.status());
        verify(provider).voidEnvelope("MANUAL-ENV-1");
    }

    @Test
    void closedEnvelopeCannotBeUpdatedAgain() {
        DocumentSignatureRequest request = sentRequest();
        request.setStatus("SIGNED");
        when(requestRepository.findByIdAndTenantId("sig-1", "tenant-1")).thenReturn(Optional.of(request));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateSignatureRequest(
                        hrCtx(), "sig-1", new SignatureRequestActionInput("sign", null, null)));
        assertEquals("SIGNATURE_NOT_OPEN", ex.errorCode());
    }

    @Test
    void offerEnvelopeSyncsMirrorPort() {
        when(offerEsignPort.find("tenant-1", "offer-1"))
                .thenReturn(Optional.of(new OfferEsignPort.OfferEsignState("NOT_REQUESTED", null, null)));
        when(requestRepository.findFirstByTenantIdAndSubjectTypeAndSubjectIdOrderByCreatedAtDesc(
                "tenant-1", "OFFER", "offer-1")).thenReturn(Optional.empty());

        DocumentSignatureRequestDTO dto = service.createSignatureRequest(hrCtx(),
                new SignatureRequestCreateInput("OFFER", "offer-1", "Offer for Asha", null,
                        List.of(new SignatureSignerInput("Asha", "asha@example.com"))));

        assertEquals("offer-1", dto.offerId());
        verify(offerEsignPort).update("tenant-1", "offer-1", "SENT", "MANUAL-ENV-1", null);
    }

    @Test
    void signedCopyRequiresSignedEnvelope() {
        DocumentSignatureRequest request = sentRequest();
        when(requestRepository.findByIdAndTenantId("sig-1", "tenant-1")).thenReturn(Optional.of(request));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.attachSignedCopy(
                hrCtx(), "sig-1", "signed.pdf", "application/pdf",
                "%PDF-1.7".getBytes(StandardCharsets.UTF_8)));

        assertEquals("SIGNATURE_NOT_SIGNED", ex.errorCode());
    }

    @Test
    void signedCopyStoredInRegisterAndLinked() {
        DocumentSignatureRequest request = sentRequest();
        request.setStatus("SIGNED");
        when(requestRepository.findByIdAndTenantId("sig-1", "tenant-1")).thenReturn(Optional.of(request));
        when(documentRepository.findByIdAndTenantIdAndDeletedAtIsNull("doc-1", "tenant-1"))
                .thenReturn(Optional.of(document()));
        DocumentDTO stored = new DocumentDTO("doc-signed", "Signed copy", "OFFER_LETTER", "emp-1",
                null, 10L, "application/pdf", "ALL", null, "hr@example.com", "2026-01-02T00:00:00Z");
        when(documentService.uploadDocument(any(), any(), any(), any(), any())).thenReturn(stored);

        DocumentDTO dto = service.attachSignedCopy(hrCtx(), "sig-1", "signed.pdf", "application/pdf",
                "%PDF-1.7".getBytes(StandardCharsets.UTF_8));

        assertEquals("doc-signed", dto.id());
        assertEquals("doc-signed", request.getSignedDocumentId());
        ArgumentCaptor<DocumentUploadInput> fields = ArgumentCaptor.forClass(DocumentUploadInput.class);
        verify(documentService).uploadDocument(any(), eq("signed.pdf"), eq("application/pdf"), any(), fields.capture());
        assertEquals("OFFER_LETTER", fields.getValue().category());
        assertEquals("emp-1", fields.getValue().employeeId());
    }

    private static DocumentSignatureRequest sentRequest() {
        DocumentSignatureRequest request = new DocumentSignatureRequest();
        request.setId("sig-1");
        request.setTenantId("tenant-1");
        request.setSubjectType("DOCUMENT");
        request.setSubjectId("doc-1");
        request.setDocumentId("doc-1");
        request.setProvider("MANUAL");
        request.setEnvelopeId("MANUAL-ENV-1");
        request.setStatus("SENT");
        request.setSubject("Appointment letter");
        request.setCreatedBy("hr@example.com");
        request.setSentAt(Instant.parse("2026-01-02T00:00:00Z"));
        request.setCreatedAt(Instant.parse("2026-01-02T00:00:00Z"));
        request.setUpdatedAt(Instant.parse("2026-01-02T00:00:00Z"));
        return request;
    }

    private static DocumentSignatureSigner signer(String id, int order, String status) {
        DocumentSignatureSigner signer = new DocumentSignatureSigner();
        signer.setId(id);
        signer.setTenantId("tenant-1");
        signer.setRequestId("sig-1");
        signer.setSignerName("Signer " + order);
        signer.setSignerEmail("signer" + order + "@example.com");
        signer.setSignerOrder(order);
        signer.setStatus(status);
        signer.setCreatedAt(Instant.parse("2026-01-02T00:00:00Z"));
        return signer;
    }
}
