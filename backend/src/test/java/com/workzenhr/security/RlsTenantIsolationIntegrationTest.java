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
