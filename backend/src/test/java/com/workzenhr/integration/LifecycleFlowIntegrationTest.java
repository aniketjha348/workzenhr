package com.workzenhr.integration;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.application.ExitCancelRequestDto;
import com.workzenhr.modules.lifecycle.application.ExitInitiateRequestDto;
import com.workzenhr.modules.lifecycle.application.ExitPreviewDto;
import com.workzenhr.modules.lifecycle.application.ExitResponseDto;
import com.workzenhr.modules.lifecycle.application.ExitService;
import com.workzenhr.modules.lifecycle.application.ExitSettleRequestDto;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.ProbationConfirmRequestDto;
import com.workzenhr.modules.lifecycle.application.ProbationListResponseDto;
import com.workzenhr.modules.lifecycle.application.ProbationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Full-context integration test for the lifecycle module (probation + exits)
 * against a Flyway-migrated PostgreSQL with real repositories, real ports and
 * real transactions.
 *
 * <p>It proves the business logic end to end, not just at the unit level:
 * <ul>
 *   <li>probation projections are computed from the employee rows and the
 *       confirmation performs the guarded transition, employee event,
 *       notification and tenant audit;</li>
 *   <li>exit initiation flips the employee to NOTICE_PERIOD and generates the
 *       checklist from templates;</li>
 *   <li>the F&amp;F preview reads the real salary structure, paid-leave balance
 *       (with the tenant leave year) and open asset assignment;</li>
 *   <li>settlement persists the computed settlement JSON, flips the employee
 *       to EXITED, revokes the linked login's session, notifies and audits;</li>
 *   <li>the PAY-N04 double-pay guard blocks settlement when an APPROVED run
 *       already paid the LWD month;</li>
 *   <li>cancel restores the pre-exit status and soft-deletes the checklist.</li>
 * </ul>
 *
 * <p>Opt-in via {@code WORKZENHR_VERIFY_DB_URL} (same contract as the other
 * integration tests); skipped in the default DB-free suite.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class LifecycleFlowIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");

    private static final String ACTOR = "hr@life.test";

    /**
     * Run-scoped ids: the audit and employee-event tables are append-only by
     * trigger, so a test run must not depend on cleaning them. Fresh ids give
     * every run its own isolated slices instead.
     */
    private String TENANT;
    private String EMPLOYEE;
    private LifecycleActorContext CTX;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ProbationService probationService;
    @Autowired
    private ExitService exitService;

    /** Run-scoped fixed ids (PK collisions across runs are impossible). */
    private String leaveTypeId;
    private String balanceId;
    private String assetId;
    private String assignmentId;
    private String templateId;
    private String userId;
    private String sessionId;
    private String structureId;

    @BeforeEach
    void seed() {
        String run = java.util.UUID.randomUUID().toString().substring(0, 8);
        TENANT = "t-life-" + run;
        EMPLOYEE = "emp-life-" + run;
        CTX = new LifecycleActorContext(TENANT, ACTOR, "HR_ADMIN");
        leaveTypeId = "lt-" + run;
        balanceId = "lb-" + run;
        assetId = "ast-" + run;
        assignmentId = "asg-" + run;
        templateId = "tpl-" + run;
        userId = "tu-" + run;
        sessionId = "sess-" + run;
        structureId = "ss-" + run;

        jdbc.update("insert into tenant (id, name, slug, status, owner_email, owner_name, brand_color,"
                        + " timezone, leave_year_type, leave_year_start_month, allow_cross_year_leave,"
                        + " domain_verified, created_at, updated_at)"
                        + " values (?, 'Life Test Co', ?, 'ACTIVE', 'owner@life.test', 'Owner',"
                        + " '#059669', 'Asia/Kolkata', 'CALENDAR', 1, true, false, now(), now())",
                TENANT, "life-test-" + run);
        jdbc.update("insert into employee (id, tenant_id, first_name, last_name, employee_code, email,"
                        + " country, employment_status, employment_type, joining_date, probation_months,"
                        + " salary_monthly, eps_eligible, pf_exempt)"
                        + " values (?, ?, 'Asha', 'Rao', 'EMP-0001', 'asha@life.test', 'IN', 'PROBATION',"
                        + " 'FULL_TIME', '2026-01-01', 3, 40000.00, false, false)",
                EMPLOYEE, TENANT);
        jdbc.update("insert into payroll_salary_structures (id, tenant_id, employee_id, basic_monthly,"
                        + " hra_monthly, other_allowances_monthly, variable_pay_monthly, effective_from, created_at)"
                        + " values (?, ?, ?, 40000.00, 16000.00, 4000.00, 0.00, '2026-01-01', now())",
                structureId, TENANT, EMPLOYEE);
        jdbc.update("insert into leave_type (id, tenant_id, name, code, annual_quota, accrual_model,"
                        + " accrual_amount, carry_forward, color_key, is_paid, requires_approval,"
                        + " created_at, updated_at)"
                        + " values (?, ?, 'Paid Leave', 'PL', 12, 'UPFRONT', 0, false, 'emerald',"
                        + " true, true, now(), now())",
                leaveTypeId, TENANT);
        jdbc.update("insert into leave_balance (id, tenant_id, employee_id, leave_type_id, year,"
                        + " entitled, used, pending, carried_forward, created_at, updated_at)"
                        + " values (?, ?, ?, ?, 2026, 10.00, 2, 1, 0, now(), now())",
                balanceId, TENANT, EMPLOYEE, leaveTypeId);
        jdbc.update("insert into asset (id, tenant_id, name, status) values (?, ?, 'ThinkPad', 'ASSIGNED')",
                assetId, TENANT);
        jdbc.update("insert into asset_assignment (id, tenant_id, asset_id, employee_id, assigned_by, assigned_at)"
                        + " values (?, ?, ?, ?, 'hr@life.test', now())",
                assignmentId, TENANT, assetId, EMPLOYEE);
        jdbc.update("insert into hr_task_template (id, tenant_id, kind, title, category, offset_days, active,"
                        + " created_at, updated_at)"
                        + " values (?, ?, 'EXIT', 'Return the laptop', 'IT', -2, true, now(), now())",
                templateId, TENANT);
        jdbc.update("insert into tenant_user (id, tenant_id, email, password_hash, role, status, employee_id,"
                        + " created_at, updated_at)"
                        + " values (?, ?, 'asha@life.test', 'x', 'EMPLOYEE', 'ACTIVE', ?, now(), now())",
                userId, TENANT, EMPLOYEE);
        jdbc.update("insert into session (id, tenant_id, user_id, user_type, token_hash, expires_at, created_at)"
                        + " values (?, ?, ?, 'TENANT', ?, now() + interval '1 day', now())",
                sessionId, TENANT, userId, "hash-" + TENANT);
    }

    /**
     * Leaves the run's employee + tenant rows in place (employee_event and the
     * audit log are append-only and reference them), but removes every row the
     * other suites clean globally — notifications reference tenant_user, so
     * leaving them behind would break unrelated suites' cleanup.
     */
    @org.junit.jupiter.api.AfterEach
    void cleanUp() {
        if (TENANT == null) {
            return;
        }
        jdbc.update("delete from notifications where tenant_id = ?", TENANT);
        jdbc.update("delete from session where tenant_id = ?", TENANT);
        jdbc.update("delete from tenant_user where tenant_id = ?", TENANT);
        jdbc.update("delete from hr_task where tenant_id = ?", TENANT);
        jdbc.update("delete from hr_task_template where tenant_id = ?", TENANT);
        jdbc.update("delete from exit_record where tenant_id = ?", TENANT);
        jdbc.update("delete from leave_balance where tenant_id = ?", TENANT);
        jdbc.update("delete from leave_type where tenant_id = ?", TENANT);
        jdbc.update("delete from asset_assignment where tenant_id = ?", TENANT);
        jdbc.update("delete from asset where tenant_id = ?", TENANT);
        jdbc.update("delete from payroll_payslips where tenant_id = ?", TENANT);
        jdbc.update("delete from payroll_runs where tenant_id = ?", TENANT);
        jdbc.update("delete from payroll_salary_structures where tenant_id = ?", TENANT);
    }

    // ---------------------------------------------------------------- probation

    @Test
    void probationIsProjectedThenConfirmedWithEventNotificationAndAudit() {
        ProbationListResponseDto rows = probationService.listProbation(CTX);

        assertThat(rows.rows()).hasSize(1);
        assertThat(rows.rows().get(0).employeeId()).isEqualTo(EMPLOYEE);
        assertThat(rows.rows().get(0).employeeName()).isEqualTo("Asha Rao");
        assertThat(rows.rows().get(0).probationEndDate()).isEqualTo("2026-04-01");
        assertThat(rows.rows().get(0).probationMonths()).isEqualTo(3);

        probationService.confirmProbation(CTX,
                new ProbationConfirmRequestDto(EMPLOYEE, LocalDate.now().toString(), "on track"));

        String status = jdbc.queryForObject(
                "select employment_status from employee where id = ?", String.class, EMPLOYEE);
        assertThat(status).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject(
                "select confirmed_at from employee where id = ?", Object.class, EMPLOYEE)).isNotNull();
        assertThat(jdbc.queryForObject(
                "select count(*) from employee_event where tenant_id = ? and employee_id = ? and type = 'STATUS_CHANGE'",
                Integer.class, TENANT, EMPLOYEE)).isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from notifications where tenant_id = ? and user_id = '" + userId + "'",
                Integer.class, TENANT)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from tenant_audit_log where tenant_id = ? and action = 'lifecycle.probation.confirmed'",
                Integer.class, TENANT)).isEqualTo(1);

        // A second confirmation is refused, never double-applied.
        assertThatThrownBy(() -> probationService.confirmProbation(CTX,
                new ProbationConfirmRequestDto(EMPLOYEE, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(422);
                    assertThat(error.errorCode()).isEqualTo("NOT_ON_PROBATION");
                });
    }

    // ---------------------------------------------------------------- exit

    @Test
    void exitInitiationGeneratesChecklistAndMovesTheEmployeeToNoticePeriod() {
        ExitResponseDto response = exitService.initiateExit(CTX, new ExitInitiateRequestDto(
                EMPLOYEE, "RESIGNATION", "Better offer", "2026-06-01", "2026-07-31", null));

        assertThat(response.exit().status()).isEqualTo("INITIATED");
        assertThat(response.exit().employeeName()).isEqualTo("Asha Rao");
        assertThat(jdbc.queryForObject("select employment_status from employee where id = ?",
                String.class, EMPLOYEE)).isEqualTo("NOTICE_PERIOD");
        assertThat(jdbc.queryForObject("select exit_date from employee where id = ?",
                String.class, EMPLOYEE)).isEqualTo("2026-07-31");
        assertThat(jdbc.queryForObject(
                "select count(*) from hr_task where tenant_id = ? and exit_record_id = ? and deleted_at is null",
                Integer.class, TENANT, response.exit().id())).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select due_date from hr_task where tenant_id = ? and exit_record_id = ?",
                String.class, TENANT, response.exit().id())).isEqualTo("2026-07-29");
        assertThat(jdbc.queryForObject(
                "select count(*) from tenant_audit_log where tenant_id = ? and action = 'lifecycle.exit.initiated'",
                Integer.class, TENANT)).isEqualTo(1);
    }

    @Test
    void livePreviewComputesSalaryLeavesAndAssetsFromRealRows() {
        ExitResponseDto initiated = exitService.initiateExit(CTX, new ExitInitiateRequestDto(
                EMPLOYEE, "RESIGNATION", "Relocation", "2026-06-01", "2026-07-15", null));

        ExitPreviewDto preview = exitService.previewSettlement(CTX, initiated.exit().id());

        // structure 40000+16000+4000 = 60000; earned = round(60000 * 15/31) = 29032
        assertThat(preview.salaryBase()).isEqualByComparingTo(new BigDecimal("60000"));
        assertThat(preview.earnedTillLwd()).isEqualByComparingTo(new BigDecimal("29032"));
        // paid leave: entitled 10 - used 2 - pending 1 = 7 days; encashment = round(7*60000/30)=14000
        assertThat(preview.encashedDays()).isEqualByComparingTo(new BigDecimal("7"));
        assertThat(preview.leaveEncashment()).isEqualByComparingTo(new BigDecimal("14000"));
        assertThat(preview.unreturnedAssetCount()).isEqualTo(1);
        assertThat(preview.netPayable()).isEqualByComparingTo(new BigDecimal("43032"));
    }

    @Test
    void settlePersistsComputedSettlementExitsEmployeeAndRevokesSessions() {
        ExitResponseDto initiated = exitService.initiateExit(CTX, new ExitInitiateRequestDto(
                EMPLOYEE, "RESIGNATION", "Relocation", "2026-06-01", "2026-07-15", null));

        ExitResponseDto settled = exitService.settleExit(CTX, initiated.exit().id(),
                new ExitSettleRequestDto(new BigDecimal("5000"), new BigDecimal("1000"),
                        new BigDecimal("2000"), "cleared"));

        assertThat(settled.exit().status()).isEqualTo("SETTLED");
        assertThat(settled.exit().settlement().earnedTillLwd())
                .isEqualByComparingTo(new BigDecimal("29032"));
        assertThat(settled.exit().settlement().leaveEncashment())
                .isEqualByComparingTo(new BigDecimal("14000"));
        assertThat(settled.exit().settlement().encashedDays())
                .isEqualByComparingTo(new BigDecimal("7"));
        // 29032 + 14000 + 5000 - 1000 - 2000 = 45032
        assertThat(settled.exit().settlement().netPayable())
                .isEqualByComparingTo(new BigDecimal("45032"));

        assertThat(jdbc.queryForObject("select employment_status from employee where id = ?",
                String.class, EMPLOYEE)).isEqualTo("EXITED");
        assertThat(jdbc.queryForObject("select exit_date from employee where id = ?",
                String.class, EMPLOYEE)).isEqualTo("2026-07-15");
        assertThat(jdbc.queryForObject("select status from tenant_user where id = ?",
                String.class, userId)).isEqualTo("DISABLED");
        assertThat(jdbc.queryForObject("select revoked_at from session where id = ?",
                Object.class, sessionId)).isNotNull();
        assertThat(jdbc.queryForObject(
                "select count(*) from notifications where tenant_id = ? and user_id = '" + userId + "'"
                        + " and title = 'Full & final settlement processed'",
                Integer.class, TENANT)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from tenant_audit_log where tenant_id = ? and action = 'lifecycle.exit.settled'",
                Integer.class, TENANT)).isEqualTo(1);
        String settlementJson = jdbc.queryForObject("select settlement from exit_record where id = ?",
                String.class, initiated.exit().id());
        assertThat(settlementJson).contains("\"netPayable\":45032");
    }

    @Test
    void settleBlocksWhenAnApprovedRunAlreadyPaidTheLastWorkingMonth() {
        jdbc.update("insert into payroll_runs (id, tenant_id, period_month, period_year, status, created_at)"
                + " values ('run-life', ?, 7, 2026, 'APPROVED', now())", TENANT);
        jdbc.update("insert into payroll_payslips (id, tenant_id, payroll_run_id, employee_id, created_at)"
                + " values ('slip-life', ?, 'run-life', ?, now())", TENANT, EMPLOYEE);
        ExitResponseDto initiated = exitService.initiateExit(CTX, new ExitInitiateRequestDto(
                EMPLOYEE, "RESIGNATION", "Relocation", "2026-06-01", "2026-07-15", null));

        assertThatThrownBy(() -> exitService.settleExit(CTX, initiated.exit().id(),
                new ExitSettleRequestDto(null, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.errorCode()).isEqualTo("PAYSLIP_EXISTS_FOR_LWD_MONTH");
                });
        assertThat(jdbc.queryForObject("select status from exit_record where id = ?",
                String.class, initiated.exit().id())).isEqualTo("INITIATED");
        assertThat(jdbc.queryForObject("select employment_status from employee where id = ?",
                String.class, EMPLOYEE)).isEqualTo("NOTICE_PERIOD");
    }

    @Test
    void cancelRestoresThePreExitStatusAndSoftDeletesTheChecklist() {
        ExitResponseDto initiated = exitService.initiateExit(CTX, new ExitInitiateRequestDto(
                EMPLOYEE, "RESIGNATION", "Changed mind", "2026-06-01", "2026-07-31", null));

        ExitResponseDto cancelled = exitService.cancelExit(CTX, initiated.exit().id(),
                new ExitCancelRequestDto("CANCELLED", "stayed"));

        assertThat(cancelled.exit().status()).isEqualTo("CANCELLED");
        // The fixture was never confirmed -> restore to PROBATION (TS rule).
        assertThat(jdbc.queryForObject("select employment_status from employee where id = ?",
                String.class, EMPLOYEE)).isEqualTo("PROBATION");
        assertThat(jdbc.queryForObject("select exit_date from employee where id = ?",
                String.class, EMPLOYEE)).isNull();
        assertThat(jdbc.queryForObject(
                "select count(*) from hr_task where tenant_id = ? and exit_record_id = ? and deleted_at is not null",
                Integer.class, TENANT, initiated.exit().id())).isEqualTo(1);
    }
}
