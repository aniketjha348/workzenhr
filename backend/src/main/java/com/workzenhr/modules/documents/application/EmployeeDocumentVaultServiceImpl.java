package com.workzenhr.modules.documents.application;

import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentSignatureRequest;
import com.workzenhr.modules.documents.domain.DocumentSignatureSigner;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureRequestRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureSignerRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ESS vault implementation (issue #116). Only the caller's own rows are read:
 * documents linked to their employee id, their letter requests (through the
 * letters service so enrichment stays in one place), and signature envelopes
 * attached to either. Signer-only envelopes (where the employee is named as a
 * signer but the subject belongs to HR) are a documented follow-up: they need
 * a signer-email lookup against the employee profile.
 */
@Service
public class EmployeeDocumentVaultServiceImpl implements EmployeeDocumentVaultService {

    private static final int MAX_ROWS = 100;

    private final DocumentRepository documentRepository;
    private final LetterRequestService letterRequestService;
    private final DocumentSignatureRequestRepository signatureRequestRepository;
    private final DocumentSignatureSignerRepository signatureSignerRepository;

    public EmployeeDocumentVaultServiceImpl(DocumentRepository documentRepository,
                                            LetterRequestService letterRequestService,
                                            DocumentSignatureRequestRepository signatureRequestRepository,
                                            DocumentSignatureSignerRepository signatureSignerRepository) {
        this.documentRepository = documentRepository;
        this.letterRequestService = letterRequestService;
        this.signatureRequestRepository = signatureRequestRepository;
        this.signatureSignerRepository = signatureSignerRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeDocumentVaultDTO vault(DocumentActorContext ctx) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        String employeeId = ctx.employeeId();
        if (employeeId == null || employeeId.isBlank()) {
            return new EmployeeDocumentVaultDTO(List.of(), List.of(), List.of());
        }

        List<Document> documentRows = documentRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                        tenantId, employeeId, PageRequest.of(0, MAX_ROWS))
                .getContent();
        List<DocumentDTO> documents = new ArrayList<>();
        List<String> documentIds = new ArrayList<>();
        if (documentRows != null) {
            for (Document document : documentRows) {
                if (document != null) {
                    documents.add(DocumentServiceImpl.toDTO(document));
                    documentIds.add(document.getId());
                }
            }
        }

        LetterActorContext letterCtx = new LetterActorContext(
                tenantId, ctx.actorEmail(), ctx.actorRole(), null, ctx.permissions(), employeeId);
        LetterRequestListResponse letters = letterRequestService.listLetterRequests(
                letterCtx, new LetterRequestListQuery("mine", null, 1, MAX_ROWS));
        List<String> letterIds = letters.rows().stream().map(LetterRequestDTO::id).toList();

        Map<String, DocumentSignatureRequest> byId = new LinkedHashMap<>();
        if (!letterIds.isEmpty()) {
            for (DocumentSignatureRequest request : signatureRequestRepository
                    .findByTenantIdAndLetterRequestIdInOrderByCreatedAtDesc(tenantId, letterIds)) {
                byId.putIfAbsent(request.getId(), request);
            }
        }
        if (!documentIds.isEmpty()) {
            for (DocumentSignatureRequest request : signatureRequestRepository
                    .findByTenantIdAndDocumentIdInOrderByCreatedAtDesc(tenantId, documentIds)) {
                byId.putIfAbsent(request.getId(), request);
            }
        }

        List<DocumentSignatureRequestDTO> signatures = new ArrayList<>();
        if (!byId.isEmpty()) {
            Map<String, List<DocumentSignatureSigner>> signers = signatureSignerRepository
                    .findByTenantIdAndRequestIdInOrderBySignerOrderAsc(tenantId, byId.keySet())
                    .stream()
                    .collect(Collectors.groupingBy(DocumentSignatureSigner::getRequestId));
            for (DocumentSignatureRequest request : byId.values()) {
                signatures.add(DocumentSignatureServiceImpl.toDTO(
                        request, signers.getOrDefault(request.getId(), List.of())));
            }
        }
        return new EmployeeDocumentVaultDTO(documents, letters.rows(), signatures);
    }
}
