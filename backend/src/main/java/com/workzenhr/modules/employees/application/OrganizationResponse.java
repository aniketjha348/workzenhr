package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * GET /organization payload (TS OrgData): departments/designations/teams/
 * locations + V15 grades.
 */
public record OrganizationResponse(
        List<DepartmentDTO> departments,
        List<DesignationDTO> designations,
        List<TeamDTO> teams,
        List<LocationDTO> locations,
        List<GradeDTO> grades) {

    public OrganizationResponse {
        departments = departments == null ? List.of() : List.copyOf(departments);
        designations = designations == null ? List.of() : List.copyOf(designations);
        teams = teams == null ? List.of() : List.copyOf(teams);
        locations = locations == null ? List.of() : List.copyOf(locations);
        grades = grades == null ? List.of() : List.copyOf(grades);
    }
}
