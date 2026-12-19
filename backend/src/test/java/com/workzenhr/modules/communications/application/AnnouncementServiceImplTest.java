package com.workzenhr.modules.communications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.communications.domain.Announcement;
import com.workzenhr.modules.communications.domain.AnnouncementAck;
import com.workzenhr.modules.communications.domain.AnnouncementAttachment;
import com.workzenhr.modules.communications.domain.AnnouncementComment;
import com.workzenhr.modules.communications.domain.AnnouncementReaction;
import com.workzenhr.modules.communications.domain.AnnouncementRead;
import com.workzenhr.modules.communications.domain.AudienceTarget;
import com.workzenhr.modules.communications.infrastructure.AnnouncementAckRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementAttachmentRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementCommentRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementReactionRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementReadRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementRepository;
import com.workzenhr.modules.communications.infrastructure.AudienceTargetRepository;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * Announcement rules mirror TS: tenant-scoped ALL/own-DEPARTMENT visibility,
 * create defaults with departmentId forced null for ALL audience, pin/delete
 * author-or-write, and idempotent ack (existing ack returned, no second row).
 */
@ExtendWith(MockitoExtension.class)
class AnnouncementServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String USER = "user-1";

    @Mock
    private AnnouncementRepository announcementRepository;

    @Mock
    private AnnouncementAckRepository ackRepository;

    @Mock
    private AnnouncementReadRepository readRepository;

    @Mock
    private AnnouncementAttachmentRepository attachmentRepository;

    @Mock
    private AnnouncementCommentRepository commentRepository;

    @Mock
    private AnnouncementReactionRepository reactionRepository;

    @Mock
    private AudienceTargetRepository audienceTargetRepository;

    @Mock
    private ObjectStoragePort objectStorage;

    private AnnouncementServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AnnouncementServiceImpl(announcementRepository, ackRepository);
        service.setReadRepository(readRepository);
        service.setAttachmentRepository(attachmentRepository);
        service.setCommentRepository(commentRepository);
        service.setReactionRepository(reactionRepository);
        service.setAudienceTargetRepository(audienceTargetRepository);
        service.setObjectStorage(objectStorage);
    }

    private AnnouncementActorContext ctx(String departmentId, List<String> permissions) {
        return new AnnouncementActorContext(TENANT, "hr@example.com", "HR", USER, departmentId, permissions);
    }

    private Announcement announcement(String id, String audience, String departmentId, String publishedBy) {
        Announcement announcement = new Announcement();
        announcement.setId(id);
        announcement.setTenantId(TENANT);
        announcement.setTitle("Town hall");
        announcement.setBody("Body");
        announcement.setAudience(audience);
        announcement.setDepartmentId(departmentId);
        announcement.setPriority("NORMAL");
        announcement.setPublishedBy(publishedBy);
        announcement.setPublishedAt(Instant.parse("2026-06-01T10:00:00Z"));
        announcement.setCreatedAt(announcement.getPublishedAt());
        announcement.setUpdatedAt(announcement.getPublishedAt());
        return announcement;
    }

    private AnnouncementAck ack(String announcementId, String userId) {
        AnnouncementAck ack = new AnnouncementAck();
        ack.setTenantId(TENANT);
        ack.setAnnouncementId(announcementId);
        ack.setUserId(userId);
        ack.setCreatedAt(Instant.parse("2026-06-02T10:00:00Z"));
        return ack;
    }

    @Test
    void ackIsIdempotentWhenAckAlreadyExists() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(ackRepository.existsByAnnouncementIdAndUserId("ann-1", USER)).thenReturn(true);
        when(ackRepository.countByAnnouncementId("ann-1")).thenReturn(3L);

        AckResponse response = service.ackAnnouncement(ctx(null, List.of()), "ann-1");

        assertThat(response.ackCount()).isEqualTo(3L);
        verify(ackRepository, never()).save(any());
    }

    @Test
    void ackCreatesRowStampingTenantAndActorUserWhenMissing() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(ackRepository.existsByAnnouncementIdAndUserId("ann-1", USER)).thenReturn(false);
        when(ackRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(ackRepository.countByAnnouncementId("ann-1")).thenReturn(1L);

        AckResponse response = service.ackAnnouncement(ctx(null, List.of()), "ann-1");

        assertThat(response.ackCount()).isEqualTo(1L);
        ArgumentCaptor<AnnouncementAck> captor = ArgumentCaptor.forClass(AnnouncementAck.class);
        verify(ackRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getAnnouncementId()).isEqualTo("ann-1");
        assertThat(captor.getValue().getUserId()).isEqualTo(USER);
        assertThat(captor.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void createAppliesTsDefaultsAndForcesDepartmentNullForAllAudience() {
        when(announcementRepository.save(any())).thenAnswer(invocation -> {
            Announcement saved = invocation.getArgument(0);
            saved.setId("ann-new");
            return saved;
        });

        AnnouncementCreateResponse response = service.createAnnouncement(
                ctx(null, List.of("announcements:write")),
                new CreateAnnouncementRequest(
                        " Town hall ", " All hands ", "ALL", "dept-9", null, null, "2026-12-31"));

        ArgumentCaptor<Announcement> captor = ArgumentCaptor.forClass(Announcement.class);
        verify(announcementRepository).save(captor.capture());
        Announcement saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(TENANT);
        assertThat(saved.getAudience()).isEqualTo("ALL");
        assertThat(saved.getDepartmentId()).isNull();
        assertThat(saved.getPriority()).isEqualTo("NORMAL");
        assertThat(saved.isPinned()).isFalse();
        assertThat(saved.getPublishedBy()).isEqualTo("hr@example.com");
        assertThat(saved.getExpiresAt()).isEqualTo("2026-12-31");
        assertThat(response.announcement().ackCount()).isEqualTo(0L);
        assertThat(response.announcement().ackedByMe()).isFalse();
        assertThat(response.notified()).isEqualTo(0L);
    }

    @Test
    void createDepartmentAudienceWithoutDepartmentIdIsRejected() {
        assertThatThrownBy(() -> service.createAnnouncement(
                        ctx(null, List.of("announcements:write")),
                        new CreateAnnouncementRequest("Hi", "Body", "DEPARTMENT", null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("departmentId is required");
        verify(announcementRepository, never()).save(any());
    }

    @Test
    void listMapsAckCountsAndAckedByMeFromGroupedAcks() {
        Announcement all = announcement("ann-1", "ALL", null, "hr@example.com");
        Announcement dept = announcement("ann-2", "DEPARTMENT", "dept-1", "boss@example.com");
        when(announcementRepository.findVisibleAnnouncements(
                        org.mockito.ArgumentMatchers.eq(TENANT),
                        org.mockito.ArgumentMatchers.eq("dept-1"),
                        org.mockito.ArgumentMatchers.isNull(),
                        org.mockito.ArgumentMatchers.isNull(),
                        org.mockito.ArgumentMatchers.any(java.time.Instant.class),
                        org.mockito.ArgumentMatchers.any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(all, dept), Pageable.ofSize(15), 2));
        when(ackRepository.findByTenantIdAndAnnouncementIdIn(TENANT, List.of("ann-1", "ann-2")))
                .thenReturn(List.of(ack("ann-1", USER), ack("ann-1", "user-x"), ack("ann-2", "user-x")));

        AnnouncementListResponse response = service.listAnnouncements(ctx("dept-1", List.of()), null, null);

        assertThat(response.page()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(15);
        assertThat(response.total()).isEqualTo(2L);
        assertThat(response.rows()).hasSize(2);
        assertThat(response.rows().get(0).ackCount()).isEqualTo(2L);
        assertThat(response.rows().get(0).ackedByMe()).isTrue();
        assertThat(response.rows().get(1).ackCount()).isEqualTo(1L);
        assertThat(response.rows().get(1).ackedByMe()).isFalse();
        assertThat(response.rows().get(1).publishedByName()).isEqualTo("boss@example.com");
    }

    @Test
    void patchByNonAuthorWithoutWritePermissionIsForbidden() {
        Announcement announcement = announcement("ann-1", "ALL", null, "other@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));

        assertThatThrownBy(() -> service.patchAnnouncement(ctx(null, List.of()), "ann-1", new PatchAnnouncementRequest(true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("announcements manager");
        verify(announcementRepository, never()).save(any());
    }

    @Test
    void patchPinByAuthorReturnsAnnouncementWithAckStats() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(announcementRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(ackRepository.countByAnnouncementId("ann-1")).thenReturn(2L);
        when(ackRepository.existsByAnnouncementIdAndUserId("ann-1", USER)).thenReturn(true);

        AnnouncementPatchResponse response =
                service.patchAnnouncement(ctx(null, List.of()), "ann-1", new PatchAnnouncementRequest(true));

        assertThat(response.announcement().pinned()).isTrue();
        assertThat(response.announcement().ackCount()).isEqualTo(2L);
        assertThat(response.announcement().ackedByMe()).isTrue();
        assertThat(announcement.isPinned()).isTrue();
    }

    @Test
    void deleteSoftDeletesAnnouncement() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(announcementRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        DeleteResponse response = service.deleteAnnouncement(ctx(null, List.of()), "ann-1");

        assertThat(response.ok()).isTrue();
        assertThat(announcement.getDeletedAt()).isNotNull();
    }

    // ------------------------------------------------ engagement depth (#117)

    @Test
    void markReadIsIdempotentAndReturnsFreshCount() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(readRepository.existsByAnnouncementIdAndUserId("ann-1", USER)).thenReturn(false, true);
        when(readRepository.countByAnnouncementId("ann-1")).thenReturn(4L);

        ReadResponse first = service.markRead(ctx(null, List.of()), "ann-1");
        ReadResponse second = service.markRead(ctx(null, List.of()), "ann-1");

        assertThat(first.readCount()).isEqualTo(4L);
        assertThat(second.readCount()).isEqualTo(4L);
        verify(readRepository, times(1)).save(any());
    }

    @Test
    void ackAlsoRecordsAReadReceipt() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(readRepository.existsByAnnouncementIdAndUserId("ann-1", USER)).thenReturn(false);
        when(ackRepository.existsByAnnouncementIdAndUserId("ann-1", USER)).thenReturn(true);
        when(ackRepository.countByAnnouncementId("ann-1")).thenReturn(1L);

        service.ackAnnouncement(ctx(null, List.of()), "ann-1");

        ArgumentCaptor<AnnouncementRead> captor = ArgumentCaptor.forClass(AnnouncementRead.class);
        verify(readRepository).save(captor.capture());
        assertThat(captor.getValue().getAnnouncementId()).isEqualTo("ann-1");
        assertThat(captor.getValue().getUserId()).isEqualTo(USER);
    }

    @Test
    void customAudienceMatchesActorOrgDimensions() {
        Announcement announcement = announcement("ann-1", "CUSTOM", null, "hr@example.com");
        AudienceTarget locationTarget = new AudienceTarget();
        locationTarget.setTenantId(TENANT);
        locationTarget.setOwnerType(AudienceTarget.OWNER_ANNOUNCEMENT);
        locationTarget.setOwnerId("ann-1");
        locationTarget.setTargetType(AudienceTarget.TYPE_LOCATION);
        locationTarget.setTargetId("loc-1");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(audienceTargetRepository.findByTenantIdAndOwnerTypeAndOwnerIdOrderByCreatedAtAsc(
                TENANT, AudienceTarget.OWNER_ANNOUNCEMENT, "ann-1")).thenReturn(List.of(locationTarget));
        when(readRepository.existsByAnnouncementIdAndUserId("ann-1", USER)).thenReturn(true);
        when(readRepository.countByAnnouncementId("ann-1")).thenReturn(1L);

        AnnouncementActorContext matching = new AnnouncementActorContext(
                TENANT, "hr@example.com", "HR", USER, null, List.of(), "loc-1", null);
        assertThat(service.markRead(matching, "ann-1").readCount()).isEqualTo(1L);

        AnnouncementActorContext other = new AnnouncementActorContext(
                TENANT, "hr@example.com", "HR", USER, null, List.of(), "loc-2", null);
        assertThatThrownBy(() -> service.markRead(other, "ann-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not visible");
    }

    @Test
    void createCustomAudienceWithoutTargetsIsRejected() {
        assertThatThrownBy(() -> service.createAnnouncement(
                        ctx(null, List.of("announcements:write")),
                        new CreateAnnouncementRequest(
                                "Hi", "Body", "CUSTOM", null, null, null, null, null, List.of())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("audience target");
        verify(announcementRepository, never()).save(any());
    }

    @Test
    void createStoresCustomAudienceTargetsAndSchedule() {
        when(announcementRepository.save(any())).thenAnswer(invocation -> {
            Announcement saved = invocation.getArgument(0);
            saved.setId("ann-new");
            return saved;
        });
        java.time.Instant scheduled = java.time.Instant.now().plusSeconds(3600);

        AnnouncementCreateResponse response = service.createAnnouncement(
                ctx(null, List.of("announcements:write")),
                new CreateAnnouncementRequest(
                        " Town hall ", " All hands ", "CUSTOM", null, "HIGH", false, null,
                        scheduled, List.of(new AudienceTargetInput("LOCATION", "loc-1"))));

        assertThat(response.announcement().scheduledAt()).isEqualTo(scheduled);
        verify(audienceTargetRepository).saveAll(any());
        // Scheduled announcements do not fan out yet.
        assertThat(response.notified()).isZero();
    }

    @Test
    void createRejectsPastSchedule() {
        assertThatThrownBy(() -> service.createAnnouncement(
                        ctx(null, List.of("announcements:write")),
                        new CreateAnnouncementRequest(
                                "Hi", "Body", "ALL", null, null, null, null,
                                java.time.Instant.now().minusSeconds(60), null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("future");
    }

    @Test
    void attachmentUploadStoresBytesAndMetadata() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(objectStorage.generateKey(TENANT, "policy.pdf")).thenReturn("tenant/policy.pdf");
        when(attachmentRepository.save(any())).thenAnswer(invocation -> {
            AnnouncementAttachment saved = invocation.getArgument(0);
            saved.setId("att-1");
            return saved;
        });

        AnnouncementAttachmentDTO dto = service.addAttachment(
                ctx(null, List.of()), "ann-1", "policy.pdf", "application/pdf", new byte[] {1, 2, 3});

        assertThat(dto.id()).isEqualTo("att-1");
        assertThat(dto.fileName()).isEqualTo("policy.pdf");
        assertThat(dto.sizeBytes()).isEqualTo(3);
        verify(objectStorage).put(
                org.mockito.ArgumentMatchers.eq("tenant/policy.pdf"),
                org.mockito.AdditionalMatchers.aryEq(new byte[] {1, 2, 3}),
                org.mockito.ArgumentMatchers.eq("application/pdf"));
    }

    @Test
    void attachmentUploadRejectsOversizedContent() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));

        assertThatThrownBy(() -> service.addAttachment(
                        ctx(null, List.of()), "ann-1", "big.bin", "application/octet-stream",
                        new byte[5 * 1024 * 1024 + 1]))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("5 MB");
        verify(objectStorage, never()).put(any(), any(), any());
    }

    @Test
    void hiddenCommentIsExcludedForMembersButVisibleToManagers() {
        Announcement announcement = announcement("ann-1", "ALL", null, "boss@example.com");
        AnnouncementComment comment = new AnnouncementComment();
        comment.setId("c-1");
        comment.setTenantId(TENANT);
        comment.setAnnouncementId("ann-1");
        comment.setAuthorEmail("someone@example.com");
        comment.setBody("Nice");
        comment.setHidden(true);
        comment.setCreatedAt(java.time.Instant.now());
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(commentRepository.findByTenantIdAndAnnouncementIdOrderByCreatedAtAsc(TENANT, "ann-1"))
                .thenReturn(List.of(comment));

        assertThat(service.listComments(ctx(null, List.of()), "ann-1").comments()).isEmpty();
        assertThat(service.listComments(
                ctx(null, List.of("announcements:write")), "ann-1").comments()).hasSize(1);
    }

    @Test
    void moderationWithoutAuthorOrWritePermissionIsForbidden() {
        Announcement announcement = announcement("ann-1", "ALL", null, "boss@example.com");
        AnnouncementComment comment = new AnnouncementComment();
        comment.setId("c-1");
        comment.setTenantId(TENANT);
        comment.setAnnouncementId("ann-1");
        comment.setAuthorEmail("someone@example.com");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(commentRepository.findByIdAndTenantIdAndAnnouncementId("c-1", TENANT, "ann-1"))
                .thenReturn(Optional.of(comment));

        assertThatThrownBy(() -> service.moderateComment(
                        ctx(null, List.of()), "ann-1", "c-1", new ModerateCommentRequest(true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("moderate");
        verify(commentRepository, never()).save(any());
    }

    @Test
    void reactionToggleAddsThenRemoves() {
        Announcement announcement = announcement("ann-1", "ALL", null, "hr@example.com");
        AnnouncementReaction reaction = new AnnouncementReaction();
        reaction.setTenantId(TENANT);
        reaction.setAnnouncementId("ann-1");
        reaction.setUserId(USER);
        reaction.setEmoji("\uD83D\uDC4D");
        when(announcementRepository.findByIdAndTenantIdAndDeletedAtIsNull("ann-1", TENANT))
                .thenReturn(Optional.of(announcement));
        when(reactionRepository.findByAnnouncementIdAndUserIdAndEmoji("ann-1", USER, "\uD83D\uDC4D"))
                .thenReturn(Optional.empty(), Optional.of(reaction));
        when(reactionRepository.findByTenantIdAndAnnouncementId(TENANT, "ann-1"))
                .thenReturn(List.of(reaction), List.of());

        ReactionSummaryResponse added = service.toggleReaction(
                ctx(null, List.of()), "ann-1", new ToggleReactionRequest("\uD83D\uDC4D"));
        ReactionSummaryResponse removed = service.toggleReaction(
                ctx(null, List.of()), "ann-1", new ToggleReactionRequest("\uD83D\uDC4D"));

        assertThat(added.reactions()).hasSize(1);
        assertThat(added.reactions().get(0).count()).isEqualTo(1L);
        assertThat(added.reactions().get(0).reactedByMe()).isTrue();
        assertThat(removed.reactions()).isEmpty();
        verify(reactionRepository).save(any());
        verify(reactionRepository).delete(reaction);
    }
}
