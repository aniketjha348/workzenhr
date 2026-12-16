package com.workzenhr.modules.payroll.application;

/**
 * Salary 24Q-shaped text export (Wave BN round-3/W2):
 * {@code GET /api/v1/tenant/payroll/tds/24q.txt?fy=2026-27&quarter=2}.
 * Renders one FY quarter's salary-TDS deductee rows (persisted payslips of
 * APPROVED/PAID runs, same population as {@link TdsReturnService}) and the
 * TDS challan register as delimited text via
 * {@link com.workzenhr.modules.payroll.calculators.Salary24qExport}.
 * <b>Not a verified FVU/NSDL file</b> - the emitted notice line says so;
 * a CA must transform and validate before filing.
 */
public interface Salary24qExportService {

    /**
     * Builds the 24Q-shaped text for one FY quarter.
     *
     * @param financialYear FY label like {@code 2026-27} (required; parsed as
     *                      {@code YYYY-YY} - 400 otherwise)
     * @param quarter       1..4 (Indian FY quarters, April-March); null
     *                      defaults to 1 like {@link TdsReturnService}
     */
    String build24qText(String tenantId, String financialYear, Integer quarter);
}
