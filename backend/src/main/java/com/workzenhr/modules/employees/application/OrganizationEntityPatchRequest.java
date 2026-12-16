package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/**
 * Binding shim for PATCH /organization/[kind]/[id]: union of the patch
 * schemas (+ V15 {@code parentId}/{@code gradeId}/{@code gradeLevel}),
 * converted by the controller to the typed per-kind patch request before
 * calling the service (see {@link OrganizationEntityRequest}).
 */
public record OrganizationEntityPatchRequest(
        @Size(max = 80) String name,
        @Size(max = 80) String title,
        @Size(max = 30) String level,
        @Size(max = 400) String description,
        @Size(max = 64) String headEmployeeId,
        @Size(max = 120) String location,
        @Size(max = 64) String departmentId,
        @Size(max = 64) String leadEmployeeId,
        @Size(max = 60) String city,
        @Size(max = 200) String address,
        Boolean isHQ,
        @Size(max = 64) String parentId,
        @Size(max = 64) String gradeId,
        Integer gradeLevel) {
}
