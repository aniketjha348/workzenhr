package com.workzenhr.modules.attendance.biometric.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.HeartbeatRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchResponseDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricEventService;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContextHolder;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Machine surface /api/v1/device/** (Wave BF): connector-token authenticated
 * by {@link ConnectorAuthFilter}; tenant/connector come ONLY from the token
 * row. A payload {@code tenantId} that disagrees with the token tenant is a
 * loud 403 (misconfigured connector), never silently applied.
 */
@RestController
@RequestMapping("/api/v1/device/connectors")
public class ConnectorDeviceController {

    private final BiometricEventService eventService;

    public ConnectorDeviceController(BiometricEventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping("/{connectorId}/events")
    public ApiResponse<IngestBatchResponseDto> ingest(
            @PathVariable String connectorId,
            @RequestBody IngestBatchRequest request) {
        MachineAuthContext machine = requireMachine(connectorId);
        return ApiResponse.ok(eventService.ingestBatch(machine, request));
    }

    @PostMapping("/{connectorId}/heartbeat")
    public ApiResponse<Map<String, Object>> heartbeat(
            @PathVariable String connectorId,
            @RequestBody(required = false) HeartbeatRequest request) {
        MachineAuthContext machine = requireMachine(connectorId);
        List<String> touched = eventService.heartbeat(
                machine,
                request == null ? List.of() : request.deviceIds(),
                request == null ? null : request.connectorVersion());
        return ApiResponse.ok(Map.of(
                "connectorId", machine.connectorId(),
                "tenantId", machine.tenantId(),
                "touchedDeviceIds", touched));
    }

    private MachineAuthContext requireMachine(String connectorId) {
        MachineAuthContext machine = MachineAuthContextHolder.current()
                .orElseThrow(() -> new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                        "Connector authentication is required."));
        if (connectorId != null && !connectorId.equals(machine.connectorId())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Connector id does not match the authenticated connector.");
        }
        return machine;
    }
}
