package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.application.PlatformSettingsDto;
import com.workzenhr.modules.platformadmin.application.PlatformSettingsResponseDto;
import com.workzenhr.modules.platformadmin.application.PlatformSettingsService;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * DB-backed {@link PlatformSettingsPort} over the platformadmin-owned
 * platform settings service. Lives here so the tenant foundation never
 * imports platformadmin, and settings never imports platformadmin DTOs.
 * Only the sanitized features + maintenance slices are exposed.
 */
@Component
public class PlatformSettingsAdapter implements PlatformSettingsPort {

    private final PlatformSettingsService platformSettingsService;

    public PlatformSettingsAdapter(PlatformSettingsService platformSettingsService) {
        this.platformSettingsService =
                Objects.requireNonNull(platformSettingsService, "platformSettingsService must not be null");
    }

    @Override
    public Optional<PlatformSettingsData> currentSettings() {
        PlatformSettingsResponseDto response = platformSettingsService.getPlatformSettings();
        PlatformSettingsDto settings = response == null ? null : response.settings();
        if (settings == null) {
            return Optional.empty();
        }
        PlatformSettingsDto.MaintenanceSettingsDto maintenance = settings.maintenance();
        return Optional.of(new PlatformSettingsData(
                settings.features(),
                maintenance == null ? null : maintenance.enabled(),
                maintenance == null ? null : maintenance.message()));
    }
}
