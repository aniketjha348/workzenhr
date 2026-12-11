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
 * slab derivations). Scenario: September-2026 finalized at basic 125000
 * (gross 125000, PF 15000, TDS 8125, PT 200, net 101675), revised effective
 * September to 150000 (revised TDS 12567, net 119233). Past-period deltas:
 * gross 25000, PF 3000, past TDS 4442, deltaNetBeforeTds 22000, deltaNet
 * 17558. October's own month at 150000 nets 119233 before arrears.
 *
 * <ul>
 *   <li>PAST_PERIOD (default pack): final net 119233 + 17558 = 136791,
 *       TDS field 12567 + 4442 = 17009 -- the Wave W4 fold.</li>
 *   <li>PAYOUT_MONTH pack: clone TDS on gross 175000 is 17875 (slab
 *       derivation in the assembler test), payout delta 17875 - 12567 =
 *       5308; final net 119233 + 22000 - 5308 = 135925, TDS field
 *       12567 + 5308 = 17875.</li>
 * </ul>
 *
 * <p>The 50000 -&gt; 55000 class oracle from Wave W4 is NOT reused here: at
 * that income both modes compute TDS 0 under the 12,00,000 section-87A
 * rebate, so the twin would be vacuous. The 52600-class regression stays
 * pinned, untouched, in {@code PayrollRunServiceImplArrearsTest}.</p>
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
        assertThat(september.getNet()).isEqualByComparingTo("101675");
        when(runRepository.findByTenantIdAndId(TENANT, "run-sep"))
                .thenReturn(Optional.of(paidRun("run-sep", 9, 2026)));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(september)));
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

        // October alone at 150000: gross 150000 / PF 18000 / TDS 12567 / net 119233.
        // Arrears: +25000 gross (basic bucket), +3000 PF, payout TDS +5308.
        assertThat(october.getGross()).isEqualByComparingTo("175000");
        assertThat(october.getBasic()).isEqualByComparingTo("175000");
        assertThat(october.getPfEmployee()).isEqualByComparingTo("21000");
        assertThat(october.getTds()).isEqualByComparingTo("17875"); // 12567 + 5308
        assertThat(october.getNet()).isEqualByComparingTo("135925"); // 119233 + 22000 - 5308
        assertThat(response.totalNet()).isEqualByComparingTo("135925");

        assertThat(arrearsStore).hasSize(2);
        PayrollArrearsLine statutory = statutoryLine();
        assertThat(statutory.getDeltaAmount()).isEqualByComparingTo("16692"); // 22000 - 5308
        assertThat(statutory.getStatutoryDeltasJson())
                .contains("\"arrearsTdsMode\":\"PAYOUT_MONTH\"")
                .contains("\"payoutTdsDelta\":5308")
                .contains("\"pastPeriodTdsDelta\":4442")
                .contains("\"deltaNetBeforeTds\":22000")
                .contains("\"deltaTds\":5308");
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

        // Same scenario, default pack: past TDS delta 4442 folds in (W4).
        assertThat(october.getGross()).isEqualByComparingTo("175000");
        assertThat(october.getTds()).isEqualByComparingTo("17009"); // 12567 + 4442
        assertThat(october.getNet()).isEqualByComparingTo("136791"); // 119233 + 17558
        assertThat(response.totalNet()).isEqualByComparingTo("136791");
        assertThat(statutoryLine().getDeltaAmount()).isEqualByComparingTo("17558");
        // Past-mode statutory JSON is the pre-T5 shape: no additive keys.
        assertThat(statutoryLine().getStatutoryDeltasJson())
                .doesNotContain("arrearsTdsMode")
                .doesNotContain("payoutTdsDelta")
                .contains("\"deltaNetBeforeTds\":22000");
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
        // +3000 PF): clone adds a synthetic ARREARS line -> same payout TDS
        // delta 5308 and the same final net as the legacy twin.
        assertThat(october.getGross()).isEqualByComparingTo("175000");
        assertThat(october.getBasic()).isEqualByComparingTo("175000");
        assertThat(october.getTds()).isEqualByComparingTo("17875");
        assertThat(october.getNet()).isEqualByComparingTo("135925");
        assertThat(response.totalNet()).isEqualByComparingTo("135925");
        assertThat(statutoryLine().getStatutoryDeltasJson())
                .contains("\"arrearsTdsMode\":\"PAYOUT_MONTH\"")
                .contains("\"payoutTdsDelta\":5308");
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
