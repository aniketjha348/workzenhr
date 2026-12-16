package com.workzenhr.modules.employees.application;

import java.util.List;

/** GET /org-chart payload (TS OrgChartDTO): reporting-graph nodes + departments. */
public record OrgChartResponse(
        List<OrgChartNodeDTO> nodes,
        List<OrgChartDepartmentDTO> departments) {

    public OrgChartResponse {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        departments = departments == null ? List.of() : List.copyOf(departments);
    }
}
