package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.payroll.calculators.PayrollComponentLine;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;
import com.workzenhr.modules.payroll.domain.EmployeeFbpProof;
import com.workzenhr.modules.payroll.domain.FbpPlan;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpAllocationRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeFbpProofRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanRepository;
import com.workzenhr.platform.tenant.ExitSettlementFactPort;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Wave T1 proof gating + snapshot breakup, end to end through the run
 * facade (template mode; the same Dec-2026 scene and hand-derived oracles
 * as {@code PayrollRunServiceImplFbpSettlementTest}):
 * <ul>
 *   <li>No proof rows for the head = legacy S1 behaviour: FUEL 6000 exempt
 *       → annual 72000 → TDS 17615 (gross 180000, net 159185 with capped PF
 *       3000 — Task 10, C1; was 144185 at uncapped PF 18000).</li>
 *   <li>APPROVED proof 3000/mo (partial approval of a 6000 claim) caps the
 *       exempt annual at 36000 → taxable 2049000 → tax 212250 × 1.04 =
 *       220740 → monthly TDS 18395 (strictly between the no-exempt twin
 *       19175 and the full-exempt twin 17615), net 158405. Gross/PF/PT are
 *       unchanged — proofs gate the TDS exemption only, never pay.</li>
 *   <li>PENDING (or REJECTED) proof exists → cap 0 → TDS 19175, the
 *       no-exemption twin, at the same gross.</li>
 *   <li>Half-month proration: the cap prorates by paid/working like the
 *       calculator lines (6000 approved × 13.5/27 = 3000 prorated exempt,
 *       36000 annualized) and TDS stays strictly ordered between the
 *       no-proof and pending twins of the same scene.</li>
 * </ul>
 */
class PayrollRunServiceImplFbpProofTest extends PayrollRunServiceImplTestBase {

    private static final String FY = "2026-27";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final FbpPlanRepository fbpPlanRepository = mock(FbpPlanRepository.class);
    private final FbpPlanComponentRepository fbpPlanComponentRepository = mock(FbpPlanComponentRepository.class);
    private final EmployeeFbpAllocationRepository fbpAllocationRepository = mock(EmployeeFbpAllocationRepository.class);
    private final EmployeeFbpProofRepository fbpProofRepository = mock(EmployeeFbpProofRepository.class);
    private final ExitSettlementFactPort exitSettlementFactPort = mock(ExitSettlementFactPort.class);

    /**
     * Prior PAID payslips Apr–Nov 2026 (fix round 1, ruling R1): Dec-2026 then
     * takes the found-YTD path — annualGross = 8×gross + gross×4 (Dec..Mar) =
     * the same full-year annualisation as ×12, and Dec TDS =
     * (annualTax − 8×monthlyTds)/4. Passing {@code monthlyTds} equal to the
     * test's expected Dec TDS (priors withheld under the same proof regime all
     * year) reproduces the hand-derived oracle exactly. Arrears stays disabled
     * in this wiring (null arrears repository), so priors enroll nothing.
     */
    private void stubPriorPaidMonths(int fromMonth, int toMonthInclusive, String gross,
                                     String basic, String monthlyTds) {
        List<PayrollRun> runs = new ArrayList<>();
        List<Payslip> slips = new ArrayList<>();
        for (int m = fromMonth; m <= toMonthInclusive; m++) {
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
            slip.setGross(new BigDecimal(gross));
            slip.setBasic(new BigDecimal(basic));
            slip.setHra(BigDecimal.ZERO);
            slip.setProfessionalTax(new BigDecimal("200"));
            slip.setTds(new BigDecimal(monthlyTds));
            slips.add(slip);
        }
        when(runRepository.findByTenantIdAndStatusOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "PAID", PageRequest.of(0, 1000))).thenReturn(new PageImpl<>(runs));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200))).thenReturn(new PageImpl<>(slips));
    }

    /** Facade wired like production for T1 sources (arrears disabled, as in the S1 ctor). */
    private PayrollRunServiceImpl proofService() {
        PayrollRunComputeAssembler assembler = new PayrollRunComputeAssembler(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                null, null, null,
                fbpPlanRepository, fbpPlanComponentRepository, fbpAllocationRepository, exitSettlementFactPort,
                fbpProofRepository);
        PayrollArrearsAssembler arrears = new PayrollArrearsAssembler(assembler, payslipRepository,
                runRepository, ruleRepository, null, attendanceLopPort);
        return new PayrollRunServiceImpl(runRepository, payslipRepository, assembler, arrears,
                null, null, null, null, null);
    }

    // ------------------------------------------------------------------
    // Fixtures (mirrors the S1 template scene)
    // ------------------------------------------------------------------

    private static FbpPlan plan(String id) {
        FbpPlan plan = new FbpPlan();
        plan.setId(id);
        plan.setTenantId(TENANT);
        plan.setName(id);
        plan.setIsActive(true);
        return plan;
    }

    private static FbpPlanComponent planRow(String componentId, String limit, int sortOrder) {
        FbpPlanComponent row = new FbpPlanComponent();
        row.setTenantId(TENANT);
        row.setPlanId("plan-1");
        row.setComponentId(componentId);
        row.setMonthlyLimit(new BigDecimal(limit));
        row.setRestrictOverride(false);
        row.setSortOrder(sortOrder);
        return row;
    }

    private static EmployeeFbpAllocation allocation(String componentId, String amount) {
        EmployeeFbpAllocation row = new EmployeeFbpAllocation();
        row.setTenantId(TENANT);
        row.setEmployeeId("emp-1");
        row.setPlanId("plan-1");
        row.setComponentId(componentId);
        row.setMonthlyAmount(new BigDecimal(amount));
        row.setFinancialYear(FY);
        return row;
    }

    private static EmployeeFbpProof proof(String componentId, String status, String claimed, String approved) {
        EmployeeFbpProof proof = new EmployeeFbpProof();
        proof.setTenantId(TENANT);
        proof.setEmployeeId("emp-1");
        proof.setPlanId("plan-1");
        proof.setComponentId(componentId);
        proof.setFinancialYear(FY);
        proof.setClaimedAmount(new BigDecimal(claimed));
        proof.setApprovedAmount(approved == null ? null : new BigDecimal(approved));
        proof.setStatus(status);
        return proof;
    }

    private void stubAllocations(List<EmployeeFbpAllocation> rows) {
        when(fbpAllocationRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescPlanIdAscComponentIdAsc(
                        TENANT, "emp-1"))
                .thenReturn(rows);
    }

    private void stubProofs(List<EmployeeFbpProof> rows) {
        when(fbpProofRepository
                .findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
                        TENANT, "emp-1", FY))
                .thenReturn(rows);
    }

    /** The S1 template scene: BASIC 150000 + FUEL/CONV heads + BALANCE_OF_CTC, CTC 180000. */
    private void stubTemplateScene(String fuelLimit, String fuelAllocation) {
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
        when(fbpPlanRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(plan("plan-1")));
        when(fbpPlanComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "plan-1"))
                .thenReturn(List.of(
                        planRow("comp-FUEL", fuelLimit, 1),
                        planRow("comp-CONVEYANCE", "10000", 2)));
        stubAllocations(List.of(
                allocation("comp-FUEL", fuelAllocation),
                allocation("comp-CONVEYANCE", "4000")));
    }

    private Payslip createAndCapture() {
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);
        proofService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        return captor.getValue();
    }

    private static JsonNode snapshotOf(Payslip payslip) throws Exception {
        assertThat(payslip.getCalculationSnapshot()).isNotNull();
        return MAPPER.readTree(payslip.getCalculationSnapshot());
    }

    private static JsonNode lineByKey(JsonNode root, String key) {
        for (JsonNode node : root) {
            if (key.equals(node.path("key").asText(null))) {
                return node;
            }
        }
        throw new AssertionError("snapshot line " + key + " missing in " + root);
    }

    // ------------------------------------------------------------------
    // Gating oracles
    // ------------------------------------------------------------------

    @Test
    void noProofRowsKeepsLegacyFullExemptOracle() {
        stubTemplateScene("8000", "6000");
        stubProofs(List.of());
        stubPriorPaidMonths(4, 11, "180000", "150000", "17615");

        Payslip payslip = createAndCapture();

        // Exact S1 oracle: exempt = allocated (proof gating dormant).
        // Net 159185 = 180000 − PF 3000 (capped, Task 10 C1) − PT 200 − TDS 17615.
        assertThat(payslip.getTds()).isEqualByComparingTo("17615");
        assertThat(payslip.getGross()).isEqualByComparingTo("180000");
        assertThat(payslip.getNet()).isEqualByComparingTo("159185");
    }

    @Test
    void approvedProofCapsExemptAtPartialApproval() {
        stubTemplateScene("8000", "6000");
        stubProofs(List.of(proof("comp-FUEL", "APPROVED", "6000", "3000")));
        stubPriorPaidMonths(4, 11, "180000", "150000", "18395");

        Payslip payslip = createAndCapture();

        // Hand-derived: exempt annual 36000 → TDS 18395, strictly between
        // the full-exempt (17615) and no-exempt (19175) twins; pay untouched.
        // Task 10 (C1): PF capped 12% × 25,000 = 3000 (was 18000 on BASIC
        // 150000) → net = 180000 − 3000 − 200 − 18395 = 158405.
        assertThat(payslip.getGross()).isEqualByComparingTo("180000");
        assertThat(payslip.getPfEmployee()).isEqualByComparingTo("3000");
        assertThat(payslip.getProfessionalTax()).isEqualByComparingTo("200");
        assertThat(payslip.getTds()).isEqualByComparingTo("18395");
        assertThat(payslip.getTds()).isGreaterThan(new BigDecimal("17615"));
        assertThat(payslip.getTds()).isLessThan(new BigDecimal("19175"));
        assertThat(payslip.getNet()).isEqualByComparingTo("158405");
    }

    @Test
    void approvedProofAboveAllocationDoesNotBind() {
        stubTemplateScene("8000", "6000");
        stubProofs(List.of(proof("comp-FUEL", "APPROVED", "9000", "8000")));
        stubPriorPaidMonths(4, 11, "180000", "150000", "17615");

        Payslip payslip = createAndCapture();

        assertThat(payslip.getTds()).isEqualByComparingTo("17615");
        // Task 10 (C1): capped PF 3000 → net 159185 (as the no-proof twin).
        assertThat(payslip.getNet()).isEqualByComparingTo("159185");
    }

    @Test
    void pendingProofBlocksExemptButPaysSameGross() {
        stubTemplateScene("8000", "6000");
        stubProofs(List.of(proof("comp-FUEL", "PENDING", "6000", null)));
        stubPriorPaidMonths(4, 11, "180000", "150000", "19175");

        Payslip payslip = createAndCapture();

        // Proof rows exist → only APPROVED counts: exempt 0 → no-FBP twin
        // TDS at the identical gross (the head is still paid in full).
        assertThat(payslip.getGross()).isEqualByComparingTo("180000");
        assertThat(payslip.getTds()).isEqualByComparingTo("19175");
        // Task 10 (C1): net = 180000 − PF 3000 − PT 200 − TDS 19175 = 157625.
        assertThat(payslip.getNet()).isEqualByComparingTo("157625");
    }

    @Test
    void rejectedProofAlsoBlocksExempt() {
        stubTemplateScene("8000", "6000");
        stubProofs(List.of(proof("comp-FUEL", "REJECTED", "6000", null)));
        stubPriorPaidMonths(4, 11, "180000", "150000", "19175");

        Payslip payslip = createAndCapture();

        assertThat(payslip.getGross()).isEqualByComparingTo("180000");
        assertThat(payslip.getTds()).isEqualByComparingTo("19175");
    }

    @Test
    void proratedCapFollowsPaidRatioAndStaysBetweenTwins() throws Exception {
        // Scaled scene so every twin stays above the 12L rebate band:
        // BASIC 300000, CTC 360000, FUEL 12000 (limit 16000), CONV 8000.
        stubCreateBaseline(12, 2026);
        var structure = structure("emp-1", "300000");
        structure.setCtcMonthly(new BigDecimal("360000"));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure));
        stubDefaultTemplate(List.of(
                templateLine("comp-BASIC", "FIXED", "300000", 10),
                templateLine("comp-FUEL", "FIXED", "0", 20),
                templateLine("comp-CONVEYANCE", "FIXED", "0", 30),
                templateLine("comp-OTHER_ALLOWANCES", "BALANCE_OF_CTC", "0", 40)),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("FUEL", "REIMBURSEMENT", false, false, false, "FIXED"),
                component("CONVEYANCE", "EARNING", false, false, false, "FIXED"),
                component("OTHER_ALLOWANCES", "EARNING", false, true, true, "FIXED"));
        when(fbpPlanRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(TENANT))
                .thenReturn(List.of(plan("plan-1")));
        when(fbpPlanComponentRepository.findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "plan-1"))
                .thenReturn(List.of(
                        planRow("comp-FUEL", "16000", 1),
                        planRow("comp-CONVEYANCE", "10000", 2)));
        stubAllocations(List.of(
                allocation("comp-FUEL", "12000"),
                allocation("comp-CONVEYANCE", "8000")));
        // Found-YTD priors (R1): Apr–Nov full months at CTC 360000. TDS 0 here —
        // this test pins only twin ordering/snapshot, and identical priors keep
        // the ordering a pure function of the Dec exempt amount.
        stubPriorPaidMonths(4, 11, "360000", "300000", "0");
        // Half month: 13.5 LOP days of the 27 working days in Dec-2026.
        Map<String, BigDecimal> lop = Map.of("emp-1", new BigDecimal("13.5"));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        // Run 1: APPROVED proof 6000/mo → prorated cap round(6000 × 0.5) = 3000.
        stubProofs(List.of(proof("comp-FUEL", "APPROVED", "12000", "6000")));
        proofService().createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, lop));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip capped = captor.getValue();
        assertThat(capped.getWorkingDays()).isEqualTo(27);
        assertThat(capped.getPaidDays()).isEqualByComparingTo("13.5");
        JsonNode fuel = lineByKey(snapshotOf(capped), "FUEL");
        assertThat(fuel.path("fbp").path("proratedMonthly").decimalValue()).isEqualByComparingTo("6000");
        assertThat(fuel.path("fbp").path("proratedExemptMonthly").decimalValue()).isEqualByComparingTo("3000");
        assertThat(fuel.path("fbp").path("summary").path("totalExemptAnnualized").decimalValue())
                .isEqualByComparingTo("36000");

        // Twins at the same LOP via recalculate: no proof rows (full exempt
        // prorated 6000 → 72000) and PENDING proof (exempt 0).
        PayrollRun existing = run("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        stubProofs(List.of());
        proofService().recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false, lop));
        stubProofs(List.of(proof("comp-FUEL", "PENDING", "12000", null)));
        proofService().recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false, lop));
        // Fresh captor for the final verify: reusing the first captor would
        // re-capture the create invocation and shift every index by one.
        ArgumentCaptor<Payslip> allCaptor = ArgumentCaptor.forClass(Payslip.class);
        verify(payslipRepository, times(3)).save(allCaptor.capture());
        Payslip fullExempt = allCaptor.getAllValues().get(1);
        Payslip noExempt = allCaptor.getAllValues().get(2);

        assertThat(fullExempt.getGross()).isEqualByComparingTo(capped.getGross());
        assertThat(noExempt.getGross()).isEqualByComparingTo(capped.getGross());
        assertThat(fullExempt.getTds()).isLessThan(capped.getTds());
        assertThat(capped.getTds()).isLessThan(noExempt.getTds());
    }

    // ------------------------------------------------------------------
    // Snapshot breakup
    // ------------------------------------------------------------------

    @Test
    void fbpSnapshotCarriesPerLineMetadataAndSummaryOnLegacyArrayRoot() throws Exception {
        stubTemplateScene("8000", "6000");
        stubProofs(List.of(proof("comp-FUEL", "APPROVED", "6000", "3000")));

        Payslip payslip = createAndCapture();
        JsonNode root = snapshotOf(payslip);

        // Root stays the array the GL/arrears readers parse (key/category/
        // amount per node); FBP metadata is additive inside FBP lines only.
        assertThat(root.isArray()).isTrue();
        JsonNode fuel = lineByKey(root, "FUEL");
        assertThat(fuel.path("fbp").path("planId").asText()).isEqualTo("plan-1");
        assertThat(fuel.path("fbp").path("componentId").asText()).isEqualTo("comp-FUEL");
        assertThat(fuel.path("fbp").path("allocatedMonthly").decimalValue()).isEqualByComparingTo("6000");
        assertThat(fuel.path("fbp").path("effectiveMonthly").decimalValue()).isEqualByComparingTo("6000");
        assertThat(fuel.path("fbp").path("proratedExemptMonthly").decimalValue()).isEqualByComparingTo("3000");
        JsonNode summary = fuel.path("fbp").path("summary");
        assertThat(summary.path("basket").decimalValue()).isEqualByComparingTo("30000");
        assertThat(summary.path("basketMonthly").decimalValue()).isEqualByComparingTo("30000");
        assertThat(summary.path("residual").decimalValue()).isEqualByComparingTo("20000");
        assertThat(summary.path("residualMonthly").decimalValue()).isEqualByComparingTo("20000");
        assertThat(summary.path("totalExemptAnnualized").decimalValue()).isEqualByComparingTo("36000");
        assertThat(summary.path("totalProratedExemptMonthly").decimalValue()).isEqualByComparingTo("3000");

        // Taxable FBP head carries metadata too (exempt=false, nothing fed to TDS).
        JsonNode conveyance = lineByKey(root, "CONVEYANCE");
        assertThat(conveyance.path("fbp").path("exempt").asBoolean()).isFalse();
        assertThat(conveyance.path("fbp").path("proratedExemptMonthly").decimalValue())
                .isEqualByComparingTo("0");
        // Non-FBP lines carry no fbp key at all.
        assertThat(lineByKey(root, "BASIC").has("fbp")).isFalse();
    }

    @Test
    void noFbpEnrollmentSnapshotIsLegacyShapeWithoutFbpKeys() throws Exception {
        stubTemplateScene("8000", "6000");
        stubAllocations(List.of());
        stubProofs(List.of());

        Payslip payslip = createAndCapture();

        assertThat(payslip.getCalculationSnapshot()).doesNotContain("\"fbp\"");
        JsonNode root = snapshotOf(payslip);
        assertThat(root.isArray()).isTrue();
        for (JsonNode node : root) {
            assertThat(node.has("key")).isTrue();
            assertThat(node.has("category")).isTrue();
            assertThat(node.has("amount")).isTrue();
            assertThat(node.has("fbp")).isFalse();
        }
    }

    @Test
    void snapshotJsonNullFbpMatchesLegacyBytes() {
        List<PayrollComponentLine> lines = List.of(
                new PayrollComponentLine("BASIC", "EARNING", new BigDecimal("150000"), true, true, true, true),
                new PayrollComponentLine("FUEL", "EARNING", new BigDecimal("6000"), false, false, false, false));

        String legacy = PayrollRunComputeAssembler.snapshotJson(lines);
        String viaOverload = PayrollRunComputeAssembler.snapshotJson(lines, null);

        assertThat(viaOverload).isEqualTo(legacy);
        assertThat(legacy).doesNotContain("\"fbp\"");
        assertThat(legacy).contains("\"key\":\"BASIC\"");
        assertThat(PayrollRunComputeAssembler.snapshotJson(null)).isNull();
        assertThat(PayrollRunComputeAssembler.snapshotJson(null, null)).isNull();
    }
}
