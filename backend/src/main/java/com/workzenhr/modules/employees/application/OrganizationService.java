package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Organization entities — port of organization-*.service.server.ts.
 * Kinds are the TS whitelist plus V15:
 * departments | designations | teams | locations | grades. Per-kind
 * methods keep the Java signatures typed (TS used one kind-switched
 * function); the controller keeps one method per TS route and dispatches
 * by kind.
 */
public interface OrganizationService {

    /** GET /organization — all kinds with joined names/counts. */
    OrganizationResponse getOrganization(EmployeeActorContext ctx);

    /** GET /organization/departments/tree — nested department hierarchy (V15). */
    List<DepartmentTreeNodeDTO> getDepartmentTree(EmployeeActorContext ctx);

    DepartmentDTO createDepartment(EmployeeActorContext ctx, DepartmentCreateRequest request);

    DesignationDTO createDesignation(EmployeeActorContext ctx, DesignationCreateRequest request);

    TeamDTO createTeam(EmployeeActorContext ctx, TeamCreateRequest request);

    LocationDTO createLocation(EmployeeActorContext ctx, LocationCreateRequest request);

    GradeDTO createGrade(EmployeeActorContext ctx, GradeCreateRequest request);

    DepartmentDTO patchDepartment(EmployeeActorContext ctx, String id, DepartmentPatchRequest request);

    DesignationDTO patchDesignation(EmployeeActorContext ctx, String id, DesignationPatchRequest request);

    TeamDTO patchTeam(EmployeeActorContext ctx, String id, TeamPatchRequest request);

    LocationDTO patchLocation(EmployeeActorContext ctx, String id, LocationPatchRequest request);

    GradeDTO patchGrade(EmployeeActorContext ctx, String id, GradePatchRequest request);

    /**
     * DELETE /organization/[kind]/[id] — soft delete; departments/designations/
     * locations with assigned non-EXITED employees, departments with child
     * departments, and grades still linked to designations cannot be deleted.
     */
    OrganizationDeleteResponse deleteOrganizationEntity(EmployeeActorContext ctx, String kind, String id);
}
