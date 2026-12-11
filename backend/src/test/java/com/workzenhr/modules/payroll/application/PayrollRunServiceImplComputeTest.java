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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** Compute tests split from PayrollRunServiceImplTest (mechanical file-size refactor; every test preserved verbatim). Shared fixtures live in PayrollRunServiceImplTestBase. */
class PayrollRunServiceImplComputeTest extends PayrollRunServiceImplTestBase {

    @Test
    void createWithoutPublishedRuleComputesFromVendorPreset() {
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

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));

        // Vendor preset (FY 2026-27): PF 12% of 50000 = 6000, PT 200 top slab,
        // TDS 0 after 87A rebate -> same oracle as the published-pack path.
        assertThat(response.computeStatus()).isEqualTo("COMPLETED");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
        assertThat(response.employeeCount()).isEqualTo(1);
    }

    @Test
    void createComputesPayslipsFromPublishedRuleAndStructures() {
        stubPublishedRule();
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

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));

        assertThat(response.status()).isEqualTo("DRAFT");
        assertThat(response.computeStatus()).isEqualTo("COMPLETED");
        assertThat(response.employeeCount()).isEqualTo(1);
        assertThat(response.totalGross()).isEqualByComparingTo("50000");
        // Engine on tenant pack: PF 12% of 50000 = 6000, PT top slab 200, TDS 0 (rebate), net 43800
        // (FY 2026-27 new-regime rebate wipes slab tax at this income).
        assertThat(response.totalDeductions()).isEqualByComparingTo("6200");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
    }

    @Test
    void createRefusesDuplicatePeriod() {
        // Wave R1: REGULAR duplicate guard over the period's run list.
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, 12, 2026))
                .thenReturn(List.of(run("DRAFT")));

        assertThatThrownBy(() -> service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("already exists");
                });
        verify(runRepository, never()).save(any());
    }

    @Test
    void recalculateRecomputesFromCurrentStructuresAndRule() {
        stubPublishedRule();
        PayrollRun existing = run("DRAFT");
        existing.setWorkingDays(22);
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(payslip("emp-1", "1.00")));
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubNoWaveAaInputs();

        PayrollRunResponse response = service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));

        assertThat(response.totalNet()).isEqualByComparingTo("43800");
        assertThat(response.employeeCount()).isEqualTo(1);
    }

    @Test
    void oldRegimeDeclarationReducesTdsAgainstNoDeclaration() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "150000")));
        when(taxProfileRepository.findByTenantIdAndFinancialYear(TENANT, "2026-27"))
                .thenReturn(List.of(profile("emp-1", "OLD", "{\"80C\":150000}")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        BigDecimal withDeclaration = captor.getValue().getTds();

        // Same employee, same month, no declaration -> strictly higher TDS.
        when(taxProfileRepository.findByTenantIdAndFinancialYear(TENANT, "2026-27"))
                .thenReturn(List.of(profile("emp-1", "OLD", "{}")));
        PayrollRun existing = run("DRAFT");
        existing.setWorkingDays(22);
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));
        verify(payslipRepository, times(2)).save(captor.capture());
        BigDecimal withoutDeclaration = captor.getValue().getTds();

        assertThat(withDeclaration).isNotNull();
        assertThat(withoutDeclaration).isGreaterThan(withDeclaration);
    }

    @Test
    void verifiedProofOverridesDeclaredFigureAndRaisesTds() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "150000")));
        when(taxProfileRepository.findByTenantIdAndFinancialYear(TENANT, "2026-27"))
                .thenReturn(List.of(profile("emp-1", "OLD", "{\"80C\":150000}")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        BigDecimal declaredOnly = captor.getValue().getTds();

        InvestmentProof verified = new InvestmentProof();
        verified.setTenantId(TENANT);
        verified.setEmployeeId("emp-1");
        verified.setFinancialYear("2026-27");
        verified.setSection("80C");
        verified.setAmount(new BigDecimal("50000"));
        verified.setStatus("VERIFIED");
        when(investmentProofRepository.findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                TENANT, "2026-27", "VERIFIED")).thenReturn(List.of(verified));

        PayrollRun existing = run("DRAFT");
        existing.setWorkingDays(22);
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));
        verify(payslipRepository, times(2)).save(captor.capture());
        BigDecimal effective = captor.getValue().getTds();

        assertThat(effective).isGreaterThan(declaredOnly);
    }

    @Test
    void ytdTrueUpChangesMarchTdsAgainstNoYtd() {
        stubCreateBaseline(3, 2027);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "150000")));

        Payslip prior = new Payslip();
        prior.setTenantId(TENANT);
        prior.setEmployeeId("emp-1");
        prior.setPayrollRunId("run-nov");
        prior.setGross(new BigDecimal("150000"));
        prior.setTds(new BigDecimal("1000"));
        prior.setProfessionalTax(new BigDecimal("200"));
        prior.setBasic(new BigDecimal("150000"));
        prior.setHra(BigDecimal.ZERO);
        PayrollRun novRun = new PayrollRun();
        novRun.setId("run-nov");
        novRun.setTenantId(TENANT);
        novRun.setPeriodMonth(11);
        novRun.setPeriodYear(2026);
        novRun.setStatus("PAID");
        when(runRepository.findByTenantIdAndStatusOrderByPeriodYearDescPeriodMonthDesc(
                TENANT, "PAID", PageRequest.of(0, 1000)))
                .thenReturn(new PageImpl<>(List.of(novRun)));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200))).thenReturn(new PageImpl<>(List.of(prior)));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(3, 2027, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        BigDecimal withYtd = captor.getValue().getTds();

        // Same March run without any YTD history: plain monthly TDS differs.
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                TENANT, "emp-1", PageRequest.of(0, 200))).thenReturn(new PageImpl<>(List.of()));
        PayrollRun existing = run("DRAFT");
        existing.setPeriodMonth(3);
        existing.setPeriodYear(2027);
        existing.setWorkingDays(22);
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));
        verify(payslipRepository, times(2)).save(captor.capture());
        BigDecimal withoutYtd = captor.getValue().getTds();

        assertThat(withYtd).isNotEqualByComparingTo(withoutYtd);
    }

    @Test
    void lopDaysReducePaidDaysAndGross() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));

        service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, Map.of("emp-1", new BigDecimal("2"))));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        assertThat(payslip.getLopDays()).isEqualByComparingTo("2");
        assertThat(payslip.getPaidDays()).isEqualByComparingTo(BigDecimal.valueOf(payslip.getWorkingDays() - 2));
        assertThat(payslip.getGross()).isLessThan(new BigDecimal("50000"));
    }

    @Test
    void loanInstallmentIsRecoveredWithinBudgetAndMarkedRecovered() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));

        EmployeeLoan loan = new EmployeeLoan();
        loan.setId("loan-1");
        loan.setTenantId(TENANT);
        loan.setEmployeeId("emp-1");
        loan.setStatus("APPROVED");
        loan.setPrincipal(new BigDecimal("60000"));
        loan.setOutstandingPrincipal(new BigDecimal("60000"));
        when(loanRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                TENANT, "APPROVED", PageRequest.of(0, 1000)))
                .thenReturn(new PageImpl<>(List.of(loan)));

        LoanInstallment due = new LoanInstallment();
        due.setTenantId(TENANT);
        due.setLoanId("loan-1");
        due.setPeriodMonth(12);
        due.setPeriodYear(2026);
        due.setPrincipalPortion(new BigDecimal("4500"));
        due.setInterestPortion(new BigDecimal("500"));
        due.setAmount(new BigDecimal("5000"));
        due.setStatus("PENDING");
        when(installmentRepository.findPendingDueOnOrBeforePeriod(
                TENANT, "PENDING", 2026, 12)).thenReturn(List.of(due));
        when(installmentRepository.countByTenantIdAndLoanIdAndStatus(TENANT, "loan-1", "PENDING"))
                .thenReturn(11L);
        when(installmentRepository.save(any(LoanInstallment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));

        // Baseline oracle was 43800; the 5000 installment drops net exactly by it.
        assertThat(response.totalNet()).isEqualByComparingTo("38800");
        assertThat(due.getStatus()).isEqualTo("RECOVERED");
        assertThat(due.getPayrollRunId()).isEqualTo(RUN_ID);
        assertThat(due.getRecoveredAt()).isNotNull();
        assertThat(loan.getOutstandingPrincipal()).isEqualByComparingTo("55500");
        assertThat(loan.getStatus()).isEqualTo("APPROVED");
    }

    @Test
    void loanInstallmentBeyondBudgetStaysPendingAndNetUntouched() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));

        EmployeeLoan loan = new EmployeeLoan();
        loan.setId("loan-1");
        loan.setTenantId(TENANT);
        loan.setEmployeeId("emp-1");
        loan.setStatus("APPROVED");
        loan.setPrincipal(new BigDecimal("600000"));
        loan.setOutstandingPrincipal(new BigDecimal("600000"));
        when(loanRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                TENANT, "APPROVED", PageRequest.of(0, 1000)))
                .thenReturn(new PageImpl<>(List.of(loan)));

        LoanInstallment huge = new LoanInstallment();
        huge.setTenantId(TENANT);
        huge.setLoanId("loan-1");
        huge.setPeriodMonth(12);
        huge.setPeriodYear(2026);
        huge.setPrincipalPortion(new BigDecimal("50000"));
        huge.setInterestPortion(new BigDecimal("5000"));
        huge.setAmount(new BigDecimal("55000"));
        huge.setStatus("PENDING");
        when(installmentRepository.findPendingDueOnOrBeforePeriod(
                TENANT, "PENDING", 2026, 12)).thenReturn(List.of(huge));

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));

        assertThat(response.totalNet()).isEqualByComparingTo("43800");
        assertThat(huge.getStatus()).isEqualTo("PENDING");
        ArgumentCaptor<LoanInstallment> installmentCaptor = ArgumentCaptor.forClass(LoanInstallment.class);
        verify(installmentRepository, never()).save(installmentCaptor.capture());
    }

    @Test
    void missedInstallmentIsRecoveredInLaterRunOldestPeriodFirst() {
        // Task 9 (C3): a PENDING installment the April budget could not cover must
        // be fetched again by the May run (period <= run period), oldest first.
        stubCreateBaseline(5, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));

        EmployeeLoan loan = new EmployeeLoan();
        loan.setId("loan-1");
        loan.setTenantId(TENANT);
        loan.setEmployeeId("emp-1");
        loan.setStatus("APPROVED");
        loan.setPrincipal(new BigDecimal("60000"));
        loan.setOutstandingPrincipal(new BigDecimal("60000"));
        when(loanRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                TENANT, "APPROVED", PageRequest.of(0, 1000)))
                .thenReturn(new PageImpl<>(List.of(loan)));

        LoanInstallment april = new LoanInstallment();
        april.setId("inst-apr");
        april.setTenantId(TENANT);
        april.setLoanId("loan-1");
        april.setPeriodMonth(4);
        april.setPeriodYear(2026);
        april.setPrincipalPortion(new BigDecimal("4500"));
        april.setInterestPortion(new BigDecimal("500"));
        april.setAmount(new BigDecimal("5000"));
        april.setStatus("PENDING");
        // Created AFTER the May row on purpose: period order must win over createdAt.
        april.setCreatedAt(LocalDateTime.of(2026, 5, 2, 9, 0));

        LoanInstallment may = new LoanInstallment();
        may.setId("inst-may");
        may.setTenantId(TENANT);
        may.setLoanId("loan-1");
        may.setPeriodMonth(5);
        may.setPeriodYear(2026);
        may.setPrincipalPortion(new BigDecimal("4500"));
        may.setInterestPortion(new BigDecimal("500"));
        may.setAmount(new BigDecimal("5000"));
        may.setStatus("PENDING");
        may.setCreatedAt(LocalDateTime.of(2026, 5, 1, 9, 0));

        // Stubbed (reversed) finder result: the assembler must re-order by period.
        when(installmentRepository.findPendingDueOnOrBeforePeriod(TENANT, "PENDING", 2026, 5))
                .thenReturn(List.of(may, april));
        when(installmentRepository.countByTenantIdAndLoanIdAndStatus(TENANT, "loan-1", "PENDING"))
                .thenReturn(10L);
        when(installmentRepository.save(any(LoanInstallment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));

        service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(5, 2026, false));

        verify(installmentRepository, times(1))
                .findPendingDueOnOrBeforePeriod(TENANT, "PENDING", 2026, 5);
        assertThat(april.getStatus()).isEqualTo("RECOVERED");
        assertThat(april.getPayrollRunId()).isEqualTo(RUN_ID);
        assertThat(may.getStatus()).isEqualTo("RECOVERED");
        assertThat(may.getPayrollRunId()).isEqualTo(RUN_ID);
        ArgumentCaptor<LoanInstallment> installmentCaptor = ArgumentCaptor.forClass(LoanInstallment.class);
        verify(installmentRepository, times(2)).save(installmentCaptor.capture());
        assertThat(installmentCaptor.getAllValues()).containsExactly(april, may);
        assertThat(loan.getOutstandingPrincipal()).isEqualByComparingTo("51000");

        ArgumentCaptor<Payslip> payslipCaptor = ArgumentCaptor.forClass(Payslip.class);
        verify(payslipRepository, times(1)).save(payslipCaptor.capture());
        assertThat(payslipCaptor.getValue().getOtherDeductions()).isEqualByComparingTo("10000");
    }

    @Test
    void recalculateRevertsPreviousLoanRecoveryBeforeRecomputing() {
        stubPublishedRule();
        PayrollRun existing = run("DRAFT");
        existing.setWorkingDays(22);
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(List.of());
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubNoWaveAaInputs();

        EmployeeLoan loan = new EmployeeLoan();
        loan.setId("loan-1");
        loan.setTenantId(TENANT);
        loan.setEmployeeId("emp-1");
        loan.setStatus("CLOSED");
        loan.setOutstandingPrincipal(BigDecimal.ZERO);
        when(installmentRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(recoveredInstallment()));
        when(loanRepository.findByTenantIdAndId(TENANT, "loan-1")).thenReturn(Optional.of(loan));
        when(installmentRepository.save(any(LoanInstallment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));

        service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));

        ArgumentCaptor<LoanInstallment> installmentCaptor = ArgumentCaptor.forClass(LoanInstallment.class);
        verify(installmentRepository, times(1)).save(installmentCaptor.capture());
        assertThat(installmentCaptor.getValue().getStatus()).isEqualTo("PENDING");
        assertThat(installmentCaptor.getValue().getPayrollRunId()).isNull();
        assertThat(loan.getOutstandingPrincipal()).isEqualByComparingTo("4500");
        assertThat(loan.getStatus()).isEqualTo("APPROVED");
    }

    @Test
    void defaultTemplateComponentsDriveCompute() {
        stubCreateBaseline(12, 2026);
        // Structure only supplies the percent bases: basic 50000.
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubDefaultTemplate(List.of(
                templateLine("comp-BASIC", "PERCENT_OF_BASIC", "100", 10),
                templateLine("comp-HRA", "PERCENT_OF_BASIC", "40", 20),
                templateLine("comp-OTHER_ALLOWANCES", "FIXED", "5000", 30),
                templateLine("comp-CANTEEN", "FIXED", "1000", 40)),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("HRA", "EARNING", false, true, false, "PERCENT_OF_BASIC"),
                component("OTHER_ALLOWANCES", "EARNING", false, true, true, "FIXED"),
                component("CANTEEN", "DEDUCTION", false, false, false, "FIXED"));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        // BASIC 100% of structure basic = 50000, HRA 40% = 20000, other 5000.
        assertThat(payslip.getBasic()).isEqualByComparingTo("50000");
        assertThat(payslip.getHra()).isEqualByComparingTo("20000");
        assertThat(payslip.getAllowances()).isEqualByComparingTo("5000");
        assertThat(payslip.getGross()).isEqualByComparingTo("75000");
        // PF 12% of the BASIC component only (inPfWage), canteen deduction
        // 1000 flows through otherDeductions, PT top slab 200, TDS 0 (rebate).
        assertThat(payslip.getPfEmployee()).isEqualByComparingTo("6000");
        assertThat(payslip.getOtherDeductions()).isEqualByComparingTo("1000");
        assertThat(payslip.getNet()).isEqualByComparingTo("67800");
        assertThat(response.totalNet()).isEqualByComparingTo("67800");
    }

    @Test
    void pfExemptEmployeeHasNoPfDeductedFromEmployeeRecordFlag() {
        PayrollRunServiceImpl exemptService = new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> Map.of("emp-1",
                        new EmployeePayrollProfilePort.EmployeePayrollProfile("emp-1", true, true)));
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubDefaultTemplate(List.of());
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        exemptService.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());

        assertThat(captor.getValue().getPfEmployee()).isEqualByComparingTo("0");
    }

    @Test
    void nonExemptEmployeeStillPaysPfWhenFlagFalse() {
        PayrollRunServiceImpl profiledService = new PayrollRunServiceImpl(
                runRepository, payslipRepository, ruleRepository, structureRepository,
                taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                templateRepository, templateLineRepository, componentRepository, attendanceLopPort,
                (tenantId, employeeIds) -> Map.of("emp-1",
                        new EmployeePayrollProfilePort.EmployeePayrollProfile("emp-1", false, true)));
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubDefaultTemplate(List.of());
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        profiledService.createPayrollRun(TENANT, "acme@test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());

        assertThat(captor.getValue().getPfEmployee()).isGreaterThan(java.math.BigDecimal.ZERO);
    }

    @Test
    void emptyDefaultTemplateFallsBackToLegacyBuckets() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubDefaultTemplate(List.of());

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));

        // Legacy oracle unchanged: basic 50000 -> net 43800.
        assertThat(response.totalGross()).isEqualByComparingTo("50000");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
    }

    @Test
    void templateLineWithMissingComponentFailsComputeLoudly() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubDefaultTemplate(List.of(templateLine("comp-GONE", "FIXED", "1000", 10)));

        assertThatThrownBy(() -> service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("missing or deleted component");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void employeeTemplateOverridesTenantDefaultAndSnapshotIsPersisted() {
        stubCreateBaseline(12, 2026);
        SalaryStructure linked = structure("emp-1", "50000");
        linked.setTemplateId("tpl-exec");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(linked));
        stubDefaultTemplate(List.of(
                templateLine("comp-BASIC", "PERCENT_OF_BASIC", "100", 10),
                templateLine("comp-HRA", "PERCENT_OF_BASIC", "10", 20)),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("HRA", "EARNING", false, true, false, "FIXED"));
        stubTemplate("tpl-exec", List.of(
                templateLine("comp-BASIC", "PERCENT_OF_BASIC", "100", 10),
                templateLine("comp-HRA", "PERCENT_OF_BASIC", "40", 20),
                templateLine("comp-OTHER_ALLOWANCES", "FIXED", "5000", 30)),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("HRA", "EARNING", false, true, false, "FIXED"),
                component("OTHER_ALLOWANCES", "EARNING", false, true, true, "FIXED"));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        assertThat(payslip.getHra()).isEqualByComparingTo("20000");
        assertThat(payslip.getGross()).isEqualByComparingTo("75000");
        assertThat(payslip.getTemplateId()).isEqualTo("tpl-exec");
        assertThat(payslip.getCalculationSnapshot())
                .contains("\"key\":\"HRA\"").contains("20000");
    }

    @Test
    void missingEmployeeTemplateFailsComputeLoudly() {
        stubCreateBaseline(12, 2026);
        SalaryStructure linked = structure("emp-1", "50000");
        linked.setTemplateId("tpl-gone");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(linked));

        assertThatThrownBy(() -> service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("missing or deleted template");
                });
        verify(payslipRepository, never()).save(any(Payslip.class));
    }

    @Test
    void percentOfCtcAndBalanceOfCtcEvaluateFromExplicitCtc() {
        stubCreateBaseline(12, 2026);
        SalaryStructure withCtc = structure("emp-1", "50000");
        withCtc.setCtcMonthly(new BigDecimal("75000"));
        withCtc.setTemplateId("tpl-ctc");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(withCtc));
        stubTemplate("tpl-ctc", List.of(
                templateLine("comp-BASIC", "FIXED", "50000", 10),
                templateLine("comp-HRA", "PERCENT_OF_CTC", "20", 20),
                templateLine("comp-OTHER_ALLOWANCES", "BALANCE_OF_CTC", "0", 30)),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("HRA", "EARNING", false, true, false, "FIXED"),
                component("OTHER_ALLOWANCES", "EARNING", false, true, true, "FIXED"));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        assertThat(payslip.getHra()).isEqualByComparingTo("15000");
        assertThat(payslip.getAllowances()).isEqualByComparingTo("10000");
        assertThat(payslip.getGross()).isEqualByComparingTo("75000");
    }

    @Test
    void formulaLineDrivesComponentAndBadFormulaFailsCompute() {
        stubCreateBaseline(12, 2026);
        SalaryStructure linked = structure("emp-1", "50000");
        linked.setTemplateId("tpl-formula");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(linked));
        TemplateComponent formulaLine = templateLine("comp-HRA", "FORMULA", "0", 20);
        formulaLine.setFormula("MIN(BASIC*0.4, 15000)");
        stubTemplate("tpl-formula", List.of(
                templateLine("comp-BASIC", "FIXED", "50000", 10), formulaLine),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("HRA", "EARNING", false, true, false, "FIXED"));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getHra()).isEqualByComparingTo("15000");

        formulaLine.setFormula("BASIC+UNKNOWN_VAR");
        PayrollRun existing = run("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        assertThatThrownBy(() -> service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("formula");
                });
    }

    @Test
    void seniorCitizenProfileLowersOldRegimeTds() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "150000")));
        EmployeeTaxProfile senior = profile("emp-1", "OLD", "{}");
        senior.setIsSeniorSelf(true);
        when(taxProfileRepository.findByTenantIdAndFinancialYear(TENANT, "2026-27"))
                .thenReturn(List.of(senior));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test", new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        BigDecimal seniorTds = captor.getValue().getTds();

        when(taxProfileRepository.findByTenantIdAndFinancialYear(TENANT, "2026-27"))
                .thenReturn(List.of(profile("emp-1", "OLD", "{}")));
        PayrollRun existing = run("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(existing));
        service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false));
        verify(payslipRepository, times(2)).save(captor.capture());
        BigDecimal nonSeniorTds = captor.getValue().getTds();

        assertThat(seniorTds).isLessThan(nonSeniorTds);
    }

    @Test
    void fixed26DivisorPaysFullMonthInFull() {
        stubCreateBaseline(12, 2026);
        PayrollRule divisorRule = new PayrollRule();
        divisorRule.setTenantId(TENANT);
        divisorRule.setVersion(4);
        divisorRule.setName("Divisor pack");
        divisorRule.setConfig("{\"processing\":{\"lopDivisorMode\":\"FIXED_26\"}}");
        divisorRule.setEffectiveFrom(LocalDate.parse("2026-04-01"));
        divisorRule.setIsActive(true);
        when(ruleRepository.findByTenantIdOrderByEffectiveFromDescVersionDesc(TENANT))
                .thenReturn(List.of(divisorRule));
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        assertThat(response.workingDays()).isEqualTo(26);
        assertThat(response.totalGross()).isEqualByComparingTo("50000");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
    }

    @Test
    void attendanceFeedFillsLopWhenManualAbsentAndManualWinsWhenPresent() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000"), structure("emp-2", "50000")));
        when(attendanceLopPort.lopDaysByEmployee(TENANT, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(Map.of("emp-1", new BigDecimal("3"), "emp-2", new BigDecimal("5")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, Map.of("emp-2", new BigDecimal("1"))));
        verify(payslipRepository, times(2)).save(captor.capture());
        List<Payslip> slips = captor.getAllValues();

        assertThat(slips.get(0).getEmployeeId()).isEqualTo("emp-1");
        assertThat(slips.get(0).getLopDays()).isEqualByComparingTo("3");
        assertThat(slips.get(1).getLopDays()).isEqualByComparingTo("1");
    }

    @Test
    void fractionalAttendanceLopAndPerEmployeeDivisorOverride() {
        stubCreateBaseline(12, 2026);
        SalaryStructure withDivisor = structure("emp-1", "50000");
        withDivisor.setDivisorWorkingDays(26);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(withDivisor));
        // Attendance feed: 2 absent + 1 half day = 2.5 LOP (Wave AD adapter
        // arithmetic; here the port value is stubbed).
        when(attendanceLopPort.lopDaysByEmployee(TENANT, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(Map.of("emp-1", new BigDecimal("2.5")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        assertThat(payslip.getWorkingDays()).isEqualTo(26);
        assertThat(payslip.getLopDays()).isEqualByComparingTo("2.5");
        assertThat(payslip.getPaidDays()).isEqualByComparingTo("23.5");
        assertThat(payslip.getGross()).isLessThan(new BigDecimal("50000"));
    }

    @Test
    void fractionalManualLopIsAcceptedAndProrates() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false, Map.of("emp-1", new BigDecimal("1.5"))));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        assertThat(payslip.getLopDays()).isEqualByComparingTo("1.5");
        assertThat(payslip.getGross()).isLessThan(new BigDecimal("50000"));
    }

    @Test
    void laterEffectiveDefaultTemplateIsIgnoredForEarlierPeriod() {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        stubDefaultTemplate(List.of(
                templateLine("comp-BASIC", "PERCENT_OF_BASIC", "100", 10),
                templateLine("comp-HRA", "PERCENT_OF_BASIC", "40", 20)),
                component("BASIC", "EARNING", true, true, true, "FIXED"),
                component("HRA", "EARNING", false, true, false, "FIXED"));
        // The stubbed default template only applies from 2027-01-01; the
        // Dec 2026 run must therefore use the legacy buckets (43800 oracle)
        // and carry no template id.
        SalaryTemplate template = templateRepository
                .findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "tpl-1").orElseThrow();
        template.setEffectiveFrom(LocalDate.parse("2027-01-01"));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        assertThat(payslip.getTemplateId()).isNull();
        assertThat(payslip.getGross()).isEqualByComparingTo("50000");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
    }

    @Test
    void componentReferenceFormulaEvaluatesEarlierLine() {
        stubCreateBaseline(12, 2026);
        SalaryStructure linked = structure("emp-1", "50000");
        linked.setTemplateId("tpl-ref");
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(linked));
        TemplateComponent refLine = templateLine("comp-HRA", "FORMULA", "0", 20);
        refLine.setFormula("BASIC_COMP*0.4");
        stubTemplate("tpl-ref", List.of(
                templateLine("comp-BASIC_COMP", "FIXED", "50000", 10), refLine),
                component("BASIC_COMP", "EARNING", true, true, true, "FIXED"),
                component("HRA", "EARNING", false, true, false, "FIXED"));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());

        // Earlier BASIC_COMP line (50000) * 0.4 = 20000 HRA.
        assertThat(captor.getValue().getHra()).isEqualByComparingTo("20000");
        assertThat(captor.getValue().getGross()).isEqualByComparingTo("70000");
    }

    @Test
    void attendanceFeedFailureFailsClosedWhenFlagEnabled() throws Exception {
        stubCreateBaseline(12, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        when(attendanceLopPort.lopDaysByEmployee(anyString(), any(), any()))
                .thenThrow(new RuntimeException("feed down"));
        java.lang.reflect.Field f = PayrollRunServiceImpl.class.getDeclaredField("attendanceFeedFailClosed");
        f.setAccessible(true);
        f.setBoolean(service, true);
        try {
            assertThatThrownBy(() -> service.createPayrollRun(TENANT, "hr@acme.test",
                    new PayrollRunCreateRequest(12, 2026, false)))
                    .isInstanceOfSatisfying(BusinessException.class, error -> {
                        assertThat(error.status()).isEqualTo(400);
                        assertThat(error.getMessage()).contains("Attendance LOP feed unavailable");
                    });
        } finally {
            f.setBoolean(service, false);
        }
    }

    // --- Wiring W1: period-aware PF wage ceiling in normalizedConfig ---

    private void stubNoPublishedRule() {
        when(ruleRepository.findByTenantIdOrderByEffectiveFromDescVersionDesc(TENANT))
                .thenReturn(List.of());
        when(ruleRepository.findFirstByTenantIdAndIsActiveTrueOrderByVersionDesc(TENANT))
                .thenReturn(Optional.empty());
    }

    @Test
    void noPackSep2026RunUses15000Ceiling() {
        stubNoPublishedRule();
        stubCreateBaseline(9, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(9, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        // Period starting 1 Sep 2026 predates the 1 Oct 2026 revision: the
        // vendor preset ceiling is still 15000, so EPS wages cap there and
        // EDLI = 0.5% of 15000 = 75. Employee PF is on uncapped pfWages (12% of
        // 50000 = 6000) either way, so the 43800 net oracle is unchanged.
        assertThat(payslip.getEpsWages()).isEqualByComparingTo("15000");
        assertThat(payslip.getEdli()).isEqualByComparingTo("75");
        assertThat(payslip.getPfEmployee()).isEqualByComparingTo("6000");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
    }

    @Test
    void noPackOct2026RunUses25000Ceiling() {
        stubNoPublishedRule();
        stubCreateBaseline(10, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        // Period starting 1 Oct 2026 is the first under the revised ceiling:
        // EPS wages cap at 25000 and EDLI = 0.5% of 25000 = 125. The ceiling is
        // employer-side only (EPS/EDLI), so employee PF and net are unchanged
        // (43800 oracle still holds for the Dec-2026 basic-50000 case too).
        assertThat(payslip.getEpsWages()).isEqualByComparingTo("25000");
        assertThat(payslip.getEdli()).isEqualByComparingTo("125");
        assertThat(payslip.getPfEmployee()).isEqualByComparingTo("6000");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
    }

    @Test
    void explicitTenantPackCeilingStillWinsInOct2026() {
        // Published pack pins wageCeilingMonthly=15000 explicitly: the
        // period-aware default (25000 from Oct 2026) must NOT override it.
        stubPublishedRule();
        stubCreateBaseline(10, 2026);
        when(structureRepository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(TENANT))
                .thenReturn(List.of(structure("emp-1", "50000")));
        ArgumentCaptor<Payslip> captor = ArgumentCaptor.forClass(Payslip.class);

        PayrollRunResponse response = service.createPayrollRun(TENANT, "hr@acme.test",
                new PayrollRunCreateRequest(10, 2026, false));
        verify(payslipRepository, times(1)).save(captor.capture());
        Payslip payslip = captor.getValue();

        assertThat(payslip.getEpsWages()).isEqualByComparingTo("15000");
        assertThat(payslip.getEdli()).isEqualByComparingTo("75");
        assertThat(response.totalNet()).isEqualByComparingTo("43800");
    }
}
