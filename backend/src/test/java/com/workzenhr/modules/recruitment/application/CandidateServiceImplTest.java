package com.workzenhr.modules.recruitment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CandidateServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private CandidateRepository candidateRepository;

    @Mock
    private JobOpeningRepository jobRepository;

    private CandidateServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CandidateServiceImpl(
                candidateRepository,
                jobRepository,
                Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    private CandidateActorContext ctx() {
        return new CandidateActorContext(TENANT, "hr@example.com", "HR");
    }

    private JobOpening job(String status) {
        JobOpening job = new JobOpening();
        job.setId("job-1");
        job.setTenantId(TENANT);
        job.setTitle("Backend Engineer");
        job.setStatus(status);
        job.setPostedAt(NOW);
        return job;
    }

    private Candidate candidate(String stage) {
        Candidate candidate = new Candidate();
        candidate.setId("cand-1");
        candidate.setTenantId(TENANT);
        candidate.setJobOpeningId("job-1");
        candidate.setName("Asha Rao");
        candidate.setEmail("asha@example.com");
        candidate.setStage(stage);
        candidate.setAppliedAt(NOW);
        candidate.setUpdatedAt(NOW);
        return candidate;
    }

    @Test
    void illegalStageTransitionIsRejected() {
        Candidate candidate = candidate("APPLIED");
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> service.patchCandidate(
                        ctx(),
                        "cand-1",
                        new CandidatePatchRequest("HIRED", null, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo(ErrorCodes.CONFLICT);
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex).hasMessageContaining("cannot move from APPLIED to HIRED");
                });
        verify(candidateRepository, never()).save(any());
    }

    @Test
    void duplicateCandidateEmailPerJobIsRejected() {
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job("OPEN")));
        when(candidateRepository.existsByTenantIdAndJobOpeningIdAndEmail(
                        TENANT, "job-1", "asha@example.com"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.createCandidate(
                        ctx(),
                        new CandidateCreateRequest(
                                "job-1", "Asha Rao", "ASHA@example.com", null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex).hasMessageContaining("already in the pipeline");
                });
        verify(candidateRepository, never()).save(any());
    }

    @Test
    void hireTransitionSetsHiredAt() {
        Candidate candidate = candidate("OFFER");
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job("OPEN")));

        CandidatePatchResponseDTO response = service.patchCandidate(
                ctx(), "cand-1", new CandidatePatchRequest("HIRED", null, null, null, null));

        assertThat(candidate.getHiredAt()).isEqualTo(NOW);
        assertThat(response.candidate().stage()).isEqualTo("HIRED");
        assertThat(response.candidate().jobTitle()).isEqualTo("Backend Engineer");
        assertThat(response.employeeId()).isNull();
    }

    @Test
    void createCandidateLowercasesEmailAndStartsApplied() {
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job("OPEN")));
        when(candidateRepository.existsByTenantIdAndJobOpeningIdAndEmail(
                        TENANT, "job-1", "asha@example.com"))
                .thenReturn(false);
        when(candidateRepository.save(any())).thenAnswer(inv -> {
            Candidate saved = inv.getArgument(0);
            saved.setId("cand-9");
            return saved;
        });

        CandidateDTO dto = service.createCandidate(
                ctx(),
                new CandidateCreateRequest(
                        "job-1", "Asha Rao", "ASHA@Example.COM", "999", "referral", "hi"));

        ArgumentCaptor<Candidate> captor = ArgumentCaptor.forClass(Candidate.class);
        verify(candidateRepository).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("asha@example.com");
        assertThat(captor.getValue().getStage()).isEqualTo("APPLIED");
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(dto.id()).isEqualTo("cand-9");
        assertThat(dto.jobTitle()).isEqualTo("Backend Engineer");
    }

    @Test
    void createEmployeeWithoutHiredTargetIsRejected() {
        Candidate candidate = candidate("APPLIED");
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> service.patchCandidate(
                        ctx(),
                        "cand-1",
                        new CandidatePatchRequest(null, null, null, null, true)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex).hasMessageContaining("moved to HIRED");
                });
        verify(candidateRepository, never()).save(any());
    }
}
