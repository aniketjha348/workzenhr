package com.workzenhr.modules.settings.application;

import java.time.Instant;
import java.util.List;

/**
 * Mirrors TS {@code TenantOrganizationDTO} ({@code modules/settings/types}),
 * plus {@code taxDeclarationLockDayMonth}, which the TS service attaches to
 * the same payload at runtime (the shared TS type predates the column) and
 * the settings UI reads back. {@code weeklyOffDays} is deduped/sorted by the
 * service before it reaches this DTO.
 */
public record TenantOrganizationDto(
        String id,
        String name,
        String slug,
        String industry,
        String companySize,
        String about,
        String logoText,
        String brandColor,
        List<Integer> weeklyOffDays,
        String timezone,
        String leaveYearType,
        Integer leaveYearStartMonth,
        Boolean allowCrossYearLeave,
        String taxDeclarationLockDayMonth,
        String status,
        Instant createdAt) {
}
