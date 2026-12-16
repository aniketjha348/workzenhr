package com.workzenhr.modules.recruitment.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.domain.RecruitmentLogic;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.platform.tenant.CandidateHirePort;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Candidates — port of TS {@code candidate.service.server.ts}.
 *
 * <p>Preserved semantics: job must exist in the tenant (404) and must not be
 * {@code CLOSED} (409, TS checks only {@code CLOSED}); email is trimmed/lower-cased and a
 * duplicate per {@code (tenant, job, email)} is rejected 409 — including mapping a
 * unique-constraint race on save to the same 409, mirroring the TS P2002 mapping; new
 * candidates start at {@code APPLIED}; stage moves are validated with
 * {@link RecruitmentLogic#isLegalCandidateTransition} (illegal → 409); {@code createEmployee}
 * requires the {@code HIRED} target (400 otherwise, as in TS); a changed transition to
 * {@code HIRED} stamps {@code hiredAt} (verified in TS {@code candidate.service.server.ts}:
 * {@code stageChanged && targetStage === "HIRED" ? { hiredAt: new Date() }}).</p>
 *
 * <p>Cross-module work: creating the {@code Employee} record (seat assertion, next employee
 * code, HIRED event) belongs to the employees/billing modules, which this module may not
 * import, so it goes through the foundation {@link CandidateHirePort} (optional
 * collaborator, like the leave module's notification port). {@code createEmployee=true} on
 * a move to {@code HIRED} calls the port and returns its employee id; a deployment without
 * the adapter — or an adapter that declines (duplicate email, invalid name) — fails honestly
 * with 503 and the candidate is left untouched. Double-hire protection is the stage
 * transition itself: the port is only called when the stage actually changes to HIRED, and
 * HIRED is terminal (no legal move back), so a re-patch can never create a second employee.
 * Tenant audits are likewise deferred to the audit writer.</p>
 */
@Service
@Transactional(readOnly = true)
public class CandidateServiceImpl implements CandidateService {

    private final CandidateRepository candidateRepository;
    private final JobOpeningRepository jobRepository;
    private final Clock clock;
    /** Optional employees hook; absent in unit-test construction and in deployments without employees. */
    private final ObjectProvider<CandidateHirePort> hirePort;

    @Autowired
    public CandidateServiceImpl(
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            ObjectProvider<CandidateHirePort> hirePort) {
        this(candidateRepository, jobRepository, Clock.systemUTC(), hirePort);
    }

    public CandidateServiceImpl(CandidateRepository candidateRepository, JobOpeningRepository jobRepository) {
        this(candidateRepository, jobRepository, Clock.systemUTC(), null);
    }

    CandidateServiceImpl(
            CandidateRepository candidateRepository, JobOpeningRepository jobRepository, Clock clock) {
        this(candidateRepository, jobRepository, clock, null);
    }

    CandidateServiceImpl(
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            Clock clock,
            ObjectProvider<CandidateHirePort> hirePort) {
        this.candidateRepository = candidateRepository;
        this.jobRepository = jobRepository;
        this.clock = clock;
        this.hirePort = hirePort;
    }

    @Override
    public PagedResponse<CandidateDTO> listCandidates(
            CandidateActorContext ctx, String jobId, String stage, String search, int page, int pageSize) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        int normalizedPage = RecruitmentServiceSupport.normalizePage(page);
        int normalizedSize = RecruitmentServiceSupport.normalizePageSize(pageSize, 20);

        Page<Candidate> result =
                candidateRepository.searchByTenant(
                        tenantId,
                        RecruitmentServiceSupport.trimToNull(jobId),
                        RecruitmentServiceSupport.trimToNull(stage),
                        RecruitmentServiceSupport.trimToNull(search),
                        RecruitmentServiceSupport.pageable(page, pageSize, 20));

        Map<String, String> titleByJobId = new HashMap<>();
        List<CandidateDTO> rows =
                result.getContent().stream()
                        .map(candidate -> RecruitmentServiceSupport.toCandidateDTO(
                                candidate,
                                titleByJobId.computeIfAbsent(
                                        candidate.getJobOpeningId(),
                                        jobIdKey -> jobRepository
                                                .findByIdAndTenantId(jobIdKey, tenantId)
                                                .map(JobOpening::getTitle)
                                                .orElse(""))))
                        .toList();
        return new PagedResponse<>(rows, result.getTotalElements(), normalizedPage, normalizedSize);
    }

    @Override
    @Transactional
    public CandidateDTO createCandidate(CandidateActorContext ctx, CandidateCreateRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Candidate details are required.");
        }
        JobOpening job =
                jobRepository
                        .findByIdAndTenantId(body.jobOpeningId(), tenantId)
                        .orElseThrow(() -> RecruitmentServiceSupport.notFound("Job opening not found."));
        if ("CLOSED".equals(job.getStatus())) {
            throw RecruitmentServiceSupport.conflict(
                    "Candidates cannot be added to a closed job opening.");
        }

        String email = RecruitmentServiceSupport.lowerEmail(body.email());
        if (candidateRepository.existsByTenantIdAndJobOpeningIdAndEmail(tenantId, job.getId(), email)) {
            throw RecruitmentServiceSupport.conflict(
                    "A candidate with this email is already in the pipeline for \""
                            + job.getTitle()
                            + "\".");
        }

        Instant now = Instant.now(clock);
        Candidate candidate = new Candidate();
        candidate.setTenantId(tenantId);
        candidate.setJobOpeningId(job.getId());
        candidate.setName(RecruitmentServiceSupport.trimToNull(body.name()));
        candidate.setEmail(email);
        candidate.setPhone(body.phone());
        candidate.setSource(body.source());
        candidate.setSummary(body.summary());
        candidate.setStage("APPLIED");
        candidate.setAppliedAt(now);
        candidate.setUpdatedAt(now);
        try {
            candidate = candidateRepository.save(candidate);
        } catch (DataIntegrityViolationException ex) {
            // Unique-constraint race — TS P2002 mapping.
            throw RecruitmentServiceSupport.conflict(
                    "A candidate with this email is already in the pipeline for \""
                            + job.getTitle()
                            + "\".");
        }
        return RecruitmentServiceSupport.toCandidateDTO(candidate, job.getTitle());
    }

    @Override
    @Transactional
    public CandidatePatchResponseDTO patchCandidate(
            CandidateActorContext ctx, String id, CandidatePatchRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        Candidate candidate =
                candidateRepository
                        .findByIdAndTenantId(id, tenantId)
                        .orElseThrow(() -> RecruitmentServiceSupport.notFound("Candidate not found."));
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Candidate changes are required.");
        }

        String targetStage = body.stage() != null ? body.stage() : candidate.getStage();
        boolean stageChanged = body.stage() != null && !body.stage().equals(candidate.getStage());
        if (stageChanged && !RecruitmentLogic.isLegalCandidateTransition(candidate.getStage(), targetStage)) {
            throw RecruitmentServiceSupport.conflict(
                    "Candidate cannot move from " + candidate.getStage() + " to " + targetStage + ".");
        }
        if (Boolean.TRUE.equals(body.createEmployee()) && !"HIRED".equals(targetStage)) {
            throw RecruitmentServiceSupport.validation(
                    "An employee record can only be created when the candidate is moved to HIRED.");
        }
        // Double-hire guard: a candidate already in HIRED cannot legally move back into
        // HIRED (HIRED is terminal in RecruitmentLogic), so only a real transition creates
        // an employee — re-sending createEmployee=true on a HIRED candidate is a no-op here.
        boolean creatingEmployee = Boolean.TRUE.equals(body.createEmployee()) && stageChanged;
        String employeeId = null;
        if (creatingEmployee) {
            CandidateHirePort port = hirePort == null ? null : hirePort.getIfAvailable();
            if (port == null) {
                throw new BusinessException(
                        ErrorCodes.INTERNAL_ERROR,
                        503,
                        "Creating an employee record from a hired candidate is not configured "
                                + "in this deployment.");
            }
            String jobTitleForHire =
                    jobRepository
                            .findByIdAndTenantId(candidate.getJobOpeningId(), tenantId)
                            .map(JobOpening::getTitle)
                            .orElse(null);
            employeeId =
                    port.hireCandidate(hireNotice(candidate, tenantId, jobTitleForHire))
                            .orElseThrow(() -> new BusinessException(
                                    ErrorCodes.INTERNAL_ERROR,
                                    503,
                                    "The employee record could not be created for this candidate "
                                            + "(duplicate email or invalid candidate details)."));
        }

        if (body.stage() != null) {
            candidate.setStage(body.stage());
        }
        if (stageChanged && "HIRED".equals(targetStage)) {
            candidate.setHiredAt(Instant.now(clock));
        }
        if (body.rating() != null) {
            candidate.setRating(body.rating());
        }
        if (body.notes() != null) {
            candidate.setNotes(body.notes());
        }
        if (body.summary() != null) {
            candidate.setSummary(body.summary());
        }
        candidate.setUpdatedAt(Instant.now(clock));
        candidate = candidateRepository.save(candidate);

        String jobTitle =
                jobRepository
                        .findByIdAndTenantId(candidate.getJobOpeningId(), tenantId)
                        .map(JobOpening::getTitle)
                        .orElse("");
        return new CandidatePatchResponseDTO(
                RecruitmentServiceSupport.toCandidateDTO(candidate, jobTitle), employeeId);
    }

    /**
     * Name split rule: the first whitespace-delimited token is the first name and the
     * remainder (trimmed, inner whitespace collapsed) is the last name. Employee requires a
     * non-null last name, so a single-token name uses {@code "-"} as its last name. The
     * candidate entity always has a name; a blank one is still passed through and the
     * employees adapter declines it (honest 503), never silently inventing a name.
     */
    static CandidateHirePort.CandidateHireNotice hireNotice(
            Candidate candidate, String tenantId, String jobTitle) {
        String name = candidate.getName() == null ? "" : candidate.getName().trim();
        String firstName;
        String lastName;
        int split = -1;
        for (int i = 0; i < name.length(); i++) {
            if (Character.isWhitespace(name.charAt(i))) {
                split = i;
                break;
            }
        }
        if (split < 0) {
            firstName = name;
            lastName = "-";
        } else {
            firstName = name.substring(0, split);
            String rest = name.substring(split).trim().replaceAll("\\s+", " ");
            lastName = rest.isEmpty() ? "-" : rest;
        }
        return new CandidateHirePort.CandidateHireNotice(
                tenantId,
                firstName,
                lastName,
                candidate.getEmail(),
                candidate.getPhone(),
                jobTitle);
    }
}
