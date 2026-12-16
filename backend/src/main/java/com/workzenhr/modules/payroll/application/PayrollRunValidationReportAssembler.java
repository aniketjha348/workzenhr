package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.application.PayrollRunValidationReportResponse.ValidationIssue;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Read-only pre-approval validation report (Wave R1): pure assembly from
 * the run's payslips + one batch payroll-profile fetch (done by the
 * facade through {@code PayrollRunComputeAssembler.profilesById}). Every
 * check is severity ERROR (see the response record); counts are
 * informational summaries, so {@code warnings} is currently always empty.
 *
 * <p>Checks implemented from data payroll can already see:
 * NEGATIVE_NET, ZERO_GROSS (null gross counts as zero), and profile
 * presence: MISSING_EMPLOYEE_PROFILE (no profile row for the employee)
 * and MISSING_UAN (profile present, not PF-exempt, blank UAN).
 *
 * <p>Bank/IFSC/PAN presence (Wave BL integrator wiring): the profile port
 * now carries presence booleans mapped from
 * {@code Employee.bankAccountNumber/ifscCode/pan} (never raw secrets).
 * {@code Boolean.FALSE} presence flags MISSING_BANK_ACCOUNT /
 * MISSING_IFSC (only when a bank account exists) / MISSING_PAN as ERRORs;
 * {@code null} presence (legacy constructions) skips the check.
 */
@Component
public class PayrollRunValidationReportAssembler {

    static final String NEGATIVE_NET = "NEGATIVE_NET";
    static final String ZERO_GROSS = "ZERO_GROSS";
    static final String MISSING_EMPLOYEE_PROFILE = "MISSING_EMPLOYEE_PROFILE";
    static final String MISSING_UAN = "MISSING_UAN";
    static final String MISSING_BANK_ACCOUNT = "MISSING_BANK_ACCOUNT";
    static final String MISSING_IFSC = "MISSING_IFSC";
    static final String MISSING_PAN = "MISSING_PAN";
    private static final String ERROR = "ERROR";
    private static final String PAID = "PAID";

    PayrollRunValidationReportResponse build(
            PayrollRun run, List<Payslip> payslips,
            Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles) {
        List<Payslip> slips = payslips == null ? List.of() : payslips;
        List<ValidationIssue> errors = new ArrayList<>();
        Set<String> negativeNet = new LinkedHashSet<>();
        Set<String> zeroGross = new LinkedHashSet<>();
        int unpaid = 0;
        for (Payslip payslip : slips) {
            if (payslip == null) {
                continue;
            }
            String employeeId = payslip.getEmployeeId();
            if (!PAID.equals(payslip.getPaymentStatus())) {
                unpaid++;
            }
            BigDecimal net = payslip.getNet();
            if (net != null && net.signum() < 0) {
                negativeNet.add(employeeId);
                errors.add(new ValidationIssue(employeeId, payslip.getId(), NEGATIVE_NET, ERROR,
                        "Net pay is negative (" + net.toPlainString() + ") for employee " + employeeId + "."));
            }
            BigDecimal gross = payslip.getGross();
            if (gross == null || gross.signum() == 0) {
                zeroGross.add(employeeId);
                errors.add(new ValidationIssue(employeeId, payslip.getId(), ZERO_GROSS, ERROR,
                        "Gross pay is zero for employee " + employeeId + "."));
            }
            EmployeePayrollProfilePort.EmployeePayrollProfile profile =
                    profiles == null ? null : profiles.get(employeeId);
            if (profile == null) {
                errors.add(new ValidationIssue(employeeId, payslip.getId(), MISSING_EMPLOYEE_PROFILE, ERROR,
                        "No employee payroll profile found for employee " + employeeId + "."));
            } else {
                if (!Boolean.TRUE.equals(profile.pfExempt())
                        && PayrollMapper.trimToNull(profile.uan()) == null) {
                    errors.add(new ValidationIssue(employeeId, payslip.getId(), MISSING_UAN, ERROR,
                            "UAN is missing for employee " + employeeId + "."));
                }
                if (Boolean.FALSE.equals(profile.bankAccountPresent())) {
                    errors.add(new ValidationIssue(employeeId, payslip.getId(), MISSING_BANK_ACCOUNT, ERROR,
                            "Bank account is missing for employee " + employeeId + "."));
                } else if (Boolean.TRUE.equals(profile.bankAccountPresent())
                        && Boolean.FALSE.equals(profile.ifscPresent())) {
                    errors.add(new ValidationIssue(employeeId, payslip.getId(), MISSING_IFSC, ERROR,
                            "IFSC code is missing for employee " + employeeId + "."));
                }
                if (Boolean.FALSE.equals(profile.panPresent())) {
                    errors.add(new ValidationIssue(employeeId, payslip.getId(), MISSING_PAN, ERROR,
                            "PAN is missing for employee " + employeeId + "."));
                }
            }
        }
        return new PayrollRunValidationReportResponse(run.getId(), run.getPeriodMonth(), run.getPeriodYear(),
                PayrollMapper.runTypeOf(run), run.getPayGroupId(), run.getStatus(),
                slips.size(), errors.size(), 0, List.copyOf(errors), List.of(),
                unpaid, List.copyOf(negativeNet), List.copyOf(zeroGross));
    }
}
