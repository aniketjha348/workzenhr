package com.workzenhr.modules.communications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.communications.domain.AudienceTarget;
import com.workzenhr.modules.communications.domain.Poll;
import com.workzenhr.modules.communications.domain.PollOption;
import com.workzenhr.modules.communications.domain.PollVote;
import com.workzenhr.modules.communications.infrastructure.AudienceTargetRepository;
import com.workzenhr.modules.communications.infrastructure.PollOptionRepository;
import com.workzenhr.modules.communications.infrastructure.PollRepository;
import com.workzenhr.modules.communications.infrastructure.PollVoteRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

/**
 * Poll rules mirror TS exactly: the vote is an upsert on (pollId, userId) —
 * re-voting CHANGES the existing vote and never creates a second row (the
 * duplicate-row creation is what is rejected) — voting on a closed or
 * elapsed poll is a 409, and create enforces the TS 30-day closesAt window.
 */
@ExtendWith(MockitoExtension.class)
class PollServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String USER = "user-1";

    @Mock
    private PollRepository pollRepository;

    @Mock
    private PollOptionRepository optionRepository;

    @Mock
    private PollVoteRepository voteRepository;

    @Mock
    private AudienceTargetRepository audienceTargetRepository;

    private PollServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PollServiceImpl(pollRepository, optionRepository, voteRepository);
        service.setAudienceTargetRepository(audienceTargetRepository);
    }

    private PollActorContext ctx() {
        return new PollActorContext(TENANT, "hr@example.com", "HR", USER, "dept-1");
    }

    private Poll poll(String id, String status, String audience, String departmentId, Instant closesAt) {
        Poll poll = new Poll();
        poll.setId(id);
        poll.setTenantId(TENANT);
        poll.setQuestion("Best day?");
        poll.setStatus(status);
        poll.setAudience(audience);
        poll.setDepartmentId(departmentId);
        poll.setCreatedByEmail("hr@example.com");
        poll.setClosesAt(closesAt);
        poll.setCreatedAt(Instant.parse("2026-06-01T10:00:00Z"));
        poll.setUpdatedAt(poll.getCreatedAt());
        return poll;
    }

    private PollOption option(String id, String pollId, String label, int position) {
        PollOption option = new PollOption();
        option.setId(id);
        option.setTenantId(TENANT);
        option.setPollId(pollId);
        option.setLabel(label);
        option.setPosition(position);
        return option;
    }

    private PollVote vote(String id, String pollId, String optionId, String userId) {
        PollVote vote = new PollVote();
        vote.setId(id);
        vote.setTenantId(TENANT);
        vote.setPollId(pollId);
        vote.setOptionId(optionId);
        vote.setUserId(userId);
        vote.setCreatedAt(Instant.parse("2026-06-02T10:00:00Z"));
        return vote;
    }

    @Test
    void voteCreatesFirstVoteAndReturnsLiveCounts() {
        Poll poll = poll("poll-1", "OPEN", "ALL", null, null);
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));
        when(optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(TENANT, "poll-1"))
                .thenReturn(List.of(option("opt-1", "poll-1", "Yes", 0), option("opt-2", "poll-1", "No", 1)));
        when(voteRepository.findByPollIdAndUserId("poll-1", USER)).thenReturn(Optional.empty());
        when(voteRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(voteRepository.countVotesByOptionForPoll(TENANT, "poll-1"))
                .thenReturn(List.<Object[]>of(new Object[] {"opt-1", 1L}));

        PollResponse response = service.votePoll(ctx(), "poll-1", new VotePollRequest("opt-1"));

        assertThat(response.poll().myVoteOptionId()).isEqualTo("opt-1");
        assertThat(response.poll().totalVotes()).isEqualTo(1L);
        assertThat(response.poll().options().get(0).votes()).isEqualTo(1L);
        assertThat(response.poll().options().get(1).votes()).isEqualTo(0L);
        ArgumentCaptor<PollVote> captor = ArgumentCaptor.forClass(PollVote.class);
        verify(voteRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getPollId()).isEqualTo("poll-1");
        assertThat(captor.getValue().getOptionId()).isEqualTo("opt-1");
        assertThat(captor.getValue().getUserId()).isEqualTo(USER);
    }

    @Test
    void reVoteChangesExistingVoteAndNeverCreatesSecondRow() {
        Poll poll = poll("poll-1", "OPEN", "ALL", null, null);
        PollVote existing = vote("vote-1", "poll-1", "opt-1", USER);
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));
        when(optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(TENANT, "poll-1"))
                .thenReturn(List.of(option("opt-1", "poll-1", "Yes", 0), option("opt-2", "poll-1", "No", 1)));
        when(voteRepository.findByPollIdAndUserId("poll-1", USER)).thenReturn(Optional.of(existing));
        when(voteRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(voteRepository.countVotesByOptionForPoll(TENANT, "poll-1"))
                .thenReturn(List.<Object[]>of(new Object[] {"opt-2", 1L}));

        PollResponse response = service.votePoll(ctx(), "poll-1", new VotePollRequest("opt-2"));

        // TS upsert: the same row is updated, so the user still counts once.
        assertThat(existing.getId()).isEqualTo("vote-1");
        assertThat(existing.getOptionId()).isEqualTo("opt-2");
        assertThat(response.poll().myVoteOptionId()).isEqualTo("opt-2");
        assertThat(response.poll().totalVotes()).isEqualTo(1L);
        assertThat(response.poll().options().get(0).votes()).isEqualTo(0L);
        assertThat(response.poll().options().get(1).votes()).isEqualTo(1L);
        verify(voteRepository, times(1)).save(any());
    }

    @Test
    void voteOnExpiredPollIsRejected() {
        Poll poll = poll("poll-1", "OPEN", "ALL", null, Instant.now().minus(1, ChronoUnit.DAYS));
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));

        assertThatThrownBy(() -> service.votePoll(ctx(), "poll-1", new VotePollRequest("opt-1")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Voting on this poll has ended.");
        verify(voteRepository, never()).save(any());
    }

    @Test
    void voteOnClosedPollIsRejected() {
        Poll poll = poll("poll-1", "CLOSED", "ALL", null, null);
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));

        assertThatThrownBy(() -> service.votePoll(ctx(), "poll-1", new VotePollRequest("opt-1")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("This poll is closed.");
        verify(voteRepository, never()).save(any());
    }

    @Test
    void voteWithOptionFromAnotherPollIsRejected() {
        Poll poll = poll("poll-1", "OPEN", "ALL", null, null);
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));
        when(optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(TENANT, "poll-1"))
                .thenReturn(List.of(option("opt-1", "poll-1", "Yes", 0)));

        assertThatThrownBy(() -> service.votePoll(ctx(), "poll-1", new VotePollRequest("opt-9")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("does not belong to this poll");
        verify(voteRepository, never()).save(any());
    }

    @Test
    void createRejectsClosesAtBeyondThirtyDays() {
        Instant closesAt = Instant.now().plus(31, ChronoUnit.DAYS);

        assertThatThrownBy(() -> service.createPoll(
                        ctx(),
                        new CreatePollRequest("Best day?", null, List.of("Yes", "No"), "ALL", null, null, closesAt)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("within the next 30 days");
        verify(pollRepository, never()).save(any());
    }

    @Test
    void createSavesPollAndOptionsWithPositionsAndDefaults() {
        Instant closesAt = Instant.now().plus(7, ChronoUnit.DAYS);
        when(pollRepository.save(any())).thenAnswer(invocation -> {
            Poll saved = invocation.getArgument(0);
            saved.setId("poll-1");
            return saved;
        });
        when(optionRepository.saveAll(any())).thenAnswer(invocation -> {
            List<PollOption> options = new java.util.ArrayList<>();
            invocation.getArgument(0, Iterable.class).forEach(o -> options.add((PollOption) o));
            options.forEach(option -> option.setId("opt-" + option.getPosition()));
            return options;
        });

        PollResponse response = service.createPoll(
                ctx(),
                new CreatePollRequest("Best day?", " Pick one ", List.of(" Yes ", "No"), null, "dept-9", null, closesAt));

        assertThat(response.poll().id()).isEqualTo("poll-1");
        assertThat(response.poll().status()).isEqualTo("OPEN");
        assertThat(response.poll().audience()).isEqualTo("ALL");
        assertThat(response.poll().departmentId()).isNull();
        assertThat(response.poll().anonymous()).isFalse();
        assertThat(response.poll().closesAt()).isEqualTo(closesAt);
        assertThat(response.poll().options()).extracting(PollOptionDTO::label).containsExactly("Yes", "No");
        assertThat(response.poll().totalVotes()).isEqualTo(0L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Iterable<PollOption>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(optionRepository).saveAll(captor.capture());
        List<PollOption> savedOptions = new java.util.ArrayList<>();
        captor.getValue().forEach(savedOptions::add);
        assertThat(savedOptions).extracting(PollOption::getPosition).containsExactly(0, 1);
        assertThat(savedOptions).extracting(PollOption::getPollId).containsExactly("poll-1", "poll-1");
    }

    @Test
    void patchReopenClearsElapsedClosesAt() {
        Poll poll = poll("poll-1", "CLOSED", "ALL", null, Instant.now().minus(1, ChronoUnit.DAYS));
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));
        when(pollRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(voteRepository.countVotesByOptionForPoll(TENANT, "poll-1")).thenReturn(List.of());
        when(voteRepository.findByPollIdAndUserId("poll-1", USER)).thenReturn(Optional.empty());
        when(optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(TENANT, "poll-1"))
                .thenReturn(List.of(option("opt-1", "poll-1", "Yes", 0), option("opt-2", "poll-1", "No", 1)));

        PollResponse response = service.patchPoll(ctx(), "poll-1", new PatchPollRequest("reopen"));

        assertThat(response.poll().status()).isEqualTo("OPEN");
        assertThat(response.poll().closesAt()).isNull();
    }

    @Test
    void patchCloseOnAlreadyClosedPollIsRejected() {
        Poll poll = poll("poll-1", "CLOSED", "ALL", null, null);
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));

        assertThatThrownBy(() -> service.patchPoll(ctx(), "poll-1", new PatchPollRequest("close")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already closed");
        verify(pollRepository, never()).save(any());
    }

    @Test
    void listPollsAggregatesCountsAndMyVoteAcrossVisiblePolls() {
        Poll all = poll("poll-1", "OPEN", "ALL", null, null);
        Poll dept = poll("poll-2", "OPEN", "DEPARTMENT", "dept-1", null);
        when(pollRepository.findVisiblePolls(
                        eq(TENANT), eq("dept-1"), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(List.of(all, dept));
        when(voteRepository.countVotesByOptionForPolls(TENANT, List.of("poll-1", "poll-2")))
                .thenReturn(List.<Object[]>of(new Object[] {"opt-1", 2L}, new Object[] {"opt-a", 1L}));
        when(voteRepository.findByPollIdInAndUserId(List.of("poll-1", "poll-2"), USER))
                .thenReturn(List.of(vote("vote-9", "poll-2", "opt-a", USER)));
        when(optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(TENANT, "poll-1"))
                .thenReturn(List.of(option("opt-1", "poll-1", "Yes", 0), option("opt-2", "poll-1", "No", 1)));
        when(optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(TENANT, "poll-2"))
                .thenReturn(List.of(option("opt-a", "poll-2", "A", 0), option("opt-b", "poll-2", "B", 1)));

        PollListResponse response = service.listPolls(ctx());

        assertThat(response.polls()).hasSize(2);
        assertThat(response.polls().get(0).totalVotes()).isEqualTo(2L);
        assertThat(response.polls().get(0).myVoteOptionId()).isNull();
        assertThat(response.polls().get(1).totalVotes()).isEqualTo(1L);
        assertThat(response.polls().get(1).myVoteOptionId()).isEqualTo("opt-a");
    }

    @Test
    void getPollInAnotherTenantIsNotFound() {
        PollActorContext otherTenantCtx =
                new PollActorContext("tenant-2", "hr@example.com", "HR", USER, "dept-1");
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", "tenant-2"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getPoll(otherTenantCtx, "poll-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Poll not found");
    }

    @Test
    void deleteSoftDeletesPoll() {
        Poll poll = poll("poll-1", "OPEN", "ALL", null, null);
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));
        when(pollRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        DeleteResponse response = service.deletePoll(ctx(), "poll-1");

        assertThat(response.ok()).isTrue();
        assertThat(poll.getDeletedAt()).isNotNull();
    }

    @Test
    void customAudienceVoteMatchesActorLocation() {
        Poll poll = poll("poll-1", "OPEN", "CUSTOM", null, null);
        when(pollRepository.findByIdAndTenantIdAndDeletedAtIsNull("poll-1", TENANT))
                .thenReturn(Optional.of(poll));
        AudienceTarget target = new AudienceTarget();
        target.setTenantId(TENANT);
        target.setOwnerType(AudienceTarget.OWNER_POLL);
        target.setOwnerId("poll-1");
        target.setTargetType(AudienceTarget.TYPE_LOCATION);
        target.setTargetId("loc-1");
        when(audienceTargetRepository.findByTenantIdAndOwnerTypeAndOwnerIdOrderByCreatedAtAsc(
                TENANT, AudienceTarget.OWNER_POLL, "poll-1")).thenReturn(List.of(target));
        when(optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(TENANT, "poll-1"))
                .thenReturn(List.of(option("opt-1", "poll-1", "Yes", 0)));
        when(voteRepository.findByPollIdAndUserId("poll-1", USER)).thenReturn(Optional.empty());
        when(voteRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(voteRepository.countVotesByOptionForPoll(TENANT, "poll-1"))
                .thenReturn(List.<Object[]>of(new Object[] {"opt-1", 1L}));

        PollActorContext matching =
                new PollActorContext(TENANT, "hr@example.com", "HR", USER, null, "loc-1", null);
        assertThat(service.votePoll(matching, "poll-1", new VotePollRequest("opt-1"))
                .poll().myVoteOptionId()).isEqualTo("opt-1");

        PollActorContext other =
                new PollActorContext(TENANT, "hr@example.com", "HR", USER, null, "loc-2", null);
        assertThatThrownBy(() -> service.votePoll(other, "poll-1", new VotePollRequest("opt-1")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not visible");
    }
}
