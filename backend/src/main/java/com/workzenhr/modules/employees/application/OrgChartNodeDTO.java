package com.workzenhr.modules.employees.application;

/** Mirror of TS {@code ChartNode} (organization-types.ts). */
public record OrgChartNodeDTO(
        String id,
        String name,
        String employeeCode,
        String designationTitle,
        String departmentName,
        String managerId) {
}
