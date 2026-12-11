package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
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
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Wave BM/T5 payout-month arrears TDS mode, service-level twins of the
 * assembler oracle (see {@code PayrollArrearsAssemblerTdsModeTest} for the
 * slab derivations). Scenario (Task 10 C1 as amended by fix-round-1 R1 —
 * pack ceiling 15000 caps PF at 1800; Apr-Aug 2026 priors at 125000/8125
 * make Sep/Oct found-YTD): September-2026 finalized at basic 125000
 * (gross 125000, PF 1800, TDS 8125, PT 200, net 114875), revised effective
 * September to 150000 — revised TDS with Apr-Aug YTD (annual 1,675,000,
 * taxable 1,600,000, tax 124,800, minus ytdTds 40,625, /7) = 12025, PF 1800,
 * net 135975. Past-period deltas: gross 25000, PF 0, past TDS 3900,
 * deltaNetBeforeTds 25000, deltaNet 21100. October's own month at 150000
 * (YTD Apr-Sep 750,000/48,750, remaining 6: annual 1,650,000, tax 120,900)
 * nets 135975 before arrears at TDS 12025.
 *
 * <ul>
 *   <li>PAST_PERIOD (default pack): final net 135975 + 21100 = 157075,
 *       TDS field 12025 + 3900 = 15925 -- the Wave W4 fold.</li>
 *   <li>PAYOUT_MONTH pack: clone TDS on gross 175000 (annual 1,800,000,
 *       tax 150,800, minus 48,750, /6) = 17008; payout delta 17008 - 12025 =
 *       4983; final net 135975 + 25000 - 4983 = 155992, TDS field 17008.</li>
 * </ul>
 *
 * <p>The 50000 -&gt; 55000 class oracle from Wave W4 is NOT reused here: at
 * that income both modes compute TDS 0 under the 12,00,000 section-87A
 * rebate, so the twin would be vacuous. The capped-PF regression stays
 * pinned in {@code PayrollRunServiceImplArrearsTest}.</p>
 */
class PayrollRunServiceImplArrearsTdsModeTest extends PayrollRunServiceImplTestBase {

    static final String PACK_BODY = "\"pf\":{\"enabled\":true,\"employeeRate\":0.12,\"employerRate\":0.12,"
            + "\"wageCeilingMonthly\":15000},"
            + "\"professionalTax\":{\"enabled\":true,\"slabs\":["
            + "{\"upToGrossMonthly\":12000,\"amount\":0},"
            + "{\"upToGrossMonthly\":15000,\"amount\":150},"
            + "{\"upToGrossMonthly\":999999999,\"amount\":200}]}";
    static final String PAST_JSON = "{" + PACK_BODY + "}";
    static final String PAYOUT_JSON = "{" + PACK_BODY
            + ",\"processing\":{\"arrearsTdsMode\":\"PAYOUT_MONTH\"}}";
    static final String BOGUS_JSON = "{" + PACK_BODY
            + ",\"processing\":{\"arrearsTdsMode\":\"BOGUS\"}}";

    final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    final List<PayrollArrearsLine> arrearsStore = new ArrayList<>();

    PayrollRunServiceImpl arrearsService() {
        // Fix round 1 (R1): no joining-date stub — stubSeptember125 now seeds
        // Apr-Aug prior PAID payslips so Sep revision and Oct payout both take
        // the found-YTD path (see class notes for the re-derived oracles).
        return new PayrollRunServiceImpl(runRepository, payslipRepository, ruleRepository,
                structureRepository, taxProfileRepository, investmentProofRepository, loanRepository,
                installmentRepository, templateRepository, templateLineRepository, componentRepository,
                attendanceLopPort, null, arrearsRepository);
    }

    /** In-memory arrears store behind the repository mock (mirrors the W4 test). */
    void stubArrearsStore() {
        when(arrearsRepository.save(any(PayrollArrearsLine.class))).thenAnswer(inv -> {
            PayrollArrearsLine line = inv.getArgument(0);
            arrearsStore.add(line);
            return line;
        });
        when(arrearsRepository.findByTenantIdAndSourcePayslipId(anyString(), anyString()))
                .thenAnswer(inv -> {
                    String source = inv.getArgument(1);
                    return arrearsStore.stream()
                            .filter(line -> source.equals(line.getSourcePayslipId())).toList();
                });
        when(arrearsRepository.findByTenantIdAndPayoutRunId(anyString(), anyString()))
                .thenAnswer(inv -> {
                    String payout = inv.getArgument(1);
                    return arrearsStore.stream()
                            .filter(line -> payout.equals(line.getPayoutRunId())).toList();
                });
        when(arrearsRepository.findByTenantIdAndEmployeeId(anyString(), anyString()))
                .thenAnswer(inv -> {
                    String employee = inv.getArgument(1);
                    return arrearsStore.stream()
                            .filter(line -> employee.equals(line.getEmployeeId())).toList();
                });
        doAnswer(inv -> {
            Iterable<PayrollArrearsLine> lines = inv.getArgument(0);
            lines.forEach(arrearsStore::remove);
            return null;
        }).when(arrearsRepository).deleteAllInBatch(any(Iterable.class));
    }

    PayrollRule ruleWithConfig(String json) {
        PayrollRule rule = new PayrollRule();
        rule.setTenantId(TENANT);
        rule.setVersion(3);
        rule.setName("Tenant pack v3");
        rule.setConfig(json);
        rule.setEffectiveFrom(LocalDate.parse("2026-04-01"));
        rule.setIsActive(true);
        return rule;
    }

    void stubRulePack(String json) {
        when(ruleRepository.findByTenantIdOrderByEffectiveFromDescVersionDesc(TENANT))
                .thenReturn(List.of(ruleWithConfig(json)));
    }

    /** Fixture config through the same FY funnel production uses for the past period. */
    PayrollRuleConfig fixtureConfig(String json) {
        try {
            PayrollRuleConfig published = new ObjectMapper().readValue(json, PayrollRuleConfig.class);
            return PayrollEngineConfig.normalizeRuleConfig(published, "2026-27");
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    Payslip payslipFrom(String id, String runId, PayslipComputation c) {
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(runId);
        payslip.setEmployeeId("emp-1");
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
        payslip.setRuleVersion(3);
        payslip.setPaymentStatus("PAID");
        return payslip;
    }

    PayrollRun paidRun(String id, int month, int year) {
        PayrollRun run = new PayrollRun();
        run.setId(id);
        run.setTenantId(TENANT);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setStatus("PAID");
        return run;
    }

    SalaryStructure structureAt(String employeeId, String basic, String effectiveFrom, String id) {
        SalaryStructure structure = structure(employeeId, basic);
        structure.setId(id);
        structure.setEffectiveFrom(LocalDate.parse(effectiveFrom));
        return structure;
    }

    SalaryStructure revised150() {
        return structureAt("emp-1", "150000", "2026-09-01", "struct-sep");
    }

    SalaryStructure original125() {
        return structureAt("emp-1", "125000", "2026-01-01", "struct-jan");
    }

    /** September finalized at 125000 (legacy lines, or template BASIC line + snapshot). */
    void stubSeptember125(String packJson, List<PayrollComponentLine> templateLines) {
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(revised150(), original125()));
        ComputePayslipInput input = ComputePayslipInput.of(
                new SalaryInput(new BigDecimal("125000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                fixtureConfig(packJson), 22, new BigDecimal("22")).withPeriodMonth(9);
        if (templateLines != null) {
            input = input.withComponents(templateLines);
        }
        Payslip september = payslipFrom("ps-sep", "run-sep", PayrollEngine.computePayslip(input));
        if (templateLines != null) {
            september.setCalculationSnapshot(PayrollRunComputeAssembler.snapshotJson(templateLines));
        }
        // Task 10 (C1): PF capped 1800 → net 125000 − 1800 − 8125 − 200 = 114875.
        assertThat(september.getNet()).isEqualByComparingTo("114875");
        when(runRepository.findByTenantIdAndId(TENANT, "run-sep"))
                .thenReturn(Optional.of(paidRun("run-sep", 9, 2026)));
        // Fix round 1 (R1): Apr-Aug priors at 125000 (gross/TDS 125000/8125 each,
        // engine-direct like September) + their PAID runs, so Sep revision
        // (YTD Apr-Aug, remaining 7) and the Oct payout (YTD Apr-Sep 750000/
        // 48750, remaining 6) take the found-YTD path. Apr-Aug arrears
        // candidates recompute identical (revision effective September only)
        // and persist no lines.
        List<PayrollRun> paidRuns = new ArrayList<>();
        List<Payslip> allPayslips = new ArrayList<>();
        for (int m = 4; m <= 8; m++) {
            String runId = "run-2026-" + m;
            paidRuns.add(paidRun(runId, m, 2026));
            when(runRepository.findByTenantIdAndId(TENANT, runId))
                    .thenReturn(Optional.of(paidRun(runId, m, 2026)));
            ComputePayslipInput priorInput = ComputePayslipInput.of(
                    new SalaryInput(new BigDecimal("125000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                    fixtureConfig(packJson), 22, new BigDecimal("22")).withPeriodMonth(m);
            allPayslips.add(payslipFrom("ps-2026-" + m, runId, PayrollEngine.computePayslip(priorInput)));
        }
        paidRuns.add(paidRun("run-sep", 9, 2026));
        allPayslips.add(september);
        when(runRepository.findByTenantIdAndStatusOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "PAID", PageRequest.of(0, 1000)))
                .thenReturn(new PageImpl<>(paidRuns));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(allPayslips));
    }

    Payslip octoberPayslip() {
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);
        verify(payslipRepository).save(captor.capture());
        return captor.getValue();
    }

    PayrollArrearsLine statutoryLine() {
        return arrearsStore.stream()
                .filter(line -> "__STATUTORY__".equals(line.getComponentKey()))
                .findFirst().orElseThrow();
    }

    @Test
    void payoutMonthPackTaxesArrearsGrossInPayoutMonth() {
        stubCreateBaseline(10, 2026);
        stubRulePack(PAYOUT_JSON);
        stubArrearsStore();
        stubSeptember125(PAYOUT_JSON, null);

        PayrollRunResponse response = arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        Payslip october = octoberPayslip();

        // October alone at 150000 (found YTD Apr-Sep 750000/48750, remaining 6):
        // TDS 12025, net 135975. Clone at gross 175000: TDS 17008 → payout
        // delta 4983. Arrears +25000 gross, +0 PF (capped) → PF 1800,
        // TDS 12025+4983 = 17008, net 175000−1800−200−17008 = 155992.
        assertThat(october.getGross()).isEqualByComparingTo("175000");
        assertThat(october.getBasic()).isEqualByComparingTo("175000");
        assertThat(october.getPfEmployee()).isEqualByComparingTo("1800");
        assertThat(october.getTds()).isEqualByComparingTo("17008"); // 12025 + 4983
        assertThat(october.getNet()).isEqualByComparingTo("155992"); // 135975 + 25000 - 4983
        assertThat(response.totalNet()).isEqualByComparingTo("155992");

        assertThat(arrearsStore).hasSize(2);
        PayrollArrearsLine statutory = statutoryLine();
        assertThat(statutory.getDeltaAmount()).isEqualByComparingTo("20017"); // 25000 - 4983
        assertThat(statutory.getStatutoryDeltasJson())
                .contains("\"arrearsTdsMode\":\"PAYOUT_MONTH\"")
                .contains("\"payoutTdsDelta\":4983")
                .contains("\"pastPeriodTdsDelta\":3900")
                .contains("\"deltaNetBeforeTds\":25000")
                .contains("\"deltaTds\":4983");
    }

    @Test
    void pastPeriodPackKeepsWave4FoldAndLegacyStatutoryJson() {
        stubCreateBaseline(10, 2026);
        stubRulePack(PAST_JSON);
        stubArrearsStore();
        stubSeptember125(PAST_JSON, null);

        PayrollRunResponse response = arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        Payslip october = octoberPayslip();

        // Same scenario, default pack: past TDS delta 3900 folds in (W4).
        // Oct base TDS 12025 + 3900 = 15925; net = 135975 + 21100 = 157075.
        assertThat(october.getGross()).isEqualByComparingTo("175000");
        assertThat(october.getTds()).isEqualByComparingTo("15925"); // 12025 + 3900
        assertThat(october.getNet()).isEqualByComparingTo("157075"); // 135975 + 21100
        assertThat(response.totalNet()).isEqualByComparingTo("157075");
        assertThat(statutoryLine().getDeltaAmount()).isEqualByComparingTo("21100");
        // Past-mode statutory JSON is the pre-T5 shape: no additive keys.
        assertThat(statutoryLine().getStatutoryDeltasJson())
                .doesNotContain("arrearsTdsMode")
                .doesNotContain("payoutTdsDelta")
                .contains("\"deltaNetBeforeTds\":25000");
    }

    @Test
    void payoutMonthTemplateModeUsesSyntheticLineClone() {
        stubCreateBaseline(10, 2026);
        stubRulePack(PAYOUT_JSON);
        stubArrearsStore();
        stubDefaultTemplate(List.of(
                templateLine("comp-BASIC", "PERCENT_OF_BASIC", "100", 10)),
                component("BASIC", "EARNING", true, true, true, "FIXED"));
        List<PayrollComponentLine> septemberLines = List.of(new PayrollComponentLine(
                "BASIC", "EARNING", new BigDecimal("125000"), true, true, true, true));
        stubSeptember125(PAYOUT_JSON, septemberLines);

        PayrollRunResponse response = arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        Payslip october = octoberPayslip();

        // Template payout payslip (BASIC 150000) + arrears (+25000 basic,
        // +0 PF capped): clone adds a synthetic ARREARS line -> same payout
        // TDS delta 4983 and the same final net (155992) as the legacy twin.
        assertThat(october.getGross()).isEqualByComparingTo("175000");
        assertThat(october.getBasic()).isEqualByComparingTo("175000");
        assertThat(october.getTds()).isEqualByComparingTo("17008");
        assertThat(october.getNet()).isEqualByComparingTo("155992");
        assertThat(response.totalNet()).isEqualByComparingTo("155992");
        assertThat(statutoryLine().getStatutoryDeltasJson())
                .contains("\"arrearsTdsMode\":\"PAYOUT_MONTH\"")
                .contains("\"payoutTdsDelta\":4983");
    }

    @Test
    void unknownArrearsTdsModeInPackIs400BeforeAnyPayslipSave() {
        stubCreateBaseline(10, 2026);
        stubRulePack(BOGUS_JSON);
        stubArrearsStore();
        stubSeptember125(BOGUS_JSON, null);

        assertThatThrownBy(() -> arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("arrearsTdsMode").contains("BOGUS");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
        assertThat(arrearsStore).isEmpty();
    }
}
