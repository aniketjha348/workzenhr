package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DevicePatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.TestConnectionDto;
import java.util.List;

/** Device catalogue + lifecycle (Wave BF). All operations tenant-scoped to the session actor. */
public interface BiometricDeviceService {

    List<DeviceDto> listDevices(BiometricActorContext context);

    DeviceDto createDevice(BiometricActorContext context, DeviceCreateRequest request);

    DeviceDto patchDevice(BiometricActorContext context, String deviceId, DevicePatchRequest request);

    DeviceDto disableDevice(BiometricActorContext context, String deviceId);

    /**
     * Honest test-connection: SIMULATOR_VERIFIED devices report the platform
     * contract as reachable; every physical-vendor device reports PENDING
     * (no lab-verified adapter) instead of a fake success.
     */
    TestConnectionDto testConnection(BiometricActorContext context, String deviceId);
}
