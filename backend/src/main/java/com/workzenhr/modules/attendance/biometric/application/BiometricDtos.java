package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.domain.BiometricAttendanceEvent;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDeviceModel;
import com.workzenhr.modules.attendance.biometric.domain.BiometricEmployeeMapping;
import com.workzenhr.modules.attendance.biometric.domain.BiometricSyncCheckpoint;
import com.workzenhr.modules.attendance.biometric.domain.EventStatus;
import java.time.Instant;
import java.util.List;

/** Wire DTOs for the biometric admin + device surfaces (Wave BF). */
public final class BiometricDtos {

    private BiometricDtos() {
    }

    public record DeviceModelDto(
            String id,
            String vendor,
            String model,
            String protocol,
            String supportedMethods,
            String firmwareSupport,
            String verificationStatus,
            String notes) {

        public static DeviceModelDto from(BiometricDeviceModel model) {
            return new DeviceModelDto(
                    model.getId(),
                    model.getVendor(),
                    model.getModel(),
                    model.getProtocol(),
                    model.getSupportedMethods(),
                    model.getFirmwareSupport(),
                    model.getVerificationStatus(),
                    model.getNotes());
        }
    }

    public record DeviceDto(
            String id,
            String tenantId,
            String modelId,
            String vendor,
            String model,
            String protocol,
            String verificationStatus,
            String connectorId,
            String serialNumber,
            String label,
            String locationLabel,
            String ipAddress,
            Integer port,
            String status,
            String punchPolicy,
            boolean autoMapByEmployeeCode,
            String capabilities,
            Instant lastSeenAt,
            Instant lastSyncAt,
            Instant createdAt,
            Instant updatedAt) {

        public static DeviceDto from(BiometricDevice device, BiometricDeviceModel model) {
            return new DeviceDto(
                    device.getId(),
                    device.getTenantId(),
                    device.getModelId(),
                    model == null ? null : model.getVendor(),
                    model == null ? null : model.getModel(),
                    model == null ? null : model.getProtocol(),
                    model == null ? null : model.getVerificationStatus(),
                    device.getConnectorId(),
                    device.getSerialNumber(),
                    device.getLabel(),
                    device.getLocationLabel(),
                    device.getIpAddress(),
                    device.getPort(),
                    device.getStatus() == null ? null : device.getStatus().name(),
                    device.getPunchPolicy() == null ? null : device.getPunchPolicy().name(),
                    Boolean.TRUE.equals(device.getAutoMapByEmployeeCode()),
                    device.getCapabilities(),
                    device.getLastSeenAt(),
                    device.getLastSyncAt(),
                    device.getCreatedAt(),
                    device.getUpdatedAt());
        }
    }

    /** Connector view: token hash is NEVER exposed; the plaintext appears only in {@link TokenMintedDto}. */
    public record ConnectorDto(
            String id,
            String tenantId,
            String name,
            String version,
            String status,
            boolean hasToken,
            Instant tokenRotatedAt,
            Instant lastSeenAt,
            Integer pollIntervalSeconds,
            Instant createdAt,
            Instant updatedAt) {

        public static ConnectorDto from(BiometricConnector connector) {
            return new ConnectorDto(
                    connector.getId(),
                    connector.getTenantId(),
                    connector.getName(),
                    connector.getVersion(),
                    connector.getStatus() == null ? null : connector.getStatus().name(),
                    connector.getApiTokenHash() != null && !connector.getApiTokenHash().isBlank(),
                    connector.getTokenRotatedAt(),
                    connector.getLastSeenAt(),
                    connector.getPollIntervalSeconds(),
                    connector.getCreatedAt(),
                    connector.getUpdatedAt());
        }
    }

    /** One-time token disclosure (mint/rotate responses only). */
    public record TokenMintedDto(String connectorId, String token, Instant rotatedAt) {
    }

    public record MappingDto(
            String id,
            String tenantId,
            String deviceId,
            String deviceEmployeeCode,
            String employeeId,
            String employeeName,
            String employeeCode,
            String source,
            Instant validFrom,
            Instant validTo,
            String note,
            Instant createdAt) {

        public static MappingDto from(BiometricEmployeeMapping mapping, String employeeName, String employeeCode) {
            return new MappingDto(
                    mapping.getId(),
                    mapping.getTenantId(),
                    mapping.getDeviceId(),
                    mapping.getDeviceEmployeeCode(),
                    mapping.getEmployeeId(),
                    employeeName,
                    employeeCode,
                    mapping.getSource() == null ? null : mapping.getSource().name(),
                    mapping.getValidFrom(),
                    mapping.getValidTo(),
                    mapping.getNote(),
                    mapping.getCreatedAt());
        }
    }

    public record AttendanceEventDto(
            String id,
            String tenantId,
            String rawEventId,
            String deviceId,
            String employeeId,
            String deviceEmployeeCode,
            Instant occurredAt,
            String eventType,
            String verificationMethod,
            String status,
            String rejectReason,
            String attendanceRecordId,
            Integer interpreterVersion,
            Instant createdAt,
            Instant updatedAt) {

        public static AttendanceEventDto from(BiometricAttendanceEvent event) {
            return new AttendanceEventDto(
                    event.getId(),
                    event.getTenantId(),
                    event.getRawEventId(),
                    event.getDeviceId(),
                    event.getEmployeeId(),
                    event.getDeviceEmployeeCode(),
                    event.getOccurredAt(),
                    event.getEventType() == null ? null : event.getEventType().name(),
                    event.getVerificationMethod(),
                    event.getStatus() == null ? null : event.getStatus().name(),
                    event.getRejectReason(),
                    event.getAttendanceRecordId(),
                    event.getInterpreterVersion(),
                    event.getCreatedAt(),
                    event.getUpdatedAt());
        }
    }

    public record CheckpointDto(
            String id,
            String connectorId,
            String deviceId,
            Instant lastEventAt,
            long eventsReceived,
            long eventsApplied,
            String lastError,
            Instant updatedAt) {

        public static CheckpointDto from(BiometricSyncCheckpoint checkpoint) {
            return new CheckpointDto(
                    checkpoint.getId(),
                    checkpoint.getConnectorId(),
                    checkpoint.getDeviceId(),
                    checkpoint.getLastEventAt(),
                    checkpoint.getEventsReceived() == null ? 0L : checkpoint.getEventsReceived(),
                    checkpoint.getEventsApplied() == null ? 0L : checkpoint.getEventsApplied(),
                    checkpoint.getLastError(),
                    checkpoint.getUpdatedAt());
        }
    }

    /** Dashboard aggregates for the Biometric tab. */
    public record DashboardDto(
            long totalDevices,
            long connectedDevices,
            long disconnectedDevices,
            long attentionDevices,
            Instant lastSyncAt,
            long appliedEvents,
            long failedEvents,
            long pendingEvents,
            long unmappedEvents,
            long conflictEvents,
            long totalConnectors) {

        public static DashboardDto of(
                long totalDevices,
                long connectedDevices,
                long disconnectedDevices,
                long attentionDevices,
                Instant lastSyncAt,
                long applied,
                long failed,
                long pending,
                long unmapped,
                long conflict,
                long totalConnectors) {
            return new DashboardDto(
                    totalDevices, connectedDevices, disconnectedDevices, attentionDevices, lastSyncAt,
                    applied, failed, pending, unmapped, conflict, totalConnectors);
        }
    }

    /** Per-event result inside an ingest batch response. */
    public record IngestResultDto(
            String deviceId,
            String deviceEmployeeCode,
            Instant occurredAt,
            String externalEventId,
            String status,
            String normalizedEventId,
            String rawEventId,
            String attendanceRecordId,
            String rejectReason) {

        public static IngestResultDto from(BiometricAttendanceEvent event, String externalEventId) {
            return new IngestResultDto(
                    event.getDeviceId(),
                    event.getDeviceEmployeeCode(),
                    event.getOccurredAt(),
                    externalEventId,
                    event.getStatus() == null ? EventStatus.FAILED.name() : event.getStatus().name(),
                    event.getId(),
                    event.getRawEventId(),
                    event.getAttendanceRecordId(),
                    event.getRejectReason());
        }
    }

    public record IngestBatchResponseDto(
            String connectorId,
            int received,
            int applied,
            int duplicates,
            int unmapped,
            int failed,
            int conflicts,
            List<IngestResultDto> results) {

        public static IngestBatchResponseDto of(String connectorId, List<IngestResultDto> results) {
            int applied = 0;
            int duplicates = 0;
            int unmapped = 0;
            int failed = 0;
            int conflicts = 0;
            for (IngestResultDto result : results) {
                switch (result.status() == null ? "" : result.status()) {
                    case "APPLIED" -> applied++;
                    case "DUPLICATE" -> duplicates++;
                    case "UNMAPPED" -> unmapped++;
                    case "FAILED" -> failed++;
                    case "CONFLICT" -> conflicts++;
                    default -> failed++;
                }
            }
            return new IngestBatchResponseDto(
                    connectorId, results.size(), applied, duplicates, unmapped, failed, conflicts,
                    List.copyOf(results));
        }
    }

    public record TestConnectionDto(
            String deviceId,
            String status,
            String protocol,
            String verificationStatus,
            String message) {
    }

    /** Request bodies (admin surface). */
    public record DeviceCreateRequest(
            String modelId,
            String serialNumber,
            String label,
            String locationLabel,
            String ipAddress,
            Integer port,
            String connectorId,
            String punchPolicy,
            Boolean autoMapByEmployeeCode) {
    }

    public record DevicePatchRequest(
            String label,
            String locationLabel,
            String ipAddress,
            Integer port,
            String connectorId,
            String punchPolicy,
            Boolean autoMapByEmployeeCode,
            String status) {
    }

    public record ConnectorCreateRequest(String name, String version, Integer pollIntervalSeconds) {
    }

    public record MappingUpsertRequest(String deviceId, String deviceEmployeeCode, String employeeId, String note) {
    }

    public record MappingCsvRequest(String deviceId, List<MappingCsvRow> rows) {
        public record MappingCsvRow(String deviceEmployeeCode, String employeeCode, String note) {
        }
    }

    /** CSV import outcome: applied rows + per-row problems (never silent). */
    public record MappingCsvResult(int imported, List<String> errors, List<MappingDto> mappings) {
    }

    /** Device-surface ingest body (machine auth; tenant never taken from here). */
    public record DeviceEventRequest(
            String deviceId,
            String serialNumber,
            String deviceEmployeeCode,
            String occurredAt,
            String eventType,
            String verificationMethod,
            String externalEventId,
            String rawPayload) {

        /** Legacy 7-arg constructor (connector tools / existing fixtures); raw payload is serialized JSON. */
        public DeviceEventRequest(
                String deviceId,
                String serialNumber,
                String deviceEmployeeCode,
                String occurredAt,
                String eventType,
                String verificationMethod,
                String externalEventId) {
            this(deviceId, serialNumber, deviceEmployeeCode, occurredAt, eventType,
                    verificationMethod, externalEventId, null);
        }
    }

    public record IngestBatchRequest(List<DeviceEventRequest> events) {
    }

    public record HeartbeatRequest(String connectorVersion, List<String> deviceIds) {
    }
}
