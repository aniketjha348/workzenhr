package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.platform.tenant.ExitSettlementFactPort;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Wave S1 compute wiring: FBP head overrides + residual landing + TDS
 * exemption (template and legacy modes), enrollment failures, and bulk
 * FINAL_SETTLEMENT runs from mocked lifecycle facts.
 *
 * <p>Hand-derived oracles (FY 2026-27 NEW regime preset: slabs 4/8/12/16/20/24L
 * at 0/5/10/15/20/25/30%, standard deduction 75000, cess 4%, rebate to 12L;
 * PF 12%, PT 200 top slab):</p>
 * <ul>
 *   <li>Template case gross 180000: annual 2160000, taxable without FBP
 *       2085000 → tax 221250 × 1.04 = 230100 → monthly 19175. FBP exempt
 *       6000×12=72000 → taxable 2013000 → tax 203250 × 1.04 = 211380 →
 *       monthly 17615. (Fix round 1 / R1: Dec takes the found-YTD path with
 *       Apr–Nov priors withheld at 17615 — Dec with-FBP stays 17615 by
 *       construction, the no-FBP twin's Dec becomes (230100−140920)/4 =
 *       22295, so the twin delta is 4680 = 18720/4.)</li>
 *   <li>Legacy case gross preserved at 60000 (basic 50000 + FBP 3000/2000 +
 *       residual other-allowance 5000 of the 10000 bucket): PF capped 3000
 *       (Task 10, C1), PT 200, TDS 0 (rebate) → net 56800.</li>
 * </ul>
 */
class PayrollRunServiceImplFbpSettlementTest extends PayrollRunServiceImplTestBase {

    private static final String FY = "2026-27";

    private final FbpPlanRepository fbpPlanRepository = mock(FbpPlanRepository.class);
    private final FbpPlanComponentRepository fbpPlanComponentRepository = mock(FbpPlanComponentRepository.class);
    private final EmployeeFbpAllocationRepository fbpAllocationRepository = mock(EmployeeFbpAllocationRepository.class);
    private final ExitSettlementFactPort exitSettlementFactPort = mock(ExitSettlementFactPort.class);

    /**
     * Prior PAID payslips Apr–Nov 2026 at the template scene's gross/basic
     * (fix round 1, R1): Dec takes the found-YTD path — annualGross =
     * 8×180000 + 180000×4 = 2,160,000 (same full-year annual as ×12) and
     * Dec TDS = (annualTax − 8×17615)/4 = 17615 at full exemption.
     * Arrears stays disabled in this wiring (null arrears repository).
     */
    private void stubPriorPaidMonths() {
        List<PayrollRun> runs = new ArrayList<>();
        List<Payslip> slips = new ArrayList<>();
        for (int m = 4; m <= 11; m++) {
            PayrollRun run = new PayrollRun();
            run.setId("run-2026-" + m);
            run.setTenantId(TENANT);
            run.setPeriodMonth(m);
            run.setPeriodYear(2026);
            run.setStatus("PAID");
            runs.add(run);
            Payslip slip = new Payslip();
            slip.setId("ps-2026-" + m);
            slip.setTenantId(TENANT);
            slip.setPayrollRunId(run.getId());
            slip.setEmployeeId("emp-1");
            slip.setGross(new BigDecimal("180000"));
            slip.setBasic(new BigDecimal("150000"));
            slip.setHra(BigDecimal.ZERO);
            slip.setProfessionalTax(new BigDecimal("200"));
            slip.setTds(new BigDecimal("17615"));
            slips.add(slip);
        }
        when(runRepository.findByTenantIdAndStatusOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "PAID", PageRequest.of(0, 1000))).thenReturn(new PageImpl<>(runs));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200))).thenReturn(new PageImpl<>(slips));
    }

    /** Facade wired like production for S1 sources (arrears disabled, as in the legacy ctor). */
    private PayrollRunServiceImpl fbpService() {
        PayrollRunComputeAssembler assembler = new PayrollRunComputeAssembler(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                null, null, null,
                fbpPlanRepository, fbpPlanComponentRepository, fbpAllocationRepository, exitSettlementFactPort);
        PayrollArrearsAssembler arrears = new PayrollArrearsAssembler(assembler, payslipRepository,
                runRepository, ruleRepository, null, attendanceLopPort);
        return new PayrollRunServiceImpl(runRepository, payslipRepository, assembler, arrears,
                null, null, null, null, null);
    }

    // ------------------------------------------------------------------
    // FBP fixtures
    // ------------------------------------------------------------------

    private static FbpPlan plan(String id, boolean active) {
        FbpPlan plan = new FbpPlan();
        plan.setId(id);
        plan.setTenantId(TENANT);
        plan.setName(id);
        plan.setIsActive(active);
        return plan;
    }

    private static FbpPlanComponent planRow(String planId, String componentId, String limit, int sortOrder) {
        FbpPlanComponent row = new FbpPlanComponent();
        row.setTenantId(TENANT);
        row.setPlanId(planId);
        row.setComponentId(componentId);
        row.setMonthlyLimit(limit == null ? null : new BigDecimal(limit));
        row.setRestrictOverride(false);
        row.setSortOrder(sortOrder);
        return row;
    }

    private static EmployeeFbpAllocation allocation(String planId, String employeeId,
                                                    String componentId, String amount) {
        EmployeeFbpAllocation row = new EmployeeFbpAllocation();
        row.setTenantId(TENANT);
        row.setEmployeeId(employeeId);
        row.setPlanId(planId);
        row.setComponentId(componentId);
        row.setMonthlyAmount(new BigDecimal(amount));
        row.setFinancialYear(FY);
        return row;
    }

    private void stubAllocations(String employeeId, List<EmployeeFbpAllocation> rows) {
        when(fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescPlanIdAscComponentIdAsc(
                        TENANT, employeeId))
                .thenReturn(rows);
    }

    /** One active plan with FUEL (REIMBURSEMENT) + CONVEYANCE (EARNING) heads. */
    private void stubSingleFbpPlan(FbpPlan... plans) {
        when(fbpPlanRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(plans));
        when(fbpPlanComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "plan-1"))
                .thenReturn(List.of(
                        planRow("plan-1", "comp-FUEL", "8000", 1),
                        planRow("plan-1", "comp-CONVEYANCE", "10000", 2)));
    }

    // ------------------------------------------------------------------
    // FBP template mode
    // ------------------------------------------------------------------

    @Test
    void fbpTemplateModeOverridesHeadsLandsResidualAndCutsTdsByHandDerivedDelta() {
        stubCreateBaseline(12, 2026);
        var structure = structure("emp-1", "150000");
        structure.setCtcMonthly(new BigDecimal("180000"));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure));
        stubDefaultTemplate(List.of(
                templateLine("comp-BASIC", "FIXED", "150000", 10),
                templateLine("comp-FUEL", "FIXED", "0", 20),
                templateLine("comp-CONVEYANCE", "FIXED", "0", 30),
                templateLine("comp-OTHER_ALLOWANCES", "BALANCE_OF_CTC", "0", 40)),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("FUEL", "REIMBURSEMENT", false, false, false, "FIXED"),
                component("CONVEYANCE", "EARNING", false, false, false, "FIXED"),
                component("OTHER_ALLOWANCES", "EARNING", false, true, true, "FIXED"));
        stubSingleFbpPlan(plan("plan-1", true));
        stubAllocations("emp-1", List.of(
                allocation("plan-1", "emp-1", "comp-FUEL", "6000"),
                allocation("plan-1", "emp-1", "comp-CONVEYANCE", "4000")));
        stubPriorPaidMonths();
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip withFbp = captor.getValue();

        // BASIC 150000 + FUEL 6000 (effective, inside gross) + CONV 4000 +
        // BALANCE residual 180000-150000-10000 = 20000. Gross stays at CTC.
        assertThat(withFbp.getBasic()).isEqualByComparingTo("150000");
        assertThat(withFbp.getAllowances()).isEqualByComparingTo("20000");
        assertThat(withFbp.getGross()).isEqualByComparingTo("180000");
        // Task 10 (C1): PF capped 12% × 25,000 = 3000 (was 18000) → net 159185.
        assertThat(withFbp.getPfEmployee()).isEqualByComparingTo("3000");
        assertThat(withFbp.getProfessionalTax()).isEqualByComparingTo("200");
        assertThat(withFbp.getTds()).isEqualByComparingTo("17615");
        assertThat(withFbp.getNet()).isEqualByComparingTo("159185");
        assertThat(withFbp.getCalculationSnapshot())
                .contains("\"key\":\"FUEL\"").contains("6000")
                .contains("\"key\":\"OTHER_ALLOWANCES\"").contains("20000");

        // Twin run without enrollment: same gross (BALANCE fills to CTC).
        // Fix round 1 (R1 found-YTD): Dec TDS = (annualTax − ytdTds 140,920)/4;
        // without exemption annualTax 230,100 → 22,295 (was 19,175 at ×12);
        // delta vs with-FBP = (230,100−211,380)/4 = 4,680 (was 1,560 = /12).
        stubAllocations("emp-1", List.of());
        var existing = run("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        fbpService().recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));
        verify(payslipRepository, times(2)).save(captor.capture());
        Payslip withoutFbp = captor.getValue();

        assertThat(withoutFbp.getGross()).isEqualByComparingTo("180000");
        assertThat(withoutFbp.getAllowances()).isEqualByComparingTo("30000");
        assertThat(withoutFbp.getTds()).isEqualByComparingTo("22295");
        assertThat(withoutFbp.getTds().subtract(withFbp.getTds())).isEqualByComparingTo("4680");
        // Net = 180000 − PF 3000 − PT 200 − TDS 22295 = 154505.
        assertThat(withoutFbp.getNet()).isEqualByComparingTo("154505");
        assertThat(withFbp.getNet().subtract(withoutFbp.getNet())).isEqualByComparingTo("4680");
    }

    // ------------------------------------------------------------------
    // FBP legacy mode
    // ------------------------------------------------------------------

    @Test
    void fbpLegacyModeResidualLandsInOtherAllowancesBucket() {
        stubCreateBaseline(12, 2026);
        var structure = structure("emp-1", "50000");
        structure.setOtherAllowancesMonthly(new BigDecimal("10000"));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of(
                        component("BASIC", "EARNING", true, true, true, "FIXED"),
                        component("FUEL", "REIMBURSEMENT", false, false, false, "FIXED"),
                        component("CONVEYANCE", "EARNING", false, false, false, "FIXED")));
        stubSingleFbpPlan(plan("plan-1", true));
        stubAllocations("emp-1", List.of(
                allocation("plan-1", "emp-1", "comp-FUEL", "3000"),
                allocation("plan-1", "emp-1", "comp-CONVEYANCE", "2000")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        // Basket = legacy gross 60000 - basic 50000 = the 10000 other bucket;
        // effective 5000 leaves residual 5000 on OTHER_ALLOWANCES.
        assertThat(payslip.getBasic()).isEqualByComparingTo("50000");
        assertThat(payslip.getAllowances()).isEqualByComparingTo("5000");
        assertThat(payslip.getGross()).isEqualByComparingTo("60000");
        // Task 10 (C1): PF capped 3000 (was 6000) → net 60000 − 3000 − 200 = 56800.
        assertThat(payslip.getPfEmployee()).isEqualByComparingTo("3000");
        assertThat(payslip.getTds()).isEqualByComparingTo("0");
        assertThat(payslip.getNet()).isEqualByComparingTo("56800");
        assertThat(response.totalNet()).isEqualByComparingTo("56800");
        assertThat(payslip.getCalculationSnapshot())
                .contains("\"key\":\"FUEL\"").contains("3000");
    }

    @Test
    void noFbpEnrollmentLeavesLegacyOracleIntact() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubSingleFbpPlan(plan("plan-1", true));
        stubAllocations("emp-1", List.of());
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());

        assertThat(response.totalGross()).isEqualByComparingTo("50000");
        // Task 10 (C1): capped-PF baseline → 46800.
        assertThat(response.totalNet()).isEqualByComparingTo("46800");
        assertThat(captor.getValue().getCalculationSnapshot()).isNull();
    }

    // ------------------------------------------------------------------
    // Enrollment failures / merging
    // ------------------------------------------------------------------

    private void stubLegacyFbpScene() {
        stubCreateBaseline(12, 2026);
        var structure = structure("emp-1", "50000");
        structure.setOtherAllowancesMonthly(new BigDecimal("10000"));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure));
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of(
                        component("BASIC", "EARNING", true, true, true, "FIXED"),
                        component("FUEL", "REIMBURSEMENT", false, false, false, "FIXED"),
                        component("CONVEYANCE", "EARNING", false, false, false, "FIXED")));
    }

    @Test
    void fbpAllocationForUnknownComponentFails400() {
        stubLegacyFbpScene();
        stubSingleFbpPlan(plan("plan-1", true));
        stubAllocations("emp-1", List.of(allocation("plan-1", "emp-1", "comp-ghost", "100")));

        assertThatThrownBy(() -> fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("not part of the plan");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void fbpAllocationForUnknownPlanFails400() {
        stubLegacyFbpScene();
        stubSingleFbpPlan(plan("plan-1", true));
        stubAllocations("emp-1", List.of(allocation("plan-ghost", "emp-1", "comp-FUEL", "100")));

        assertThatThrownBy(() -> fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("unknown plan");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void fbpMultipleActivePlansSharingAComponentFail400() {
        stubLegacyFbpScene();
        when(fbpPlanRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(plan("plan-1", true), plan("plan-2", true)));
        when(fbpPlanComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "plan-1"))
                .thenReturn(List.of(planRow("plan-1", "comp-FUEL", "8000", 1)));
        when(fbpPlanComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "plan-2"))
                .thenReturn(List.of(
                        planRow("plan-2", "comp-FUEL", "8000", 1),
                        planRow("plan-2", "comp-CONVEYANCE", "10000", 2)));
        stubAllocations("emp-1", List.of(
                allocation("plan-1", "emp-1", "comp-FUEL", "1000"),
                allocation("plan-2", "emp-1", "comp-CONVEYANCE", "1000")));

        assertThatThrownBy(() -> fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("multiple active FBP plans");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void fbpMultipleActivePlansWithDisjointHeadsMerge() {
        stubLegacyFbpScene();
        when(fbpPlanRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(plan("plan-1", true), plan("plan-2", true)));
        when(fbpPlanComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "plan-1"))
                .thenReturn(List.of(planRow("plan-1", "comp-FUEL", "8000", 1)));
        when(fbpPlanComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "plan-2"))
                .thenReturn(List.of(planRow("plan-2", "comp-CONVEYANCE", "10000", 1)));
        stubAllocations("emp-1", List.of(
                allocation("plan-1", "emp-1", "comp-FUEL", "3000"),
                allocation("plan-2", "emp-1", "comp-CONVEYANCE", "2000")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());

        // Same merged oracle as the single-plan legacy case (Task 10 C1: 56800).
        assertThat(captor.getValue().getGross()).isEqualByComparingTo("60000");
        assertThat(response.totalNet()).isEqualByComparingTo("56800");
    }

    // ------------------------------------------------------------------
    // FINAL_SETTLEMENT bulk runs
    // ------------------------------------------------------------------

    private static ExitSettlementFactPort.ExitSettlementFact fact(
            String employeeId, String code, String lwd, String earned, String encashment,
            String noticePay, String gratuity, String lopDays, String otherCredits,
            String recoveries, String statutory, String net, String reasons) {
        return new ExitSettlementFactPort.ExitSettlementFact(employeeId, code, lwd,
                new BigDecimal(earned), new BigDecimal(encashment), new BigDecimal(noticePay),
                new BigDecimal(gratuity), new BigDecimal(lopDays), new BigDecimal(otherCredits),
                new BigDecimal(recoveries), new BigDecimal(statutory), new BigDecimal(net), reasons);
    }

    @Test
    void finalSettlementRunPaysFactsAndSkipsStructuresLoansAndArrears() {
        stubCreateBaseline(12, 2026);
        // A structure exists but must be ignored by the settlement branch.
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-9", "50000")));
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "20000", "5000", "0", "0", "0", "1000",
                        "2000", "500", "23500", "noticePayAmount: supplied manually at settle"),
                fact("emp-2", "E002", "2026-12-20", "10000", "0", "0", "0", "0", "0",
                        "0", "0", "10000", null)));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "FINAL_SETTLEMENT", null));
        verify(payslipRepository, times(2)).save(captor.capture());
        List<Payslip> slips = captor.getAllValues();

        Payslip first = slips.get(0);
        assertThat(first.getEmployeeId()).isEqualTo("emp-1");
        // gross 20000+5000+1000 = 26000; deductions 2000+500 = 2500 in otherDeductions.
        assertThat(first.getGross()).isEqualByComparingTo("26000");
        assertThat(first.getOtherDeductions()).isEqualByComparingTo("2500");
        assertThat(first.getTotalDeductions()).isEqualByComparingTo("2500");
        assertThat(first.getNet()).isEqualByComparingTo("23500");
        assertThat(first.getPfEmployee()).isEqualByComparingTo("0");
        assertThat(first.getTds()).isEqualByComparingTo("0");
        assertThat(first.getWorkingDays()).isEqualTo(27);
        assertThat(first.getCalculationSnapshot())
                .contains("FINAL_SETTLEMENT").contains("E001")
                .contains("noticePayAmount: supplied manually at settle");
        assertThat(slips.get(1).getEmployeeId()).isEqualTo("emp-2");
        assertThat(slips.get(1).getNet()).isEqualByComparingTo("10000");

        assertThat(response.runType()).isEqualTo("FINAL_SETTLEMENT");
        assertThat(response.computeStatus()).isEqualTo("COMPLETED");
        assertThat(response.employeeCount()).isEqualTo(2);
        assertThat(response.totalGross()).isEqualByComparingTo("36000");
        assertThat(response.totalDeductions()).isEqualByComparingTo("2500");
        assertThat(response.totalNet()).isEqualByComparingTo("33500");
        verify(structureRepository, never())
                .findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(anyString());
        verify(loanRepository, never()).findByTenantIdAndStatusOrderByCreatedAtDesc(
                anyString(), anyString(), any());
    }

    @Test
    void finalSettlementNegativeNetIsRefusedWithoutSavingPayslips() {
        stubCreateBaseline(12, 2026);
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "1000", "0", "0", "0", "0", "0",
                        "1100", "0", "-100", null)));

        assertThatThrownBy(() -> fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "FINAL_SETTLEMENT", null)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("negative");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void finalSettlementWithNoFactsCompletesWithZeroTotals() {
        stubCreateBaseline(12, 2026);
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of());

        PayrollRunResponse response = fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "FINAL_SETTLEMENT", null));

        assertThat(response.runType()).isEqualTo("FINAL_SETTLEMENT");
        assertThat(response.computeStatus()).isEqualTo("COMPLETED");
        assertThat(response.employeeCount()).isEqualTo(0);
        assertThat(response.totalGross()).isEqualByComparingTo("0");
        assertThat(response.totalDeductions()).isEqualByComparingTo("0");
        assertThat(response.totalNet()).isEqualByComparingTo("0");
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void finalSettlementRecalculateRecomputesFromFacts() {
        stubCreateBaseline(12, 2026);
        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "20000", "5000", "0", "0", "0", "1000",
                        "2000", "500", "23500", null)));
        PayrollRunResponse created = fbpService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "FINAL_SETTLEMENT", null));
        assertThat(created.totalNet()).isEqualByComparingTo("23500");

        when(exitSettlementFactPort.listFacts(TENANT, 2026, 12)).thenReturn(List.of(
                fact("emp-1", "E001", "2026-12-15", "10000", "0", "0", "0", "0", "0",
                        "0", "0", "10000", null)));
        PayrollRun existing = run("DRAFT");
        existing.setRunType("FINAL_SETTLEMENT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(List.of());
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse recalculated = fbpService().recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));
        verify(payslipRepository, times(2)).save(captor.capture());

        assertThat(recalculated.totalNet()).isEqualByComparingTo("10000");
        assertThat(captor.getValue().getNet()).isEqualByComparingTo("10000");
    }
}
