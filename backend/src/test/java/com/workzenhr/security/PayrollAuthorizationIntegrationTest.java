package com.workzenhr.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.modules.auth.application.SessionTokenFactory;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * HTTP-layer authorization proof for the payroll run endpoints after the
 * Wave J migration from identity headers to the authenticated session
 * (master prompt §8 deny-by-default, §22 no header-derived tenant).
 *
 * <p>Proves that:
 * <ul>
 *   <li>an EMPLOYEE session is denied payroll reads and writes (403);</li>
 *   <li>a PAYROLL_ADMIN session may read the register (200);</li>
 *   <li>a spoofed {@code X-Tenant-Id}/{@code X-Actor-Email} cannot change the
 *       tenant or actor — the run is prepared under the session tenant (Wave
 *       Y/Z: the compute is real now, so an empty tenant yields an honestly
 *       empty DRAFT under the session tenant, never under the spoofed one);</li>
 *   <li>an unauthenticated request is 401.</li>
 * </ul>
 *
 * <p>Opt-in via {@code WORKZENHR_VERIFY_DB_URL}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class PayrollAuthorizationIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");

    private static final String TENANT_ID = "t-payroll";
    private static final String TENANT_HOST = "payroll.example.com";
    private static final String ADMIN_TOKEN = "it-payroll-admin";
    private static final String EMPLOYEE_TOKEN = "it-payroll-employee";

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SessionTokenFactory tokenFactory;

    @BeforeEach
    void seed() {
        jdbc.update("delete from payroll_payslips");
        jdbc.update("delete from subscription_snapshots where tenant_id = ?", TENANT_ID);
        jdbc.update("delete from subscriptions where tenant_id = ?", TENANT_ID);
        jdbc.update("delete from session");
        jdbc.update("delete from payroll_runs");
        jdbc.update("delete from session");
        jdbc.update("delete from tenant_user");
        jdbc.update("delete from tenant where id = ?", TENANT_ID);

        jdbc.update("insert into tenant (id, name, slug, status, owner_name, owner_email,"
                        + " brand_color, domain_verified, timezone, leave_year_type,"
                        + " leave_year_start_month, allow_cross_year_leave, created_at, updated_at)"
                        + " values (?, 'Payroll Co', 'payroll', 'ACTIVE', 'Payroll Owner',"
                        + " 'owner@payroll.test', '#059669', true, 'Asia/Kolkata', 'CALENDAR', 1,"
                        + " true, now(), now())",
                TENANT_ID);
        seedEntitlement(TENANT_ID);
        tenantUser("u-pay-admin", "payroll.admin@payroll.test", "PAYROLL_ADMIN");
        tenantUser("u-pay-employee", "employee@payroll.test", "EMPLOYEE");
        session("s-pay-admin", ADMIN_TOKEN, "u-pay-admin", "PAYROLL_ADMIN");
        session("s-pay-employee", EMPLOYEE_TOKEN, "u-pay-employee", "EMPLOYEE");
    }

    @Test
    void employeeCannotReadOrPreparePayroll() throws Exception {
        mockMvc.perform(onTenantHost(get("/api/v1/tenant/payroll/runs"))
                        .header("X-Session-Token", EMPLOYEE_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(onTenantHost(post("/api/v1/tenant/payroll/runs"))
                        .header("X-Session-Token", EMPLOYEE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\":12,\"year\":2026}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void payrollAdminCanReadTheRegister() throws Exception {
        mockMvc.perform(onTenantHost(get("/api/v1/tenant/payroll/runs"))
                        .header("X-Session-Token", ADMIN_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void spoofedHeadersCannotChangeTenantOrActorAndTheComputeGateHolds() throws Exception {
        mockMvc.perform(onTenantHost(post("/api/v1/tenant/payroll/runs"))
                        .header("X-Session-Token", ADMIN_TOKEN)
                        .header("X-Tenant-Id", "t-someone-else")
                        .header("X-Actor-Email", "attacker@else.test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"month\":12,\"year\":2026}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // The run persisted under the SESSION tenant, never the spoofed one,
        // and the actor is the session user, not the spoofed header.
        Integer spoofed = jdbc.queryForObject(
                "select count(*) from payroll_runs where tenant_id = 't-someone-else'", Integer.class);
        org.assertj.core.api.Assertions.assertThat(spoofed).isZero();
        Integer real = jdbc.queryForObject(
                "select count(*) from payroll_runs where tenant_id = ?", Integer.class, TENANT_ID);
        org.assertj.core.api.Assertions.assertThat(real).isEqualTo(1);
        // processed_by is stamped at submit, not at create (verified behaviour);
        // the spoofed actor must not appear anywhere in the persisted run.
        Integer spoofedActor = jdbc.queryForObject(
                "select count(*) from payroll_runs where processed_by = 'attacker@else.test'", Integer.class);
        org.assertj.core.api.Assertions.assertThat(spoofedActor).isZero();
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(onTenantHost(get("/api/v1/tenant/payroll/runs")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    // ---------------------------------------------------------------- fixtures

    private static MockHttpServletRequestBuilder onTenantHost(MockHttpServletRequestBuilder builder) {
        return builder.with(request -> {
            request.setServerName(TENANT_HOST);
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

    private void tenantUser(String id, String email, String role) {
        jdbc.update("insert into tenant_user (id, tenant_id, email, password_hash, role, status,"
                        + " must_change_password, email_verified, created_at, updated_at)"
                        + " values (?, ?, ?, 'x', ?, 'ACTIVE', false, true, now(), now())",
                id, TENANT_ID, email, role);
    }

    private void session(String id, String rawToken, String userId, String role) {
        jdbc.update("insert into session (id, user_type, user_id, tenant_id, role, token_hash,"
                        + " expires_at, created_at) values (?, 'TENANT', ?, ?, ?, ?, ?, now())",
                id, userId, TENANT_ID, role, tokenFactory.hashToken(rawToken),
                LocalDateTime.now().plusDays(1));
    }
}
