package com.workzenhr.modules.employees.application;

/**
 * Org chart — port of {@code getOrgChart} in organization-query.service.server.ts
 * (interface only, no impl). Non-EXITED employees + departments.
 */
public interface OrgChartService {

    /** GET /org-chart */
    OrgChartResponse getOrgChart(EmployeeActorContext ctx);
}
