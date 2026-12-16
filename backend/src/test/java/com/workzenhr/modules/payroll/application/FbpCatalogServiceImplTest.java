package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Wave U1 ESS catalog service tests: a session employee sees the tenant's
 * ACTIVE plans with live heads (category exposed for proof-row scoping),
 * an unlinked session user gets the same 400 as the other ESS own-routes,
 * inactive plans / empty plans are excluded, and a head whose salary
 * component was deleted is not offered.
 */
class FbpCatalogServiceImplTest {

    private static final String TENANT = "tenant-a";

    private final FbpPlanRepository planRepository = mock(FbpPlanRepository.class);
    private final FbpPlanComponentRepository planComponentRepository = mock(FbpPlanComponentRepository.class);
    private final EmployeeFbpAllocationRepository allocationRepository = mock(EmployeeFbpAllocationRepository.class);
    private final SalaryComponentRepository componentRepository = mock(SalaryComponentRepository.class);
    private final FbpServiceImpl service = new FbpServiceImpl(
            planRepository, planComponentRepository, allocationRepository, componentRepository);

    @BeforeEach
    void stubCatalogScene() {
        when(planRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT)).thenReturn(List.of(
                plan("plan-1", "Standard FBP", true),
                plan("plan-2", "Legacy FBP", false),
                plan("plan-3", "Stale FBP", true),
                plan("plan-4", "Empty FBP", true)));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(anyString()))
                .thenReturn(List.of(fuelComponent(), conveyanceComponent()));
        when(planComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                anyString(), eq("plan-1"))).thenReturn(List.of(
                planComponent("plan-1", "comp-fuel", "8000", false, 1),
                planComponent("plan-1", "comp-conv", "1600", false, 2),
                planComponent("plan-1", "comp-ghost", "500", false, 3)));
        when(planComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                anyString(), eq("plan-2"))).thenReturn(List.of(
                planComponent("plan-2", "comp-fuel", "8000", false, 1)));
        // plan-3's only head references a deleted salary component.
        when(planComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                anyString(), eq("plan-3"))).thenReturn(List.of(
                planComponent("plan-3", "comp-ghost", "500", false, 1)));
        when(planComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                anyString(), eq("plan-4"))).thenReturn(List.of());
    }

    private static FbpPlan plan(String id, String name, boolean active) {
        FbpPlan plan = new FbpPlan();
        plan.setId(id);
        plan.setTenantId(TENANT);
        plan.setName(name);
        plan.setIsActive(active);
        return plan;
    }

    private static SalaryComponent component(String id, String key, String name, String category, boolean taxable) {
        SalaryComponent component = new SalaryComponent();
        component.setId(id);
        component.setTenantId(TENANT);
        component.setKey(key);
        component.setName(name);
        component.setCategory(category);
        component.setIsTaxable(taxable);
        component.setDefaultKind("FIXED");
        return component;
    }

    private static SalaryComponent fuelComponent() {
        return component("comp-fuel", "FUEL", "Fuel Reimbursement", "REIMBURSEMENT", false);
    }

    private static SalaryComponent conveyanceComponent() {
        return component("comp-conv", "CONVEYANCE", "Conveyance", "EARNING", true);
    }

    private static FbpPlanComponent planComponent(String planId, String componentId, String limit,
                                                  boolean restrict, int sortOrder) {
        FbpPlanComponent row = new FbpPlanComponent();
        row.setTenantId(TENANT);
        row.setPlanId(planId);
        row.setComponentId(componentId);
        row.setMonthlyLimit(limit == null ? null : new BigDecimal(limit));
        row.setRestrictOverride(restrict);
        row.setSortOrder(sortOrder);
        return row;
    }

    @Test
    void sessionEmployeeSeesOnlyActivePlansWithLiveHeads() {
        List<FbpCatalogResponse> catalog = service.listCatalog(TENANT, "emp-self");

        // Inactive plan-2 excluded; plan-3 (only a deleted-component head)
        // and plan-4 (no heads) excluded; plan-1's ghost head excluded.
        assertThat(catalog).extracting(FbpCatalogResponse::planId).containsExactly("plan-1");
        FbpCatalogResponse plan = catalog.get(0);
        assertThat(plan.planName()).isEqualTo("Standard FBP");
        assertThat(plan.heads()).hasSize(2);

        FbpCatalogResponse.Head fuel = plan.heads().get(0);
        assertThat(fuel.componentId()).isEqualTo("comp-fuel");
        assertThat(fuel.componentKey()).isEqualTo("FUEL");
        assertThat(fuel.label()).isEqualTo("Fuel Reimbursement");
        // Category is exposed so the ESS UI can scope proof rows to
        // REIMBURSEMENT heads only (F11 follow-up).
        assertThat(fuel.category()).isEqualTo("REIMBURSEMENT");
        assertThat(fuel.monthlyLimit()).isEqualByComparingTo("8000");
        assertThat(fuel.restrictOverride()).isFalse();

        FbpCatalogResponse.Head conveyance = plan.heads().get(1);
        assertThat(conveyance.componentKey()).isEqualTo("CONVEYANCE");
        assertThat(conveyance.category()).isEqualTo("EARNING");
        assertThat(conveyance.monthlyLimit()).isEqualByComparingTo("1600");
    }

    @Test
    void unlinkedSessionUserGetsSameInvalidOutcomeAsOwnRoutes() {
        // Mirrors requireSessionEmployee on /fbp-allocations/me: explicit
        // 400 (the controller's requireEmployeeId refuses first with the
        // same 400 outcome; the service gate is the defence in depth).
        assertThatThrownBy(() -> service.listCatalog(TENANT, " "))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("not linked to an employee profile");
                });
        assertThatThrownBy(() -> service.listCatalog(TENANT, null))
                .isInstanceOfSatisfying(BusinessException.class, ex ->
                        assertThat(ex.status()).isEqualTo(400));
    }
}
