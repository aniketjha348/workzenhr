package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.TdsChallan;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.TdsChallanRepository;
import com.workzenhr.platform.tenant.EmployeeTaxIdentityPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Implementation of {@link TdsReturnService} — the quarterly TDS
 * reconciliation (deducted vs deposited).
 *
 * <p>Deducted TDS is summed from the payslips of APPROVED/PAID payroll runs in
 * the requested financial-year quarter (Indian FY, April–March); deposited TDS
 * comes from the TDS challan register for the same FY/quarter. The difference
 * is {@code deducted - deposited}, so a positive number means short deposit.
 * The format flag is echoed back — file generation (FVU/NSDL text files) is not
 * implemented and is not faked here.
 *
 * <p>Task 13 (audit §7b H7+M5): the response also carries the nested
 * {@code reconciliation} block mirroring the flat totals plus filing-row
 * counts — {@code deductedRows} (the 24Q skip rule: a payslip contributes a
 * filing line when gross≠0 || tds≠0, mirroring
 * {@link Salary24qExportServiceImpl}) and {@code missingPanCount} (deducted
 * rows whose tax identity is absent or PAN-blank; format-invalid PANs are
 * present and NOT counted). Identities come from ONE
 * {@link EmployeeTaxIdentityPort#identitiesById} batch over the counted
 * payslips' employees; a null port (legacy constructor) leaves both counts
 * 0 with the totals intact.
 */
@Service
@Transactional(readOnly = true)
public class TdsReturnServiceImpl implements TdsReturnService {

    private static final Set<String> COUNTED_RUN_STATUSES = Set.of("APPROVED", "PAID");

    private final PayrollRunRepository runRepository;
    private final PayslipRepository payslipRepository;
    private final TdsChallanRepository challanRepository;
    private final EmployeeTaxIdentityPort employeeTaxIdentityPort;

    /** Legacy construction (pre-port tests): counts stay 0, totals intact. */
    public TdsReturnServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                TdsChallanRepository challanRepository) {
        this(runRepository, payslipRepository, challanRepository, null);
    }

    @Autowired
    public TdsReturnServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                TdsChallanRepository challanRepository,
                                EmployeeTaxIdentityPort employeeTaxIdentityPort) {
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.challanRepository = challanRepository;
        this.employeeTaxIdentityPort = employeeTaxIdentityPort;
    }

    @Override
    public TdsReturnResponse getTdsReturn(String tenantId, String financialYear, Integer quarter, String format) {
        String tenant = PayrollMapper.tenant(tenantId);
        int startYear = startYear(financialYear);
        int resolvedQuarter = quarter == null ? 1 : quarter;
        List<Integer> months = monthsOf(resolvedQuarter);

        BigDecimal deducted = BigDecimal.ZERO;
        List<Payslip> countedPayslips = new ArrayList<>();
        for (PayrollRun run : runRepository
                .findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(tenant, PageRequest.of(0, 1000))
                .getContent()) {
            if (!COUNTED_RUN_STATUSES.contains(run.getStatus())
                    || !months.contains(run.getPeriodMonth())
                    || run.getPeriodYear() == null
                    || !Integer.valueOf(run.getPeriodYear()).equals(yearOf(startYear, resolvedQuarter))) {
                continue;
            }
            for (Payslip payslip : payslipRepository.findByTenantIdAndPayrollRunId(tenant, run.getId())) {
                deducted = deducted.add(PayrollMapper.zeroIfNull(payslip.getTds()));
                countedPayslips.add(payslip);
            }
        }

        BigDecimal deposited = BigDecimal.ZERO;
        for (TdsChallan challan : challanRepository
                .findByTenantIdAndFinancialYearAndQuarterAndDeletedAtIsNull(tenant, financialYear, resolvedQuarter)) {
            deposited = deposited.add(PayrollMapper.zeroIfNull(challan.getTdsAmount()));
        }
        BigDecimal difference = deducted.subtract(deposited);
        return new TdsReturnResponse(financialYear, resolvedQuarter, deducted, deposited,
                difference, format,
                reconciliation(tenant, countedPayslips, deducted, deposited, difference));
    }

    /**
     * Filing-row counts for the nested block (see class Javadoc): ONE
     * identities batch over the counted payslips' distinct employees, then
     * the 24Q skip rule filters to contributing rows. Null port (legacy
     * constructor) → both counts 0.
     */
    private TdsReturnResponse.Reconciliation reconciliation(String tenant, List<Payslip> countedPayslips,
                                                              BigDecimal deducted, BigDecimal deposited,
                                                              BigDecimal difference) {
        if (employeeTaxIdentityPort == null) {
            return new TdsReturnResponse.Reconciliation(deducted, deposited, difference, 0, 0);
        }
        Set<String> employeeIds = new LinkedHashSet<>();
        for (Payslip payslip : countedPayslips) {
            if (payslip.getEmployeeId() != null) {
                employeeIds.add(payslip.getEmployeeId());
            }
        }
        Map<String, EmployeeTaxIdentityPort.TaxIdentity> identities = employeeIds.isEmpty()
                ? Map.of()
                : employeeTaxIdentityPort.identitiesById(tenant, employeeIds);
        if (identities == null) {
            identities = Map.of();
        }
        long deductedRows = 0;
        long missingPanCount = 0;
        for (Payslip payslip : countedPayslips) {
            // 24Q skip rule (Salary24qExportServiceImpl): fully-zero rows carry
            // nothing to report and contribute no filing line.
            if (PayrollMapper.zeroIfNull(payslip.getGross()).signum() == 0
                    && PayrollMapper.zeroIfNull(payslip.getTds()).signum() == 0) {
                continue;
            }
            deductedRows++;
            EmployeeTaxIdentityPort.TaxIdentity identity = identities.get(payslip.getEmployeeId());
            // Presence only: absent identity or blank PAN counts; a
            // format-invalid PAN is present and deliberately NOT counted.
            if (identity == null || PayrollMapper.trimToNull(identity.pan()) == null) {
                missingPanCount++;
            }
        }
        return new TdsReturnResponse.Reconciliation(deducted, deposited, difference,
                missingPanCount, deductedRows);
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
