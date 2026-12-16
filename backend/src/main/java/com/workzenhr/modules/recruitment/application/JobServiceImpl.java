package com.workzenhr.modules.recruitment.application;

import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.domain.RecruitmentLogic;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Job openings — port of TS {@code job.service.server.ts}.
 *
 * <p>Preserved semantics: new jobs start {@code OPEN}; {@code employmentType} defaults to
 * {@code FULL_TIME} and {@code workMode} to {@code ONSITE} (entity + TS zod defaults);
 * salary band validated via {@link RecruitmentLogic#isValidSalaryRange} on create and on
 * the merged patch band; {@code CLOSED} stamps {@code closedAt=now}, {@code OPEN} clears it
 * (any other status leaves it untouched, as in TS); list rows carry per-stage candidate
 * counts. TS enforces <em>no</em> duplicate-title guard, so none is invented here.</p>
 *
 * <p>Deferred cross-module work (not faked, and imports of other business modules are not
 * allowed here): department-existence/name lookup (organization module) and tenant audit
 * writes. {@code departmentId} is stored as the scalar the TS unchecked input used.</p>
 */
@Service
@Transactional(readOnly = true)
public class JobServiceImpl implements JobService {

    private final JobOpeningRepository jobRepository;
    private final CandidateRepository candidateRepository;
    private final Clock clock;

    @Autowired
    public JobServiceImpl(JobOpeningRepository jobRepository, CandidateRepository candidateRepository) {
        this(jobRepository, candidateRepository, Clock.systemUTC());
    }

    JobServiceImpl(JobOpeningRepository jobRepository, CandidateRepository candidateRepository, Clock clock) {
        this.jobRepository = jobRepository;
        this.candidateRepository = candidateRepository;
        this.clock = clock;
    }

    @Override
    public PagedResponse<JobOpeningDTO> listJobs(JobActorContext ctx, String status, int page, int pageSize) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        int normalizedPage = RecruitmentServiceSupport.normalizePage(page);
        int normalizedSize = RecruitmentServiceSupport.normalizePageSize(pageSize, 50);
        Pageable pageable = RecruitmentServiceSupport.pageable(page, pageSize, 50);
        String statusFilter = RecruitmentServiceSupport.trimToNull(status);

        Page<JobOpening> result =
                statusFilter == null
                        ? jobRepository.findAllByTenantIdOrderByPostedAtDesc(tenantId, pageable)
                        : jobRepository.findAllByTenantIdAndStatusOrderByPostedAtDesc(
                                tenantId, statusFilter, pageable);

        List<JobOpening> jobs = result.getContent();
        Map<String, Map<String, Long>> countsByJob = new HashMap<>();
        if (!jobs.isEmpty()) {
            List<String> jobIds = jobs.stream().map(JobOpening::getId).toList();
            for (Object[] row : candidateRepository.groupCandidateCountsByJob(tenantId, jobIds)) {
                String jobId = (String) row[0];
                String stage = (String) row[1];
                long count = ((Number) row[2]).longValue();
                countsByJob.computeIfAbsent(jobId, ignored -> new HashMap<>()).put(stage, count);
            }
        }

        List<JobOpeningDTO> rows =
                jobs.stream()
                        .map(job -> RecruitmentServiceSupport.toJobDTO(
                                job, countsByJob.getOrDefault(job.getId(), Map.of())))
                        .toList();
        return new PagedResponse<>(rows, result.getTotalElements(), normalizedPage, normalizedSize);
    }

    @Override
    @Transactional
    public JobOpeningDTO createJob(JobActorContext ctx, JobCreateRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Job opening details are required.");
        }
        if (!RecruitmentLogic.isValidSalaryRange(body.minSalary(), body.maxSalary())) {
            throw RecruitmentServiceSupport.validation("maxSalary must be greater than or equal to minSalary.");
        }

        Instant now = Instant.now(clock);
        JobOpening job = new JobOpening();
        job.setTenantId(tenantId);
        job.setTitle(RecruitmentServiceSupport.trimToNull(body.title()));
        job.setDepartmentId(RecruitmentServiceSupport.trimToNull(body.departmentId()));
        job.setLocation(RecruitmentServiceSupport.trimToNull(body.location()));
        job.setEmploymentType(
                body.employmentType() != null ? body.employmentType() : "FULL_TIME");
        job.setWorkMode(body.workMode() != null ? body.workMode() : "ONSITE");
        job.setOpenings(body.openings() != null ? body.openings() : 1);
        job.setMinSalary(body.minSalary());
        job.setMaxSalary(body.maxSalary());
        job.setDescription(body.description());
        job.setStatus("OPEN");
        job.setPostedAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        job = jobRepository.save(job);
        return RecruitmentServiceSupport.toJobDTO(job);
    }

    @Override
    @Transactional
    public JobOpeningDTO patchJob(JobActorContext ctx, String id, JobPatchRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        JobOpening job =
                jobRepository
                        .findByIdAndTenantId(id, tenantId)
                        .orElseThrow(() -> RecruitmentServiceSupport.notFound("Job opening not found."));
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Job opening changes are required.");
        }

        Integer effectiveMin = body.minSalary() != null ? body.minSalary() : job.getMinSalary();
        Integer effectiveMax = body.maxSalary() != null ? body.maxSalary() : job.getMaxSalary();
        if (!RecruitmentLogic.isValidSalaryRange(effectiveMin, effectiveMax)) {
            throw RecruitmentServiceSupport.validation("maxSalary must be greater than or equal to minSalary.");
        }

        if (body.title() != null) {
            job.setTitle(body.title().trim());
        }
        if (body.departmentId() != null) {
            job.setDepartmentId(body.departmentId().trim());
        }
        if (body.location() != null) {
            job.setLocation(body.location());
        }
        if (body.employmentType() != null) {
            job.setEmploymentType(body.employmentType());
        }
        if (body.workMode() != null) {
            job.setWorkMode(body.workMode());
        }
        if (body.openings() != null) {
            job.setOpenings(body.openings());
        }
        if (body.minSalary() != null) {
            job.setMinSalary(body.minSalary());
        }
        if (body.maxSalary() != null) {
            job.setMaxSalary(body.maxSalary());
        }
        if (body.description() != null) {
            job.setDescription(body.description());
        }
        if (body.status() != null) {
            job.setStatus(body.status());
            if ("CLOSED".equals(body.status())) {
                job.setClosedAt(Instant.now(clock));
            } else if ("OPEN".equals(body.status())) {
                job.setClosedAt(null);
            }
        }
        job.setUpdatedAt(Instant.now(clock));
        job = jobRepository.save(job);
        return RecruitmentServiceSupport.toJobDTO(job);
    }
}
