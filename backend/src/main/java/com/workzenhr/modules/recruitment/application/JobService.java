package com.workzenhr.modules.recruitment.application;

/**
 * Job openings operations — port of {@code services/job.service.server.ts} (interface only; the
 * implementation later this wave must preserve: department-existence check in the caller's tenant,
 * merged salary-band validation via {@code RecruitmentLogic.isValidSalaryRange}, {@code closedAt}
 * stamps on OPEN/CLOSED transitions, tenant audit writes, and per-stage candidate counts on list).
 *
 * <p>Cross-module TODOs for the implementation: department lookup (organization module) and the
 * tenant audit writer (platform/audit module) — neither may be imported from here yet beyond
 * {@code com.workzenhr.common}.</p>
 */
public interface JobService {

    /** GET jobs — {@code status} nullable; list rows carry {@code candidateCounts}/{@code totalCandidates}. */
    PagedResponse<JobOpeningDTO> listJobs(JobActorContext ctx, String status, int page, int pageSize);

    /** POST jobs — new openings start {@code OPEN}; returns the created job. */
    JobOpeningDTO createJob(JobActorContext ctx, JobCreateRequest body);

    /** PATCH jobs/{id} — partial fields and status transitions; returns the updated job. */
    JobOpeningDTO patchJob(JobActorContext ctx, String id, JobPatchRequest body);
}
