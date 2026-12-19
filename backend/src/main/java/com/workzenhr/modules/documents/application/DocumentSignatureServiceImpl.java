package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentSignatureRequest;
import com.workzenhr.modules.documents.domain.DocumentSignatureSigner;
import com.workzenhr.modules.documents.domain.LetterRequest;
import com.workzenhr.modules.documents.domain.LetterTemplate;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureRequestRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureSignerRepository;
import com.workzenhr.modules.documents.infrastructure.LetterRequestRepository;
import com.workzenhr.modules.documents.infrastructure.LetterTemplateRepository;
import com.workzenhr.platform.tenant.OfferEsignPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manual e-sign workflow (issue #116) — see {@link DocumentSignatureService}.
 *
 * <p>The envelope is documents-owned regardless of subject; offer state is
 * mirrored through {@link OfferEsignPort} (lifecycle adapter) and letter
 * enrichment reads the same rows. A real provider adapter only replaces
 * {@link ESignatureProvider}: the state machine, signer order and signed-PDF
 * return stay here.
 *
 * <p>Permissions are checked in the service (the controller only requires a
 * tenant session) because the required permission depends on the subject:
 * {@code documents:write} for documents, {@code letters:manage} for letter
 * requests, {@code lifecycle:manage} for offers.
 */
@Service
public class DocumentSignatureServiceImpl implements DocumentSignatureService {

    static final String SUBJECT_DOCUMENT = "DOCUMENT";
    static final String SUBJECT_LETTER = "LETTER_REQUEST";
    static final String SUBJECT_OFFER = "OFFER";

    private static final Set<String> SUBJECT_TYPES = Set.of(SUBJECT_DOCUMENT, SUBJECT_LETTER, SUBJECT_OFFER);
    private static final int MAX_SIGNERS = 10;
    private static final java.util.regex.Pattern EMAIL =
            java.util.regex.Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final DocumentSignatureRequestRepository requestRepository;
    private final DocumentSignatureSignerRepository signerRepository;
    private final DocumentRepository documentRepository;
    private final LetterRequestRepository letterRequestRepository;
    private final LetterTemplateRepository letterTemplateRepository;
    private final DocumentService documentService;
    private final ESignatureProvider signatureProvider;
    private final ObjectProvider<OfferEsignPort> offerEsignPortProvider;
    private final ObjectProvider<TenantAuditPort> auditPortProvider;

    public DocumentSignatureServiceImpl(DocumentSignatureRequestRepository requestRepository,
                                        DocumentSignatureSignerRepository signerRepository,
                                        DocumentRepository documentRepository,
                                        LetterRequestRepository letterRequestRepository,
                                        LetterTemplateRepository letterTemplateRepository,
                                        DocumentService documentService,
                                        ESignatureProvider signatureProvider,
                                        ObjectProvider<OfferEsignPort> offerEsignPortProvider,
                                        ObjectProvider<TenantAuditPort> auditPortProvider) {
        this.requestRepository = requestRepository;
        this.signerRepository = signerRepository;
        this.documentRepository = documentRepository;
        this.letterRequestRepository = letterRequestRepository;
        this.letterTemplateRepository = letterTemplateRepository;
        this.documentService = documentService;
        this.signatureProvider = signatureProvider;
        this.offerEsignPortProvider = offerEsignPortProvider;
        this.auditPortProvider = auditPortProvider;
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public DocumentSignatureRequestDTO createSignatureRequest(DocumentActorContext ctx, SignatureRequestCreateInput input) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        if (input == null || input.subjectId() == null || input.subjectId().isBlank()) {
            throw new BusinessException("SUBJECT_REQUIRED", 400, "A document, letter or offer is required.");
        }
        String subjectType = normalizeSubjectType(input.subjectType());
        String subjectId = input.subjectId().trim();
        requireManage(ctx, subjectType);
        if (SUBJECT_OFFER.equals(subjectType)) {
            OfferEsignPort port = offerEsignPortProvider == null ? null : offerEsignPortProvider.getIfAvailable();
            if (port == null || port.find(tenantId, subjectId).isEmpty()) {
                throw new BusinessException("NOT_FOUND", 404, "Offer not found.");
            }
        }
        if (SUBJECT_DOCUMENT.equals(subjectType)) {
            Document document = findDocument(tenantId, subjectId);
            if (!DocumentServiceImpl.canAccessDocument(ctx, document.getEmployeeId(), document.getVisibility())) {
                throw new BusinessException("FORBIDDEN", 403, "You do not have access to this document.");
            }
        }
        String subjectTitle = resolveSubjectTitle(tenantId, subjectType, subjectId, input.subject());
        if (SUBJECT_LETTER.equals(subjectType)) {
            LetterRequest letter = findLetterRequest(tenantId, subjectId);
            if (!"ISSUED".equals(letter.getStatus())) {
                throw new BusinessException("LETTER_NOT_ISSUED", 409,
                        "Only an issued letter can be sent for signature.");
            }
        }
        String message = trimToNull(input.message());
        if (message != null && message.length() > 1000) {
            throw new BusinessException("Signature message must be at most 1000 characters.");
        }
        List<SignatureSignerInput> signerInputs = validateSigners(input.signers());

        Optional<DocumentSignatureRequest> existing = requestRepository
                .findFirstByTenantIdAndSubjectTypeAndSubjectIdOrderByCreatedAtDesc(tenantId, subjectType, subjectId);
        if (existing.isPresent() && "SENT".equals(existing.get().getStatus())) {
            throw new BusinessException("SIGNATURE_ALREADY_SENT", 409,
                    "This record already has a signature request in progress.");
        }

        String envelopeId = signatureProvider.send(tenantId, subjectTitle,
                signerInputs.stream().map(SignatureSignerInput::email).toList());
        Instant now = Instant.now();
        DocumentSignatureRequest request = new DocumentSignatureRequest();
        request.setTenantId(tenantId);
        request.setSubjectType(subjectType);
        request.setSubjectId(subjectId);
        request.setDocumentId(SUBJECT_DOCUMENT.equals(subjectType) ? subjectId : null);
        request.setLetterRequestId(SUBJECT_LETTER.equals(subjectType) ? subjectId : null);
        request.setOfferId(SUBJECT_OFFER.equals(subjectType) ? subjectId : null);
        request.setProvider(signatureProvider.providerName());
        request.setEnvelopeId(envelopeId);
        request.setStatus("SENT");
        request.setSubject(subjectTitle);
        request.setMessage(message);
        request.setCreatedBy(ctx.actorEmail());
        request.setSentAt(now);
        request.setCreatedAt(now);
        request.setUpdatedAt(now);
        DocumentSignatureRequest saved = requestRepository.save(request);

        List<DocumentSignatureSigner> signers = new ArrayList<>();
        int order = 1;
        for (SignatureSignerInput signerInput : signerInputs) {
            DocumentSignatureSigner signer = new DocumentSignatureSigner();
            signer.setTenantId(tenantId);
            signer.setRequestId(saved.getId());
            signer.setSignerName(signerInput.name());
            signer.setSignerEmail(signerInput.email());
            signer.setSignerOrder(order++);
            signer.setStatus("PENDING");
            signer.setCreatedAt(now);
            signers.add(signerRepository.save(signer));
        }

        syncOffer(subjectType, tenantId, subjectId, "SENT", envelopeId, null);
        audit(ctx, "document.signature.sent", "DOCUMENT_SIGNATURE", saved.getId(),
                "Signature request sent for " + subjectTitle);
        return toDTO(saved, signers);
    }

    // ------------------------------------------------------------------
    // Read
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public DocumentSignatureRequestDTO getSignatureRequest(DocumentActorContext ctx, String id) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        DocumentSignatureRequest request = findRequest(tenantId, id);
        requireRead(ctx, request);
        return toDTO(request, signerRepository
                .findByTenantIdAndRequestIdOrderBySignerOrderAsc(tenantId, request.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DocumentSignatureRequestDTO> listSignatureRequests(
            DocumentActorContext ctx, String subjectType, String subjectId) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        if (subjectId == null || subjectId.isBlank()) {
            throw new BusinessException("SUBJECT_REQUIRED", 400, "A document, letter or offer is required.");
        }
        String type = normalizeSubjectType(subjectType);
        requireRead(ctx, type, subjectId.trim());
        List<DocumentSignatureRequest> requests = requestRepository
                .findByTenantIdAndSubjectTypeAndSubjectIdOrderByCreatedAtDesc(tenantId, type, subjectId.trim());
        if (requests.isEmpty()) {
            return List.of();
        }
        Map<String, List<DocumentSignatureSigner>> signersByRequest = signersFor(tenantId,
                requests.stream().map(DocumentSignatureRequest::getId).toList());
        List<DocumentSignatureRequestDTO> rows = new ArrayList<>();
        for (DocumentSignatureRequest request : requests) {
            rows.add(toDTO(request, signersByRequest.getOrDefault(request.getId(), List.of())));
        }
        return rows;
    }

    @Override
    @Transactional(readOnly = true)
    public DocumentSignatureRequestDTO getLetterSignature(DocumentActorContext ctx, String letterRequestId) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        if (letterRequestId == null || letterRequestId.isBlank()) {
            throw new BusinessException("NOT_FOUND", 404, "Letter request not found.");
        }
        requireRead(ctx, SUBJECT_LETTER, letterRequestId.trim());
        Optional<DocumentSignatureRequest> found = requestRepository
                .findFirstByTenantIdAndLetterRequestIdOrderByCreatedAtDesc(tenantId, letterRequestId.trim());
        if (found.isEmpty()) {
            return null;
        }
        DocumentSignatureRequest request = found.get();
        return toDTO(request, signerRepository
                .findByTenantIdAndRequestIdOrderBySignerOrderAsc(tenantId, request.getId()));
    }

    // ------------------------------------------------------------------
    // Update
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public DocumentSignatureRequestDTO updateSignatureRequest(
            DocumentActorContext ctx, String id, SignatureRequestActionInput input) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        DocumentSignatureRequest request = findRequest(tenantId, id);
        requireManage(ctx, request.getSubjectType());
        if (input == null || input.action() == null || input.action().isBlank()) {
            throw new BusinessException("An action (sign, decline or void) is required.");
        }
        String action = input.action().trim().toUpperCase(Locale.ROOT);
        if (!action.equals("SIGN") && !action.equals("DECLINE") && !action.equals("VOID")) {
            throw new BusinessException("Unknown signature action: " + input.action());
        }
        if (!"SENT".equals(request.getStatus())) {
            throw new BusinessException("SIGNATURE_NOT_OPEN", 409,
                    "Only a signature request that is still sent can be updated.");
        }

        Instant now = Instant.now();
        List<DocumentSignatureSigner> signers = signerRepository
                .findByTenantIdAndRequestIdOrderBySignerOrderAsc(tenantId, request.getId());

        if ("VOID".equals(action)) {
            signatureProvider.voidEnvelope(request.getEnvelopeId());
            request.setStatus("VOIDED");
            request.setCompletedAt(now);
        } else {
            DocumentSignatureSigner signer = pickSigner(signers, input.signerEmail());
            if ("SIGN".equals(action)) {
                signer.setStatus("SIGNED");
                signer.setSignedAt(now);
                signerRepository.save(signer);
                boolean allSigned = signers.stream().allMatch(s -> "SIGNED".equals(s.getStatus()));
                if (allSigned) {
                    request.setStatus("SIGNED");
                    request.setCompletedAt(now);
                }
            } else {
                signer.setStatus("DECLINED");
                signer.setSignedAt(now);
                signerRepository.save(signer);
                request.setStatus("DECLINED");
                request.setCompletedAt(now);
            }
        }
        request.setUpdatedAt(now);
        DocumentSignatureRequest saved = requestRepository.save(request);

        if ("SIGNED".equals(saved.getStatus())) {
            syncOffer(saved.getSubjectType(), tenantId, saved.getSubjectId(), "SIGNED",
                    saved.getEnvelopeId(), saved.getSignedDocumentId());
        } else if ("DECLINED".equals(saved.getStatus())) {
            syncOffer(saved.getSubjectType(), tenantId, saved.getSubjectId(), "DECLINED",
                    saved.getEnvelopeId(), null);
        }
        audit(ctx, "document.signature." + action.toLowerCase(Locale.ROOT), "DOCUMENT_SIGNATURE", saved.getId(),
                "Signature request " + saved.getStatus().toLowerCase(Locale.ROOT) + " for " + saved.getSubject());
        return toDTO(saved, signerRepository
                .findByTenantIdAndRequestIdOrderBySignerOrderAsc(tenantId, saved.getId()));
    }

    // ------------------------------------------------------------------
    // Signed-PDF return
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public DocumentDTO attachSignedCopy(DocumentActorContext ctx, String id,
                                        String fileName, String claimedMimeType, byte[] content) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        DocumentSignatureRequest request = findRequest(tenantId, id);
        requireManage(ctx, request.getSubjectType());
        if (!"SIGNED".equals(request.getStatus())) {
            throw new BusinessException("SIGNATURE_NOT_SIGNED", 409,
                    "The signed copy can only be returned after every signer has signed.");
        }
        if (request.getSignedDocumentId() != null) {
            throw new BusinessException("SIGNED_COPY_EXISTS", 409,
                    "A signed copy has already been returned for this request.");
        }

        String employeeId = null;
        String category = "OTHER";
        String visibility = "HR";
        if (SUBJECT_DOCUMENT.equals(request.getSubjectType())) {
            Document source = findDocument(tenantId, request.getSubjectId());
            employeeId = source.getEmployeeId();
            category = source.getCategory();
            visibility = source.getVisibility();
        } else if (SUBJECT_LETTER.equals(request.getSubjectType())) {
            LetterRequest letter = findLetterRequest(tenantId, request.getSubjectId());
            employeeId = letter.getEmployeeId();
            category = "CONTRACT";
        } else if (SUBJECT_OFFER.equals(request.getSubjectType())) {
            category = "OFFER_LETTER";
        }

        String displayName = "Signed copy — " + (request.getSubject() == null ? "document" : request.getSubject());
        DocumentUploadInput fields = new DocumentUploadInput(
                truncate(displayName, 160), category, employeeId, visibility, null);
        DocumentDTO signed = documentService.uploadDocument(
                ctx, fileName == null || fileName.isBlank() ? "signed-copy.pdf" : fileName,
                claimedMimeType, content, fields);

        request.setSignedDocumentId(signed.id());
        request.setUpdatedAt(Instant.now());
        requestRepository.save(request);
        syncOffer(request.getSubjectType(), tenantId, request.getSubjectId(), "SIGNED",
                request.getEnvelopeId(), signed.id());
        audit(ctx, "document.signature.signed_copy", "DOCUMENT_SIGNATURE", request.getId(),
                "Signed copy stored for " + request.getSubject());
        return signed;
    }

    // ------------------------------------------------------------------
    // Guards / helpers
    // ------------------------------------------------------------------

    private DocumentSignatureRequest findRequest(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("NOT_FOUND", 404, "Signature request not found.");
        }
        return requestRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Signature request not found."));
    }

    private Document findDocument(String tenantId, String documentId) {
        return documentRepository.findByIdAndTenantIdAndDeletedAtIsNull(documentId, tenantId)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Document not found."));
    }

    private LetterRequest findLetterRequest(String tenantId, String letterRequestId) {
        return letterRequestRepository.findByIdAndTenantId(letterRequestId, tenantId)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Letter request not found."));
    }

    private String resolveSubjectTitle(String tenantId, String subjectType, String subjectId, String supplied) {
        String title = trimToNull(supplied);
        if (title != null) {
            return truncate(title, 255);
        }
        if (SUBJECT_DOCUMENT.equals(subjectType)) {
            return truncate(findDocument(tenantId, subjectId).getName(), 255);
        }
        if (SUBJECT_LETTER.equals(subjectType)) {
            LetterRequest letter = findLetterRequest(tenantId, subjectId);
            Optional<LetterTemplate> template = letterTemplateRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(letter.getTemplateId(), tenantId);
            return truncate(template.map(LetterTemplate::getName).orElse("Letter request"), 255);
        }
        return truncate("Offer letter", 255);
    }

    private String normalizeSubjectType(String subjectType) {
        String type = subjectType == null ? "" : subjectType.trim().toUpperCase(Locale.ROOT);
        if (!SUBJECT_TYPES.contains(type)) {
            throw new BusinessException("Unsupported signature subject: " + subjectType);
        }
        return type;
    }

    private List<SignatureSignerInput> validateSigners(List<SignatureSignerInput> signers) {
        if (signers == null || signers.isEmpty()) {
            throw new BusinessException("At least one signer is required.");
        }
        if (signers.size() > MAX_SIGNERS) {
            throw new BusinessException("At most " + MAX_SIGNERS + " signers are supported.");
        }
        List<SignatureSignerInput> normalized = new ArrayList<>();
        Set<String> emails = new LinkedHashSet<>();
        for (SignatureSignerInput signer : signers) {
            String name = signer == null || signer.name() == null ? "" : signer.name().trim();
            String email = signer == null || signer.email() == null
                    ? "" : signer.email().trim().toLowerCase(Locale.ROOT);
            if (name.isEmpty() || name.length() > 120) {
                throw new BusinessException("Signer name must be between 1 and 120 characters.");
            }
            if (!EMAIL.matcher(email).matches() || email.length() > 320) {
                throw new BusinessException("Signer email is not valid: " + email);
            }
            if (!emails.add(email)) {
                throw new BusinessException("Each signer needs a unique email address.");
            }
            normalized.add(new SignatureSignerInput(name, email));
        }
        return normalized;
    }

    private static DocumentSignatureSigner pickSigner(List<DocumentSignatureSigner> signers, String signerEmail) {
        DocumentSignatureSigner next = null;
        for (DocumentSignatureSigner signer : signers) {
            if ("PENDING".equals(signer.getStatus())) {
                next = signer;
                break;
            }
        }
        if (next == null) {
            throw new BusinessException("SIGNER_NOT_PENDING", 409,
                    "No pending signer is left on this request.");
        }
        if (signerEmail != null && !signerEmail.isBlank()
                && !signerEmail.trim().equalsIgnoreCase(next.getSignerEmail())) {
            // Signing order is enforced: only the next pending signer can act.
            throw new BusinessException("SIGNER_NOT_PENDING", 409,
                    "That signer is not next in the signing order.");
        }
        return next;
    }

    private void requireManage(DocumentActorContext ctx, String subjectType) {
        String permission = switch (subjectType) {
            case SUBJECT_DOCUMENT -> "documents:write";
            case SUBJECT_LETTER -> "letters:manage";
            case SUBJECT_OFFER -> "lifecycle:manage";
            default -> "documents:write";
        };
        if (!DocumentServiceImpl.hasPermission(ctx, permission)) {
            throw new BusinessException("FORBIDDEN", 403,
                    "You need " + permission + " to manage this signature request.");
        }
    }

    private void requireRead(DocumentActorContext ctx, DocumentSignatureRequest request) {
        requireRead(ctx, request.getSubjectType(), request.getSubjectId());
    }

    private void requireRead(DocumentActorContext ctx, String subjectType, String subjectId) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        switch (subjectType) {
            case SUBJECT_DOCUMENT -> {
                Document document = findDocument(tenantId, subjectId);
                if (!DocumentServiceImpl.canAccessDocument(ctx, document.getEmployeeId(), document.getVisibility())) {
                    throw new BusinessException("FORBIDDEN", 403, "You do not have access to this document.");
                }
            }
            case SUBJECT_LETTER -> {
                LetterRequest letter = findLetterRequest(tenantId, subjectId);
                boolean own = letter.getEmployeeId() != null && letter.getEmployeeId().equals(ctx.employeeId());
                if (!own && !DocumentServiceImpl.hasPermission(ctx, "letters:manage")) {
                    throw new BusinessException("FORBIDDEN", 403, "You can only view your own letter requests.");
                }
            }
            case SUBJECT_OFFER -> {
                if (!DocumentServiceImpl.hasPermission(ctx, "lifecycle:manage")) {
                    throw new BusinessException("FORBIDDEN", 403,
                            "You need lifecycle:manage to view offer signature requests.");
                }
            }
            default -> throw new BusinessException("FORBIDDEN", 403, "Unsupported signature subject.");
        }
    }

    private void syncOffer(String subjectType, String tenantId, String subjectId,
                           String status, String envelopeId, String signedDocumentId) {
        if (!SUBJECT_OFFER.equals(subjectType)) {
            return;
        }
        OfferEsignPort port = offerEsignPortProvider == null ? null : offerEsignPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        try {
            port.update(tenantId, subjectId, status, envelopeId, signedDocumentId);
        } catch (RuntimeException ignored) {
            // Mirroring is best-effort; the documents-owned envelope stays authoritative.
        }
    }

    private void audit(DocumentActorContext ctx, String action, String entityType, String entityId, String summary) {
        TenantAuditPort port = auditPortProvider == null ? null : auditPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        try {
            port.write(ctx.tenantId(), ctx.actorEmail(), ctx.actorRole(), action,
                    entityType, entityId, summary, null);
        } catch (RuntimeException ignored) {
            // Audit is best-effort in this slice (the module audit port is append-only).
        }
    }

    private Map<String, List<DocumentSignatureSigner>> signersFor(String tenantId, List<String> requestIds) {
        if (requestIds == null || requestIds.isEmpty()) {
            return Map.of();
        }
        return signerRepository.findByTenantIdAndRequestIdInOrderBySignerOrderAsc(tenantId, requestIds)
                .stream()
                .collect(Collectors.groupingBy(DocumentSignatureSigner::getRequestId));
    }

    static DocumentSignatureRequestDTO toDTO(
            DocumentSignatureRequest request, List<DocumentSignatureSigner> signers) {
        List<DocumentSignatureSignerDTO> signerDtos = signers == null ? List.of()
                : signers.stream()
                        .map(signer -> new DocumentSignatureSignerDTO(
                                signer.getId(), signer.getSignerName(), signer.getSignerEmail(),
                                signer.getSignerOrder(), signer.getStatus(),
                                signer.getSignedAt() == null ? null : signer.getSignedAt().toString()))
                        .toList();
        return new DocumentSignatureRequestDTO(
                request.getId(),
                request.getSubjectType(),
                request.getSubjectId(),
                request.getDocumentId(),
                request.getLetterRequestId(),
                request.getOfferId(),
                request.getProvider(),
                request.getEnvelopeId(),
                request.getStatus(),
                request.getSubject(),
                request.getMessage(),
                request.getCreatedBy(),
                request.getSentAt() == null ? null : request.getSentAt().toString(),
                request.getCompletedAt() == null ? null : request.getCompletedAt().toString(),
                request.getSignedDocumentId(),
                request.getCreatedAt() == null ? null : request.getCreatedAt().toString(),
                request.getUpdatedAt() == null ? null : request.getUpdatedAt().toString(),
                signerDtos);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
