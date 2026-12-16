package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.EmployeeFbpProof;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpProofRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * FBP proof service tests (slice T1): ESS session forcing, the
 * PENDING-upsert / REJECTED-resubmit / APPROVED-409 submit rules, HR review
 * validation (approved &gt; 0 and &lt;= claimed, terminal-proof 409) and
 * tenant-scoped 404s. Repositories are mocked with the module's usual style.
 */
class FbpProofServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String PLAN_ID = "plan-1";
    private static final String FY = "2026-27";

    private final EmployeeFbpProofRepository proofRepository = mock(EmployeeFbpProofRepository.class);
    private final FbpPlanRepository planRepository = mock(FbpPlanRepository.class);
    private final FbpPlanComponentRepository planComponentRepository = mock(FbpPlanComponentRepository.class);
    private final SalaryComponentRepository componentRepository = mock(SalaryComponentRepository.class);
    private final EmployeeFbpAllocationRepository allocationRepository = mock(EmployeeFbpAllocationRepository.class);
    private final FbpProofServiceImpl service = new FbpProofServiceImpl(proofRepository, planRepository,
            planComponentRepository, componentRepository, allocationRepository);

    @BeforeEach
    void stubSavesAndCatalogue() {
        when(proofRepository.save(any(EmployeeFbpProof.class))).thenAnswer(inv -> {
            EmployeeFbpProof proof = inv.getArgument(0);
            if (proof.getId() == null) {
                proof.setId("proof-1");
            }
            return proof;
        });
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(anyString()))
                .thenReturn(List.of(fuelComponent(), conveyanceComponent()));
        when(planComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                anyString(), eq(PLAN_ID))).thenReturn(List.of(
                planComponent("comp-fuel", "8000", 1),
                planComponent("comp-conv", "1600", 2)));
        when(planRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, PLAN_ID))
                .thenReturn(Optional.of(activePlan()));
        when(allocationRepository.findByTenantIdAndEmployeeIdAndPlanIdAndComponentIdAndFinancialYear(
                anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private static SalaryComponent component(String id, String key, String category) {
        SalaryComponent component = new SalaryComponent();
        component.setId(id);
        component.setTenantId(TENANT);
        component.setKey(key);
        component.setName(key);
        component.setCategory(category);
        component.setIsTaxable(false);
        component.setDefaultKind("FIXED");
        return component;
    }

    private static SalaryComponent fuelComponent() {
        return component("comp-fuel", "FUEL", "REIMBURSEMENT");
    }

    private static SalaryComponent conveyanceComponent() {
        return component("comp-conv", "CONVEYANCE", "EARNING");
    }

    private static FbpPlanComponent planComponent(String componentId, String limit, int sortOrder) {
        FbpPlanComponent row = new FbpPlanComponent();
        row.setTenantId(TENANT);
        row.setPlanId(PLAN_ID);
        row.setComponentId(componentId);
        row.setMonthlyLimit(new BigDecimal(limit));
        row.setRestrictOverride(false);
        row.setSortOrder(sortOrder);
        return row;
    }

    private static FbpPlan activePlan() {
        FbpPlan plan = new FbpPlan();
        plan.setId(PLAN_ID);
        plan.setTenantId(TENANT);
        plan.setName("Standard FBP");
        plan.setIsActive(true);
        return plan;
    }

    private static EmployeeFbpProof proof(String id, String employeeId, String componentId,
                                          String claimed, String status) {
        EmployeeFbpProof proof = new EmployeeFbpProof();
        proof.setId(id);
        proof.setTenantId(TENANT);
        proof.setEmployeeId(employeeId);
        proof.setPlanId(PLAN_ID);
        proof.setComponentId(componentId);
        proof.setFinancialYear(FY);
        proof.setClaimedAmount(new BigDecimal(claimed));
        proof.setStatus(status);
        return proof;
    }

    private void stubExistingProof(EmployeeFbpProof existing) {
        when(proofRepository.findByTenantIdAndEmployeeIdAndComponentIdAndFinancialYear(
                TENANT, "emp-self", "comp-fuel", FY)).thenReturn(Optional.ofNullable(existing));
    }

    // ------------------------------------------------------------------
    // ESS submit
    // ------------------------------------------------------------------

    @Test
    void submitCreatesPendingProofForcedToSessionEmployee() {
        stubExistingProof(null);

        FbpProofResponse response = service.submitOwnProof(TENANT, "emp-self", "emp@x",
                new FbpProofSubmitRequest(PLAN_ID, "comp-fuel", new BigDecimal("6000"), FY));

        assertThat(response.employeeId()).isEqualTo("emp-self");
        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.claimedAmount()).isEqualByComparingTo("6000");
        assertThat(response.approvedAmount()).isNull();
        assertThat(response.componentKey()).isEqualTo("FUEL");
        assertThat(response.category()).isEqualTo("REIMBURSEMENT");
        ArgumentCaptor<EmployeeFbpProof> captor = ArgumentCaptor.forClass(EmployeeFbpProof.class);
        verify(proofRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getPlanId()).isEqualTo(PLAN_ID);
        assertThat(captor.getValue().getSubmittedBy()).isEqualTo("emp@x");
    }

    @Test
    void submitWhilePendingUpdatesClaimInPlace() {
        EmployeeFbpProof existing = proof("proof-9", "emp-self", "comp-fuel", "5000", "PENDING");
        stubExistingProof(existing);

        FbpProofResponse response = service.submitOwnProof(TENANT, "emp-self", "emp@x",
                new FbpProofSubmitRequest(PLAN_ID, "comp-fuel", new BigDecimal("7000"), FY));

        assertThat(response.id()).isEqualTo("proof-9");
        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.claimedAmount()).isEqualByComparingTo("7000");
    }

    @Test
    void submitAfterRejectionReturnsToPendingAndClearsReviewTrail() {
        EmployeeFbpProof existing = proof("proof-9", "emp-self", "comp-fuel", "5000", "REJECTED");
        existing.setApprovedAmount(null);
        existing.setReviewedBy("hr@x");
        existing.setReviewNote("blurry receipts");
        stubExistingProof(existing);

        FbpProofResponse response = service.submitOwnProof(TENANT, "emp-self", "emp@x",
                new FbpProofSubmitRequest(PLAN_ID, "comp-fuel", new BigDecimal("6500"), FY));

        assertThat(response.id()).isEqualTo("proof-9");
        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.claimedAmount()).isEqualByComparingTo("6500");
        assertThat(response.approvedAmount()).isNull();
        assertThat(response.reviewedBy()).isNull();
        assertThat(response.reviewNote()).isNull();
        assertThat(response.reviewedAt()).isNull();
    }

    @Test
    void submitAfterApprovalConflicts409WithoutSaving() {
        EmployeeFbpProof existing = proof("proof-9", "emp-self", "comp-fuel", "5000", "APPROVED");
        existing.setApprovedAmount(new BigDecimal("5000"));
        stubExistingProof(existing);

        assertThatThrownBy(() -> service.submitOwnProof(TENANT, "emp-self", "emp@x",
                new FbpProofSubmitRequest(PLAN_ID, "comp-fuel", new BigDecimal("6000"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex.getMessage()).contains("already exists");
                });
        verify(proofRepository, never()).save(any(EmployeeFbpProof.class));
    }

    @Test
    void submitValidationRejectsBadAmountsMissingYearUnknownPlanAndForeignHead() {
        stubExistingProof(null);
        // Zero / negative / missing claimed amounts.
        for (BigDecimal bad : new BigDecimal[] {BigDecimal.ZERO, new BigDecimal("-5"), null}) {
            assertThatThrownBy(() -> service.submitOwnProof(TENANT, "emp-self", "emp@x",
                    new FbpProofSubmitRequest(PLAN_ID, "comp-fuel", bad, FY)))
                    .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        }
        // Missing financial year.
        assertThatThrownBy(() -> service.submitOwnProof(TENANT, "emp-self", "emp@x",
                new FbpProofSubmitRequest(PLAN_ID, "comp-fuel", new BigDecimal("100"), " ")))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        // Component not a head of the plan.
        assertThatThrownBy(() -> service.submitOwnProof(TENANT, "emp-self", "emp@x",
                new FbpProofSubmitRequest(PLAN_ID, "comp-lta", new BigDecimal("100"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        // Unknown plan is tenant-scoped 404.
        when(planRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "plan-ghost"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.submitOwnProof(TENANT, "emp-self", "emp@x",
                new FbpProofSubmitRequest("plan-ghost", "comp-fuel", new BigDecimal("100"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(404));
        // No linked employee on the session: explicit 400, no writes.
        assertThatThrownBy(() -> service.submitOwnProof(TENANT, null, "emp@x",
                new FbpProofSubmitRequest(PLAN_ID, "comp-fuel", new BigDecimal("100"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        verify(proofRepository, never()).save(any(EmployeeFbpProof.class));
    }

    // ------------------------------------------------------------------
    // HR review
    // ------------------------------------------------------------------

    private EmployeeFbpProof stubPendingProof() {
        EmployeeFbpProof pending = proof("proof-1", "emp-1", "comp-fuel", "6000", "PENDING");
        when(proofRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "proof-1"))
                .thenReturn(Optional.of(pending));
        return pending;
    }

    @Test
    void approveDefaultsToClaimedAndRecordsReviewer() {
        stubPendingProof();

        FbpProofResponse response = service.approveProof(TENANT, "hr@x", "proof-1",
                new FbpProofReviewRequest(null, " receipts ok "));

        assertThat(response.status()).isEqualTo("APPROVED");
        assertThat(response.approvedAmount()).isEqualByComparingTo("6000");
        assertThat(response.reviewedBy()).isEqualTo("hr@x");
        assertThat(response.reviewNote()).isEqualTo("receipts ok");
        assertThat(response.reviewedAt()).isNotNull();
    }

    @Test
    void approvePartialAmountAtOrBelowClaimedPersists() {
        stubPendingProof();

        FbpProofResponse response = service.approveProof(TENANT, "hr@x", "proof-1",
                new FbpProofReviewRequest(new BigDecimal("3000"), null));

        assertThat(response.status()).isEqualTo("APPROVED");
        assertThat(response.approvedAmount()).isEqualByComparingTo("3000");
        assertThat(response.claimedAmount()).isEqualByComparingTo("6000");
    }

    @Test
    void approveRejectsAboveClaimedZeroAndNegativeWithoutSaving() {
        stubPendingProof();
        for (BigDecimal bad : new BigDecimal[] {new BigDecimal("6001"), BigDecimal.ZERO, new BigDecimal("-1")}) {
            assertThatThrownBy(() -> service.approveProof(TENANT, "hr@x", "proof-1",
                    new FbpProofReviewRequest(bad, null)))
                    .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        }
        verify(proofRepository, never()).save(any(EmployeeFbpProof.class));
    }

    @Test
    void reviewOfTerminalProofConflicts409AndUnknownProof404() {
        EmployeeFbpProof approved = proof("proof-2", "emp-1", "comp-fuel", "6000", "APPROVED");
        when(proofRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "proof-2"))
                .thenReturn(Optional.of(approved));
        assertThatThrownBy(() -> service.approveProof(TENANT, "hr@x", "proof-2", null))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(409));
        assertThatThrownBy(() -> service.rejectProof(TENANT, "hr@x", "proof-2", null))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(409));

        when(proofRepository.findByTenantIdAndIdAndDeletedAtIsNull(eq("tenant-b"), eq("proof-1")))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.approveProof("tenant-b", "hr@x", "proof-1", null))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(404));
        verify(proofRepository, never()).save(any(EmployeeFbpProof.class));
    }

    @Test
    void rejectClearsApprovedAmountAndRecordsNote() {
        stubPendingProof();

        FbpProofResponse response = service.rejectProof(TENANT, "hr@x", "proof-1",
                new FbpProofReviewRequest(new BigDecimal("100"), "insufficient evidence"));

        assertThat(response.status()).isEqualTo("REJECTED");
        assertThat(response.approvedAmount()).isNull();
        assertThat(response.reviewNote()).isEqualTo("insufficient evidence");
        assertThat(response.reviewedBy()).isEqualTo("hr@x");
        assertThat(response.reviewedAt()).isNotNull();
    }

    // ------------------------------------------------------------------
    // Lists
    // ------------------------------------------------------------------

    @Test
    void listOwnIsForcedToSessionEmployeeAndFiltersByYear() {
        when(proofRepository.findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                TENANT, "emp-self", FY)).thenReturn(List.of(
                proof("p1", "emp-self", "comp-fuel", "6000", "APPROVED"),
                proof("p2", "emp-self", "comp-conv", "1600", "PENDING")));
        when(proofRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescComponentIdAsc(
                TENANT, "emp-self")).thenReturn(List.of(
                proof("p1", "emp-self", "comp-fuel", "6000", "APPROVED"),
                proof("p0", "emp-self", "comp-fuel", "1000", "REJECTED")));

        assertThat(service.listOwnProofs(TENANT, "emp-self", FY))
                .extracting(FbpProofResponse::id).containsExactly("p1", "p2");
        assertThat(service.listOwnProofs(TENANT, "emp-self", null))
                .extracting(FbpProofResponse::id).containsExactly("p1", "p0");
        assertThatThrownBy(() -> service.listOwnProofs(TENANT, " ", FY))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
    }

    @Test
    void listProofsFiltersByEmployeeYearStatusAndRejectsBadStatus() {
        EmployeeFbpProof mine = proof("p1", "emp-1", "comp-fuel", "6000", "APPROVED");
        EmployeeFbpProof otherHead = proof("p2", "emp-1", "comp-conv", "1600", "PENDING");
        EmployeeFbpProof otherYear = proof("p3", "emp-1", "comp-fuel", "4000", "PENDING");
        otherYear.setFinancialYear("2025-26");
        when(proofRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescComponentIdAsc(
                TENANT, "emp-1")).thenReturn(List.of(mine, otherHead, otherYear));

        assertThat(service.listProofs(TENANT, "emp-1", FY, "APPROVED"))
                .extracting(FbpProofResponse::id).containsExactly("p1");
        assertThat(service.listProofs(TENANT, "emp-1", FY, null))
                .extracting(FbpProofResponse::id).containsExactly("p1", "p2");
        assertThat(service.listProofs(TENANT, "emp-1", null, "pending"))
                .extracting(FbpProofResponse::id).containsExactly("p2", "p3");
        assertThatThrownBy(() -> service.listProofs(TENANT, "emp-1", FY, "MAYBE"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
    }

    @Test
    void responseEnrichesAllocatedMonthlyWhenAllocationExists() {
        stubPendingProof();
        EmployeeFbpAllocation allocation = new EmployeeFbpAllocation();
        allocation.setMonthlyAmount(new BigDecimal("6000"));
        when(allocationRepository.findByTenantIdAndEmployeeIdAndPlanIdAndComponentIdAndFinancialYear(
                TENANT, "emp-1", PLAN_ID, "comp-fuel", FY)).thenReturn(Optional.of(allocation));

        FbpProofResponse response = service.approveProof(TENANT, "hr@x", "proof-1", null);

        assertThat(response.allocatedMonthly()).isEqualByComparingTo("6000");
    }
}
