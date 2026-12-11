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

import com.workzenhr.common.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.payroll.calculators.ComputePayslipInput;
import com.workzenhr.modules.payroll.calculators.PayrollEngine;
import com.workzenhr.modules.payroll.calculators.PayrollEngineConfig;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Wave W4 arrears wiring tests (enabled service: real arrears repository
 * mock backed by an in-memory store, so recalculate-delete semantics are
 * exercised faithfully). Oracles mirror ArrearsCalculatorTest (Task 10, C1):
 * tenant-pack ceiling 15000 caps PF at 1800 on both sides of the revision, so
 * September finalized at basic 50000 (net 48000) revised effective September
 * to 55000 pays a +5000 gross / +5000 net delta into the October run.
 * The legacy-constructor {@code service} in the base class keeps arrears
 * disabled; the identical-structure case below proves the enabled path
 * leaves the 48000 oracle intact too.
 */
class PayrollRunServiceImplArrearsTest extends PayrollRunServiceImplTestBase {

    final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    final List<PayrollArrearsLine> arrearsStore = new ArrayList<>();

    PayrollRunServiceImpl arrearsService() {
        return new PayrollRunServiceImpl(runRepository, payslipRepository, ruleRepository,
                structureRepository, taxProfileRepository, investmentProofRepository, loanRepository,
                installmentRepository, templateRepository, templateLineRepository, componentRepository,
                attendanceLopPort, null, arrearsRepository);
    }

    /** In-memory arrears store behind the repository mock (save/find/delete). */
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

    /**
     * The config the service reconstructs for the past period (published
     * pack normalized for FY2026-27) -- the fixture must be produced through
     * the same funnel production used, or employer-side preset fields would
     * masquerade as arrears deltas.
     */
    PayrollRuleConfig pastConfig() {
        try {
            PayrollRuleConfig published = new ObjectMapper()
                    .readValue(publishedRule().getConfig(), PayrollRuleConfig.class);
            return PayrollEngine.normalizeRuleConfig(published, "2026-27");
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Published pack normalized period-aware for Sep 2025 (FY 2025-26) -- the
     * funnel the assembler uses when reconstructing a past-FY period
     * ({@code normalizedConfig} with the past period's date), so the fixture
     * below is produced exactly as production recomputes it.
     */
    PayrollRuleConfig pastConfigFy2526() {
        try {
            PayrollRuleConfig published = new ObjectMapper()
                    .readValue(publishedRule().getConfig(), PayrollRuleConfig.class);
            return PayrollEngineConfig.normalizeRuleConfig(published, LocalDate.of(2025, 9, 1));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Fully-populated finalized payslip as computeRun would have written it (legacy mode, 22/22 days). */
    Payslip finalizedPayslip(String id, String runId, String employeeId, String basicMonthly, int periodMonth) {
        return finalizedPayslipWithConfig(id, runId, employeeId, basicMonthly, periodMonth, pastConfig());
    }

    Payslip finalizedPayslipWithConfig(String id, String runId, String employeeId, String basicMonthly,
                                       int periodMonth, PayrollRuleConfig config) {
        PayslipComputation c = PayrollEngine.computePayslip(
                ComputePayslipInput.of(new SalaryInput(new BigDecimal(basicMonthly),
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        config, 22, new BigDecimal("22"))
                        .withPeriodMonth(periodMonth));
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(runId);
        payslip.setEmployeeId(employeeId);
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
        payslip.setLwfEmployer(c.lwfEmployer());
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

    /** September (PAID) frozen at oldBasic; a revision row effective September carries newBasic. */
    void stubSeptemberRevision(String oldBasic, String newBasic) {
        SalaryStructure revised = structureAt("emp-1", newBasic, "2026-09-01", "struct-sep");
        SalaryStructure original = structureAt("emp-1", oldBasic, "2026-01-01", "struct-jan");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(revised, original));
        Payslip september = finalizedPayslip("ps-sep", "run-sep", "emp-1", oldBasic, 9);
        when(runRepository.findByTenantIdAndId(TENANT, "run-sep"))
                .thenReturn(Optional.of(paidRun("run-sep", 9, 2026)));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(september)));
    }

    @Test
    void revisionArrearsFoldIntoOctoberPayslipAndPersistLines() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        stubSeptemberRevision("50000", "55000");
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        verify(payslipRepository).save(captor.capture());
        Payslip october = captor.getValue();

        // Task 10 (C1): tenant ceiling 15000 → PF 1800 at both 50000 and 55000.
        // October alone at 55000: gross 55000 / PF 1800 / PT 200 / net 53000;
        // September's +5000 gross, +0 PF, +5000 net delta folds on top →
        // gross/basic 60000, PF 1800, net 58000.
        assertThat(october.getGross()).isEqualByComparingTo("60000");
        assertThat(october.getBasic()).isEqualByComparingTo("60000");
        assertThat(october.getPfEmployee()).isEqualByComparingTo("1800");
        assertThat(october.getNet()).isEqualByComparingTo("58000");
        assertThat(response.totalGross()).isEqualByComparingTo("60000");
        assertThat(response.totalNet()).isEqualByComparingTo("58000");

        assertThat(arrearsStore).hasSize(2);
        PayrollArrearsLine basic = arrearsStore.stream()
                .filter(line -> "BASIC".equals(line.getComponentKey())).findFirst().orElseThrow();
        assertThat(basic.getTenantId()).isEqualTo(TENANT);
        assertThat(basic.getEmployeeId()).isEqualTo("emp-1");
        assertThat(basic.getPayoutRunId()).isEqualTo(RUN_ID);
        assertThat(basic.getSourcePayslipId()).isEqualTo("ps-sep");
        assertThat(basic.getRevisedStructureId()).isEqualTo("struct-sep");
        assertThat(basic.getPeriodYear()).isEqualTo(2026);
        assertThat(basic.getPeriodMonth()).isEqualTo(9);
        assertThat(basic.getKind()).isEqualTo("REVISION");
        assertThat(basic.getCategory()).isEqualTo("EARNING");
        assertThat(basic.getFinalizedAmount()).isEqualByComparingTo("50000");
        assertThat(basic.getRevisedAmount()).isEqualByComparingTo("55000");
        assertThat(basic.getDeltaAmount()).isEqualByComparingTo("5000");

        PayrollArrearsLine statutory = arrearsStore.stream()
                .filter(line -> "__STATUTORY__".equals(line.getComponentKey()))
                .findFirst().orElseThrow();
        assertThat(statutory.getCategory()).isEqualTo("STATUTORY");
        // Task 10 (C1): finalized net 48000, revised 53000 (PF 1800 both sides).
        assertThat(statutory.getFinalizedAmount()).isEqualByComparingTo("48000");
        assertThat(statutory.getRevisedAmount()).isEqualByComparingTo("53000");
        assertThat(statutory.getDeltaAmount()).isEqualByComparingTo("5000");
        assertThat(statutory.getStatutoryDeltasJson())
                .contains("deltaPfEmployee").contains("deltaNetBeforeTds");
    }

    @Test
    void identicalStructurePaysNoArrearsAndKeepsLegacyOracle() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        stubSeptemberRevision("50000", "50000");
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        verify(payslipRepository).save(captor.capture());

        // Enabled arrears path, unchanged structure: the capped-PF 48000 oracle
        // (Task 10 C1: PF 1800 + PT 200) stands and no lines persist.
        assertThat(captor.getValue().getNet()).isEqualByComparingTo("48000");
        assertThat(response.totalNet()).isEqualByComparingTo("48000");
        assertThat(arrearsStore).isEmpty();
        verify(arrearsRepository, never()).save(any(PayrollArrearsLine.class));
    }

    @Test
    void secondRecalculateReplacesArrearsLinesWithoutDoublePaying() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        stubSeptemberRevision("50000", "55000");
        PayrollRunServiceImpl arrears = arrearsService();

        PayrollRunResponse first = arrears.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        // Task 10 (C1): October 53000 + arrears delta 5000 = 58000.
        assertThat(first.totalNet()).isEqualByComparingTo("58000");
        assertThat(arrearsStore).hasSize(2);

        PayrollRun existing = run("DRAFT");
        existing.setPeriodMonth(10);
        existing.setPeriodYear(2026);
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(List.of());

        PayrollRunResponse second = arrears.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));

        // Lines were deleted with the run's payslips and re-derived once:
        // same net, still exactly one BASIC delta of 5000.
        assertThat(second.totalGross()).isEqualByComparingTo("60000");
        assertThat(second.totalNet()).isEqualByComparingTo("58000");
        assertThat(arrearsStore).hasSize(2);
        assertThat(arrearsStore.stream()
                .filter(line -> "BASIC".equals(line.getComponentKey())).count()).isEqualTo(1);
        assertThat(arrearsStore.stream()
                .filter(line -> "BASIC".equals(line.getComponentKey()))
                .map(PayrollArrearsLine::getDeltaAmount).findFirst().orElseThrow())
                .isEqualByComparingTo("5000");
    }

    @Test
    void arrearsPaidInOctoberAreNotRepaidInNovember() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        stubSeptemberRevision("50000", "55000");
        String[] runIds = {"run-oct", "run-nov"};
        AtomicInteger sequence = new AtomicInteger();
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> {
            PayrollRun savedRun = inv.getArgument(0);
            savedRun.setId(runIds[Math.min(sequence.getAndIncrement(), runIds.length - 1)]);
            return savedRun;
        });
        PayrollRunServiceImpl arrears = arrearsService();

        PayrollRunResponse october = arrears.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        // Task 10 (C1): 58000 (see revision test derivation).
        assertThat(october.totalNet()).isEqualByComparingTo("58000");
        assertThat(arrearsStore).hasSize(2);

        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 11, 2026))
                .thenReturn(List.of());
        PayrollRunResponse november = arrears.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(11, 2026, false));

        // September is already claimed by October's lines: November pays the
        // plain revised month (55000 gross / PF 1800 capped / net 53000,
        // Task 10 C1), no second arrears.
        assertThat(november.totalGross()).isEqualByComparingTo("55000");
        assertThat(november.totalNet()).isEqualByComparingTo("53000");
        assertThat(arrearsStore).hasSize(2);
    }

    @Test
    void recoveryArrearsThatSinkNetBelowZeroAreRefusedByTheGate() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        // September was finalized at 200000; revised effective September to
        // 10000, so October's small payslip cannot absorb the recovery.
        stubSeptemberRevision("200000", "10000");

        assertThatThrownBy(() -> arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("Net pay would be negative");
                });
        // Gate runs after arrears adjustment and before any save: nothing persists.
        verify(payslipRepository, never()).save(any(Payslip.class));
        assertThat(arrearsStore).isEmpty();
    }

    @Test
    void newJoineeMissedSeptemberIsPaidAsArrearsInOctober() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        SalaryStructure joiner = structureAt("emp-9", "26000", "2026-09-15", "struct-joiner");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(joiner));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-9", PageRequest.of(0, 200))).thenReturn(new PageImpl<>(List.of()));
        // Wave R1: arrears witness lookup reads the period list (REGULAR first).
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 9, 2026))
                .thenReturn(List.of(paidRun("run-sep", 9, 2026)));
        when(attendanceLopPort.lopDaysByEmployee(
                TENANT, LocalDate.of(2026, 9, 15), LocalDate.of(2026, 9, 30)))
                .thenReturn(Map.of());
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        verify(payslipRepository).save(captor.capture());
        Payslip october = captor.getValue();

        // Missed window Sep 15-30: 14 Mon-Sat working days of 26, basic 26000
        // -> gross 14000, PF 1680 (prorated wage 14000 < ceiling), ESI 105,
        // PT 150, net delta 12065. October's plain month: gross 26000, PF
        // capped 1800 (Task 10 C1; was 3120 uncapped) + PT 200 → net 24000;
        // arrears fold on top → 36065.
        assertThat(october.getGross()).isEqualByComparingTo("40000");
        assertThat(october.getNet()).isEqualByComparingTo("36065");

        assertThat(arrearsStore).hasSize(2);
        PayrollArrearsLine basic = arrearsStore.stream()
                .filter(line -> "BASIC".equals(line.getComponentKey())).findFirst().orElseThrow();
        assertThat(basic.getKind()).isEqualTo("NEW_JOINEE");
        assertThat(basic.getSourcePayslipId()).isNull();
        assertThat(basic.getRevisedStructureId()).isEqualTo("struct-joiner");
        assertThat(basic.getPeriodMonth()).isEqualTo(9);
        assertThat(basic.getFinalizedAmount()).isEqualByComparingTo("0");
        assertThat(basic.getDeltaAmount()).isEqualByComparingTo("14000");
        PayrollArrearsLine statutory = arrearsStore.stream()
                .filter(line -> "__STATUTORY__".equals(line.getComponentKey()))
                .findFirst().orElseThrow();
        assertThat(statutory.getDeltaAmount()).isEqualByComparingTo("12065");
    }

    /**
     * S5 cross-FY lookback: a September 2025 (FY 2025-26) finalized payslip
     * revised effective September 2025 pays into the October 2026 (FY
     * 2026-27) run. Same 48000/58000-class capped-PF oracle as the W4 same-FY
     * case (Task 10, C1) -- the past-period config (FY25-26 preset,
     * period-aware) and the past-period structure govern the recompute, the
     * payout-FY config governs the base month -- proving the same-FY guard's
     * removal changed nothing about the arithmetic, only the eligible window.
     */
    @Test
    void crossFySeptember2025RevisionPaysIntoOctober2026Run() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        SalaryStructure revised = structureAt("emp-1", "55000", "2025-09-01", "struct-sep25");
        SalaryStructure original = structureAt("emp-1", "50000", "2025-01-01", "struct-jan25");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(revised, original));
        Payslip september2025 = finalizedPayslipWithConfig("ps-sep25", "run-sep25", "emp-1",
                "50000", 9, pastConfigFy2526());
        // FY25-26 finalized oracle is the same capped 48000 as FY26-27 here
        // (tenant ceiling 15000 either way, Task 10 C1).
        assertThat(september2025.getNet()).isEqualByComparingTo("48000");
        when(runRepository.findByTenantIdAndId(TENANT, "run-sep25"))
                .thenReturn(Optional.of(paidRun("run-sep25", 9, 2025)));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(september2025)));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = arrearsService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        verify(payslipRepository).save(captor.capture());
        Payslip october2026 = captor.getValue();

        // October 2026 alone at 55000: gross 55000 / PF 1800 / net 53000; the
        // Sep-2025 delta (+5000 gross, +0 PF capped, +5000 net) folds on top.
        assertThat(october2026.getGross()).isEqualByComparingTo("60000");
        assertThat(october2026.getNet()).isEqualByComparingTo("58000");
        assertThat(response.totalGross()).isEqualByComparingTo("60000");
        assertThat(response.totalNet()).isEqualByComparingTo("58000");

        assertThat(arrearsStore).hasSize(2);
        PayrollArrearsLine basic = arrearsStore.stream()
                .filter(line -> "BASIC".equals(line.getComponentKey())).findFirst().orElseThrow();
        assertThat(basic.getSourcePayslipId()).isEqualTo("ps-sep25");
        assertThat(basic.getRevisedStructureId()).isEqualTo("struct-sep25");
        assertThat(basic.getPeriodYear()).isEqualTo(2025);
        assertThat(basic.getPeriodMonth()).isEqualTo(9);
        assertThat(basic.getFinalizedAmount()).isEqualByComparingTo("50000");
        assertThat(basic.getRevisedAmount()).isEqualByComparingTo("55000");
        assertThat(basic.getDeltaAmount()).isEqualByComparingTo("5000");
        PayrollArrearsLine statutory = arrearsStore.stream()
                .filter(line -> "__STATUTORY__".equals(line.getComponentKey()))
                .findFirst().orElseThrow();
        assertThat(statutory.getFinalizedAmount()).isEqualByComparingTo("48000");
        assertThat(statutory.getRevisedAmount()).isEqualByComparingTo("53000");
        assertThat(statutory.getDeltaAmount()).isEqualByComparingTo("5000");
    }

    @Test
    void reversingAPaidRunDeletesItsArrearsLines() {
        stubCreateBaseline(10, 2026);
        stubPublishedRule();
        stubArrearsStore();
        stubSeptemberRevision("50000", "55000");
        PayrollRunServiceImpl arrears = arrearsService();
        arrears.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        assertThat(arrearsStore).hasSize(2);

        PayrollRun paidOctober = run("PAID");
        paidOctober.setPeriodMonth(10);
        paidOctober.setPeriodYear(2026);
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(paidOctober));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(payslip("emp-1", "58000")));

        PayrollRunResponse reversed = arrears.reversePayrollRun(TENANT, "cfo@acme.test", RUN_ID,
                new ReversePayrollRunRequest("duplicate payment"));

        // Mirror of the loan revert: the reversed run's lines are gone, so a
        // corrected re-pay may enroll the September source again.
        assertThat(reversed.status()).isEqualTo("REVERSED");
        assertThat(arrearsStore).isEmpty();
    }
}
