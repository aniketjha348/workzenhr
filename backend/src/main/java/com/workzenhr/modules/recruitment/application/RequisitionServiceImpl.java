package com.workzenhr.modules.recruitment.application;

import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.domain.JobRequisition;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobRequisitionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Requisitions (issue #112).
 *
 * <p>State machine: PENDING → APPROVED (creates an OPEN job opening with the
 * requested headcount and budget ceiling) or REJECTED; APPROVED → CLOSED.
 * Closing a requisition deliberately does not close the linked opening: the
 * opening has its own lifecycle. Only PENDING requisitions are editable, so an
 * approved request can never drift from the opening it produced.</p>
 */
@Service
@Transactional(readOnly = true)
public class RequisitionServiceImpl implements RequisitionService {

    private final JobRequisitionRepository requisitionRepository;
    private final JobOpeningRepository jobRepository;
    private final Clock clock;

    @Autowired
    public RequisitionServiceImpl(
            JobRequisitionRepository requisitionRepository, JobOpeningRepository jobRepository) {
        this(requisitionRepository, jobRepository, Clock.systemUTC());
    }

    RequisitionServiceImpl(
            JobRequisitionRepository requisitionRepository, JobOpeningRepository jobRepository, Clock clock) {
        this.requisitionRepository = requisitionRepository;
        this.jobRepository = jobRepository;
        this.clock = clock;
    }

    @Override
    public RequisitionListResponse listRequisitions(JobActorContext ctx) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        List<JobRequisition> rows = requisitionRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        Map<String, String> titleByJobId = new HashMap<>();
        return new RequisitionListResponse(rows.stream().map(row -> toDTO(row, tenantId, titleByJobId)).toList());
    }

    @Override
    @Transactional
    public RequisitionDTO createRequisition(JobActorContext ctx, RequisitionCreateRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        if (body == null) {
            throw RecruitmentServiceSupport.validation("Requisition details are required.");
        }
        Instant now = Instant.now(clock);
        JobRequisition requisition = new JobRequisition();
        requisition.setTenantId(tenantId);
        requisition.setTitle(body.title().trim());
        requisition.setDepartmentId(RecruitmentServiceSupport.trimToNull(body.departmentId()));
        requisition.setHeadcount(body.headcount() != null ? body.headcount() : 1);
        requisition.setBudgetMax(body.budgetMax());
        requisition.setNotes(RecruitmentServiceSupport.trimToNull(body.notes()));
        requisition.setStatus("PENDING");
        requisition.setRequestedBy(ctx == null ? null : ctx.actorEmail());
        requisition.setCreatedAt(now);
        requisition.setUpdatedAt(now);
        JobRequisition saved = requisitionRepository.save(requisition);
        return toDTO(saved, tenantId, new HashMap<>());
    }

    @Override
    @Transactional
    public RequisitionDTO patchRequisition(JobActorContext ctx, String id, RequisitionPatchRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        JobRequisition requisition = findPending(tenantId, id);
        applyEdits(requisition, body);
        requisition.setUpdatedAt(Instant.now(clock));
        return toDTO(requisitionRepository.save(requisition), tenantId, new HashMap<>());
    }

    @Override
    @Transactional
    public RequisitionDTO approveRequisition(JobActorContext ctx, String id, RequisitionPatchRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        JobRequisition requisition = findPending(tenantId, id);
        Instant now = Instant.now(clock);

        JobOpening opening = new JobOpening();
        opening.setTenantId(tenantId);
        opening.setTitle(requisition.getTitle());
        opening.setDepartmentId(requisition.getDepartmentId());
        opening.setOpenings(requisition.getHeadcount());
        opening.setMaxSalary(requisition.getBudgetMax());
        opening.setStatus("OPEN");
        opening.setEmploymentType("FULL_TIME");
        opening.setWorkMode("ONSITE");
        opening.setPostedAt(now);
        opening.setCreatedAt(now);
        opening.setUpdatedAt(now);
        opening = jobRepository.save(opening);

        requisition.setStatus("APPROVED");
        requisition.setJobOpeningId(opening.getId());
        requisition.setDecidedBy(ctx == null ? null : ctx.actorEmail());
        requisition.setDecidedAt(now);
        if (body != null && body.decisionNote() != null) {
            requisition.setDecisionNote(RecruitmentServiceSupport.trimToNull(body.decisionNote()));
        }
        requisition.setUpdatedAt(now);
        return toDTO(requisitionRepository.save(requisition), tenantId, new HashMap<>());
    }

    @Override
    @Transactional
    public RequisitionDTO rejectRequisition(JobActorContext ctx, String id, RequisitionPatchRequest body) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        JobRequisition requisition = findPending(tenantId, id);
        Instant now = Instant.now(clock);
        requisition.setStatus("REJECTED");
        requisition.setDecidedBy(ctx == null ? null : ctx.actorEmail());
        requisition.setDecidedAt(now);
        if (body != null && body.decisionNote() != null) {
            requisition.setDecisionNote(RecruitmentServiceSupport.trimToNull(body.decisionNote()));
        }
        requisition.setUpdatedAt(now);
        return toDTO(requisitionRepository.save(requisition), tenantId, new HashMap<>());
    }

    @Override
    @Transactional
    public RequisitionDTO closeRequisition(JobActorContext ctx, String id) {
        String tenantId = RecruitmentServiceSupport.requireTenantId(ctx == null ? null : ctx.tenantId());
        JobRequisition requisition = requisitionRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> RecruitmentServiceSupport.notFound("Requisition not found."));
        if (!"APPROVED".equals(requisition.getStatus())) {
            throw RecruitmentServiceSupport.conflict(
                    "Only an approved requisition can be closed (current: " + requisition.getStatus() + ").");
        }
        requisition.setStatus("CLOSED");
        requisition.setUpdatedAt(Instant.now(clock));
        return toDTO(requisitionRepository.save(requisition), tenantId, new HashMap<>());
    }

    private JobRequisition findPending(String tenantId, String id) {
        JobRequisition requisition = requisitionRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> RecruitmentServiceSupport.notFound("Requisition not found."));
        if (!"PENDING".equals(requisition.getStatus())) {
            throw RecruitmentServiceSupport.conflict(
                    "Only a pending requisition can be decided or edited (current: "
                            + requisition.getStatus() + ").");
        }
        return requisition;
    }

    private void applyEdits(JobRequisition requisition, RequisitionPatchRequest body) {
        if (body == null) {
            return;
        }
        if (body.title() != null && !body.title().isBlank()) {
            requisition.setTitle(body.title().trim());
        }
        if (body.departmentId() != null) {
            requisition.setDepartmentId(RecruitmentServiceSupport.trimToNull(body.departmentId()));
        }
        if (body.headcount() != null) {
            requisition.setHeadcount(body.headcount());
        }
        if (body.budgetMax() != null) {
            requisition.setBudgetMax(body.budgetMax());
        }
        if (body.notes() != null) {
            requisition.setNotes(RecruitmentServiceSupport.trimToNull(body.notes()));
        }
        if (body.decisionNote() != null) {
            requisition.setDecisionNote(RecruitmentServiceSupport.trimToNull(body.decisionNote()));
        }
    }

    private RequisitionDTO toDTO(JobRequisition row, String tenantId, Map<String, String> titleByJobId) {
        String openingTitle = null;
        if (row.getJobOpeningId() != null) {
            openingTitle = titleByJobId.computeIfAbsent(
                    row.getJobOpeningId(),
                    jobId -> jobRepository.findByIdAndTenantId(jobId, tenantId)
                            .map(JobOpening::getTitle)
                            .orElse(null));
        }
        return new RequisitionDTO(
                row.getId(),
                row.getTitle(),
                row.getDepartmentId(),
                row.getHeadcount(),
                row.getBudgetMax(),
                row.getStatus(),
                row.getJobOpeningId(),
                openingTitle,
                row.getRequestedBy(),
                row.getDecidedBy(),
                RecruitmentServiceSupport.iso(row.getDecidedAt()),
                row.getDecisionNote(),
                row.getNotes(),
                RecruitmentServiceSupport.iso(row.getCreatedAt()),
                RecruitmentServiceSupport.iso(row.getUpdatedAt()));
    }
}
