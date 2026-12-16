package com.workzenhr.modules.recruitment.application;

/**
 * Candidate pipeline operations — port of {@code services/candidate.service.server.ts} (interface
 * only). The implementation must preserve: job-status gate on create, lower-cased email +
 * duplicate-per-job guard (including the unique-constraint race), the stage machine in
 * {@code RecruitmentLogic}, {@code hiredAt} stamping, and the audited HIRED employee-creation
 * transaction.
 *
 * <p>Cross-module TODOs for the implementation: seat-availability assertion (billing), employee
 * creation + HIRED employee event + next employee code (employees module), tenant audits.</p>
 */
public interface CandidateService {

    /**
     * GET candidates — {@code jobId}/{@code stage}/{@code search} are nullable filters
     * ({@code search} is a substring over name/email/phone).
     */
    PagedResponse<CandidateDTO> listCandidates(
            CandidateActorContext ctx, String jobId, String stage, String search, int page, int pageSize);

    /** POST candidates — created at stage {@code APPLIED}; duplicate email per job is rejected. */
    CandidateDTO createCandidate(CandidateActorContext ctx, CandidateCreateRequest body);

    /**
     * PATCH candidates/{id} — stage moves, rating/notes/summary, and optional employee creation
     * when the target stage is {@code HIRED} ({@code employeeId} set only in that case).
     */
    CandidatePatchResponseDTO patchCandidate(CandidateActorContext ctx, String id, CandidatePatchRequest body);
}
