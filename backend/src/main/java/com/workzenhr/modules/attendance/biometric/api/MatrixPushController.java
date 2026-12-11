package com.workzenhr.modules.attendance.biometric.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricEventService;
import com.workzenhr.modules.attendance.biometric.application.DirectPushService;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContextHolder;
import com.workzenhr.modules.attendance.biometric.application.MatrixSetEventParser;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Matrix COSEC push receiver (Wave BG), per the official "COSEC DEVICES PUSH
 * API GUIDE" (v1, July 2019). Mixed root + prefixed mappings (root paths are
 * serial-resolved by {@code VendorRootAuthFilter}; prefixed paths are
 * token-resolved by {@code VendorPrefixedAuthFilter}). Responses are
 * vendor-exact plain text; login forces {@code format=0} (text) — XML is a
 * documented limitation of this wave (the device remembers the login format
 * for every later response).
 *
 * <p>We never issue commands: poll always answers {@code cmd-avlbl=0} and no
 * enrollment/config commands are ever sent. Attendance events answer
 * {@code status=1} even when skipped/malformed (poison isolation — the
 * device cursor must advance); only technical failures answer
 * {@code status=0}.
 */
@RestController
public class MatrixPushController {

    private static final Logger LOG = LoggerFactory.getLogger(MatrixPushController.class);

    private final BiometricEventService eventService;
    private final DirectPushService directPushService;
    private final Clock clock;

    public MatrixPushController(BiometricEventService eventService,
                                DirectPushService directPushService,
                                Clock clock) {
        this.eventService = eventService;
        this.directPushService = directPushService;
        this.clock = clock;
    }

    /** Login: binds/touches the device and fixes poll cadence + text format. */
    @GetMapping(value = {"/login", "/api/v1/vendors/{token}/login"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> login(
            @PathVariable(required = false) String token,
            @RequestParam Map<String, String> params,
            HttpServletRequest request) {
        Optional<MachineAuthContext> machine = machineContext(request);
        String serial = serialOf(params, request);
        if (machine.isEmpty() || serial == null) {
            return fail();
        }
        try {
            if (token != null) {
                directPushService.ensurePrefixedBinding(machine.get(), serial);
            }
            directPushService.touchBySerial(machine.get(), serial);
            return ok("poll-interval=5 poll-duration=5 poll-count=3 status=1 format=0");
        } catch (RuntimeException ex) {
            LOG.warn("Matrix login failed for serial {}: {}", serial, ex.getMessage());
            return fail();
        }
    }

    /** Command poll: always no-command (enrollment is out of scope). */
    @GetMapping(value = {"/poll", "/api/v1/vendors/{token}/poll"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> poll(
            @PathVariable(required = false) String token,
            HttpServletRequest request) {
        return ok("cmd-avlbl=0 status=1");
    }

    /** Event push: attendance events (101/105) ingest; everything else ACKs. */
    @GetMapping(value = {"/setevent", "/api/v1/vendors/{token}/setevent"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> setEvent(
            @PathVariable(required = false) String token,
            @RequestParam Map<String, String> params,
            HttpServletRequest request) {
        Optional<MachineAuthContext> machine = machineContext(request);
        String serial = serialOf(params, request);
        if (machine.isEmpty() || serial == null) {
            return fail();
        }
        try {
            if (token != null) {
                directPushService.ensurePrefixedBinding(machine.get(), serial);
            }
            ZoneId zone = directPushService.zoneOf(machine.get().tenantId());
            MatrixSetEventParser.Result parsed = MatrixSetEventParser.parse(
                    params, serial, zone, request.getQueryString());
            if (parsed.malformed() > 0) {
                LOG.warn("Matrix setevent malformed for serial {}: {} (ACKed)", serial, parsed.reason());
            } else if (!parsed.attendanceEvent()) {
                LOG.debug("Matrix setevent non-attendance for serial {}: {}", serial, parsed.reason());
            }
            parsed.event().ifPresent(event -> eventService.ingestBatch(machine.get(),
                    new IngestBatchRequest(List.of(event))));
            return ok("status=1");
        } catch (BusinessException ex) {
            LOG.warn("Matrix setevent rejected for serial {}: {}", serial, ex.getMessage());
            return fail();
        } catch (RuntimeException ex) {
            LOG.warn("Matrix setevent failed for serial {}: {}", serial, ex.getMessage());
            return fail();
        }
    }

    /** Datetime sync (config-id=1): tenant-zone device clock in the doc format. */
    @GetMapping(value = {"/getconfig", "/api/v1/vendors/{token}/getconfig"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getConfig(
            @PathVariable(required = false) String token,
            @RequestParam Map<String, String> params,
            HttpServletRequest request) {
        Optional<MachineAuthContext> machine = machineContext(request);
        if (machine.isEmpty()) {
            return fail();
        }
        try {
            ZoneId zone = directPushService.zoneOf(machine.get().tenantId());
            ZonedDateTime now = ZonedDateTime.ofInstant(clock.instant(), zone);
            LocalDateTime local = now.toLocalDateTime();
            String body = String.format(
                    "config-id=1 year=%04d month=%02d date=%02d hour=%02d minute=%02d second=%02d status=1",
                    local.getYear(), local.getMonthValue(), local.getDayOfMonth(),
                    local.getHour(), local.getMinute(), local.getSecond());
            return ok(body);
        } catch (RuntimeException ex) {
            LOG.warn("Matrix getconfig failed: {}", ex.getMessage());
            return fail();
        }
    }

    /** Command fetch: no commands ever issued (enrollment out of scope). */
    @GetMapping(value = {"/getcmd", "/api/v1/vendors/{token}/getcmd"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getCmd(
            @PathVariable(required = false) String token,
            HttpServletRequest request) {
        return ok("cmd-avlbl=0 status=1");
    }

    /** Command result upload: ACK (we issue no commands). */
    @GetMapping(value = {"/updatecmd", "/api/v1/vendors/{token}/updatecmd"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> updateCmd(
            @PathVariable(required = false) String token,
            HttpServletRequest request) {
        return ok("status=1");
    }

    /** Config update ACK: config pushes are not accepted this wave. */
    @GetMapping(value = {"/updateconfig", "/api/v1/vendors/{token}/updateconfig"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> updateConfig(
            @PathVariable(required = false) String token,
            HttpServletRequest request) {
        return ok("status=1");
    }

    // -- helpers ---------------------------------------------------------------

    private static Optional<MachineAuthContext> machineContext(HttpServletRequest request) {
        Object attribute = request.getAttribute("machineContext");
        if (attribute instanceof MachineAuthContext machine) {
            return Optional.of(machine);
        }
        return MachineAuthContextHolder.current();
    }

    private static String serialOf(Map<String, String> params, HttpServletRequest request) {
        String serial = params == null ? null : params.get("serial-no");
        if (serial == null || serial.isBlank()) {
            serial = request.getParameter("serial-no");
        }
        return serial == null || serial.isBlank() ? null : serial.trim();
    }

    private static ResponseEntity<String> ok(String body) {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(body);
    }

    private static ResponseEntity<String> fail() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body("status=0");
    }
}
