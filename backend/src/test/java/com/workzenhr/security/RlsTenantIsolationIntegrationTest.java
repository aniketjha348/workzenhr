package com.workzenhr.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Database-level proof for Wave U (V2__tenant_rls.sql): tenant isolation is
 * enforced by PostgreSQL itself, not only by application queries. Opt-in —
 * needs a disposable PostgreSQL (same env contract as
 * {@code SchemaMigrationVerificationTest}):
 *
 * <pre>{@code
 * docker run -d --rm --name workzenhr-it-db \
 *   -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5547:5432 postgres:16-alpine
 * export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr
 * export WORKZENHR_VERIFY_DB_USERNAME=postgres
 * export WORKZENHR_VERIFY_DB_PASSWORD=verify
 * }</pre>
 *
 * <p>Seeded rows use run-unique tenant ids, so the suite is residue-tolerant
 * on a database that already carries data (append-only tables cannot be
 * cleaned up by design — that is the point of the trigger test below).
 * The connecting user must be the migrator/superuser: role switches here use
 * {@code SET ROLE}, which the V2 migration grants to the migration user.
 */
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class RlsTenantIsolationIntegrationTest {

    private static String url;
    private static String user;
    private static String password;

    private static final String SUFFIX = Long.toString(System.nanoTime(), 36);
    private static final String TENANT_A = "rlsA" + SUFFIX;
    private static final String TENANT_B = "rlsB" + SUFFIX;
    private static final String DEPT_A = "deptA-" + SUFFIX;
    private static final String DEPT_B = "deptB-" + SUFFIX;

    @BeforeAll
    static void migrateAndSeed() throws Exception {
        url = System.getenv("WORKZENHR_VERIFY_DB_URL");
        user = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_USERNAME", "postgres");
        password = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_PASSWORD", "");

        Flyway flyway = Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
        flyway.migrate();

        try (Connection conn = connect()) {
            insertTenant(conn, TENANT_A, "rls-a-" + SUFFIX);
            insertTenant(conn, TENANT_B, "rls-b-" + SUFFIX);
            insertDepartment(conn, DEPT_A, TENANT_A, "RLS Dept A " + SUFFIX);
            insertDepartment(conn, DEPT_B, TENANT_B, "RLS Dept B " + SUFFIX);
            insertAuditLog(conn, "audit-" + SUFFIX, TENANT_A);
            insertLedgerEntry(conn, "ledger-" + SUFFIX, TENANT_A);
        }
    }

    @Test
    void appRoleSeesOnlyItsOwnTenantRows() throws Exception {
        try (Connection conn = appConnection(TENANT_A)) {
            assertThat(countDepartments(conn)).isEqualTo(1);
        }
    }

    @Test
    void appRoleWithoutTenantGucSeesNothing() throws Exception {
        try (Connection conn = connect()) {
            assumeAppRole(conn);
            // No set_config('app.tenant_id', ...) — deny by default.
            assertThat(countDepartments(conn)).isZero();
        }
    }

    @Test
    void appRoleCannotInsertForeignTenantRow() throws Exception {
        try (Connection conn = appConnection(TENANT_A)) {
            assertThatThrownBy(() -> insertDepartment(conn, "deptX-" + SUFFIX, TENANT_B, "X " + SUFFIX))
                    .isInstanceOf(SQLException.class)
                    .satisfies(err -> assertThat(((SQLException) err).getSQLState()).isEqualTo("42501"));
        }
    }

    @Test
    void platformRoleBypassesTenantPolicies() throws Exception {
        try (Connection conn = connect()) {
            try (Statement st = conn.createStatement()) {
                st.execute("SET ROLE workzenhr_platform");
            }
            assertThat(countDepartments(conn)).isEqualTo(2);
        }
    }

    @Test
    void crossTenantCompositeForeignKeyIsRejected() throws Exception {
        // Even as the migrator (RLS bypassed), the composite FK
        // (tenant_id, department_id) -> department(tenant_id, id) must reject
        // an employee of tenant A pointing at tenant B's department.
        try (Connection conn = connect()) {
            assertThatThrownBy(() -> conn.createStatement().execute(
                    "INSERT INTO employee (id, tenant_id, employee_code, first_name, last_name, country,"
                            + " employment_status, employment_type, joining_date, eps_eligible, pf_exempt,"
                            + " department_id) VALUES ('emp-" + SUFFIX + "', '" + TENANT_A + "', 'E1', 'A', 'B',"
                            + " 'IN', 'ACTIVE', 'FULL_TIME', '2026-01-01', false, false, '" + DEPT_B + "')"))
                    .isInstanceOf(SQLException.class)
                    .satisfies(err -> assertThat(((SQLException) err).getSQLState()).isEqualTo("23503"));
        }
    }

    @Test
    void sameTenantCompositeForeignKeyIsAccepted() throws Exception {
        try (Connection conn = connect()) {
            conn.createStatement().execute(
                    "INSERT INTO employee (id, tenant_id, employee_code, first_name, last_name, country,"
                            + " employment_status, employment_type, joining_date, eps_eligible, pf_exempt,"
                            + " department_id) VALUES ('empok-" + SUFFIX + "', '" + TENANT_A + "', 'E2', 'A', 'B',"
                            + " 'IN', 'ACTIVE', 'FULL_TIME', '2026-01-01', false, false, '" + DEPT_A + "')");
        }
    }

    @Test
    void appendOnlyTablesRejectUpdateAndDelete() throws Exception {
        try (Connection conn = connect()) {
            assertThatThrownBy(() -> conn.createStatement().execute(
                    "UPDATE tenant_audit_log SET summary = 'tampered' WHERE id = 'audit-" + SUFFIX + "'"))
                    .isInstanceOf(SQLException.class)
                    .satisfies(err -> assertThat(err.getMessage()).contains("append-only"));

            assertThatThrownBy(() -> conn.createStatement().execute(
                    "DELETE FROM leave_ledger_entry WHERE id = 'ledger-" + SUFFIX + "'"))
                    .isInstanceOf(SQLException.class)
                    .satisfies(err -> assertThat(err.getMessage()).contains("append-only"));
        }
    }

    @Test
    void appRoleHasNoTruncatePrivilege() throws Exception {
        try (Connection conn = appConnection(TENANT_A)) {
            assertThatThrownBy(() -> conn.createStatement().execute("TRUNCATE department"))
                    .isInstanceOf(SQLException.class)
                    .satisfies(err -> assertThat(((SQLException) err).getSQLState()).isEqualTo("42501"));
        }
    }

    @Test
    void everyTenantTableHasEnableForceRlsAndExactlyOneTenantPolicy() throws Exception {
        try (Connection conn = connect()) {
            List<String> offenders = new ArrayList<>();
            for (String table : tenantTables(conn)) {
                boolean[] flags = rlsFlags(conn, table);
                if (flags == null) {
                    offenders.add(table + ": no pg_class row (relkind='r')");
                    continue;
                }
                if (!flags[0] || !flags[1]) {
                    offenders.add(table + ": relrowsecurity=" + flags[0]
                            + " relforcerowsecurity=" + flags[1] + " (want true/true)");
                }
                List<String[]> policies = policies(conn, table);
                if (policies.size() != 1) {
                    offenders.add(table + ": " + policies.size() + " policies (want exactly 1)");
                    continue;
                }
                String[] policy = policies.get(0);
                if (!("rls_" + table).equals(policy[0])) {
                    offenders.add(table + ": policy named '" + policy[0] + "' (want 'rls_" + table + "')");
                }
                if (!"ALL".equals(policy[1])) {
                    offenders.add(table + ": policy cmd='" + policy[1] + "' (want 'ALL')");
                }
                if (policy[2] == null || !policy[2].contains("app.tenant_id")) {
                    offenders.add(table + ": policy qual does not contain app.tenant_id");
                }
                if (policy[3] == null || !policy[3].contains("app.tenant_id")) {
                    offenders.add(table + ": policy with_check does not contain app.tenant_id");
                }
            }
            assertThat(offenders).as("tenant tables failing ENABLE+FORCE RLS / single rls_<table> policy")
                    .isEmpty();
        }
    }

    @Test
    void everyPublicTableIsClassified() throws Exception {
        // 7 globals, derived from the migrations themselves:
        //  - V2__tenant_rls.sql section 3 ENABLEs (without FORCE) platform_audit_log,
        //    platform_setting, platform_user, demo_request, plans and tenant
        //    (lines 441-463) — platform/public tables with no tenant_id column.
        //  - V7__biometric_integration.sql section 1 (no tenant_id: "Global vendor
        //    catalogue") ENABLEs biometric_device_models (lines 47-49), no FORCE.
        // Everything else in public must carry a tenant_id column.
        Set<String> globals = new LinkedHashSet<>(List.of(
                "biometric_device_models", "demo_request", "plans", "platform_access_bundle",
                "platform_audit_log", "platform_global_holiday", "platform_role_template",
                "platform_setting", "platform_user", "tenant"));
        try (Connection conn = connect()) {
            Set<String> tenantTables = tenantTables(conn);
            Set<String> allTables = allPublicTables(conn);

            // V58 baseline 108 + V59 employee_profile_change_request (109)
            // + V63 job_requisition (tenant-scoped, RLS forced) = 110
            // + V65 performance tables (appraisal_template, review_cycle,
            //   review_cycle_participant, feedback_360, pip_plan) = 115
            // + V66__document_lifecycle.sql (document_version,
            //   document_signature_request, document_signature_signer) = 118
            // + V67 saved_report (reports, #114) = 119
            // + V68 expense_policy (expenses, #115) = 120
            // + V69__engagement_depth.sql adds ten tenant-scoped tables:
            //   announcement_reads, announcement_attachments,
            //   announcement_comments, announcement_reactions, audience_targets,
            //   surveys, survey_questions, survey_options, survey_responses,
            //   survey_answers = 130.
            // + V70__engagement_feed.sql adds three tenant-scoped tables:
            //   feed_posts, feed_post_reactions, engagement_settings = 133.
            // + V73__employee_id_cards.sql adds two tenant-scoped tables:
            //   id_card_template, id_card_issuance = 135.
            // + V81__mail_outbox.sql adds the tenant-scoped mail_outbox = 136.
            assertThat(tenantTables).as("tenant table count (V81 baseline)").hasSize(136);

            Set<String> unclassified = new TreeSet<>(allTables);
            unclassified.removeAll(globals);
            unclassified.removeAll(tenantTables);
            assertThat(unclassified).as("public tables classified as neither global nor tenant-scoped")
                    .isEmpty();

            List<String> offenders = new ArrayList<>();
            for (String global : globals) {
                boolean[] flags = rlsFlags(conn, global);
                if (flags == null) {
                    offenders.add(global + ": not a public table");
                } else if (!flags[0] || flags[1]) {
                    offenders.add(global + ": relrowsecurity=" + flags[0]
                            + " relforcerowsecurity=" + flags[1] + " (want true/false)");
                }
            }
            assertThat(offenders).as("global tables without ENABLE-only RLS").isEmpty();
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Connection connect() throws Exception {
        return DriverManager.getConnection(url, user, password);
    }

    private static void assumeAppRole(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("SET ROLE workzenhr_app");
        }
    }

    private static Connection appConnection(String tenantId) throws Exception {
        Connection conn = connect();
        assumeAppRole(conn);
        try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, false)")) {
            ps.setString(1, tenantId);
            ps.executeQuery();
        }
        return conn;
    }

    private static long countDepartments(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT count(*) FROM department WHERE tenant_id IN (?, ?)")) {
            ps.setString(1, TENANT_A);
            ps.setString(2, TENANT_B);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static Set<String> tenantTables(Connection conn) throws SQLException {
        Set<String> tables = new TreeSet<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT DISTINCT table_name FROM information_schema.columns"
                             + " WHERE table_schema = 'public' AND column_name = 'tenant_id'")) {
            while (rs.next()) {
                tables.add(rs.getString(1));
            }
        }
        return tables;
    }

    private static Set<String> allPublicTables(Connection conn) throws SQLException {
        Set<String> tables = new TreeSet<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace"
                             + " WHERE n.nspname = 'public' AND c.relkind = 'r'"
                             + " AND c.relname <> 'flyway_schema_history'")) {
            while (rs.next()) {
                tables.add(rs.getString(1));
            }
        }
        return tables;
    }

    /** @return {relrowsecurity, relforcerowsecurity}, or null when the table does not exist */
    private static boolean[] rlsFlags(Connection conn, String table) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT c.relrowsecurity, c.relforcerowsecurity FROM pg_class c"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'public' AND c.relname = ? AND c.relkind = 'r'")) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new boolean[]{rs.getBoolean(1), rs.getBoolean(2)} : null;
            }
        }
    }

    /** @return one {policyname, cmd, qual, with_check} row per policy on the table */
    private static List<String[]> policies(Connection conn, String table) throws SQLException {
        List<String[]> policies = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT policyname, cmd, qual, with_check FROM pg_policies"
                        + " WHERE schemaname = 'public' AND tablename = ?")) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    policies.add(new String[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)});
                }
            }
        }
        return policies;
    }

    private static void insertTenant(Connection conn, String id, String slug) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO tenant (id, slug, name, owner_email, owner_name, timezone, brand_color,"
                        + " status, allow_cross_year_leave, domain_verified, leave_year_start_month,"
                        + " leave_year_type, created_at, updated_at)"
                        + " VALUES (?, ?, 'RLS Tenant', 'rls@example.com', 'RLS Owner', 'Asia/Kolkata', '#000000',"
                        + " 'ACTIVE', false, false, 4, 'CALENDAR', now(), now())")) {
            ps.setString(1, id);
            ps.setString(2, slug);
            ps.executeUpdate();
        }
    }

    private static void insertDepartment(Connection conn, String id, String tenantId, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO department (id, tenant_id, name) VALUES (?, ?, ?)")) {
            ps.setString(1, id);
            ps.setString(2, tenantId);
            ps.setString(3, name);
            ps.executeUpdate();
        }
    }

    private static void insertAuditLog(Connection conn, String id, String tenantId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO tenant_audit_log (id, tenant_id, action, actor_email, summary, created_at)"
                        + " VALUES (?, ?, 'CREATE', 'rls@example.com', 'seed', now())")) {
            ps.setString(1, id);
            ps.setString(2, tenantId);
            ps.executeUpdate();
        }
    }

    private static void insertLedgerEntry(Connection conn, String id, String tenantId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO leave_type (id, tenant_id, name, color_key, accrual_model, annual_quota,"
                        + " accrual_amount, is_paid, carry_forward, requires_approval, created_at, updated_at)"
                        + " VALUES (?, ?, 'Seed Type', 'BLUE', 'NONE', 12, 1, true, false, false, now(), now())")) {
            ps.setString(1, "type-" + id);
            ps.setString(2, tenantId);
            ps.executeUpdate();
        }
        // Wave X (V3): leave_ledger_entry.employee_id is now backed by the
        // composite FK fk_leave_ledger_entry_employee_tenant, so the seed
        // employee must exist for real (previous runs used a phantom id that
        // only passed because no FK backstopped it).
        insertEmployee(conn, "emp-seed-" + id, tenantId);
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO leave_ledger_entry (id, tenant_id, employee_id, leave_type_id, bucket, type,"
                        + " days, year, created_at)"
                        + " VALUES (?, ?, ?, ?, 'QUOTA', 'ACCRUAL', 1, 2026, now())")) {
            ps.setString(1, id);
            ps.setString(2, tenantId);
            ps.setString(3, "emp-seed-" + id);
            ps.setString(4, "type-" + id);
            ps.executeUpdate();
        }
    }

    private static void insertEmployee(Connection conn, String id, String tenantId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO employee (id, tenant_id, first_name, last_name, employee_code,"
                        + " employment_status, employment_type, country, joining_date, eps_eligible, pf_exempt)"
                        + " VALUES (?, ?, 'Seed', 'Employee', ?, 'ACTIVE', 'FULL_TIME', 'IN', current_date, false, false)")) {
            ps.setString(1, id);
            ps.setString(2, tenantId);
            ps.setString(3, "E-" + id);
            ps.executeUpdate();
        }
    }
}
