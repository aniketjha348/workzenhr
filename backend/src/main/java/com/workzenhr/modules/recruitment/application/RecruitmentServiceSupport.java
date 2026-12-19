package com.workzenhr.modules.recruitment.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.Interview;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Shared helpers for the recruitment service implementations (tenant guard, paging
 * normalisation mirroring the TS zod {@code page/pageSize} defaults/caps, DTO mapping, and
 * coded {@link BusinessException} factories preserving the TS ApiError statuses/messages).
 *
 * <p>Department names, tenant audits, notifications and hiring-time employee creation are
 * cross-module concerns (organization/audit/notifications/employees) and are deliberately
 * not faked here: {@code departmentName}/{@code department} resolve to {@code null} until
 * that lookup lands behind an allowed port.</p>
 */
final class RecruitmentServiceSupport {

    private RecruitmentServiceSupport() {}

    static String requireTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return tenantId.trim();
    }

    /** TS list schemas: {@code page >= 1} (default 1). */
    static int normalizePage(int page) {
        return page < 1 ? 1 : page;
    }

    /** TS list schemas: {@code 1 <= pageSize <= 100} with a per-endpoint default. */
    static int normalizePageSize(int pageSize, int defaultPageSize) {
        if (pageSize < 1) {
            return defaultPageSize;
        }
        return Math.min(pageSize, 100);
    }

    static Pageable pageable(int page, int pageSize, int defaultPageSize) {
        int normalizedPage = normalizePage(page);
        int normalizedSize = normalizePageSize(pageSize, defaultPageSize);
        return PageRequest.of(normalizedPage - 1, normalizedSize);
    }

    /** Blank optional filter/string → {@code null}; otherwise trimmed (the TS {@code .trim()} schemas). */
    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static String lowerEmail(String email) {
        if (email == null) {
            return null;
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    static BusinessException notFound(String message) {
        return new BusinessException(ErrorCodes.NOT_FOUND, 404, message);
    }

    static BusinessException conflict(String message) {
        return new BusinessException(ErrorCodes.CONFLICT, 409, message);
    }

    static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    static JobOpeningDTO toJobDTO(JobOpening job) {
        return toJobDTO(job, null);
    }

    static JobOpeningDTO toJobDTO(JobOpening job, Map<String, Long> candidateCounts) {
        Long totalCandidates = null;
        if (candidateCounts != null) {
            totalCandidates = candidateCounts.values().stream().mapToLong(Long::longValue).sum();
        }
        return new JobOpeningDTO(
                job.getId(),
                job.getTitle(),
                job.getDepartmentId(),
                null,
                job.getLocation(),
                job.getEmploymentType(),
                job.getWorkMode(),
                job.getOpenings(),
                job.getMinSalary(),
                job.getMaxSalary(),
                job.getDescription(),
                job.getStatus(),
                iso(job.getPostedAt()),
                candidateCounts,
                totalCandidates);
    }

    static CandidateDTO toCandidateDTO(Candidate candidate, String jobTitle) {
        return new CandidateDTO(
                candidate.getId(),
                candidate.getJobOpeningId(),
                jobTitle,
                candidate.getName(),
                candidate.getEmail(),
                candidate.getPhone(),
                candidate.getSource(),
                candidate.getStage(),
                candidate.getRating(),
                candidate.getSummary(),
                candidate.getNotes(),
                iso(candidate.getAppliedAt()),
                iso(candidate.getUpdatedAt()),
                candidate.getTags(),
                candidate.isTalentPool(),
                candidate.getResumeDocumentId());
    }

    static InterviewDTO toInterviewDTO(Interview interview, String candidateName, String jobTitle) {
        return new InterviewDTO(
                interview.getId(),
                interview.getCandidateId(),
                candidateName,
                jobTitle,
                interview.getRound(),
                iso(interview.getScheduledAt()),
                interview.getMode(),
                interview.getInterviewer(),
                interview.getLocationOrLink(),
                interview.getFeedback(),
                interview.getRating(),
                interview.getOutcome());
    }
}
