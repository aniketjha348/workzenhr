package com.workzenhr.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.modules.auth.application.SessionTokenFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Tenant-isolation proof for the reports read model at the HTTP boundary.
 *
 * <p>The reports impls ({@code ReportQueryServiceImpl}) run raw SQL over other
 * modules' tenant tables ({@code employee}, {@code department},
 * {@code attendance_record}, {@code payroll_runs}) with a tenant predicate
 * taken from the server-side context. This test seeds two tenants with
 * arithmetically distinct data (A: 2 employees, B: 1) and proves each
 * tenant's session only ever sees its own aggregates — headcount, payroll
 * (with DRAFT runs excluded), attendance and the CSV export.
 *
 * <p>Opt-in: needs {@code WORKZENHR_VERIFY_DB_URL} (same contract as
 * {@code TenantHostBindingIntegrationTest}), so the default suite stays
 * database-free.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class ReportsTenantIsolationIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");
    private static final String ADMIN_HOST = "admin.example.com";

    private static final String SUFFIX = Long.toString(System.nanoTime(), 36);
    private static final String TENANT_A = "rptA" + SUFFIX;
    private static final String TENANT_B = "rptB" + SUFFIX;
    private static final String SLUG_A = "rpt-a-" + SUFFIX;
    private static final String SLUG_B = "rpt-b-" + SUFFIX;
    private static final String HOST_A = SLUG_A + ".example.com";
    private static final String HOST_B = SLUG_B + ".example.com";
    private static final String TOKEN_A = "it-rpt-a-" + SUFFIX;
    private static final String TOKEN_B = "it-rpt-b-" + SUFFIX;

    private static final String DEPT_A_ID = "rptDeptA-" + SUFFIX;
    private static final String DEPT_B_ID = "rptDeptB-" + SUFFIX;
    private static final String DEPT_A_NAME = "RptDeptAlpha-" + SUFFIX;
    private static final String DEPT_B_NAME = "RptDeptBeta-" + SUFFIX;

    private static final String EMP_A1_ID = "rptEmpA1-" + SUFFIX;
    private static final String EMP_A2_ID = "rptEmpA2-" + SUFFIX;
    private static final String EMP_B1_ID = "rptEmpB1-" + SUFFIX;
    private static final String EMP_A1_NAME = "Asha Alpha" + SUFFIX;
    private static final String EMP_A2_NAME = "Bina Alpha" + SUFFIX;
    private static final String EMP_B1_NAME = "Chetan Beta" + SUFFIX;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
        registry.add("workzenhr.tenant.admin-host", () -> ADMIN_HOST);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SessionTokenFactory tokenFactory;

    @BeforeEach
    void seedTenants() {
        tenant(TENANT_A, "Reports A", SLUG_A);
        tenant(TENANT_B, "Reports B", SLUG_B);
        seedEntitlement(TENANT_A);
        seedEntitlement(TENANT_B);

        department(DEPT_A_ID, TENANT_A, DEPT_A_NAME);
        department(DEPT_B_ID, TENANT_B, DEPT_B_NAME);

        // Headcount windows run on the server's now(), so joining_date is today.
        String today = LocalDate.now().toString();
        employee(EMP_A1_ID, TENANT_A, DEPT_A_ID, "Asha", "Alpha" + SUFFIX, "RPT-A1-" + SUFFIX, today);
        employee(EMP_A2_ID, TENANT_A, DEPT_A_ID, "Bina", "Alpha" + SUFFIX, "RPT-A2-" + SUFFIX, today);
        employee(EMP_B1_ID, TENANT_B, DEPT_B_ID, "Chetan", "Beta" + SUFFIX, "RPT-B1-" + SUFFIX, today);

        // Attendance in the fixed Jan-2026 window (queried with explicit from/to).
        // A: 3 PRESENT + 1 LATE. B: 1 PRESENT + 2 ABSENT — arithmetically distinct.
        attendance("rptAttA1a-" + SUFFIX, TENANT_A, EMP_A1_ID, "2026-01-05", "PRESENT", 0);
        attendance("rptAttA1b-" + SUFFIX, TENANT_A, EMP_A1_ID, "2026-01-06", "PRESENT", 30);
        attendance("rptAttA2a-" + SUFFIX, TENANT_A, EMP_A2_ID, "2026-01-05", "PRESENT", 0);
        attendance("rptAttA2b-" + SUFFIX, TENANT_A, EMP_A2_ID, "2026-01-06", "LATE", 10);
        attendance("rptAttB1a-" + SUFFIX, TENANT_B, EMP_B1_ID, "2026-01-05", "PRESENT", 0);
        attendance("rptAttB1b-" + SUFFIX, TENANT_B, EMP_B1_ID, "2026-01-06", "ABSENT", 0);
        attendance("rptAttB1c-" + SUFFIX, TENANT_B, EMP_B1_ID, "2026-01-07", "ABSENT", 0);

        // Payroll 2026: A Jan APPROVED 111000, Feb PAID 222000, Mar DRAFT 777000
        // (excluded); B Jan APPROVED 999000.
        payrollRun("rptRunAJan-" + SUFFIX, TENANT_A, 1, "APPROVED", "122000.00", "11000.00", "111000.00", 2);
        payrollRun("rptRunAFeb-" + SUFFIX, TENANT_A, 2, "PAID", "233000.00", "11000.00", "222000.00", 2);
        payrollRun("rptRunAMar-" + SUFFIX, TENANT_A, 3, "DRAFT", "788000.00", "11000.00", "777000.00", 2);
        payrollRun("rptRunBJan-" + SUFFIX, TENANT_B, 1, "APPROVED", "1010000.00", "11000.00", "999000.00", 1);

        tenantUser("rptUserA-" + SUFFIX, TENANT_A, "owner@" + SLUG_A + ".test");
        tenantUser("rptUserB-" + SUFFIX, TENANT_B, "owner@" + SLUG_B + ".test");
        session("rptSessA-" + SUFFIX, TOKEN_A, "rptUserA-" + SUFFIX, TENANT_A);
        session("rptSessB-" + SUFFIX, TOKEN_B, "rptUserB-" + SUFFIX, TENANT_B);
    }

    @AfterEach
    void cleanUp() {
        // Scoped cleanup in FK order (attendance -> employee via composite FK,
        // employee -> department via composite FK; runs/users/sessions loose).
        // tenant_audit_log rows written by the CSV export are append-only by
        // trigger (V2) and carry no FK to tenant, so they stay as residue
        // pointing at these run-unique tenant ids.
        for (String tenantId : List.of(TENANT_A, TENANT_B)) {
            jdbc.update("delete from subscription_snapshots where tenant_id = ?", tenantId);
            jdbc.update("delete from subscriptions where tenant_id = ?", tenantId);
            jdbc.update("delete from attendance_record where tenant_id = ?", tenantId);
            jdbc.update("delete from payroll_runs where tenant_id = ?", tenantId);
            jdbc.update("delete from session where tenant_id = ?", tenantId);
            jdbc.update("delete from tenant_user where tenant_id = ?", tenantId);
            jdbc.update("delete from employee where tenant_id = ?", tenantId);
            jdbc.update("delete from department where tenant_id = ?", tenantId);
            jdbc.update("delete from tenant where id = ?", tenantId);
        }
    }

    @Test
    void headcountReportIsConfinedToTheSessionTenant() throws Exception {
        String bodyA = mockMvc.perform(onHost(get("/api/v1/tenant/reports/headcount"), HOST_A)
                        .header("X-Session-Token", TOKEN_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.current").value(2))
                .andExpect(jsonPath("$.data.byDepartment[0].name").value(DEPT_A_NAME))
                .andExpect(jsonPath("$.data.byDepartment[0].count").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(bodyA).doesNotContain(DEPT_B_NAME);

        // Repeat on tenant B: its 1 employee / Beta department, no Alpha leakage.
        String bodyB = mockMvc.perform(onHost(get("/api/v1/tenant/reports/headcount"), HOST_B)
                        .header("X-Session-Token", TOKEN_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.current").value(1))
                .andExpect(jsonPath("$.data.byDepartment[0].name").value(DEPT_B_NAME))
                .andExpect(jsonPath("$.data.byDepartment[0].count").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(bodyB).doesNotContain(DEPT_A_NAME);
    }

    @Test
    void payrollReportIsConfinedAndExcludesDraftRuns() throws Exception {
        String bodyA = mockMvc.perform(onHost(
                        get("/api/v1/tenant/reports/payroll").param("year", "2026"), HOST_A)
                        .header("X-Session-Token", TOKEN_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.runs").value(2))
                .andExpect(jsonPath("$.data.byMonth[0].month").value(1))
                .andExpect(jsonPath("$.data.byMonth[1].month").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(bodyA).contains("111000").contains("222000");
        assertThat(bodyA).doesNotContain("999000").doesNotContain("777000");

        // Repeat on tenant B: only its 999000 APPROVED run.
        String bodyB = mockMvc.perform(onHost(
                        get("/api/v1/tenant/reports/payroll").param("year", "2026"), HOST_B)
                        .header("X-Session-Token", TOKEN_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.runs").value(1))
                .andExpect(jsonPath("$.data.byMonth[0].month").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(bodyB).contains("999000");
        assertThat(bodyB).doesNotContain("111000").doesNotContain("222000").doesNotContain("777000");
    }

    @Test
    void attendanceReportIsConfinedToTheSessionTenant() throws Exception {
        String body = mockMvc.perform(onHost(
                        get("/api/v1/tenant/reports/attendance")
                                .param("from", "2026-01-01").param("to", "2026-01-31"), HOST_A)
                        .header("X-Session-Token", TOKEN_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.presentDays").value(3))
                .andExpect(jsonPath("$.data.summary.lateDays").value(1))
                .andExpect(jsonPath("$.data.summary.absentDays").value(0))
                .andExpect(jsonPath("$.data.summary.onLeaveDays").value(0))
                .andExpect(jsonPath("$.data.summary.overtimeMinutes").value(40))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains(EMP_A1_NAME).contains(EMP_A2_NAME);
        assertThat(body).doesNotContain(EMP_B1_NAME);
    }

    @Test
    void attendanceCsvExportIsConfinedToTheSessionTenant() throws Exception {
        String csv = mockMvc.perform(onHost(
                        get("/api/v1/tenant/reports/attendance")
                                .param("format", "csv")
                                .param("from", "2026-01-01").param("to", "2026-01-31"), HOST_A)
                        .header("X-Session-Token", TOKEN_A))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(csv).contains(EMP_A1_NAME).contains(EMP_A2_NAME);
        assertThat(csv).doesNotContain(EMP_B1_NAME);
    }

    // ---------------------------------------------------------------- fixtures

    private static MockHttpServletRequestBuilder onHost(MockHttpServletRequestBuilder builder,
                                                        String host) {
        return builder.with(request -> {
            request.setServerName(host);
            return request;
        });
    }

    private static final String TEST_PLAN_ID = "it-plan-all-modules";

    private void seedEntitlement(String tenantId) {
        jdbc.update("""
                insert into plans (
                    id, annual_policy, created_at, description, features, included_seats,
                    is_active, is_popular, key, max_employees, max_seats, modules, name,
                    per_seat_monthly_paise, per_seat_yearly_paise, price_monthly, price_yearly,
                    pricing_model, sort_order, tiers_json, updated_at, version
                ) values (
                    ?, 'STANDARD', now(), 'Integration test plan', '[]', 100,
                    true, false, 'integration-all-modules', 1000, 100, ?,
                    'Integration test plan', 0, 0, 0, 0,
                    'FLAT', 999, '[]', now(), 1
                )
                on conflict (id) do nothing
                """,
                TEST_PLAN_ID,
                "[\"attendance\",\"leave\",\"payroll\",\"recruitment\",\"performance\",\"documents\",\"reports\"]");

        jdbc.update("""
                insert into subscriptions (
                    id, billing_cycle, cancelled_at, created_at, current_period_end,
                    plan_id, seats, started_at, status, tenant_id, trial_ends_at, updated_at
                ) values (?, 'MONTHLY', null, now(), now() + interval '365 days',
                          ?, 100, now(), 'ACTIVE', ?, null, now())
                on conflict (tenant_id) do update
                    set plan_id = excluded.plan_id,
                        status = excluded.status,
                        current_period_end = excluded.current_period_end,
                        cancelled_at = null,
                        updated_at = now()
                """,
                "it-sub-" + tenantId, TEST_PLAN_ID, tenantId);
    }

    private void tenant(String id, String name, String slug) {
        jdbc.update("insert into tenant (id, name, slug, status, owner_name, owner_email,"
                        + " brand_color, domain_verified, timezone, leave_year_type,"
                        + " leave_year_start_month, allow_cross_year_leave, created_at, updated_at)"
                        + " values (?, ?, ?, 'ACTIVE', ?, ?, '#059669', true, 'Asia/Kolkata', 'CALENDAR',"
                        + " 1, true, now(), now())",
                id, name, slug, name + " Owner", "owner@" + slug + ".test");
    }

    private void department(String id, String tenantId, String name) {
        jdbc.update("insert into department (id, tenant_id, name) values (?, ?, ?)",
                id, tenantId, name);
    }

    private void employee(String id, String tenantId, String departmentId, String firstName,
                          String lastName, String code, String joiningDate) {
        jdbc.update("insert into employee (id, tenant_id, first_name, last_name, employee_code,"
                        + " country, employment_status, employment_type, joining_date, eps_eligible,"
                        + " pf_exempt, department_id)"
                        + " values (?, ?, ?, ?, ?, 'IN', 'ACTIVE', 'FULL_TIME', ?, false, false, ?)",
                id, tenantId, firstName, lastName, code, joiningDate, departmentId);
    }

    private void attendance(String id, String tenantId, String employeeId, String date,
                            String status, int overtimeMinutes) {
        jdbc.update("insert into attendance_record (id, tenant_id, employee_id, date, status,"
                        + " break_minutes, late_minutes, overtime_minutes, source, created_at, updated_at)"
                        + " values (?, ?, ?, ?, ?, 0, 0, ?, 'MANUAL', now(), now())",
                id, tenantId, employeeId, java.sql.Date.valueOf(date), status, overtimeMinutes);
    }

    private void payrollRun(String id, String tenantId, int month, String status, String gross,
                            String deductions, String net, int employeeCount) {
        jdbc.update("insert into payroll_runs (id, tenant_id, period_month, period_year, status,"
                        + " total_gross, total_deductions, total_net, employee_count, created_at)"
                        + " values (?, ?, ?, 2026, ?, ?, ?, ?, ?, now())",
                id, tenantId, month, status, new BigDecimal(gross), new BigDecimal(deductions),
                new BigDecimal(net), employeeCount);
    }

    private void tenantUser(String id, String tenantId, String email) {
        jdbc.update("insert into tenant_user (id, tenant_id, email, password_hash, role, status,"
                        + " must_change_password, email_verified, created_at, updated_at)"
                        + " values (?, ?, ?, 'x', 'OWNER', 'ACTIVE', false, true, now(), now())",
                id, tenantId, email);
    }

    private void session(String id, String rawToken, String userId, String tenantId) {
        jdbc.update("insert into session (id, user_type, user_id, tenant_id, role, token_hash,"
                        + " expires_at, created_at) values (?, 'TENANT', ?, ?, 'OWNER', ?, ?, now())",
                id, userId, tenantId, tokenFactory.hashToken(rawToken),
                LocalDateTime.now().plusDays(1));
    }
}
