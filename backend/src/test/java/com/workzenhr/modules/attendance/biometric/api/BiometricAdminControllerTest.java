package com.workzenhr.modules.attendance.biometric.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.BiometricConnectorService;
import com.workzenhr.modules.attendance.biometric.application.BiometricDeviceService;
import com.workzenhr.modules.attendance.biometric.application.BiometricEventService;
import com.workzenhr.modules.attendance.biometric.application.BiometricMappingService;
import com.workzenhr.modules.attendance.biometric.application.BiometricQueryService;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Biometric admin read gating (audit §6 H-2 / §2b H-2): tenant-data reads
 * (devices — serial/IP disclosure — dashboard, connectors, events,
 * checkpoints) require {@code attendance:manage_devices}; the static model
 * catalogue stays session-only. A no-manage actor gets 403 and the service
 * is never invoked.
 */
class BiometricAdminControllerTest {

    private static final String MANAGE = "attendance:manage_devices";

    private BiometricDeviceService deviceService;
    private BiometricConnectorService connectorService;
    private BiometricMappingService mappingService;
    private BiometricEventService eventService;
    private BiometricQueryService queryService;
    private CurrentUserProvider provider;
    private BiometricAdminController controller;

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-1", "tenant-1", "emp@example.com", "Emp", "EMPLOYEE",
                "ACTIVE", "emp-1", false, permissions, SessionScope.TENANT);
    }

    private static BusinessException forbidden() {
        return new BusinessException("FORBIDDEN", 403,
                "You do not have permission to perform this action.");
    }

    @BeforeEach
    void setUp() {
        deviceService = mock(BiometricDeviceService.class);
        connectorService = mock(BiometricConnectorService.class);
        mappingService = mock(BiometricMappingService.class);
        eventService = mock(BiometricEventService.class);
        queryService = mock(BiometricQueryService.class);
        provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser()).thenReturn(user(List.of("attendance:read_own")));
        when(provider.requireTenantUser(MANAGE)).thenThrow(forbidden());
        controller = new BiometricAdminController(
                deviceService, connectorService, mappingService, eventService, queryService, provider);
    }

    private void assertForbidden(Runnable call) {
        BusinessException ex = assertThrows(BusinessException.class, call::run);
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
    }

    @Test
    void dashboardWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(controller::dashboard);
        verify(queryService, never()).dashboard(any());
    }

    @Test
    void listDevicesWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(controller::listDevices);
        verify(deviceService, never()).listDevices(any());
    }

    @Test
    void listConnectorsWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(controller::listConnectors);
        verify(connectorService, never()).listConnectors(any());
    }

    @Test
    void listEventsWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(() -> controller.listEvents(null, null, 50));
        verify(queryService, never()).listEvents(any(), any(), any(), anyInt());
    }

    @Test
    void failedEventsWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(() -> controller.failedEvents(50));
        verify(queryService, never()).failedEvents(any(), anyInt());
    }

    @Test
    void unmappedEventsWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(() -> controller.unmappedEvents(50));
        verify(queryService, never()).unmappedEvents(any(), anyInt());
    }

    @Test
    void unmappedCodesWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(controller::unmappedCodes);
        verify(queryService, never()).unmappedDeviceCodes(any());
    }

    @Test
    void checkpointsWithoutManageForbiddenAndServiceUntouched() {
        assertForbidden(controller::checkpoints);
        verify(queryService, never()).listCheckpoints(any());
    }

    @Test
    void readsWithManageReachServices() {
        doReturn(user(List.of(MANAGE))).when(provider).requireTenantUser(MANAGE);
        when(deviceService.listDevices(any())).thenReturn(List.of());
        when(connectorService.listConnectors(any())).thenReturn(List.of());
        when(queryService.listEvents(any(), anyString(), anyString(), anyInt())).thenReturn(List.of());
        when(queryService.failedEvents(any(), anyInt())).thenReturn(List.of());
        when(queryService.unmappedEvents(any(), anyInt())).thenReturn(List.of());
        when(queryService.unmappedDeviceCodes(any())).thenReturn(List.of());
        when(queryService.listCheckpoints(any())).thenReturn(List.of());

        controller.dashboard();
        controller.listDevices();
        controller.listConnectors();
        controller.listEvents(null, null, 50);
        controller.failedEvents(50);
        controller.unmappedEvents(50);
        controller.unmappedCodes();
        controller.checkpoints();

        verify(queryService).dashboard(any());
        verify(deviceService).listDevices(any());
        verify(connectorService).listConnectors(any());
        verify(queryService).listEvents(any(), any(), any(), anyInt());
        verify(queryService).failedEvents(any(), anyInt());
        verify(queryService).unmappedEvents(any(), anyInt());
        verify(queryService).unmappedDeviceCodes(any());
        verify(queryService).listCheckpoints(any());
    }

    @Test
    void modelsRemainsSessionOnly() {
        when(queryService.listModels()).thenReturn(List.of());

        controller.models();

        verify(provider).requireTenantUser();
        verify(provider, never()).requireTenantUser(MANAGE);
        verify(queryService).listModels();
    }
}
