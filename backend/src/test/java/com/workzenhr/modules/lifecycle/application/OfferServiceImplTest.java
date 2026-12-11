package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.OfferLetter;
import com.workzenhr.modules.lifecycle.infrastructure.OfferLetterRepository;
import com.workzenhr.platform.tenant.LetterTemplateSnapshotPort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Pageable;

/** Offer lifecycle (V14): snapshot-on-create, lazy expiry, respond/withdraw/regenerate. */
class OfferServiceImplTest {

    private OfferLetterRepository offerRepository;
    private LetterTemplateSnapshotPort snapshotPort;
    private OfferServiceImpl service;

    private static LifecycleActorContext ctx() {
        return new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");
    }

    @BeforeEach
    void setUp() {
        offerRepository = mock(OfferLetterRepository.class);
        snapshotPort = mock(LetterTemplateSnapshotPort.class);
        service = new OfferServiceImpl(offerRepository, snapshotPort);
        when(offerRepository.save(any(OfferLetter.class))).thenAnswer(inv -> {
            OfferLetter o = inv.getArgument(0);
            if (o.getId() == null) {
                o.setId("offer-1");
            }
            return o;
        });
    }

    private static OfferCreateRequestDto createBody(String templateId, String snapshot) {
        return new OfferCreateRequestDto(
                "cand-7", null, "Asha Rao", "asha@example.com", "Engineer", templateId, snapshot,
                null, "CTC 12L", "Basic 5L", "ANNUAL", new BigDecimal("1200000"), "INR",
                "2026-08-01", null);
    }

    private static OfferLetter offer(String id, String status, Instant expiresAt) {
        OfferLetter o = new OfferLetter();
        o.setId(id);
        o.setTenantId("tenant-1");
        o.setCandidateRef("cand-7");
        o.setCandidateName("Asha Rao");
        o.setTemplateId("tpl-offer");
        o.setPayScheduleType("MONTHLY");
        o.setStatus(status);
        o.setEsignStatus("NOT_REQUESTED");
        o.setExpiresAt(expiresAt);
        o.setCreatedAt(Instant.now());
        o.setUpdatedAt(Instant.now());
        return o;
    }

    private void stubFind(OfferLetter o) {
        when(offerRepository.findByIdAndTenantIdAndDeletedAtIsNull(o.getId(), "tenant-1"))
                .thenReturn(Optional.of(o));
    }

    @Test
    void createFreezesTemplateSnapshotFromPortAndDefaultsDraft() {
        when(snapshotPort.findSnapshot("tenant-1", "tpl-offer")).thenReturn(Optional.of(
                new LetterTemplateSnapshotPort.LetterTemplateSnapshot(
                        "tpl-offer", "Offer Letter", "OFFER", "Dear {{name}}")));
        OfferResponseDto response = service.createOffer(ctx(), createBody("tpl-offer", "caller-snap"));

        ArgumentCaptor<OfferLetter> captor = ArgumentCaptor.forClass(OfferLetter.class);
        verify(offerRepository).save(captor.capture());
        OfferLetter saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("tpl-offer", saved.getTemplateId());
        assertTrue(saved.getTemplateSnapshot().contains("Offer Letter"));
        assertTrue(saved.getTemplateSnapshot().contains("Dear {{name}}"));
        assertEquals("DRAFT", saved.getStatus());
        assertEquals("NOT_REQUESTED", saved.getEsignStatus());
        assertEquals("ANNUAL", saved.getPayScheduleType());
        assertNull(saved.getResponseTokenHash());
        assertEquals("DRAFT", response.offer().status());
        assertEquals("hr@example.com", saved.getCreatedBy());
    }

    @Test
    void createWithoutPortAdapterStoresCallerSnapshot() {
        OfferServiceImpl noPort = new OfferServiceImpl(offerRepository, (LetterTemplateSnapshotPort) null);
        OfferResponseDto response = noPort.createOffer(ctx(), createBody("tpl-offer", "caller-snap"));
        assertEquals("caller-snap", response.offer().templateSnapshot());
        assertEquals("INR", response.offer().currency());
    }

    @Test
    void createDefaultsPayScheduleToMonthly() {
        OfferCreateRequestDto body = new OfferCreateRequestDto(
                "cand-1", null, "X", null, null, null, null, null, null, null,
                null, null, null, null, null);
        OfferResponseDto response = service.createOffer(ctx(), body);
        assertEquals("MONTHLY", response.offer().payScheduleType());
    }

    @Test
    void sendMovesDraftToSentWithDefaultExpiry() {
        OfferLetter draft = offer("offer-1", "DRAFT", null);
        stubFind(draft);
        Instant before = Instant.now();
        OfferResponseDto response = service.sendOffer(ctx(), "offer-1", new OfferSendRequestDto(null, null));
        assertEquals("SENT", response.offer().status());
        assertNotNull(response.offer().expiresAt());
        assertTrue(response.offer().expiresAt().isAfter(before.plusSeconds(13L * 24 * 3600)));
    }

    @Test
    void sendRejectsNonDraft() {
        stubFind(offer("offer-1", "SENT", Instant.now().plusSeconds(3600)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.sendOffer(ctx(), "offer-1", null));
        assertEquals(409, ex.status());
    }

    @Test
    void recordAcceptStampsResponse() {
        OfferLetter sent = offer("offer-1", "SENT", Instant.now().plusSeconds(3600));
        stubFind(sent);
        OfferResponseDto response = service.recordResponse(ctx(), "offer-1",
                new OfferCandidateResponseRequestDto("ACCEPT", "Confirmed"));
        assertEquals("ACCEPTED", response.offer().status());
        assertNotNull(response.offer().respondedAt());
        assertEquals("hr@example.com", response.offer().respondedBy());
        assertEquals("Confirmed", response.offer().responseNote());
    }

    @Test
    void respondAfterExpiryRefusesAndMaterializesExpired() {
        OfferLetter sent = offer("offer-1", "SENT", Instant.now().minusSeconds(3600));
        stubFind(sent);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.recordResponse(
                ctx(), "offer-1", new OfferCandidateResponseRequestDto("ACCEPT", null)));
        assertEquals(409, ex.status());
        assertEquals("EXPIRED", sent.getStatus());
    }

    @Test
    void detailAppliesLazyExpiryWithoutWriting() {
        OfferLetter sent = offer("offer-1", "SENT", Instant.now().minusSeconds(3600));
        stubFind(sent);
        OfferResponseDto response = service.getOffer(ctx(), "offer-1");
        assertEquals("EXPIRED", response.offer().status());
        assertEquals("SENT", sent.getStatus());
        verify(offerRepository, never()).save(any());
    }

    @Test
    void listAppliesLazyExpiryAndScopesTenant() {
        when(offerRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                eq("tenant-1"), ArgumentMatchers.any(Pageable.class)))
                .thenReturn(List.of(offer("o1", "SENT", Instant.now().minusSeconds(10)),
                        offer("o2", "SENT", Instant.now().plusSeconds(86400))));
        OfferListResponseDto response = service.listOffers(ctx());
        assertEquals("EXPIRED", response.rows().get(0).status());
        assertEquals("SENT", response.rows().get(1).status());
    }

    @Test
    void withdrawSentOfferAndRejectAcceptedWithdraw() {
        OfferLetter sent = offer("offer-1", "SENT", Instant.now().plusSeconds(3600));
        stubFind(sent);
        OfferResponseDto response = service.withdrawOffer(ctx(), "offer-1",
                new OfferWithdrawRequestDto("Role paused"));
        assertEquals("WITHDRAWN", response.offer().status());
        assertEquals("Role paused", response.offer().responseNote());

        OfferLetter accepted = offer("offer-2", "ACCEPTED", Instant.now().plusSeconds(3600));
        stubFind(accepted);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.withdrawOffer(ctx(), "offer-2", null));
        assertEquals(409, ex.status());
    }

    @Test
    void regenerateCreatesNewDraftLinkedToSourceAndWithdrawsSource() {
        OfferLetter source = offer("offer-1", "SENT", Instant.now().plusSeconds(86400));
        source.setCompSummary("Old CTC");
        stubFind(source);
        OfferResponseDto response = service.regenerateOffer(ctx(), "offer-1",
                new OfferRegenerateRequestDto("New CTC", null, null, null, null, null, null));

        assertEquals("WITHDRAWN", source.getStatus());
        assertEquals("offer-1", response.offer().supersedesId());
        assertEquals("DRAFT", response.offer().status());
        assertEquals("New CTC", response.offer().compSummary());
        assertEquals("cand-7", response.offer().candidateRef());
        assertNull(response.offer().respondedAt());
    }

    @Test
    void regenerateAcceptedOfferRejected() {
        stubFind(offer("offer-1", "ACCEPTED", Instant.now().plusSeconds(3600)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.regenerateOffer(ctx(), "offer-1", null));
        assertEquals(409, ex.status());
    }

    // -------------------------------------------------- workflow producer (Wave T4)

    @SuppressWarnings("unchecked")
    private OfferServiceImpl serviceWithWorkflow(WorkflowTriggerPort workflowPort) {
        ObjectProvider<LetterTemplateSnapshotPort> snapshotProvider = mock(ObjectProvider.class);
        when(snapshotProvider.getIfAvailable()).thenReturn(snapshotPort);
        ObjectProvider<WorkflowTriggerPort> workflowProvider = mock(ObjectProvider.class);
        when(workflowProvider.getIfAvailable()).thenReturn(workflowPort);
        return new OfferServiceImpl(offerRepository, snapshotProvider, workflowProvider, null);
    }

    @Test
    void hrRecordedResponseFiresOfferRespondedWithoutCompData() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        OfferServiceImpl wired = serviceWithWorkflow(workflowPort);
        OfferLetter sent = offer("offer-1", "SENT", Instant.now().plusSeconds(3600));
        sent.setCompSummary("CTC SECRET 1200000");
        sent.setPayScheduleAmount(new BigDecimal("1200000"));
        stubFind(sent);

        wired.recordResponse(ctx(), "offer-1", new OfferCandidateResponseRequestDto("ACCEPT", "Confirmed"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq("tenant-1"), eq("offer.responded"), payload.capture());
        assertTrue(payload.getValue().contains("\"offerId\":\"offer-1\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"candidateRef\":\"cand-7\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"status\":\"ACCEPTED\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"respondedBy\":\"hr@example.com\""), payload.getValue());
        assertTrue(!payload.getValue().contains("1200000"), payload.getValue());
        assertTrue(!payload.getValue().contains("CTC SECRET"), payload.getValue());
    }

    @Test
    void sendFiresOfferSentWithoutCompData() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        OfferServiceImpl wired = serviceWithWorkflow(workflowPort);
        OfferLetter draft = offer("offer-1", "DRAFT", null);
        draft.setCompSummary("CTC SECRET 1200000");
        draft.setCompDetail("Basic SECRET 500000");
        draft.setPayScheduleAmount(new BigDecimal("1200000"));
        stubFind(draft);

        OfferResponseDto response = wired.sendOffer(ctx(), "offer-1", new OfferSendRequestDto(null, null));

        assertEquals("SENT", response.offer().status());
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq("tenant-1"), eq("offer.sent"), payload.capture());
        assertTrue(payload.getValue().contains("\"offerId\":\"offer-1\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"candidateRef\":\"cand-7\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"status\":\"SENT\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"expiresAt\":\""), payload.getValue());
        assertTrue(!payload.getValue().contains("1200000"), payload.getValue());
        assertTrue(!payload.getValue().contains("CTC SECRET"), payload.getValue());
        assertTrue(!payload.getValue().contains("SECRET 500000"), payload.getValue());
    }

    @Test
    void publicResponseFiresOfferRespondedOnceThroughSharedCore() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        OfferServiceImpl wired = serviceWithWorkflow(workflowPort);
        OfferLetter sent = offer("offer-9", "SENT", Instant.now().plusSeconds(3600));
        sent.setCandidateEmail("asha@example.com");
        sent.setResponseTokenHash(PreboardingInviteTokens.hash("raw-token-9"));
        when(offerRepository.findById("offer-9")).thenReturn(Optional.of(sent));

        wired.recordPublicResponse("offer-9", "raw-token-9",
                new OfferCandidateResponseRequestDto("DECLINE", "Other offer"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort, org.mockito.Mockito.times(1))
                .fire(eq("tenant-1"), eq("offer.responded"), payload.capture());
        assertTrue(payload.getValue().contains("\"offerId\":\"offer-9\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"status\":\"DECLINED\""), payload.getValue());
        assertTrue(payload.getValue().contains("\"respondedBy\":\"asha@example.com\""), payload.getValue());
    }

    private static String eq(String value) {
        return org.mockito.ArgumentMatchers.eq(value);
    }
}
