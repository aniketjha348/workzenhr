package com.workzenhr.modules.payroll.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.platform.tenant.EmployeeSalaryHistoryPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class SalaryHistoryPortAdapterTest {

    private final SalaryStructureRepository repository = mock(SalaryStructureRepository.class);
    private final SalaryHistoryPortAdapter adapter = new SalaryHistoryPortAdapter(repository);

    @Test
    void mapsStructuresNewestFirstWithIsoDates() {
        SalaryStructure row = new SalaryStructure();
        row.setId("ss-1");
        row.setEmployeeId("emp-1");
        row.setBasicMonthly(new BigDecimal("40000.00"));
        row.setHraMonthly(new BigDecimal("16000.00"));
        row.setOtherAllowancesMonthly(new BigDecimal("4000.00"));
        row.setVariablePayMonthly(new BigDecimal("2000.00"));
        row.setEffectiveFrom(LocalDate.of(2026, 4, 1));
        row.setNote("annual revision");
        row.setCreatedAt(LocalDateTime.of(2026, 3, 25, 10, 15));
        when(repository.findByTenantIdAndEmployeeIdOrderByEffectiveFromDesc("tenant-1", "emp-1"))
                .thenReturn(List.of(row));

        List<EmployeeSalaryHistoryPort.SalaryStructureFact> facts = adapter.salaryStructures("tenant-1", "emp-1");

        assertEquals(1, facts.size());
        assertEquals("ss-1", facts.get(0).id());
        assertEquals("2026-04-01", facts.get(0).effectiveFrom());
        assertEquals("annual revision", facts.get(0).note());
        assertEquals("2026-03-25T10:15", facts.get(0).createdAt());
        assertEquals(new BigDecimal("40000.00"), facts.get(0).basicMonthly());
    }

    @Test
    void blanksAndEmptyResultsYieldAnEmptyList() {
        assertTrue(adapter.salaryStructures(null, "emp-1").isEmpty());
        assertTrue(adapter.salaryStructures("tenant-1", " ").isEmpty());
        verifyNoInteractions(repository);

        when(repository.findByTenantIdAndEmployeeIdOrderByEffectiveFromDesc("tenant-1", "emp-1"))
                .thenReturn(List.of());
        assertTrue(adapter.salaryStructures("tenant-1", "emp-1").isEmpty());
    }

    @Test
    void nullOptionalColumnsStayNull() {
        SalaryStructure row = new SalaryStructure();
        row.setId("ss-2");
        row.setEmployeeId("emp-1");
        when(repository.findByTenantIdAndEmployeeIdOrderByEffectiveFromDesc("tenant-1", "emp-1"))
                .thenReturn(List.of(row));

        EmployeeSalaryHistoryPort.SalaryStructureFact fact =
                adapter.salaryStructures("tenant-1", "emp-1").get(0);
        assertNull(fact.effectiveFrom());
        assertNull(fact.createdAt());
        assertNull(fact.basicMonthly());
    }
}
