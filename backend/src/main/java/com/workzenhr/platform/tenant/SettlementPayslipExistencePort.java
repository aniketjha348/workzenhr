package com.workzenhr.platform.tenant;

/**
 * Converse PAY-N04 guard (Wave T2): payroll-owned existence read the
 * lifecycle module needs before it settles an exit directly, so a person
 * already paid through a bulk {@code FINAL_SETTLEMENT} payroll run for the
 * last-working month is not paid a second time through the lifecycle
 * settle flow. The lifecycle module never reads payroll tables (module
 * boundary), so this lives as a foundation port with a payroll-owned
 * adapter, mirroring {@link ExitPayrollPort#hasPayslipForMonth} (the
 * original PAY-N04 direction).
 */
public interface SettlementPayslipExistencePort {

    /**
     * True when a payslip exists for {@code employeeId} in a
     * {@code FINAL_SETTLEMENT} run of this tenant for period
     * {@code (year, month)} whose run status is NOT {@code CANCELLED} and
     * NOT {@code REVERSED} (a cancelled/reversed settlement run pays
     * nobody, so it never blocks). Any other status — including
     * {@code DRAFT}, where the settlement payslip has already been
     * computed for this employee — blocks a lifecycle settle for the same
     * month; HR must cancel/reverse that settlement run first.
     */
    boolean hasSettlementPayslip(String tenantId, String employeeId, int year, int month);
}
