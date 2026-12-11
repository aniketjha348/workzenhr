package com.workzenhr.modules.attendance.biometric.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.biometric.application.BiometricActorContext;
import com.workzenhr.modules.attendance.biometric.application.BiometricConnectorService;
import com.workzenhr.modules.attendance.biometric.application.BiometricDeviceService;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.AttendanceEventDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.CheckpointDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorCreateRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.ConnectorDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DashboardDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceModelDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DevicePatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingCsvRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingCsvResult;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.TestConnectionDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.TokenMintedDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricEventService;
import com.workzenhr.modules.attendance.biometric.application.BiometricMappingService;
import com.workzenhr.modules.attendance.biometric.application.BiometricQueryService;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin surface /api/v1/tenant/attendance/biometric/** (Wave BF). Behind the
 * session identity boundary; mutations and all tenant-data reads (devices —
 * serial/IP disclosure — dashboard, connectors, events, checkpoints) require
 * {@code attendance:manage_devices}. Only the static model catalogue stays
 * session-only. Token plaintext appears only in mint/rotate responses.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/biometric")
public class BiometricAdminController {

    private static final String MANAGE_DEVICES = "attendance:manage_devices";

    private final BiometricDeviceService deviceService;
    private final BiometricConnectorService connectorService;
    private final BiometricMappingService mappingService;
    private final BiometricEventService eventService;
    private final BiometricQueryService queryService;
    private final CurrentUserProvider currentUserProvider;

    public BiometricAdminController(
            BiometricDeviceService deviceService,
            BiometricConnectorService connectorService,
            BiometricMappingService mappingService,
            BiometricEventService eventService,
            BiometricQueryService queryService,
            CurrentUserProvider currentUserProvider) {
        this.deviceService = deviceService;
        this.connectorService = connectorService;
        this.mappingService = mappingService;
        this.eventService = eventService;
        this.queryService = queryService;
        this.currentUserProvider = currentUserProvider;
    }

    // -- dashboard / catalogue --------------------------------------------------

    @GetMapping("/dashboard")
    public ApiResponse<DashboardDto> dashboard() {
        return ApiResponse.ok(queryService.dashboard(context(true)));
    }

    @GetMapping("/models")
    public ApiResponse<List<DeviceModelDto>> models() {
        context(false);
        return ApiResponse.ok(queryService.listModels());
    }

    // -- devices ------------------------------------------------------------------

    @GetMapping("/devices")
    public ApiResponse<List<DeviceDto>> listDevices() {
        return ApiResponse.ok(deviceService.listDevices(context(true)));
    }

    @PostMapping("/devices")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DeviceDto> createDevice(@RequestBody DeviceCreateRequest request) {
        return ApiResponse.ok(deviceService.createDevice(context(true), request));
    }

    @PatchMapping("/devices/{id}")
    public ApiResponse<DeviceDto> patchDevice(@PathVariable String id, @RequestBody DevicePatchRequest request) {
        return ApiResponse.ok(deviceService.patchDevice(context(true), id, request));
    }

    @PostMapping("/devices/{id}/disable")
    public ApiResponse<DeviceDto> disableDevice(@PathVariable String id) {
        return ApiResponse.ok(deviceService.disableDevice(context(true), id));
    }

    @PostMapping("/devices/{id}/test-connection")
    public ApiResponse<TestConnectionDto> testConnection(@PathVariable String id) {
        return ApiResponse.ok(deviceService.testConnection(context(true), id));
    }

    // -- connectors ---------------------------------------------------------------

    @GetMapping("/connectors")
    public ApiResponse<List<ConnectorDto>> listConnectors() {
        return ApiResponse.ok(connectorService.listConnectors(context(true)));
    }

    @PostMapping("/connectors")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ConnectorDto> createConnector(@RequestBody ConnectorCreateRequest request) {
        return ApiResponse.ok(connectorService.createConnector(context(true), request));
    }

    @PostMapping("/connectors/{id}/mint-token")
    public ApiResponse<TokenMintedDto> mintToken(@PathVariable String id) {
        return ApiResponse.ok(connectorService.mintToken(context(true), id));
    }

    @PostMapping("/connectors/{id}/rotate-token")
    public ApiResponse<TokenMintedDto> rotateToken(@PathVariable String id) {
        return ApiResponse.ok(connectorService.rotateToken(context(true), id));
    }

    @PostMapping("/connectors/{id}/revoke")
    public ApiResponse<ConnectorDto> revokeConnector(@PathVariable String id) {
        return ApiResponse.ok(connectorService.revokeConnector(context(true), id));
    }

    @PostMapping("/connectors/{connectorId}/devices/{deviceId}")
    public ApiResponse<Map<String, String>> linkDevice(
            @PathVariable String connectorId, @PathVariable String deviceId) {
        connectorService.linkDevice(context(true), connectorId, deviceId);
        return ApiResponse.ok(Map.of("connectorId", connectorId, "deviceId", deviceId, "status", "LINKED"));
    }

    // -- mappings -----------------------------------------------------------------

    @GetMapping("/mappings")
    public ApiResponse<List<MappingDto>> listMappings(@RequestParam String deviceId) {
        return ApiResponse.ok(mappingService.listMappings(context(true), deviceId));
    }

    @PostMapping("/mappings")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MappingDto> upsertMapping(@RequestBody MappingUpsertRequest request) {
        return ApiResponse.ok(mappingService.upsertMapping(context(true), request));
    }

    @PostMapping("/mappings/import")
    public ApiResponse<MappingCsvResult> importMappings(@RequestBody MappingCsvRequest request) {
        return ApiResponse.ok(mappingService.importCsv(context(true), request));
    }

    @GetMapping("/mappings/history")
    public ApiResponse<List<MappingDto>> mappingHistory(
            @RequestParam String deviceId, @RequestParam String deviceEmployeeCode) {
        return ApiResponse.ok(mappingService.mappingHistory(context(true), deviceId, deviceEmployeeCode));
    }

    @DeleteMapping("/mappings")
    public ApiResponse<Map<String, String>> removeMapping(
            @RequestParam String deviceId, @RequestParam String deviceEmployeeCode) {
        mappingService.removeMapping(context(true), deviceId, deviceEmployeeCode);
        return ApiResponse.ok(Map.of("deviceId", deviceId, "deviceEmployeeCode", deviceEmployeeCode, "status", "REMOVED"));
    }

    // -- events / sync --------------------------------------------------------------

    @GetMapping("/events")
    public ApiResponse<List<AttendanceEventDto>> listEvents(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String deviceId,
            @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(queryService.listEvents(context(true), status, deviceId, limit));
    }

    @GetMapping("/events/failed")
    public ApiResponse<List<AttendanceEventDto>> failedEvents(@RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(queryService.failedEvents(context(true), limit));
    }

    @GetMapping("/events/unmapped")
    public ApiResponse<List<AttendanceEventDto>> unmappedEvents(@RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(queryService.unmappedEvents(context(true), limit));
    }

    @GetMapping("/events/unmapped-codes")
    public ApiResponse<List<String>> unmappedCodes() {
        return ApiResponse.ok(queryService.unmappedDeviceCodes(context(true)));
    }

    @PostMapping("/events/{id}/reprocess")
    public ApiResponse<AttendanceEventDto> reprocess(@PathVariable String id) {
        return ApiResponse.ok(eventService.reprocessEvent(context(true), id));
    }

    @GetMapping("/checkpoints")
    public ApiResponse<List<CheckpointDto>> checkpoints() {
        return ApiResponse.ok(queryService.listCheckpoints(context(true)));
    }

    private BiometricActorContext context(boolean manageDevices) {
        CurrentUser user = manageDevices
                ? currentUserProvider.requireTenantUser(MANAGE_DEVICES)
                : currentUserProvider.requireTenantUser();
        return new BiometricActorContext(user.tenantId(), user.email(), user.role());
    }
}
