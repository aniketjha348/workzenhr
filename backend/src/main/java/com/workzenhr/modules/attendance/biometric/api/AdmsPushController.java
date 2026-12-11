package com.workzenhr.modules.attendance.biometric.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.AdmsAttlogParser;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricEventService;
import com.workzenhr.modules.attendance.biometric.application.DirectPushService;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * ZKTeco/eSSL ADMS push receiver (Wave BG), per the official "Attendance
 * PUSH Communication Protocol" (2024-07-12). Mixed root + prefixed mappings:
 * root {@code /iclock/**} (serial-resolved by {@code VendorRootAuthFilter})
 * and prefixed {@code /api/v1/vendors/{token}/iclock/**} (token-resolved by
 * {@code VendorPrefixedAuthFilter}). Responses are vendor-exact plain text —
 * ADMS devices do not parse the shared JSON envelope.
 *
 * <p>Only attendance logs ({@code table=ATTLOG}) become punches. All other
 * tables (OPERLOG, BIODATA templates, FINGERTMP...) are ACKed and discarded:
 * enrollment/template payloads are never stored (privacy rule). A malformed
 * batch still ACKs (poison lines are logged + counted) so the device upload
 * cursor advances; technical failures answer 403 {@code ERROR}.
 */
@RestController
public class AdmsPushController {

    private static final Logger LOG = LoggerFactory.getLogger(AdmsPushController.class);

    private final BiometricEventService eventService;
    private final DirectPushService directPushService;
    private final Clock clock;

    public AdmsPushController(BiometricEventService eventService,
                              DirectPushService directPushService,
                              Clock clock) {
        this.eventService = eventService;
        this.directPushService = directPushService;
        this.clock = clock;
    }

    /** Handshake: GET /iclock/cdata?SN=<serial>&options=all -> option lines. */
    @GetMapping(value = {"/iclock/cdata", "/api/v1/vendors/{token}/iclock/cdata"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> handshake(
            @PathVariable(required = false) String token,
            @RequestParam(required = false) String sn,
            @RequestParam(name = "SN", required = false) String snUpper,
            HttpServletRequest request) {
        String serial = firstNonBlank(snUpper, sn, request.getParameter("SN"));
        Optional<MachineAuthContext> machine = machineContext(request);
        if (machine.isEmpty() || serial == null) {
            return error();
        }
        try {
            ZoneId zone = directPushService.zoneOf(machine.get().tenantId());
            directPushService.touchBySerial(machine.get(), serial);
            return ok(handshakeBody(serial, zone));
        } catch (RuntimeException ex) {
            LOG.warn("ADMS handshake failed for serial {}: {}", serial, ex.getMessage());
            return error();
        }
    }

    /** Data push: POST /iclock/cdata?SN=&table=ATTLOG&Stamp= -> "OK: <stamp>". */
    @PostMapping(value = {"/iclock/cdata", "/api/v1/vendors/{token}/iclock/cdata"},
            produces = MediaType.TEXT_PLAIN_VALUE, consumes = MediaType.ALL_VALUE)
    public ResponseEntity<String> pushData(
            @PathVariable(required = false) String token,
            @RequestParam(name = "SN", required = false) String sn,
            @RequestParam(name = "sn", required = false) String snLower,
            @RequestParam(required = false) String table,
            @RequestParam(name = "Stamp", required = false) String stamp,
            @RequestParam(name = "stamp", required = false) String stampLower,
            @RequestBody(required = false) String body,
            HttpServletRequest request) {
        String serial = firstNonBlank(sn, snLower, request.getParameter("SN"));
        String stampEcho = firstNonBlank(stamp, stampLower);
        Optional<MachineAuthContext> machine = machineContext(request);
        if (machine.isEmpty() || serial == null) {
            return error();
        }
        String tableName = table == null ? "" : table.trim().toUpperCase(Locale.ROOT);
        if (!"ATTLOG".equals(tableName)) {
            // OPERLOG / options / BIODATA / FINGERTMP / user tables: ACK and
            // discard. Template payloads are never stored (Wave BG privacy rule).
            LOG.debug("ADMS non-attendance table {} ACK-discarded ({} chars)", tableName,
                    body == null ? 0 : body.length());
            return ok("OK");
        }
        try {
            if (token != null) {
                directPushService.ensurePrefixedBinding(machine.get(), serial);
            }
            ZoneId zone = directPushService.zoneOf(machine.get().tenantId());
            AdmsAttlogParser.Result parsed = AdmsAttlogParser.parse(body, serial, zone);
            if (parsed.events().isEmpty()) {
                // Poison-only (or empty) batch: still ACK so the device cursor advances.
                LOG.warn("ADMS ATTLOG for serial {}: 0 valid lines, {} malformed (ACKed)", serial, parsed.malformed());
                return ok("OK: " + (stampEcho == null ? "" : stampEcho));
            }
            eventService.ingestBatch(machine.get(),
                    new IngestBatchRequest(parsed.events()));
            if (parsed.malformed() > 0) {
                LOG.warn("ADMS ATTLOG for serial {}: {} malformed lines skipped", serial, parsed.malformed());
            }
            return ok("OK: " + (stampEcho == null ? "" : stampEcho));
        } catch (BusinessException ex) {
            LOG.warn("ADMS ATTLOG rejected for serial {}: {}", serial, ex.getMessage());
            return error();
        } catch (RuntimeException ex) {
            LOG.warn("ADMS ATTLOG failed for serial {}: {}", serial, ex.getMessage());
            return error();
        }
    }

    /** Liveness probe -> OK (also touches device last-seen). */
    @GetMapping(value = {"/iclock/ping", "/api/v1/vendors/{token}/iclock/ping"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> ping(
            @PathVariable(required = false) String token,
            @RequestParam(name = "SN", required = false) String sn,
            @RequestParam(name = "sn", required = false) String snLower,
            HttpServletRequest request) {
        String serial = firstNonBlank(sn, snLower, request.getParameter("SN"));
        machineContext(request).ifPresent(machine -> {
            if (serial != null) {
                directPushService.touchBySerial(machine, serial);
            }
        });
        return ok("OK");
    }

    /** Command poll: we never issue commands -> OK. */
    @GetMapping(value = {"/iclock/getrequest", "/api/v1/vendors/{token}/iclock/getrequest"},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getRequest(
            @PathVariable(required = false) String token,
            HttpServletRequest request) {
        return ok("OK");
    }

    /** Device command result upload: ACK and discard (we issue no commands). */
    @PostMapping(value = {"/iclock/devicecmd", "/api/v1/vendors/{token}/iclock/devicecmd"},
            produces = MediaType.TEXT_PLAIN_VALUE, consumes = MediaType.ALL_VALUE)
    public ResponseEntity<String> deviceCmd(
            @PathVariable(required = false) String token,
            @RequestBody(required = false) String body,
            HttpServletRequest request) {
        LOG.debug("ADMS devicecmd ACK-discarded ({} chars)", body == null ? 0 : body.length());
        return ok("OK");
    }

    // -- helpers ---------------------------------------------------------------

    private String handshakeBody(String serial, ZoneId zone) {
        double offsetHours = ZonedDateTime.ofInstant(clock.instant(), zone)
                .getOffset().getTotalSeconds() / 3600.0;
        String timeZone = trimDecimal(offsetHours);
        return "GET OPTION FROM: " + serial + "\n"
                + "ATTLOGStamp=None\n"
                + "OPERLOGStamp=9999\n"
                + "ATTPHOTOStamp=None\n"
                + "ErrorDelay=30\n"
                + "Delay=10\n"
                + "TransTimes=00:00;14:05\n"
                + "TransInterval=1\n"
                + "TransFlag=TransData AttLog OpLog AttPhoto EnrollUser ChgUser EnrollFP ChgFP UserPic\n"
                + "TimeZone=" + timeZone + "\n"
                + "Realtime=1\n"
                + "Encrypt=None\n";
    }

    private static String trimDecimal(double value) {
        if (value == Math.rint(value)) {
            return Long.toString(Math.round(value));
        }
        return Double.toString(value);
    }

    private static Optional<MachineAuthContext> machineContext(HttpServletRequest request) {
        Object attribute = request.getAttribute("machineContext");
        if (attribute instanceof MachineAuthContext machine) {
            return Optional.of(machine);
        }
        return MachineAuthContextHolder.current();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static ResponseEntity<String> ok(String body) {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(body);
    }

    private static ResponseEntity<String> error() {
        return ResponseEntity.status(403).contentType(MediaType.TEXT_PLAIN).body("ERROR");
    }
}
