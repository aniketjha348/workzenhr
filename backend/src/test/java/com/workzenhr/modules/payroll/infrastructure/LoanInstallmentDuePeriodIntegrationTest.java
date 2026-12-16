package com.workzenhr.modules.payroll.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.payroll.domain.LoanInstallment;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * JPQL due-period smoke test for {@link LoanInstallmentRepository}
 * {@code findPendingDueOnOrBeforePeriod} (Task 9, C3): a PENDING installment
 * a prior period's budget could not cover must be re-fetched by later runs.
 *
 * <p>Full-context opt-in test (same env contract as
 * {@code TenantScopedFlowsIntegrationTest} — there is no H2 dependency, so no
 * {@code @DataJpaTest} slice): seeds two tenants' loans/installments via
 * {@link JdbcTemplate} and asserts the JPQL finder returns exactly the
 * tenant-A installments due on or before the target period, oldest first.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class LoanInstallmentDuePeriodIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");

    private static final String SUFFIX = Long.toString(System.nanoTime(), 36);
    private static final String TENANT_A = "loanA" + SUFFIX;
    private static final String TENANT_B = "loanB" + SUFFIX;
    private static final String EMP_A = "loanEmpA-" + SUFFIX;
    private static final String EMP_B = "loanEmpB-" + SUFFIX;
    private static final String LOAN_A = "loan-it-a-" + SUFFIX;
    private static final String LOAN_B = "loan-it-b-" + SUFFIX;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LoanInstallmentRepository repository;

    @BeforeEach
    void seed() {
        tenant(TENANT_A, "loan-a-" + SUFFIX);
        tenant(TENANT_B, "loan-b-" + SUFFIX);
        employee(EMP_A, TENANT_A, "LOAN-A-" + SUFFIX);
        employee(EMP_B, TENANT_B, "LOAN-B-" + SUFFIX);
        loan(LOAN_A, TENANT_A, EMP_A);
        loan(LOAN_B, TENANT_B, EMP_B);

        // IN for target (2026, 2): PENDING due on or before 2026-02.
        installment(TENANT_A, LOAN_A, 2025, 11, "PENDING");
        installment(TENANT_A, LOAN_A, 2025, 12, "PENDING");
        installment(TENANT_A, LOAN_A, 2026, 1, "PENDING");
        installment(TENANT_A, LOAN_A, 2026, 2, "PENDING");
        // OUT: after the target period, or not PENDING.
        installment(TENANT_A, LOAN_A, 2026, 3, "PENDING");
        installment(TENANT_A, LOAN_A, 2027, 1, "PENDING");
        installment(TENANT_A, LOAN_A, 2025, 10, "RECOVERED");
        // OUT for tenant A: same due period, other tenant.
        installment(TENANT_B, LOAN_B, 2025, 12, "PENDING");
    }

    @AfterEach
    void cleanUp() {
        for (String tenantId : List.of(TENANT_A, TENANT_B)) {
            jdbc.update("delete from payroll_loan_installments where tenant_id = ?", tenantId);
            jdbc.update("delete from payroll_loans where tenant_id = ?", tenantId);
            jdbc.update("delete from employee where tenant_id = ?", tenantId);
            jdbc.update("delete from tenant where id = ?", tenantId);
        }
    }

    @Test
    void pendingDueOnOrBeforePeriodReturnsCarriedOverInstallmentsOldestFirst() {
        List<String> dueFeb2026 = periods(repository.findPendingDueOnOrBeforePeriod(
                TENANT_A, "PENDING", 2026, 2));
        assertThat(dueFeb2026).containsExactly("2025-11", "2025-12", "2026-01", "2026-02");

        List<String> dueDec2025 = periods(repository.findPendingDueOnOrBeforePeriod(
                TENANT_A, "PENDING", 2025, 12));
        assertThat(dueDec2025).containsExactly("2025-11", "2025-12");
    }

    private static List<String> periods(List<LoanInstallment> installments) {
        return installments.stream()
                .map(i -> i.getPeriodYear() + "-" + String.format("%02d", i.getPeriodMonth()))
                .toList();
    }

    // ---------------------------------------------------------------- fixtures

    private void tenant(String id, String slug) {
        jdbc.update("insert into tenant (id, name, slug, status, owner_name, owner_email,"
                        + " brand_color, domain_verified, timezone, leave_year_type,"
                        + " leave_year_start_month, allow_cross_year_leave, created_at, updated_at)"
                        + " values (?, 'LoanDue Test Co', ?, 'ACTIVE', 'Owner', ?,"
                        + " '#059669', true, 'Asia/Kolkata', 'CALENDAR', 1, true, now(), now())",
                id, slug, "owner@" + slug + ".test");
    }

    private void employee(String id, String tenantId, String code) {
        jdbc.update("insert into employee (id, tenant_id, first_name, last_name, employee_code,"
                        + " country, employment_status, employment_type, joining_date, eps_eligible,"
                        + " pf_exempt)"
                        + " values (?, ?, 'Loan', 'Due', ?, 'IN', 'ACTIVE', 'FULL_TIME',"
                        + " '2026-01-01', false, false)",
                id, tenantId, code);
    }

    private void loan(String id, String tenantId, String employeeId) {
        jdbc.update("insert into payroll_loans (id, tenant_id, employee_id, kind, principal,"
                        + " interest_rate, tenure_months, emi_amount, outstanding_principal, status,"
                        + " start_date, created_at, updated_at)"
                        + " values (?, ?, ?, 'LOAN', 100000.00, 10.00, 12, 8791.59, 100000.00,"
                        + " 'APPROVED', '2025-11-01', now(), now())",
                id, tenantId, employeeId);
    }

    private void installment(String tenantId, String loanId, int year, int month, String status) {
        jdbc.update("insert into payroll_loan_installments (id, tenant_id, loan_id, period_year,"
                        + " period_month, principal_portion, interest_portion, amount, status,"
                        + " created_at)"
                        + " values (?, ?, ?, ?, ?, 8000.00, 791.59, 8791.59, ?, now())",
                "inst-" + SUFFIX + "-" + tenantId + "-" + year + "-" + month + "-" + loanId,
                tenantId, loanId, year, month, status);
    }
}
