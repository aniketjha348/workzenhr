package com.workzenhr.modules.employees.api;
import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.application.DepartmentCreateRequest;
import com.workzenhr.modules.employees.application.DepartmentPatchRequest;
import com.workzenhr.modules.employees.application.DepartmentTreeNodeDTO;
import com.workzenhr.modules.employees.application.DesignationCreateRequest;
import com.workzenhr.modules.employees.application.DesignationPatchRequest;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.GradeCreateRequest;
import com.workzenhr.modules.employees.application.GradePatchRequest;
import com.workzenhr.modules.employees.application.LocationCreateRequest;
import com.workzenhr.modules.employees.application.LocationPatchRequest;
import com.workzenhr.modules.employees.application.OrganizationDeleteResponse;
import com.workzenhr.modules.employees.application.OrganizationEntityPatchRequest;
import com.workzenhr.modules.employees.application.OrganizationEntityRequest;
import com.workzenhr.modules.employees.application.OrganizationResponse;
import com.workzenhr.modules.employees.application.OrganizationService;
import com.workzenhr.modules.employees.application.TeamCreateRequest;
import com.workzenhr.modules.employees.application.TeamPatchRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Real paths from src/app/api/v1/tenant/organization/** (kind whitelist:
 * departments | designations | teams | locations | grades) + the V15 nested
 * GET /departments/tree. One method per TS route;
 * the kind switch converts the union binding record to the typed per-kind
 * request (TS parsed per-kind after the auth+kind checks). TS create returned
 * a single-key wrapper ({@code {department: ...}}) which the UI ignores —
 * here the created DTO is returned directly (see MODULE.md).
 */
@RestController
@RequestMapping("/api/v1/tenant/organization")
public class OrganizationController {
    private static final String READ = "org:read";

    private static final String WRITE = "org:write";


    private final OrganizationService organizationService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public OrganizationController(OrganizationService organizationService,
                                  EmployeeActorContextResolver actorContextResolver,
                              CurrentUserProvider currentUserProvider) {
        this.organizationService = organizationService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/organization — departments/designations/teams/locations/grades (org:read). */
    @GetMapping
    public ApiResponse<OrganizationResponse> getOrganization() {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(organizationService.getOrganization(ctx));
    }

    /** GET /api/v1/tenant/organization/departments/tree — nested department hierarchy (org:read, V15). */
    @GetMapping("/departments/tree")
    public ApiResponse<List<DepartmentTreeNodeDTO>> getDepartmentTree() {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(organizationService.getDepartmentTree(ctx));
    }

    /** POST /api/v1/tenant/organization/[kind] — create (org:write), 201 like TS. */
    @PostMapping("/{kind}")
    public ResponseEntity<ApiResponse<?>> createOrganizationEntity(
            @PathVariable String kind,
            @Valid @RequestBody OrganizationEntityRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        ApiResponse<?> response = switch (kind) {
            case "departments" -> {
                requireName(body.name());
                yield ApiResponse.ok(organizationService.createDepartment(ctx,
                        new DepartmentCreateRequest(body.name(), body.description(), body.headEmployeeId(), body.location(), body.parentId())));
            }
            case "designations" -> {
                requireName(body.title());
                yield ApiResponse.ok(organizationService.createDesignation(ctx,
                        new DesignationCreateRequest(body.title(), body.level(), body.departmentId(), body.gradeId())));
            }
            case "teams" -> {
                requireName(body.name());
                yield ApiResponse.ok(organizationService.createTeam(ctx,
                        new TeamCreateRequest(body.name(), body.description(), body.departmentId(), body.leadEmployeeId())));
            }
            case "locations" -> {
                requireName(body.name());
                yield ApiResponse.ok(organizationService.createLocation(ctx,
                        new LocationCreateRequest(body.name(), body.city(), body.address(), body.isHQ())));
            }
            case "grades" -> {
                requireName(body.name());
                yield ApiResponse.ok(organizationService.createGrade(ctx,
                        new GradeCreateRequest(body.name(), body.gradeLevel(), body.description())));
            }
            default -> throw unknownKind(kind);
        };
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** PATCH /api/v1/tenant/organization/[kind]/[id] — partial update (org:write). */
    @PatchMapping("/{kind}/{id}")
    public ApiResponse<?> patchOrganizationEntity(
            @PathVariable String kind,
            @PathVariable String id,
            @Valid @RequestBody OrganizationEntityPatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return switch (kind) {
            case "departments" -> ApiResponse.ok(organizationService.patchDepartment(ctx, id,
                    new DepartmentPatchRequest(body.name(), body.description(), body.headEmployeeId(), body.location(), body.parentId())));
            case "designations" -> ApiResponse.ok(organizationService.patchDesignation(ctx, id,
                    new DesignationPatchRequest(body.title(), body.level(), body.departmentId(), body.gradeId())));
            case "teams" -> ApiResponse.ok(organizationService.patchTeam(ctx, id,
                    new TeamPatchRequest(body.name(), body.description(), body.departmentId(), body.leadEmployeeId())));
            case "locations" -> ApiResponse.ok(organizationService.patchLocation(ctx, id,
                    new LocationPatchRequest(body.name(), body.city(), body.address(), body.isHQ())));
            case "grades" -> ApiResponse.ok(organizationService.patchGrade(ctx, id,
                    new GradePatchRequest(body.name(), body.gradeLevel(), body.description())));
            default -> throw unknownKind(kind);
        };
    }

    /** DELETE /api/v1/tenant/organization/[kind]/[id] — soft delete (org:write). */
    @DeleteMapping("/{kind}/{id}")
    public ApiResponse<OrganizationDeleteResponse> deleteOrganizationEntity(
            @PathVariable String kind,
            @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        if (!"departments".equals(kind) && !"designations".equals(kind) && !"teams".equals(kind) && !"locations".equals(kind) && !"grades".equals(kind)) {
            throw unknownKind(kind);
        }
        return ApiResponse.ok(organizationService.deleteOrganizationEntity(ctx, kind, id));
    }

    private static void requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new BusinessException("Name/title is required for this organization entity.");
        }
    }

    private static BusinessException unknownKind(String kind) {
        return new BusinessException("Unknown organization entity \"" + kind + "\".");
    }
}
