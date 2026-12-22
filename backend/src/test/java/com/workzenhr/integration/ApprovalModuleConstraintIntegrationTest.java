package com.workzenhr.integration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Full-context integration test: Flyway-migrated PostgreSQL and the real
 * schema's CHECK constraints. Proves that the approval tables accept every
 * module the approvals UI and services offer (including WFH and
 * EMPLOYEE_PROFILE) while still rejecting unknown modules.
 *
 * <p>Opt-in, because it needs a disposable database (same contract as
 * {@code TenantScopedFlowsIntegrationTest}):
 *
 * <pre>{@code
 * docker run -d --rm --name workzenhr-it-db \
 *   -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5547:5432 postgres:16-alpine
 *
 * export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr
 * export WORKZENHR_VERIFY_DB_USERNAME=postgres
 * export WORKZENHR_VERIFY_DB_PASSWORD=verify
 * JAVA_HOME=<jdk-25> ./mvnw test -Dtest=ApprovalModuleConstraintIntegrationTest
 * }</pre>
 *
 * <p>Skipped without {@code WORKZENHR_VERIFY_DB_URL}, so the default suite stays
 * DB-free.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class ApprovalModuleConstraintIntegrationTest {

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

    @BeforeEach
    void cleanCurrentTestData() {
        // Same tenant/user seeding as TenantScopedFlowsIntegrationTest: the
        // approvals rows below are tenant-scoped, so a real employee exists
        // for the tenant the test writes as.
        jdbc.update("insert into employee (id, tenant_id, first_name, last_name, employee_code,"
                + " employment_status, employment_type, country, joining_date, eps_eligible, pf_exempt)"
                + " values ('emp-1', 'tenant-a', 'Seed', 'Employee', 'EMP-1', 'ACTIVE', 'FULL_TIME',"
                + " 'IN', '2026-01-01', false, false)"
                + " on conflict (tenant_id, id) do nothing");
        jdbc.update("delete from approval_step");
        jdbc.update("delete from approval_workflow");
    }

    @Test
    void approvalTablesAcceptWfhAndEmployeeProfileModules() {
        String tenantId = "tenant-a";
        for (String module : new String[]{"WFH", "EMPLOYEE_PROFILE"}) {
            jdbc.update("insert into approval_workflow (id, module, name, is_active, tenant_id) "
                    + "values (?, ?, ?, true, ?)", "wf-" + module, module, module, tenantId);
            jdbc.update("insert into approval_step (id, module, status, tenant_id) "
                    + "values (?, ?, 'PENDING', ?)", "step-" + module, module, tenantId);
        }
    }

    @Test
    void approvalTablesStillRejectUnknownModules() {
        String tenantId = "tenant-a";
        assertThatThrownBy(() -> jdbc.update(
                "insert into approval_workflow (id, module, name, is_active, tenant_id) "
                        + "values ('bad', 'NOPE', 'bad', true, ?)", tenantId))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "insert into approval_step (id, module, status, tenant_id) "
                        + "values ('bad-step', 'NOPE', 'PENDING', ?)", tenantId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
