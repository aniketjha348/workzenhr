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
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Task 13 (§7b H1): payslip list/single reads stamp employeeName/employeeCode
 * (one {@code profilesById} batch) and periodMonth/periodYear/runStatus (one
 * tenant-scoped {@code findByTenantIdAndIdIn} batch) per call — no N+1, never
 * {@code findAllById}. Missing profile/run degrades to nulls with the name
 * falling back to the employee id; the legacy constructors (null port/repo)
 * degrade the same way.
 */
class PayslipServiceImplEnrichmentTest {

    private static final String TENANT = "tenant-a";

    private final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    private final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    private final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    private final EmployeePayrollProfilePort profilePort = mock(EmployeePayrollProfilePort.class);
    private final PayslipServiceImpl service =
            new PayslipServiceImpl(payslipRepository, arrearsRepository, runRepository, profilePort);

    private Payslip payslip(String id, String runId, String employeeId) {
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(runId);
        payslip.setEmployeeId(employeeId);
        return payslip;
    }

    private PayrollRun run(String id, int month, int year, String status) {
        PayrollRun run = new PayrollRun();
        run.setId(id);
        run.setTenantId(TENANT);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setStatus(status);
        return run;
    }

    private EmployeePayrollProfilePort.EmployeePayrollProfile profile(String employeeId, String code, String name) {
        return new EmployeePayrollProfilePort.EmployeePayrollProfile(
                employeeId, false, true, null, null, null, code, name, null, null);
    }

    @SuppressWarnings("unchecked")
    private static List<String> asIds(Iterable<String> ids) {
        List<String> out = new java.util.ArrayList<>();
        ids.forEach(out::add);
        return out;
    }

    @Test
    void listStampsNameCodePeriodAndRunStatusFromOneBatchEach() {
        List<Payslip> rows = List.of(
                payslip("ps1", "run-oct", "emp-1"),
                payslip("ps2", "run-oct", "emp-2"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-oct"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows, PageRequest.of(0, 20), rows.size()));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), any())).thenReturn(List.of());
        when(profilePort.profilesById(eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", profile("emp-1", "E001", "Asha Rao")));
        when(runRepository.findByTenantIdAndIdIn(eq(TENANT), any()))
                .thenReturn(List.of(run("run-oct", 10, 2026, "PAID")));

        PageResponse<PayslipResponse> page = service.listPayslipsForActor(TENANT, null, "run-oct", null, 1, 20);

        PayslipResponse first = page.items().get(0);
        assertThat(first.employeeName()).isEqualTo("Asha Rao");
        assertThat(first.employeeCode()).isEqualTo("E001");
        assertThat(first.periodMonth()).isEqualTo(10);
        assertThat(first.periodYear()).isEqualTo(2026);
        assertThat(first.runStatus()).isEqualTo("PAID");
        // emp-2 has no profile row: name falls back to the employee id, code null.
        PayslipResponse second = page.items().get(1);
        assertThat(second.employeeName()).isEqualTo("emp-2");
        assertThat(second.employeeCode()).isNull();
        assertThat(second.periodMonth()).isEqualTo(10);
        assertThat(second.runStatus()).isEqualTo("PAID");

        ArgumentCaptor<Iterable<String>> employeeIds = ArgumentCaptor.forClass(Iterable.class);
        verify(profilePort, times(1)).profilesById(eq(TENANT), employeeIds.capture());
        assertThat(asIds(employeeIds.getValue())).containsExactlyInAnyOrder("emp-1", "emp-2");
        ArgumentCaptor<Collection<String>> runIds = ArgumentCaptor.forClass(Collection.class);
        verify(runRepository, times(1)).findByTenantIdAndIdIn(eq(TENANT), runIds.capture());
        assertThat(runIds.getValue()).containsExactlyInAnyOrder("run-oct");
    }

    @Test
    void missingProfileAndRunYieldNullsWithNameFallbackToEmployeeId() {
        when(payslipRepository.findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-gone"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(payslip("ps1", "run-gone", "emp-9")),
                        PageRequest.of(0, 20), 1));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), any())).thenReturn(List.of());
        when(profilePort.profilesById(eq(TENANT), any())).thenReturn(Map.of());
        when(runRepository.findByTenantIdAndIdIn(eq(TENANT), any())).thenReturn(List.of());

        PageResponse<PayslipResponse> page = service.listPayslipsForActor(TENANT, null, "run-gone", null, 1, 20);

        PayslipResponse response = page.items().get(0);
        assertThat(response.employeeName()).isEqualTo("emp-9");
        assertThat(response.employeeCode()).isNull();
        assertThat(response.periodMonth()).isNull();
        assertThat(response.periodYear()).isNull();
        assertThat(response.runStatus()).isNull();
    }

    @Test
    void singleGetStampsEnrichmentFromTheSameBatches() {
        when(payslipRepository.findByTenantIdAndId(TENANT, "ps1"))
                .thenReturn(Optional.of(payslip("ps1", "run-oct", "emp-1")));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), any())).thenReturn(List.of());
        when(profilePort.profilesById(eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", profile("emp-1", "E001", "Asha Rao")));
        when(runRepository.findByTenantIdAndIdIn(eq(TENANT), any()))
                .thenReturn(List.of(run("run-oct", 10, 2026, "PAID")));

        PayslipResponse response = service.getPayslipForActor(TENANT, null, "ps1");

        assertThat(response.employeeName()).isEqualTo("Asha Rao");
        assertThat(response.employeeCode()).isEqualTo("E001");
        assertThat(response.periodMonth()).isEqualTo(10);
        assertThat(response.periodYear()).isEqualTo(2026);
        assertThat(response.runStatus()).isEqualTo("PAID");
        verify(profilePort, times(1)).profilesById(eq(TENANT), any());
        verify(runRepository, times(1)).findByTenantIdAndIdIn(eq(TENANT), any());
    }

    @Test
    void legacyConstructorWithoutProfilePortOrRunRepoDegradesToFallbacks() {
        PayslipServiceImpl legacy = new PayslipServiceImpl(payslipRepository, arrearsRepository);
        List<Payslip> rows = List.of(payslip("ps1", "run-oct", "emp-1"));
        when(payslipRepository.findByTenantId(eq(TENANT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows, PageRequest.of(0, 20), rows.size()));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), any())).thenReturn(List.of());

        PageResponse<PayslipResponse> page = legacy.listPayslipsForActor(TENANT, null, null, null, 1, 20);

        PayslipResponse response = page.items().get(0);
        assertThat(response.employeeName()).isEqualTo("emp-1");
        assertThat(response.employeeCode()).isNull();
        assertThat(response.periodMonth()).isNull();
        assertThat(response.periodYear()).isNull();
        assertThat(response.runStatus()).isNull();
    }

    @Test
    void mapperOverloadStampsAndSingleArgLeavesEnrichmentEmpty() {
        Payslip entity = payslip("ps1", "run-oct", "emp-1");

        PayslipResponse full = PayrollMapper.payslip(entity, true,
                profile("emp-1", "E001", "Asha Rao"), run("run-oct", 10, 2026, "PAID"));
        assertThat(full.hasArrears()).isTrue();
        assertThat(full.employeeName()).isEqualTo("Asha Rao");
        assertThat(full.employeeCode()).isEqualTo("E001");
        assertThat(full.periodMonth()).isEqualTo(10);
        assertThat(full.periodYear()).isEqualTo(2026);
        assertThat(full.runStatus()).isEqualTo("PAID");

        // Final fix wave: employeeCode is trimToNull'd like the name.
        PayslipResponse padded = PayrollMapper.payslip(entity, true,
                profile("emp-1", " CODE1 ", " Asha Rao "), null);
        assertThat(padded.employeeCode()).isEqualTo("CODE1");
        assertThat(padded.employeeName()).isEqualTo("Asha Rao");

        PayslipResponse bare = PayrollMapper.payslip(entity, true, null, null);
        assertThat(bare.employeeName()).isEqualTo("emp-1");
        assertThat(bare.employeeCode()).isNull();
        assertThat(bare.periodMonth()).isNull();
        assertThat(bare.runStatus()).isNull();

        // Export path (listRunPayslipsForExport) keeps the single-arg mapper:
        // flag false, name falls back to the employee id.
        PayslipResponse export = PayrollMapper.payslip(entity);
        assertThat(export.hasArrears()).isFalse();
        assertThat(export.employeeName()).isEqualTo("emp-1");
        assertThat(export.employeeCode()).isNull();
    }
}
