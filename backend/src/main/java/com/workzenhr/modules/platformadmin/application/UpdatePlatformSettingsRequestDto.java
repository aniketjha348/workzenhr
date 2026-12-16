package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Route body wrapper for PATCH /api/v1/platform/settings: {@code { settings: {...} }}. */
public record UpdatePlatformSettingsRequestDto(
        @NotNull @Valid PlatformSettingsPatchDto settings) {
}
