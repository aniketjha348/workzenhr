package com.workzenhr.modules.settings.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.TenantOrganizationData;
import java.time.DateTimeException;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Pure validation of the organization section of a settings patch.
 *
 * <p>Extracted from {@link TenantSettingsServiceImpl} without behaviour
 * change: every supplied field is validated against the TS
 * {@code SettingsPatchSchema} constraints and violations throw
 * {@code VALIDATION_FAILED} (400) before any write. This helper is
 * deliberately non-transactional and stateless — the service facade keeps
 * the transaction, the port save, the statutory upsert and the audit
 * orchestration, so calling it directly (not through a proxy) cannot alter
 * transaction semantics.
 */
final class TenantOrganizationValidator {

    private TenantOrganizationValidator() {
    }

    /**
     * Builds the port payload for a settings patch, or {@code null} when the
     * patch carries no organization fields. Validates every supplied field
     * against the TS {@code SettingsPatchSchema} constraints first;
     * violations throw {@code VALIDATION_FAILED} (400) before any write.
     */
    static TenantOrganizationData validateAndBuildOrganizationPatch(
            String tenantId, SettingsPatchRequest request) {
        if (!hasOrganizationFields(request)) {
            return null;
        }
        String name = trimOrNull(request.name());
        if (name != null && (name.length() < 2 || name.length() > 80)) {
            throw validation("Organization name must be 2..80 characters.");
        }
        String logoText = trimOrNull(request.logoText());
        if (logoText != null && (logoText.isEmpty() || logoText.length() > 3)) {
            throw validation("Logo text must be 1..3 characters.");
        }
        String brandColor = trimOrNull(request.brandColor());
        if (brandColor != null && !brandColor.matches("#[0-9A-Fa-f]{6}")) {
            throw validation("Brand color must be a #RRGGBB hex value.");
        }
        List<Integer> weeklyOffDays = request.weeklyOffDays() == null
                ? null
                : normalizeWeeklyOffDays(request.weeklyOffDays());
        String timezone = trimOrNull(request.timezone());
        if (timezone != null) {
            try {
                ZoneId.of(timezone);
            } catch (DateTimeException ex) {
                throw validation("Timezone must be a valid IANA zone id.");
            }
        }
        String taxLock = trimOrNull(request.taxDeclarationLockDayMonth());
        if (taxLock != null && !isValidMonthDay(taxLock)) {
            throw validation("Tax declaration lock day must be MM-DD.");
        }
        String leaveYearType = trimOrNull(request.leaveYearType());
        if (leaveYearType != null) {
            leaveYearType = leaveYearType.toUpperCase(Locale.ROOT);
            if (!leaveYearType.equals("CALENDAR")
                    && !leaveYearType.equals("FINANCIAL")
                    && !leaveYearType.equals("CUSTOM")) {
                throw validation("Leave year type must be CALENDAR, FINANCIAL or CUSTOM.");
            }
        }
        Integer leaveYearStartMonth = request.leaveYearStartMonth();
        if (leaveYearStartMonth != null && (leaveYearStartMonth < 1 || leaveYearStartMonth > 12)) {
            throw validation("Leave year start month must be 1..12.");
        }
        return new TenantOrganizationData(
                tenantId,
                tenantId,
                name,
                null,
                trimOrNull(request.industry()),
                trimOrNull(request.companySize()),
                trimOrNull(request.about()),
                logoText,
                brandColor,
                weeklyOffDays,
                timezone,
                leaveYearType,
                leaveYearStartMonth,
                request.allowCrossYearLeave(),
                taxLock,
                null,
                null);
    }

    private static boolean hasOrganizationFields(SettingsPatchRequest request) {
        return request.name() != null
                || request.industry() != null
                || request.companySize() != null
                || request.about() != null
                || request.logoText() != null
                || request.brandColor() != null
                || request.weeklyOffDays() != null
                || request.timezone() != null
                || request.taxDeclarationLockDayMonth() != null
                || request.leaveYearType() != null
                || request.leaveYearStartMonth() != null
                || request.allowCrossYearLeave() != null;
    }

    private static List<Integer> normalizeWeeklyOffDays(List<Integer> days) {
        if (days.size() > 7) {
            throw validation("Weekly off days must have at most 7 entries.");
        }
        TreeSet<Integer> normalized = new TreeSet<>();
        for (Integer day : days) {
            if (day == null || day < 0 || day > 6) {
                throw validation("Weekly off days must be integers 0..6.");
            }
            normalized.add(day);
        }
        return new ArrayList<>(normalized);
    }

    private static boolean isValidMonthDay(String value) {
        if (!value.matches("\\d{2}-\\d{2}")) {
            return false;
        }
        try {
            MonthDay.of(
                    Integer.parseInt(value.substring(0, 2)),
                    Integer.parseInt(value.substring(3, 5)));
            return true;
        } catch (DateTimeException ex) {
            return false;
        }
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    private static String trimOrNull(String value) {
        return value == null ? null : value.trim();
    }
}
