package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Flexible Benefit Plan master data + employee allocations. Permission
 * gates live in {@code FbpController} (plan/allocation reads
 * {@code payroll:read_all}, writes {@code payroll:process}, ESS own-read /
 * own-submit session-scoped like tax declarations); every method is
 * tenant-scoped and validates through {@code FbpCalculator} — over-limit
 * and restrict-override violations surface as 400s, never silent clamps
 * (compute-time clamping is the deferred computeRun hook's posture).
 */
public interface FbpService {

    List<FbpPlanResponse> listPlans(String tenantId);

    FbpPlanResponse getPlan(String tenantId, String planId);

    FbpPlanResponse createPlan(String tenantId, String actorEmail, FbpPlanCreateRequest request);

    FbpPlanResponse updatePlan(String tenantId, String actorEmail, String planId, FbpPlanPatchRequest request);

    FbpPlanResponse deletePlan(String tenantId, String actorEmail, String planId);

    /** HR view of a plan's allocations; {@code employeeId}/{@code financialYear} optionally narrow it. */
    List<EmployeeFbpAllocationResponse> listAllocations(String tenantId, String planId,
                                                         String employeeId, String financialYear);

    /** HR write (upsert on tenant+employee+plan+component+FY). */
    EmployeeFbpAllocationResponse upsertAllocation(String tenantId, String actorEmail, String planId,
                                                   FbpAllocationUpsertRequest request);

    EmployeeFbpAllocationResponse deleteAllocation(String tenantId, String actorEmail, String planId, String allocationId);

    /** ESS own view; the employee is the session's linked employee, never a parameter. */
    List<EmployeeFbpAllocationResponse> listOwnAllocations(String tenantId, String sessionEmployeeId,
                                                           String planId, String financialYear);

    /** ESS own submit (upsert); the employee is the session's linked employee, never a parameter. */
    EmployeeFbpAllocationResponse upsertOwnAllocation(String tenantId, String sessionEmployeeId, String actorEmail,
                                                      FbpOwnAllocationUpsertRequest request);

    /**
     * ESS plan catalog (Wave U1): active tenant plans with their live heads,
     * for an employee picking a first plan before any allocation exists.
     * The session-employee requirement is the same gate as the other ESS
     * own-routes ({@code requireSessionEmployee} 400 when unlinked); the
     * catalog itself is tenant-wide, so the employee id gates access only
     * and never narrows the list. NO {@code payroll:read_all} -- the
     * controller gate is tenant session + linked employee.
     */
    List<FbpCatalogResponse> listCatalog(String tenantId, String sessionEmployeeId);
}
