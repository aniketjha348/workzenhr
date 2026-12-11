package com.workzenhr.modules.attendance.biometric.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricEventService;
import com.workzenhr.modules.attendance.biometric.application.DirectPushService;
import com.workzenhr.modules.attendance.biometric.application.HikvisionEventParser;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hikvision direct-push receiver (Wave BH), prefixed mode only.
 *
 * <p>Hikvision terminals configured with an HTTP host notification
 * ({@code /ISAPI/Event/notification/httpHosts}, official ISAPI) POST
 * AccessControllerEvent payloads to a listener URL. The device's configured
 * URL may carry any path, so we use the prefixed mount
 * {@code /api/v1/vendors/{connectorToken}/hikvision/events}: the path token
 * authenticates exactly like the connector tokens elsewhere (tenant derives
 * from the connector row server-side — never from the payload).
 *
 * <p>The device serial comes from the {@code ?serial=} query parameter the
 * operator adds to the httpHost URL (the ISAPI notification payload itself
 * carries no device serial). {@link DirectPushService#ensurePrefixedBinding}
 * verifies the serial belongs to this tenant and auto-links it to the token's
 * connector when unbound; a device bound to another connector is rejected.
 *
 * <p>Responses: the device's HTTP-listener mode only needs a 2xx to consider
 * the notification delivered, so success (including poison-event ACKs) is
 * {@code 200 status=1} plain text; technical/auth failures are
 * {@code 200 status=0} so the device log shows the rejection without a
 * transport error storm. JSON or XML payloads are both accepted
 * (parameterFormatType on the device chooses).
 */
@RestController
public class HikvisionPushController {

    private static final Logger LOG = LoggerFactory.getLogger(HikvisionPushController.class);

    private final BiometricEventService eventService;
    private final DirectPushService directPushService;

    public HikvisionPushController(BiometricEventService eventService,
                                   DirectPushService directPushService) {
        this.eventService = eventService;
        this.directPushService = directPushService;
    }

    @PostMapping(value = "/api/v1/vendors/{token}/hikvision/events",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.TEXT_XML_VALUE,
                    MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_PLAIN_VALUE,
                    MediaType.MULTIPART_FORM_DATA_VALUE},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> receiveEvents(
            @PathVariable String token,
            @RequestParam Map<String, String> params,
            @RequestBody(required = false) String body,
            HttpServletRequest request) {
        Optional<MachineAuthContext> machine = machineContext(request);
        String serial = serialOf(params, request);
        if (machine.isEmpty() || serial == null) {
            return fail();
        }
        try {
            directPushService.ensurePrefixedBinding(machine.get(), serial);
            ZoneId zone = directPushService.zoneOf(machine.get().tenantId());
            HikvisionEventParser.Result parsed = HikvisionEventParser.parse(body, serial, zone);
            if (parsed.malformed() > 0) {
                LOG.warn("Hikvision events malformed for serial {}: {} malformed, {} skipped (ACKed)",
                        serial, parsed.malformed(), parsed.skipped());
            } else if (parsed.skipped() > 0) {
                LOG.debug("Hikvision events for serial {}: {} non-attendance skipped (counted)",
                        serial, parsed.skipped());
            }
            if (!parsed.events().isEmpty()) {
                eventService.ingestBatch(machine.get(), new IngestBatchRequest(parsed.events()));
            }
            directPushService.touchBySerial(machine.get(), serial);
            return ok("status=1");
        } catch (BusinessException ex) {
            LOG.warn("Hikvision push rejected for serial {}: {}", serial, ex.getMessage());
            return fail();
        } catch (RuntimeException ex) {
            LOG.warn("Hikvision push failed for serial {}: {}", serial, ex.getMessage());
            return fail();
        }
    }

    private static Optional<MachineAuthContext> machineContext(HttpServletRequest request) {
        Object attribute = request.getAttribute("machineContext");
        if (attribute instanceof MachineAuthContext machine) {
            return Optional.of(machine);
        }
        return MachineAuthContextHolder.current();
    }

    private static String serialOf(Map<String, String> params, HttpServletRequest request) {
        String serial = params == null ? null : params.get("serial");
        if (serial == null || serial.isBlank()) {
            serial = request.getParameter("serial");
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
