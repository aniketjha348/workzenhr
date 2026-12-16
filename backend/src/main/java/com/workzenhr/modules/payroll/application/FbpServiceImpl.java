package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.FbpCalculator;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link FbpService} — Flexible Benefit Plan master data
 * and employee allocations (V20 tables), following the salary-template
 * service shape: tenant-scoped finds (404 across tenants), plan heads
 * replaced wholesale on update, soft deletes, and every write validated
 * through {@link FbpCalculator} so over-limit / restrict-override choices
 * are 400s at submit time (the calculator's compute-time clamp is reserved
 * for the deferred computeRun hook; see {@code FbpCalculator}).
 *
 * <p>Allocation employee existence is backstopped by the V20 composite FK
 * to {@code employee}; the service intentionally does not fabricate its own
 * employee lookup (the assembler reads payroll profiles through the
 * foundation port, a compute-time concern).</p>
 */
@Service
@Transactional(readOnly = true)
public class FbpServiceImpl implements FbpService {

    private final FbpPlanRepository planRepository;
    private final FbpPlanComponentRepository planComponentRepository;
    private final EmployeeFbpAllocationRepository allocationRepository;
    private final SalaryComponentRepository componentRepository;

    public FbpServiceImpl(FbpPlanRepository planRepository,
                          FbpPlanComponentRepository planComponentRepository,
                          EmployeeFbpAllocationRepository allocationRepository,
                          SalaryComponentRepository componentRepository) {
        this.planRepository = planRepository;
        this.planComponentRepository = planComponentRepository;
        this.allocationRepository = allocationRepository;
        this.componentRepository = componentRepository;
    }

    // ------------------------------------------------------------------
    // Plans
    // ------------------------------------------------------------------

    @Override
    public List<FbpPlanResponse> listPlans(String tenantId) {
        return planRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(PayrollMapper.tenant(tenantId))
                .stream().map(this::toResponse).toList();
    }

    @Override
    public FbpPlanResponse getPlan(String tenantId, String planId) {
        return toResponse(findPlan(tenantId, planId));
    }

    @Override
    @Transactional
    public FbpPlanResponse createPlan(String tenantId, String actorEmail, FbpPlanCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String name = PayrollMapper.trimToNull(request == null ? null : request.name());
        if (name == null) {
            throw PayrollMapper.invalid("FBP plan name is required.");
        }
        List<ValidatedHead> heads = validateHeads(tenant, request.components());
        FbpPlan plan = new FbpPlan();
        plan.setTenantId(tenant);
        plan.setName(name);
        plan.setDescription(PayrollMapper.trimToNull(request.description()));
        plan.setIsActive(request.isActive() == null || request.isActive());
        plan.setCreatedAt(LocalDateTime.now());
        plan.setUpdatedAt(LocalDateTime.now());
        FbpPlan saved = planRepository.save(plan);
        replaceHeads(tenant, saved.getId(), heads);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public FbpPlanResponse updatePlan(String tenantId, String actorEmail, String planId,
                                      FbpPlanPatchRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        FbpPlan plan = findPlan(tenant, planId);
        // Validate replacement heads before touching anything, so a bad
        // component list cannot leave the plan half-updated.
        List<ValidatedHead> heads = request == null || request.components() == null
                ? null : validateHeads(tenant, request.components());
        if (request != null && request.name() != null) {
            String name = PayrollMapper.trimToNull(request.name());
            if (name == null) {
                throw PayrollMapper.invalid("FBP plan name cannot be blank.");
            }
            plan.setName(name);
        }
        if (request != null && request.description() != null) {
            plan.setDescription(PayrollMapper.trimToNull(request.description()));
        }
        if (request != null && request.isActive() != null) {
            plan.setIsActive(request.isActive());
        }
        plan.setUpdatedAt(LocalDateTime.now());
        FbpPlan saved = planRepository.save(plan);
        if (heads != null) {
            replaceHeads(tenant, saved.getId(), heads);
        }
        return toResponse(saved);
    }

    @Override
    @Transactional
    public FbpPlanResponse deletePlan(String tenantId, String actorEmail, String planId) {
        FbpPlan plan = findPlan(tenantId, planId);
        plan.setDeletedAt(LocalDateTime.now());
        return toResponse(planRepository.save(plan));
    }

    // ------------------------------------------------------------------
    // Allocations (HR)
    // ------------------------------------------------------------------

    @Override
    public List<EmployeeFbpAllocationResponse> listAllocations(String tenantId, String planId,
                                                                String employeeId, String financialYear) {
        String tenant = PayrollMapper.tenant(tenantId);
        FbpPlan plan = findPlan(tenant, planId);
        String employee = PayrollMapper.trimToNull(employeeId);
        String fy = PayrollMapper.trimToNull(financialYear);
        return allocationRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderByEmployeeIdAscComponentIdAsc(
                        tenant, plan.getId())
                .stream()
                .filter(a -> employee == null || employee.equals(a.getEmployeeId()))
                .filter(a -> fy == null || fy.equals(a.getFinancialYear()))
                .map(FbpServiceImpl::toAllocationResponse)
                .toList();
    }

    @Override
    @Transactional
    public EmployeeFbpAllocationResponse upsertAllocation(String tenantId, String actorEmail, String planId,
                                                          FbpAllocationUpsertRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = PayrollMapper.trimToNull(request == null ? null : request.employeeId());
        if (employee == null) {
            throw PayrollMapper.invalid("Employee is required.");
        }
        return upsertAllocationInternal(tenant, planId, employee,
                request.componentId(), request.monthlyAmount(), request.financialYear());
    }

    @Override
    @Transactional
    public EmployeeFbpAllocationResponse deleteAllocation(String tenantId, String actorEmail, String planId,
                                                          String allocationId) {
        String tenant = PayrollMapper.tenant(tenantId);
        FbpPlan plan = findPlan(tenant, planId);
        EmployeeFbpAllocation allocation = allocationRepository
                .findByTenantIdAndPlanIdAndIdAndDeletedAtIsNull(tenant, plan.getId(), allocationId)
                .orElseThrow(() -> PayrollMapper.notFound("FBP allocation"));
        allocation.setDeletedAt(LocalDateTime.now());
        return toAllocationResponse(allocationRepository.save(allocation));
    }

    // ------------------------------------------------------------------
    // Allocations (ESS self-service)
    // ------------------------------------------------------------------

    @Override
    public List<EmployeeFbpAllocationResponse> listOwnAllocations(String tenantId, String sessionEmployeeId,
                                                                  String planId, String financialYear) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = requireSessionEmployee(sessionEmployeeId);
        String plan = PayrollMapper.trimToNull(planId);
        String fy = PayrollMapper.trimToNull(financialYear);
        return allocationRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescPlanIdAscComponentIdAsc(
                        tenant, employee)
                .stream()
                .filter(a -> plan == null || plan.equals(a.getPlanId()))
                .filter(a -> fy == null || fy.equals(a.getFinancialYear()))
                .map(FbpServiceImpl::toAllocationResponse)
                .toList();
    }

    @Override
    @Transactional
    public EmployeeFbpAllocationResponse upsertOwnAllocation(String tenantId, String sessionEmployeeId,
                                                             String actorEmail,
                                                             FbpOwnAllocationUpsertRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = requireSessionEmployee(sessionEmployeeId);
        String planId = PayrollMapper.trimToNull(request == null ? null : request.planId());
        if (planId == null) {
            throw PayrollMapper.invalid("FBP plan is required.");
        }
        return upsertAllocationInternal(tenant, planId, employee,
                request.componentId(), request.monthlyAmount(), request.financialYear());
    }

    /**
     * ESS catalog (Wave U1): every ACTIVE tenant plan with its live heads,
     * so a session employee with no allocation yet can pick a first plan.
     * Session-employee gating mirrors the other ESS own-routes exactly
     * ({@link #requireSessionEmployee} 400 when the signed-in user is not
     * linked to an employee profile; the controller's
     * {@code requireEmployeeId()} normally refuses first with the same
     * 400 outcome). The catalog is tenant-wide -- the employee id gates
     * access only, never narrows the list. Heads whose salary component
     * has been deleted are excluded (no live key/category/label to offer),
     * and a plan left with no live heads -- like an inactive plan -- is
     * excluded entirely.
     */
    @Override
    public List<FbpCatalogResponse> listCatalog(String tenantId, String sessionEmployeeId) {
        String tenant = PayrollMapper.tenant(tenantId);
        requireSessionEmployee(sessionEmployeeId);
        Map<String, SalaryComponent> componentsById = componentsById(tenant);
        List<FbpPlan> plans = planRepository
                .findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenant);
        if (plans == null || plans.isEmpty()) {
            return List.of();
        }
        List<FbpCatalogResponse> catalog = new ArrayList<>(plans.size());
        for (FbpPlan plan : plans) {
            if (plan == null || Boolean.FALSE.equals(plan.getIsActive())) {
                continue;
            }
            List<FbpPlanComponent> rows = planComponentRepository
                    .findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant, plan.getId());
            List<FbpCatalogResponse.Head> heads = new ArrayList<>();
            if (rows != null) {
                for (FbpPlanComponent row : rows) {
                    if (row == null) {
                        continue;
                    }
                    SalaryComponent component = componentsById.get(row.getComponentId());
                    if (component == null) {
                        continue; // deleted salary component: not offerable to ESS
                    }
                    String label = PayrollMapper.trimToNull(component.getName());
                    heads.add(new FbpCatalogResponse.Head(row.getComponentId(), component.getKey(),
                            label == null ? component.getKey() : label, component.getCategory(),
                            row.getMonthlyLimit(), row.getRestrictOverride()));
                }
            }
            if (!heads.isEmpty()) {
                catalog.add(new FbpCatalogResponse(plan.getId(), plan.getName(), heads));
            }
        }
        return List.copyOf(catalog);
    }

    // ------------------------------------------------------------------
    // Allocation write core (shared by HR and ESS paths)
    // ------------------------------------------------------------------

    private EmployeeFbpAllocationResponse upsertAllocationInternal(String tenant, String planId, String employeeId,
                                                                   String componentId, java.math.BigDecimal amount,
                                                                   String financialYear) {
        String fy = PayrollMapper.trimToNull(financialYear);
        if (fy == null) {
            throw PayrollMapper.invalid("Financial year is required.");
        }
        FbpPlan plan = findPlan(tenant, planId);
        if (Boolean.FALSE.equals(plan.getIsActive())) {
            throw PayrollMapper.invalid("FBP plan '" + plan.getName() + "' is not active and accepts no new allocations.");
        }
        String component = PayrollMapper.trimToNull(componentId);
        if (component == null) {
            throw PayrollMapper.invalid("FBP allocation component is required.");
        }
        List<FbpCalculator.PlanComponent> heads = calculatorHeads(tenant, plan.getId());
        FbpCalculator.PlanComponent head = heads.stream()
                .filter(h -> component.equals(h.componentId()))
                .findFirst()
                .orElseThrow(() -> PayrollMapper.invalid(
                        "Component " + component + " is not part of FBP plan '" + plan.getName() + "'."));
        try {
            FbpCalculator.validateAllocation(head, new FbpCalculator.Allocation(component, amount));
        } catch (IllegalArgumentException ex) {
            throw PayrollMapper.invalid(ex.getMessage());
        }
        EmployeeFbpAllocation allocation = allocationRepository
                .findByTenantIdAndEmployeeIdAndPlanIdAndComponentIdAndFinancialYear(
                        tenant, employeeId, plan.getId(), component, fy)
                .orElseGet(() -> {
                    EmployeeFbpAllocation fresh = new EmployeeFbpAllocation();
                    fresh.setTenantId(tenant);
                    fresh.setEmployeeId(employeeId);
                    fresh.setPlanId(plan.getId());
                    fresh.setComponentId(component);
                    fresh.setFinancialYear(fy);
                    fresh.setCreatedAt(LocalDateTime.now());
                    fresh.setUpdatedAt(LocalDateTime.now());
                    return fresh;
                });
        allocation.setMonthlyAmount(amount);
        allocation.setUpdatedAt(LocalDateTime.now());
        allocation.setDeletedAt(null); // resurrect a previously deleted choice on re-submit
        return toAllocationResponse(allocationRepository.save(allocation));
    }

    private static String requireSessionEmployee(String sessionEmployeeId) {
        String employee = PayrollMapper.trimToNull(sessionEmployeeId);
        if (employee == null) {
            throw PayrollMapper.invalid(
                    "The signed-in user is not linked to an employee profile; FBP self-service needs one.");
        }
        return employee;
    }

    // ------------------------------------------------------------------
    // Plan-head assembly / validation
    // ------------------------------------------------------------------

    private record ValidatedHead(SalaryComponent component, java.math.BigDecimal monthlyLimit,
                                 boolean restrictOverride, int sortOrder) {
    }

    /**
     * Validates a requested head list against the tenant's live salary
     * components and the calculator's plan rules (duplicate heads, negative
     * limits, restrict-override without a positive limit), mapping every
     * failure to 400 before any row is written.
     */
    private List<ValidatedHead> validateHeads(String tenant, List<FbpPlanComponentRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        Map<String, SalaryComponent> componentsById = componentsById(tenant);
        List<ValidatedHead> heads = new ArrayList<>(requests.size());
        List<FbpCalculator.PlanComponent> calculatorHeads = new ArrayList<>(requests.size());
        int index = 0;
        for (FbpPlanComponentRequest request : requests) {
            if (request == null) {
                continue;
            }
            index++;
            String componentId = PayrollMapper.trimToNull(request.componentId());
            if (componentId == null) {
                throw PayrollMapper.invalid("FBP plan component id is required for every head.");
            }
            SalaryComponent component = componentsById.get(componentId);
            if (component == null) {
                throw PayrollMapper.invalid("FBP plan references a missing or deleted salary component ("
                        + componentId + ").");
            }
            boolean restrict = Boolean.TRUE.equals(request.restrictOverride());
            int sortOrder = request.sortOrder() == null ? index : request.sortOrder();
            heads.add(new ValidatedHead(component, request.monthlyLimit(), restrict, sortOrder));
            calculatorHeads.add(new FbpCalculator.PlanComponent(componentId, component.getKey(),
                    component.getCategory(), Boolean.TRUE.equals(component.getIsTaxable()),
                    request.monthlyLimit(), restrict));
        }
        try {
            FbpCalculator.validatePlanComponents(calculatorHeads);
        } catch (IllegalArgumentException ex) {
            throw PayrollMapper.invalid(ex.getMessage());
        }
        return heads;
    }

    private void replaceHeads(String tenant, String planId, List<ValidatedHead> heads) {
        planComponentRepository.deleteByTenantIdAndPlanId(tenant, planId);
        for (ValidatedHead head : heads) {
            FbpPlanComponent entity = new FbpPlanComponent();
            entity.setTenantId(tenant);
            entity.setPlanId(planId);
            entity.setComponentId(head.component().getId());
            entity.setMonthlyLimit(head.monthlyLimit());
            entity.setRestrictOverride(head.restrictOverride());
            entity.setSortOrder(head.sortOrder());
            entity.setCreatedAt(LocalDateTime.now());
            entity.setUpdatedAt(LocalDateTime.now());
            planComponentRepository.save(entity);
        }
    }

    /** Stored heads as calculator inputs; a head whose salary component was deleted fails loudly. */
    private List<FbpCalculator.PlanComponent> calculatorHeads(String tenant, String planId) {
        Map<String, SalaryComponent> componentsById = componentsById(tenant);
        List<FbpCalculator.PlanComponent> heads = new ArrayList<>();
        for (FbpPlanComponent row : planComponentRepository
                .findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant, planId)) {
            SalaryComponent component = componentsById.get(row.getComponentId());
            if (component == null) {
                throw PayrollMapper.invalid("FBP plan references a missing or deleted salary component ("
                        + row.getComponentId() + "); fix the plan before submitting allocations.");
            }
            heads.add(new FbpCalculator.PlanComponent(row.getComponentId(), component.getKey(),
                    component.getCategory(), Boolean.TRUE.equals(component.getIsTaxable()),
                    row.getMonthlyLimit(), Boolean.TRUE.equals(row.getRestrictOverride())));
        }
        return heads;
    }

    private Map<String, SalaryComponent> componentsById(String tenant) {
        Map<String, SalaryComponent> byId = new HashMap<>();
        List<SalaryComponent> components = componentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant);
        if (components != null) {
            for (SalaryComponent component : components) {
                byId.put(component.getId(), component);
            }
        }
        return byId;
    }

    // ------------------------------------------------------------------
    // Mapping / finds
    // ------------------------------------------------------------------

    private FbpPlan findPlan(String tenantId, String planId) {
        return planRepository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), planId)
                .orElseThrow(() -> PayrollMapper.notFound("FBP plan"));
    }

    private FbpPlanResponse toResponse(FbpPlan plan) {
        Map<String, SalaryComponent> componentsById = componentsById(plan.getTenantId());
        List<FbpPlanComponent> rows = planComponentRepository
                .findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(plan.getTenantId(), plan.getId());
        List<FbpPlanComponentResponse> components = rows == null ? List.of() : rows.stream()
                .map(row -> {
                    SalaryComponent component = componentsById.get(row.getComponentId());
                    return new FbpPlanComponentResponse(row.getId(), row.getPlanId(), row.getComponentId(),
                            component == null ? null : component.getKey(),
                            component == null ? null : component.getCategory(),
                            component == null ? null : component.getIsTaxable(),
                            row.getMonthlyLimit(), row.getRestrictOverride(), row.getSortOrder());
                })
                .toList();
        return new FbpPlanResponse(plan.getId(), plan.getName(), plan.getDescription(), plan.getIsActive(),
                components, plan.getCreatedAt(), plan.getUpdatedAt());
    }

    private static EmployeeFbpAllocationResponse toAllocationResponse(EmployeeFbpAllocation allocation) {
        return new EmployeeFbpAllocationResponse(allocation.getId(), allocation.getEmployeeId(),
                allocation.getPlanId(), allocation.getComponentId(), allocation.getMonthlyAmount(),
                allocation.getFinancialYear(), allocation.getCreatedAt(), allocation.getUpdatedAt());
    }
}
