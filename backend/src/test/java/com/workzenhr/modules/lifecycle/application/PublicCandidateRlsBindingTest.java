package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import com.workzenhr.modules.lifecycle.domain.OfferLetter;
import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.modules.lifecycle.infrastructure.OfferLetterRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingFieldReviewRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingRecordRepository;
import com.workzenhr.platform.tenant.LetterTemplateSnapshotPort;
import com.workzenhr.platform.tenant.PreboardingHirePort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Public offer/preboarding requests start in platform scope (no session/host
 * context) and must switch to the resolved record's tenant RLS scope only
 * after the token credential is verified — never before, so a bad token
 * cannot influence the bound tenant.
 */
class PublicCandidateRlsBindingTest {

    private static final String TENANT = "tenant-a";

    private final OfferLetterRepository offerRepository = mock(OfferLetterRepository.class);
    private final PreboardingRecordRepository recordRepository = mock(PreboardingRecordRepository.class);
    private final TenantRlsBinder rlsBinder = mock(TenantRlsBinder.class);

    private OfferServiceImpl offerService;
    private PreboardingServiceImpl preboardingService;

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<TenantRlsBinder> binderProvider = mock(ObjectProvider.class);
        when(binderProvider.getIfAvailable()).thenReturn(rlsBinder);
        ObjectProvider<LetterTemplateSnapshotPort> snapshotProvider = mock(ObjectProvider.class);
        offerService = new OfferServiceImpl(offerRepository, snapshotProvider, null, binderProvider);
        preboardingService = new PreboardingServiceImpl(
                recordRepository, mock(PreboardingFieldReviewRepository.class), mock(HrTaskRepository.class),
                mock(HrTaskTemplateRepository.class), mock(ObjectProvider.class), binderProvider);

        when(offerRepository.save(any(OfferLetter.class))).thenAnswer(inv -> inv.getArgument(0));
        when(recordRepository.save(any(PreboardingRecord.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static OfferLetter offer(String rawToken) {
        OfferLetter offer = new OfferLetter();
        offer.setId("offer-1");
        offer.setTenantId(TENANT);
        offer.setCandidateName("Asha Rao");
        offer.setCandidateEmail("asha@example.com");
        offer.setJobTitle("Engineer");
        offer.setStatus("SENT");
        offer.setEsignStatus("NOT_REQUESTED");
        offer.setExpiresAt(Instant.now().plusSeconds(3600));
        offer.setResponseTokenHash(sha256(rawToken));
        return offer;
    }

    private static PreboardingRecord record(String rawToken) {
        PreboardingRecord record = new PreboardingRecord();
        record.setId("pre-1");
        record.setTenantId(TENANT);
        record.setFirstName("Asha");
        record.setLastName("Rao");
        record.setEmail("asha@example.com");
        record.setStatus("INVITED");
        record.setInviteTokenHash(sha256(rawToken));
        record.setInviteExpiresAt(Instant.now().plusSeconds(86400));
        return record;
    }

    private static PreboardingSubmitRequestDto emptySubmitBody() {
        return new PreboardingSubmitRequestDto(
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    @Test
    void offerViewBindsTheOffersTenant() {
        OfferLetter sent = offer("raw-offer-token");
        when(offerRepository.findById("offer-1")).thenReturn(Optional.of(sent));

        offerService.viewPublicOffer("offer-1", "raw-offer-token");

        verify(rlsBinder).bindCurrentTransaction(TENANT);
    }

    @Test
    void offerResponseBindsTheOffersTenantBeforeApplyingTheResponse() {
        OfferLetter sent = offer("raw-offer-token");
        when(offerRepository.findById("offer-1")).thenReturn(Optional.of(sent));

        offerService.recordPublicResponse("offer-1", "raw-offer-token",
                new OfferCandidateResponseRequestDto("ACCEPT", "Confirmed"));

        verify(rlsBinder).bindCurrentTransaction(TENANT);
        assertEquals("ACCEPTED", sent.getStatus());
        verify(offerRepository).save(sent);
    }

    @Test
    void preboardingViewBindsTheRecordsTenant() {
        PreboardingRecord invited = record("raw-token");
        when(recordRepository.findById("pre-1")).thenReturn(Optional.of(invited));

        preboardingService.viewPublicPreboarding("pre-1", "raw-token");

        verify(rlsBinder).bindCurrentTransaction(TENANT);
    }

    @Test
    void preboardingSubmitBindsTheRecordsTenantBeforeSubmitting() {
        PreboardingRecord invited = record("raw-token");
        when(recordRepository.findById("pre-1")).thenReturn(Optional.of(invited));

        PreboardingServiceImpl.PublicPreboardingView view =
                preboardingService.submitPublic("pre-1", "raw-token", emptySubmitBody());

        verify(rlsBinder).bindCurrentTransaction(TENANT);
        assertEquals("SUBMITTED", view.status());
        verify(recordRepository).save(invited);
    }

    @Test
    void wrongOfferTokenNeverBindsATenant() {
        OfferLetter sent = offer("raw-offer-token");
        when(offerRepository.findById("offer-1")).thenReturn(Optional.of(sent));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> offerService.viewPublicOffer("offer-1", "wrong-token"));

        assertEquals(403, ex.status());
        verify(rlsBinder, never()).bindCurrentTransaction(any());
    }

    @Test
    void wrongPreboardingTokenNeverBindsATenant() {
        PreboardingRecord invited = record("raw-token");
        when(recordRepository.findById("pre-1")).thenReturn(Optional.of(invited));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> preboardingService.submitPublic("pre-1", "wrong-token", emptySubmitBody()));

        assertEquals(403, ex.status());
        verify(rlsBinder, never()).bindCurrentTransaction(any());
    }
}
