package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.SalaryStructure;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExitPayrollPortAdapterTest {

    private static SalaryStructure structure(String basic, String hra, String other, String variable) {
        SalaryStructure s = new SalaryStructure();
        s.setId("struct-1");
        s.setTenantId("tenant-1");
        s.setEmployeeId("emp-1");
        s.setBasicMonthly(new BigDecimal(basic));
        s.setHraMonthly(new BigDecimal(hra));
        s.setOtherAllowancesMonthly(new BigDecimal(other));
        s.setVariablePayMonthly(new BigDecimal(variable));
        s.setEffectiveFrom(LocalDate.parse("2026-01-01"));
        return s;
    }

    @Test
    void salaryBaseSumsTheFourMonthlyBuckets() {
        SalaryStructureRepository repository = mock(SalaryStructureRepository.class);
        PayslipRepository payslipRepository = mock(PayslipRepository.class);
        when(repository.findFirstByTenantIdAndEmployeeIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                "tenant-1", "emp-1", LocalDate.parse("2026-07-15")))
                .thenReturn(Optional.of(structure("40000", "16000", "4000", "0")));
        ExitPayrollPortAdapter adapter = new ExitPayrollPortAdapter(repository, payslipRepository);

        assertEquals(0, adapter.salaryBase("tenant-1", "emp-1", "2026-07-15").orElseThrow()
                .compareTo(new BigDecimal("60000.00")));
    }

    @Test
    void nullBucketsCountAsZero() {
        SalaryStructureRepository repository = mock(SalaryStructureRepository.class);
        SalaryStructure s = structure("10000", "0", "0", "0");
        s.setHraMonthly(null);
        s.setVariablePayMonthly(null);
        when(repository.findFirstByTenantIdAndEmployeeIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                any(), any(), any())).thenReturn(Optional.of(s));
        ExitPayrollPortAdapter adapter = new ExitPayrollPortAdapter(repository, mock(PayslipRepository.class));

        assertEquals(0, adapter.salaryBase("tenant-1", "emp-1", "2026-07-15").orElseThrow()
                .compareTo(new BigDecimal("10000")));
    }

    @Test
    void noStructureIsEmptyAndBadDateNeverQueries() {
        SalaryStructureRepository repository = mock(SalaryStructureRepository.class);
        when(repository.findFirstByTenantIdAndEmployeeIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                any(), any(), any())).thenReturn(Optional.empty());
        ExitPayrollPortAdapter adapter = new ExitPayrollPortAdapter(repository, mock(PayslipRepository.class));

        assertTrue(adapter.salaryBase("tenant-1", "emp-1", "2026-07-15").isEmpty());
        assertTrue(adapter.salaryBase("tenant-1", "emp-1", "not-a-date").isEmpty());
        assertTrue(adapter.salaryBase("tenant-1", "emp-1", null).isEmpty());
        verify(repository, org.mockito.Mockito.times(1))
                .findFirstByTenantIdAndEmployeeIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                        any(), any(), any());
    }

    @Test
    void payslipGuardDelegatesTheApprovedRunCheck() {
        PayslipRepository payslipRepository = mock(PayslipRepository.class);
        when(payslipRepository.existsForApprovedRunMonth("tenant-1", "emp-1", 2026, 7)).thenReturn(true);
        ExitPayrollPortAdapter adapter = new ExitPayrollPortAdapter(mock(SalaryStructureRepository.class),
                payslipRepository);

        assertTrue(adapter.hasPayslipForMonth("tenant-1", "emp-1", 2026, 7));
        assertFalse(adapter.hasPayslipForMonth("tenant-1", "emp-1", 0, 7));
        assertFalse(adapter.hasPayslipForMonth(null, "emp-1", 2026, 7));
        verify(payslipRepository, org.mockito.Mockito.times(1))
                .existsForApprovedRunMonth("tenant-1", "emp-1", 2026, 7);
    }
}
