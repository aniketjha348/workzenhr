package com.workzenhr.modules.reports.application;

/**
 * Per-report generation port — mirrors the six builders in
 * {@code D:\hrms\src\modules\reports\services\report.service.server.ts}
 * (split across workforce / attendance-leave / payroll-recruitment files).
 * <p>
 * This is an aggregation-only module: it owns no entities and no repository.
 * Implementations (to be wired in {@code infrastructure} when the owning
 * modules expose read contracts) must resolve the tenant from the security
 * context — never from client input — enforce {@code reports:read}, and for
 * {@link #getPayrollReport} additionally require {@code payroll:read_all} or
 * {@code employees:read_salary} before any payroll read. Preserve the TS
 * aggregation semantics noted on {@link LeaveReportDto} and in
 * {@code docs/modules/reports.md}.
 */
public interface ReportQueryService {

    HeadcountReportDto getHeadcountReport(ReportQuery query);

    AttendanceReportDto getAttendanceReport(ReportQuery query);

    LeaveReportDto getLeaveReport(ReportQuery query);

    PayrollReportDto getPayrollReport(ReportQuery query);

    AttritionReportDto getAttritionReport(ReportQuery query);

    RecruitmentReportDto getRecruitmentReport(ReportQuery query);

    /**
     * CSV export for one report (TS builders return filename/headers/rows per
     * report; the route audits {@code reports.exported} and frames
     * {@code text/csv}). TODO: audit write + CSV attachment framing in the impl.
     */
    String exportReport(ReportKey report, ReportQuery query);
}
