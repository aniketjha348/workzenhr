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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Unit tests for the payroll run state machine and payment recording.
 * Computation follows the Zoho model: vendor FY presets ship as data
 * (PF/ESI/TDS), a tenant pack overlays them when published, and no pack
 * simply means the preset as-is — never a refusal.
 */
abstract class PayrollRunServiceImplTestBase {


    static final String TENANT = "tenant-a";
    static final String RUN_ID = "run-1";

    final PayrollRunRepository runRepository = mock(PayrollRunRepository.class);
    final PayslipRepository payslipRepository = mock(PayslipRepository.class);
    final PayrollRuleRepository ruleRepository = mock(PayrollRuleRepository.class);
    final SalaryStructureRepository structureRepository = mock(SalaryStructureRepository.class);
    final EmployeeTaxProfileRepository taxProfileRepository = mock(EmployeeTaxProfileRepository.class);
    final InvestmentProofRepository investmentProofRepository = mock(InvestmentProofRepository.class);
    final EmployeeLoanRepository loanRepository = mock(EmployeeLoanRepository.class);
    final LoanInstallmentRepository installmentRepository = mock(LoanInstallmentRepository.class);
    final SalaryTemplateRepository templateRepository = mock(SalaryTemplateRepository.class);
    final TemplateComponentRepository templateLineRepository = mock(TemplateComponentRepository.class);
    final SalaryComponentRepository componentRepository = mock(SalaryComponentRepository.class);
    final AttendanceLopPort attendanceLopPort = mock(AttendanceLopPort.class);
    final PayrollRunServiceImpl service =
            new PayrollRunServiceImpl(runRepository, payslipRepository, ruleRepository, structureRepository,
                    taxProfileRepository, investmentProofRepository, loanRepository, installmentRepository,
                    templateRepository, templateLineRepository, componentRepository, attendanceLopPort);

    /** No tax profiles, no loans, no prior paid runs: the legacy baseline. */
    void stubNoWaveAaInputs() {
        when(taxProfileRepository.findByTenantIdAndFinancialYear(anyString(), anyString()))
                .thenReturn(List.of());
        when(investmentProofRepository.findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                anyString(), anyString(), anyString())).thenReturn(List.of());
        when(runRepository.findByTenantIdAndStatusOrderByPeriodYearDescPeriodMonthDesc(
                anyString(), anyString(), any())).thenReturn(new PageImpl<>(List.of()));
        when(payslipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                anyString(), anyString(), any())).thenReturn(new PageImpl<>(List.of()));
        when(loanRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                anyString(), anyString(), any())).thenReturn(new PageImpl<>(List.of()));
        when(installmentRepository.findByTenantIdAndStatusAndPeriodYearAndPeriodMonth(
                anyString(), anyString(), any(), any())).thenReturn(List.of());
        when(installmentRepository.findByTenantIdAndPayrollRunId(anyString(), anyString()))
                .thenReturn(List.of());
        // No default template: legacy four-bucket compute (the baseline).
        when(templateRepository.findFirstByTenantIdAndIsDefaultTrueAndDeletedAtIsNull(anyString()))
                .thenReturn(Optional.empty());
        when(attendanceLopPort.lopDaysByEmployee(anyString(), any(), any())).thenReturn(Map.of());
        when(templateRepository.findByTenantIdAndIdAndDeletedAtIsNull(anyString(), anyString()))
                .thenReturn(Optional.empty());
    }

    /** Tenant-published rule pack: published config JSON, effective before the period. */
    PayrollRule publishedRule() {
        PayrollRule rule = new PayrollRule();
        rule.setTenantId(TENANT);
        rule.setVersion(3);
        rule.setName("Tenant pack v3");
        rule.setConfig("{\"pf\":{\"enabled\":true,\"employeeRate\":0.12,\"employerRate\":0.12,"
                + "\"wageCeilingMonthly\":15000},"
                + "\"professionalTax\":{\"enabled\":true,\"slabs\":["
                + "{\"upToGrossMonthly\":12000,\"amount\":0},"
                + "{\"upToGrossMonthly\":15000,\"amount\":150},"
                + "{\"upToGrossMonthly\":999999999,\"amount\":200}]}}");
        rule.setEffectiveFrom(LocalDate.parse("2026-04-01"));
        rule.setIsActive(true);
        return rule;
    }

    void stubPublishedRule() {
        when(ruleRepository.findByTenantIdOrderByEffectiveFromDescVersionDesc(TENANT))
                .thenReturn(List.of(publishedRule()));
    }

    SalaryStructure structure(String employeeId, String basic) {
        SalaryStructure structure = new SalaryStructure();
        structure.setTenantId(TENANT);
        structure.setEmployeeId(employeeId);
        structure.setBasicMonthly(new BigDecimal(basic));
        structure.setHraMonthly(BigDecimal.ZERO);
        structure.setOtherAllowancesMonthly(BigDecimal.ZERO);
        structure.setVariablePayMonthly(BigDecimal.ZERO);
        structure.setEffectiveFrom(LocalDate.parse("2026-01-01"));
        return structure;
    }

    /** Baseline structure for Wave AA tests: high basic so TDS is positive. */
    void stubCreateBaseline(int month, int year) {
        // Wave R1: the REGULAR duplicate guard reads the period's run list.
        when(runRepository.findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(TENANT, month, year))
                .thenReturn(List.of());
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> {
            PayrollRun run = inv.getArgument(0);
            run.setId(RUN_ID);
            return run;
        });
        when(payslipRepository.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));
        stubNoWaveAaInputs();
    }

    EmployeeTaxProfile profile(String employeeId, String regime, String declarations) {
        EmployeeTaxProfile profile = new EmployeeTaxProfile();
        profile.setTenantId(TENANT);
        profile.setEmployeeId(employeeId);
        profile.setFinancialYear("2026-27");
        profile.setRegime(regime);
        profile.setDeclarations(declarations);
        return profile;
    }

    SalaryComponent component(String key, String category, boolean inPfWage, boolean inEsiWage,
                                        boolean inBonusWage, String defaultKind) {
        SalaryComponent component = new SalaryComponent();
        component.setId("comp-" + key);
        component.setTenantId(TENANT);
        component.setKey(key);
        component.setName(key);
        component.setCategory(category);
        component.setIsTaxable(true);
        component.setInPfWage(inPfWage);
        component.setInEsiWage(inEsiWage);
        component.setInBonusWage(inBonusWage);
        component.setDefaultKind(defaultKind);
        return component;
    }

    TemplateComponent templateLine(String componentId, String kind, String value, int sortOrder) {
        TemplateComponent line = new TemplateComponent();
        line.setTenantId(TENANT);
        line.setTemplateId("tpl-1");
        line.setComponentId(componentId);
        line.setKind(kind);
        line.setValue(new BigDecimal(value));
        line.setSortOrder(sortOrder);
        return line;
    }

    void stubDefaultTemplate(List<TemplateComponent> lines, SalaryComponent... components) {
        SalaryTemplate template = new SalaryTemplate();
        template.setId("tpl-1");
        template.setTenantId(TENANT);
        template.setName("Default");
        template.setIsDefault(true);
        when(templateRepository.findFirstByTenantIdAndIsDefaultTrueAndDeletedAtIsNull(TENANT))
                .thenReturn(Optional.of(template));
        // Wave AC: templateLinesFor re-loads by id, so the by-id read must
        // return the same template (the any-stub in stubNoWaveAaInputs is
        // overridden by this specific one).
        when(templateRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, template.getId()))
                .thenReturn(Optional.of(template));
        when(templateLineRepository.findByTenantIdAndTemplateIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, "tpl-1")).thenReturn(lines);
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of(components));
    }

    void stubTemplate(String templateId, List<TemplateComponent> lines, SalaryComponent... components) {
        SalaryTemplate template = new SalaryTemplate();
        template.setId(templateId);
        template.setTenantId(TENANT);
        template.setName(templateId);
        when(templateRepository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, templateId))
                .thenReturn(Optional.of(template));
        when(templateLineRepository.findByTenantIdAndTemplateIdAndDeletedAtIsNullOrderBySortOrderAsc(
                TENANT, templateId)).thenReturn(lines);
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of(components));
    }

    static LoanInstallment recoveredInstallment() {
        LoanInstallment installment = new LoanInstallment();
        installment.setTenantId(TENANT);
        installment.setLoanId("loan-1");
        installment.setPeriodMonth(12);
        installment.setPeriodYear(2026);
        installment.setPrincipalPortion(new BigDecimal("4500"));
        installment.setInterestPortion(new BigDecimal("500"));
        installment.setAmount(new BigDecimal("5000"));
        installment.setStatus("RECOVERED");
        installment.setPayrollRunId(RUN_ID);
        return installment;
    }

    static PayrollRun run(String status) {
        PayrollRun run = new PayrollRun();
        run.setId(RUN_ID);
        run.setTenantId(TENANT);
        run.setPeriodMonth(12);
        run.setPeriodYear(2026);
        run.setStatus(status);
        return run;
    }

    static Payslip payslip(String employeeId, String net) {
        Payslip payslip = new Payslip();
        payslip.setId("ps-" + employeeId);
        payslip.setTenantId(TENANT);
        payslip.setPayrollRunId(RUN_ID);
        payslip.setEmployeeId(employeeId);
        payslip.setNet(new BigDecimal(net));
        payslip.setPaymentStatus("PENDING");
        return payslip;
    }
}
