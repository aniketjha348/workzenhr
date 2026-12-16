package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.AttendanceEventDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchResponseDto;
import java.util.List;

/**
 * Device ingestion + reprocessing (Wave BF). Machine surface — tenant and
 * connector always come from the token-derived {@link MachineAuthContext}.
 */
public interface BiometricEventService {

    /** Ingests one batch atomically (one transaction); per-event failures are data, not transport errors. */
    IngestBatchResponseDto ingestBatch(MachineAuthContext machine, IngestBatchRequest request);

    /** Re-runs mapping + application for one normalized row (after mapping fix / out-of-order arrival). */
    AttendanceEventDto reprocessEvent(BiometricActorContext context, String normalizedEventId);

    /** Heartbeat: touches connector + named devices last-seen; returns touched device ids. */
    List<String> heartbeat(MachineAuthContext machine, List<String> deviceIds, String connectorVersion);
}
