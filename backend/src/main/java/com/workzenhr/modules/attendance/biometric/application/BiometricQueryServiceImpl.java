package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.AttendanceEventDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.CheckpointDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DashboardDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceModelDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.EventStatus;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricAttendanceEventRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceModelRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricSyncCheckpointRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-side queries (Wave BF). Device health windows: CONNECTED = seen
 * within 5 minutes; attention = ERROR, DISABLED with recent events, or
 * stale (>30 min since last seen while once connected).
 */
@Service
@Transactional(readOnly = true)
public class BiometricQueryServiceImpl implements BiometricQueryService {

    private static final Duration CONNECTED_WINDOW = Duration.ofMinutes(5);
    private static final Duration ATTENTION_WINDOW = Duration.ofMinutes(30);
    private static final int MAX_LIMIT = 200;

    private final BiometricDeviceRepository deviceRepository;
    private final BiometricDeviceModelRepository modelRepository;
    private final BiometricConnectorRepository connectorRepository;
    private final BiometricAttendanceEventRepository eventRepository;
    private final BiometricSyncCheckpointRepository checkpointRepository;
    private final Clock clock;

    public BiometricQueryServiceImpl(
            BiometricDeviceRepository deviceRepository,
            BiometricDeviceModelRepository modelRepository,
            BiometricConnectorRepository connectorRepository,
            BiometricAttendanceEventRepository eventRepository,
            BiometricSyncCheckpointRepository checkpointRepository,
            Clock clock) {
        this.deviceRepository = Objects.requireNonNull(deviceRepository);
        this.modelRepository = Objects.requireNonNull(modelRepository);
        this.connectorRepository = Objects.requireNonNull(connectorRepository);
        this.eventRepository = Objects.requireNonNull(eventRepository);
        this.checkpointRepository = Objects.requireNonNull(checkpointRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public DashboardDto dashboard(BiometricActorContext context) {
        String tenantId = requireTenantId(context);
        Instant now = clock.instant();
        List<BiometricDevice> devices = deviceRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        long connected = 0;
        long attention = 0;
        Instant lastSync = null;
        for (BiometricDevice device : devices) {
            Instant seen = device.getLastSeenAt();
            boolean recent = seen != null && !seen.isBefore(now.minus(CONNECTED_WINDOW));
            if (recent && device.getStatus() != com.workzenhr.modules.attendance.biometric.domain.DeviceStatus.DISABLED) {
                connected++;
            }
            boolean stale = seen != null && seen.isBefore(now.minus(ATTENTION_WINDOW));
            if (device.getStatus() == com.workzenhr.modules.attendance.biometric.domain.DeviceStatus.ERROR
                    || (stale && device.getStatus() == com.workzenhr.modules.attendance.biometric.domain.DeviceStatus.CONNECTED)) {
                attention++;
            }
            if (device.getLastSyncAt() != null && (lastSync == null || device.getLastSyncAt().isAfter(lastSync))) {
                lastSync = device.getLastSyncAt();
            }
        }
        long total = devices.size();
        long applied = eventRepository.countByTenantIdAndStatus(tenantId, EventStatus.APPLIED);
        long failed = eventRepository.countByTenantIdAndStatus(tenantId, EventStatus.FAILED);
        long unmapped = eventRepository.countByTenantIdAndStatus(tenantId, EventStatus.UNMAPPED);
        long conflict = eventRepository.countByTenantIdAndStatus(tenantId, EventStatus.CONFLICT);
        return DashboardDto.of(
                total,
                connected,
                Math.max(0, total - connected),
                attention,
                lastSync,
                applied,
                failed,
                failed + unmapped + conflict,
                unmapped,
                conflict,
                connectorRepository.countByTenantId(tenantId));
    }

    @Override
    public List<DeviceModelDto> listModels() {
        return modelRepository.findAllByOrderByVendorAscModelAsc().stream()
                .map(DeviceModelDto::from)
                .toList();
    }

    @Override
    public List<AttendanceEventDto> listEvents(BiometricActorContext context, String status, String deviceId, int limit) {
        String tenantId = requireTenantId(context);
        int pageSize = clampLimit(limit);
        var pageable = PageRequest.of(0, pageSize);
        if (deviceId != null && !deviceId.isBlank()) {
            return eventRepository.findByTenantIdAndDeviceIdOrderByOccurredAtDesc(tenantId, deviceId.trim(), pageable)
                    .stream().map(AttendanceEventDto::from).toList();
        }
        if (status != null && !status.isBlank()) {
            EventStatus parsed = parseStatus(status);
            return eventRepository.findByTenantIdAndStatusOrderByOccurredAtDesc(tenantId, parsed, pageable)
                    .stream().map(AttendanceEventDto::from).toList();
        }
        return eventRepository.findByTenantIdOrderByOccurredAtDesc(tenantId, pageable)
                .stream().map(AttendanceEventDto::from).toList();
    }

    @Override
    public List<AttendanceEventDto> failedEvents(BiometricActorContext context, int limit) {
        String tenantId = requireTenantId(context);
        int pageSize = clampLimit(limit);
        List<AttendanceEventDto> out = new java.util.ArrayList<>();
        out.addAll(eventRepository.findByTenantIdAndStatusOrderByOccurredAtDesc(
                        tenantId, EventStatus.FAILED, PageRequest.of(0, pageSize))
                .stream().map(AttendanceEventDto::from).toList());
        out.addAll(eventRepository.findByTenantIdAndStatusOrderByOccurredAtDesc(
                        tenantId, EventStatus.CONFLICT, PageRequest.of(0, pageSize))
                .stream().map(AttendanceEventDto::from).toList());
        return out.stream().limit(pageSize).toList();
    }

    @Override
    public List<AttendanceEventDto> unmappedEvents(BiometricActorContext context, int limit) {
        String tenantId = requireTenantId(context);
        return eventRepository.findByTenantIdAndStatusOrderByOccurredAtDesc(
                        tenantId, EventStatus.UNMAPPED, PageRequest.of(0, clampLimit(limit)))
                .stream().map(AttendanceEventDto::from).toList();
    }

    @Override
    public List<CheckpointDto> listCheckpoints(BiometricActorContext context) {
        String tenantId = requireTenantId(context);
        return checkpointRepository.findByTenantIdOrderByUpdatedAtDesc(tenantId).stream()
                .map(CheckpointDto::from)
                .toList();
    }

    @Override
    public List<String> unmappedDeviceCodes(BiometricActorContext context) {
        String tenantId = requireTenantId(context);
        Set<String> codes = new LinkedHashSet<>();
        for (var event : eventRepository.findByTenantIdAndStatusOrderByOccurredAtDesc(tenantId, EventStatus.UNMAPPED)) {
            if (event.getDeviceEmployeeCode() != null) {
                codes.add(event.getDeviceEmployeeCode());
            }
        }
        return List.copyOf(codes);
    }

    private static EventStatus parseStatus(String raw) {
        try {
            return EventStatus.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Invalid event status filter.");
        }
    }

    private static int clampLimit(int limit) {
        if (limit <= 0) {
            return 50;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private static String requireTenantId(BiometricActorContext context) {
        if (context == null || context.tenantId() == null || context.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return context.tenantId().trim();
    }
}
