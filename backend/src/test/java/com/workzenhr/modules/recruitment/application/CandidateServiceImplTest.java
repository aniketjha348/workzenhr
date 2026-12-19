package com.workzenhr.modules.recruitment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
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
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class CandidateServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private CandidateRepository candidateRepository;

    @Mock
    private JobOpeningRepository jobRepository;

    @Mock
    private TenantAuditPort auditPort;

    @Mock
    private ObjectProvider<TenantAuditPort> auditProvider;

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
                        new CandidatePatchRequest("HIRED", null, null, null, null, null, null, null)))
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
                                "job-1", "Asha Rao", "ASHA@example.com", null, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex).hasMessageContaining("already in the pipeline");
                });
        verify(candidateRepository, never()).save(any());
    }

    @Test
    void stageTransitionWritesTenantAudit() {
        Candidate candidate = candidate("APPLIED");
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job("OPEN")));
        when(auditProvider.getIfAvailable()).thenReturn(auditPort);

        CandidateServiceImpl audited = new CandidateServiceImpl(
                candidateRepository,
                jobRepository,
                Clock.fixed(NOW, ZoneId.of("UTC")),
                null,
                auditProvider);

        audited.patchCandidate(ctx(), "cand-1", new CandidatePatchRequest("SCREENING", null, null, null, null, null, null, null));

        verify(auditPort).write(
                eq(TENANT),
                eq("hr@example.com"),
                eq("HR"),
                eq("recruitment.candidate_stage_changed"),
                eq("CANDIDATE"),
                eq("cand-1"),
                contains("moved from APPLIED to SCREENING"),
                contains("\"to\":\"SCREENING\""));
    }

    @Test
    void sameStagePatchWritesNoAudit() {
        Candidate candidate = candidate("APPLIED");
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job("OPEN")));
        org.mockito.Mockito.lenient().when(auditProvider.getIfAvailable()).thenReturn(auditPort);
        CandidateServiceImpl audited = new CandidateServiceImpl(
                candidateRepository,
                jobRepository,
                Clock.fixed(NOW, ZoneId.of("UTC")),
                null,
                auditProvider);

        audited.patchCandidate(ctx(), "cand-1", new CandidatePatchRequest("APPLIED", 4, null, null, null, null, null, null));

        verify(auditPort, never()).write(any(), any(), any(), any(), any(), any(), any(), any());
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
                ctx(), "cand-1", new CandidatePatchRequest("HIRED", null, null, null, null, null, null, null));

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
                        "job-1", "Asha Rao", "ASHA@Example.COM", "999", "referral", "hi", "senior, backend"));

        ArgumentCaptor<Candidate> captor = ArgumentCaptor.forClass(Candidate.class);
        verify(candidateRepository).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("asha@example.com");
        assertThat(captor.getValue().getStage()).isEqualTo("APPLIED");
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getTags()).isEqualTo("senior, backend");
        assertThat(captor.getValue().isTalentPool()).isFalse();
        assertThat(dto.id()).isEqualTo("cand-9");
        assertThat(dto.jobTitle()).isEqualTo("Backend Engineer");
        assertThat(dto.tags()).isEqualTo("senior, backend");
    }

    @Test
    void patchTagsAndTalentPoolAreStored() {
        Candidate candidate = candidate("REJECTED");
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job("OPEN")));

        CandidatePatchResponseDTO response = service.patchCandidate(
                ctx(), "cand-1",
                new CandidatePatchRequest(null, null, null, null, null, " Go, go ,Kotlin ", true, "doc-1"));

        assertThat(candidate.getTags()).isEqualTo("Go, Kotlin");
        assertThat(candidate.isTalentPool()).isTrue();
        assertThat(candidate.getResumeDocumentId()).isEqualTo("doc-1");
        assertThat(response.candidate().tags()).isEqualTo("Go, Kotlin");
        assertThat(response.candidate().talentPool()).isTrue();
        assertThat(response.candidate().resumeDocumentId()).isEqualTo("doc-1");
    }

    @Test
    void normalizeTagsTrimsDedupesAndCaps() {
        assertThat(CandidateServiceImpl.normalizeTags("  backend, Backend ,, urgent "))
                .isEqualTo("backend, urgent");
        assertThat(CandidateServiceImpl.normalizeTags(" ")).isNull();
        assertThat(CandidateServiceImpl.normalizeTags("a,b,c,d,e,f,g,h,i,j,k"))
                .isEqualTo("a, b, c, d, e, f, g, h, i, j");
        assertThat(CandidateServiceImpl.normalizeTags("x".repeat(60))).hasSize(40);
    }

    @Test
    void createEmployeeWithoutHiredTargetIsRejected() {
        Candidate candidate = candidate("APPLIED");
        when(candidateRepository.findByIdAndTenantId("cand-1", TENANT))
                .thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> service.patchCandidate(
                        ctx(),
                        "cand-1",
                        new CandidatePatchRequest(null, null, null, null, true, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex).hasMessageContaining("moved to HIRED");
                });
        verify(candidateRepository, never()).save(any());
    }
}
