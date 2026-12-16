package com.workzenhr.modules.payroll.infrastructure;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

/**
 * Wave T2 converse PAY-N04 adapter: delegates the FINAL_SETTLEMENT-month
 * existence read, never queries on blank/invalid input, and the backing
 * native query excludes CANCELLED/REVERSED settlement runs (they pay
 * nobody, so they must not block a lifecycle settle).
 */
class SettlementPayslipExistenceAdapterTest {

    @Test
    void delegatesToSettlementRunFinder() {
        PayslipRepository payslipRepository = mock(PayslipRepository.class);
        when(payslipRepository.existsForSettlementRunMonth("tenant-1", "emp-1", 2026, 1))
                .thenReturn(true);
        SettlementPayslipExistenceAdapter adapter = new SettlementPayslipExistenceAdapter(payslipRepository);

        assertTrue(adapter.hasSettlementPayslip("tenant-1", "emp-1", 2026, 1));
        verify(payslipRepository).existsForSettlementRunMonth("tenant-1", "emp-1", 2026, 1);
    }

    @Test
    void invalidInputReadsAsNoSettlementPayslipWithoutQuerying() {
        PayslipRepository payslipRepository = mock(PayslipRepository.class);
        SettlementPayslipExistenceAdapter adapter = new SettlementPayslipExistenceAdapter(payslipRepository);

        assertFalse(adapter.hasSettlementPayslip(null, "emp-1", 2026, 1));
        assertFalse(adapter.hasSettlementPayslip("tenant-1", null, 2026, 1));
        assertFalse(adapter.hasSettlementPayslip("tenant-1", "emp-1", 0, 1));
        assertFalse(adapter.hasSettlementPayslip("tenant-1", "emp-1", 2026, 13));
        verify(payslipRepository, never()).existsForSettlementRunMonth(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void queryExcludesCancelledAndReversedSettlementRuns() throws Exception {
        Method finder = PayslipRepository.class.getMethod("existsForSettlementRunMonth",
                String.class, String.class, int.class, int.class);
        Query query = finder.getAnnotation(Query.class);
        String sql = String.join(" ", query.value()).toLowerCase();
        assertTrue(sql.contains("run_type = 'final_settlement'"), sql);
        assertTrue(sql.contains("status not in ('cancelled', 'reversed')"), sql);
        assertTrue(sql.contains("r.period_year = :year"), sql);
        assertTrue(sql.contains("r.period_month = :month"), sql);
        assertTrue(sql.contains("p.employee_id = :employeeid"), sql);
    }
}
