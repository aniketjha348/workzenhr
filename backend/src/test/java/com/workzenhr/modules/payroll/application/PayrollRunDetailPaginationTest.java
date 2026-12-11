package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryStructureRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Task 15 (audit §9): run-detail reads are DB-paginated via the Page finder
 * (createdAt DESC, id ASC tiebreak) — total from {@code getTotalElements()},
 * never the whole-run List + in-memory subList. T13 enrichment (one batch
 * profile lookup over the page slice + loaded run period/status) and the
 * arrears badge flag are preserved.
 */
class PayrollRunDetailPaginationTest {

    private static final String TENANT = "tenant-a";
    private static final String RUN_ID = "run-1";

    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    private final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    private final EmployeePayrollProfilePort profilePort = mock(EmployeePayrollProfilePort.class);

    private PayrollRunServiceImpl service() {
        return new PayrollRunServiceImpl(runRepository, payslipRepository,
                mock(PayrollRuleRepository.class), mock(SalaryStructureRepository.class),
                mock(EmployeeTaxProfileRepository.class), mock(InvestmentProofRepository.class),
                mock(EmployeeLoanRepository.class), mock(LoanInstallmentRepository.class),
                mock(SalaryTemplateRepository.class), mock(TemplateComponentRepository.class),
                mock(SalaryComponentRepository.class), mock(AttendanceLopPort.class), profilePort,
                arrearsRepository);
    }

    private Payslip payslip(String id, String employeeId) {
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(RUN_ID);
        payslip.setEmployeeId(employeeId);
        return payslip;
    }

    private PayrollArrearsLine arrearsLine(String employeeId) {
        PayrollArrearsLine line = new PayrollArrearsLine();
        line.setId("arr-1");
        line.setTenantId(TENANT);
        line.setPayoutRunId(RUN_ID);
        line.setEmployeeId(employeeId);
        line.setComponentKey("BASIC");
        line.setCategory("EARNING");
        return line;
    }

    @Test
    void detailUsesPageFinderTotalAndPreservesEnrichmentAndArrearsFlag() {
        PayrollRun run = new PayrollRun();
        run.setId(RUN_ID);
        run.setTenantId(TENANT);
        run.setPeriodMonth(10);
        run.setPeriodYear(2026);
        run.setStatus("PAID");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        List<Payslip> slice = List.of(payslip("ps101", "emp-1"), payslip("ps102", "emp-2"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(eq(TENANT), eq(RUN_ID), any(Pageable.class)))
                .thenReturn(new PageImpl<>(slice, PageRequest.of(1, 100), 250));
        when(arrearsRepository.findByTenantIdAndPayoutRunId(eq(TENANT), eq(RUN_ID)))
                .thenReturn(List.of(arrearsLine("emp-2")));
        when(profilePort.profilesById(eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", new EmployeePayrollProfilePort.EmployeePayrollProfile(
                        "emp-1", false, true, null, null, null, "E001", "Asha Rao", null, null)));

        PayrollRunDetailResponse detail = service().getPayrollRunDetail(TENANT, RUN_ID, 2, 100);

        assertThat(detail.total()).isEqualTo(250L);
        assertThat(detail.totalPayslipsAlias()).isEqualTo(250L);
        assertThat(detail.page()).isEqualTo(2);
        assertThat(detail.pageSize()).isEqualTo(100);
        assertThat(detail.payslips()).hasSize(2);
        // T13 enrichment preserved on the page slice.
        PayslipResponse first = detail.payslips().get(0);
        assertThat(first.employeeName()).isEqualTo("Asha Rao");
        assertThat(first.employeeCode()).isEqualTo("E001");
        assertThat(first.periodMonth()).isEqualTo(10);
        assertThat(first.periodYear()).isEqualTo(2026);
        assertThat(first.runStatus()).isEqualTo("PAID");
        assertThat(first.hasArrears()).isFalse();
        PayslipResponse second = detail.payslips().get(1);
        assertThat(second.employeeName()).isEqualTo("emp-2");
        assertThat(second.hasArrears()).isTrue();
        assertThat(second.runStatus()).isEqualTo("PAID");

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(payslipRepository, times(1))
                .findByTenantIdAndPayrollRunId(eq(TENANT), eq(RUN_ID), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(100);
        assertThat(pageable.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
        assertThat(pageable.getValue().getSort().getOrderFor("id").getDirection())
                .isEqualTo(Sort.Direction.ASC);
        // Whole-run List fetch is no longer used by this read path.
        verify(payslipRepository, never()).findByTenantIdAndPayrollRunId(eq(TENANT), eq(RUN_ID));

        ArgumentCaptor<Iterable<String>> employeeIds = ArgumentCaptor.forClass(Iterable.class);
        verify(profilePort, times(1)).profilesById(eq(TENANT), employeeIds.capture());
        List<String> captured = new ArrayList<>();
        employeeIds.getValue().forEach(captured::add);
        assertThat(captured).containsExactlyInAnyOrder("emp-1", "emp-2");
    }
}
