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
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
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
 * FBP service tests: tenant scoping on every find, calculator-driven 400s
 * (over-limit, restrict-override, unknown/missing components, inactive
 * plan) and the ESS own-allocation forcing rule. Repositories are mocked
 * with the module's usual Mockito style; saves echo their argument (ids are
 * assigned where a test needs one).
 */
class FbpServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String PLAN_ID = "plan-1";
    private static final String FY = "2026-27";

    private final FbpPlanRepository planRepository = mock(FbpPlanRepository.class);
    private final FbpPlanComponentRepository planComponentRepository = mock(FbpPlanComponentRepository.class);
    private final EmployeeFbpAllocationRepository allocationRepository = mock(EmployeeFbpAllocationRepository.class);
    private final SalaryComponentRepository componentRepository = mock(SalaryComponentRepository.class);
    private final FbpServiceImpl service = new FbpServiceImpl(
            planRepository, planComponentRepository, allocationRepository, componentRepository);

    @BeforeEach
    void stubSaves() {
        when(planRepository.save(any(FbpPlan.class))).thenAnswer(inv -> {
            FbpPlan plan = inv.getArgument(0);
            if (plan.getId() == null) {
                plan.setId(PLAN_ID);
            }
            return plan;
        });
        when(planComponentRepository.save(any(FbpPlanComponent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(allocationRepository.save(any(EmployeeFbpAllocation.class))).thenAnswer(inv -> {
            EmployeeFbpAllocation allocation = inv.getArgument(0);
            if (allocation.getId() == null) {
                allocation.setId("alloc-1");
            }
            return allocation;
        });
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(anyString()))
                .thenReturn(List.of(fuelComponent(), conveyanceComponent(), driverComponent()));
        when(planComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                anyString(), eq(PLAN_ID))).thenReturn(List.of(
                planComponent("comp-fuel", "8000", false, 1),
                planComponent("comp-conv", "1600", false, 2),
                planComponent("comp-driver", "12000", true, 3)));
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private static SalaryComponent component(String id, String key, String category, boolean taxable) {
        SalaryComponent component = new SalaryComponent();
        component.setId(id);
        component.setTenantId(TENANT);
        component.setKey(key);
        component.setName(key);
        component.setCategory(category);
        component.setIsTaxable(taxable);
        component.setDefaultKind("FIXED");
        return component;
    }

    private static SalaryComponent fuelComponent() {
        return component("comp-fuel", "FUEL", "REIMBURSEMENT", false);
    }

    private static SalaryComponent conveyanceComponent() {
        return component("comp-conv", "CONVEYANCE", "EARNING", true);
    }

    private static SalaryComponent driverComponent() {
        return component("comp-driver", "DRIVER", "REIMBURSEMENT", false);
    }

    private static FbpPlanComponent planComponent(String componentId, String limit, boolean restrict, int sortOrder) {
        FbpPlanComponent row = new FbpPlanComponent();
        row.setTenantId(TENANT);
        row.setPlanId(PLAN_ID);
        row.setComponentId(componentId);
        row.setMonthlyLimit(limit == null ? null : new BigDecimal(limit));
        row.setRestrictOverride(restrict);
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

    private void stubPlan(FbpPlan plan) {
        when(planRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, PLAN_ID)).thenReturn(Optional.of(plan));
    }

    // ------------------------------------------------------------------
    // Plan CRUD
    // ------------------------------------------------------------------

    @Test
    void createPlanPersistsTenantScopedHeads() {
        FbpPlanResponse response = service.createPlan(TENANT, "hr@x", new FbpPlanCreateRequest(
                "Standard FBP", "desc", true, List.of(
                new FbpPlanComponentRequest("comp-fuel", new BigDecimal("8000"), false, 1),
                new FbpPlanComponentRequest("comp-conv", new BigDecimal("1600"), null, 2))));

        assertThat(response.name()).isEqualTo("Standard FBP");
        ArgumentCaptor<FbpPlan> planCaptor = ArgumentCaptor.forClass(FbpPlan.class);
        verify(planRepository).save(planCaptor.capture());
        assertThat(planCaptor.getValue().getTenantId()).isEqualTo(TENANT);
        ArgumentCaptor<FbpPlanComponent> headCaptor = ArgumentCaptor.forClass(FbpPlanComponent.class);
        verify(planComponentRepository, org.mockito.Mockito.times(2)).save(headCaptor.capture());
        assertThat(headCaptor.getAllValues()).allSatisfy(head -> {
            assertThat(head.getTenantId()).isEqualTo(TENANT);
            assertThat(head.getPlanId()).isEqualTo(PLAN_ID);
        });
    }

    @Test
    void createPlanRejectsMissingComponentDuplicateAndUnlimitedRestrict() {
        assertThatThrownBy(() -> service.createPlan(TENANT, "hr@x", new FbpPlanCreateRequest(
                "P", null, true, List.of(new FbpPlanComponentRequest("comp-ghost", new BigDecimal("1"), false, 1)))))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));

        assertThatThrownBy(() -> service.createPlan(TENANT, "hr@x", new FbpPlanCreateRequest(
                "P", null, true, List.of(
                        new FbpPlanComponentRequest("comp-fuel", new BigDecimal("8000"), false, 1),
                        new FbpPlanComponentRequest("comp-fuel", new BigDecimal("8000"), false, 2)))))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));

        // Restrict-override without a limit: there is no max to take.
        assertThatThrownBy(() -> service.createPlan(TENANT, "hr@x", new FbpPlanCreateRequest(
                "P", null, true, List.of(new FbpPlanComponentRequest("comp-fuel", null, true, 1)))))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));

        verify(planRepository, never()).save(any(FbpPlan.class));
    }

    @Test
    void getPlanIsTenantScoped404AcrossTenants() {
        when(planRepository.findByTenantIdAndIdAndDeletedAtIsNull(eq("tenant-b"), eq(PLAN_ID)))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getPlan("tenant-b", PLAN_ID))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(404));
    }

    @Test
    void updatePlanRejectsBlankName() {
        stubPlan(activePlan());
        assertThatThrownBy(() -> service.updatePlan(TENANT, "hr@x", PLAN_ID,
                new FbpPlanPatchRequest("  ", null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
    }

    // ------------------------------------------------------------------
    // Allocation writes (calculator validation)
    // ------------------------------------------------------------------

    @Test
    void upsertAllocationWithinLimitPersistsAndResurrects() {
        stubPlan(activePlan());
        when(allocationRepository.findByTenantIdAndEmployeeIdAndPlanIdAndComponentIdAndFinancialYear(
                TENANT, "emp-1", PLAN_ID, "comp-fuel", FY)).thenReturn(Optional.empty());

        EmployeeFbpAllocationResponse response = service.upsertAllocation(TENANT, "hr@x", PLAN_ID,
                new FbpAllocationUpsertRequest("emp-1", "comp-fuel", new BigDecimal("8000"), FY));

        assertThat(response.employeeId()).isEqualTo("emp-1");
        assertThat(response.monthlyAmount()).isEqualByComparingTo(new BigDecimal("8000"));
        ArgumentCaptor<EmployeeFbpAllocation> captor = ArgumentCaptor.forClass(EmployeeFbpAllocation.class);
        verify(allocationRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getFinancialYear()).isEqualTo(FY);
        assertThat(captor.getValue().getDeletedAt()).isNull();
    }

    @Test
    void upsertAllocationRejectsOverLimitRestrictPartialUnknownAndInactive() {
        stubPlan(activePlan());
        // Over-limit (8,001 > 8,000): strict at write time even though compute clamps.
        assertThatThrownBy(() -> service.upsertAllocation(TENANT, "hr@x", PLAN_ID,
                new FbpAllocationUpsertRequest("emp-1", "comp-fuel", new BigDecimal("8001"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        // Restrict-override partial take (DRIVER limit 12,000).
        assertThatThrownBy(() -> service.upsertAllocation(TENANT, "hr@x", PLAN_ID,
                new FbpAllocationUpsertRequest("emp-1", "comp-driver", new BigDecimal("5000"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        // Component exists in the tenant but is not a head of this plan.
        assertThatThrownBy(() -> service.upsertAllocation(TENANT, "hr@x", PLAN_ID,
                new FbpAllocationUpsertRequest("emp-1", "comp-lta", new BigDecimal("100"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        // Negative amount.
        assertThatThrownBy(() -> service.upsertAllocation(TENANT, "hr@x", PLAN_ID,
                new FbpAllocationUpsertRequest("emp-1", "comp-fuel", new BigDecimal("-1"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        verify(allocationRepository, never()).save(any(EmployeeFbpAllocation.class));

        FbpPlan inactive = activePlan();
        inactive.setIsActive(false);
        stubPlan(inactive);
        assertThatThrownBy(() -> service.upsertAllocation(TENANT, "hr@x", PLAN_ID,
                new FbpAllocationUpsertRequest("emp-1", "comp-fuel", new BigDecimal("100"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        verify(allocationRepository, never()).save(any(EmployeeFbpAllocation.class));
    }

    @Test
    void ownAllocationIsForcedToSessionEmployee() {
        stubPlan(activePlan());
        when(allocationRepository.findByTenantIdAndEmployeeIdAndPlanIdAndComponentIdAndFinancialYear(
                TENANT, "emp-self", PLAN_ID, "comp-fuel", FY)).thenReturn(Optional.empty());

        EmployeeFbpAllocationResponse response = service.upsertOwnAllocation(TENANT, "emp-self", "emp@x",
                new FbpOwnAllocationUpsertRequest(PLAN_ID, "comp-fuel", new BigDecimal("4000"), FY));

        assertThat(response.employeeId()).isEqualTo("emp-self");
        ArgumentCaptor<EmployeeFbpAllocation> captor = ArgumentCaptor.forClass(EmployeeFbpAllocation.class);
        verify(allocationRepository).save(captor.capture());
        assertThat(captor.getValue().getEmployeeId()).isEqualTo("emp-self");

        // No linked employee profile on the session: explicit 400, no writes.
        assertThatThrownBy(() -> service.listOwnAllocations(TENANT, " ", null, FY))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        assertThatThrownBy(() -> service.upsertOwnAllocation(TENANT, null, "emp@x",
                new FbpOwnAllocationUpsertRequest(PLAN_ID, "comp-fuel", new BigDecimal("1"), FY)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(400));
    }

    @Test
    void deleteAllocationIsScopedToPlan404Otherwise() {
        stubPlan(activePlan());
        when(allocationRepository.findByTenantIdAndPlanIdAndIdAndDeletedAtIsNull(TENANT, PLAN_ID, "alloc-9"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deleteAllocation(TENANT, "hr@x", PLAN_ID, "alloc-9"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.status()).isEqualTo(404));
        verify(allocationRepository, never()).save(any(EmployeeFbpAllocation.class));
    }

    @Test
    void listAllocationsFiltersByEmployeeAndYear() {
        stubPlan(activePlan());
        EmployeeFbpAllocation mine = new EmployeeFbpAllocation();
        mine.setId("a1");
        mine.setTenantId(TENANT);
        mine.setEmployeeId("emp-1");
        mine.setPlanId(PLAN_ID);
        mine.setComponentId("comp-fuel");
        mine.setMonthlyAmount(new BigDecimal("8000"));
        mine.setFinancialYear(FY);
        EmployeeFbpAllocation otherYear = new EmployeeFbpAllocation();
        otherYear.setId("a2");
        otherYear.setTenantId(TENANT);
        otherYear.setEmployeeId("emp-1");
        otherYear.setPlanId(PLAN_ID);
        otherYear.setComponentId("comp-conv");
        otherYear.setMonthlyAmount(new BigDecimal("1600"));
        otherYear.setFinancialYear("2025-26");
        when(allocationRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderByEmployeeIdAscComponentIdAsc(
                TENANT, PLAN_ID)).thenReturn(List.of(mine, otherYear));

        assertThat(service.listAllocations(TENANT, PLAN_ID, "emp-1", FY))
                .extracting(EmployeeFbpAllocationResponse::id).containsExactly("a1");
        assertThat(service.listAllocations(TENANT, PLAN_ID, "emp-2", FY)).isEmpty();
    }
}
