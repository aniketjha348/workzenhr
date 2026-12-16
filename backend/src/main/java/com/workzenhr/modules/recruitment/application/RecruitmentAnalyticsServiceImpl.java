package com.workzenhr.modules.recruitment.application;

import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.RecruitmentLogic;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.InterviewRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recruitment analytics — port of TS {@code analytics.service.server.ts}.
 *
 * <p>Preserved maths: fixed six-stage funnel (zero-filled, {@link RecruitmentLogic#CANDIDATE_STAGES}
 * order); Monday-start current week as a half-open {@code [monday, nextMonday)} window in the
 * clock's zone (the TS server-local computation); calendar-quarter hires using
 * {@code hiredAt ?? updatedAt} (COALESCE); average time-to-hire in days rounded to one
 * decimal ({@code 0} when there are no hires).</p>
 *
 * <p>{@code byDepartment}: the TS service groups open jobs by department <em>name</em>. The
 * organization-module name lookup is not importable from here, so a non-null scalar
 * {@code departmentId} is carried as the entry name until that port lands; a null
 * department is {@code "Unassigned"} exactly as in TS. Counts are unaffected.</p>
 */
@Service
@Transactional(readOnly = true)
public class RecruitmentAnalyticsServiceImpl implements RecruitmentAnalyticsService {

    private static final List<String> ACTIVE_STAGES = List.of("APPLIED", "SCREENING", "INTERVIEW", "OFFER");

    private final CandidateRepository candidateRepository;
    private final JobOpeningRepository jobRepository;
    private final InterviewRepository interviewRepository;
    private final Clock clock;

    @Autowired
    public RecruitmentAnalyticsServiceImpl(
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            InterviewRepository interviewRepository) {
        this(candidateRepository, jobRepository, interviewRepository, Clock.systemUTC());
    }

    RecruitmentAnalyticsServiceImpl(
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            InterviewRepository interviewRepository,
            Clock clock) {
        this.candidateRepository = candidateRepository;
        this.jobRepository = jobRepository;
        this.interviewRepository = interviewRepository;
        this.clock = clock;
    }

    @Override
    public RecruitmentAnalyticsDTO getAnalytics(AnalyticsActorContext ctx) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        ZoneId zone = clock.getZone();
        Instant now = Instant.now(clock);

        Map<String, Long> stageCounts = new LinkedHashMap<>();
        for (Object[] row : candidateRepository.groupCandidateCountsByStage(tenantId)) {
            stageCounts.put((String) row[0], ((Number) row[1]).longValue());
        }
        List<FunnelStageDTO> funnel =
                RecruitmentLogic.CANDIDATE_STAGES.stream()
                        .map(stage -> new FunnelStageDTO(stage, stageCounts.getOrDefault(stage, 0L)))
                        .toList();

        Map<String, Long> departmentCounts = new LinkedHashMap<>();
        for (Object[] row : jobRepository.countOpenJobsByDepartmentId(tenantId)) {
            String departmentId = (String) row[0];
            String name = departmentId == null ? "Unassigned" : departmentId;
            departmentCounts.merge(name, ((Number) row[1]).longValue(), Long::sum);
        }
        List<DepartmentCountDTO> byDepartment =
                departmentCounts.entrySet().stream()
                        .map(entry -> new DepartmentCountDTO(entry.getKey(), entry.getValue()))
                        .toList();

        LocalDate today = LocalDateTime.ofInstant(now, zone).toLocalDate();
        LocalDate monday = today.with(DayOfWeek.MONDAY);
        Instant weekStart = monday.atStartOfDay(zone).toInstant();
        Instant weekEnd = monday.plusDays(7).atStartOfDay(zone).toInstant();

        LocalDate quarterStartDate =
                LocalDate.of(today.getYear(), ((today.getMonthValue() - 1) / 3) * 3 + 1, 1);
        Instant quarterStart = quarterStartDate.atStartOfDay(zone).toInstant();

        List<Candidate> hiredCandidates = candidateRepository.findByTenantIdAndStage(tenantId, "HIRED");
        long hiresThisQuarter = 0;
        double totalHireDays = 0.0;
        long countableHires = 0;
        for (Candidate candidate : hiredCandidates) {
            Instant hireInstant =
                    candidate.getHiredAt() != null ? candidate.getHiredAt() : candidate.getUpdatedAt();
            if (hireInstant == null) {
                continue;
            }
            if (!hireInstant.isBefore(quarterStart)) {
                hiresThisQuarter++;
            }
            if (candidate.getAppliedAt() != null) {
                totalHireDays += (hireInstant.toEpochMilli() - candidate.getAppliedAt().toEpochMilli()) / 86_400_000.0;
                countableHires++;
            }
        }
        double avgTimeToHireDays =
                countableHires == 0 ? 0.0 : Math.round((totalHireDays / countableHires) * 10.0) / 10.0;

        long openJobs = jobRepository.countByTenantIdAndStatus(tenantId, "OPEN");
        long activeCandidates = candidateRepository.countByTenantIdAndStageIn(tenantId, ACTIVE_STAGES);
        long interviewsThisWeek =
                interviewRepository.countByTenantIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
                        tenantId, weekStart, weekEnd);
        long offersOutstanding = candidateRepository.countByTenantIdAndStage(tenantId, "OFFER");

        return new RecruitmentAnalyticsDTO(
                new ArrayList<>(funnel),
                openJobs,
                activeCandidates,
                interviewsThisWeek,
                offersOutstanding,
                hiresThisQuarter,
                avgTimeToHireDays,
                byDepartment);
    }
}
