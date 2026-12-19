package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Manual e-sign workflow for documents, letter requests and offers
 * (issue #116). State machine: SENT → SIGNED | DECLINED | VOIDED, driven by
 * {@link #updateSignatureRequest}. The provider adapter
 * ({@link ESignatureProvider}) is the integration point; this service owns
 * envelope rows, signer order and status transitions.
 *
 * <p>Write operations require {@code documents:write} for document subjects,
 * {@code letters:manage} for letter requests and {@code lifecycle:manage} for
 * offers. Reads require the same access as the underlying record.
 */
public interface DocumentSignatureService {

    /** Sends a new envelope for a document, letter request or offer. */
    DocumentSignatureRequestDTO createSignatureRequest(DocumentActorContext ctx, SignatureRequestCreateInput input);

    /** One envelope (tenant-scoped), with its signer rows. */
    DocumentSignatureRequestDTO getSignatureRequest(DocumentActorContext ctx, String id);

    /** Envelopes for one subject, newest first. */
    List<DocumentSignatureRequestDTO> listSignatureRequests(
            DocumentActorContext ctx, String subjectType, String subjectId);

    /** Latest envelope for a letter request, with the same read rules as the letter. */
    DocumentSignatureRequestDTO getLetterSignature(DocumentActorContext ctx, String letterRequestId);

    /** SIGN / DECLINE / VOID transition on an open envelope. */
    DocumentSignatureRequestDTO updateSignatureRequest(
            DocumentActorContext ctx, String id, SignatureRequestActionInput input);

    /** Stores the returned signed PDF in the register and links it to the envelope. */
    DocumentDTO attachSignedCopy(
            DocumentActorContext ctx, String id, String fileName, String claimedMimeType, byte[] content);
}
