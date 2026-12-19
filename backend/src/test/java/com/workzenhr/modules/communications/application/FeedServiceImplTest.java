package com.workzenhr.modules.communications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.communications.domain.EngagementSetting;
import com.workzenhr.modules.communications.domain.FeedPost;
import com.workzenhr.modules.communications.domain.FeedPostReaction;
import com.workzenhr.modules.communications.infrastructure.EngagementSettingRepository;
import com.workzenhr.modules.communications.infrastructure.FeedPostReactionRepository;
import com.workzenhr.modules.communications.infrastructure.FeedPostRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

class FeedServiceImplTest {

    private static final String TENANT = "tenant-1";

    private FeedPostRepository postRepository;
    private FeedPostReactionRepository reactionRepository;
    private EngagementSettingRepository settingRepository;
    private AnnouncementService announcementService;
    private EmployeeDirectoryPort directory;
    private FeedServiceImpl service;

    @BeforeEach
    void setUp() {
        postRepository = mock(FeedPostRepository.class);
        reactionRepository = mock(FeedPostReactionRepository.class);
        settingRepository = mock(EngagementSettingRepository.class);
        announcementService = mock(AnnouncementService.class);
        directory = mock(EmployeeDirectoryPort.class);
        service = new FeedServiceImpl(postRepository, reactionRepository, settingRepository, announcementService);
        service.setEmployeeDirectory(directory);
        when(postRepository.save(any(FeedPost.class))).thenAnswer(inv -> {
            FeedPost post = inv.getArgument(0);
            if (post.getId() == null) post.setId("post-1");
            return post;
        });
    }

    private static FeedActorContext actor(String email, String userId, String employeeId, List<String> perms) {
        return new FeedActorContext(TENANT, email, "EMPLOYEE", userId, employeeId,
                "dept-1", "loc-1", "desig-1", perms);
    }

    private static FeedPost post(String id, String email, String employeeId, String body) {
        FeedPost post = new FeedPost();
        post.setId(id);
        post.setTenantId(TENANT);
        post.setAuthorEmail(email);
        post.setAuthorUserId("user-1");
        post.setAuthorEmployeeId(employeeId);
        post.setBody(body);
        post.setCreatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        post.setUpdatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        return post;
    }

    @Test
    void getFeedComposesPostsReactionsPinnedAnnouncementsAndGreetings() {
        FeedPost row = post("p1", "ada@acme.test", "emp-1", "Hello team");
        when(postRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));
        FeedPostReaction reaction = new FeedPostReaction();
        reaction.setPostId("p1");
        reaction.setUserId("user-1");
        reaction.setEmoji("👍");
        when(reactionRepository.findByTenantIdAndPostIdIn(TENANT, List.of("p1"))).thenReturn(List.of(reaction));
        when(directory.summariesById(eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", new EmployeeDirectoryPort.EmployeeSummary("emp-1", "Ada Lovelace", "E1")));
        when(directory.upcomingGreetings(eq(TENANT), any(LocalDate.class), eq(14)))
                .thenReturn(List.of(new EmployeeDirectoryPort.EmployeeGreeting(
                        "emp-2", "Grace Hopper", "BIRTHDAY", "2026-12-19", 30, true)));
        AnnouncementDTO pinned = new AnnouncementDTO("a1", "Holiday", "Closed tomorrow", "ALL", null,
                "HIGH", true, "hr@acme.test", "hr@acme.test", Instant.now(), null, 0, false,
                null, 0, false, List.of(), 0, List.of(), List.of());
        AnnouncementDTO regular = new AnnouncementDTO("a2", "News", "Body", "ALL", null,
                "NORMAL", false, "hr@acme.test", "hr@acme.test", Instant.now(), null, 0, false,
                null, 0, false, List.of(), 0, List.of(), List.of());
        when(announcementService.listAnnouncements(any(), eq(1), eq(15)))
                .thenReturn(new AnnouncementListResponse(List.of(pinned, regular), 2, 1, 15));
        when(settingRepository.findById(TENANT)).thenReturn(Optional.of(new EngagementSetting(TENANT, true, Instant.now())));

        FeedResponse response = service.getFeed(actor("ada@acme.test", "user-1", "emp-1",
                List.of("announcements:read")), 1, 20);

        assertThat(response.posts()).hasSize(1);
        assertThat(response.posts().get(0).authorName()).isEqualTo("Ada Lovelace");
        assertThat(response.posts().get(0).reactions()).hasSize(1);
        assertThat(response.posts().get(0).reactions().get(0).reactedByMe()).isTrue();
        assertThat(response.pinnedAnnouncements()).extracting(AnnouncementDTO::id).containsExactly("a1");
        assertThat(response.greetingsEnabled()).isTrue();
        assertThat(response.greetings()).hasSize(1);
        assertThat(response.greetings().get(0).today()).isTrue();
        assertThat(response.total()).isEqualTo(1);
    }

    @Test
    void getFeedHidesGreetingsWhenDisabled() {
        when(postRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
        when(settingRepository.findById(TENANT)).thenReturn(Optional.of(new EngagementSetting(TENANT, false, Instant.now())));

        FeedResponse response = service.getFeed(actor("ada@acme.test", "user-1", "emp-1",
                List.of("announcements:read")), 1, 20);

        assertThat(response.greetingsEnabled()).isFalse();
        assertThat(response.greetings()).isEmpty();
        verify(directory, never()).upcomingGreetings(anyString(), any(LocalDate.class), any(Integer.class));
    }

    @Test
    void createPostValidatesBodyAndStoresTenantAuthor() {
        FeedPostDTO dto = service.createPost(actor("ada@acme.test", "user-1", "emp-1",
                List.of("announcements:read")), new CreateFeedPostRequest("  Great work this week  "));

        assertThat(dto.body()).isEqualTo("Great work this week");
        assertThat(dto.authorEmail()).isEqualTo("ada@acme.test");
        verify(postRepository).save(any(FeedPost.class));
    }

    @Test
    void createPostRejectsBlankBody() {
        assertThatThrownBy(() -> service.createPost(actor("ada@acme.test", "user-1", "emp-1",
                List.of("announcements:read")), new CreateFeedPostRequest("   ")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
        verify(postRepository, never()).save(any());
    }

    @Test
    void toggleReactionCreatesAndRemovesReaction() {
        FeedPost row = post("p1", "ada@acme.test", "emp-1", "Hello");
        when(postRepository.findByIdAndTenantIdAndDeletedAtIsNull("p1", TENANT)).thenReturn(Optional.of(row));
        when(reactionRepository.findByPostIdAndUserIdAndEmoji("p1", "user-1", "🎉")).thenReturn(Optional.empty());
        FeedPostReaction created = new FeedPostReaction();
        created.setPostId("p1");
        created.setUserId("user-1");
        created.setEmoji("🎉");
        when(reactionRepository.findByTenantIdAndPostId(TENANT, "p1")).thenReturn(List.of(created));

        FeedPostDTO toggled = service.toggleReaction(actor("ada@acme.test", "user-1", "emp-1", List.of()),
                "p1", new ToggleReactionRequest("🎉"));

        verify(reactionRepository).save(any(FeedPostReaction.class));
        assertThat(toggled.reactions()).hasSize(1);
        assertThat(toggled.reactions().get(0).reactedByMe()).isTrue();

        when(reactionRepository.findByPostIdAndUserIdAndEmoji("p1", "user-1", "🎉"))
                .thenReturn(Optional.of(created));
        when(reactionRepository.findByTenantIdAndPostId(TENANT, "p1")).thenReturn(List.of());
        FeedPostDTO removed = service.toggleReaction(actor("ada@acme.test", "user-1", "emp-1", List.of()),
                "p1", new ToggleReactionRequest("🎉"));
        verify(reactionRepository).delete(created);
        assertThat(removed.reactions()).isEmpty();
    }

    @Test
    void toggleReactionRejectsUnsupportedEmoji() {
        FeedPost row = post("p1", "ada@acme.test", "emp-1", "Hello");
        when(postRepository.findByIdAndTenantIdAndDeletedAtIsNull("p1", TENANT)).thenReturn(Optional.of(row));

        assertThatThrownBy(() -> service.toggleReaction(actor("ada@acme.test", "user-1", "emp-1",
                List.of()), "p1", new ToggleReactionRequest("🔥")))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.status()).isEqualTo(400));
    }

    @Test
    void deletePostAllowsAuthorAndModeratorOnly() {
        FeedPost row = post("p1", "ada@acme.test", "emp-1", "Hello");
        when(postRepository.findByIdAndTenantIdAndDeletedAtIsNull("p1", TENANT)).thenReturn(Optional.of(row));

        assertThatThrownBy(() -> service.deletePost(actor("other@acme.test", "user-2", "emp-2",
                List.of("announcements:read")), "p1"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(403);
                    assertThat(error.errorCode()).isEqualTo("FORBIDDEN");
                });

        assertThat(service.deletePost(actor("mod@acme.test", "user-3", "emp-3",
                List.of("announcements:write")), "p1").ok()).isTrue();
        assertThat(row.getDeletedAt()).isNotNull();
    }

    @Test
    void updateSettingsRequiresWriteAndPersistsChoice() {
        when(settingRepository.findById(TENANT)).thenReturn(Optional.empty());
        when(settingRepository.save(any(EngagementSetting.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service.updateSettings(actor("ada@acme.test", "user-1", "emp-1",
                List.of("announcements:read")), new UpdateFeedSettingsRequest(false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.status()).isEqualTo(403));

        FeedSettingsResponse response = service.updateSettings(actor("hr@acme.test", "user-1", "emp-1",
                List.of("announcements:write")), new UpdateFeedSettingsRequest(false));
        assertThat(response.greetingsEnabled()).isFalse();
        verify(settingRepository).save(any(EngagementSetting.class));
    }
}
