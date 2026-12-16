package com.workzenhr.platform.tenant;

import java.time.Instant;
import java.util.List;

/**
 * Full organization profile of a tenant row, exposed through
 * {@link TenantOrganizationPort} so business modules never import the
 * platformadmin-owned {@code Tenant} entity.
 *
 * <p>Mirrors the settings {@code TenantOrganizationDto} field-for-field.
 * {@code weeklyOffDays} is defensively copied; {@code null} means "not
 * supplied/missing" and stays {@code null} (distinct from an empty list).
 * Editable settings fields are: name, industry, companySize, about,
 * logoText, brandColor, weeklyOffDays, timezone, leaveYearType,
 * leaveYearStartMonth, allowCrossYearLeave, taxDeclarationLockDayMonth.
 * Identity fields (id, slug, status, createdAt, tenantId) are read-only
 * here and must be ignored by writers.
 */
public record TenantOrganizationData(
        String tenantId,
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

    public TenantOrganizationData {
        weeklyOffDays = weeklyOffDays == null ? null : List.copyOf(weeklyOffDays);
        if (id == null && tenantId != null) {
            id = tenantId;
        }
    }
}
