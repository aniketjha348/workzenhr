package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryStructureRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Task 13 (§7b H1): the run-detail payslip rows carry the same enrichment as
 * the payslip list — name/code via the existing assembler profile funnel
 * (one batch) and period/runStatus from the already-loaded run.
 */
class PayrollRunDetailEnrichmentTest {

    private static final String TENANT = "tenant-a";
    private static final String RUN_ID = "run-1";

    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    private final EmployeePayrollProfilePort profilePort = mock(EmployeePayrollProfilePort.class);

    private PayrollRunServiceImpl service() {
        return new PayrollRunServiceImpl(runRepository, payslipRepository,
                mock(PayrollRuleRepository.class), mock(SalaryStructureRepository.class),
                mock(EmployeeTaxProfileRepository.class), mock(InvestmentProofRepository.class),
                mock(EmployeeLoanRepository.class), mock(LoanInstallmentRepository.class),
                mock(SalaryTemplateRepository.class), mock(TemplateComponentRepository.class),
                mock(SalaryComponentRepository.class), mock(AttendanceLopPort.class), profilePort);
    }

    private PayrollRun run() {
        PayrollRun run = new PayrollRun();
        run.setId(RUN_ID);
        run.setTenantId(TENANT);
        run.setPeriodMonth(10);
        run.setPeriodYear(2026);
        run.setStatus("PAID");
        return run;
    }

    private Payslip payslip(String id, String employeeId) {
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(RUN_ID);
        payslip.setEmployeeId(employeeId);
        return payslip;
    }

    @Test
    void detailRowsCarryNameCodePeriodAndRunStatus() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run()));
        List<Payslip> rows = List.of(payslip("ps1", "emp-1"), payslip("ps2", "emp-2"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(eq(TENANT), eq(RUN_ID),
                ArgumentMatchers.<org.springframework.data.domain.Pageable>any()))
                .thenReturn(new PageImpl<>(rows, PageRequest.of(0, 20), rows.size()));
        when(profilePort.profilesById(eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", new EmployeePayrollProfilePort.EmployeePayrollProfile(
                        "emp-1", false, true, null, null, null, "E001", "Asha Rao", null, null)));

        PayrollRunDetailResponse detail = service().getPayrollRunDetail(TENANT, RUN_ID, 1, 20);

        assertThat(detail.payslips()).hasSize(2);
        PayslipResponse first = detail.payslips().get(0);
        assertThat(first.employeeName()).isEqualTo("Asha Rao");
        assertThat(first.employeeCode()).isEqualTo("E001");
        assertThat(first.periodMonth()).isEqualTo(10);
        assertThat(first.periodYear()).isEqualTo(2026);
        assertThat(first.runStatus()).isEqualTo("PAID");
        PayslipResponse second = detail.payslips().get(1);
        assertThat(second.employeeName()).isEqualTo("emp-2");
        assertThat(second.employeeCode()).isNull();
        assertThat(second.periodMonth()).isEqualTo(10);
        assertThat(second.runStatus()).isEqualTo("PAID");
        verify(profilePort, times(1)).profilesById(eq(TENANT), any());
    }
}
