package com.workzenhr.modules.recruitment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class JobServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private JobOpeningRepository jobRepository;

    @Mock
    private CandidateRepository candidateRepository;

    private JobServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new JobServiceImpl(
                jobRepository,
                candidateRepository,
                Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    private JobActorContext ctx() {
        return new JobActorContext(TENANT, "hr@example.com", "HR");
    }

    private JobOpening existingJob() {
        JobOpening job = new JobOpening();
        job.setId("job-1");
        job.setTenantId(TENANT);
        job.setTitle("Backend Engineer");
        job.setOpenings(2);
        job.setMinSalary(100);
        job.setMaxSalary(200);
        job.setStatus("OPEN");
        job.setPostedAt(NOW);
        return job;
    }

    @Test
    void createDefaultsToOpenFullTimeOnsite() {
        when(jobRepository.save(any())).thenAnswer(inv -> {
            JobOpening saved = inv.getArgument(0);
            saved.setId("job-9");
            return saved;
        });

        JobOpeningDTO dto = service.createJob(
                ctx(),
                new JobCreateRequest(
                        "Backend Engineer", null, null, null, null, 3, 100, 200, null));

        ArgumentCaptor<JobOpening> captor = ArgumentCaptor.forClass(JobOpening.class);
        verify(jobRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("OPEN");
        assertThat(captor.getValue().getEmploymentType()).isEqualTo("FULL_TIME");
        assertThat(captor.getValue().getWorkMode()).isEqualTo("ONSITE");
        assertThat(dto.id()).isEqualTo("job-9");
        assertThat(dto.postedAt()).isEqualTo(NOW.toString());
        assertThat(dto.candidateCounts()).isNull();
    }

    @Test
    void createRejectsInvalidSalaryRange() {
        assertThatThrownBy(() -> service.createJob(
                        ctx(),
                        new JobCreateRequest(
                                "Backend Engineer", null, null, null, null, 1, 300, 100, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex).hasMessageContaining("maxSalary");
                });
        verify(jobRepository, never()).save(any());
    }

    @Test
    void patchRejectsMergedSalaryRangeBeyondStoredMax() {
        JobOpening job = existingJob();
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job));

        assertThatThrownBy(() -> service.patchJob(
                        ctx(),
                        "job-1",
                        new JobPatchRequest(null, null, null, null, null, null, 250, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("maxSalary");
        verify(jobRepository, never()).save(any());
    }

    @Test
    void closeStampsClosedAtAndReopenClearsIt() {
        JobOpening job = existingJob();
        when(jobRepository.findByIdAndTenantId("job-1", TENANT))
                .thenReturn(Optional.of(job), Optional.of(job));
        when(jobRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        JobOpeningDTO closed = service.patchJob(
                ctx(),
                "job-1",
                new JobPatchRequest(null, null, null, null, null, null, null, null, null, "CLOSED"));
        assertThat(closed.status()).isEqualTo("CLOSED");
        assertThat(job.getClosedAt()).isEqualTo(NOW);

        JobOpeningDTO reopened = service.patchJob(
                ctx(),
                "job-1",
                new JobPatchRequest(null, null, null, null, null, null, null, null, null, "OPEN"));
        assertThat(reopened.status()).isEqualTo("OPEN");
        assertThat(job.getClosedAt()).isNull();
    }

    @Test
    void listIncludesPerStageCandidateCounts() {
        JobOpening job = existingJob();
        when(jobRepository.findAllByTenantIdOrderByPostedAtDesc(
                        TENANT, PageRequest.of(0, 50)))
                .thenReturn(new PageImpl<>(List.of(job)));
        when(candidateRepository.groupCandidateCountsByJob(TENANT, List.of("job-1")))
                .thenReturn(List.<Object[]>of(new Object[] {"job-1", "APPLIED", 2L}));

        PagedResponse<JobOpeningDTO> response = service.listJobs(ctx(), null, 1, 50);

        assertThat(response.total()).isEqualTo(1);
        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).candidateCounts())
                .isEqualTo(Map.of("APPLIED", 2L));
        assertThat(response.rows().get(0).totalCandidates()).isEqualTo(2L);
    }
}
