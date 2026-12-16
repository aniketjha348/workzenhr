package com.workzenhr.modules.settings.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.settings.application.MaintenanceDto;
import com.workzenhr.modules.settings.application.SettingsPatchRequest;
import com.workzenhr.modules.settings.application.TenantSettingsActorContext;
import com.workzenhr.modules.settings.application.TenantSettingsService;
import com.workzenhr.modules.settings.application.TenantSettingsUpdateDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Wave X maintenance gate (TS parity): PATCH refused while platform
 * maintenance is enabled (403 with the platform message), wildcard holders
 * bypass, and the actor context always comes from the session.
 */
class TenantSettingsControllerTest {

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-2", "tenant-4", "hr@acme.example.com", "HR", "HR_ADMIN",
                "ACTIVE", "emp-5", false, permissions, SessionScope.TENANT);
    }

    private static SettingsPatchRequest patch() {
        return new SettingsPatchRequest(
                null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    @Test
    void patchBlockedDuringMaintenanceWithPlatformMessage() {
        TenantSettingsService service = mock(TenantSettingsService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("settings:manage"))
                .thenReturn(user(List.of("settings:manage")));
        when(service.currentMaintenance()).thenReturn(
                new MaintenanceDto(true, "Scheduled upgrade until 18:00."));

        TenantSettingsController controller = new TenantSettingsController(service, provider);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.updateTenantSettings(patch()));
        assertEquals(403, ex.status());
        assertEquals("Scheduled upgrade until 18:00.", ex.getMessage());
        verify(service, never()).updateTenantSettings(any(), any());
    }

    @Test
    void wildcardHolderBypassesMaintenanceGate() {
        TenantSettingsService service = mock(TenantSettingsService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("settings:manage")).thenReturn(user(List.of("*")));
        when(service.currentMaintenance()).thenReturn(new MaintenanceDto(true, "Down."));
        when(service.updateTenantSettings(any(), any())).thenReturn(
                new TenantSettingsUpdateDto(null, null));

        TenantSettingsController controller = new TenantSettingsController(service, provider);
        controller.updateTenantSettings(patch());

        ArgumentCaptor<TenantSettingsActorContext> captor =
                ArgumentCaptor.forClass(TenantSettingsActorContext.class);
        verify(service).updateTenantSettings(captor.capture(), any());
        assertEquals("tenant-4", captor.getValue().tenantId());
        assertEquals(List.of("*"), captor.getValue().permissions());
    }

    @Test
    void patchAllowedWhenMaintenanceDisabled() {
        TenantSettingsService service = mock(TenantSettingsService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("settings:manage"))
                .thenReturn(user(List.of("settings:manage")));
        when(service.currentMaintenance()).thenReturn(new MaintenanceDto(false, null));
        when(service.updateTenantSettings(any(), any())).thenReturn(
                new TenantSettingsUpdateDto(null, null));

        TenantSettingsController controller = new TenantSettingsController(service, provider);
        controller.updateTenantSettings(patch());

        verify(service).updateTenantSettings(any(), any());
    }
}
