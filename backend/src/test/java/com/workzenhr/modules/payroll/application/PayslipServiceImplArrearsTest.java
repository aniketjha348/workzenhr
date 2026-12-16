package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Wave F5 arrears read path: tenant-scoped run lines narrowed to the
 * payslip's employee, ordered by past period with the __STATUTORY__ row
 * last per period, under the same self-scope as the payslip read.
 */
class PayslipServiceImplArrearsTest {

    private static final String TENANT = "tenant-a";
    private static final String RUN_ID = "run-oct";
    private static final String PAYSLIP_ID = "ps-oct-1";
    private static final String EMPLOYEE = "emp-1";

    private final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    private final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    private final PayslipServiceImpl service = new PayslipServiceImpl(payslipRepository, arrearsRepository);

    private Payslip payslip() {
        Payslip payslip = new Payslip();
        payslip.setId(PAYSLIP_ID);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(RUN_ID);
        payslip.setEmployeeId(EMPLOYEE);
        return payslip;
    }

    private PayrollArrearsLine line(String employeeId, int month, String componentKey, String category,
                                    String finalized, String revised, String delta, String statutoryJson) {
        PayrollArrearsLine line = new PayrollArrearsLine();
        line.setId("arr-" + employeeId + "-" + month + "-" + componentKey);
        line.setTenantId(TENANT);
        line.setEmployeeId(employeeId);
        line.setPayoutRunId(RUN_ID);
        line.setSourcePayslipId("ps-sep-1");
        line.setRevisedStructureId("struct-2");
        line.setPeriodYear(2026);
        line.setPeriodMonth(month);
        line.setKind("REVISION");
        line.setComponentKey(componentKey);
        line.setCategory(category);
        line.setFinalizedAmount(new BigDecimal(finalized));
        line.setRevisedAmount(new BigDecimal(revised));
        line.setDeltaAmount(new BigDecimal(delta));
        line.setStatutoryDeltasJson(statutoryJson);
        return line;
    }

    private void stubPayslip() {
        when(payslipRepository.findByTenantIdAndId(TENANT, PAYSLIP_ID)).thenReturn(Optional.of(payslip()));
    }

    @Test
    void returnsOnlyPayslipEmployeeLinesSortedByPeriodWithStatutoryLast() {
        stubPayslip();
        PayrollArrearsLine octHra = line(EMPLOYEE, 10, "HRA", "EARNING", "0", "2000", "2000", null);
        PayrollArrearsLine sepStatutory = line(EMPLOYEE, 9, "__STATUTORY__", "STATUTORY",
                "43800", "48200", "4400",
                "{\"deltaGross\":5000,\"deltaPfEmployee\":600,\"deltaNet\":4400}");
        PayrollArrearsLine sepBasic = line(EMPLOYEE, 9, "BASIC", "EARNING", "50000", "55000", "5000", null);
        PayrollArrearsLine otherEmployee = line("emp-2", 9, "BASIC", "EARNING", "50000", "55000", "5000", null);
        when(arrearsRepository.findByTenantIdAndPayoutRunId(TENANT, RUN_ID))
                .thenReturn(List.of(octHra, sepStatutory, sepBasic, otherEmployee));

        PayslipArrearsResponse response = service.getPayslipArrearsForActor(TENANT, null, PAYSLIP_ID);

        assertThat(response.payslipId()).isEqualTo(PAYSLIP_ID);
        assertThat(response.payrollRunId()).isEqualTo(RUN_ID);
        assertThat(response.employeeId()).isEqualTo(EMPLOYEE);
        assertThat(response.hasArrears()).isTrue();
        assertThat(response.lines()).extracting(PayslipArrearsLineResponse::componentKey)
                .containsExactly("BASIC", "__STATUTORY__", "HRA");
        PayslipArrearsLineResponse basic = response.lines().get(0);
        assertThat(basic.periodYear()).isEqualTo(2026);
        assertThat(basic.periodMonth()).isEqualTo(9);
        assertThat(basic.kind()).isEqualTo("REVISION");
        assertThat(basic.category()).isEqualTo("EARNING");
        assertThat(basic.finalizedAmount()).isEqualByComparingTo("50000");
        assertThat(basic.revisedAmount()).isEqualByComparingTo("55000");
        assertThat(basic.deltaAmount()).isEqualByComparingTo("5000");
        assertThat(basic.sourcePayslipId()).isEqualTo("ps-sep-1");
        PayslipArrearsLineResponse statutory = response.lines().get(1);
        assertThat(statutory.category()).isEqualTo("STATUTORY");
        assertThat(statutory.deltaAmount()).isEqualByComparingTo("4400");
        assertThat(statutory.statutoryDeltasJson()).contains("\"deltaGross\":5000");
    }

    @Test
    void scopedCallerReadingAnotherEmployeesPayslipGetsNotFound() {
        stubPayslip();

        assertThatThrownBy(() -> service.getPayslipArrearsForActor(TENANT, "emp-2", PAYSLIP_ID))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(404);
                    assertThat(ex.getMessage()).contains("Payslip not found");
                });
    }

    @Test
    void payslipWithoutArrearsReturnsEmptyLines() {
        stubPayslip();
        when(arrearsRepository.findByTenantIdAndPayoutRunId(TENANT, RUN_ID)).thenReturn(List.of());

        PayslipArrearsResponse response = service.getPayslipArrearsForActor(TENANT, EMPLOYEE, PAYSLIP_ID);

        assertThat(response.hasArrears()).isFalse();
        assertThat(response.lines()).isEmpty();
        assertThat(response.employeeId()).isEqualTo(EMPLOYEE);
    }

    @Test
    void legacyConstructorWithoutArrearsRepositoryReadsAsEmpty() {
        stubPayslip();
        PayslipServiceImpl legacy = new PayslipServiceImpl(payslipRepository);

        PayslipArrearsResponse response = legacy.getPayslipArrearsForActor(TENANT, null, PAYSLIP_ID);

        assertThat(response.hasArrears()).isFalse();
        assertThat(response.lines()).isEmpty();
    }
}
