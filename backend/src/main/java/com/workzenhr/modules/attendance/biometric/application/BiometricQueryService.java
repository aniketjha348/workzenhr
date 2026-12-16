package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.AttendanceEventDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.CheckpointDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DashboardDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceModelDto;
import java.util.List;

/** Read-side queries for the Biometric admin tab (Wave BF). Tenant-scoped to the session actor. */
public interface BiometricQueryService {

    DashboardDto dashboard(BiometricActorContext context);

    List<DeviceModelDto> listModels();

    /** Recent normalized events, optionally filtered by status and/or device. */
    List<AttendanceEventDto> listEvents(BiometricActorContext context, String status, String deviceId, int limit);

    /** Failed + conflict events needing attention (newest first). */
    List<AttendanceEventDto> failedEvents(BiometricActorContext context, int limit);

    /** Unmapped events (no employee resolved yet) for the quick-remap queue. */
    List<AttendanceEventDto> unmappedEvents(BiometricActorContext context, int limit);

    List<CheckpointDto> listCheckpoints(BiometricActorContext context);

    /** Distinct device employee codes currently sitting UNMAPPED. */
    List<String> unmappedDeviceCodes(BiometricActorContext context);
}
