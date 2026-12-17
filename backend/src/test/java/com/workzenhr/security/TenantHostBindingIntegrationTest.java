package com.workzenhr.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.modules.auth.application.SessionTokenFactory;
import jakarta.servlet.http.Cookie;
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
 * Cross-tenant acceptance tests at the HTTP boundary (master prompt §5.1,
 * §5.3, §5.4, §21 item 7).
 *
 * <p>Runs the real filter pipeline (tenant resolution -> session ->
 * identity boundary) against a Flyway-migrated PostgreSQL with seeded
 * tenant registry, users and sessions. Proves:
 * <ul>
 *   <li>tenant APIs are closed without a session (401);</li>
 *   <li>a tenant-A session is rejected on tenant-B's host (403 TENANT_MISMATCH);</li>
 *   <li>tenant APIs are rejected on a non-tenant host even with a valid session;</li>
 *   <li>a suspended tenant is rejected;</li>
 *   <li>a platform session cannot call tenant APIs (and vice versa);</li>
 *   <li>a spoofed {@code X-Tenant-Id} header is rewritten from the session, so
 *       the write lands on the session's tenant.</li>
 * </ul>
 *
 * <p>Opt-in: needs {@code WORKZENHR_VERIFY_DB_URL} (same contract as the other
 * integration tests), so the default suite stays database-free.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class TenantHostBindingIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");

    private static final String ACME_ID = "t-acme";
    private static final String BETA_ID = "t-beta";
    private static final String SUSPENDED_ID = "t-susp";
    private static final String ACME_HOST = "acme.example.com";
    private static final String ADMIN_HOST = "admin.example.com";
    private static final String BETA_HOST = "beta.example.com";
    private static final String SUSPENDED_HOST = "suspended.example.com";
    private static final String ACME_TOKEN = "it-acme-session-token";
    private static final String BETA_TOKEN = "it-beta-session-token";
    private static final String SUSPENDED_TOKEN = "it-suspended-session-token";
    private static final String PLATFORM_TOKEN = "it-platform-session-token";
    private static final String EMPLOYEE_TOKEN = "it-employee-session-token";

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
        // The admin console host is configuration, not a magic value: pin it so
        // the test fails when the boundary stops honouring the property.
        registry.add("workzenhr.tenant.admin-host", () -> ADMIN_HOST);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SessionTokenFactory tokenFactory;

    @BeforeEach
    void seedRegistryUsersAndSessions() {
        jdbc.update("delete from asset");
        jdbc.update("delete from subscription_snapshots where tenant_id in (?, ?, ?)",
                ACME_ID, BETA_ID, SUSPENDED_ID);
        jdbc.update("delete from subscriptions where tenant_id in (?, ?, ?)",
                ACME_ID, BETA_ID, SUSPENDED_ID);
        jdbc.update("delete from session");
        jdbc.update("delete from tenant_user");
        jdbc.update("delete from platform_user where id = 'p-admin'");
        jdbc.update("delete from tenant");

        tenant(ACME_ID, "Acme", "acme", "ACTIVE");
        tenant(BETA_ID, "Beta", "beta", "ACTIVE");
        tenant(SUSPENDED_ID, "Suspended Co", "suspended", "SUSPENDED");
        seedEntitlement(ACME_ID);
        seedEntitlement(BETA_ID);

        tenantUser("u-acme", ACME_ID, "owner@acme.test");
        tenantUser("u-beta", BETA_ID, "owner@beta.test");
        tenantUser("u-susp", SUSPENDED_ID, "owner@suspended.test");
        tenantUserRole("u-acme-emp", ACME_ID, "employee@acme.test", "EMPLOYEE");
        platformUser("p-admin", "admin@workzenhr.test");

        session("s-acme", ACME_TOKEN, "TENANT", "u-acme", ACME_ID, "OWNER");
        session("s-beta", BETA_TOKEN, "TENANT", "u-beta", BETA_ID, "OWNER");
        session("s-susp", SUSPENDED_TOKEN, "TENANT", "u-susp", SUSPENDED_ID, "OWNER");
        session("s-platform", PLATFORM_TOKEN, "PLATFORM", "p-admin", null, "SUPER_ADMIN");
        session("s-acme-emp", EMPLOYEE_TOKEN, "TENANT", "u-acme-emp", ACME_ID, "EMPLOYEE");
    }

    // ---------------------------------------------------------------- denied

    @Test
    void tenantApiWithoutSessionIsUnauthenticated() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/assets"), ACME_HOST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    @Test
    void sessionOfOneTenantIsRejectedOnAnotherTenantHost() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/assets"), BETA_HOST)
                        .header("X-Session-Token", ACME_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("TENANT_MISMATCH"));
    }

    @Test
    void tenantApiOnNonTenantHostIsRejectedEvenWithAValidSession() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/assets"), "localhost")
                        .header("X-Session-Token", ACME_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("TENANT_NOT_RESOLVED"));
    }

    @Test
    void suspendedTenantIsBlocked() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/assets"), SUSPENDED_HOST)
                        .header("X-Session-Token", SUSPENDED_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("TENANT_INACTIVE"));
    }

    @Test
    void platformSessionCannotCallTenantApis() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/assets"), ACME_HOST)
                        .header("X-Session-Token", PLATFORM_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
    }

    @Test
    void tenantSessionCannotCallPlatformApis() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/platform/dashboard"), ACME_HOST)
                        .header("X-Session-Token", ACME_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
    }

    @Test
    void employeeWithoutAssetPermissionsIsDeniedReadAndManage() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/assets"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(onHost(post("/api/v1/tenant/assets"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Phone-Employee\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadAuditLogsOrChangeSettings() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/audit-logs"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(onHost(patch("/api/v1/tenant/settings"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotManageApprovalWorkflows() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/approvals/workflows"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
    }

    @Test
    void punchRequiresALinkedEmployeeProfileNotAHeader() throws Exception {
        // The EMPLOYEE fixture has no employee link, so a forged X-Employee-Id
        // cannot stand in: the session is the only source of the punched employee.
        mockMvc.perform(onHost(post("/api/v1/tenant/attendance/check-in"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN)
                        .header("X-Employee-Id", "emp-forged"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void employeeCannotReadStatutoryPayrollSubresources() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/payroll/tds-challans"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(onHost(post("/api/v1/tenant/payroll/loans/loan-1/approve"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadRecruitmentAnalytics() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/recruitment/analytics"), ACME_HOST)
                        .header("X-Session-Token", EMPLOYEE_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
    }

    @Test
    void tenantProfileFactsComeFromTheDatabaseNotHeaders() throws Exception {
        // Letters render the workspace name from the tenant profile port, and
        // onboarding reads industry/about the same way: no display header needed.
        mockMvc.perform(onHost(get("/api/v1/tenant/letters/templates"), ACME_HOST)
                        .header("X-Session-Token", ACME_TOKEN))
                .andExpect(status().isOk());

        mockMvc.perform(onHost(get("/api/v1/tenant/onboarding"), ACME_HOST)
                        .header("X-Session-Token", ACME_TOKEN)
                        .header("X-Tenant-Name", "Spoofed Corp"))
                .andExpect(status().isOk());
    }

    @Test
    void cookieAuthenticatedMutationRequiresCsrfToken() throws Exception {
        Cookie session = new Cookie("workzenhr_session", ACME_TOKEN);
        Cookie csrf = new Cookie("workzenhr_csrf", "csrf-value-1");

        // Cookie transport without the echoed header is rejected at the boundary.
        mockMvc.perform(onHost(post("/api/v1/tenant/assets"), ACME_HOST)
                        .cookie(session, csrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Csrf-Laptop\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CSRF_TOKEN_INVALID"));

        // With the matching header the same request is accepted.
        mockMvc.perform(onHost(post("/api/v1/tenant/assets"), ACME_HOST)
                        .cookie(session, csrf)
                        .header("X-CSRF-Token", "csrf-value-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Csrf-Laptop\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void platformApiRequiresAdminHost() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/platform/dashboard"), ACME_HOST)
                        .header("X-Session-Token", PLATFORM_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ADMIN_HOST_REQUIRED"));
    }

    @Test
    void platformApiIsServedOnAdminHost() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/platform/dashboard"), ADMIN_HOST)
                        .header("X-Session-Token", PLATFORM_TOKEN))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- allowed

    @Test
    void tenantSessionWorksOnItsOwnHostViaCookie() throws Exception {
        mockMvc.perform(onHost(get("/api/v1/tenant/assets"), ACME_HOST)
                        .cookie(new Cookie("workzenhr_session", ACME_TOKEN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void spoofedTenantHeaderIsRewrittenFromTheSession() throws Exception {
        mockMvc.perform(onHost(post("/api/v1/tenant/assets"), ACME_HOST)
                        .header("X-Session-Token", ACME_TOKEN)
                        .header("X-Tenant-Id", BETA_ID)
                        .header("X-Actor-Email", "attacker@beta.test")
                        .header("X-Actor-Role", "OWNER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Laptop-Spoof\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));

        String storedTenant = jdbc.queryForObject(
                "select tenant_id from asset where name = 'Laptop-Spoof'", String.class);
        assertThat(storedTenant).isEqualTo(ACME_ID);
        assertThat(jdbc.queryForObject(
                "select count(*) from asset where tenant_id = ?", Integer.class, BETA_ID)).isZero();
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

    private void tenant(String id, String name, String slug, String status) {
        jdbc.update("insert into tenant (id, name, slug, status, owner_name, owner_email,"
                        + " brand_color, domain_verified, timezone, leave_year_type,"
                        + " leave_year_start_month, allow_cross_year_leave, created_at, updated_at)"
                        + " values (?, ?, ?, ?, ?, ?, '#059669', true, 'Asia/Kolkata', 'CALENDAR',"
                        + " 1, true, now(), now())",
                id, name, slug, status, name + " Owner", "owner@" + slug + ".test");
    }

    private void tenantUser(String id, String tenantId, String email) {
        tenantUserRole(id, tenantId, email, "OWNER");
    }

    private void tenantUserRole(String id, String tenantId, String email, String role) {
        jdbc.update("insert into tenant_user (id, tenant_id, email, password_hash, role, status,"
                        + " must_change_password, email_verified, created_at, updated_at)"
                        + " values (?, ?, ?, 'x', ?, 'ACTIVE', false, true, now(), now())",
                id, tenantId, email, role);
    }

    private void platformUser(String id, String email) {
        jdbc.update("insert into platform_user (id, email, name, password_hash, role, status,"
                        + " created_at) values (?, ?, 'Platform Admin', 'x', 'SUPER_ADMIN', 'ACTIVE', now())",
                id, email);
    }

    private void session(String id, String rawToken, String userType, String userId,
                        String tenantId, String role) {
        jdbc.update("insert into session (id, user_type, user_id, tenant_id, role, token_hash,"
                        + " expires_at, created_at) values (?, ?, ?, ?, ?, ?, ?, now())",
                id, userType, userId, tenantId, role,
                tokenFactory.hashToken(rawToken), LocalDateTime.now().plusDays(1));
    }
}
