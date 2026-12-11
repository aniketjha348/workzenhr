package com.workzenhr.modules.recruitment.application;

import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantRegistryPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public careers — port of TS {@code careers.service.server.ts}.
 *
 * <p>Tenant resolution goes through {@link TenantRegistryPort#findBySlug(String)} with the
 * canonical (trimmed, lower-cased) slug; unknown and non-{@code ACTIVE} tenants are
 * indistinguishable 404s ({@link com.workzenhr.common.ErrorCodes#NOT_FOUND}), exactly as in
 * TS. Only {@code OPEN} roles are listed (capped at the 200 most recent, as in TS) and only
 * an {@code OPEN} role of that tenant accepts applications. Applications are lower-cased,
 * duplicate-guarded per {@code (tenant, job, email)} (including the unique-race mapping),
 * and created at stage {@code APPLIED} with source {@code careers_page} and
 * {@code coverNote → summary}. The honeypot drop primarily lives in
 * {@code PublicCareersController}; it is repeated here defensively so direct service
 * callers cannot bypass it (a non-empty {@code website} silently returns {@code ok=true}
 * and creates nothing, as in TS).</p>
 *
 * <p>Deferred: the platform recruitment-feature gate (platform settings module) cannot be
 * imported from here, and {@link TenantContext} carries no display name yet — the tenant
 * block falls back to {@code slug} as {@code name} and a job's department name resolves to
 * {@code null} (organization-module lookup, see {@link PublicJobDTO}).</p>
 */
@Service
@Transactional(readOnly = true)
public class PublicCareersServiceImpl implements PublicCareersService {

    private static final int MAX_PUBLIC_JOBS = 200;

    private final TenantRegistryPort tenantRegistry;
    private final JobOpeningRepository jobRepository;
    private final CandidateRepository candidateRepository;
    private final Clock clock;
    /** Optional RLS binder: present in production, null in plain unit tests. */
    private final TenantRlsBinder rlsBinder;

    @Autowired
    public PublicCareersServiceImpl(
            TenantRegistryPort tenantRegistry,
            JobOpeningRepository jobRepository,
            CandidateRepository candidateRepository,
            ObjectProvider<TenantRlsBinder> rlsBinderProvider) {
        this(tenantRegistry, jobRepository, candidateRepository, Clock.systemUTC(), rlsBinderProvider);
    }

    PublicCareersServiceImpl(
            TenantRegistryPort tenantRegistry,
            JobOpeningRepository jobRepository,
            CandidateRepository candidateRepository,
            Clock clock) {
        this(tenantRegistry, jobRepository, candidateRepository, clock, null);
    }

    PublicCareersServiceImpl(
            TenantRegistryPort tenantRegistry,
            JobOpeningRepository jobRepository,
            CandidateRepository candidateRepository,
            Clock clock,
            ObjectProvider<TenantRlsBinder> rlsBinderProvider) {
        this.tenantRegistry = tenantRegistry;
        this.jobRepository = jobRepository;
        this.candidateRepository = candidateRepository;
        this.clock = clock;
        this.rlsBinder = rlsBinderProvider == null ? null : rlsBinderProvider.getIfAvailable();
    }

    @Override
    public PublicCareersResponseDTO listPublicCareers(String slug) {
        TenantContext tenant = resolveActiveTenant(slug);
        bindTenantRls(tenant.tenantId());
        List<JobOpening> openings =
                jobRepository
                        .findAllByTenantIdAndStatusOrderByPostedAtDesc(
                                tenant.tenantId(), "OPEN", PageRequest.of(0, MAX_PUBLIC_JOBS))
                        .getContent();
        List<PublicJobDTO> rows =
                openings.stream()
                        .map(job -> new PublicJobDTO(
                                job.getId(),
                                job.getTitle(),
                                null,
                                job.getLocation(),
                                job.getEmploymentType(),
                                job.getWorkMode(),
                                job.getDescription(),
                                RecruitmentServiceSupport.iso(job.getPostedAt())))
                        .toList();
        return new PublicCareersResponseDTO(
                new PublicTenantDTO(tenant.slug(), tenant.slug()), rows);
    }

    @Override
    @Transactional
    public CareersApplyResponseDTO applyToPublicCareers(CareersApplyRequest body) {
        if (body != null && body.website() != null && !body.website().isBlank()) {
            return new CareersApplyResponseDTO(true, null, null);
        }
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Application details are required.");
        }
        TenantContext tenant = resolveActiveTenant(body.tenant());
        // From here on every query/insert is RLS-restricted to this tenant.
        bindTenantRls(tenant.tenantId());

        JobOpening job =
                jobRepository
                        .findByIdAndTenantIdAndStatus(body.jobId(), tenant.tenantId(), "OPEN")
                        .orElseThrow(() -> RecruitmentServiceSupport.notFound(
                                "This role is no longer accepting applications."));

        String email = RecruitmentServiceSupport.lowerEmail(body.email());
        if (candidateRepository.existsByTenantIdAndJobOpeningIdAndEmail(tenant.tenantId(), job.getId(), email)) {
            throw RecruitmentServiceSupport.conflict(
                    "An application for \"" + job.getTitle() + "\" with this email already exists.");
        }

        Instant now = Instant.now(clock);
        Candidate candidate = new Candidate();
        candidate.setTenantId(tenant.tenantId());
        candidate.setJobOpeningId(job.getId());
        candidate.setName(RecruitmentServiceSupport.trimToNull(body.name()));
        candidate.setEmail(email);
        candidate.setPhone(body.phone());
        candidate.setSource("careers_page");
        candidate.setSummary(body.coverNote());
        candidate.setStage("APPLIED");
        candidate.setAppliedAt(now);
        candidate.setUpdatedAt(now);
        try {
            candidate = candidateRepository.save(candidate);
        } catch (DataIntegrityViolationException ex) {
            throw RecruitmentServiceSupport.conflict(
                    "An application for \"" + job.getTitle() + "\" with this email already exists.");
        }
        return new CareersApplyResponseDTO(true, candidate.getId(), null);
    }

    /**
     * Switches the open transaction to the tenant's RLS scope. The tenant
     * registry lookup above must stay in platform scope (it is cross-tenant).
     * No-op when the binder is absent (plain unit tests).
     */
    private void bindTenantRls(String tenantId) {
        if (rlsBinder != null) {
            rlsBinder.bindCurrentTransaction(tenantId);
        }
    }

    private TenantContext resolveActiveTenant(String slug) {
        String canonical = slug == null ? null : slug.trim().toLowerCase(Locale.ROOT);
        if (canonical == null || canonical.isEmpty() || tenantRegistry == null) {
            throw RecruitmentServiceSupport.notFound("No company found for this address.");
        }
        return tenantRegistry
                .findBySlug(canonical)
                .filter(TenantContext::active)
                .orElseThrow(() -> RecruitmentServiceSupport.notFound(
                        "No company found for this address."));
    }
}
