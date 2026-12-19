package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import com.workzenhr.modules.lifecycle.domain.OfferLetter;
import com.workzenhr.modules.lifecycle.infrastructure.OfferLetterRepository;
import com.workzenhr.platform.tenant.LetterTemplateSnapshotPort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Offer lifecycle (V14). Letter generation is a documents-module integration
 * point, never faked here: create freezes {@code templateId} +
 * {@code templateSnapshot} (via {@link LetterTemplateSnapshotPort} when an
 * adapter is configured, else the caller-supplied snapshot) and the issued
 * documents {@code LetterRequest} id can be linked via
 * {@code issuedLetterRequestId} on create.
 *
 * <p>Expiry is LAZY on reads: a SENT offer past {@code expiresAt} reads
 * EXPIRED through {@link #effectiveStatus} without a write in the read
 * transaction; mutating flows materialize EXPIRED and then refuse. E-sign
 * is a status field only ({@code esignStatus} starts NOT_REQUESTED) — a
 * future provider adapter owns its transitions.</p>
 *
 * <p>Candidate-response token (B10): {@code send} mints a 32-byte token,
 * persists only its SHA-256 hash in {@code response_token_hash} and returns
 * the raw token exactly once on {@link OfferResponseDto#responseToken()}
 * (HR delivers it out-of-band). Public respond/view verify the presented
 * token's hash constant-time ({@link PreboardingInviteTokens#matches})
 * against the stored hash; withdrawing/regenerating/responding clears the
 * hash so the token dies. HR-recorded responses under
 * {@code lifecycle:manage} share the same core as the public path.</p>
 */
@Service
public class OfferServiceImpl implements OfferService {

    static final int DEFAULT_VALIDITY_DAYS = 14;

    private final OfferLetterRepository offerRepository;
    private final LetterTemplateSnapshotPort snapshotPort;
    /** Workflow producer (Wave T4); null provider (legacy 2-arg ctor) = no fire. */
    private final ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider;
    /** Optional RLS binder: present in production, null in plain unit tests. */
    private final TenantRlsBinder rlsBinder;

    @Autowired
    public OfferServiceImpl(OfferLetterRepository offerRepository,
                            ObjectProvider<LetterTemplateSnapshotPort> snapshotPortProvider,
                            ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider,
                            ObjectProvider<TenantRlsBinder> rlsBinderProvider) {
        this(offerRepository,
                snapshotPortProvider == null ? null : snapshotPortProvider.getIfAvailable(),
                workflowTriggerPortProvider,
                rlsBinderProvider);
    }

    /** Test/legacy construction: snapshot port may be null (= caller snapshot only), no workflow producer. */
    public OfferServiceImpl(OfferLetterRepository offerRepository, LetterTemplateSnapshotPort snapshotPort) {
        this(offerRepository, snapshotPort, null, null);
    }

    private OfferServiceImpl(OfferLetterRepository offerRepository,
                             LetterTemplateSnapshotPort snapshotPort,
                             ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider,
                             ObjectProvider<TenantRlsBinder> rlsBinderProvider) {
        this.offerRepository = offerRepository;
        this.snapshotPort = snapshotPort;
        this.workflowTriggerPortProvider = workflowTriggerPortProvider;
        this.rlsBinder = rlsBinderProvider == null ? null : rlsBinderProvider.getIfAvailable();
    }

    /** Effective status with lazy expiry (SENT past expiresAt reads EXPIRED). */
    static String effectiveStatus(OfferLetter offer, Instant now) {
        if (offer == null) {
            return null;
        }
        if ("SENT".equals(offer.getStatus()) && offer.getExpiresAt() != null
                && offer.getExpiresAt().isBefore(now)) {
            return "EXPIRED";
        }
        return offer.getStatus();
    }

    @Override
    @Transactional(readOnly = true)
    public OfferListResponseDto listOffers(LifecycleActorContext ctx) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        List<OfferLetter> rows =
                offerRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenantId, Pageable.ofSize(100));
        List<OfferDto> dtos = new ArrayList<>();
        if (rows != null) {
            for (OfferLetter row : rows) {
                if (row != null) {
                    dtos.add(toDTO(row));
                }
            }
        }
        return new OfferListResponseDto(dtos);
    }

    @Override
    @Transactional(readOnly = true)
    public OfferResponseDto getOffer(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        return new OfferResponseDto(toDTO(findById(id, tenantId)));
    }

    @Override
    @Transactional
    public OfferResponseDto createOffer(LifecycleActorContext ctx, OfferCreateRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        if (body == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Offer details are required.");
        }
        OfferLetter offer = new OfferLetter();
        offer.setTenantId(tenantId);
        offer.setCandidateRef(body.candidateRef());
        offer.setEmployeeId(body.employeeId());
        offer.setCandidateName(body.candidateName());
        offer.setCandidateEmail(body.candidateEmail());
        offer.setJobTitle(body.jobTitle());
        offer.setTemplateId(body.templateId());
        offer.setTemplateSnapshot(resolveSnapshot(tenantId, body));
        offer.setIssuedLetterRequestId(body.issuedLetterRequestId());
        offer.setCompSummary(body.compSummary());
        offer.setCompDetail(body.compDetail());
        offer.setPayScheduleType(body.payScheduleType() != null ? body.payScheduleType() : "MONTHLY");
        offer.setPayScheduleAmount(body.payScheduleAmount());
        offer.setCurrency(body.currency() != null && !body.currency().isBlank() ? body.currency() : "INR");
        offer.setJoiningDate(body.joiningDate());
        offer.setStatus("DRAFT");
        offer.setEsignStatus("NOT_REQUESTED");
        offer.setExpiresAt(body.expiresAt());
        offer.setCreatedBy(ctx.actorEmail());
        OfferLetter saved = offerRepository.save(offer);
        return new OfferResponseDto(toDTO(saved != null ? saved : offer));
    }

    @Override
    @Transactional
    public OfferResponseDto sendOffer(LifecycleActorContext ctx, String id, OfferSendRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        OfferLetter offer = findById(id, tenantId);
        if (!"DRAFT".equals(offer.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only a DRAFT offer can be sent (current status: " + offer.getStatus() + ").");
        }
        Instant now = Instant.now();
        Instant expiresAt;
        if (body != null && body.expiresAt() != null) {
            expiresAt = body.expiresAt();
        } else if (body != null && body.validityDays() != null) {
            expiresAt = now.plus(Duration.ofDays(body.validityDays()));
        } else if (offer.getExpiresAt() != null && offer.getExpiresAt().isAfter(now)) {
            expiresAt = offer.getExpiresAt();
        } else {
            expiresAt = now.plus(Duration.ofDays(DEFAULT_VALIDITY_DAYS));
        }
        offer.setExpiresAt(expiresAt);
        offer.setStatus("SENT");
        // Mint the candidate-response token: raw returned once (below), hash only at rest.
        String rawToken = PreboardingInviteTokens.generateRawToken();
        offer.setResponseTokenHash(PreboardingInviteTokens.hash(rawToken));
        OfferLetter saved = offerRepository.save(offer);
        // SENT persisted, still inside this transaction: fire the workflow
        // event next to the write so the queue row commits/rolls back with
        // the send (the raw token itself is never in the payload).
        fireOfferSent(saved != null ? saved : offer);
        return new OfferResponseDto(toDTO(saved != null ? saved : offer), rawToken);
    }

    @Override
    @Transactional
    public OfferResponseDto recordResponse(LifecycleActorContext ctx, String id,
                                           OfferCandidateResponseRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        OfferLetter offer = findById(id, tenantId);
        OfferLetter saved = applyCandidateResponse(offer, ctx.actorEmail(), body);
        return new OfferResponseDto(toDTO(saved));
    }

    /**
     * Public candidate response (B10): the offer is resolved by id alone (no
     * session/tenant) and possession of the raw token is the credential —
     * its SHA-256 hash is compared constant-time against
     * {@code response_token_hash} (blank/mismatched/absent-hash => 403,
     * before any status disclosure). A verified response then runs the exact
     * HR-recorded core ({@link #applyCandidateResponse}).
     */
    @Transactional
    public PublicOfferView recordPublicResponse(String id, String rawToken,
                                                 OfferCandidateResponseRequestDto body) {
        OfferLetter offer = findByIdUnscoped(id);
        verifyResponseToken(offer, rawToken);
        // Credential verified: every subsequent read/write is RLS-restricted to the offer's tenant.
        bindTenantRls(offer.getTenantId());
        String respondedBy = offer.getCandidateEmail() != null && !offer.getCandidateEmail().isBlank()
                ? offer.getCandidateEmail() : "candidate";
        OfferLetter saved = applyCandidateResponse(offer, respondedBy, body);
        return toPublicView(saved);
    }

    /**
     * Public candidate view (B10): minimal fields needed to render the offer
     * page (no candidateRef/employee/template/letter ids, no token hash).
     * Token-verified like {@link #recordPublicResponse}; expiry is the lazy
     * effective status (read-only — nothing materialized here).
     */
    @Transactional(readOnly = true)
    public PublicOfferView viewPublicOffer(String id, String rawToken) {
        OfferLetter offer = findByIdUnscoped(id);
        verifyResponseToken(offer, rawToken);
        bindTenantRls(offer.getTenantId());
        return toPublicView(offer);
    }

    /** Switches the open transaction to the tenant's RLS scope (no-op without a binder in unit tests). */
    private void bindTenantRls(String tenantId) {
        if (rlsBinder != null) {
            rlsBinder.bindCurrentTransaction(tenantId);
        }
    }

    private static PublicOfferView toPublicView(OfferLetter offer) {
        return new PublicOfferView(
                offer.getCandidateName(), offer.getJobTitle(), offer.getCompSummary(), offer.getCompDetail(),
                offer.getPayScheduleType(), offer.getPayScheduleAmount(), offer.getCurrency(),
                offer.getJoiningDate(), offer.getExpiresAt(), effectiveStatus(offer, Instant.now()));
    }

    /** Minimal public offer view — deliberately excludes every internal id/ref. */
    public record PublicOfferView(
            String candidateName,
            String jobTitle,
            String compSummary,
            String compDetail,
            String payScheduleType,
            java.math.BigDecimal payScheduleAmount,
            String currency,
            String joiningDate,
            Instant expiresAt,
            String status) {
    }

    private void verifyResponseToken(OfferLetter offer, String rawToken) {
        if (rawToken == null || rawToken.isBlank()
                || !PreboardingInviteTokens.matches(rawToken, offer.getResponseTokenHash())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Offer token is missing or does not match this offer.");
        }
    }

    /**
     * Shared accept/decline core for the HR-recorded and public paths:
     * materializes lazy EXPIRED, refuses non-SENT with 409, stamps the
     * response and burns the response token (single-use).
     */
    OfferLetter applyCandidateResponse(OfferLetter offer, String respondedBy,
                                       OfferCandidateResponseRequestDto body) {
        materializeIfExpired(offer);
        if (!"SENT".equals(offer.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only a SENT offer can be accepted/declined (current status: " + offer.getStatus() + ").");
        }
        boolean accept = body != null && "ACCEPT".equals(body.action());
        offer.setStatus(accept ? "ACCEPTED" : "DECLINED");
        offer.setRespondedAt(Instant.now());
        offer.setRespondedBy(respondedBy);
        offer.setResponseNote(body != null ? body.note() : null);
        offer.setResponseTokenHash(null);
        OfferLetter saved = offerRepository.save(offer);
        OfferLetter persisted = saved != null ? saved : offer;
        // Response stamped and persisted, still inside this transaction:
        // fire the workflow event next to the write (shared core — the HR
        // and public paths both funnel here, so this fires exactly once).
        fireOfferResponded(persisted);
        return persisted;
    }

    /**
     * Workflow producer (Wave V4): {@code offer.sent} after the SENT status
     * is persisted by {@link #sendOffer}. Absent provider/port = no-op
     * (legacy constructions); the tenant comes from the persisted offer
     * row, mirroring {@link #fireOfferResponded}. Payload carries
     * ids/status/expiry only — deliberately no comp amounts/summaries and
     * no response token.
     */
    private void fireOfferSent(OfferLetter offer) {
        if (workflowTriggerPortProvider == null || offer == null) {
            return;
        }
        WorkflowTriggerPort port = workflowTriggerPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        String payload = "{\"offerId\":" + jsonString(offer.getId())
                + ",\"candidateRef\":" + jsonString(offer.getCandidateRef())
                + ",\"status\":" + jsonString(offer.getStatus())
                + ",\"expiresAt\":" + jsonString(offer.getExpiresAt() == null ? null : offer.getExpiresAt().toString()) + "}";
        port.fire(offer.getTenantId(), "offer.sent", payload);
    }

    /**
     * Workflow producer (Wave T4): {@code offer.responded} after the
     * response status is stamped. Absent provider/port = no-op (legacy
     * constructions); the tenant comes from the persisted offer row, which
     * is also what scopes the public (session-less) path. Payload carries
     * ids/status only — deliberately no comp amounts/summaries.
     */
    private void fireOfferResponded(OfferLetter offer) {
        if (workflowTriggerPortProvider == null || offer == null) {
            return;
        }
        WorkflowTriggerPort port = workflowTriggerPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        String payload = "{\"offerId\":" + jsonString(offer.getId())
                + ",\"candidateRef\":" + jsonString(offer.getCandidateRef())
                + ",\"status\":" + jsonString(offer.getStatus())
                + ",\"respondedBy\":" + jsonString(offer.getRespondedBy()) + "}";
        port.fire(offer.getTenantId(), "offer.responded", payload);
    }

    @Override
    @Transactional
    public OfferResponseDto withdrawOffer(LifecycleActorContext ctx, String id, OfferWithdrawRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        OfferLetter offer = findById(id, tenantId);
        materializeIfExpired(offer);
        if (!"DRAFT".equals(offer.getStatus()) && !"SENT".equals(offer.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only a DRAFT or SENT offer can be withdrawn (current status: " + offer.getStatus() + ").");
        }
        offer.setStatus("WITHDRAWN");
        offer.setResponseTokenHash(null);
        if (body != null && body.reason() != null) {
            offer.setResponseNote(body.reason());
        }
        OfferLetter saved = offerRepository.save(offer);
        return new OfferResponseDto(toDTO(saved != null ? saved : offer));
    }

    @Override
    @Transactional
    public OfferResponseDto regenerateOffer(LifecycleActorContext ctx, String id,
                                            OfferRegenerateRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        OfferLetter source = findById(id, tenantId);
        materializeIfExpired(source);
        if ("ACCEPTED".equals(source.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "An ACCEPTED offer cannot be regenerated; withdraw/re-issue is a new offer.");
        }
        OfferLetter offer = new OfferLetter();
        offer.setTenantId(tenantId);
        offer.setCandidateRef(source.getCandidateRef());
        offer.setEmployeeId(source.getEmployeeId());
        offer.setCandidateName(source.getCandidateName());
        offer.setCandidateEmail(body != null && body.candidateEmail() != null
                ? body.candidateEmail() : source.getCandidateEmail());
        offer.setJobTitle(source.getJobTitle());
        offer.setTemplateId(source.getTemplateId());
        offer.setTemplateSnapshot(source.getTemplateSnapshot());
        offer.setCompSummary(body != null && body.compSummary() != null ? body.compSummary() : source.getCompSummary());
        offer.setCompDetail(body != null && body.compDetail() != null ? body.compDetail() : source.getCompDetail());
        offer.setPayScheduleType(body != null && body.payScheduleType() != null
                ? body.payScheduleType() : source.getPayScheduleType());
        offer.setPayScheduleAmount(body != null && body.payScheduleAmount() != null
                ? body.payScheduleAmount() : source.getPayScheduleAmount());
        offer.setCurrency(source.getCurrency());
        offer.setJoiningDate(body != null && body.joiningDate() != null ? body.joiningDate() : source.getJoiningDate());
        offer.setStatus("DRAFT");
        offer.setEsignStatus("NOT_REQUESTED");
        offer.setEsignEnvelopeId(null);
        offer.setEsignSignedDocumentId(null);
        offer.setExpiresAt(body != null && body.expiresAt() != null ? body.expiresAt() : source.getExpiresAt());
        offer.setSupersedesId(source.getId());
        offer.setCreatedBy(ctx.actorEmail());
        offer.setResponseTokenHash(null);
        // Source transitions out of its live state (terminal DECLINED/EXPIRED rows stay as history).
        // Its response token dies either way; the new DRAFT mints its own on send.
        if ("DRAFT".equals(source.getStatus()) || "SENT".equals(source.getStatus())) {
            source.setStatus("WITHDRAWN");
        }
        source.setResponseTokenHash(null);
        offerRepository.save(source);
        OfferLetter saved = offerRepository.save(offer);
        return new OfferResponseDto(toDTO(saved != null ? saved : offer));
    }

    /** Mutating flows persist the lazy EXPIRED transition before refusing. */
    private void materializeIfExpired(OfferLetter offer) {
        if ("EXPIRED".equals(effectiveStatus(offer, Instant.now())) && !"EXPIRED".equals(offer.getStatus())) {
            offer.setStatus("EXPIRED");
            offerRepository.save(offer);
        }
    }

    private String resolveSnapshot(String tenantId, OfferCreateRequestDto body) {
        if (body.templateId() != null && snapshotPort != null) {
            var snapshot = snapshotPort.findSnapshot(tenantId, body.templateId());
            if (snapshot != null && snapshot.isPresent()) {
                LetterTemplateSnapshotPort.LetterTemplateSnapshot s = snapshot.get();
                return "{\"templateId\":" + jsonString(s.templateId())
                        + ",\"name\":" + jsonString(s.name())
                        + ",\"kind\":" + jsonString(s.kind())
                        + ",\"body\":" + jsonString(s.body()) + "}";
            }
        }
        return body.templateSnapshot();
    }

    private OfferLetter findById(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Offer not found.");
        }
        return offerRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Offer not found."));
    }

    /** Public lookup by id alone (token possession is the credential); soft-deleted rows read as absent. */
    private OfferLetter findByIdUnscoped(String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Offer not found.");
        }
        return offerRepository.findById(id)
                .filter(offer -> offer.getDeletedAt() == null)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Offer not found."));
    }

    static OfferDto toDTO(OfferLetter o) {
        return new OfferDto(
                o.getId(), o.getCandidateRef(), o.getEmployeeId(), o.getCandidateName(), o.getCandidateEmail(),
                o.getJobTitle(), o.getTemplateId(), o.getTemplateSnapshot(), o.getIssuedLetterRequestId(),
                o.getCompSummary(), o.getCompDetail(), o.getPayScheduleType(), o.getPayScheduleAmount(),
                o.getCurrency(), o.getJoiningDate(), effectiveStatus(o, Instant.now()), o.getEsignStatus(),
                o.getEsignEnvelopeId(), o.getEsignSignedDocumentId(),
                o.getExpiresAt(), o.getRespondedAt(), o.getRespondedBy(), o.getResponseNote(),
                o.getSupersedesId(), o.getCreatedBy(), o.getCreatedAt(), o.getUpdatedAt());
    }

    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
        return out.toString();
    }
}
