package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * Port of {@code PlatformSettingsPatchSchema}
 * ({@code validators/platform-settings.schema.ts}). Every field is optional;
 * at least one must be present (enforced by the service rule, mirroring the
 * TS {@code .refine}). {@code baseDomain} hostname validation is load-bearing
 * in TS (feeds host-topology parsing) — preserved as a pattern. Mail
 * delivery and notification toggles are intentionally absent: mail comes
 * from the deployment environment, and notification toggles had no backend
 * consumers.
 */
public record PlatformSettingsPatchDto(
        @Size(min = 2, max = 60) String platformName,
        @Email @Size(max = 120) String supportEmail,
        @Size(min = 3, max = 253)
        @Pattern(regexp = "^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*\\.?$",
                message = "Enter a valid domain (e.g. workzenhr.example).")
        String baseDomain,
        @Size(max = 32) Map<@Size(max = 40) String, Boolean> features,
        @Valid MaintenancePatchDto maintenance,
        @Valid DemoRetentionPatchDto demoRetention) {

    public record MaintenancePatchDto(
            Boolean enabled,
            @Size(max = 300) String message) {
    }

    public record DemoRetentionPatchDto(
            Boolean enabled,
            @Min(30) @Max(3650) Integer retentionDays,
            String mode) {
    }
}
