package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.calculators.ComputePayslipInput;
import com.workzenhr.modules.payroll.calculators.PayrollComponentLine;
import com.workzenhr.modules.payroll.calculators.PayrollEngine;
import com.workzenhr.modules.payroll.calculators.PayrollEngineConfig;
import com.workzenhr.modules.payroll.calculators.PayrollProcessingConfig;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
import com.workzenhr.modules.payroll.calculators.TemplateComponentLineLike;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Wave BM/T5 arrears TDS mode assembler tests. Shared oracle (hand-derived
 * from the FY2026-27 preset slabs: new regime 0/5/10/15/20/25/30% at
 * 4L/8L/12L/16L/20L/24L, standard deduction 75,000, cess 4%, 87A rebate to
 * taxable 12,00,000):
 *
 * <p>Past September finalized at basic 125000: annual 15,00,000, taxable
 * 14,25,000; slab tax 20,000 + 40,000 + 22,500x15% = 93,750; x1.04/12 = 8125
 * TDS, net 114875 (125000 - 1800 capped PF - 8125 - 200 PT; Task 10, C1 —
 * was 101675 at uncapped PF 15000, pack ceiling 15000). Revised to 150000:
 * taxable 17,25,000; tax 20,000+40,000+60,000+12,500x20%... precisely
 * 1,45,000; x1.04/12 = 12567 (rounded), net 135433. Past-period deltas:
 * gross 25000, PF 0 (capped both sides), TDS 4442, deltaNetBeforeTds 25000,
 * deltaNet 20558.</p>
 *
 * <p>Payout-month (October, same 150000 structure, no YTD): the clone adds
 * the 25000 arrears gross to the payout month -- gross 175000, basic still
 * 150000. Annual 21,00,000, taxable 20,25,000; slab tax 20,000 + 40,000 +
 * 60,000 + 80,000 + 2,500x25% = 2,06,250; x1.04/12 = 17875 exactly. Payout
 * delta = 17875 - 12567 = 5308. Final payout-mode net (service-level twin):
 * 135433 + 25000 - 5308 = 155125, vs past-mode 155991.</p>
 *
 * <p>Identity pinned here: engine {@code net = gross - totalDeductions}
 * (total including TDS) and calculator {@code deltaNetBeforeTds = deltaGross
 * - non-TDS deduction deltas} give {@code deltaNetBeforeTds = deltaNet +
 * deltaTds} exactly on the past figures (25000 = 20558 + 4442).</p>
 */
class PayrollArrearsAssemblerTdsModeTest {

    static final String TENANT = "tenant-a";
    static final String EMP = "emp-1";

    final PayrollRunComputeAssembler computeAssembler = mock(PayrollRunComputeAssembler.class);
    final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    final PayrollRuleRepository ruleRepository = mock(PayrollRuleRepository.class);
    final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);

    PayrollArrearsAssembler assembler;
    PayrollRuleConfig pastCfg;
    PayrollRuleConfig payoutCfgPast;
    PayrollRuleConfig payoutCfgPayout;

    static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @BeforeEach
    void setUp() throws Exception {
        PayrollRule published = new PayrollRule();
        published.setConfig("{\"pf\":{\"enabled\":true,\"employeeRate\":0.12,\"employerRate\":0.12,"
                + "\"wageCeilingMonthly\":15000},"
                + "\"professionalTax\":{\"enabled\":true,\"slabs\":["
                + "{\"upToGrossMonthly\":12000,\"amount\":0},"
                + "{\"upToGrossMonthly\":15000,\"amount\":150},"
                + "{\"upToGrossMonthly\":999999999,\"amount\":200}]}}");
        PayrollRuleConfig pack = new ObjectMapper().readValue(published.getConfig(), PayrollRuleConfig.class);
        pastCfg = PayrollEngineConfig.normalizeRuleConfig(pack, LocalDate.of(2026, 9, 1));
        payoutCfgPast = PayrollEngineConfig.normalizeRuleConfig(pack, LocalDate.of(2026, 10, 1));
        payoutCfgPayout = payoutCfgPast.withProcessing(
                new PayrollProcessingConfig("ACTUAL", null, PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH));

        when(computeAssembler.taxProfileFor(anyString(), any(), any())).thenReturn(null);
        when(computeAssembler.resolveRule(anyString(), any(), any())).thenReturn(null);
        when(computeAssembler.normalizedConfig(anyString(), any(), any(), any())).thenReturn(pastCfg);
        when(arrearsRepository.findByTenantIdAndSourcePayslipId(anyString(), anyString()))
                .thenReturn(List.of());
        when(arrearsRepository.findByTenantIdAndEmployeeId(anyString(), anyString()))
                .thenReturn(List.of());
        when(runRepository.findByTenantIdAndId(TENANT, "run-sep"))
                .thenReturn(Optional.of(paidRun("run-sep", 9, 2026)));

        assembler = new PayrollArrearsAssembler(computeAssembler, payslipRepository, runRepository,
                ruleRepository, arrearsRepository, null);
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    PayrollRun paidRun(String id, int month, int year) {
        PayrollRun run = new PayrollRun();
        run.setId(id);
        run.setTenantId(TENANT);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setStatus("PAID");
        return run;
    }

    PayrollRun payoutRun() {
        PayrollRun run = new PayrollRun();
        run.setId("run-payout");
        run.setTenantId(TENANT);
        run.setPeriodMonth(10);
        run.setPeriodYear(2026);
        run.setStatus("DRAFT");
        return run;
    }

    SalaryStructure structure(String basic, String effectiveFrom, String id) {
        SalaryStructure structure = new SalaryStructure();
        structure.setId(id);
        structure.setTenantId(TENANT);
        structure.setEmployeeId(EMP);
        structure.setBasicMonthly(bd(basic));
        structure.setHraMonthly(BigDecimal.ZERO);
        structure.setOtherAllowancesMonthly(BigDecimal.ZERO);
        structure.setVariablePayMonthly(BigDecimal.ZERO);
        structure.setEffectiveFrom(LocalDate.parse(effectiveFrom));
        return structure;
    }

    List<SalaryStructure> revisionStructures() {
        return List.of(
                structure("150000", "2026-09-01", "struct-sep"),
                structure("125000", "2026-01-01", "struct-jan"));
    }

    PayrollRunComputeAssembler.ComputeContext context(PayrollRuleConfig config,
                                                      List<SalaryStructure> structures) {
        return new PayrollRunComputeAssembler.ComputeContext(config, 22,
                LocalDate.of(2026, 10, 1), structures, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Set.of(), Map.of(), List.of(), Optional.empty(), new HashMap<>(),
                Map.of(), Map.of(), Map.of());
    }

    /** September-2026 finalized payslip at basic 125000 (template lines when non-null). */
    Payslip septemberFinalized(List<PayrollComponentLine> templateLines) {
        ComputePayslipInput input = ComputePayslipInput.of(
                new SalaryInput(bd("125000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                pastCfg, 22, bd("22")).withPeriodMonth(9);
        if (templateLines != null) {
            input = input.withComponents(templateLines);
        }
        PayslipComputation c = PayrollEngine.computePayslip(input);
        Payslip payslip = new Payslip();
        payslip.setId("ps-sep");
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId("run-sep");
        payslip.setEmployeeId(EMP);
        payslip.setWorkingDays(c.workingDays());
        payslip.setPaidDays(c.paidDays());
        payslip.setLopDays(c.lopDays());
        payslip.setBasic(c.basic());
        payslip.setHra(c.hra());
        payslip.setAllowances(c.allowances());
        payslip.setVariablePay(c.variablePay());
        payslip.setGross(c.gross());
        payslip.setPfEmployee(c.pfEmployee());
        payslip.setEsiEmployee(c.esiEmployee());
        payslip.setTds(c.tds());
        payslip.setProfessionalTax(c.professionalTax());
        payslip.setLwf(c.lwf());
        payslip.setOtherDeductions(c.otherDeductions());
        payslip.setTotalDeductions(c.totalDeductions());
        payslip.setNet(c.net());
        payslip.setEmployerPf(c.employerPf());
        payslip.setEmployerEsi(c.employerEsi());
        payslip.setPfWages(c.pfWages());
        payslip.setEpsWages(c.epsWages());
        payslip.setEsiWages(c.esiWages());
        payslip.setEdli(c.edli());
        payslip.setGratuityProvision(c.gratuityProvision());
        payslip.setStatutoryBonus(c.statutoryBonus());
        if (templateLines != null) {
            payslip.setCalculationSnapshot(PayrollRunComputeAssembler.snapshotJson(templateLines));
        }
        payslip.setPaymentStatus("PAID");
        return payslip;
    }

    void stubSeptember(Payslip september) {
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, EMP, PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(september)));
    }

    /** Payout input as the facade's prepareEmployee would build it (mocked at the seam). */
    void stubPreparedPayout(ComputePayslipInput input) {
        when(computeAssembler.prepareEmployee(anyString(), any(PayrollRun.class), any(), any(SalaryStructure.class)))
                .thenAnswer(inv -> new PayrollRunComputeAssembler.PreparedEmployee(
                        input, null, input.components()));
    }

    ComputePayslipInput payoutInputLegacy() {
        return ComputePayslipInput.of(
                new SalaryInput(bd("150000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                payoutCfgPayout, 22, bd("22")).withPeriodMonth(10);
    }

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    @Test
    void payoutMonthLegacyReplacesPastTdsDeltaWithPayoutCloneDelta() {
        stubSeptember(septemberFinalized(null));
        stubPreparedPayout(payoutInputLegacy());

        var computed = assembler.computeArrears(TENANT, payoutRun(),
                context(payoutCfgPayout, revisionStructures()), EMP);

        assertThat(computed.arrearsTdsMode()).isEqualTo("PAYOUT_MONTH");
        // Clone TDS 17875 - base 12567 = 5308 (oracle in class notes).
        assertThat(computed.payoutTdsDelta()).isEqualByComparingTo("5308");
        assertThat(computed.result().deltaGross()).isEqualByComparingTo("25000");
        // Task 10 (C1): PF delta 0 (capped 1800 both sides) → before-Tds 25000,
        // total deductions = 0 PF + 5308 TDS, net 19692.
        assertThat(computed.result().deltaNetBeforeTds()).isEqualByComparingTo("25000");
        assertThat(computed.result().deltaTds()).isEqualByComparingTo("5308");
        assertThat(computed.result().deltaTotalDeductions()).isEqualByComparingTo("5308"); // 0 PF + 5308
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("19692"); // 25000 - 5308

        var line = computed.result().lines().get(0);
        assertThat(line.deltaTds()).isEqualByComparingTo("5308");
        assertThat(line.deltaNet()).isEqualByComparingTo("19692");
        // Identity on the untouched past payslips: deltaNetBeforeTds = past
        // deltaNet + past deltaTds (25000 = 20558 + 4442).
        BigDecimal pastDeltaNet = line.revisedPayslip().net().subtract(line.finalizedPayslip().net());
        BigDecimal pastDeltaTds = line.revisedPayslip().tds().subtract(line.finalizedPayslip().tds());
        assertThat(pastDeltaNet).isEqualByComparingTo("20558");
        assertThat(pastDeltaTds).isEqualByComparingTo("4442");
        assertThat(line.deltaNetBeforeTds()).isEqualByComparingTo(pastDeltaNet.add(pastDeltaTds));
        verify(computeAssembler).prepareEmployee(anyString(), any(PayrollRun.class), any(), any(SalaryStructure.class));
    }

    @Test
    void payoutMonthTemplateAddsSyntheticArrearsLineToClone() {
        List<PayrollComponentLine> oldLines = List.of(new PayrollComponentLine(
                "BASIC", "EARNING", bd("125000"), true, true, true, true));
        stubSeptember(septemberFinalized(oldLines));
        when(computeAssembler.resolveTemplate(anyString(), any(SalaryStructure.class), any(), any(), any()))
                .thenReturn(new PayrollRunComputeAssembler.TemplateResolution("tpl-1",
                        List.of(new TemplateComponentLineLike("BASIC", "EARNING", true, true, true, true,
                                "PERCENT_OF_BASIC", bd("100"))), null));
        ComputePayslipInput templateInput = payoutInputLegacy().withComponents(List.of(
                new PayrollComponentLine("BASIC", "EARNING", bd("150000"), true, true, true, true)));
        stubPreparedPayout(templateInput);

        var computed = assembler.computeArrears(TENANT, payoutRun(),
                context(payoutCfgPayout, revisionStructures()), EMP);

        // Same hand oracle as legacy: the synthetic ARREARS earning line lifts
        // clone gross to 175000 (basic stays 150000) -> TDS 17875, delta 5308.
        assertThat(computed.arrearsTdsMode()).isEqualTo("PAYOUT_MONTH");
        assertThat(computed.payoutTdsDelta()).isEqualByComparingTo("5308");
        assertThat(computed.result().deltaTds()).isEqualByComparingTo("5308");
        // Task 10 (C1): 25000 − 5308 = 19692 (PF delta 0).
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("19692");
        assertThat(computed.result().deltaGross()).isEqualByComparingTo("25000");
        assertThat(computed.result().lines().get(0).componentDeltas().stream()
                .filter(d -> "BASIC".equals(d.key())).findFirst().orElseThrow().deltaAmount())
                .isEqualByComparingTo("25000");
    }

    @Test
    void pastPeriodModeIsUntouchedAndNeverRebuildsPayoutInput() {
        stubSeptember(septemberFinalized(null));

        var computed = assembler.computeArrears(TENANT, payoutRun(),
                context(payoutCfgPast, revisionStructures()), EMP);

        assertThat(computed.arrearsTdsMode()).isEqualTo("PAST_PERIOD");
        assertThat(computed.payoutTdsDelta()).isEqualByComparingTo("0");
        assertThat(computed.result().deltaTds()).isEqualByComparingTo("4442");
        // Task 10 (C1): deltaNet 20558, before-Tds 25000 (PF delta 0).
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("20558");
        assertThat(computed.result().deltaNetBeforeTds()).isEqualByComparingTo("25000");
        verify(computeAssembler, never()).prepareEmployee(anyString(), any(PayrollRun.class), any(),
                any(SalaryStructure.class));
    }

    @Test
    void payoutModeWithZeroArrearsDoesNotRebuildPayoutInput() {
        stubSeptember(septemberFinalized(null));
        List<SalaryStructure> identical = List.of(
                structure("125000", "2026-09-01", "struct-sep"),
                structure("125000", "2026-01-01", "struct-jan"));

        var computed = assembler.computeArrears(TENANT, payoutRun(),
                context(payoutCfgPayout, identical), EMP);

        assertThat(computed.result().deltaNet()).isEqualByComparingTo("0");
        assertThat(computed.payoutTdsDelta()).isEqualByComparingTo("0");
        verify(computeAssembler, never()).prepareEmployee(anyString(), any(PayrollRun.class), any(),
                any(SalaryStructure.class));
    }

    @Test
    void unknownArrearsTdsModeIs400() {
        PayrollRuleConfig bogus = payoutCfgPast.withProcessing(
                new PayrollProcessingConfig("ACTUAL", null, "BOGUS"));

        assertThatThrownBy(() -> assembler.computeArrears(TENANT, payoutRun(),
                context(bogus, revisionStructures()), EMP))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("arrearsTdsMode").contains("BOGUS");
                });
    }
}
