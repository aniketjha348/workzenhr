package com.workzenhr.modules.lifecycle.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.lifecycle.application.SettlementCalculator;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.platform.tenant.AssetCustodyPort;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeeExitPort;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import com.workzenhr.platform.tenant.ExitPayrollPort;
import com.workzenhr.platform.tenant.ExitSettlementFactPort;
import com.workzenhr.platform.tenant.ExpenseSettlementPort;
import com.workzenhr.platform.tenant.LeaveEncashmentPort;
import com.workzenhr.platform.tenant.LoanAdvancePort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Bulk FINAL_SETTLEMENT fact adapter: mirrors the live exit preview
 * (salary-base port + employee-salary fallback, LOP port, encashment port),
 * carries unavailable lines as ZERO + named reasons, folds the LOP amount
 * into recoveries, and preserves
 * {@code gross − deductions == netPayable} on every fact.
 */
class ExitSettlementFactPortAdapterTest {

    private static final String TENANT = "tenant-1";

    private final ExitRecordRepository exitRecordRepository = mock(ExitRecordRepository.class);
    private final EmployeeExitPort employeeExitPort = mock(EmployeeExitPort.class);
    private final ExitPayrollPort exitPayrollPort = mock(ExitPayrollPort.class);
    private final LeaveEncashmentPort leavePort = mock(LeaveEncashmentPort.class);
    private final AssetCustodyPort assetPort = mock(AssetCustodyPort.class);
    private final AttendanceLopPort lopPort = mock(AttendanceLopPort.class);

    private ExitSettlementFactPortAdapter adapter() {
        return new ExitSettlementFactPortAdapter(exitRecordRepository, employeeExitPort,
                exitPayrollPort, leavePort, assetPort, lopPort);
    }

    private static ExitRecord record(String id, String employeeId, String status, String lwd) {
        ExitRecord record = new ExitRecord();
        record.setId(id);
        record.setTenantId(TENANT);
        record.setEmployeeId(employeeId);
        record.setType("RESIGNATION");
        record.setNoticeDate("2026-11-01");
        record.setLastWorkingDate(lwd);
        record.setStatus(status);
        record.setInitiatedBy("hr@example.com");
        return record;
    }

    private static ExitEmployeeFacts facts(String employeeId, String code, String salaryMonthly) {
        return new ExitEmployeeFacts(employeeId, "Name " + employeeId, code, "NOTICE_PERIOD",
                null, null, salaryMonthly == null ? null : new BigDecimal(salaryMonthly),
                null, null, null);
    }

    private void stubRecords(ExitRecord... records) {
        when(exitRecordRepository
                .findByTenantIdAndStatusInAndLastWorkingDateBetweenOrderByLastWorkingDateAscEmployeeIdAsc(
                        anyString(), anyList(), anyString(), anyString()))
                .thenReturn(List.of(records));
    }

    private static void assertIdentity(ExitSettlementFactPort.ExitSettlementFact fact) {
        assertThat(fact.gross().subtract(fact.deductions()))
                .as("gross - deductions == netPayable for %s", fact.employeeId())
                .isEqualByComparingTo(fact.netPayable());
    }

    @Test
    void liveExitFactUsesPreviewMathAndFoldsLopIntoRecoveries() {
        stubRecords(record("exit-1", "emp-1", "INITIATED", "2026-12-15"));
        when(employeeExitPort.findEmployee(TENANT, "emp-1"))
                .thenReturn(Optional.of(facts("emp-1", "E100", null)));
        when(exitPayrollPort.salaryBase(TENANT, "emp-1", "2026-12-15"))
                .thenReturn(Optional.of(new BigDecimal("60000")));
        when(leavePort.encashableDays(TENANT, "emp-1", "2026-12-15"))
                .thenReturn(new BigDecimal("3"));
        when(assetPort.unreturnedAssignmentCount(TENANT, "emp-1")).thenReturn(1L);
        when(lopPort.lopDaysByEmployee(TENANT, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15)))
                .thenReturn(java.util.Map.of("emp-1", new BigDecimal("2")));

        List<ExitSettlementFactPort.ExitSettlementFact> facts = adapter().listFacts(TENANT, 2026, 12);

        verify(exitRecordRepository)
                .findByTenantIdAndStatusInAndLastWorkingDateBetweenOrderByLastWorkingDateAscEmployeeIdAsc(
                        eq(TENANT), eq(List.of("INITIATED", "IN_PROGRESS")),
                        eq("2026-12-01"), eq("2026-12-31"));
        assertThat(facts).hasSize(1);
        var fact = facts.get(0);
        // earned round(60000*15/31)=29032; encashment round(3*60000/30)=6000;
        // LOP amount round(2*60000/31)=3871 folded into recoveries;
        // preview net 29032+6000-3871 = 31161.
        assertThat(fact.employeeId()).isEqualTo("emp-1");
        assertThat(fact.employeeCode()).isEqualTo("E100");
        assertThat(fact.lwd()).isEqualTo("2026-12-15");
        assertThat(fact.earnedTillLwd()).isEqualByComparingTo("29032");
        assertThat(fact.leaveEncashment()).isEqualByComparingTo("6000");
        assertThat(fact.noticePay()).isEqualByComparingTo("0");
        assertThat(fact.gratuity()).isEqualByComparingTo("0");
        assertThat(fact.lopDays()).isEqualByComparingTo("2");
        assertThat(fact.otherCredits()).isEqualByComparingTo("0");
        assertThat(fact.recoveries()).isEqualByComparingTo("3871");
        assertThat(fact.statutoryDeductions()).isEqualByComparingTo("0");
        assertThat(fact.netPayable()).isEqualByComparingTo("31161");
        assertIdentity(fact);
        assertThat(fact.unavailableReasons())
                .contains(SettlementCalculator.REASON_NOTICE_PAY)
                .contains(SettlementCalculator.REASON_GRATUITY)
                .contains(SettlementCalculator.REASON_REIMBURSEMENT)
                .contains(SettlementCalculator.REASON_ADVANCES)
                .doesNotContain(SettlementCalculator.REASON_LOP);
    }

    @Test
    void wiredExpenseAndLoanPortsFoldIntoOtherCreditsAndRecoveries() {
        ExpenseSettlementPort expensePort = mock(ExpenseSettlementPort.class);
        LoanAdvancePort loanPort = mock(LoanAdvancePort.class);
        when(expensePort.outstandingReimbursement(TENANT, "emp-1"))
                .thenReturn(new BigDecimal("2500"));
        when(loanPort.outstandingAdvances(TENANT, "emp-1"))
                .thenReturn(new BigDecimal("1000"));
        stubRecords(record("exit-1", "emp-1", "INITIATED", "2026-12-15"));
        when(employeeExitPort.findEmployee(TENANT, "emp-1"))
                .thenReturn(Optional.of(facts("emp-1", "E100", null)));
        when(exitPayrollPort.salaryBase(TENANT, "emp-1", "2026-12-15"))
                .thenReturn(Optional.of(new BigDecimal("60000")));
        when(leavePort.encashableDays(TENANT, "emp-1", "2026-12-15"))
                .thenReturn(new BigDecimal("3"));
        when(assetPort.unreturnedAssignmentCount(TENANT, "emp-1")).thenReturn(1L);
        when(lopPort.lopDaysByEmployee(TENANT, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15)))
                .thenReturn(java.util.Map.of("emp-1", new BigDecimal("2")));

        ExitSettlementFactPortAdapter wired = adapter();
        wired.setExpenseSettlementPort(expensePort);
        wired.setLoanAdvancePort(loanPort);
        var fact = wired.listFacts(TENANT, 2026, 12).get(0);

        // earned 29032 + encashment 6000 + reimbursement 2500 - advance 1000 - LOP 3871 = 32661
        assertThat(fact.otherCredits()).isEqualByComparingTo("2500");
        assertThat(fact.recoveries()).isEqualByComparingTo("4871");
        assertThat(fact.netPayable()).isEqualByComparingTo("32661");
        assertIdentity(fact);
        assertThat(fact.unavailableReasons())
                .doesNotContain(SettlementCalculator.REASON_REIMBURSEMENT)
                .doesNotContain(SettlementCalculator.REASON_ADVANCES)
                .contains(SettlementCalculator.REASON_NOTICE_PAY)
                .contains(SettlementCalculator.REASON_GRATUITY);
    }

    @Test
    void failingPortsDegradeToNamedUnavailableReasons() {
        ExpenseSettlementPort expensePort = mock(ExpenseSettlementPort.class);
        LoanAdvancePort loanPort = mock(LoanAdvancePort.class);
        when(expensePort.outstandingReimbursement(anyString(), anyString()))
                .thenThrow(new IllegalStateException("db down"));
        when(loanPort.outstandingAdvances(anyString(), anyString()))
                .thenThrow(new IllegalStateException("db down"));
        stubRecords(record("exit-1", "emp-1", "INITIATED", "2026-12-15"));
        when(employeeExitPort.findEmployee(TENANT, "emp-1"))
                .thenReturn(Optional.of(facts("emp-1", "E100", "60000")));
        when(exitPayrollPort.salaryBase(anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(leavePort.encashableDays(anyString(), anyString(), anyString())).thenReturn(BigDecimal.ZERO);
        when(assetPort.unreturnedAssignmentCount(anyString(), anyString())).thenReturn(0L);
        when(lopPort.lopDaysByEmployee(anyString(), any(), any()))
                .thenReturn(java.util.Map.of());

        ExitSettlementFactPortAdapter wired = adapter();
        wired.setExpenseSettlementPort(expensePort);
        wired.setLoanAdvancePort(loanPort);
        var fact = wired.listFacts(TENANT, 2026, 12).get(0);

        assertThat(fact.otherCredits()).isEqualByComparingTo("0");
        assertThat(fact.recoveries()).isEqualByComparingTo("0");
        assertIdentity(fact);
        assertThat(fact.unavailableReasons())
                .contains(SettlementCalculator.REASON_REIMBURSEMENT)
                .contains(SettlementCalculator.REASON_ADVANCES);
    }

    @Test
    void missingLopPortAndSalaryFallbackCarryZeroLopWithReason() {
        stubRecords(record("exit-1", "emp-1", "IN_PROGRESS", "2026-12-10"));
        when(employeeExitPort.findEmployee(TENANT, "emp-1"))
                .thenReturn(Optional.of(facts("emp-1", "E100", "30000")));
        when(exitPayrollPort.salaryBase(TENANT, "emp-1", "2026-12-10"))
                .thenReturn(Optional.empty());
        when(leavePort.encashableDays(anyString(), anyString(), anyString()))
                .thenReturn(BigDecimal.ZERO);
        when(assetPort.unreturnedAssignmentCount(anyString(), anyString())).thenReturn(0L);
        var noLopAdapter = new ExitSettlementFactPortAdapter(exitRecordRepository, employeeExitPort,
                exitPayrollPort, leavePort, assetPort, (AttendanceLopPort) null);

        List<ExitSettlementFactPort.ExitSettlementFact> facts = noLopAdapter.listFacts(TENANT, 2026, 12);

        assertThat(facts).hasSize(1);
        var fact = facts.get(0);
        // Fallback salary 30000: earned round(30000*10/31)=9677, no LOP deduction.
        assertThat(fact.earnedTillLwd()).isEqualByComparingTo("9677");
        assertThat(fact.lopDays()).isEqualByComparingTo("0");
        assertThat(fact.recoveries()).isEqualByComparingTo("0");
        assertThat(fact.netPayable()).isEqualByComparingTo("9677");
        assertIdentity(fact);
        assertThat(fact.unavailableReasons())
                .contains(SettlementCalculator.REASON_LOP)
                .contains(SettlementCalculator.REASON_NOTICE_PAY);
    }

    @Test
    void unknownSalaryBaseYieldsZeroFactWithNamedReasons() {
        stubRecords(record("exit-1", "emp-1", "INITIATED", "2026-12-15"));
        when(employeeExitPort.findEmployee(TENANT, "emp-1"))
                .thenReturn(Optional.of(facts("emp-1", "E100", null)));
        when(exitPayrollPort.salaryBase(anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(lopPort.lopDaysByEmployee(anyString(), any(), any()))
                .thenReturn(java.util.Map.of());

        List<ExitSettlementFactPort.ExitSettlementFact> facts = adapter().listFacts(TENANT, 2026, 12);

        assertThat(facts).hasSize(1);
        var fact = facts.get(0);
        assertThat(fact.earnedTillLwd()).isEqualByComparingTo("0");
        assertThat(fact.leaveEncashment()).isEqualByComparingTo("0");
        assertThat(fact.netPayable()).isEqualByComparingTo("0");
        assertIdentity(fact);
        assertThat(fact.unavailableReasons())
                .contains("salaryBase: no salary structure")
                .contains(SettlementCalculator.REASON_NOTICE_PAY)
                .contains(SettlementCalculator.REASON_GRATUITY);
    }

    @Test
    void scopeExcludesSettledOutOfMonthAndDuplicateEmployees() {
        stubRecords(
                record("exit-0", "emp-0", "SETTLED", "2026-12-15"),
                record("exit-9", "emp-9", "INITIATED", "2026-11-30"),
                record("exit-1", "emp-1", "INITIATED", "2026-12-15"),
                record("exit-2", "emp-1", "IN_PROGRESS", "2026-12-20"));
        when(employeeExitPort.findEmployee(anyString(), anyString()))
                .thenReturn(Optional.of(facts("emp-1", "E100", "60000")));
        when(exitPayrollPort.salaryBase(anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(leavePort.encashableDays(anyString(), anyString(), anyString()))
                .thenReturn(BigDecimal.ZERO);
        when(assetPort.unreturnedAssignmentCount(anyString(), anyString())).thenReturn(0L);
        when(lopPort.lopDaysByEmployee(anyString(), any(), any()))
                .thenReturn(java.util.Map.of());

        List<ExitSettlementFactPort.ExitSettlementFact> facts = adapter().listFacts(TENANT, 2026, 12);

        assertThat(facts).hasSize(1);
        assertThat(facts.get(0).employeeId()).isEqualTo("emp-1");
        assertThat(facts.get(0).lwd()).isEqualTo("2026-12-15");
        assertIdentity(facts.get(0));
    }
}
