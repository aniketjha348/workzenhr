package com.workzenhr.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.attendance.biometric.application.AdmsAttlogParser;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricEventService;
import com.workzenhr.modules.attendance.biometric.application.BiometricDeviceService;
import com.workzenhr.modules.attendance.biometric.application.BiometricMappingService;
import com.workzenhr.modules.attendance.biometric.application.BiometricActorContext;
import com.workzenhr.modules.attendance.biometric.application.DirectPushService;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.HikvisionEventParser;
import com.workzenhr.modules.attendance.biometric.application.MatrixSetEventParser;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * Live proof of the Wave BG vendor direct-push receivers against real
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
 * <p>Flow: register device (ADMS model) + mapping -> official-format ATTLOG
 * line parsed and ingested via the root-mode serial binding (system
 * "Direct push" connector created lazily) -> applies exactly one BIOMETRIC
 * attendance row -> identical replay is a DUPLICATE. Matrix: setevent params
 * parsed -> prefixed binding ensures the device link -> applies. Ambiguity:
 * the same serial seeded in a second tenant makes root resolution reject
 * (empty) instead of guessing.
 *
 * <p>This proves the PLATFORM CONTRACT with official-format payloads. It is
 * not evidence of physical-device compatibility — see
 * docs/biometric/BIOMETRIC_VENDOR_COMPATIBILITY.md.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class VendorPushIntegrationTest {

    private static String url;
    private static String user;
    private static String password;

    private static final String SUFFIX = Long.toString(System.nanoTime(), 36);
    private static final String TENANT = "vpT" + SUFFIX;
    private static final String TENANT2 = "vpT2" + SUFFIX;
    private static final String EMPLOYEE = "vpEmp-" + SUFFIX;
    private static final String EMPLOYEE2 = "vpEmp2-" + SUFFIX;
    private static final String EMPLOYEE_CODE = "VP-" + SUFFIX;
    private static final String EMPLOYEE2_CODE = "VP2-" + SUFFIX;
    private static final String ADMS_SERIAL = "VP-SN-" + SUFFIX;
    private static final String MATRIX_SERIAL = "VP-MX-" + SUFFIX;
    private static final String HIKVISION_SERIAL = "VP-HK-" + SUFFIX;
    private static final String EMPLOYEE3 = "vpEmp3-" + SUFFIX;
    private static final String EMPLOYEE3_CODE = "VP3-" + SUFFIX;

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
            insertTenant(conn, TENANT, "vp-" + SUFFIX);
            insertTenant(conn, TENANT2, "vp2-" + SUFFIX);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO employee (id, tenant_id, first_name, last_name, employee_code,"
                            + " employment_status, employment_type, country, joining_date, eps_eligible, pf_exempt)"
                            + " VALUES (?, ?, 'Vendor', 'Push', ?, 'ACTIVE', 'FULL_TIME', 'IN', current_date, false, false)")) {
                ps.setString(1, EMPLOYEE);
                ps.setString(2, TENANT);
                ps.setString(3, EMPLOYEE_CODE);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO employee (id, tenant_id, first_name, last_name, employee_code,"
                            + " employment_status, employment_type, country, joining_date, eps_eligible, pf_exempt)"
                            + " VALUES (?, ?, 'Vendor', 'Push2', ?, 'ACTIVE', 'FULL_TIME', 'IN', current_date, false, false)")) {
                ps.setString(1, EMPLOYEE2);
                ps.setString(2, TENANT);
                ps.setString(3, EMPLOYEE2_CODE);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO employee (id, tenant_id, first_name, last_name, employee_code,"
                            + " employment_status, employment_type, country, joining_date, eps_eligible, pf_exempt)"
                            + " VALUES (?, ?, 'Vendor', 'Push3', ?, 'ACTIVE', 'FULL_TIME', 'IN', current_date, false, false)")) {
                ps.setString(1, EMPLOYEE3);
                ps.setString(2, TENANT);
                ps.setString(3, EMPLOYEE3_CODE);
                ps.executeUpdate();
            }
        }
    }

    private static void insertTenant(Connection conn, String tenantId, String slug) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO tenant (id, slug, name, owner_email, owner_name, timezone, brand_color,"
                        + " status, allow_cross_year_leave, domain_verified, leave_year_start_month,"
                        + " leave_year_type, created_at, updated_at)"
                        + " VALUES (?, ?, 'Vendor Push Tenant', 'vp@example.com', 'VP Owner', 'Asia/Kolkata', '#000000',"
                        + " 'ACTIVE', false, false, 4, 'CALENDAR', now(), now())")) {
            ps.setString(1, tenantId);
            ps.setString(2, slug);
            ps.executeUpdate();
        }
    }

    @Autowired private BiometricDeviceService deviceService;
    @Autowired private com.workzenhr.modules.attendance.biometric.application.BiometricConnectorService connectorService;
    @Autowired private BiometricMappingService mappingService;
    @Autowired private BiometricEventService eventService;
    @Autowired private DirectPushService directPushService;

    @Test
    void admsAttlogAppliesOnceViaRootSerialBinding() {
        var actor = new BiometricActorContext(TENANT, "vp@example.com", "HR_ADMIN");

        var device = deviceService.createDevice(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest(
                        "bio-model-zkteco-adms", ADMS_SERIAL, "Gate A", "HQ", null, null, null, null, null));
        assertThat(device.id()).isNotBlank();
        mappingService.upsertMapping(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest(
                        device.id(), "DEV001", EMPLOYEE, null));

        // Official-format ATTLOG line (doc shape), parsed then ingested through
        // the root-mode binding (system connector created lazily).
        ZoneId zone = ZoneId.of("Asia/Kolkata");
        var parsed = AdmsAttlogParser.parse(
                "DEV001\t2026-12-08 09:15:00\t0\t1\t0\n", ADMS_SERIAL, zone);
        assertThat(parsed.events()).hasSize(1);

        Optional<DirectPushService.DirectPushBinding> binding =
                directPushService.resolveBySerial(ADMS_SERIAL);
        assertThat(binding).isPresent();
        assertThat(binding.get().machine().tenantId()).isEqualTo(TENANT);
        assertThat(binding.get().deviceId()).isEqualTo(device.id());

        MachineAuthContext machine = binding.get().machine();
        var first = eventService.ingestBatch(machine, new IngestBatchRequest(parsed.events()));
        assertThat(first.applied()).isEqualTo(1);
        assertThat(first.results().get(0).status()).isEqualTo("APPLIED");
        assertThat(countAttendanceRows()).isEqualTo(1);
        assertThat(singleAttendanceSource()).isEqualTo("BIOMETRIC");

        // Identical replay -> DUPLICATE, still exactly one attendance row.
        // (Run inside the machine binding so RLS tenant scope applies.)
        var replay = eventService.ingestBatch(machine, new IngestBatchRequest(parsed.events()));
        assertThat(replay.duplicates()).isEqualTo(1);
        assertThat(countAttendanceRows()).isEqualTo(1);
    }

    @Test
    void matrixSetEventAppliesViaPrefixedBinding() {
        var actor = new BiometricActorContext(TENANT, "vp@example.com", "HR_ADMIN");

        var device = deviceService.createDevice(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest(
                        "bio-model-matrix-http", MATRIX_SERIAL, "Gate B", "HQ", null, null, null, null, null));
        mappingService.upsertMapping(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest(
                        device.id(), "EMP100", EMPLOYEE2, null));

        // Prefixed mode: a REAL connector row (token-derived machine context);
        // ensurePrefixedBinding links the unbound device to that connector.
        var connector = connectorService.createConnector(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorCreateRequest(
                        "MX-PC-" + SUFFIX, null, null));
        var minted = connectorService.mintToken(actor, connector.id());
        var authenticated = connectorService.authenticateByTokenHash(
                new com.workzenhr.modules.attendance.biometric.application.ConnectorTokenService()
                        .hashToken(minted.token()));
        assertThat(authenticated).isPresent();
        MachineAuthContext machine = MachineAuthContext.of(TENANT, authenticated.get().getId());
        var binding = directPushService.ensurePrefixedBinding(machine, MATRIX_SERIAL);
        assertThat(binding.deviceId()).isEqualTo(device.id());

        Map<String, String> params = new LinkedHashMap<>();
        params.put("device-type", "2");
        params.put("serial-no", MATRIX_SERIAL);
        params.put("seq-no", "777");
        params.put("evt_id", "101");
        params.put("date-dd", "09");
        params.put("date-mm", "12");
        params.put("date-yyyy", "2026");
        params.put("time-hh", "09");
        params.put("time-mm", "20");
        params.put("time-ss", "00");
        params.put("field-1", "101");
        params.put("field-2", "EMP100");
        params.put("field-3", "32");
        params.put("field-4", "0");
        params.put("field-5", "1");

        var parsed = MatrixSetEventParser.parse(params, MATRIX_SERIAL, ZoneId.of("Asia/Kolkata"), null);
        assertThat(parsed.event()).isPresent();

        var result = eventService.ingestBatch(machine,
                new IngestBatchRequest(List.of(parsed.event().orElseThrow())));
        // EMPLOYEE2 is dedicated to this test (order-independent); the 2026-12-09
        // punch must APPLY on its own day with no open-session interference.
        assertThat(result.results().get(0).status()).isEqualTo("APPLIED");
    }

    @Test
    void hikvisionNotificationAppliesOnceViaPrefixedBinding() {
        var actor = new BiometricActorContext(TENANT, "vp@example.com", "HR_ADMIN");

        var device = deviceService.createDevice(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest(
                        "bio-model-hikvision-isapi", HIKVISION_SERIAL, "Gate C", "HQ", null, null, null, null, null));
        mappingService.upsertMapping(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest(
                        device.id(), "HIK100", EMPLOYEE3, null));

        // Real connector row + token-authenticated machine context (prefixed mode).
        var connector = connectorService.createConnector(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorCreateRequest(
                        "HK-PC-" + SUFFIX, null, null));
        var minted = connectorService.mintToken(actor, connector.id());
        var authenticated = connectorService.authenticateByTokenHash(
                new com.workzenhr.modules.attendance.biometric.application.ConnectorTokenService()
                        .hashToken(minted.token()));
        assertThat(authenticated).isPresent();
        MachineAuthContext machine = MachineAuthContext.of(TENANT, authenticated.get().getId());
        var binding = directPushService.ensurePrefixedBinding(machine, HIKVISION_SERIAL);
        assertThat(binding.deviceId()).isEqualTo(device.id());

        // Official-format AccessControllerEvent notification (JSON param format).
        String body = """
                {"eventType":"AccessControllerEvent","AccessControllerEvent":{
                  "majorEventType":5,"subEventType":75,
                  "time":"2026-12-09T09:30:00+05:30",
                  "employeeNoString":"HIK100","currentVerifyMode":"face",
                  "serialNo":9001,"attendanceStatus":"checkIn"}}
                """;
        var parsed = HikvisionEventParser.parse(body, HIKVISION_SERIAL, ZoneId.of("Asia/Kolkata"));
        assertThat(parsed.events()).hasSize(1);
        assertThat(parsed.events().get(0).externalEventId()).isEqualTo("hik-9001");

        var result = eventService.ingestBatch(machine,
                new IngestBatchRequest(parsed.events()));
        assertThat(result.results().get(0).status()).isEqualTo("APPLIED");

        // Same notification replayed -> DUPLICATE via external id hik-9001.
        var replay = eventService.ingestBatch(machine,
                new IngestBatchRequest(parsed.events()));
        assertThat(replay.results().get(0).status()).isEqualTo("DUPLICATE");
    }

    @Test
    void ambiguousSerialAcrossTenantsIsRejectedNotGuessed() throws Exception {
        // Self-contained serial (order-independent): one device in TENANT via the
        // admin service, the same serial seeded in TENANT2 via superuser JDBC.
        var actor = new BiometricActorContext(TENANT, "vp@example.com", "HR_ADMIN");
        String serial = "VP-AMB-" + SUFFIX;
        deviceService.createDevice(actor,
                new com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest(
                        "bio-model-zkteco-adms", serial, "Amb A", "HQ", null, null, null, null, null));
        // Superuser JDBC bypasses RLS; the per-tenant unique allows the duplicate by design.
        try (Connection conn = DriverManager.getConnection(url, user, password);
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO biometric_devices (id, tenant_id, model_id, serial_number, status,"
                             + " punch_policy, auto_map_by_employee_code, created_at, updated_at)"
                             + " VALUES (?, ?, 'bio-model-zkteco-adms', ?, 'REGISTERED',"
                             + " 'FIRST_IN_THEN_OUT', false, now(), now())")) {
            ps.setString(1, "vp-dev-" + UUID.randomUUID());
            ps.setString(2, TENANT2);
            ps.setString(3, serial);
            ps.executeUpdate();
        }
        assertThat(directPushService.resolveBySerial(serial)).isEmpty();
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
                "SELECT source FROM attendance_record WHERE tenant_id = ? AND employee_id = ? AND date = DATE '2026-12-08'",
                String.class, TENANT, EMPLOYEE);
        assertThat(sources).hasSize(1);
        return sources.get(0);
    }
}
