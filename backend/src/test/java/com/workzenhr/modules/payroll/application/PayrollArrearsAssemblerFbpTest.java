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
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.modules.payroll.calculators.ComputePayslipInput;
import com.workzenhr.modules.payroll.calculators.PayrollComponentLine;
import com.workzenhr.modules.payroll.calculators.PayrollEngine;
import com.workzenhr.modules.payroll.calculators.PayrollEngineConfig;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.calculators.PayslipComputation;
import com.workzenhr.modules.payroll.calculators.SalaryInput;
import com.workzenhr.modules.payroll.calculators.TemplateComponentLineLike;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.EmployeeFbpProof;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpProofRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Wave U1 arrears revised-side FBP proof caps, assembler level (fixtures in
 * the {@code PayrollArrearsAssemblerDeferralTest} style). Oracle scene is
 * the T1 one transplanted to the revised side: December-2026 past period
 * (FY 2026-27), revised gross 180000 with NO prior-FY YTD (so the engine
 * annualises gross x 12 and divides by 12), FUEL allocation 6000/mo on a
 * REIMBURSEMENT head (limit 8000):
 * <ul>
 *   <li>no proof row -&gt; legacy full exempt 72000 annual -&gt; taxable
 *       2,013,000 -&gt; TDS 17615;</li>
 *   <li>APPROVED proof 3000/mo -&gt; exempt annual 36000 -&gt; taxable
 *       2,049,000 -&gt; tax 212250 x 1.04 / 12 = TDS 18395;</li>
 *   <li>PENDING proof -&gt; exempt 0 -&gt; taxable 2,085,000 -&gt; TDS 19175.</li>
 * </ul>
 * Gross is 180000 in every twin (proofs gate the TDS exemption only, never
 * pay); deltaNet therefore rises by exactly the TDS drop (780) per step.
 * Finalized side: December-2026 at basic 170000 legacy (or BASIC-only
 * template lines for the template twin); revision to 180000 effective
 * 2026-12-01; payout January-2027.
 *
 * <p><b>Wave BN round-3 new-joinee twins:</b> the same December-2026 scene
 * as a MISSED month (joining proxy = the 2026-12-01 structure, full
 * Mon-Sat window 27/27 paid days, no December payslip, PAID December run
 * as witness, payout January-2027): the missed month computes at gross
 * 180000 against the calculator's synthetic-zero finalized side, so the
 * TDS oracles above transplant verbatim (no proof 17615, APPROVED-3000
 * cap 18395, PENDING 19175) and gross is identical in every twin (the
 * exempt is TDS-only). The September-2026 no-allocation regression
 * transplants the {@code ArrearsCalculatorTest} 10470-class oracle
 * (joining 2026-09-15, window 14 Mon-Sat days minus 2 LOP = 12 paid of 26,
 * basic 26000 -&gt; gross 12000, PF 1440, ESI 90, net 10470) through the
 * assembler enrollment. Finalized-side verification is pinned by the
 * snapshot test: a December snapshot carrying additive S1/T1 {@code fbp}
 * metadata still recomputes revised TDS 18395 with the finalized gross
 * taken as-is (170000) -- the metadata is ignored, never double-counted.
 */
class PayrollArrearsAssemblerFbpTest {

    static final String TENANT = "tenant-a";
    static final String EMP = "emp-1";
    static final String FY = "2026-27";

    final PayrollRunComputeAssembler computeAssembler = mock(PayrollRunComputeAssembler.class);
    final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    final PayrollRuleRepository ruleRepository = mock(PayrollRuleRepository.class);
    final PayrollArrearsLineRepository arrearsRepository = mock(PayrollArrearsLineRepository.class);
    final EmployeeFbpAllocationRepository fbpAllocationRepository = mock(EmployeeFbpAllocationRepository.class);
    final FbpPlanRepository fbpPlanRepository = mock(FbpPlanRepository.class);
    final FbpPlanComponentRepository fbpPlanComponentRepository = mock(FbpPlanComponentRepository.class);
    final SalaryComponentRepository salaryComponentRepository = mock(SalaryComponentRepository.class);
    final EmployeeFbpProofRepository fbpProofRepository = mock(EmployeeFbpProofRepository.class);
    final AttendanceLopPort attendanceLopPort = mock(AttendanceLopPort.class);

    PayrollArrearsAssembler assembler;
    PayrollRuleConfig cfg;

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
        PayrollRuleConfig pack = new ObjectMapper().readValue(published.getConfig(),
                PayrollRuleConfig.class);
        cfg = PayrollEngineConfig.normalizeRuleConfig(pack, LocalDate.of(2026, 12, 1));

        when(computeAssembler.taxProfileFor(anyString(), any(), any())).thenReturn(null);
        when(computeAssembler.resolveRule(anyString(), any(), any())).thenReturn(null);
        when(computeAssembler.normalizedConfig(anyString(), any(), any(), any())).thenReturn(cfg);
        when(arrearsRepository.findByTenantIdAndSourcePayslipId(anyString(), anyString()))
                .thenReturn(List.of());
        when(arrearsRepository.findByTenantIdAndEmployeeId(anyString(), anyString()))
                .thenReturn(List.of());
        when(runRepository.findByTenantIdAndId(TENANT, "run-dec26"))
                .thenReturn(Optional.of(paidRun("run-dec26", 12, 2026)));
        when(fbpProofRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        TENANT, EMP, FY))
                .thenReturn(List.of());

        assembler = new PayrollArrearsAssembler(computeAssembler, payslipRepository, runRepository,
                ruleRepository, arrearsRepository, null, (PayrollArrearsAssembler.DeferralStore) null,
                fbpAllocationRepository, fbpPlanRepository, fbpPlanComponentRepository,
                salaryComponentRepository, fbpProofRepository);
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
        run.setPeriodMonth(1);
        run.setPeriodYear(2027);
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

    List<SalaryStructure> structures() {
        return List.of(
                structure("180000", "2026-12-01", "struct-dec26"),
                structure("170000", "2026-01-01", "struct-jan26"));
    }

    PayrollRunComputeAssembler.ComputeContext context(List<SalaryStructure> structures) {
        return new PayrollRunComputeAssembler.ComputeContext(cfg, 22,
                LocalDate.of(2027, 1, 1), structures, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Set.of(), Map.of(), List.of(), Optional.empty(), Map.of(),
                Map.of(), Map.of(), Map.of());
    }

    /** December-2026 finalized payslip at basic 170000 (template lines when non-null). */
    Payslip decemberFinalized(List<PayrollComponentLine> templateLines) {
        ComputePayslipInput input = ComputePayslipInput.of(
                new SalaryInput(bd("170000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                cfg, 22, bd("22")).withPeriodMonth(12);
        if (templateLines != null) {
            input = input.withComponents(templateLines);
        }
        PayslipComputation c = PayrollEngine.computePayslip(input);
        Payslip payslip = new Payslip();
        payslip.setId("ps-dec26");
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId("run-dec26");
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

    void stubDecember(Payslip december) {
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, EMP, PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(december)));
    }

    EmployeeFbpAllocation allocation() {
        EmployeeFbpAllocation row = new EmployeeFbpAllocation();
        row.setTenantId(TENANT);
        row.setEmployeeId(EMP);
        row.setPlanId("plan-1");
        row.setComponentId("comp-FUEL");
        row.setMonthlyAmount(bd("6000"));
        row.setFinancialYear(FY);
        return row;
    }

    EmployeeFbpProof proof(String status, String claimed, String approved) {
        EmployeeFbpProof proof = new EmployeeFbpProof();
        proof.setTenantId(TENANT);
        proof.setEmployeeId(EMP);
        proof.setPlanId("plan-1");
        proof.setComponentId("comp-FUEL");
        proof.setFinancialYear(FY);
        proof.setClaimedAmount(bd(claimed));
        proof.setApprovedAmount(approved == null ? null : bd(approved));
        proof.setStatus(status);
        return proof;
    }

    void stubProofs(List<EmployeeFbpProof> rows) {
        when(fbpProofRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        TENANT, EMP, FY))
                .thenReturn(rows);
    }

    /** FBP scene: one active plan, FUEL REIMBURSEMENT head (limit 8000), 6000 allocation. */
    void stubFbpScene(boolean planActive) {
        when(fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByPlanIdAscComponentIdAsc(
                        TENANT, EMP, FY))
                .thenReturn(List.of(allocation()));
        FbpPlan plan = new FbpPlan();
        plan.setId("plan-1");
        plan.setTenantId(TENANT);
        plan.setName("Standard FBP");
        plan.setIsActive(planActive);
        when(fbpPlanRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(plan));
        FbpPlanComponent head = new FbpPlanComponent();
        head.setTenantId(TENANT);
        head.setPlanId("plan-1");
        head.setComponentId("comp-FUEL");
        head.setMonthlyLimit(bd("8000"));
        head.setRestrictOverride(false);
        head.setSortOrder(1);
        when(fbpPlanComponentRepository
                .findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT, "plan-1"))
                .thenReturn(List.of(head));
        SalaryComponent fuel = new SalaryComponent();
        fuel.setId("comp-FUEL");
        fuel.setTenantId(TENANT);
        fuel.setKey("FUEL");
        fuel.setName("Fuel Reimbursement");
        fuel.setCategory("REIMBURSEMENT");
        fuel.setIsTaxable(false);
        fuel.setDefaultKind("FIXED");
        when(salaryComponentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of(fuel));
    }

    /** Assembler wired for new-joinee enrollment (attendance feed present; setUp's is null). */
    PayrollArrearsAssembler newJoineeAssembler() {
        return new PayrollArrearsAssembler(computeAssembler, payslipRepository, runRepository,
                ruleRepository, arrearsRepository, attendanceLopPort,
                (PayrollArrearsAssembler.DeferralStore) null,
                fbpAllocationRepository, fbpPlanRepository, fbpPlanComponentRepository,
                salaryComponentRepository, fbpProofRepository);
    }

    /** December-2026 missed month: no payslip, PAID December run witness, empty LOP feed. */
    void stubNewJoineeDecember() {
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, EMP, PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of()));
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 12, 2026))
                .thenReturn(List.of(paidRun("run-dec26", 12, 2026)));
        when(attendanceLopPort.lopDaysByEmployee(
                TENANT, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(Map.of());
    }

    /** Joining proxy for the December scene: single structure effective 2026-12-01 at 180000. */
    List<SalaryStructure> joinerDecemberStructures() {
        return List.of(structure("180000", "2026-12-01", "struct-dec26-joiner"));
    }

    PayrollRun payoutOctoberRun() {
        PayrollRun run = new PayrollRun();
        run.setId("run-payout-oct");
        run.setTenantId(TENANT);
        run.setPeriodMonth(10);
        run.setPeriodYear(2026);
        run.setStatus("DRAFT");
        return run;
    }

    // ------------------------------------------------------------------
    // Revised-side oracles (gross 180000 in every twin)
    // ------------------------------------------------------------------

    @Test
    void approvedProofCapsRevisedTdsBetweenNoProofAndPendingTwins() {
        Payslip december = decemberFinalized(null);
        stubDecember(december);
        stubFbpScene(true);

        // Twin 1: no proof rows -- legacy full exempt (72000 annual).
        var noProof = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var noProofLine = noProof.result().lines().get(0);
        assertThat(noProofLine.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(noProofLine.revisedPayslip().tds()).isEqualByComparingTo("17615");

        // Twin 2: APPROVED proof 3000/mo caps the exempt annual at 36000.
        stubProofs(List.of(proof("APPROVED", "6000", "3000")));
        var approved = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var approvedLine = approved.result().lines().get(0);
        assertThat(approvedLine.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(approvedLine.revisedPayslip().tds()).isEqualByComparingTo("18395");
        assertThat(approvedLine.deltaTds())
                .isEqualByComparingTo(bd("18395").subtract(december.getTds()));
        assertThat(approvedLine.deltaGross()).isEqualByComparingTo("10000");
        // Gross/PF/PT identical across twins: deltaNet rises by exactly the
        // TDS drop (19175 - 18395 pending step proven below, 18395 - 17615 here
        // is the no-proof step) -- 780 each step.
        assertThat(approvedLine.deltaNet().subtract(noProofLine.deltaNet()))
                .isEqualByComparingTo("-780");

        // Twin 3: PENDING proof -- exempt 0.
        stubProofs(List.of(proof("PENDING", "6000", null)));
        var pending = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var pendingLine = pending.result().lines().get(0);
        assertThat(pendingLine.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(pendingLine.revisedPayslip().tds()).isEqualByComparingTo("19175");
        assertThat(pendingLine.deltaNet().subtract(approvedLine.deltaNet()))
                .isEqualByComparingTo("-780");
        assertThat(noProofLine.deltaNet().subtract(approvedLine.deltaNet()))
                .isEqualByComparingTo("780");
    }

    @Test
    void pendingProofMeansZeroRevisedExempt() {
        Payslip december = decemberFinalized(null);
        stubDecember(december);
        stubFbpScene(true);
        stubProofs(List.of(proof("PENDING", "6000", null)));

        var computed = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var line = computed.result().lines().get(0);

        assertThat(line.revisedPayslip().tds()).isEqualByComparingTo("19175");
        assertThat(line.deltaTds())
                .isEqualByComparingTo(bd("19175").subtract(december.getTds()));
    }

    @Test
    void templateModeRevisedSideUsesSameProofCap() {
        List<PayrollComponentLine> oldLines = List.of(new PayrollComponentLine(
                "BASIC", "EARNING", bd("170000"), true, true, true, true));
        Payslip december = decemberFinalized(oldLines);
        stubDecember(december);
        stubFbpScene(true);
        stubProofs(List.of(proof("APPROVED", "6000", "3000")));
        when(computeAssembler.resolveTemplate(anyString(), any(SalaryStructure.class), any(), any(), any()))
                .thenReturn(new PayrollRunComputeAssembler.TemplateResolution("tpl-1",
                        List.of(new TemplateComponentLineLike("BASIC", "EARNING", true, true, true, true,
                                "PERCENT_OF_BASIC", bd("100"))), null));

        var computed = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var line = computed.result().lines().get(0);

        // Template revised gross is BASIC at 100% of the revised 180000 basic;
        // the seeded tax profile feeds the same engine TDS oracle.
        assertThat(line.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(line.revisedPayslip().tds()).isEqualByComparingTo("18395");
        assertThat(line.deltaGross()).isEqualByComparingTo("10000");
    }

    @Test
    void inactivePlanAllocationsSeedNothing() {
        Payslip december = decemberFinalized(null);
        stubDecember(december);
        stubFbpScene(false);
        stubProofs(List.of(proof("APPROVED", "6000", "3000")));

        var computed = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var line = computed.result().lines().get(0);

        // S1 active-plan filter: a since-deactivated plan applies nothing,
        // so revised TDS is the exempt-0 figure even with an approved proof.
        assertThat(line.revisedPayslip().tds()).isEqualByComparingTo("19175");
    }

    @Test
    void noAllocationsRegressionLeavesRevisedSideUntouched() {
        Payslip december = decemberFinalized(null);
        stubDecember(december);
        when(fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByPlanIdAscComponentIdAsc(
                        TENANT, EMP, FY))
                .thenReturn(List.of());

        var computed = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var line = computed.result().lines().get(0);

        // Pre-U1 behaviour: exempt 0, revised TDS at the gross-only figure,
        // and the short-circuit never reads plans/components/proofs.
        assertThat(line.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(line.revisedPayslip().tds()).isEqualByComparingTo("19175");
        assertThat(line.deltaGross()).isEqualByComparingTo("10000");
        verify(fbpPlanRepository, never()).findByTenantIdAndDeletedAtIsNullOrderByNameAsc(anyString());
        verify(fbpProofRepository, never())
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        anyString(), anyString(), anyString());
    }

    // ------------------------------------------------------------------
    // Wave BN round-3 new-joinee oracles (December missed month, gross
    // 180000 full window in every twin; finalized side is synthetic zero)
    // ------------------------------------------------------------------

    @Test
    void newJoineeApprovedProofCapsMissedMonthTds() {
        stubNewJoineeDecember();
        stubFbpScene(true);

        // Twin 1: no proof rows -- legacy full exempt (72000 annual).
        var noProof = newJoineeAssembler().computeArrears(TENANT, payoutRun(),
                context(joinerDecemberStructures()), EMP);
        assertThat(noProof.result().lines()).hasSize(1);
        var noProofLine = noProof.result().lines().get(0);
        assertThat(noProofLine.kind().name()).isEqualTo("NEW_JOINEE");
        assertThat(noProofLine.finalizedPayslip().gross()).isEqualByComparingTo("0");
        assertThat(noProofLine.finalizedPayslip().tds()).isEqualByComparingTo("0");
        assertThat(noProofLine.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(noProofLine.revisedPayslip().tds()).isEqualByComparingTo("17615");
        assertThat(noProofLine.deltaGross()).isEqualByComparingTo("180000");
        assertThat(noProofLine.deltaTds()).isEqualByComparingTo("17615");
        var source = noProof.sourcesByPeriod().get("2026-12-NEW_JOINEE");
        assertThat(source).isNotNull();
        assertThat(source.sourcePayslipId()).isNull();
        assertThat(source.revisedStructureId()).isEqualTo("struct-dec26-joiner");

        // Twin 2: APPROVED proof 3000/mo caps the exempt annual at 36000;
        // gross is untouched (the exempt is TDS-only), so deltaNet falls
        // by exactly the 780 TDS step.
        stubProofs(List.of(proof("APPROVED", "6000", "3000")));
        var approved = newJoineeAssembler().computeArrears(TENANT, payoutRun(),
                context(joinerDecemberStructures()), EMP);
        var approvedLine = approved.result().lines().get(0);
        assertThat(approvedLine.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(approvedLine.revisedPayslip().tds()).isEqualByComparingTo("18395");
        assertThat(approvedLine.deltaTds()).isEqualByComparingTo("18395");
        assertThat(approvedLine.deltaGross()).isEqualByComparingTo("180000");
        assertThat(approvedLine.deltaNet().subtract(noProofLine.deltaNet()))
                .isEqualByComparingTo("-780");
    }

    @Test
    void newJoineePendingProofMeansZeroMissedExempt() {
        stubNewJoineeDecember();
        stubFbpScene(true);
        stubProofs(List.of(proof("PENDING", "6000", null)));

        var computed = newJoineeAssembler().computeArrears(TENANT, payoutRun(),
                context(joinerDecemberStructures()), EMP);
        var line = computed.result().lines().get(0);

        // Exempt 0 on the missed month; paid amounts unaffected.
        assertThat(line.kind().name()).isEqualTo("NEW_JOINEE");
        assertThat(line.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(line.revisedPayslip().tds()).isEqualByComparingTo("19175");
        assertThat(line.deltaTds()).isEqualByComparingTo("19175");
        assertThat(line.deltaGross()).isEqualByComparingTo("180000");
    }

    @Test
    void newJoineeNoAllocationsRegressionNetUnchanged10470() {
        // September-2026 missed month through the assembler: window
        // Sep 15-30 holds 14 Mon-Sat days of 26; 2 LOP days leave 12 paid.
        // No FBP allocations -- the pre-round-3 oracle stands byte-identical
        // (ArrearsCalculatorTest 10470-class scene).
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, EMP, PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of()));
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 9, 2026))
                .thenReturn(List.of(paidRun("run-sep26", 9, 2026)));
        when(attendanceLopPort.lopDaysByEmployee(
                TENANT, LocalDate.of(2026, 9, 15), LocalDate.of(2026, 9, 30)))
                .thenReturn(Map.of(EMP, bd("2")));
        when(fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByPlanIdAscComponentIdAsc(
                        TENANT, EMP, FY))
                .thenReturn(List.of());

        var computed = newJoineeAssembler().computeArrears(TENANT, payoutOctoberRun(),
                context(List.of(structure("26000", "2026-09-15", "struct-sep26-joiner"))), EMP);
        assertThat(computed.result().lines()).hasSize(1);
        var line = computed.result().lines().get(0);

        assertThat(line.kind().name()).isEqualTo("NEW_JOINEE");
        assertThat(line.finalizedPayslip().gross()).isEqualByComparingTo("0");
        assertThat(line.revisedPayslip().gross()).isEqualByComparingTo("12000");
        assertThat(line.revisedPayslip().lopDays()).isEqualByComparingTo("2");
        assertThat(line.deltaGross()).isEqualByComparingTo("12000");
        assertThat(line.deltaPfEmployee()).isEqualByComparingTo("1440");
        assertThat(line.deltaEsiEmployee()).isEqualByComparingTo("90");
        assertThat(line.deltaProfessionalTax()).isEqualByComparingTo("0");
        assertThat(line.deltaTds()).isEqualByComparingTo("0");
        assertThat(line.deltaNet()).isEqualByComparingTo("10470");
        assertThat(computed.result().deltaNet()).isEqualByComparingTo("10470");
        // No-allocation short-circuit: plans/proofs never read.
        verify(fbpPlanRepository, never()).findByTenantIdAndDeletedAtIsNullOrderByNameAsc(anyString());
        verify(fbpProofRepository, never())
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        anyString(), anyString(), anyString());
    }

    @Test
    void newJoineeUnknownPlanAllocationFailsLoudly400() {
        stubNewJoineeDecember();
        stubFbpScene(true);
        EmployeeFbpAllocation ghost = allocation();
        ghost.setPlanId("plan-ghost");
        when(fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByPlanIdAscComponentIdAsc(
                        TENANT, EMP, FY))
                .thenReturn(List.of(ghost));

        // U1 posture mirrored exactly: an allocation naming a vanished
        // plan fails the compute loudly instead of silently seeding 0.
        assertThatThrownBy(() -> newJoineeAssembler().computeArrears(TENANT, payoutRun(),
                context(joinerDecemberStructures()), EMP))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("unknown plan").contains("plan-ghost");
                });
    }

    @Test
    void finalizedSnapshotFbpMetadataIsIgnoredNoDoubleCount() {
        // Finalized-side composition (Wave BN verification): the December
        // snapshot carries additive S1/T1 fbp metadata, but the revised
        // recompute reads only key/category/amount from it and the
        // finalized money from the stored columns as-is -- the seeded
        // revised exempt therefore cannot double-count against amounts
        // the snapshot merely describes.
        List<PayrollComponentLine> oldLines = List.of(new PayrollComponentLine(
                "BASIC", "EARNING", bd("170000"), true, true, true, true));
        Payslip december = decemberFinalized(oldLines);
        december.setCalculationSnapshot("[{\"key\":\"BASIC\",\"category\":\"EARNING\","
                + "\"amount\":170000,\"fbp\":{\"planId\":\"plan-1\",\"componentId\":\"comp-FUEL\","
                + "\"proratedExempt\":6000,\"summary\":{\"totalExemptAnnualized\":72000}}}]");
        stubDecember(december);
        stubFbpScene(true);
        stubProofs(List.of(proof("APPROVED", "6000", "3000")));
        when(computeAssembler.resolveTemplate(anyString(), any(SalaryStructure.class), any(), any(), any()))
                .thenReturn(new PayrollRunComputeAssembler.TemplateResolution("tpl-1",
                        List.of(new TemplateComponentLineLike("BASIC", "EARNING", true, true, true, true,
                                "PERCENT_OF_BASIC", bd("100"))), null));

        var computed = assembler.computeArrears(TENANT, payoutRun(), context(structures()), EMP);
        var line = computed.result().lines().get(0);

        assertThat(line.finalizedPayslip().gross()).isEqualByComparingTo("170000");
        assertThat(line.revisedPayslip().gross()).isEqualByComparingTo("180000");
        assertThat(line.deltaGross()).isEqualByComparingTo("10000");
        assertThat(line.revisedPayslip().tds()).isEqualByComparingTo("18395");
        assertThat(line.deltaTds())
                .isEqualByComparingTo(bd("18395").subtract(december.getTds()));
    }
}
