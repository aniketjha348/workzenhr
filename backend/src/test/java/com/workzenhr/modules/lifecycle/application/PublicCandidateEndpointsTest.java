package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.OfferLetter;
import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.modules.lifecycle.infrastructure.OfferLetterRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingFieldReviewRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingRecordRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** B10 public candidate surfaces: offer response token + preboarding public submit/view. */
class PublicCandidateEndpointsTest {

    private OfferLetterRepository offerRepository;
    private OfferServiceImpl offerService;
    private PreboardingRecordRepository recordRepository;
    private PreboardingServiceImpl preboardingService;

    private static LifecycleActorContext ctx() {
        return new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @BeforeEach
    void setUp() {
        offerRepository = mock(OfferLetterRepository.class);
        offerService = new OfferServiceImpl(offerRepository,
                (com.workzenhr.platform.tenant.LetterTemplateSnapshotPort) null);
        when(offerRepository.save(any(OfferLetter.class))).thenAnswer(inv -> {
            OfferLetter o = inv.getArgument(0);
            if (o.getId() == null) {
                o.setId("offer-1");
            }
            return o;
        });

        recordRepository = mock(PreboardingRecordRepository.class);
        preboardingService = new PreboardingServiceImpl(recordRepository,
                mock(PreboardingFieldReviewRepository.class), mock(HrTaskRepository.class),
                mock(HrTaskTemplateRepository.class),
                (com.workzenhr.platform.tenant.PreboardingHirePort) null);
        when(recordRepository.save(any(PreboardingRecord.class))).thenAnswer(inv -> {
            PreboardingRecord r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId("pre-1");
            }
            return r;
        });
    }

    // --- Offer fixtures ----------------------------------------------------

    private static OfferLetter offer(String status, Instant expiresAt, String rawToken) {
        OfferLetter o = new OfferLetter();
        o.setId("offer-1");
        o.setTenantId("tenant-1");
        o.setCandidateRef("cand-7");
        o.setCandidateName("Asha Rao");
        o.setCandidateEmail("asha@example.com");
        o.setJobTitle("Engineer");
        o.setCompSummary("CTC 12L");
        o.setPayScheduleType("MONTHLY");
        o.setPayScheduleAmount(new BigDecimal("100000"));
        o.setCurrency("INR");
        o.setJoiningDate("2026-08-01");
        o.setStatus(status);
        o.setEsignStatus("NOT_REQUESTED");
        o.setExpiresAt(expiresAt);
        if (rawToken != null) {
            o.setResponseTokenHash(sha256(rawToken));
        }
        o.setCreatedAt(Instant.now());
        o.setUpdatedAt(Instant.now());
        return o;
    }

    private void stubOfferTenantFind(OfferLetter o) {
        when(offerRepository.findByIdAndTenantIdAndDeletedAtIsNull(o.getId(), "tenant-1"))
                .thenReturn(Optional.of(o));
    }

    private void stubOfferPublicFind(OfferLetter o) {
        when(offerRepository.findById(o.getId())).thenReturn(Optional.of(o));
    }

    // --- Offer: send mints, hash-only at rest ------------------------------

    @Test
    void sendMintsRawTokenOnceAndStoresOnlyHash() {
        OfferLetter draft = offer("DRAFT", null, null);
        stubOfferTenantFind(draft);

        OfferResponseDto response = offerService.sendOffer(ctx(), "offer-1", new OfferSendRequestDto(null, null));

        String raw = response.responseToken();
        assertNotNull(raw);
        assertTrue(raw.length() >= 32);
        assertEquals("SENT", response.offer().status());
        assertEquals(sha256(raw), draft.getResponseTokenHash());
        assertNotEquals(raw, draft.getResponseTokenHash());
    }

    @Test
    void nonSendFlowsNeverExposeRawToken() {
        OfferLetter sent = offer("SENT", Instant.now().plusSeconds(3600), "raw-offer-token");
        stubOfferTenantFind(sent);
        OfferResponseDto hrRecorded = offerService.recordResponse(ctx(), "offer-1",
                new OfferCandidateResponseRequestDto("ACCEPT", null));
        assertNull(hrRecorded.responseToken());

        OfferLetter another = offer("SENT", Instant.now().plusSeconds(3600), null);
        stubOfferTenantFind(another);
        assertNull(offerService.getOffer(ctx(), "offer-1").responseToken());
    }

    // --- Offer: public respond ---------------------------------------------

    @Test
    void publicRespondAcceptHappyPathStampsCandidateAndBurnsToken() {
        OfferLetter sent = offer("SENT", Instant.now().plusSeconds(3600), "raw-offer-token");
        stubOfferPublicFind(sent);

        OfferServiceImpl.PublicOfferView view = offerService.recordPublicResponse("offer-1", "raw-offer-token",
                new OfferCandidateResponseRequestDto("ACCEPT", "Confirmed"));

        assertEquals("ACCEPTED", view.status());
        assertEquals("ACCEPTED", sent.getStatus());
        assertEquals("asha@example.com", sent.getRespondedBy());
        assertEquals("Confirmed", sent.getResponseNote());
        assertNotNull(sent.getRespondedAt());
        assertNull(sent.getResponseTokenHash());
    }

    @Test
    void publicRespondDeclineHappyPath() {
        OfferLetter sent = offer("SENT", Instant.now().plusSeconds(3600), "raw-offer-token");
        stubOfferPublicFind(sent);

        OfferServiceImpl.PublicOfferView view = offerService.recordPublicResponse("offer-1", "raw-offer-token",
                new OfferCandidateResponseRequestDto("DECLINE", null));

        assertEquals("DECLINED", view.status());
        assertNull(sent.getResponseTokenHash());
    }

    @Test
    void publicRespondWrongOrMissingToken403AndStatusUntouched() {
        OfferLetter sent = offer("SENT", Instant.now().plusSeconds(3600), "raw-offer-token");
        stubOfferPublicFind(sent);

        BusinessException wrong = assertThrows(BusinessException.class, () -> offerService.recordPublicResponse(
                "offer-1", "wrong-token", new OfferCandidateResponseRequestDto("ACCEPT", null)));
        assertEquals(403, wrong.status());
        assertEquals("FORBIDDEN", wrong.errorCode());

        BusinessException missing = assertThrows(BusinessException.class, () -> offerService.recordPublicResponse(
                "offer-1", null, new OfferCandidateResponseRequestDto("ACCEPT", null)));
        assertEquals(403, missing.status());
        assertEquals("SENT", sent.getStatus());
    }

    @Test
    void publicRespondExpiredOffer409AndMaterializesExpired() {
        OfferLetter sent = offer("SENT", Instant.now().minusSeconds(3600), "raw-offer-token");
        stubOfferPublicFind(sent);

        BusinessException ex = assertThrows(BusinessException.class, () -> offerService.recordPublicResponse(
                "offer-1", "raw-offer-token", new OfferCandidateResponseRequestDto("ACCEPT", null)));
        assertEquals(409, ex.status());
        assertEquals("EXPIRED", sent.getStatus());
    }

    @Test
    void withdrawnOfferTokenIsInvalidForRespondAndView() {
        OfferLetter sent = offer("SENT", Instant.now().plusSeconds(3600), "raw-offer-token");
        stubOfferTenantFind(sent);
        stubOfferPublicFind(sent);

        offerService.withdrawOffer(ctx(), "offer-1", new OfferWithdrawRequestDto("Role paused"));
        assertEquals("WITHDRAWN", sent.getStatus());
        assertNull(sent.getResponseTokenHash());

        BusinessException respond = assertThrows(BusinessException.class, () -> offerService.recordPublicResponse(
                "offer-1", "raw-offer-token", new OfferCandidateResponseRequestDto("ACCEPT", null)));
        assertEquals(403, respond.status());
        BusinessException view = assertThrows(BusinessException.class,
                () -> offerService.viewPublicOffer("offer-1", "raw-offer-token"));
        assertEquals(403, view.status());
    }

    @Test
    void regenerateBurnsSourceTokenAndNewDraftHasNoTokenUntilSend() {
        OfferLetter source = offer("SENT", Instant.now().plusSeconds(86400), "raw-offer-token");
        stubOfferTenantFind(source);

        OfferResponseDto regenerated = offerService.regenerateOffer(ctx(), "offer-1", null);
        assertEquals("DRAFT", regenerated.offer().status());
        assertNull(regenerated.responseToken());
        assertNull(source.getResponseTokenHash());

        ArgumentCaptor<OfferLetter> captor = ArgumentCaptor.forClass(OfferLetter.class);
        org.mockito.Mockito.verify(offerRepository, org.mockito.Mockito.atLeast(2)).save(captor.capture());
        OfferLetter newOffer = captor.getAllValues().stream()
                .filter(o -> "DRAFT".equals(o.getStatus())).findFirst().orElseThrow();
        assertNull(newOffer.getResponseTokenHash());
    }

    @Test
    void publicOfferViewIsMinimalAndTokenGated() {
        OfferLetter sent = offer("SENT", Instant.now().plusSeconds(3600), "raw-offer-token");
        stubOfferPublicFind(sent);

        OfferServiceImpl.PublicOfferView view = offerService.viewPublicOffer("offer-1", "raw-offer-token");
        assertEquals("Asha Rao", view.candidateName());
        assertEquals("Engineer", view.jobTitle());
        assertEquals("CTC 12L", view.compSummary());
        assertEquals("MONTHLY", view.payScheduleType());
        assertEquals(new BigDecimal("100000"), view.payScheduleAmount());
        assertEquals("2026-08-01", view.joiningDate());
        assertEquals("SENT", view.status());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> offerService.viewPublicOffer("offer-1", "wrong-token"));
        assertEquals(403, ex.status());
    }

    // --- Preboarding fixtures ----------------------------------------------

    private static PreboardingRecord record(String status, Instant inviteExpiresAt) {
        PreboardingRecord r = new PreboardingRecord();
        r.setId("pre-1");
        r.setTenantId("tenant-1");
        r.setCandidateRef("cand-7");
        r.setFirstName("Asha");
        r.setLastName("Rao");
        r.setEmail("asha@example.com");
        r.setStatus(status);
        r.setInviteTokenHash(sha256("raw-token"));
        r.setInviteExpiresAt(inviteExpiresAt);
        r.setJoiningDate("2026-08-01");
        r.setCreatedAt(Instant.now());
        r.setUpdatedAt(Instant.now());
        return r;
    }

    private void stubRecordPublicFind(PreboardingRecord r) {
        when(recordRepository.findById(r.getId())).thenReturn(Optional.of(r));
    }

    /** Submit body with NO body token — the public path supplies it via the header. */
    private static PreboardingSubmitRequestDto submitBodyWithoutToken() {
        return new PreboardingSubmitRequestDto(
                null, "Asha", "Rao", "asha@example.com", null, null, null, null, null, null, null,
                null, null, null, null, null, null, "FULL_TIME", "2026-08-03", null,
                "HDFC", "123456789012", "HDFC0001", "ABCDE1234F", null, null, null, null,
                null, null);
    }

    @Test
    void publicPreboardingSubmitWrongOrMissingToken403() {
        PreboardingRecord invited = record("INVITED", Instant.now().plusSeconds(86400));
        stubRecordPublicFind(invited);

        BusinessException wrong = assertThrows(BusinessException.class, () -> preboardingService.submitPublic(
                "pre-1", "wrong-token", submitBodyWithoutToken()));
        assertEquals(403, wrong.status());
        assertEquals("FORBIDDEN", wrong.errorCode());

        BusinessException missing = assertThrows(BusinessException.class, () -> preboardingService.submitPublic(
                "pre-1", " ", submitBodyWithoutToken()));
        assertEquals(403, missing.status());
        assertEquals("INVITED", invited.getStatus());
    }

    @Test
    void publicPreboardingSubmitHappyPathViaHeaderTokenMasksSensitiveInView() {
        PreboardingRecord invited = record("INVITED", Instant.now().plusSeconds(86400));
        stubRecordPublicFind(invited);

        PreboardingServiceImpl.PublicPreboardingView view = preboardingService.submitPublic(
                "pre-1", "raw-token", submitBodyWithoutToken());

        assertEquals("SUBMITTED", view.status());
        assertEquals("9012", view.bankAccountLast4());
        assertEquals("234F", view.panLast4());
        assertEquals("Asha", view.firstName());
        // Full sensitive values are persisted (HR-gated record), only last-4s leave via the view.
        assertEquals("123456789012", invited.getBankAccountNumber());
        assertEquals("ABCDE1234F", invited.getPan());
        assertNotNull(view.submittedAt());
    }

    @Test
    void publicPreboardingSubmitExpiredInvite409() {
        PreboardingRecord invited = record("INVITED", Instant.now().minusSeconds(3600));
        stubRecordPublicFind(invited);

        BusinessException ex = assertThrows(BusinessException.class, () -> preboardingService.submitPublic(
                "pre-1", "raw-token", submitBodyWithoutToken()));
        assertEquals(409, ex.status());
        assertEquals("EXPIRED", invited.getStatus());
    }

    @Test
    void publicPreboardingViewTokenGatedAndMasked() {
        PreboardingRecord invited = record("INVITED", Instant.now().plusSeconds(86400));
        invited.setBankName("HDFC");
        invited.setBankAccountNumber("123456789012");
        invited.setBankAccountLast4("9012");
        invited.setPan("ABCDE1234F");
        invited.setPanLast4("234F");
        invited.setUan("100123456789");
        stubRecordPublicFind(invited);

        PreboardingServiceImpl.PublicPreboardingView view = preboardingService.viewPublicPreboarding(
                "pre-1", "raw-token");
        assertEquals("INVITED", view.status());
        assertEquals("9012", view.bankAccountLast4());
        assertEquals("234F", view.panLast4());
        assertEquals("asha@example.com", view.email());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> preboardingService.viewPublicPreboarding("pre-1", "wrong-token"));
        assertEquals(403, ex.status());
    }
}
