package com.workzenhr.modules.reports.application;

import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Static report library catalog (issue #114).
 *
 * <p>Parameter vocabulary is enforced by the fixed-report controller:
 * {@code period} = from/to, {@code year}, {@code population} =
 * department/location/employment type. Only reports that honour a parameter
 * declare it:
 * <ul>
 *   <li>headcount/attrition: population (the 12-month chart window is fixed);</li>
 *   <li>attendance: period + population;</li>
 *   <li>leave: year + population;</li>
 *   <li>payroll: year (runs are tenant-wide, not per employee);</li>
 *   <li>recruitment: none (candidates are not employees).</li>
 * </ul>
 * Payroll keeps its server-side double gate ({@code reports:read} plus
 * {@code payroll:read_all} or {@code employees:read_salary}).
 */
@Service
public class ReportCatalogServiceImpl implements ReportCatalogService {

    @Override
    public ReportCatalogResponse catalog() {
        List<ReportCategoryDto> categories = List.of(
                new ReportCategoryDto("workforce", "Workforce", List.of(
                        report("headcount", "Headcount", "Headcount trend, joins/exits and department split.",
                                "workforce", "reports:read", List.of("population")),
                        report("attrition", "Attrition", "Monthly exits, department split and average tenure.",
                                "workforce", "reports:read", List.of("population")))),
                new ReportCategoryDto("time", "Time & attendance", List.of(
                        report("attendance", "Attendance", "Present/late/absent/leave per day and per employee.",
                                "time", "reports:read", List.of("period", "population")))),
                new ReportCategoryDto("leave", "Leave", List.of(
                        report("leave", "Leave", "Requests and days by type, approved days by month, pending count.",
                                "leave", "reports:read", List.of("year", "population")))),
                new ReportCategoryDto("payroll", "Payroll", List.of(
                        report("payroll", "Payroll", "Approved/paid run totals by month.",
                                "payroll", "payroll:read_all or employees:read_salary", List.of("year")))),
                new ReportCategoryDto("hiring", "Recruitment", List.of(
                        report("recruitment", "Recruitment", "Hiring funnel, time to hire and sources.",
                                "hiring", "reports:read", List.of()))));

        return new ReportCatalogResponse(categories,
                "These are the report packs whose owning modules expose read contracts today. "
                        + "Custom reports cover employees, leave, attendance and candidates from the Builder tab; "
                        + "further packs (documents, helpdesk, ...) land as their modules expose scoped reads.");
    }

    private static ReportDefinitionDto report(String key, String label, String description,
                                              String category, String permission,
                                              List<String> parameters) {
        return new ReportDefinitionDto(key, label, description, category, permission,
                false, true, parameters);
    }
}
