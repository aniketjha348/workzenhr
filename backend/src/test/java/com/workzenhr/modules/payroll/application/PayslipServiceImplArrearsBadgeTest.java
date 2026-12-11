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
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Wave BK follow-up arrears badge: list reads stamp
 * {@code PayslipResponse.hasArrears} from ONE batch arrears query per call
 * (distinct payout runs of the returned page), matched on (run, employee).
 * The mock verifications pin the no-N+1 contract.
 */
class PayslipServiceImplArrearsBadgeTest {

    private static final String TENANT = "tenant-a";

    private final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    private final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    private final PayslipServiceImpl service = new PayslipServiceImpl(payslipRepository, arrearsRepository);

    private Payslip payslip(String id, String runId, String employeeId) {
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(runId);
        payslip.setEmployeeId(employeeId);
        return payslip;
    }

    private PayrollArrearsLine arrearsLine(String runId, String employeeId) {
        PayrollArrearsLine line = new PayrollArrearsLine();
        line.setId("arr-" + runId + "-" + employeeId);
        line.setTenantId(TENANT);
        line.setPayoutRunId(runId);
        line.setEmployeeId(employeeId);
        line.setComponentKey("BASIC");
        line.setCategory("EARNING");
        return line;
    }

    private List<Boolean> flags(PageResponse<PayslipResponse> page) {
        return page.items().stream().map(PayslipResponse::hasArrears).toList();
    }

    @Test
    void pagedListStampsFlagPerEmployeeAndRunFromSingleBatchQuery() {
        // ps1: run-oct/emp-1 (arrears) | ps2: run-oct/emp-2 (same run, other
        // employee) | ps3: run-nov/emp-1 (no lines) | ps4: run-sep/emp-3
        // (lines exist but only for emp-9).
        List<Payslip> rows = List.of(
                payslip("ps1", "run-oct", "emp-1"),
                payslip("ps2", "run-oct", "emp-2"),
                payslip("ps3", "run-nov", "emp-1"),
                payslip("ps4", "run-sep", "emp-3"));
        when(payslipRepository.findByTenantId(eq(TENANT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows, PageRequest.of(0, 20), rows.size()));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), any()))
                .thenReturn(List.of(arrearsLine("run-oct", "emp-1"), arrearsLine("run-sep", "emp-9")));

        PageResponse<PayslipResponse> page = service.listPayslipsForActor(TENANT, null, null, null, 1, 20);

        assertThat(flags(page)).containsExactly(true, false, false, false);
        // Final fix wave: non-run branch must carry the id ASC tiebreak
        // (createdAt ties are otherwise unstable at page boundaries).
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(payslipRepository, times(1))
                .findByTenantId(eq(TENANT), pageable.capture());
        assertThat(pageable.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
        assertThat(pageable.getValue().getSort().getOrderFor("id").getDirection())
                .isEqualTo(Sort.Direction.ASC);
        ArgumentCaptor<Collection<String>> runIds = ArgumentCaptor.forClass(Collection.class);
        verify(arrearsRepository, times(1)).findByTenantIdAndPayoutRunIdIn(eq(TENANT), runIds.capture());
        assertThat(runIds.getValue()).containsExactlyInAnyOrder("run-oct", "run-nov", "run-sep");
        verify(arrearsRepository, never()).findByTenantIdAndPayoutRunId(any(), any());
    }

    @Test
    void runScopedListStampsFlagFromSingleBatchQuery() {
        List<Payslip> rows = List.of(
                payslip("ps1", "run-oct", "emp-1"),
                payslip("ps2", "run-oct", "emp-2"));
        // Task 15: run scope is DB-paginated via the Page finder (sort
        // createdAt DESC, id ASC tiebreak), never the whole-run List fetch.
        when(payslipRepository.findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-oct"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows, PageRequest.of(0, 20), rows.size()));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), eq(List.of("run-oct"))))
                .thenReturn(List.of(arrearsLine("run-oct", "emp-2")));

        PageResponse<PayslipResponse> page = service.listPayslipsForActor(TENANT, null, "run-oct", null, 1, 20);

        assertThat(flags(page)).containsExactly(false, true);
        assertThat(page.total()).isEqualTo(2L);
        verify(arrearsRepository, times(1)).findByTenantIdAndPayoutRunIdIn(eq(TENANT), eq(List.of("run-oct")));
        verify(arrearsRepository, never()).findByTenantIdAndPayoutRunId(any(), any());
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(payslipRepository, times(1))
                .findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-oct"), pageable.capture());
        assertThat(pageable.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
        assertThat(pageable.getValue().getSort().getOrderFor("id").getDirection())
                .isEqualTo(Sort.Direction.ASC);
        verify(payslipRepository, never()).findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-oct"));
    }

    @Test
    void runAndEmployeeScopedListUsesEmployeePageFinderAndTotalFromPage() {
        // Task 15: run+employee scope must hit the run+employee Page finder
        // and surface getTotalElements(), not the loaded content size.
        // pageSize 1 keeps PageImpl's total at 7 (a short content page would
        // repin the total to the content size); the assertion still proves
        // the response total comes from getTotalElements(), not content.
        when(payslipRepository.findByTenantIdAndPayrollRunIdAndEmployeeId(
                eq(TENANT), eq("run-oct"), eq("emp-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(payslip("ps1", "run-oct", "emp-1")),
                        PageRequest.of(0, 1), 7));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), any()))
                .thenReturn(List.of(arrearsLine("run-oct", "emp-1")));

        PageResponse<PayslipResponse> page =
                service.listPayslipsForActor(TENANT, "emp-1", "run-oct", null, 1, 1);

        assertThat(page.total()).isEqualTo(7L);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.pageSize()).isEqualTo(1);
        assertThat(flags(page)).containsExactly(true);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(payslipRepository, times(1)).findByTenantIdAndPayrollRunIdAndEmployeeId(
                eq(TENANT), eq("run-oct"), eq("emp-1"), pageable.capture());
        assertThat(pageable.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
        assertThat(pageable.getValue().getSort().getOrderFor("id").getDirection())
                .isEqualTo(Sort.Direction.ASC);
        verify(payslipRepository, never())
                .findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-oct"), ArgumentMatchers.<Pageable>any());
        verify(payslipRepository, never()).findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-oct"));
    }

    @Test
    void employeeScopedPagedListFlagsFalseOnEmptyBatch() {
        List<Payslip> rows = List.of(payslip("ps1", "run-oct", "emp-1"));
        when(payslipRepository.findByTenantIdAndEmployeeId(eq(TENANT), eq("emp-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows, PageRequest.of(0, 20), rows.size()));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), any())).thenReturn(List.of());

        PageResponse<PayslipResponse> page = service.listPayslipsForActor(TENANT, "emp-1", null, null, 1, 20);

        assertThat(flags(page)).containsExactly(false);
        verify(arrearsRepository, times(1)).findByTenantIdAndPayoutRunIdIn(eq(TENANT), eq(List.of("run-oct")));
    }

    @Test
    void legacyConstructorWithoutArrearsRepositoryFlagsFalse() {
        PayslipServiceImpl legacy = new PayslipServiceImpl(payslipRepository);
        List<Payslip> rows = List.of(payslip("ps1", "run-oct", "emp-1"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(eq(TENANT), eq("run-oct"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows, PageRequest.of(0, 20), rows.size()));

        PageResponse<PayslipResponse> page = legacy.listPayslipsForActor(TENANT, null, "run-oct", null, 1, 20);

        assertThat(flags(page)).containsExactly(false);
    }

    @Test
    void singleGetStampsFlagFromBatchQuery() {
        when(payslipRepository.findByTenantIdAndId(TENANT, "ps1"))
                .thenReturn(Optional.of(payslip("ps1", "run-oct", "emp-1")));
        when(arrearsRepository.findByTenantIdAndPayoutRunIdIn(eq(TENANT), eq(List.of("run-oct"))))
                .thenReturn(List.of(arrearsLine("run-oct", "emp-1")));

        PayslipResponse response = service.getPayslipForActor(TENANT, null, "ps1");

        assertThat(response.hasArrears()).isTrue();
        verify(arrearsRepository, times(1)).findByTenantIdAndPayoutRunIdIn(eq(TENANT), eq(List.of("run-oct")));
    }

    @Test
    void compatConstructorDefaultsHasArrearsFalse() {
        // Legacy 35-arg arity (pre-badge call sites) defaults the flag false.
        PayslipResponse legacy = new PayslipResponse("ps-x", "run-oct", "emp-1",
                null, null, null, null, null, null, null,             // 7 nulls (workingDays..variablePay)
                null, null, null, null, null, null, null, null, null, null, // 10 nulls (gross..tds)
                null, null, null, null, null, null, null, null, null, null, // 10 nulls (professionalTax..paymentStatus)
                null, null, null, null, null);                        // 5 nulls (paymentDate..calculationSnapshot)
        assertThat(legacy.id()).isEqualTo("ps-x");
        assertThat(legacy.hasArrears()).isFalse();

        PayslipResponse flagged = new PayslipResponse("ps-x", "run-oct", "emp-1",
                null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, true);
        assertThat(flagged.hasArrears()).isTrue();

        // Mapper precedent: payslip(entity) stays false, batch overload stamps.
        Payslip entity = payslip("ps-x", "run-oct", "emp-1");
        assertThat(PayrollMapper.payslip(entity).hasArrears()).isFalse();
        assertThat(PayrollMapper.payslip(entity, true).hasArrears()).isTrue();
    }
}
