package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.platform.tenant.ExitSettlementFactPort;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Wave T2 bulk FINAL_SETTLEMENT manual lines: HR-supplied amounts merge
 * over the lifecycle fact zeros (notice/gratuity override; reimbursement
 * folds into otherCredits, advances + recoveries add onto the fact
 * recoveries which carry the LOP fold), clear their unavailable reasons,
 * and are recorded in the payslip snapshot under {@code "manualLines"} —
 * the sole persistence, replayed by recalculate from the previous
 * snapshots. Oracles are hand-derived from the fact identity
 * {@code gross - deductions == net}.
 */
class PayrollRunServiceImplSettlementManualLinesTest extends PayrollRunServiceImplTestBase {

    private final ExitSettlementFactPort exitSettlementFactPort = mock(ExitSettlementFactPort.class);

    /** Facade wired like production for the settlement source (arrears disabled, legacy ctor). */
    private PayrollRunServiceImpl settlementService() {
        PayrollRunComputeAssembler assembler = new PayrollRunComputeAssembler(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                null, null, null,
                mock(com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository.class),
                mock(com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository.class),
                mock(com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository.class),
                exitSettlementFactPort);
        PayrollArrearsAssembler arrears = new PayrollArrearsAssembler(assembler, payslipRepository,
                runRepository, ruleRepository, null, attendanceLopPort);
        return new PayrollRunServiceImpl(runRepository, payslipRepository, assembler, arrears,
                null, null, null, null, null);
    }

    private static ExitSettlementFactPort.ExitSettlementFact fact(
            String employeeId, String code, String lwd, String earned, String encashment,
            String noticePay, String gratuity, String lopDays, String otherCredits,
            String recoveries, String statutory, String net, String reasons) {
        return new ExitSettlementFactPort.ExitSettlementFact(employeeId, code, lwd,
                new BigDecimal(earned), new BigDecimal(encashment), new BigDecimal(noticePay),
                new BigDecimal(gratuity), new BigDecimal(lopDays), new BigDecimal(otherCredits),
                new BigDecimal(recoveries), new BigDecimal(statutory), new BigDecimal(net), reasons);
    }

    private static PayrollRunCreateRequest.ManualSettlementLine line(
            String employeeId, String noticePay, String gratuity, String reimbursement,
            String advances, String otherCredits, String recoveries, String statutoryDeductions) {
        return new PayrollRunCreateRequest.ManualSettlementLine(employeeId,
                noticePay == null ? null : new BigDecimal(noticePay),
                gratuity == null ? null : new BigDecimal(gratuity),
                reimbursement == null ? null : new BigDecimal(reimbursement),
                advances == null ? null : new BigDecimal(advances),
                otherCredits == null ? null : new BigDecimal(otherCredits),
                recoveries == null ? null : new BigDecimal(recoveries),
                statutoryDeductions == null ? null : new BigDecimal(statutoryDeductions));
    }

    private static PayrollRunCreateRequest settlementRequest(
            List<PayrollRunCreateRequest.ManualSettlementLine> lines) {
        return new PayrollRunCreateRequest(12, 2026, false, null, "FINAL_SETTLEMENT", null, lines);
    }

    private static final String ALL_MANUAL_REASONS =
            "noticePayAmount: no notice-period/waiver terms source (supply manually at settle)"
                    + "; gratuityAmount: gratuity wage base not exposed (supply manually at settle)"
                    + "; reimbursementTotal: expense source not wired (supply manually at settle)"
                    + "; advancesRecovered: loan/advance source not wired (supply manually at settle)";

    @Test
    void manualNoticeAndGratuityOverrideFactZerosInGrossNetAndSnapshot() {
        stubCreateBaseline(12, 2026);
        // Fact: gross 20000+5000+1000 = 26000, deductions 2000+500 = 2500, net 23500.
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "20000", "5000", "0", "0", "0", "1000",
                        "2000", "500", "23500", ALL_MANUAL_REASONS)));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = settlementService().createPayrollRun(TENANT, "hr@acme.test",
                settlementRequest(List.of(
                        line("emp-1", "3000", "9000", null, null, null, null, null))));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        // Gross 20000+5000+3000+9000+1000 = 38000; net 23500 + 12000 = 35500.
        assertThat(payslip.getGross()).isEqualByComparingTo("38000");
        assertThat(payslip.getTotalDeductions()).isEqualByComparingTo("2500");
        assertThat(payslip.getNet()).isEqualByComparingTo("35500");
        assertThat(response.totalGross()).isEqualByComparingTo("38000");
        assertThat(response.totalNet()).isEqualByComparingTo("35500");

        String snapshot = payslip.getCalculationSnapshot();
        assertThat(snapshot).contains("\"noticePay\":3000").contains("\"gratuity\":9000");
        int manualStart = snapshot.indexOf("\"manualLines\"");
        assertThat(manualStart).isGreaterThan(0);
        assertThat(snapshot.substring(manualStart))
                .contains("\"noticePay\":3000").contains("\"gratuity\":9000");
        // Supplied lines clear their reasons; unsupplied lines keep theirs.
        assertThat(snapshot).doesNotContain("noticePayAmount:");
        assertThat(snapshot).doesNotContain("gratuityAmount:");
        assertThat(snapshot).contains("reimbursementTotal:").contains("advancesRecovered:");
    }

    @Test
    void manualReimbursementAdvancesOtherCreditsRecoveriesAndStatutoryFoldPreservingIdentity() {
        stubCreateBaseline(12, 2026);
        // Fact recoveries 2000 already carry the folded LOP amount; net 25000-2000 = 23000.
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "20000", "5000", "0", "0", "1", "0",
                        "2000", "0", "23000", ALL_MANUAL_REASONS)));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        settlementService().createPayrollRun(TENANT, "hr@acme.test",
                settlementRequest(List.of(
                        line("emp-1", null, null, "1500", "500", "1000", "300", "700"))));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        // otherCredits merged 1000 override + 1500 reimbursement = 2500 (gross 27500);
        // recoveries merged 2000 fact (LOP fold kept) + 300 + 500 advances = 2800;
        // statutory override 700 -> deductions 3500; net 27500-3500 = 24000.
        assertThat(payslip.getGross()).isEqualByComparingTo("27500");
        assertThat(payslip.getOtherDeductions()).isEqualByComparingTo("3500");
        assertThat(payslip.getNet()).isEqualByComparingTo("24000");
        assertThat(payslip.getGross().subtract(payslip.getTotalDeductions()))
                .isEqualByComparingTo(payslip.getNet());

        String snapshot = payslip.getCalculationSnapshot();
        assertThat(snapshot).contains("\"otherCredits\":2500").contains("\"recoveries\":2800")
                .contains("\"statutoryDeductions\":700");
        assertThat(snapshot.substring(snapshot.indexOf("\"manualLines\"")))
                .contains("\"reimbursement\":1500").contains("\"advances\":500")
                .contains("\"otherCredits\":1000").contains("\"recoveries\":300")
                .contains("\"statutoryDeductions\":700");
        assertThat(snapshot).doesNotContain("reimbursementTotal:").doesNotContain("advancesRecovered:");
        // Unsupplied notice/gratuity reasons survive.
        assertThat(snapshot).contains("noticePayAmount:").contains("gratuityAmount:");
    }

    @Test
    void manualLinesOnNonSettlementRunFail400BeforeAnySave() {
        stubCreateBaseline(12, 2026);

        assertThatThrownBy(() -> settlementService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "REGULAR", null,
                        List.of(line("emp-1", "3000", null, null, null, null, null, null)))))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("FINAL_SETTLEMENT");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
        verify(runRepository, never()).save(any(PayrollRun.class));
    }

    @Test
    void manualLineForUnknownEmployeeFails400ListingIt() {
        stubCreateBaseline(12, 2026);
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "20000", "0", "0", "0", "0", "0",
                        "0", "0", "20000", null)));

        assertThatThrownBy(() -> settlementService().createPayrollRun(TENANT, "hr@acme.test",
                settlementRequest(List.of(
                        line("emp-ghost", "3000", null, null, null, null, null, null)))))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("emp-ghost");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void duplicateManualLinesFail400BeforeAnySave() {
        stubCreateBaseline(12, 2026);

        assertThatThrownBy(() -> settlementService().createPayrollRun(TENANT, "hr@acme.test",
                settlementRequest(List.of(
                        line("emp-1", "3000", null, null, null, null, null, null),
                        line("emp-1", null, "9000", null, null, null, null, null)))))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("Duplicate").contains("emp-1");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
        verify(runRepository, never()).save(any(PayrollRun.class));
    }

    @Test
    void negativeManualAmountFails400BeforeAnySave() {
        stubCreateBaseline(12, 2026);

        assertThatThrownBy(() -> settlementService().createPayrollRun(TENANT, "hr@acme.test",
                settlementRequest(List.of(
                        line("emp-1", "-1", null, null, null, null, null, null)))))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("emp-1").contains("noticePay");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
        verify(runRepository, never()).save(any(PayrollRun.class));
    }

    @Test
    void recalculateReplaysManualLinesFromPreviousSnapshotAfterFactChange() {
        stubCreateBaseline(12, 2026);
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "20000", "5000", "0", "0", "0", "1000",
                        "2000", "500", "23500", ALL_MANUAL_REASONS)));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse created = settlementService().createPayrollRun(TENANT, "hr@acme.test",
                settlementRequest(List.of(
                        line("emp-1", "3000", "9000", null, null, null, null, null))));
        assertThat(created.totalNet()).isEqualByComparingTo("35500");
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip createdPayslip = captor.getValue();

        // Fact changes underneath (earned drops to 10000, nothing else):
        // manual notice/gratuity must survive the recalculate via snapshot replay.
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "10000", "0", "0", "0", "0", "0",
                        "0", "0", "10000", ALL_MANUAL_REASONS)));
        PayrollRun existing = run("DRAFT");
        existing.setRunType("FINAL_SETTLEMENT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(createdPayslip));

        PayrollRunResponse recalculated = settlementService().recalculatePayrollRun(
                TENANT, "hr@acme.test", RUN_ID, new PayrollRunRecalculateRequest(false));
        verify(payslipRepository, times(2)).save(captor.capture());
        Payslip replayed = captor.getValue();

        // New fact gross base 10000 + replayed notice 3000 + gratuity 9000 = 22000, no deductions.
        assertThat(replayed.getGross()).isEqualByComparingTo("22000");
        assertThat(replayed.getNet()).isEqualByComparingTo("22000");
        assertThat(recalculated.totalNet()).isEqualByComparingTo("22000");
        assertThat(replayed.getCalculationSnapshot())
                .contains("\"manualLines\"").contains("\"noticePay\":3000")
                .contains("\"gratuity\":9000");
        assertThat(replayed.getCalculationSnapshot()).doesNotContain("noticePayAmount:");
    }
}
