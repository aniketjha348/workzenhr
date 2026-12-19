package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;
import com.workzenhr.modules.payroll.domain.EmployeeTaxProfile;
import com.workzenhr.modules.payroll.domain.InvestmentProof;
import com.workzenhr.modules.payroll.domain.LoanInstallment;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.domain.SalaryTemplate;
import com.workzenhr.modules.payroll.domain.TemplateComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryStructureRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import java.util.ArrayList;
import org.springframework.beans.factory.ObjectProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** Payment/export tests split from PayrollRunServiceImplTest (mechanical file-size refactor; every test preserved verbatim). Shared fixtures live in PayrollRunServiceImplTestBase. */
class PayrollRunServiceImplPaymentTest extends PayrollRunServiceImplTestBase {

    @Test
    void bankPaymentRecordsPaidFailedAndSkippedPayslips() {
        PayrollRun run = run("APPROVED");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        Payslip payable = payslip("emp-1", "500.00");
        Payslip zeroNet = payslip("emp-2", "0.00");
        Payslip failing = payslip("emp-3", "700.00");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(payable, zeroNet, failing));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        RecordPaymentResponse response = service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(LocalDate.parse("2026-12-05"), " NEFT-123 ",
                        List.of(new PaymentFailureRequest("emp-3", "account closed")), null,
                        List.of("emp-1")));

        assertThat(response.paidCount()).isEqualTo(1);
        assertThat(response.failedCount()).isEqualTo(1);
        assertThat(response.skippedCount()).isEqualTo(1);
        assertThat(response.date()).isEqualTo(LocalDate.parse("2026-12-05"));
        assertThat(response.reference()).isEqualTo("NEFT-123");

        assertThat(payable.getPaymentStatus()).isEqualTo("PAID");
        assertThat(payable.getPaymentReference()).isEqualTo("NEFT-123");
        assertThat(failing.getPaymentStatus()).isEqualTo("FAILED");
        assertThat(failing.getPaymentFailureReason()).isEqualTo("account closed");
        assertThat(zeroNet.getPaymentStatus()).isEqualTo("PENDING");
    }

    @Test
    void bankPaymentRefusesUnapprovedRun() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("DRAFT")));

        assertThatThrownBy(() -> service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(null, null, List.of())))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(payslipRepository, never()).save(any());
    }

    @Test
    void bankAdviceSkipsPaidAndNonPositivePayslips() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("APPROVED")));
        Payslip pending = payslip("emp-1", "1000.50");
        Payslip alsoPending = payslip("emp-2", "999.50");
        Payslip alreadyPaid = payslip("emp-3", "4000.00");
        alreadyPaid.setPaymentStatus("PAID");
        Payslip negative = payslip("emp-4", "-10.00");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(pending, alsoPending, alreadyPaid, negative));

        BankAdviceSummaryResponse advice = service.generateBankAdvice(TENANT, "finance@acme.test",
                RUN_ID, true);

        assertThat(advice.count()).isEqualTo(2);
        assertThat(advice.total()).isEqualByComparingTo("2000.00");
        assertThat(advice.skipped()).containsExactlyInAnyOrder("emp-3", "emp-4");
    }

    @Test
    void bankPaymentNeverOverwritesAPaidPayslip() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("APPROVED")));
        Payslip alreadyPaid = payslip("emp-1", "500.00");
        alreadyPaid.setPaymentStatus("PAID");
        alreadyPaid.setPaymentReference("NEFT-OLD");
        Payslip pending = payslip("emp-2", "700.00");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(alreadyPaid, pending));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        RecordPaymentResponse response = service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(LocalDate.parse("2026-12-06"), "NEFT-NEW", List.of(), null,
                        List.of("emp-2")));

        assertThat(response.paidCount()).isEqualTo(1);
        assertThat(response.skippedCount()).isEqualTo(1);
        assertThat(alreadyPaid.getPaymentReference()).isEqualTo("NEFT-OLD");
        assertThat(pending.getPaymentReference()).isEqualTo("NEFT-NEW");
    }

    @Test
    void bankPaymentHoldsAPaymentWithoutMarkingItFailedAndReleasesItLater() {
        PayrollRun run = run("APPROVED");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        Payslip payable = payslip("emp-1", "500.00");
        Payslip held = payslip("emp-2", "700.00");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(payable, held));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        RecordPaymentResponse response = service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(LocalDate.parse("2026-12-07"), "NEFT-HOLD", List.of(),
                        List.of(new PaymentHoldRequest("emp-2", "bank details under review")),
                        List.of("emp-1")));

        assertThat(response.paidCount()).isEqualTo(1);
        assertThat(response.failedCount()).isZero();
        assertThat(response.heldCount()).isEqualTo(1);
        assertThat(response.held()).extracting(PaymentHoldRequest::employeeId).containsExactly("emp-2");
        assertThat(held.getPaymentStatus()).isEqualTo("HELD");
        assertThat(held.getPaymentHoldReason()).isEqualTo("bank details under review");
        assertThat(held.getPaymentFailureReason()).isNull();

        service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(LocalDate.parse("2026-12-08"), "NEFT-RELEASE", List.of(), null,
                        List.of("emp-2")));

        assertThat(held.getPaymentStatus()).isEqualTo("PAID");
        assertThat(held.getPaymentHoldReason()).isNull();
        assertThat(held.getPaymentReference()).isEqualTo("NEFT-RELEASE");
    }

    @Test
    void bankPaymentRefusesToMarkUnreviewedPayableEmployeesPaid() {
        PayrollRun run = run("APPROVED");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        Payslip reviewed = payslip("emp-1", "500.00");
        Payslip unseen = payslip("emp-2", "700.00");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(reviewed, unseen));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(LocalDate.parse("2026-12-09"), "NEFT-X", List.of(), null,
                        List.of("emp-1"))))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("emp-2");
                });
        assertThat(unseen.getPaymentStatus()).isEqualTo("PENDING");
    }

    @Test
    void bankPaymentRequiresReviewedEmployeeList() {
        PayrollRun run = run("APPROVED");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(payslip("emp-1", "500.00")));

        assertThatThrownBy(() -> service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(LocalDate.parse("2026-12-09"), "NEFT-X", List.of())))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
        verify(payslipRepository, never()).save(any());
    }

    @Test
    void retryWithFailureListNeverDowngradesAnAlreadyPaidPayslip() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("APPROVED")));
        Payslip alreadyPaid = payslip("emp-1", "500.00");
        alreadyPaid.setPaymentStatus("PAID");
        alreadyPaid.setPaymentReference("NEFT-OLD");
        alreadyPaid.setPaymentDate(LocalDate.parse("2026-12-05"));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(alreadyPaid));

        RecordPaymentResponse response = service.recordBankPayment(TENANT, "finance@acme.test", RUN_ID,
                new RecordPaymentRequest(LocalDate.parse("2026-12-10"), "NEFT-RETRY",
                        List.of(new PaymentFailureRequest("emp-1", "stale retry")), null,
                        List.of("emp-1")));

        assertThat(response.failedCount()).isZero();
        assertThat(response.skippedCount()).isEqualTo(1);
        assertThat(alreadyPaid.getPaymentStatus()).isEqualTo("PAID");
        assertThat(alreadyPaid.getPaymentReference()).isEqualTo("NEFT-OLD");
        assertThat(alreadyPaid.getPaymentFailureReason()).isNull();
        verify(payslipRepository, never()).save(any());
    }

    @Test
    void bankAdviceSkipsHeldPayslips() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("APPROVED")));
        Payslip pending = payslip("emp-1", "1000.00");
        Payslip held = payslip("emp-2", "700.00");
        held.setPaymentStatus("HELD");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(pending, held));

        BankAdviceSummaryResponse advice = service.generateBankAdvice(TENANT, "finance@acme.test",
                RUN_ID, true);

        assertThat(advice.count()).isEqualTo(1);
        assertThat(advice.total()).isEqualByComparingTo("1000.00");
        assertThat(advice.skipped()).containsExactly("emp-2");
    }

    @Test
    void markPaidTreatsHeldPayslipsAsSettled() {
        PayrollRun run = run("APPROVED");
        when(runRepository.lockByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        Payslip paid = payslip("emp-1", "500.00");
        paid.setPaymentStatus("PAID");
        Payslip held = payslip("emp-2", "700.00");
        held.setPaymentStatus("HELD");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(paid, held));

        assertThat(service.markPayrollRunPaid(TENANT, "hr@acme.test", RUN_ID).status()).isEqualTo("PAID");
    }

    @Test
    void reverseReopensThePayslipPaymentsItUndoes() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("PAID")));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(List.of());
        Payslip paid = payslip("emp-1", "500.00");
        paid.setPaymentStatus("PAID");
        paid.setPaymentDate(LocalDate.parse("2026-12-05"));
        paid.setPaymentReference("NEFT-1");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(paid));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));

        PayrollRunResponse response = service.reversePayrollRun(TENANT, "cfo@acme.test", RUN_ID,
                new ReversePayrollRunRequest("duplicate payment"));

        assertThat(response.status()).isEqualTo("REVERSED");
        assertThat(paid.getPaymentStatus()).isEqualTo("PENDING");
        assertThat(paid.getPaymentReference()).isNull();
    }

    // --- Wiring W1: statutory export format branches ---

    /** Service wired with a stubbed identity port (the compute tests' lambda-port style). */
    private PayrollRunServiceImpl exportService(
            Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles) {
        return new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> profiles);
    }

    private static EmployeePayrollProfilePort.EmployeePayrollProfile exportProfile(
            String employeeId, boolean pfExempt, String uan, String pfNumber, String esiNumber,
            String employeeCode, String fullName, String state, String workLocation) {
        return new EmployeePayrollProfilePort.EmployeePayrollProfile(
                employeeId, pfExempt, true, uan, pfNumber, esiNumber, employeeCode, fullName, state, workLocation);
    }

    /** Fully-populated payslip fixture: every bucket the export branches read. */
    private Payslip exportPayslip(String employeeId) {
        Payslip payslip = payslip(employeeId, "27775.00");
        payslip.setBasic(new BigDecimal("30000"));
        payslip.setHra(BigDecimal.ZERO);
        payslip.setAllowances(BigDecimal.ZERO);
        payslip.setVariablePay(BigDecimal.ZERO);
        payslip.setGross(new BigDecimal("30000"));
        payslip.setPfEmployee(new BigDecimal("1800"));
        payslip.setEsiEmployee(new BigDecimal("158"));
        payslip.setTds(BigDecimal.ZERO);
        payslip.setProfessionalTax(new BigDecimal("200"));
        payslip.setLwf(BigDecimal.ZERO);
        payslip.setOtherDeductions(BigDecimal.ZERO);
        payslip.setTotalDeductions(new BigDecimal("2158"));
        payslip.setEmployerPf(new BigDecimal("1800"));
        payslip.setEmployerEsi(new BigDecimal("683"));
        payslip.setPfWages(new BigDecimal("15000"));
        payslip.setEpsWages(new BigDecimal("15000"));
        payslip.setEsiWages(new BigDecimal("21000"));
        payslip.setEdli(new BigDecimal("75"));
        payslip.setPaidDays(new BigDecimal("30"));
        payslip.setWorkingDays(30);
        return payslip;
    }

    private void stubExportRun(List<Payslip> payslips) {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run("DRAFT")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(payslips);
    }

    @Test
    void ecrExportContainsDerivedEpsSplitLine() {
        stubExportRun(List.of(exportPayslip("emp-1")));
        PayrollRunServiceImpl profiled = exportService(Map.of("emp-1", exportProfile(
                "emp-1", false, "100000000001", "MH/BAN/12345/0001", "310012345600001",
                "EMP001", "Asha Rao", "MH", "Pune")));

        // Uppercase format proves the branch is case-insensitive. EPS is derived
        // at wiring time: round(15000 x 8.33%) = 1250, employer net = 1800-1250 = 550.
        String ecr = profiled.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, "ECR");

        assertThat(ecr).isEqualTo(
                "100000000001#~#Asha Rao#~#30000#~#15000#~#15000#~#15000#~#1800#~#1250#~#550#~#75#~#0#~#\r\n");
    }

    @Test
    void ecrExportSkipsPfExemptEmployee() {
        stubExportRun(List.of(exportPayslip("emp-1"), exportPayslip("emp-2")));
        PayrollRunServiceImpl profiled = exportService(Map.of(
                "emp-1", exportProfile("emp-1", false, "100000000001", null, null, "EMP001", "Asha Rao", "MH", "Pune"),
                "emp-2", exportProfile("emp-2", true, "100000000002", null, null, "EMP002", "Exempt Emp", "MH", "Pune")));

        String ecr = profiled.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, "ecr");

        assertThat(ecr).isEqualTo(
                "100000000001#~#Asha Rao#~#30000#~#15000#~#15000#~#15000#~#1800#~#1250#~#550#~#75#~#0#~#\r\n");
        assertThat(ecr).doesNotContain("100000000002").doesNotContain("Exempt Emp");
    }

    @Test
    void esicExportHeaderAndRowSkipsZeroEsiWages() {
        Payslip uninsured = exportPayslip("emp-2");
        uninsured.setEsiWages(BigDecimal.ZERO);
        stubExportRun(List.of(exportPayslip("emp-1"), uninsured));
        PayrollRunServiceImpl profiled = exportService(Map.of(
                "emp-1", exportProfile("emp-1", false, null, null, "310012345600001", "EMP001", "Asha Rao", "MH", "Pune"),
                "emp-2", exportProfile("emp-2", false, null, null, "310012345600002", "EMP002", "No Esi", "MH", "Pune")));

        String csv = profiled.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, "ESI");

        assertThat(csv).isEqualTo(
                "esiNumber,employeeCode,employeeName,esiWages,esiEmployee,employerEsi,totalContribution\r\n"
                        + "310012345600001,EMP001,Asha Rao,21000.00,158.00,683.00,841.00\r\n");
        assertThat(csv).doesNotContain("310012345600002");
    }

    @Test
    void ptExportUsesStateThenWorkLocationAndSkipsUnpaidRows() {
        Payslip vikram = exportPayslip("emp-2");
        vikram.setGross(new BigDecimal("25000"));
        vikram.setProfessionalTax(BigDecimal.ZERO);
        Payslip unpaid = exportPayslip("emp-3");
        unpaid.setGross(BigDecimal.ZERO);
        unpaid.setProfessionalTax(BigDecimal.ZERO);
        stubExportRun(List.of(exportPayslip("emp-1"), vikram, unpaid));
        PayrollRunServiceImpl profiled = exportService(Map.of(
                // state present wins over workLocation.
                "emp-1", exportProfile("emp-1", false, null, null, null, "EMP001", "Asha Rao", "MH", "Pune"),
                // state blank -> workLocation string is the PT jurisdiction.
                "emp-2", exportProfile("emp-2", false, null, null, null, "EMP002", "Vikram Shah", null, "Bengaluru"),
                "emp-3", exportProfile("emp-3", false, null, null, null, "EMP003", "Unpaid Emp", "KA", "Mysuru")));

        String csv = profiled.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, "pt");

        // Sorted by state by the builder (Bengaluru before MH); run period is 2026-12.
        assertThat(csv).isEqualTo(
                "employeeCode,employeeName,state,gross,professionalTax,period\r\n"
                        + "EMP002,Vikram Shah,Bengaluru,25000.00,0.00,2026-12\r\n"
                        + "EMP001,Asha Rao,MH,30000.00,200.00,2026-12\r\n");
        assertThat(csv).doesNotContain("EMP003");
    }

    @Test
    void unknownNullAndCsvFormatsFallBackToPayslipCsvByteForByte() {
        stubExportRun(List.of(exportPayslip("emp-1")));
        String expected =
                "employeeId,basic,hra,allowances,variablePay,gross,pf,esi,tds,professionalTax,"
                        + "lwf,otherDeductions,totalDeductions,net,paymentStatus\n"
                        + "emp-1,30000,0,0,0,30000,1800,158,0,200,0,0,2158,27775.00,PENDING\n";

        assertThat(service.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, null)).isEqualTo(expected);
        assertThat(service.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, "")).isEqualTo(expected);
        assertThat(service.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, "csv")).isEqualTo(expected);
        assertThat(service.exportPayrollRun(TENANT, "hr@acme.test", RUN_ID, "bogus")).isEqualTo(expected);
    }

    @Test
    void markPaidEnqueuesPayrollRunPaidWebhook() {
        PayrollRun run = run("APPROVED");
        run.setPeriodMonth(10);
        run.setPeriodYear(2026);
        when(runRepository.lockByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        Payslip settled = payslip("emp-1", "100.00");
        settled.setPaymentStatus("PAID");
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(List.of(settled));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        List<String[]> captured = new ArrayList<>();
        WebhookOutboxPort port = (t, e, p) -> captured.add(new String[] {t, e, p});
        @SuppressWarnings("unchecked")
        ObjectProvider<WebhookOutboxPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(port);
        PayrollJournalService journalService = mock(PayrollJournalService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PayrollJournalService> journalProvider = mock(ObjectProvider.class);
        when(journalProvider.getIfAvailable()).thenReturn(journalService);
        @SuppressWarnings("unchecked")
        ObjectProvider<ContractorService> contractorProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<WorkflowTriggerPort> workflowProvider = mock(ObjectProvider.class);
        PayrollRunServiceImpl svc = new PayrollRunServiceImpl(runRepository, payslipRepository,
                mock(PayrollRunComputeAssembler.class), mock(PayrollArrearsAssembler.class), provider, null,
                journalProvider, contractorProvider, workflowProvider);

        svc.markPayrollRunPaid(TENANT, "hr@acme.test", RUN_ID);

        assertThat(captured).hasSize(1);
        assertThat(captured.get(0)[0]).isEqualTo(TENANT);
        assertThat(captured.get(0)[1]).isEqualTo("payroll.run.paid");
        assertThat(captured.get(0)[2]).contains("\"runId\":\"" + RUN_ID + "\"")
                .contains("\"periodMonth\":10").contains("\"status\":\"PAID\"");
        verify(journalService).generateJournalForRun(TENANT, "hr@acme.test", RUN_ID, false);
    }

    @Test
    void approveFiresPayrollRunApprovedWorkflowEvent() {
        PayrollRun run = run("PENDING_APPROVAL");
        run.setPeriodMonth(10);
        run.setPeriodYear(2026);
        run.setRunType("REGULAR");
        run.setPayGroupId("pg-1");
        when(runRepository.lockByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<WorkflowTriggerPort> workflowProvider = mock(ObjectProvider.class);
        when(workflowProvider.getIfAvailable()).thenReturn(workflowPort);
        PayrollRunServiceImpl svc = new PayrollRunServiceImpl(runRepository, payslipRepository,
                mock(PayrollRunComputeAssembler.class), mock(PayrollArrearsAssembler.class), null, null,
                null, null, workflowProvider);

        assertThat(svc.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID, "CFO").status()).isEqualTo("APPROVED");

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq(TENANT), eq("payroll.run.approved"), payload.capture());
        assertThat(payload.getValue())
                .contains("\"runId\":\"" + RUN_ID + "\"")
                .contains("\"periodMonth\":\"10\"")
                .contains("\"periodYear\":\"2026\"")
                .contains("\"runType\":\"REGULAR\"")
                .contains("\"payGroupId\":\"pg-1\"");
    }

    @Test
    void approveFiresNullPayGroupAsJsonNullInWorkflowPayload() {
        PayrollRun run = run("PENDING_APPROVAL");
        run.setPeriodMonth(10);
        run.setPeriodYear(2026);
        run.setPayGroupId(null);
        when(runRepository.lockByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<WorkflowTriggerPort> workflowProvider = mock(ObjectProvider.class);
        when(workflowProvider.getIfAvailable()).thenReturn(workflowPort);
        PayrollRunServiceImpl svc = new PayrollRunServiceImpl(runRepository, payslipRepository,
                mock(PayrollRunComputeAssembler.class), mock(PayrollArrearsAssembler.class), null, null,
                null, null, workflowProvider);

        svc.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID, "CFO");

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq(TENANT), eq("payroll.run.approved"), payload.capture());
        assertThat(payload.getValue()).contains("\"payGroupId\":null");
    }

    @Test
    void createFiresPayrollRunCreatedWorkflowEventAfterCompute() {
        when(ruleRepository.findByTenantIdOrderByEffectiveFromDescVersionDesc(TENANT))
                .thenReturn(List.of());
        when(ruleRepository.findFirstByTenantIdAndIsActiveTrueOrderByVersionDesc(TENANT))
                .thenReturn(Optional.empty());
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 12, 2026))
                .thenReturn(List.of());
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> {
            PayrollRun run = inv.getArgument(0);
            run.setId(RUN_ID);
            return run;
        });
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubNoWaveAaInputs();

        PayrollRunComputeAssembler assembler = new PayrollRunComputeAssembler(runRepository, payslipRepository,
                ruleRepository, structureRepository, taxProfileRepository, investmentProofRepository,
                loanRepository, installmentRepository, templateRepository, templateLineRepository,
                componentRepository, attendanceLopPort, null);
        PayrollArrearsAssembler arrearsAssembler = new PayrollArrearsAssembler(assembler, payslipRepository,
                runRepository, ruleRepository, null, attendanceLopPort);
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<WorkflowTriggerPort> workflowProvider = mock(ObjectProvider.class);
        when(workflowProvider.getIfAvailable()).thenReturn(workflowPort);
        PayrollRunServiceImpl svc = new PayrollRunServiceImpl(runRepository, payslipRepository,
                assembler, arrearsAssembler, null, null, null, null, workflowProvider);

        PayrollRunResponse response = svc.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));

        assertThat(response.employeeCount()).isEqualTo(1);
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq(TENANT), eq("payroll.run.created"), payload.capture());
        assertThat(payload.getValue())
                .contains("\"runId\":\"" + RUN_ID + "\"")
                .contains("\"periodMonth\":\"12\"")
                .contains("\"periodYear\":\"2026\"")
                .contains("\"runType\":\"REGULAR\"")
                .contains("\"payGroupId\":null")
                .contains("\"employeeCount\":1");
    }
}
