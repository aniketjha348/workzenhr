package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/**
 * Binding shim for POST /organization/[kind]: one path cannot bind five
 * different body types, so the controller binds this union record and converts
 * it to the typed per-kind request (DepartmentCreateRequest etc.) before
 * calling the service. Fields are the union of the TS create schemas (+ V15
 * {@code parentId}/{@code gradeId}/{@code gradeLevel}); per-kind required
 * fields (name/title) are checked on conversion.
 */
public record OrganizationEntityRequest(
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
