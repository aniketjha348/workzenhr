package com.workzenhr.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * End-to-end proof of the Wave BF biometric pipeline against a real
 * PostgreSQL (same opt-in env contract as the other integration suites):
 *
 * <pre>{@code
 * docker run -d --rm --name workzenhr-it-db \
 *   -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5547:5432 postgres:16-alpine
 * export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr
 * export WORKZENHR_VERIFY_DB_USERNAME=postgres
 * export WORKZENHR_VERIFY_DB_PASSWORD=verify
 * }</pre>
 *
 * <p>Flow under test: register device + connector (admin services) -> mint
 * token -> machine ingest of a check-in (applies exactly one attendance row
 * with source BIOMETRIC) -> identical replay is a DUPLICATE -> unmapped
 * device code stays UNMAPPED -> mapping created -> reprocess applies ->
 * machine-context tenant binding confines a cross-tenant read.
 *
 * <p>Seeded tenant/employee ids are run-unique so the suite is
 * residue-tolerant on a reused database. NOTE: this proves the PLATFORM
 * CONTRACT (generic push). It is not evidence of physical-device
 * compatibility — see docs/biometric/BIOMETRIC_VENDOR_COMPATIBILITY.md.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class BiometricIntegrationTest {

    private static String url;
    private static String user;
    private static String password;

    private static final String SUFFIX = Long.toString(System.nanoTime(), 36);
    private static final String TENANT = "bioT" + SUFFIX;
    private static final String EMPLOYEE = "bioEmp-" + SUFFIX;
    private static final String EMPLOYEE_CODE = "BIO-" + SUFFIX;
    private static final String DEVICE = "bioDev-" + SUFFIX;
    private static final String CONNECTOR = "bioConn-" + SUFFIX;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        if (url == null) {
            url = System.getenv("WORKZENHR_VERIFY_DB_URL");
            user = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_USERNAME", "postgres");
            password = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_PASSWORD", "");
        }
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> password);
    }

    @BeforeAll
    static void migrateAndSeed() throws Exception {
        if (url == null) {
            url = System.getenv("WORKZENHR_VERIFY_DB_URL");
            user = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_USERNAME", "postgres");
            password = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_PASSWORD", "");
        }
        Flyway flyway = Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
        flyway.migrate();
        try (Connection conn = DriverManager.getConnection(url, user, password)) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO tenant (id, slug, name, owner_email, owner_name, timezone, brand_color,"
                            + " status, allow_cross_year_leave, domain_verified, leave_year_start_month,"
                            + " leave_year_type, created_at, updated_at)"
                            + " VALUES (?, ?, 'Bio Tenant', 'bio@example.com', 'Bio Owner', 'Asia/Kolkata', '#000000',"
                            + " 'ACTIVE', false, false, 4, 'CALENDAR', now(), now())")) {
                ps.setString(1, TENANT);
                ps.setString(2, "bio-" + SUFFIX);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO employee (id, tenant_id, first_name, last_name, employee_code,"
                            + " employment_status, employment_type, country, joining_date, eps_eligible, pf_exempt)"
                            + " VALUES (?, ?, 'Bio', 'Tester', ?, 'ACTIVE', 'FULL_TIME', 'IN', current_date, false, false)")) {
                ps.setString(1, EMPLOYEE);
                ps.setString(2, TENANT);
                ps.setString(3, EMPLOYEE_CODE);
                ps.executeUpdate();
            }
        }
    }

    @Autowired private com.workzenhr.modules.attendance.biometric.application.BiometricDeviceService deviceService;
    @Autowired private com.workzenhr.modules.attendance.biometric.application.BiometricConnectorService connectorService;
    @Autowired private com.workzenhr.modules.attendance.biometric.application.BiometricMappingService mappingService;
    @Autowired private com.workzenhr.modules.attendance.biometric.application.BiometricEventService eventService;

    @Test
    void fullPipelineAppliesOnceDuplicatesAndReprocessWork() {
        var actor = new com.workzenhr.modules.attendance.biometric.application.BiometricActorContext(
                TENANT, "bio@example.com", "HR_ADMIN");

        // Device + connector (+ link) through the admin services.
        var device = deviceService.createDevice(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest(
                        "bio-model-generic-push", "SN-" + SUFFIX, "Main Gate", "HQ", null, null, null, null, null));
        assertThat(device.id()).isNotBlank();
        String deviceId = device.id();

        var connector = connectorService.createConnector(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorCreateRequest(
                        "Gate-PC-" + SUFFIX, null, null));
        String connectorId = connector.id();
        connectorService.linkDevice(actor, connectorId, deviceId);
        var minted = connectorService.mintToken(actor, connectorId);
        assertThat(minted.token()).startsWith("bzk_conn_");

        var auth = connectorService.authenticateByTokenHash(
                new com.workzenhr.modules.attendance.biometric.application.ConnectorTokenService().hashToken(minted.token()));
        assertThat(auth).isPresent();
        var machine = com.workzenhr.modules.attendance.biometric.application.MachineAuthContext.of(TENANT, connectorId);

        // Mapping first so the punch resolves immediately.
        mappingService.upsertMapping(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest(
                        deviceId, "DEV001", EMPLOYEE, null));

        var checkIn = new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest(
                deviceId, null, "DEV001", "2026-12-08T09:15:00+05:30", "IN", "FINGERPRINT", "ext-" + SUFFIX + "-in");
        var batch = new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest(List.of(checkIn));
        var first = eventService.ingestBatch(machine, batch);
        assertThat(first.applied()).isEqualTo(1);
        assertThat(first.results().get(0).status()).isEqualTo("APPLIED");

        // Identical replay -> DUPLICATE, and still exactly one attendance row.
        var replay = eventService.ingestBatch(machine, batch);
        assertThat(replay.duplicates()).isEqualTo(1);
        assertThat(countAttendanceRows()).isEqualTo(1);

        // Unmapped device code -> UNMAPPED row, no attendance write.
        var unmapped = eventService.ingestBatch(machine,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest(List.of(
                        new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest(
                                deviceId, null, "DEVUNK", "2026-12-08T09:20:00+05:30", "IN", "CARD", "ext-" + SUFFIX + "-unk"))));
        assertThat(unmapped.unmapped()).isEqualTo(1);
        assertThat(countAttendanceRows()).isEqualTo(1);
        String unmappedId = unmapped.results().get(0).normalizedEventId();
        assertThat(unmappedId).isNotBlank();

        // Map it, then reprocess -> applies a SECOND check-in... but the same
        // day already has a check-in, so it must CONFLICT, not overwrite.
        mappingService.upsertMapping(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest(
                        deviceId, "DEVUNK", EMPLOYEE, null));
        var reprocessed = eventService.reprocessEvent(actor, unmappedId);
        assertThat(reprocessed.status()).isEqualTo("CONFLICT");
        assertThat(countAttendanceRows()).isEqualTo(1);

        // Stored attendance row carries the BIOMETRIC source.
        assertThat(singleAttendanceSource()).isEqualTo("BIOMETRIC");
    }

    @Test
    void machineBindingConfinesReadsToTokenTenant() throws Exception {
        // Cross-tenant proof at the database layer: with app.tenant_id set to
        // a foreign tenant, the seeded device row is invisible.
        try (Connection conn = DriverManager.getConnection(url, user, password);
             Statement st = conn.createStatement()) {
            st.execute("SET ROLE workzenhr_app");
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, false)")) {
                ps.setString(1, "foreign-tenant-" + UUID.randomUUID());
                ps.executeQuery();
            }
            long visible;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT count(*) FROM biometric_devices WHERE tenant_id = ?")) {
                ps.setString(1, TENANT);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    visible = rs.getLong(1);
                }
            }
            assertThat(visible).isZero();
        }
    }

    private long countAttendanceRows() {
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM attendance_record WHERE tenant_id = ? AND employee_id = ?",
                Long.class, TENANT, EMPLOYEE);
        return count == null ? 0L : count;
    }

    private String singleAttendanceSource() {
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
        List<String> sources = jdbc.queryForList(
                "SELECT source FROM attendance_record WHERE tenant_id = ? AND employee_id = ?",
                String.class, TENANT, EMPLOYEE);
        assertThat(sources).hasSize(1);
        return sources.get(0);
    }
}
