package com.workzenhr.modules.employees.application;

/**
 * CSV import/export — port of employee-import-export.service.server.ts
 * (interface only, no impl).
 */
public interface EmployeeImportExportService {

    /**
     * GET /employees/export — CSV text (salary column only with
     * {@code employees:read_salary}); implementation writes the audit row
     * before the bytes leave. The controller serves this as a CSV download,
     * mirroring the TS NextResponse (not an ApiResponse envelope).
     */
    String exportEmployeesCsv(EmployeeActorContext ctx, EmployeeExportFilters filters);

    /**
     * POST /employees/import — bulk CSV import from file text (handler owns
     * multipart/size checks). Required header columns (case-insensitive):
     * firstname, lastname, joiningdate; max 500 data rows; per-row failures
     * are returned, not thrown. Seat/advisory-lock semantics belong to the impl.
     */
    ImportResultResponse importEmployees(EmployeeActorContext ctx, String csvText);
}
