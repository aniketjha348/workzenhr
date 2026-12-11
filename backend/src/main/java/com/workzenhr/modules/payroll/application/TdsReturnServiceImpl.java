package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.TdsChallan;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.TdsChallanRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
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
 */
@Service
@Transactional(readOnly = true)
public class TdsReturnServiceImpl implements TdsReturnService {

    private static final Set<String> COUNTED_RUN_STATUSES = Set.of("APPROVED", "PAID");

    private final PayrollRunRepository runRepository;
    private final PayslipRepository payslipRepository;
    private final TdsChallanRepository challanRepository;

    public TdsReturnServiceImpl(PayrollRunRepository runRepository, PayslipRepository payslipRepository,
                                TdsChallanRepository challanRepository) {
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.challanRepository = challanRepository;
    }

    @Override
    public TdsReturnResponse getTdsReturn(String tenantId, String financialYear, Integer quarter, String format) {
        String tenant = PayrollMapper.tenant(tenantId);
        int startYear = startYear(financialYear);
        int resolvedQuarter = quarter == null ? 1 : quarter;
        List<Integer> months = monthsOf(resolvedQuarter);

        BigDecimal deducted = BigDecimal.ZERO;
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
            }
        }

        BigDecimal deposited = BigDecimal.ZERO;
        for (TdsChallan challan : challanRepository
                .findByTenantIdAndFinancialYearAndQuarterAndDeletedAtIsNull(tenant, financialYear, resolvedQuarter)) {
            deposited = deposited.add(PayrollMapper.zeroIfNull(challan.getTdsAmount()));
        }
        return new TdsReturnResponse(financialYear, resolvedQuarter, deducted, deposited,
                deducted.subtract(deposited), format);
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
