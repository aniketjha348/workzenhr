package com.workzenhr.modules.recruitment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.InterviewRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecruitmentAnalyticsServiceImplTest {

    private static final String TENANT = "tenant-1";
    // Monday 2026-06-15, clock fixed in UTC.
    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private CandidateRepository candidateRepository;

    @Mock
    private JobOpeningRepository jobRepository;

    @Mock
    private InterviewRepository interviewRepository;

    private RecruitmentAnalyticsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new RecruitmentAnalyticsServiceImpl(
                candidateRepository,
                jobRepository,
                interviewRepository,
                Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    @Test
    void analyticsZeroFillsFunnelAndUsesHiredAtFallbackForTimeToHire() {
        when(candidateRepository.groupCandidateCountsByStage(TENANT))
                .thenReturn(List.<Object[]>of(
                        new Object[] {"APPLIED", 2L},
                        new Object[] {"HIRED", 1L}));
        when(jobRepository.countOpenJobsByDepartmentId(TENANT))
                .thenReturn(List.<Object[]>of(
                        new Object[] {null, 2L},
                        new Object[] {"dept-1", 3L}));

        Candidate hired = new Candidate();
        hired.setId("cand-1");
        hired.setTenantId(TENANT);
        hired.setJobOpeningId("job-1");
        hired.setStage("HIRED");
        hired.setAppliedAt(Instant.parse("2026-06-01T04:00:00Z"));
        // hiredAt null on purpose: TS uses updatedAt as the COALESCE fallback.
        hired.setHiredAt(null);
        hired.setUpdatedAt(Instant.parse("2026-06-11T04:00:00Z")); // 10 days later
        when(candidateRepository.findByTenantIdAndStage(TENANT, "HIRED"))
                .thenReturn(List.of(hired));

        when(jobRepository.countByTenantIdAndStatus(TENANT, "OPEN")).thenReturn(5L);
        when(candidateRepository.countByTenantIdAndStageIn(
                        TENANT, List.of("APPLIED", "SCREENING", "INTERVIEW", "OFFER")))
                .thenReturn(7L);
        when(interviewRepository
                        .countByTenantIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
                                TENANT,
                                Instant.parse("2026-06-15T00:00:00Z"),
                                Instant.parse("2026-06-22T00:00:00Z")))
                .thenReturn(4L);
        when(candidateRepository.countByTenantIdAndStage(TENANT, "OFFER")).thenReturn(1L);

        RecruitmentAnalyticsDTO dto = service.getAnalytics(new AnalyticsActorContext(TENANT));

        assertThat(dto.funnel())
                .extracting(FunnelStageDTO::stage)
                .containsExactly("APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED");
        assertThat(dto.funnel())
                .extracting(FunnelStageDTO::count)
                .containsExactly(2L, 0L, 0L, 0L, 1L, 0L);
        assertThat(dto.openJobs()).isEqualTo(5L);
        assertThat(dto.activeCandidates()).isEqualTo(7L);
        assertThat(dto.interviewsThisWeek()).isEqualTo(4L);
        assertThat(dto.offersOutstanding()).isEqualTo(1L);
        assertThat(dto.hiresThisQuarter()).isEqualTo(1L);
        assertThat(dto.avgTimeToHireDays()).isEqualTo(10.0);
        assertThat(dto.byDepartment())
                .containsExactly(
                        new DepartmentCountDTO("Unassigned", 2L),
                        new DepartmentCountDTO("dept-1", 3L));
    }
}
