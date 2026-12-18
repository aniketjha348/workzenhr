package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;

/**
 * Previous-run selection for the variance report: same run type and pay-group
 * scope, earlier period, and never a cancelled/reversed run as the baseline.
 */
class PayrollRunServiceImplVarianceTest extends PayrollRunServiceImplTestBase {

    @Test
    void picksTheLatestEarlierComparableRun() {
        PayrollRun current = run("DRAFT");
        current.setTotalGross(new BigDecimal("120000"));
        current.setTotalNet(new BigDecimal("100000"));
        current.setEmployeeCount(2);
        PayrollRun cancelled = candidate("run-cancelled", 12, 2026, "CANCELLED", null);
        PayrollRun otherGroup = candidate("run-other-group", 11, 2026, "PAID", "pg-1");
        PayrollRun reversed = candidate("run-reversed", 10, 2026, "REVERSED", null);
        PayrollRun comparable = candidate("run-11", 11, 2026, "PAID", null);
        comparable.setTotalGross(new BigDecimal("90000"));
        comparable.setTotalNet(new BigDecimal("75000"));
        comparable.setEmployeeCount(2);

        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(current));
        when(runRepository.findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(eq(TENANT), any()))
                .thenReturn(new PageImpl<>(List.of(current, cancelled, otherGroup, reversed, comparable)));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(slip("emp-1", "60000", "50000"), slip("emp-2", "60000", "50000")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, "run-11"))
                .thenReturn(List.of(slip("emp-1", "45000", "37500"), slip("emp-2", "45000", "37500")));

        PayrollRunVarianceResponse report = service.getVarianceReport(TENANT, RUN_ID);

        assertThat(report.previousRunId()).isEqualTo("run-11");
        assertThat(report.previousPeriodMonth()).isEqualTo(11);
        assertThat(report.net().delta()).isEqualByComparingTo("25000");
        assertThat(report.employees()).hasSize(2);
    }

    @Test
    void noComparableRunLeavesTheComparisonEmpty() {
        PayrollRun current = run("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(current));
        when(runRepository.findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(eq(TENANT), any()))
                .thenReturn(new PageImpl<>(List.of(current,
                        candidate("run-cancelled", 11, 2026, "CANCELLED", null))));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(List.of());

        PayrollRunVarianceResponse report = service.getVarianceReport(TENANT, RUN_ID);

        assertThat(report.previousRunId()).isNull();
        assertThat(report.net().previous()).isNull();
        assertThat(report.employees()).isEmpty();
    }

    private static PayrollRun candidate(String id, int month, int year, String status, String payGroupId) {
        PayrollRun run = new PayrollRun();
        run.setId(id);
        run.setTenantId(TENANT);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setStatus(status);
        run.setRunType("REGULAR");
        run.setPayGroupId(payGroupId);
        return run;
    }

    private static Payslip slip(String employeeId, String gross, String net) {
        Payslip payslip = new Payslip();
        payslip.setId("ps-" + employeeId);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(RUN_ID);
        payslip.setEmployeeId(employeeId);
        payslip.setGross(new BigDecimal(gross));
        payslip.setNet(new BigDecimal(net));
        return payslip;
    }
}
