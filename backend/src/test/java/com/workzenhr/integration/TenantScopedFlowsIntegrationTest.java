package com.workzenhr.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.approvals.application.ApprovalChainService;
import com.workzenhr.modules.approvals.application.ApprovalContext;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.application.StartChainInput;
import com.workzenhr.modules.approvals.application.StartChainResult;
import com.workzenhr.modules.payroll.application.EmployeeLoanResponse;
import com.workzenhr.modules.payroll.application.LoanCreateRequest;
import com.workzenhr.modules.payroll.application.LoanService;
import com.workzenhr.modules.payroll.application.PayrollRunCreateRequest;
import com.workzenhr.modules.payroll.application.PayrollRunService;
import com.workzenhr.modules.payroll.application.SalaryComponentCreateRequest;
import com.workzenhr.modules.payroll.application.SalaryComponentResponse;
import com.workzenhr.modules.payroll.application.SalaryComponentService;
import com.workzenhr.modules.payroll.application.TdsChallanCreateRequest;
import com.workzenhr.modules.payroll.application.TdsChallanService;
import com.workzenhr.modules.payroll.application.TdsReturnResponse;
import com.workzenhr.modules.payroll.application.TdsReturnService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Full-context integration test: Flyway-migrated PostgreSQL, real repositories,
 * real transactions. Covers the Wave G payroll/approvals services end to end and
 * proves that tenant B cannot read or transition tenant A's rows.
 *
 * <p>Opt-in, because it needs a disposable database (same contract as
 * {@code SchemaMigrationVerificationTest}):
 *
 * <pre>{@code
 * docker run -d --rm --name workzenhr-it-db \
 *   -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5547:5432 postgres:16-alpine
 *
 * export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr
 * export WORKZENHR_VERIFY_DB_USERNAME=postgres
 * export WORKZENHR_VERIFY_DB_PASSWORD=verify
 * JAVA_HOME=<jdk-25> ./mvnw test -Dtest=TenantScopedFlowsIntegrationTest
 * }</pre>
 *
 * <p>Skipped without {@code WORKZENHR_VERIFY_DB_URL}, so the default suite stays
 * DB-free.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class TenantScopedFlowsIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LoanService loanService;
    @Autowired private TdsChallanService tdsChallanService;
    @Autowired private TdsReturnService tdsReturnService;
    @Autowired private SalaryComponentService salaryComponentService;
    @Autowired private PayrollRunService payrollRunService;
    @Autowired private ApprovalChainService approvalChainService;

    @BeforeEach
    void cleanCurrentTestData() {
        // Wave AE: payroll_loans.employee_id now carries the V3 composite FK
        // (fk_payroll_loans_employee_tenant), so the loan test's employee must
        // really exist. Seed (tenant-a, emp-1) idempotently; department_id is
        // NULL because fk_employee_department_tenant only fires on non-null pairs.
        jdbc.update("insert into employee (id, tenant_id, first_name, last_name, employee_code,"
                + " employment_status, employment_type, country, joining_date, eps_eligible, pf_exempt)"
                + " values ('emp-1', 'tenant-a', 'Seed', 'Employee', 'EMP-1', 'ACTIVE', 'FULL_TIME',"
                + " 'IN', '2026-01-01', false, false)"
                + " on conflict (tenant_id, id) do nothing");
        jdbc.update("delete from payroll_loan_installments");
        jdbc.update("delete from payroll_loans");
        jdbc.update("delete from payroll_tds_challans");
        jdbc.update("delete from payroll_salary_components");
        jdbc.update("delete from payroll_payslips");
        jdbc.update("delete from payroll_runs");
        jdbc.update("delete from approval_step");
        jdbc.update("delete from approval_workflow");
    }

    // ---------------------------------------------------------------- loans

    @Test
    void loanApprovalPersistsRepaymentScheduleAndIsTenantScoped() {
        EmployeeLoanResponse created = loanService.createEmployeeLoan("tenant-a", "hr@acme.test", null,
                new LoanCreateRequest("emp-1", "LOAN", new BigDecimal("100000.00"),
                        new BigDecimal("8"), 10, null, LocalDate.parse("2026-01-01"), "medical"));
        assertThat(created.status()).isEqualTo("PENDING");
        assertThat(created.installmentCount()).isZero();

        EmployeeLoanResponse approved = loanService.approveEmployeeLoan(
                "tenant-a", "cfo@acme.test", created.id());

        assertThat(approved.status()).isEqualTo("APPROVED");
        assertThat(approved.installmentCount()).isEqualTo(10);
        assertThat(approved.pendingCount()).isEqualTo(10);
        assertThat(approved.emiAmount()).isCloseTo(new BigDecimal("10370.32"),
                org.assertj.core.data.Offset.offset(new BigDecimal("0.05")));

        Integer installments = jdbc.queryForObject(
                "select count(*) from payroll_loan_installments where loan_id = ?",
                Integer.class, created.id());
        assertThat(installments).isEqualTo(10);
        BigDecimal scheduledPrincipal = jdbc.queryForObject(
                "select coalesce(sum(principal_portion), 0) from payroll_loan_installments where loan_id = ?",
                BigDecimal.class, created.id());
        assertThat(scheduledPrincipal).isNotNull();

        // Tenant B never sees or transitions tenant A's loan.
        assertThatThrownBy(() -> loanService.getEmployeeLoan("tenant-b", created.id()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));
        assertThatThrownBy(() -> loanService.approveEmployeeLoan("tenant-b", "cfo@b.test", created.id()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));

        String owner = jdbc.queryForObject(
                "select tenant_id from payroll_loans where id = ?", String.class, created.id());
        assertThat(owner).isEqualTo("tenant-a");
    }

    // ---------------------------------------------------------------- TDS

    @Test
    void tdsReturnReconcilesChallansPerTenant() {
        tdsChallanService.createTdsChallan("tenant-a", "payroll@acme.test",
                new TdsChallanCreateRequest("2026-27", 1, "192", "CIN-001", "0001234", "BIN001",
                        LocalDate.parse("2026-06-05"), new BigDecimal("12000.00"),
                        BigDecimal.ZERO, BigDecimal.ZERO, null, "Q1 deposit"));

        TdsReturnResponse tenantA = tdsReturnService.getTdsReturn("tenant-a", "2026-27", 1, "json");
        assertThat(tenantA.totalTds()).isEqualByComparingTo("0");
        assertThat(tenantA.totalDeposited()).isEqualByComparingTo("12000.00");
        assertThat(tenantA.difference()).isEqualByComparingTo("-12000.00");

        TdsReturnResponse tenantB = tdsReturnService.getTdsReturn("tenant-b", "2026-27", 1, "json");
        assertThat(tenantB.totalDeposited()).isEqualByComparingTo("0");
        assertThat(tenantB.difference()).isEqualByComparingTo("0");
        assertThat(tenantB.quarter()).isEqualTo(1);
    }

    @Test
    void duplicateChallanSerialIsRejectedWithinTheSameTenantOnly() {
        TdsChallanCreateRequest request = new TdsChallanCreateRequest("2026-27", 1, "192",
                "CIN-002", null, null, LocalDate.parse("2026-06-05"),
                new BigDecimal("5000.00"), BigDecimal.ZERO, BigDecimal.ZERO, null, null);
        tdsChallanService.createTdsChallan("tenant-a", "payroll@acme.test", request);

        assertThatThrownBy(() -> tdsChallanService.createTdsChallan("tenant-a", "payroll@acme.test", request))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));

        assertThat(tdsChallanService.createTdsChallan("tenant-b", "payroll@b.test", request).id())
                .isNotBlank();
    }

    // ---------------------------------------------------------------- components

    @Test
    void salaryComponentKeysAreUniquePerTenant() {
        SalaryComponentResponse component = salaryComponentService.createSalaryComponentForActor(
                "tenant-a", "hr@acme.test", new SalaryComponentCreateRequest(
                        "BASIC", "Basic", "EARNING", true, true, true, true, "FIXED", 1, null, null));

        assertThat(component.key()).isEqualTo("BASIC");
        assertThatThrownBy(() -> salaryComponentService.createSalaryComponentForActor(
                "tenant-a", "hr@acme.test", new SalaryComponentCreateRequest(
                        "basic", "Basic duplicate", "EARNING", true, true, true, true, "FIXED", 2, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));

        assertThat(salaryComponentService.createSalaryComponentForActor(
                "tenant-b", "hr@b.test", new SalaryComponentCreateRequest(
                        "BASIC", "Basic", "EARNING", true, true, true, true, "FIXED", 1, null, null)).id())
                .isNotEqualTo(component.id());
    }

    // ---------------------------------------------------------------- payroll runs

    @Test
    void payrollRunLifecyclePersistsAndRefusesForeignTenant() {
        jdbc.update("insert into payroll_runs (id, tenant_id, period_month, period_year, status)"
                + " values ('it-run-a', 'tenant-a', 12, 2026, 'DRAFT')");

        assertThat(payrollRunService.submitPayrollRun("tenant-a", "hr@acme.test", "it-run-a").status())
                .isEqualTo("PENDING_APPROVAL");
        assertThat(jdbc.queryForObject(
                "select status from payroll_runs where id = 'it-run-a'", String.class))
                .isEqualTo("PENDING_APPROVAL");
        assertThat(jdbc.queryForObject(
                "select processed_by from payroll_runs where id = 'it-run-a'", String.class))
                .isEqualTo("hr@acme.test");

        assertThatThrownBy(() -> payrollRunService.submitPayrollRun("tenant-b", "hr@b.test", "it-run-a"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(404));

        assertThat(payrollRunService.approvePayrollRun("tenant-a", "cfo@acme.test", "it-run-a").status())
                .isEqualTo("APPROVED");
        assertThat(payrollRunService.markPayrollRunPaid("tenant-a", "finance@acme.test", "it-run-a").status())
                .isEqualTo("PAID");
        assertThat(jdbc.queryForObject(
                "select paid_at from payroll_runs where id = 'it-run-a'", java.time.LocalDateTime.class))
                .isNotNull();

        assertThatThrownBy(() -> payrollRunService.cancelPayrollRun("tenant-a", "hr@acme.test", "it-run-a"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
    }

    @Test
    void payrollComputationRunsAgainstARealDatabase() {
        // Wave Y/Z replaced the old 501 compute gate: with no salary
        // structures the run computes an honestly empty draft (no fabricated
        // payslips) and persists it tenant-scoped.
        var created = payrollRunService.createPayrollRun("tenant-a", "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false));
        assertThat(created.status()).isEqualTo("DRAFT");
        assertThat(created.employeeCount()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from payroll_runs where tenant_id = 'tenant-a'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from payroll_payslips where tenant_id = 'tenant-a'",
                Integer.class)).isZero();

        // A second create for the same period is a loud conflict, not a duplicate.
        assertThatThrownBy(() -> payrollRunService.createPayrollRun("tenant-a", "hr@acme.test",
                new PayrollRunCreateRequest(12, 2026, false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
    }

    // ---------------------------------------------------------------- approvals

    @Test
    void approvalChainPersistsTenantScopedStepsAndSkipsUnresolvableApprovers() {
        jdbc.update("insert into approval_workflow (id, tenant_id, module, name, levels, is_active,"
                + " created_at, updated_at) values ('wf-it-a', 'tenant-a', 'LEAVE', 'Leave flow',"
                + " '[{\"order\":1,\"approverType\":\"ROLE\",\"approverRole\":\"HR_ADMIN\"}]', true,"
                + " now(), now())");

        StartChainResult started = approvalChainService.startApprovalChain(new StartChainInput(
                "tenant-a", ApprovalModule.LEAVE, "leave_request", "lr-it-1", "emp-1",
                new ApprovalContext(new BigDecimal("2"), "lt-annual", "dep-1", null)));

        assertThat(started.started()).isTrue();
        assertThat(started.steps()).hasSize(1);
        assertThat(started.steps().get(0).getStatus()).isEqualTo(
                com.workzenhr.modules.approvals.domain.ApprovalStepStatus.SKIPPED);
        assertThat(jdbc.queryForObject(
                "select count(*) from approval_step where tenant_id = 'tenant-a' and entity_id = 'lr-it-1'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from approval_step where tenant_id = 'tenant-b'", Integer.class)).isZero();

        StartChainResult otherTenant = approvalChainService.startApprovalChain(new StartChainInput(
                "tenant-b", ApprovalModule.LEAVE, "leave_request", "lr-it-1", "emp-9", null));
        assertThat(otherTenant.started()).isFalse();
        assertThat(otherTenant.steps()).isEmpty();
    }

    @Test
    void workflowLevelsAreParsedFromJsonAndValidatedBeforeStorage() {
        assertThat(approvalChainService.parseLevels(
                "[{\"order\":1,\"approverType\":\"MANAGER\",\"managerDepth\":2}]")).hasSize(1);
        assertThat(approvalChainService.parseLevels("not-json")).isEmpty();
        assertThat(approvalChainService.normalizeLevels(null).errors()).isNotEmpty();
    }
}
