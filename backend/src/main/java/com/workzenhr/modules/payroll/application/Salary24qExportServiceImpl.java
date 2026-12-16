package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.Salary24qExport;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.TdsChallan;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.TdsChallanRepository;
import com.workzenhr.platform.tenant.EmployeeTaxIdentityPort;
import com.workzenhr.platform.tenant.TenantTaxIdentityPort;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link Salary24qExportService}: assembles the 24Q-shaped
 * rows from the same data the TDS return reconciliation reads (payslips of
 * APPROVED/PAID runs in the FY quarter + challan register), joins employee
 * name/PAN and deductor TAN via foundation ports, and hands everything to the
 * pure {@link Salary24qExport} builder.
 *
 * <p>Population rule (mirrors {@link TdsReturnServiceImpl}): every payslip of
 * an APPROVED/PAID run whose period falls in the quarter contributes one
 * deductee row when its gross or TDS is non-zero (fully-zero payslips are
 * skipped - they carry nothing to report). Challans come from the register
 * for the same FY/quarter. No persistence; the output is hand-off text.</p>
 */
@Service
@Transactional(readOnly = true)
public class Salary24qExportServiceImpl implements Salary24qExportService {

    private static final Set<String> COUNTED_RUN_STATUSES = Set.of("APPROVED", "PAID");

    private final PayrollRunRepository runRepository;
    private final PayslipRepository payslipRepository;
    private final TdsChallanRepository challanRepository;
    private final EmployeeTaxIdentityPort employeeTaxIdentityPort;
    private final TenantTaxIdentityPort tenantTaxIdentityPort;

    /** Legacy construction (pre-port tests): identities render blank, export still builds. */
    public Salary24qExportServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                      TdsChallanRepository challanRepository) {
        this(runRepository, payslipRepository, challanRepository, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public Salary24qExportServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                      TdsChallanRepository challanRepository,
                                      EmployeeTaxIdentityPort employeeTaxIdentityPort,
                                      TenantTaxIdentityPort tenantTaxIdentityPort) {
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.challanRepository = challanRepository;
        this.employeeTaxIdentityPort = employeeTaxIdentityPort;
        this.tenantTaxIdentityPort = tenantTaxIdentityPort;
    }

    @Override
    public String build24qText(String tenantId, String financialYear, Integer quarter) {
        String tenant = PayrollMapper.tenant(tenantId);
        int startYear = startYear(financialYear);
        int resolvedQuarter = quarter == null ? 1 : quarter;
        List<Integer> months = monthsOf(resolvedQuarter);
        int quarterYear = yearOf(startYear, resolvedQuarter);

        List<Salary24qExport.DeducteeRow> deductees = new ArrayList<>();
        Set<String> employeeIds = new HashSet<>();
        List<PayslipWithPeriod> runPayslips = new ArrayList<>();
        for (PayrollRun run : runRepository
                .findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(tenant, PageRequest.of(0, 1000))
                .getContent()) {
            if (!COUNTED_RUN_STATUSES.contains(run.getStatus())
                    || !months.contains(run.getPeriodMonth())
                    || run.getPeriodYear() == null
                    || !Integer.valueOf(run.getPeriodYear()).equals(quarterYear)) {
                continue;
            }
            for (Payslip payslip : payslipRepository.findByTenantIdAndPayrollRunId(tenant, run.getId())) {
                runPayslips.add(new PayslipWithPeriod(payslip, run.getPeriodYear(), run.getPeriodMonth()));
                if (payslip.getEmployeeId() != null) {
                    employeeIds.add(payslip.getEmployeeId());
                }
            }
        }
        java.util.Map<String, EmployeeTaxIdentityPort.TaxIdentity> identities =
                employeeTaxIdentityPort == null ? java.util.Map.of()
                        : employeeTaxIdentityPort.identitiesById(tenant, employeeIds);
        for (PayslipWithPeriod entry : runPayslips) {
            Payslip payslip = entry.payslip();
            BigDecimal gross = PayrollMapper.zeroIfNull(payslip.getGross());
            BigDecimal tds = PayrollMapper.zeroIfNull(payslip.getTds());
            if (gross.signum() == 0 && tds.signum() == 0) {
                continue;
            }
            EmployeeTaxIdentityPort.TaxIdentity identity = identities.get(payslip.getEmployeeId());
            deductees.add(new Salary24qExport.DeducteeRow(
                    identity == null ? null : identity.fullName(),
                    identity == null ? null : identity.pan(),
                    gross, tds, entry.periodYear(), entry.periodMonth()));
        }

        List<Salary24qExport.ChallanRow> challans = new ArrayList<>();
        for (TdsChallan challan : challanRepository
                .findByTenantIdAndFinancialYearAndQuarterAndDeletedAtIsNull(tenant, financialYear, resolvedQuarter)) {
            challans.add(new Salary24qExport.ChallanRow(
                    challan.getBsrCode(), challan.getChallanSerial(), challan.getDepositDate(),
                    challan.getTdsAmount(), challan.getInterestAmount()));
        }

        String tan = null;
        if (tenantTaxIdentityPort != null) {
            TenantTaxIdentityPort.TenantTaxIdentity taxIdentity = tenantTaxIdentityPort.find(tenant);
            tan = taxIdentity == null ? null : taxIdentity.tan();
        }
        return Salary24qExport.build(financialYear.trim(), resolvedQuarter, tan, deductees, challans,
                Salary24qExport.DEFAULT_DELIMITER);
    }

    /** Payslip plus its run's period (payslips themselves carry no period columns). */
    private record PayslipWithPeriod(Payslip payslip, Integer periodYear, Integer periodMonth) {
    }

    private static int startYear(String financialYear) {
        String value = PayrollMapper.trimToNull(financialYear);
        if (value == null) {
            throw PayrollMapper.invalid("Financial year is required.");
        }
        try {
            return Integer.parseInt(value.substring(0, 4));
        } catch (RuntimeException ex) {
            throw PayrollMapper.invalid("Financial year must look like 2026-27.");
        }
    }

    private static List<Integer> monthsOf(int quarter) {
        return switch (quarter) {
            case 1 -> List.of(4, 5, 6);
            case 2 -> List.of(7, 8, 9);
            case 3 -> List.of(10, 11, 12);
            case 4 -> List.of(1, 2, 3);
            default -> throw PayrollMapper.invalid("Quarter must be 1..4.");
        };
    }

    private static int yearOf(int startYear, int quarter) {
        return quarter == 4 ? startYear + 1 : startYear;
    }
}
