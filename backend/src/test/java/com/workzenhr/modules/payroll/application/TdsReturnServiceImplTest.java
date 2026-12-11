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
import com.workzenhr.modules.payroll.domain.TdsChallan;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.TdsChallanRepository;
import com.workzenhr.platform.tenant.EmployeeTaxIdentityPort;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Task 13 (§7b H7+M5): the TDS return gains a nested {@code reconciliation}
 * mirroring the flat totals plus filing-row counts — {@code deductedRows}
 * (24Q skip rule: gross≠0 || tds≠0) and {@code missingPanCount} (deducted
 * rows whose identity is absent or PAN blank; format-invalid PANs are NOT
 * counted) from ONE {@code identitiesById} batch. The flat fields are
 * unchanged (CSV controller + integration test depend on them). The legacy
 * 3-arg ctor (null identity port) leaves both counts 0 with totals intact.
 */
class TdsReturnServiceImplTest {

    private static final String TENANT = "tenant-a";

    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    private final TdsChallanRepository challanRepository = mock(TdsChallanRepository.class);
    private final EmployeeTaxIdentityPort identityPort = mock(EmployeeTaxIdentityPort.class);

    private PayrollRun run(String id, String status, int month, int year) {
        PayrollRun run = new PayrollRun();
        run.setId(id);
        run.setTenantId(TENANT);
        run.setStatus(status);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        return run;
    }

    private Payslip payslip(String id, String employeeId, String gross, String tds) {
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setEmployeeId(employeeId);
        payslip.setGross(gross == null ? null : new BigDecimal(gross));
        payslip.setTds(tds == null ? null : new BigDecimal(tds));
        return payslip;
    }

    private TdsChallan challan(String tdsAmount) {
        TdsChallan challan = new TdsChallan();
        challan.setTenantId(TENANT);
        challan.setFinancialYear("2026-27");
        challan.setQuarter(1);
        challan.setTdsAmount(new BigDecimal(tdsAmount));
        return challan;
    }

    /**
     * Q1 FY2026-27 fixture. Counted runs: run-apr (APPROVED, Apr), run-may
     * (PAID, May). Excluded: run-jun (DRAFT), run-jul (APPROVED but July).
     * Deducted TDS = 1000+0+0 + 1000+500+500+0 = 3000; deposited = 2500.
     * Deducted rows (gross≠0||tds≠0): ps1, ps3, ps4, ps5, ps6, ps7 = 6.
     * Missing PAN among them: ps3 (no identity), ps5 (blank PAN), ps7 (no
     * identity) = 3. ps6's PAN is format-invalid ("BAD") — NOT counted.
     */
    private void stubQuarter() {
        when(runRepository.findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(
                        run("run-jul", "APPROVED", 7, 2026),
                        run("run-jun", "DRAFT", 6, 2026),
                        run("run-may", "PAID", 5, 2026),
                        run("run-apr", "APPROVED", 4, 2026)), PageRequest.of(0, 1000), 4));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, "run-apr"))
                .thenReturn(List.of(
                        payslip("ps1", "emp-1", "50000", "1000"),
                        payslip("ps2", "emp-2", "0", "0"),
                        payslip("ps3", "emp-3", "30000", "0")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, "run-may"))
                .thenReturn(List.of(
                        payslip("ps4", "emp-1", "50000", "1000"),
                        payslip("ps5", "emp-4", "10000", "500"),
                        payslip("ps6", "emp-5", "10000", "500"),
                        payslip("ps7", "emp-2", "20000", "0")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, "run-jun"))
                .thenReturn(List.of(payslip("psx", "emp-1", "99999", "99999")));
        when(challanRepository.findByTenantIdAndFinancialYearAndQuarterAndDeletedAtIsNull(TENANT, "2026-27", 1))
                .thenReturn(List.of(challan("2500")));
    }

    private static List<String> idsOf(Iterable<String> ids) {
        List<String> out = new ArrayList<>();
        ids.forEach(out::add);
        return out;
    }

    @Test
    void reconciliationMirrorsFlatTotalsAndCountsRowsWithOneIdentityBatch() {
        stubQuarter();
        when(identityPort.identitiesById(eq(TENANT), any()))
                .thenReturn(Map.of(
                        "emp-1", new EmployeeTaxIdentityPort.TaxIdentity("emp-1", "Asha Rao", "ABCDE1234F"),
                        "emp-4", new EmployeeTaxIdentityPort.TaxIdentity("emp-4", "Bala Dev", "  "),
                        "emp-5", new EmployeeTaxIdentityPort.TaxIdentity("emp-5", "Chet Ana", "BAD")));
        TdsReturnServiceImpl service =
                new TdsReturnServiceImpl(runRepository, payslipRepository, challanRepository, identityPort);

        TdsReturnResponse response = service.getTdsReturn(TENANT, "2026-27", 1, "json");

        // Flat fields unchanged (CSV controller + integration test depend on them).
        assertThat(response.totalTds()).isEqualByComparingTo("3000");
        assertThat(response.totalDeposited()).isEqualByComparingTo("2500");
        assertThat(response.difference()).isEqualByComparingTo("500");
        // Nested reconciliation mirrors the flat totals and adds the row counts.
        assertThat(response.reconciliation()).isNotNull();
        assertThat(response.reconciliation().deducteeTds()).isEqualByComparingTo(response.totalTds());
        assertThat(response.reconciliation().challanTds()).isEqualByComparingTo(response.totalDeposited());
        assertThat(response.reconciliation().difference()).isEqualByComparingTo(response.difference());
        assertThat(response.reconciliation().deductedRows()).isEqualTo(6);
        assertThat(response.reconciliation().missingPanCount()).isEqualTo(3);

        ArgumentCaptor<Iterable<String>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(identityPort, times(1)).identitiesById(eq(TENANT), captor.capture());
        assertThat(idsOf(captor.getValue())).containsExactlyInAnyOrder("emp-1", "emp-2", "emp-3", "emp-4", "emp-5");
    }

    @Test
    void legacyThreeArgCtorLeavesCountsZeroWithTotalsIntact() {
        stubQuarter();
        TdsReturnServiceImpl legacy = new TdsReturnServiceImpl(runRepository, payslipRepository, challanRepository);

        TdsReturnResponse response = legacy.getTdsReturn(TENANT, "2026-27", 1, "json");

        assertThat(response.totalTds()).isEqualByComparingTo("3000");
        assertThat(response.totalDeposited()).isEqualByComparingTo("2500");
        assertThat(response.difference()).isEqualByComparingTo("500");
        assertThat(response.reconciliation()).isNotNull();
        assertThat(response.reconciliation().deducteeTds()).isEqualByComparingTo("3000");
        assertThat(response.reconciliation().challanTds()).isEqualByComparingTo("2500");
        assertThat(response.reconciliation().difference()).isEqualByComparingTo("500");
        assertThat(response.reconciliation().missingPanCount()).isZero();
        assertThat(response.reconciliation().deductedRows()).isZero();
    }

    @Test
    void compatSixArgCtorDefaultsReconciliationNull() {
        TdsReturnResponse flat = new TdsReturnResponse("2026-27", 1,
                new BigDecimal("10"), new BigDecimal("4"), new BigDecimal("6"), "json");

        assertThat(flat.totalTds()).isEqualByComparingTo("10");
        assertThat(flat.reconciliation()).isNull();
    }
}
