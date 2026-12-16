package com.workzenhr.modules.recruitment.application;

import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.Interview;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.InterviewRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.workzenhr.platform.tenant.PermissionNotification;
import com.workzenhr.platform.tenant.PermissionNotificationPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Interviews — port of TS {@code interview.service.server.ts}.
 *
 * <p>Preserved semantics: candidate must exist in the tenant (404); scheduling for a
 * {@code HIRED}/{@code REJECTED} candidate is rejected 409; {@code scheduledAt} must be a
 * valid datetime strictly in the future (the TS zod refines, enforced here because they are
 * time-dependent); new interviews start with outcome {@code PENDING}; {@code upcoming}
 * restricts to {@code scheduledAt >= now} ascending, otherwise descending.</p>
 *
 * <p>Deferred cross-module work (not faked): permission-holder notification on scheduling
 * (notifications module) and tenant audits (audit module).</p>
 */
@Service
@Transactional(readOnly = true)
public class InterviewServiceImpl implements InterviewService {

    private final InterviewRepository interviewRepository;
    private final CandidateRepository candidateRepository;
    private final JobOpeningRepository jobRepository;
    private final PermissionNotificationPort permissionNotificationPort; // null = no notification (unit tests)
    private final Clock clock;

    @Autowired
    public InterviewServiceImpl(
            InterviewRepository interviewRepository,
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            PermissionNotificationPort permissionNotificationPort) {
        this(interviewRepository, candidateRepository, jobRepository, permissionNotificationPort, Clock.systemUTC());
    }

    public InterviewServiceImpl(
            InterviewRepository interviewRepository,
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository) {
        this(interviewRepository, candidateRepository, jobRepository, null, Clock.systemUTC());
    }

    InterviewServiceImpl(
            InterviewRepository interviewRepository,
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            Clock clock) {
        this(interviewRepository, candidateRepository, jobRepository, null, clock);
    }

    InterviewServiceImpl(
            InterviewRepository interviewRepository,
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            PermissionNotificationPort permissionNotificationPort,
            Clock clock) {
        this.interviewRepository = interviewRepository;
        this.candidateRepository = candidateRepository;
        this.jobRepository = jobRepository;
        this.permissionNotificationPort = permissionNotificationPort;
        this.clock = clock;
    }

    @Override
    public PagedResponse<InterviewDTO> listInterviews(
            InterviewActorContext ctx, String candidateId, boolean upcoming, int page, int pageSize) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        int normalizedPage = RecruitmentServiceSupport.normalizePage(page);
        int normalizedSize = RecruitmentServiceSupport.normalizePageSize(pageSize, 50);
        String candidateFilter = RecruitmentServiceSupport.trimToNull(candidateId);
        var pageable = RecruitmentServiceSupport.pageable(page, pageSize, 50);

        Page<Interview> result;
        if (upcoming) {
            Instant now = Instant.now(clock);
            result =
                    candidateFilter == null
                            ? interviewRepository
                                    .findAllByTenantIdAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(
                                            tenantId, now, pageable)
                            : interviewRepository
                                    .findAllByTenantIdAndCandidateIdAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(
                                            tenantId, candidateFilter, now, pageable);
        } else {
            result =
                    candidateFilter == null
                            ? interviewRepository.findAllByTenantIdOrderByScheduledAtDesc(tenantId, pageable)
                            : interviewRepository.findAllByTenantIdAndCandidateIdOrderByScheduledAtDesc(
                                    tenantId, candidateFilter, pageable);
        }

        Map<String, Candidate> candidateById = new HashMap<>();
        Map<String, String> titleByJobId = new HashMap<>();
        List<InterviewDTO> rows =
                result.getContent().stream()
                        .map(interview -> toDTO(interview, tenantId, candidateById, titleByJobId))
                        .toList();
        return new PagedResponse<>(rows, result.getTotalElements(), normalizedPage, normalizedSize);
    }

    @Override
    @Transactional
    public InterviewDTO createInterview(InterviewActorContext ctx, InterviewCreateRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Interview details are required.");
        }
        Instant scheduledAt = parseFutureScheduledAt(body.scheduledAt());

        Candidate candidate =
                candidateRepository
                        .findByIdAndTenantId(body.candidateId(), tenantId)
                        .orElseThrow(() -> RecruitmentServiceSupport.notFound("Candidate not found."));
        if ("HIRED".equals(candidate.getStage()) || "REJECTED".equals(candidate.getStage())) {
            throw RecruitmentServiceSupport.conflict(
                    "Interviews cannot be scheduled for a candidate in " + candidate.getStage() + ".");
        }

        Interview interview = new Interview();
        interview.setTenantId(tenantId);
        interview.setCandidateId(candidate.getId());
        interview.setRound(RecruitmentServiceSupport.trimToNull(body.round()));
        interview.setScheduledAt(scheduledAt);
        interview.setMode(body.mode() != null ? body.mode() : "VIDEO");
        interview.setInterviewer(RecruitmentServiceSupport.trimToNull(body.interviewer()));
        interview.setLocationOrLink(body.locationOrLink());
        interview.setOutcome("PENDING");
        interview.setCreatedAt(Instant.now(clock));
        interview = interviewRepository.save(interview);

        notifyRecruitmentTeam(ctx, tenantId, candidate);
        Map<String, Candidate> candidateById = new HashMap<>();
        candidateById.put(candidate.getId(), candidate);
        return toDTO(interview, tenantId, candidateById, new HashMap<>());
    }

    /** TS: notify {@code recruitment:write} holders (excluding the scheduler), kind RECRUITMENT. */
    private void notifyRecruitmentTeam(InterviewActorContext ctx, String tenantId, Candidate candidate) {
        if (permissionNotificationPort == null) {
            return;
        }
        try {
            permissionNotificationPort.notifyPermissionHolders(new PermissionNotification(
                    tenantId, "recruitment:write",
                    "Interview scheduled",
                    "An interview was scheduled for "
                            + (candidate.getName() == null ? "a candidate" : candidate.getName()) + ".",
                    "RECRUITMENT", "#/app/recruitment", ctx == null ? null : ctx.actorUserId()));
        } catch (RuntimeException ignored) {
            // best-effort: the interview is already created
        }
    }


    @Override
    @Transactional
    public InterviewDTO patchInterview(InterviewActorContext ctx, String id, InterviewPatchRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        Interview interview =
                interviewRepository
                        .findByIdAndTenantId(id, tenantId)
                        .orElseThrow(() -> RecruitmentServiceSupport.notFound("Interview not found."));
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Interview changes are required.");
        }
        if (body.feedback() != null) {
            interview.setFeedback(body.feedback());
        }
        if (body.rating() != null) {
            interview.setRating(body.rating());
        }
        if (body.outcome() != null) {
            interview.setOutcome(body.outcome());
        }
        interview = interviewRepository.save(interview);
        return toDTO(interview, tenantId, new HashMap<>(), new HashMap<>());
    }

    private InterviewDTO toDTO(
            Interview interview,
            String tenantId,
            Map<String, Candidate> candidateById,
            Map<String, String> titleByJobId) {
        Candidate candidate =
                candidateById.computeIfAbsent(
                        interview.getCandidateId(),
                        candidateId ->
                                candidateRepository.findByIdAndTenantId(candidateId, tenantId).orElse(null));
        String candidateName = candidate == null ? "" : candidate.getName();
        String jobTitle = "";
        if (candidate != null && candidate.getJobOpeningId() != null) {
            jobTitle =
                    titleByJobId.computeIfAbsent(
                            candidate.getJobOpeningId(),
                            jobId -> jobRepository
                                    .findByIdAndTenantId(jobId, tenantId)
                                    .map(JobOpening::getTitle)
                                    .orElse(""));
        }
        return RecruitmentServiceSupport.toInterviewDTO(interview, candidateName, jobTitle);
    }

    /**
     * TS zod refines: valid ISO datetime and strictly in the future. ISO instant
     * ({@code Z}), offset-datetime, and local-datetime (read as UTC) forms are accepted;
     * anything else is a 400, mirroring {@code "scheduledAt must be a valid ISO datetime"}.
     */
    private Instant parseFutureScheduledAt(String value) {
        String trimmed = RecruitmentServiceSupport.trimToNull(value);
        if (trimmed == null) {
            throw RecruitmentServiceSupport.validation("scheduledAt must be a valid ISO datetime");
        }
        Instant scheduledAt;
        try {
            scheduledAt = Instant.parse(trimmed);
        } catch (DateTimeParseException notInstant) {
            try {
                scheduledAt = OffsetDateTime.parse(trimmed).toInstant();
            } catch (DateTimeParseException notOffset) {
                try {
                    scheduledAt = LocalDateTime.parse(trimmed).toInstant(ZoneOffset.UTC);
                } catch (DateTimeParseException notLocal) {
                    throw RecruitmentServiceSupport.validation(
                            "scheduledAt must be a valid ISO datetime");
                }
            }
        }
        if (!scheduledAt.isAfter(Instant.now(clock))) {
            throw RecruitmentServiceSupport.validation("scheduledAt must be in the future");
        }
        return scheduledAt;
    }
}
