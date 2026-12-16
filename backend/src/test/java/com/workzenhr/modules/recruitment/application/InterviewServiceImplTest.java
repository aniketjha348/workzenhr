package com.workzenhr.modules.recruitment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.Interview;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.InterviewRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.platform.tenant.PermissionNotification;
import com.workzenhr.platform.tenant.PermissionNotificationPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InterviewServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private InterviewRepository interviewRepository;

    @Mock
    private CandidateRepository candidateRepository;

    @Mock
    private JobOpeningRepository jobRepository;

    @Mock
    private PermissionNotificationPort permissionNotificationPort;

    private InterviewServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new InterviewServiceImpl(
                interviewRepository,
                candidateRepository,
                jobRepository,
                permissionNotificationPort,
                Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    private InterviewActorContext ctx() {
        return new InterviewActorContext(TENANT, "hr@example.com", "HR", "user-1");
    }

    private Candidate candidate(String stage) {
        Candidate candidate = new Candidate();
        candidate.setId("cand-1");
        candidate.setTenantId(TENANT);
        candidate.setJobOpeningId("job-1");
        candidate.setName("Asha Rao");
        candidate.setStage(stage);
        candidate.setAppliedAt(NOW);
        candidate.setUpdatedAt(NOW);
        return candidate;
    }

    private JobOpening job() {
        JobOpening job = new JobOpening();
        job.setId("job-1");
        job.setTenantId(TENANT);
        job.setTitle("Backend Engineer");
        job.setStatus("OPEN");
        job.setPostedAt(NOW);
        return job;
    }

    @Test
    void createDefaultsOutcomeToPending() {
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate("INTERVIEW")));
        when(interviewRepository.save(any())).thenAnswer(inv -> {
            Interview saved = inv.getArgument(0);
            saved.setId("int-1");
            return saved;
        });
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job()));

        InterviewDTO dto = service.createInterview(
                ctx(),
                new InterviewCreateRequest(
                        "cand-1", "Technical Round 1", "2026-06-16T10:00:00Z", "VIDEO", "Sam", null));

        assertThat(dto.id()).isEqualTo("int-1");
        assertThat(dto.outcome()).isEqualTo("PENDING");
        assertThat(dto.candidateName()).isEqualTo("Asha Rao");
        assertThat(dto.jobTitle()).isEqualTo("Backend Engineer");
        assertThat(dto.scheduledAt()).isEqualTo("2026-06-16T10:00:00Z");
    }

    @Test
    void createRejectsPastScheduledAt() {
        assertThatThrownBy(() -> service.createInterview(
                        ctx(),
                        new InterviewCreateRequest(
                                "cand-1", "Technical", "2026-06-14T10:00:00Z", "VIDEO", "Sam", null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex).hasMessageContaining("in the future");
                });
        verify(interviewRepository, never()).save(any());
    }

    @Test
    void createRejectsHiredCandidate() {
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate("HIRED")));

        assertThatThrownBy(() -> service.createInterview(
                        ctx(),
                        new InterviewCreateRequest(
                                "cand-1", "Technical", "2026-06-16T10:00:00Z", "VIDEO", "Sam", null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex).hasMessageContaining("HIRED");
                });
        verify(interviewRepository, never()).save(any());
    }

    @Test
    void patchUpdatesOutcomeFeedbackAndRating() {
        Interview interview = new Interview();
        interview.setId("int-1");
        interview.setTenantId(TENANT);
        interview.setCandidateId("cand-1");
        interview.setRound("Technical Round 1");
        interview.setScheduledAt(Instant.parse("2026-06-16T10:00:00Z"));
        interview.setMode("VIDEO");
        interview.setInterviewer("Sam");
        interview.setOutcome("PENDING");
        when(interviewRepository.findByIdAndTenantId("int-1", TENANT))
                .thenReturn(Optional.of(interview));
        when(interviewRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate("INTERVIEW")));
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job()));

        InterviewDTO dto = service.patchInterview(
                ctx(), "int-1", new InterviewPatchRequest("Strong", 5, "ADVANCED"));

        assertThat(dto.outcome()).isEqualTo("ADVANCED");
        assertThat(dto.feedback()).isEqualTo("Strong");
        assertThat(dto.rating()).isEqualTo(5);
    }

    @Test
    void createNotifiesRecruitmentWriteHoldersExcludingTheScheduler() {
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate("INTERVIEW")));
        when(interviewRepository.save(any())).thenAnswer(inv -> {
            Interview saved = inv.getArgument(0);
            saved.setId("int-1");
            return saved;
        });
        when(jobRepository.findByIdAndTenantId("job-1", TENANT)).thenReturn(Optional.of(job()));

        service.createInterview(ctx(),
                new InterviewCreateRequest("cand-1", "Technical", "2026-06-16T10:00:00Z", "VIDEO", "Sam", null));

        org.mockito.ArgumentCaptor<PermissionNotification> captor =
                org.mockito.ArgumentCaptor.forClass(PermissionNotification.class);
        verify(permissionNotificationPort).notifyPermissionHolders(captor.capture());
        assertThat(captor.getValue().tenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().permission()).isEqualTo("recruitment:write");
        assertThat(captor.getValue().kind()).isEqualTo("RECRUITMENT");
        assertThat(captor.getValue().excludeUserId()).isEqualTo("user-1");
        assertThat(captor.getValue().body()).contains("Asha Rao");
    }

    @Test
    void aNotificationFailureNeverFailsInterviewCreation() {
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate("INTERVIEW")));
        when(interviewRepository.save(any())).thenAnswer(inv -> {
            Interview saved = inv.getArgument(0);
            saved.setId("int-1");
            return saved;
        });
        when(jobRepository.findByIdAndTenantId("job-1", TENANT)).thenReturn(Optional.of(job()));
        org.mockito.Mockito.doThrow(new IllegalStateException("notify exploded"))
                .when(permissionNotificationPort).notifyPermissionHolders(any());

        InterviewDTO dto = service.createInterview(ctx(),
                new InterviewCreateRequest("cand-1", "Technical", "2026-06-16T10:00:00Z", "VIDEO", "Sam", null));

        assertThat(dto.id()).isEqualTo("int-1");
    }
}
