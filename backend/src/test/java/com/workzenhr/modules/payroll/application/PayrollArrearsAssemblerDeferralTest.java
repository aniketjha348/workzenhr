package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.application.PayrollArrearsAssembler.ArrearsDeferral;
import com.workzenhr.modules.payroll.application.PayrollArrearsAssembler.DeferralStore;
import com.workzenhr.modules.payroll.calculators.ComputePayslipInput;
import com.workzenhr.modules.payroll.calculators.PayrollEngine;
import com.workzenhr.modules.payroll.calculators.PayrollEngineConfig;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryComponents;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * S5 assembler-level tests: per-source deferral (skip before the
 * until-period, enroll AT/AFTER it inclusive, consumed when lines persist,
 * revert re-enables, duplicate upsert, foreign-source 404) and the
 * cross-FY YTD rule (past-period YTD sums only the past period's own FY).
 * Oracles are hand-derived from the pure calculator (see
 * ArrearsCalculatorTest): Sep-2025 50000 -&gt; 55000 pays deltaNet 5000 on a
 * finalized net of 48000 under the FY25-26 period-aware config
 * (Task 10, C1: tenant ceiling 15000 caps PF at 1800 on both sides).
 */
class PayrollArrearsAssemblerDeferralTest {

    static final String TENANT = "tenant-a";
    static final String EMP = "emp-1";

    final PayrollRunComputeAssembler computeAssembler = mock(PayrollRunComputeAssembler.class);
    final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    final PayrollRuleRepository ruleRepository = mock(PayrollRuleRepository.class);
    final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    final List<PayrollArrearsLine> arrearsStore = new ArrayList<>();
    final InMemoryDeferralStore deferralStore = new InMemoryDeferralStore();
    final Map<String, Payslip> payslipsById = new LinkedHashMap<>();

    PayrollArrearsAssembler assembler;
    PayrollRuleConfig cfg2526;
    PayrollRuleConfig cfg2425;

    @BeforeEach
    void setUp() throws Exception {
        PayrollRule published = new PayrollRule();
        published.setConfig("{\"pf\":{\"enabled\":true,\"employeeRate\":0.12,\"employerRate\":0.12,"
                + "\"wageCeilingMonthly\":15000},"
                + "\"professionalTax\":{\"enabled\":true,\"slabs\":["
                + "{\"upToGrossMonthly\":12000,\"amount\":0},"
                + "{\"upToGrossMonthly\":15000,\"amount\":150},"
                + "{\"upToGrossMonthly\":999999999,\"amount\":200}]}}");
        PayrollRuleConfig pack = new ObjectMapper().readValue(published.getConfig(),
                PayrollRuleConfig.class);
        cfg2526 = PayrollEngineConfig.normalizeRuleConfig(pack, LocalDate.of(2025, 9, 1));
        cfg2425 = PayrollEngineConfig.normalizeRuleConfig(pack, LocalDate.of(2025, 3, 1));

        when(computeAssembler.taxProfileFor(anyString(), any(), any())).thenReturn(null);
        when(computeAssembler.resolveRule(anyString(), any(), any())).thenReturn(null);
        // Past-period config funnel: Mar-2025 recomputes on the FY24-25 preset,
        // every later past period on FY25-26 (asserted via the YTD oracle).
        when(computeAssembler.normalizedConfig(anyString(), any(), any(), any())).thenAnswer(inv -> {
            Integer month = inv.getArgument(2);
            Integer year = inv.getArgument(3);
            return year == 2025 && month == 3 ? cfg2425 : cfg2526;
        });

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

        when(payslipRepository.findByTenantIdAndId(anyString(), anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(1);
            return Optional.ofNullable(payslipsById.get(id));
        });

        assembler = new PayrollArrearsAssembler(computeAssembler, payslipRepository, runRepository,
                ruleRepository, arrearsRepository, null, deferralStore);
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    Payslip finalized(String id, String runId, String basic, int month, PayrollRuleConfig config) {
        PayslipComputation c = PayrollEngine.computePayslip(
                ComputePayslipInput.of(new SalaryInput(new BigDecimal(basic),
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        config, 22, new BigDecimal("22"))
                        .withPeriodMonth(month));
        Payslip payslip = new Payslip();
        payslip.setId(id);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(runId);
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
        payslip.setPaymentStatus("PAID");
        payslipsById.put(id, payslip);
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

    PayrollRun payoutRun(int month, int year) {
        PayrollRun run = new PayrollRun();
        run.setId("run-payout");
        run.setTenantId(TENANT);
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setStatus("DRAFT");
        return run;
    }

    SalaryStructure structure(String basic, String effectiveFrom, String id) {
        SalaryStructure structure = new SalaryStructure();
        structure.setId(id);
        structure.setTenantId(TENANT);
        structure.setEmployeeId(EMP);
        structure.setBasicMonthly(new BigDecimal(basic));
        structure.setHraMonthly(BigDecimal.ZERO);
        structure.setOtherAllowancesMonthly(BigDecimal.ZERO);
        structure.setVariablePayMonthly(BigDecimal.ZERO);
        structure.setEffectiveFrom(LocalDate.parse(effectiveFrom));
        return structure;
    }

    PayrollRunComputeAssembler.ComputeContext context(List<SalaryStructure> structures) {
        return new PayrollRunComputeAssembler.ComputeContext(cfg2526, 22,
                LocalDate.of(2026, 10, 1), structures, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Set.of(), Map.of(), List.of(), Optional.empty(), Map.of(),
                Map.of(), Map.of(), Map.of());
    }

    /** Sep-2025 finalized at 50000 (net 48000 capped-PF, Task 10 C1); revision to 55000. */
    List<SalaryStructure> stubSeptember2025Revision() {
        Payslip september = finalized("ps-sep25", "run-sep25", "50000", 9, cfg2526);
        when(runRepository.findByTenantIdAndId(TENANT, "run-sep25"))
                .thenReturn(Optional.of(paidRun("run-sep25", 9, 2025)));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, EMP, PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(september)));
        return List.of(
                structure("55000", "2025-09-01", "struct-sep25"),
                structure("50000", "2025-01-01", "struct-jan25"));
    }

    // ------------------------------------------------------------------
    // Deferral semantics
    // ------------------------------------------------------------------

    @Test
    void deferredSourceIsSkippedBeforeUntilPeriod() {
        List<SalaryStructure> structures = stubSeptember2025Revision();
        assembler.deferSource(TENANT, "hr@acme.test", "ps-sep25", 2026, 12, "hold for audit");

        var computed = assembler.computeArrears(TENANT, payoutRun(10, 2026), context(structures), EMP);

        assertThat(computed.result().hasArrears()).isFalse();
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("0");
        assertThat(computed.result().lines()).isEmpty();
    }

    @Test
    void deferredSourceEnrollsAtUntilPeriodAndIsConsumedOnPersist() {
        List<SalaryStructure> structures = stubSeptember2025Revision();
        // Until Oct-2026 == the payout period: inclusive-eligible at the boundary.
        assembler.deferSource(TENANT, "hr@acme.test", "ps-sep25", 2026, 10, "hold one cycle");

        var computed = assembler.computeArrears(TENANT, payoutRun(10, 2026), context(structures), EMP);
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("5000");

        assembler.persistArrearsLines(TENANT, "run-payout", EMP, computed);

        assertThat(arrearsStore).hasSize(2);
        assertThat(deferralStore.findBySource(TENANT, "ps-sep25")).isEmpty();
    }

    @Test
    void revertReEnablesEnrollmentImmediately() {
        List<SalaryStructure> structures = stubSeptember2025Revision();
        ArrearsDeferral deferral = assembler.deferSource(TENANT, "hr@acme.test", "ps-sep25",
                2027, 6, "hold");

        var before = assembler.computeArrears(TENANT, payoutRun(10, 2026), context(structures), EMP);
        assertThat(before.result().hasArrears()).isFalse();

        ArrearsDeferral reverted = assembler.deleteDeferral(TENANT, deferral.id());
        assertThat(reverted.id()).isEqualTo(deferral.id());
        assertThat(reverted.sourcePayslipId()).isEqualTo("ps-sep25");

        var after = assembler.computeArrears(TENANT, payoutRun(10, 2026), context(structures), EMP);
        assertThat(after.result().deltaNet()).isEqualByComparingTo("5000");

        // Second revert: the row is gone -- 404.
        assertThatThrownBy(() -> assembler.deleteDeferral(TENANT, deferral.id()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));
    }

    @Test
    void legacySnapshotWithoutTemplateEnrollsViaLegacyPath() {
        // Wave BN G1 regression: legacy-mode payslips always carry a snapshot
        // (default component lines). With no salary template anywhere in the
        // tenant, enrollment must fall through to the legacy recompute path
        // instead of silently skipping the period.
        List<SalaryStructure> structures = stubSeptember2025Revision();
        payslipsById.get("ps-sep25").setCalculationSnapshot(
                PayrollRunComputeAssembler.snapshotJson(
                        SalaryComponents.defaultComponentLinesForSalary(
                                new SalaryInput(new BigDecimal("50000"), BigDecimal.ZERO,
                                        BigDecimal.ZERO, BigDecimal.ZERO))));

        var computed = assembler.computeArrears(TENANT, payoutRun(10, 2026), context(structures), EMP);

        assertThat(computed.result().deltaGross()).isEqualByComparingTo("5000");
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("5000");
    }

    @Test
    void legacySnapshotWithFbpLineEnrollsViaLegacyPath() {
        // Wave BN G1 residual (T18 runtime): an FBP-augmented legacy snapshot
        // carries a non-registry FUEL line with "fbp" metadata — it must still
        // enroll on the legacy path instead of silently skipping the period.
        List<SalaryStructure> structures = stubSeptember2025Revision();
        String snap = PayrollRunComputeAssembler.snapshotJson(
                SalaryComponents.defaultComponentLinesForSalary(
                        new SalaryInput(new BigDecimal("50000"), BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO)));
        String withFbp = snap.substring(0, snap.length() - 1)
                + ",{\"key\":\"FUEL\",\"category\":\"EARNING\",\"amount\":3000,"
                + "\"fbp\":{\"planId\":\"plan-1\",\"componentId\":\"comp-fuel\"}}]";
        payslipsById.get("ps-sep25").setCalculationSnapshot(withFbp);

        var computed = assembler.computeArrears(TENANT, payoutRun(10, 2026), context(structures), EMP);

        assertThat(computed.result().deltaGross()).isEqualByComparingTo("5000");
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("5000");
    }

    @Test
    void duplicateDeferralUpsertsSameRow() {
        stubSeptember2025Revision();
        ArrearsDeferral first = assembler.deferSource(TENANT, "hr@acme.test", "ps-sep25",
                2026, 12, "first hold");
        ArrearsDeferral second = assembler.deferSource(TENANT, "cfo@acme.test", "ps-sep25",
                2027, 3, "extended hold");

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.deferredUntilYear()).isEqualTo(2027);
        assertThat(second.deferredUntilMonth()).isEqualTo(3);
        assertThat(second.reason()).isEqualTo("extended hold");
        assertThat(assembler.listDeferral(TENANT, "ps-sep25")).hasSize(1);
        assertThat(assembler.listDeferral(TENANT, null)).hasSize(1);
    }

    @Test
    void foreignSourcePayslipIs404() {
        stubSeptember2025Revision();
        // payslipsById holds only this tenant's fixture payslips; an unknown
        // (foreign-tenant) id resolves empty through the tenant-scoped finder.
        assertThatThrownBy(() -> assembler.deferSource(TENANT, "hr@acme.test", "ps-foreign",
                2026, 12, "hold"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));
    }

    @Test
    void invalidDeferralInputIs400() {
        stubSeptember2025Revision();
        assertThatThrownBy(() -> assembler.deferSource(TENANT, "hr@acme.test", "ps-sep25",
                2026, 13, "bad month"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        assertThatThrownBy(() -> assembler.deferSource(TENANT, "hr@acme.test", " ",
                2026, 12, "missing source"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
    }

    // ------------------------------------------------------------------
    // Cross-FY YTD correctness
    // ------------------------------------------------------------------

    /**
     * Past-period YTD must sum ONLY the past period's FY. Fixtures (all
     * finalized, basic 150000): Mar-2025 (FY24-25), Aug-2025 (FY25-26, the
     * only correct YTD contributor for Sep-2025), Sep-2025 revised to
     * 160000 effective Sep-2025. Calculator oracle with Aug-only YTD:
     * deltaNet 22567 (Task 10, C1: PF capped 1800 at 150000 and 160000, so PF
     * delta 0; was 21367 with a 1200 PF delta at uncapped wages; TDS delta
     * -12567 unchanged); had Mar-2025 leaked across the FY boundary deltaNet
     * would be 14786 (22567 − 7781 TDS-driven FY-filter difference, unchanged
     * by the PF cap) -- the assertion pins the FY filter.
     */
    @Test
    void crossFyYtdSumsOnlyPastPeriodFinancialYear() {
        Payslip mar2025 = finalized("ps-mar25", "run-mar25", "150000", 3, cfg2425);
        Payslip aug2025 = finalized("ps-aug25", "run-aug25", "150000", 8, cfg2526);
        Payslip sep2025 = finalized("ps-sep25", "run-sep25", "150000", 9, cfg2526);
        when(runRepository.findByTenantIdAndId(TENANT, "run-mar25"))
                .thenReturn(Optional.of(paidRun("run-mar25", 3, 2025)));
        when(runRepository.findByTenantIdAndId(TENANT, "run-aug25"))
                .thenReturn(Optional.of(paidRun("run-aug25", 8, 2025)));
        when(runRepository.findByTenantIdAndId(TENANT, "run-sep25"))
                .thenReturn(Optional.of(paidRun("run-sep25", 9, 2025)));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, EMP, PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(mar2025, aug2025, sep2025)));
        List<SalaryStructure> structures = List.of(
                structure("160000", "2025-09-01", "struct-sep25-160"),
                structure("150000", "2025-01-01", "struct-jan25-150"));

        var computed = assembler.computeArrears(TENANT, payoutRun(10, 2026), context(structures), EMP);

        // Mar/Aug recompute identically (revision not yet effective there):
        // zero deltas. Only Sep-2025 carries money, on Aug-only YTD.
        assertThat(computed.result().lines()).hasSize(3);
        var september = computed.result().lines().stream()
                .filter(line -> line.periodYear() == 2025 && line.periodMonth() == 9)
                .findFirst().orElseThrow();
        assertThat(september.deltaNet()).isEqualByComparingTo("22567");
        assertThat(september.deltaTds()).isEqualByComparingTo("-12567");
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("22567");
    }

    /** In-memory {@link DeferralStore} mirroring the JDBC upsert/delete semantics. */
    static final class InMemoryDeferralStore implements DeferralStore {

        private final Map<String, ArrearsDeferral> byTenantAndSource = new LinkedHashMap<>();

        @Override
        public Optional<ArrearsDeferral> findBySource(String tenant, String sourcePayslipId) {
            return Optional.ofNullable(byTenantAndSource.get(tenant + "|" + sourcePayslipId));
        }

        @Override
        public List<ArrearsDeferral> findByTenant(String tenant, String sourcePayslipIdOrNull) {
            return byTenantAndSource.values().stream()
                    .filter(d -> d.tenantId().equals(tenant))
                    .filter(d -> sourcePayslipIdOrNull == null
                            || sourcePayslipIdOrNull.equals(d.sourcePayslipId()))
                    .sorted(Comparator.comparing(ArrearsDeferral::deferredUntilYear)
                            .thenComparing(ArrearsDeferral::deferredUntilMonth))
                    .toList();
        }

        @Override
        public ArrearsDeferral upsert(String tenant, String sourcePayslipId, int year, int month,
                                      String reason, String createdBy) {
            String key = tenant + "|" + sourcePayslipId;
            ArrearsDeferral existing = byTenantAndSource.get(key);
            ArrearsDeferral row = new ArrearsDeferral(
                    existing == null ? UUID.randomUUID().toString() : existing.id(),
                    tenant, sourcePayslipId, year, month, reason, createdBy,
                    existing == null ? LocalDateTime.now() : existing.createdAt(),
                    LocalDateTime.now());
            byTenantAndSource.put(key, row);
            return row;
        }

        @Override
        public Optional<ArrearsDeferral> deleteById(String tenant, String id) {
            Optional<ArrearsDeferral> hit = byTenantAndSource.values().stream()
                    .filter(d -> d.tenantId().equals(tenant) && d.id().equals(id))
                    .findFirst();
            hit.ifPresent(d -> byTenantAndSource.remove(tenant + "|" + d.sourcePayslipId()));
            return hit;
        }

        @Override
        public boolean deleteBySource(String tenant, String sourcePayslipId) {
            return byTenantAndSource.remove(tenant + "|" + sourcePayslipId) != null;
        }
    }
}
