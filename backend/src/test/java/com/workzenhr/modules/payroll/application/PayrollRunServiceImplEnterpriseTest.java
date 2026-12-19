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
import com.workzenhr.modules.payroll.domain.PayrollPayGroup;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.PayrollPayGroupRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Wave R1 enterprise-run tests: maker-checker (self-approval), the
 * read-only validation report, pay-group-scoped compute, and run types
 * (REGULAR duplicate-guarded; OFF_CYCLE/BONUS/FINAL_SETTLEMENT repeatable
 * within a period). Oracles: 46800 capped-PF baseline (Task 10, C1).
 */
class PayrollRunServiceImplEnterpriseTest extends PayrollRunServiceImplTestBase {

    // --- maker-checker ----------------------------------------------------

    @Test
    void preparerCannotApproveOwnRunAndNothingChanges() {
        PayrollRun run = run("PENDING_APPROVAL");
        run.setProcessedBy("hr@acme.test");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.approvePayrollRun(TENANT, "  HR@ACME.test ", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(403);
                    assertThat(error.errorCode()).isEqualTo("PAYROLL_SELF_APPROVAL");
                });
        assertThat(run.getStatus()).isEqualTo("PENDING_APPROVAL");
        assertThat(run.getApprovedBy()).isNull();
        verify(runRepository, never()).save(any());
    }

    @Test
    void selfApprovalByNamedNonOwnerRoleIsStillRefused() {
        PayrollRun run = run("PENDING_APPROVAL");
        run.setProcessedBy("hr@acme.test");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> service.approvePayrollRun(TENANT, "hr@acme.test", RUN_ID, "PAYROLL_ADMIN"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(403);
                    assertThat(error.errorCode()).isEqualTo("PAYROLL_SELF_APPROVAL");
                });
        verify(runRepository, never()).save(any());
    }

    @Test
    void differentApproverAndOwnerRoleCanApprove() {
        PayrollRun run = run("PENDING_APPROVAL");
        run.setProcessedBy("hr@acme.test");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID).status())
                .isEqualTo("APPROVED");

        PayrollRun ownerRun = run("PENDING_APPROVAL");
        ownerRun.setProcessedBy("owner@acme.test");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(ownerRun));
        assertThat(service.approvePayrollRun(TENANT, "owner@acme.test", RUN_ID, "OWNER").status())
                .isEqualTo("APPROVED");
        assertThat(ownerRun.getApprovedBy()).isEqualTo("owner@acme.test");
    }

    @Test
    void approvalIsRefusedWhileBlockerValidationErrorsExist() {
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profile("emp-1", true, null));
        PayrollRunServiceImpl profiled = new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> profiles);
        PayrollRun run = run("PENDING_APPROVAL");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        Payslip negative = payslip("emp-1", "-100.00");
        negative.setGross(new BigDecimal("50000"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(negative));

        assertThatThrownBy(() -> profiled.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("NEGATIVE_NET");
                });
        assertThat(run.getStatus()).isEqualTo("PENDING_APPROVAL");
        verify(runRepository, never()).save(any());
    }

    @Test
    void intentionallyZeroPayRowDoesNotBlockApproval() {
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profile("emp-1", true, null));
        PayrollRunServiceImpl profiled = new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> profiles);
        PayrollRun run = run("PENDING_APPROVAL");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        Payslip zeroPay = payslip("emp-1", "0.00");
        zeroPay.setGross(BigDecimal.ZERO);
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(zeroPay));

        assertThat(profiled.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID).status())
                .isEqualTo("APPROVED");
    }

    @Test
    void negativeNetApprovalSucceedsWithExplicitConsentAndPersistsIt() {
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profile("emp-1", true, null));
        PayrollRunServiceImpl profiled = new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> profiles);
        PayrollRun run = run("PENDING_APPROVAL");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        Payslip negative = payslip("emp-1", "-100.00");
        negative.setGross(new BigDecimal("50000"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(negative));

        assertThat(profiled.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID, null, List.of("emp-1")).status())
                .isEqualTo("APPROVED");
        assertThat(run.getNegativeNetConsent()).isEqualTo("[\"emp-1\"]");
    }

    @Test
    void negativeNetConsentForDifferentEmployeeStillBlocksApproval() {
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profile("emp-1", true, null));
        PayrollRunServiceImpl profiled = new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> profiles);
        PayrollRun run = run("PENDING_APPROVAL");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        Payslip negative = payslip("emp-1", "-100.00");
        negative.setGross(new BigDecimal("50000"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(negative));

        assertThatThrownBy(() -> profiled.approvePayrollRun(
                TENANT, "cfo@acme.test", RUN_ID, null, List.of("emp-2")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("NEGATIVE_NET");
                });
        assertThat(run.getStatus()).isEqualTo("PENDING_APPROVAL");
        assertThat(run.getNegativeNetConsent()).isNull();
        verify(runRepository, never()).save(any());
    }

    // --- validation report --------------------------------------------------

    private static EmployeePayrollProfilePort.EmployeePayrollProfile profile(
            String employeeId, Boolean pfExempt, String uan) {
        return new EmployeePayrollProfilePort.EmployeePayrollProfile(
                employeeId, pfExempt, true, uan, null, null, "CODE-" + employeeId,
                "Emp " + employeeId, "MH", "Pune");
    }

    /** Canonical (Wave S4) profile carrying an employment type; presence facts unknown. */
    private static EmployeePayrollProfilePort.EmployeePayrollProfile profileWithEmploymentType(
            String employeeId, String employmentType) {
        return new EmployeePayrollProfilePort.EmployeePayrollProfile(
                employeeId, false, true, "111", null, null, "CODE-" + employeeId,
                "Emp " + employeeId, "MH", "Pune", null, null, null, employmentType);
    }

    @Test
    void validationReportFlagsNegativeZeroAndMissingIdentityFacts() {
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profile("emp-1", false, null),
                "emp-2", profile("emp-2", false, "100000000002"));
        PayrollRunServiceImpl profiled = new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> profiles);

        PayrollRun run = run("PENDING_APPROVAL");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        Payslip negative = payslip("emp-1", "-100.00");
        negative.setGross(new BigDecimal("50000"));
        Payslip zeroGross = payslip("emp-2", "1000.00");
        zeroGross.setGross(BigDecimal.ZERO);
        Payslip cleanButProfileless = payslip("emp-3", "2000.00");
        cleanButProfileless.setGross(new BigDecimal("30000"));
        cleanButProfileless.setPaymentStatus("PAID");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(negative, zeroGross, cleanButProfileless));

        PayrollRunValidationReportResponse report = profiled.getValidationReport(TENANT, RUN_ID);

        assertThat(report.runId()).isEqualTo(RUN_ID);
        assertThat(report.runType()).isEqualTo("REGULAR");
        assertThat(report.totalPayslips()).isEqualTo(3);
        assertThat(report.errorCount()).isEqualTo(4);
        assertThat(report.warnings()).isEmpty();
        assertThat(report.unpaidPayslipCount()).isEqualTo(2);
        assertThat(report.negativeNetEmployeeIds()).containsExactly("emp-1");
        assertThat(report.zeroGrossEmployeeIds()).containsExactly("emp-2");
        assertThat(report.errors()).extracting(PayrollRunValidationReportResponse.ValidationIssue::code)
                .containsExactlyInAnyOrder("NEGATIVE_NET", "MISSING_UAN", "ZERO_GROSS",
                        "MISSING_EMPLOYEE_PROFILE");
        assertThat(report.errors()).allSatisfy(issue ->
                assertThat(issue.severity()).isEqualTo("ERROR"));
    }

    // --- pay-group scoped compute -------------------------------------------

    private static PayrollPayGroup group(String id, String type, String value, boolean active) {
        PayrollPayGroup group = new PayrollPayGroup();
        group.setId(id);
        group.setTenantId(TENANT);
        group.setName(id);
        group.setCriteriaType(type);
        group.setCriteriaValue(value);
        group.setIsActive(active);
        return group;
    }

    /** Facade wired like production for group runs: real assembler + stub shift-context port. */
    private PayrollRunServiceImpl scopedService(PayrollPayGroupRepository groupRepository) {
        Map<String, String> deptByEmployee = Map.of("emp-1", "dept-a", "emp-2", "dept-b");
        EmployeeShiftContextPort shiftPort = (tenantId, employeeId) -> Optional.of(
                new EmployeeShiftContextPort.EmployeeShiftContext(employeeId,
                        deptByEmployee.get(employeeId), List.of(), null, null, null));
        PayrollRunComputeAssembler assembler = new PayrollRunComputeAssembler(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                null, groupRepository, new PayGroupMembershipResolver(shiftPort, null));
        PayrollArrearsAssembler arrears = new PayrollArrearsAssembler(assembler, payslipRepository,
                runRepository, ruleRepository, null, attendanceLopPort);
        return new PayrollRunServiceImpl(runRepository, payslipRepository, assembler, arrears, null, groupRepository,
                null, null, null);
    }

    @Test
    void departmentPayGroupRunPaysOnlyGroupMembers() {
        PayrollPayGroupRepository groupRepository = mock(PayrollPayGroupRepository.class);
        when(groupRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "group-1"))
                .thenReturn(Optional.of(group("group-1", "DEPARTMENT", "dept-a", true)));
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000"), structure("emp-2", "50000")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = scopedService(groupRepository).createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "REGULAR", "group-1"));

        verify(payslipRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getEmployeeId()).isEqualTo("emp-1");
        assertThat(response.employeeCount()).isEqualTo(1);
        // Task 10 (C1): Dec-2026 vendor preset, PF capped 3000 + PT 200 → 46800.
        assertThat(response.totalNet()).isEqualByComparingTo("46800");
        assertThat(response.payGroupId()).isEqualTo("group-1");
        assertThat(response.runType()).isEqualTo("REGULAR");
    }

    @Test
    void regularDuplicateForSamePayGroupStillConflicts() {
        PayrollPayGroupRepository groupRepository = mock(PayrollPayGroupRepository.class);
        when(groupRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "group-1"))
                .thenReturn(Optional.of(group("group-1", "DEPARTMENT", "dept-a", true)));
        PayrollRun existing = run("DRAFT");
        existing.setPayGroupId("group-1");
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 12, 2026))
                .thenReturn(List.of(existing));

        assertThatThrownBy(() -> scopedService(groupRepository).createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "REGULAR", "group-1")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("already exists");
                });
        verify(runRepository, never()).save(any(PayrollRun.class));
    }

    @Test
    void inactiveOrMissingPayGroupRefusesRunCreate() {
        PayrollPayGroupRepository groupRepository = mock(PayrollPayGroupRepository.class);
        when(groupRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "group-off"))
                .thenReturn(Optional.of(group("group-off", "DEPARTMENT", "dept-a", false)));
        when(groupRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "group-gone"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> scopedService(groupRepository).createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "REGULAR", "group-off")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("inactive");
                });
        assertThatThrownBy(() -> scopedService(groupRepository).createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "REGULAR", "group-gone")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(404);
                });
        verify(runRepository, never()).save(any(PayrollRun.class));
    }

    // --- run types ------------------------------------------------------------

    @Test
    void offCycleBonusAndFinalSettlementRunsMayRepeatWithinPeriod() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        PayrollRun existingRegular = run("DRAFT");
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 12, 2026))
                .thenReturn(List.of(existingRegular));

        PayrollRunResponse offCycle = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "OFF_CYCLE", null));
        assertThat(offCycle.runType()).isEqualTo("OFF_CYCLE");
        // Task 10 (C1): capped-PF Dec-2026 baseline → 46800.
        assertThat(offCycle.totalNet()).isEqualByComparingTo("46800");

        PayrollRunResponse bonus = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "bonus", null));
        assertThat(bonus.runType()).isEqualTo("BONUS");

        PayrollRunResponse settlement = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "FINAL_SETTLEMENT", null));
        assertThat(settlement.runType()).isEqualTo("FINAL_SETTLEMENT");
    }

    @Test
    void unknownRunTypeIsRefusedBeforeAnySave() {
        assertThatThrownBy(() -> service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, null, "WEEKLY", null)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("WEEKLY");
                });
        verify(runRepository, never()).save(any(PayrollRun.class));
    }

    // --- membership resolution semantics --------------------------------------

    @Test
    void locationCriterionMatchesProfileWorkLocation() {
        PayGroupMembershipResolver resolver =
                new PayGroupMembershipResolver((EmployeeShiftContextPort) null, null);
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profile("emp-1", false, "111"),
                "emp-2", new EmployeePayrollProfilePort.EmployeePayrollProfile(
                        "emp-2", false, true, "222", null, null, "C2", "Two", "KA", "Bengaluru"));
        // emp-1 profile() helper carries workLocation "Pune"; emp-2 is Bengaluru.
        var members = resolver.memberEmployeeIds(TENANT, group("g", "LOCATION", "pune", true),
                List.of("emp-1", "emp-2"), profiles);
        assertThat(members).containsExactly("emp-1");
    }

    @Test
    void reportingTagCriterionResolvesDirectReportsOfManager() {
        EmployeeDirectoryPort directory = mock(EmployeeDirectoryPort.class);
        when(directory.directReportIds(TENANT, "mgr-1")).thenReturn(List.of("emp-2", "emp-9"));
        PayGroupMembershipResolver resolver = new PayGroupMembershipResolver(null, directory);

        var members = resolver.memberEmployeeIds(TENANT, group("g", "REPORTING_TAG", "mgr-1", true),
                List.of("emp-1", "emp-2", "emp-3"), Map.of());
        assertThat(members).containsExactly("emp-2");
    }

    @Test
    void employeeTypeCriterionMatchesProfileEmploymentTypeCaseInsensitivelyTrimmed() {
        PayGroupMembershipResolver resolver =
                new PayGroupMembershipResolver((EmployeeShiftContextPort) null, null);
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profileWithEmploymentType("emp-1", " contract "),
                "emp-2", profileWithEmploymentType("emp-2", "FULL_TIME"));
        // emp-3 has no profile at all; the criterion value is lower-case.
        var members = resolver.memberEmployeeIds(TENANT,
                group("g", "EMPLOYEE_TYPE", "contract", true),
                List.of("emp-1", "emp-2", "emp-3"), profiles);
        assertThat(members).containsExactly("emp-1");
    }

    @Test
    void employeeTypeCriterionSkipsMissingProfilesAndUnknownEmploymentTypes() {
        PayGroupMembershipResolver resolver =
                new PayGroupMembershipResolver((EmployeeShiftContextPort) null, null);
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = Map.of(
                "emp-1", profileWithEmploymentType("emp-1", "CONTRACT"),
                // 10-arg compatibility profile: employmentType unknown (null).
                "emp-2", profile("emp-2", false, "222"),
                "emp-3", profileWithEmploymentType("emp-3", null),
                "emp-4", profileWithEmploymentType("emp-4", "  "));
        // emp-9 has no profile entry at all.
        var members = resolver.memberEmployeeIds(TENANT,
                group("g", "EMPLOYEE_TYPE", "CONTRACT", true),
                List.of("emp-1", "emp-2", "emp-3", "emp-4", "emp-9"), profiles);
        assertThat(members).containsExactly("emp-1");
    }

    @Test
    void employeeTypeCriterionWithNullProfilesMapRefusesLoudly() {
        PayGroupMembershipResolver resolver =
                new PayGroupMembershipResolver((EmployeeShiftContextPort) null, null);
        assertThatThrownBy(() -> resolver.memberEmployeeIds(TENANT,
                group("g", "EMPLOYEE_TYPE", "CONTRACT", true), List.of("emp-1"), null))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("EMPLOYEE_TYPE");
                    assertThat(error.getMessage()).contains("unavailable");
                });
    }

    @Test
    void compatibilityConstructorsLeaveEmploymentTypeUnknown() {
        assertThat(new EmployeePayrollProfilePort.EmployeePayrollProfile("emp-1", false, true)
                .employmentType()).isNull();
        assertThat(profile("emp-1", false, "111").employmentType()).isNull();
        assertThat(new EmployeePayrollProfilePort.EmployeePayrollProfile(
                "emp-1", false, true, "111", null, null, "C1", "One", "MH", "Pune",
                true, true, false).employmentType()).isNull();
        assertThat(profileWithEmploymentType("emp-1", "CONTRACT").employmentType()).isEqualTo("CONTRACT");
    }
}
