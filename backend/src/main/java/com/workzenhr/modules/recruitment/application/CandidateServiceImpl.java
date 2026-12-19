package com.workzenhr.modules.recruitment.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.domain.RecruitmentLogic;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.platform.tenant.CandidateHirePort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
 * HIRED is terminal (no legal move back), so a re-patch can never create a second employee.</p>
 *
 * <p>Stage transitions are written to the tenant audit trail through the foundation
 * {@link TenantAuditPort} ({@code recruitment.candidate_stage_changed}) so the move is
 * attributable and reviewable under Settings → Audit log; the port is optional, exactly
 * like the hire port, and skipped in unit-test/legacy wiring.</p>
 */
@Service
@Transactional(readOnly = true)
public class CandidateServiceImpl implements CandidateService {

    private final CandidateRepository candidateRepository;
    private final JobOpeningRepository jobRepository;
    private final Clock clock;
    /** Optional employees hook; absent in unit-test construction and in deployments without employees. */
    private final ObjectProvider<CandidateHirePort> hirePort;
    /** Optional tenant audit writer; absent in unit-test construction and deployments without settings. */
    private final ObjectProvider<TenantAuditPort> auditPort;

    @Autowired
    public CandidateServiceImpl(
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            ObjectProvider<CandidateHirePort> hirePort,
            ObjectProvider<TenantAuditPort> auditPort) {
        this(candidateRepository, jobRepository, Clock.systemUTC(), hirePort, auditPort);
    }

    public CandidateServiceImpl(CandidateRepository candidateRepository, JobOpeningRepository jobRepository) {
        this(candidateRepository, jobRepository, Clock.systemUTC(), null, null);
    }

    CandidateServiceImpl(
            CandidateRepository candidateRepository, JobOpeningRepository jobRepository, Clock clock) {
        this(candidateRepository, jobRepository, clock, null, null);
    }

    CandidateServiceImpl(
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            Clock clock,
            ObjectProvider<CandidateHirePort> hirePort) {
        this(candidateRepository, jobRepository, clock, hirePort, null);
    }

    CandidateServiceImpl(
            CandidateRepository candidateRepository,
            JobOpeningRepository jobRepository,
            Clock clock,
            ObjectProvider<CandidateHirePort> hirePort,
            ObjectProvider<TenantAuditPort> auditPort) {
        this.candidateRepository = candidateRepository;
        this.jobRepository = jobRepository;
        this.clock = clock;
        this.hirePort = hirePort;
        this.auditPort = auditPort;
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
        candidate.setTags(normalizeTags(body.tags()));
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

        String previousStage = candidate.getStage();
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
        if (body.tags() != null) {
            candidate.setTags(normalizeTags(body.tags()));
        }
        if (body.talentPool() != null) {
            candidate.setTalentPool(body.talentPool());
        }
        if (body.resumeDocumentId() != null) {
            // Blank clears the link; the file itself stays in the documents register.
            candidate.setResumeDocumentId(RecruitmentServiceSupport.trimToNull(body.resumeDocumentId()));
        }
        candidate.setUpdatedAt(Instant.now(clock));
        candidate = candidateRepository.save(candidate);

        if (stageChanged) {
            auditStageChange(ctx, candidate, previousStage, targetStage);
        }

        String jobTitle =
                jobRepository
                        .findByIdAndTenantId(candidate.getJobOpeningId(), tenantId)
                        .map(JobOpening::getTitle)
                        .orElse("");
        return new CandidatePatchResponseDTO(
                RecruitmentServiceSupport.toCandidateDTO(candidate, jobTitle), employeeId);
    }

    /**
     * Writes one tenant audit row for a stage move (action
     * {@code recruitment.candidate_stage_changed}). Runs inside the caller's
     * transaction and tenant scope; skipped when no audit adapter is wired.
     */
    private void auditStageChange(CandidateActorContext ctx, Candidate candidate, String from, String to) {
        TenantAuditPort port = auditPort == null ? null : auditPort.getIfAvailable();
        if (port == null) {
            return;
        }
        port.write(
                candidate.getTenantId(),
                ctx == null ? null : ctx.actorEmail(),
                ctx == null ? null : ctx.actorRole(),
                "recruitment.candidate_stage_changed",
                "CANDIDATE",
                candidate.getId(),
                "Candidate " + candidate.getName() + " moved from " + from + " to " + to + ".",
                "{\"from\":\"" + jsonEscape(from) + "\",\"to\":\"" + jsonEscape(to) + "\"}");
    }

    /**
     * Normalizes the comma-separated tag field: trims, drops blanks, keeps the
     * first spelling of a case-insensitive duplicate, caps each tag at 40
     * characters and the list at 10 tags. Blank input clears the field (null).
     */
    static String normalizeTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String tag = part.trim();
            if (tag.isEmpty()) {
                continue;
            }
            if (tag.length() > 40) {
                tag = tag.substring(0, 40).trim();
            }
            String key = tag.toLowerCase(Locale.ROOT);
            if (unique.stream().noneMatch(existing -> existing.toLowerCase(Locale.ROOT).equals(key))) {
                unique.add(tag);
            }
            if (unique.size() >= 10) {
                break;
            }
        }
        return unique.isEmpty() ? null : String.join(", ", unique);
    }

    /** Minimal JSON string escape for the audit metadata values (stage names). */
    static String jsonEscape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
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
