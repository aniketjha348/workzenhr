package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.EmployeeFbpProof;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpProofRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link FbpProofService} — employee FBP proofs (V28),
 * following {@link FbpServiceImpl}'s shape: tenant-scoped finds (404 across
 * tenants), session-forced ESS employee, and service-side validation before
 * any write (claimed &gt; 0; approved &gt; 0 and &lt;= claimed — the V28
 * CHECKs pin the same rules at the DB).
 *
 * <p>Submit validation mirrors allocation writes: the plan must exist in
 * the tenant (404) and the component must be a live head of that plan
 * (400). Whether an allocation row exists for the head is deliberately NOT
 * required — a proof is evidence against the head/FY (it also gates the
 * exemption at compute time even if the allocation is later changed), and
 * the allocation amount is surfaced on the response only as a review hint.
 * An inactive plan still accepts proofs for the same reason (evidence can
 * be filed for a plan that was later deactivated; compute only applies
 * active-plan allocations, so such a proof simply never caps anything).</p>
 */
@Service
@Transactional(readOnly = true)
public class FbpProofServiceImpl implements FbpProofService {

    static final String STATUS_PENDING = "PENDING";
    static final String STATUS_APPROVED = "APPROVED";
    static final String STATUS_REJECTED = "REJECTED";

    private static final Set<String> STATUSES = Set.of(STATUS_PENDING, STATUS_APPROVED, STATUS_REJECTED);

    private final EmployeeFbpProofRepository proofRepository;
    private final FbpPlanRepository planRepository;
    private final FbpPlanComponentRepository planComponentRepository;
    private final SalaryComponentRepository componentRepository;
    private final EmployeeFbpAllocationRepository allocationRepository;

    public FbpProofServiceImpl(EmployeeFbpProofRepository proofRepository,
                               FbpPlanRepository planRepository,
                               FbpPlanComponentRepository planComponentRepository,
                               SalaryComponentRepository componentRepository,
                               EmployeeFbpAllocationRepository allocationRepository) {
        this.proofRepository = proofRepository;
        this.planRepository = planRepository;
        this.planComponentRepository = planComponentRepository;
        this.componentRepository = componentRepository;
        this.allocationRepository = allocationRepository;
    }

    // ------------------------------------------------------------------
    // ESS self-service
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public FbpProofResponse submitOwnProof(String tenantId, String sessionEmployeeId, String actorEmail,
                                           FbpProofSubmitRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = requireSessionEmployee(sessionEmployeeId);
        String fy = PayrollMapper.trimToNull(request == null ? null : request.financialYear());
        if (fy == null) {
            throw PayrollMapper.invalid("Financial year is required.");
        }
        BigDecimal claimed = request == null ? null : request.claimedAmount();
        if (claimed == null || claimed.signum() <= 0) {
            throw PayrollMapper.invalid("Claimed amount must be greater than zero.");
        }
        String planId = PayrollMapper.trimToNull(request.planId());
        if (planId == null) {
            throw PayrollMapper.invalid("FBP plan is required.");
        }
        FbpPlan plan = findPlan(tenant, planId);
        String componentId = PayrollMapper.trimToNull(request.componentId());
        if (componentId == null) {
            throw PayrollMapper.invalid("FBP proof component is required.");
        }
        requirePlanHead(tenant, plan, componentId);

        EmployeeFbpProof proof = proofRepository
                .findByTenantIdAndEmployeeIdAndComponentIdAndFinancialYear(tenant, employee, componentId, fy)
                .orElse(null);
        if (proof != null && STATUS_APPROVED.equals(proof.getStatus())) {
            throw PayrollMapper.conflict("An approved FBP proof already exists for this head and "
                    + "financial year; it cannot be resubmitted.");
        }
        LocalDateTime now = LocalDateTime.now();
        if (proof == null) {
            proof = new EmployeeFbpProof();
            proof.setTenantId(tenant);
            proof.setEmployeeId(employee);
            proof.setCreatedAt(now);
        } else {
            // PENDING resubmit edits the claim in place; REJECTED resubmit
            // returns the same row to PENDING with the review trail cleared
            // (one row per head/FY — this is the resubmission, not a loss of
            // a second proof). A soft-deleted row resurrects the same way.
            proof.setApprovedAmount(null);
            proof.setReviewedBy(null);
            proof.setReviewNote(null);
            proof.setReviewedAt(null);
            proof.setDeletedAt(null);
        }
        proof.setPlanId(plan.getId());
        proof.setComponentId(componentId);
        proof.setFinancialYear(fy);
        proof.setClaimedAmount(claimed);
        proof.setStatus(STATUS_PENDING);
        proof.setSubmittedBy(PayrollMapper.trimToNull(actorEmail));
        proof.setUpdatedAt(now);
        return toResponse(proofRepository.save(proof));
    }

    @Override
    public List<FbpProofResponse> listOwnProofs(String tenantId, String sessionEmployeeId,
                                                 String financialYear) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = requireSessionEmployee(sessionEmployeeId);
        String fy = PayrollMapper.trimToNull(financialYear);
        List<EmployeeFbpProof> rows = fy == null
                ? proofRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescComponentIdAsc(
                        tenant, employee)
                : proofRepository.findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        tenant, employee, fy);
        return rows == null ? List.of() : rows.stream().map(this::toResponse).toList();
    }

    // ------------------------------------------------------------------
    // HR queue + review
    // ------------------------------------------------------------------

    @Override
    public List<FbpProofResponse> listProofs(String tenantId, String employeeId, String financialYear,
                                             String status) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = PayrollMapper.trimToNull(employeeId);
        String fy = PayrollMapper.trimToNull(financialYear);
        String wanted = PayrollMapper.trimToNull(status);
        if (wanted != null) {
            wanted = wanted.toUpperCase(java.util.Locale.ROOT);
            if (!STATUSES.contains(wanted)) {
                throw PayrollMapper.invalid("Unknown FBP proof status '" + status
                        + "'; expected PENDING, APPROVED or REJECTED.");
            }
        }
        List<EmployeeFbpProof> rows = employee == null
                ? proofRepository.findByTenantIdAndDeletedAtIsNullOrderByEmployeeIdAscFinancialYearDescComponentIdAsc(
                        tenant)
                : proofRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescComponentIdAsc(
                        tenant, employee);
        String wantedStatus = wanted;
        return rows == null ? List.of() : rows.stream()
                .filter(p -> fy == null || fy.equals(p.getFinancialYear()))
                .filter(p -> wantedStatus == null || wantedStatus.equals(p.getStatus()))
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public FbpProofResponse approveProof(String tenantId, String actorEmail, String proofId,
                                         FbpProofReviewRequest request) {
        EmployeeFbpProof proof = findProof(tenantId, proofId);
        requirePending(proof);
        BigDecimal claimed = PayrollMapper.zeroIfNull(proof.getClaimedAmount());
        BigDecimal approved = request == null || request.approvedAmount() == null
                ? claimed : request.approvedAmount();
        if (approved.signum() <= 0) {
            throw PayrollMapper.invalid("Approved amount must be greater than zero.");
        }
        if (approved.compareTo(claimed) > 0) {
            throw PayrollMapper.invalid("Approved amount cannot exceed the claimed amount ("
                    + claimed.toPlainString() + ").");
        }
        applyReview(proof, actorEmail, request, STATUS_APPROVED, approved);
        return toResponse(proofRepository.save(proof));
    }

    @Override
    @Transactional
    public FbpProofResponse rejectProof(String tenantId, String actorEmail, String proofId,
                                        FbpProofReviewRequest request) {
        EmployeeFbpProof proof = findProof(tenantId, proofId);
        requirePending(proof);
        applyReview(proof, actorEmail, request, STATUS_REJECTED, null);
        return toResponse(proofRepository.save(proof));
    }

    private void applyReview(EmployeeFbpProof proof, String actorEmail, FbpProofReviewRequest request,
                             String status, BigDecimal approvedAmount) {
        LocalDateTime now = LocalDateTime.now();
        proof.setStatus(status);
        proof.setApprovedAmount(approvedAmount);
        proof.setReviewedBy(PayrollMapper.trimToNull(actorEmail));
        proof.setReviewNote(request == null ? null : PayrollMapper.trimToNull(request.reviewNote()));
        proof.setReviewedAt(now);
        proof.setUpdatedAt(now);
    }

    private static void requirePending(EmployeeFbpProof proof) {
        if (!STATUS_PENDING.equals(proof.getStatus())) {
            throw PayrollMapper.conflict("FBP proof " + proof.getId() + " is already "
                    + proof.getStatus() + " and cannot be reviewed again.");
        }
    }

    // ------------------------------------------------------------------
    // Finds / validation mirrors
    // ------------------------------------------------------------------

    private EmployeeFbpProof findProof(String tenantId, String proofId) {
        String tenant = PayrollMapper.tenant(tenantId);
        String id = PayrollMapper.trimToNull(proofId);
        if (id == null) {
            throw PayrollMapper.invalid("FBP proof id is required.");
        }
        return proofRepository.findByTenantIdAndIdAndDeletedAtIsNull(tenant, id)
                .orElseThrow(() -> PayrollMapper.notFound("FBP proof"));
    }

    private FbpPlan findPlan(String tenant, String planId) {
        return planRepository.findByTenantIdAndIdAndDeletedAtIsNull(tenant, planId)
                .orElseThrow(() -> PayrollMapper.notFound("FBP plan"));
    }

    /**
     * The component must be a live head of the plan and its salary component
     * must still exist live in the tenant (400 either way — the same posture
     * as allocation writes in {@link FbpServiceImpl}).
     */
    private void requirePlanHead(String tenant, FbpPlan plan, String componentId) {
        boolean head = planComponentRepository
                .findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant, plan.getId()).stream()
                .anyMatch(row -> componentId.equals(row.getComponentId()));
        if (!head) {
            throw PayrollMapper.invalid("Component " + componentId
                    + " is not part of FBP plan '" + plan.getName() + "'.");
        }
        if (componentsById(tenant).get(componentId) == null) {
            throw PayrollMapper.invalid("FBP plan references a missing or deleted salary component ("
                    + componentId + "); fix the plan before submitting proofs.");
        }
    }

    private static String requireSessionEmployee(String sessionEmployeeId) {
        String employee = PayrollMapper.trimToNull(sessionEmployeeId);
        if (employee == null) {
            throw PayrollMapper.invalid(
                    "The signed-in user is not linked to an employee profile; FBP proof self-service needs one.");
        }
        return employee;
    }

    private Map<String, SalaryComponent> componentsById(String tenant) {
        Map<String, SalaryComponent> byId = new java.util.HashMap<>();
        List<SalaryComponent> components = componentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant);
        if (components != null) {
            for (SalaryComponent component : components) {
                if (component != null && component.getId() != null) {
                    byId.put(component.getId(), component);
                }
            }
        }
        return byId;
    }

    private FbpProofResponse toResponse(EmployeeFbpProof proof) {
        SalaryComponent component = proof.getComponentId() == null ? null
                : componentsById(proof.getTenantId()).get(proof.getComponentId());
        BigDecimal allocatedMonthly = allocationRepository
                .findByTenantIdAndEmployeeIdAndPlanIdAndComponentIdAndFinancialYear(
                        proof.getTenantId(), proof.getEmployeeId(), proof.getPlanId(),
                        proof.getComponentId(), proof.getFinancialYear())
                .map(EmployeeFbpAllocation::getMonthlyAmount)
                .orElse(null);
        return new FbpProofResponse(proof.getId(), proof.getEmployeeId(), proof.getPlanId(),
                proof.getComponentId(), component == null ? null : component.getKey(),
                component == null ? null : component.getCategory(), proof.getFinancialYear(),
                proof.getClaimedAmount(), proof.getApprovedAmount(), allocatedMonthly,
                proof.getStatus(), proof.getReviewNote(), proof.getSubmittedBy(), proof.getReviewedBy(),
                proof.getReviewedAt(), proof.getCreatedAt(), proof.getUpdatedAt());
    }
}
