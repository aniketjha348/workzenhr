package com.workzenhr.modules.payroll.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.calculators.YtdContext;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** YTD preload must use one batched payslip query, not one query per employee. */
class PayrollRunComputeAssemblerYtdBatchTest {

    private static Payslip slip(String employeeId, String runId, String gross, String tds,
                                String pt, String basic, String hra, LocalDateTime createdAt) {
        Payslip p = new Payslip();
        p.setEmployeeId(employeeId);
        p.setPayrollRunId(runId);
        p.setGross(new BigDecimal(gross));
        p.setTds(new BigDecimal(tds));
        p.setProfessionalTax(new BigDecimal(pt));
        p.setBasic(new BigDecimal(basic));
        p.setHra(new BigDecimal(hra));
        p.setCreatedAt(createdAt);
        return p;
    }

    private static SalaryStructure structure(String employeeId) {
        SalaryStructure s = new SalaryStructure();
        s.setEmployeeId(employeeId);
        return s;
    }

    private static PayrollRun run() {
        PayrollRun run = new PayrollRun();
        run.setTenantId("tenant-1");
        run.setPeriodMonth(2);
        run.setPeriodYear(2026);
        return run;
    }

    @Test
    void preloadsYtdForAllEmployeesFromOneQuery() {
        PayslipRepository repo = mock(PayslipRepository.class);
        PayrollRunComputeAssembler assembler = new PayrollRunComputeAssembler(
                null, repo, null, null, null, null, null, null, null, null, null, null, null);
        LocalDateTime t1 = LocalDateTime.of(2025, 5, 1, 10, 0);
        LocalDateTime t2 = LocalDateTime.of(2025, 6, 1, 10, 0);
        when(repo.findByTenantIdAndPayrollRunIdIn(anyString(), any()))
                .thenReturn(List.of(
                        slip("emp-1", "r1", "1000", "50", "20", "500", "200", t1),
                        slip("emp-1", "r2", "1100", "60", "20", "550", "220", t2),
                        slip("emp-2", "r1", "2000", "100", "30", "1000", "300", t1)));
        Set<String> paidRunIds = Set.of("r1", "r2");
        Map<String, YtdContext> out = new HashMap<>();

        boolean preloaded = assembler.preloadYtd("tenant-1", run(),
                paidRunIds,
                List.of(structure("emp-1"), structure("emp-2"), structure("emp-3")),
                Map.of(), out);

        assertTrue(preloaded);
        YtdContext emp1 = out.get("emp-1");
        assertEquals(0, new BigDecimal("2100").compareTo(emp1.gross()));
        assertEquals(0, new BigDecimal("110").compareTo(emp1.tds()));
        assertEquals(0, new BigDecimal("40").compareTo(emp1.pt()));
        assertEquals(0, new BigDecimal("1050").compareTo(emp1.basic()));
        assertEquals(0, new BigDecimal("420").compareTo(emp1.hra()));
        assertEquals(0, new BigDecimal("2000").compareTo(out.get("emp-2").gross()));
        // emp-3 has no prior payslip in the paid runs: first-payslip YTD, no per-employee query.
        YtdContext emp3 = out.get("emp-3");
        assertEquals(0, BigDecimal.ZERO.compareTo(emp3.gross()));
        // Feb 2026 -> Feb..Mar = 2 remaining months.
        assertEquals(2, emp3.remainingMonths());
        verify(repo, never()).findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(anyString(), anyString(), any());
    }

    @Test
    void emptyBatchLeavesLegacyFallbackAvailable() {
        PayslipRepository repo = mock(PayslipRepository.class);
        when(repo.findByTenantIdAndPayrollRunIdIn(anyString(), any())).thenReturn(List.of());
        PayrollRunComputeAssembler assembler = new PayrollRunComputeAssembler(
                null, repo, null, null, null, null, null, null, null, null, null, null, null);

        assertFalse(assembler.preloadYtd("tenant-1", run(), Set.of("r1"),
                List.of(structure("emp-1")), Map.of(), new HashMap<>()));
    }
}
