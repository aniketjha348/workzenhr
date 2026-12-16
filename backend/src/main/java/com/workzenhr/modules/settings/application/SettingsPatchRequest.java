package com.workzenhr.modules.settings.application;

import java.util.List;

/**
 * Mirrors TS {@code SettingsPatchSchema}. Patch semantics from the schema:
 * {@code industry}, {@code companySize}, {@code about} and
 * {@code taxDeclarationLockDayMonth} are {@code nullable().optional()} (an
 * explicit null clears the column); all other fields are optional-only.
 * Zod constraints to enforce in the implementation phase: name 2..80,
 * logoText 1..3, brandColor {@code #RRGGBB}, weeklyOffDays ints 0..6 (max 7,
 * deduped/sorted by the service), IANA timezone, {@code MM-DD} lock day,
 * leaveYearType enum, leaveYearStartMonth 1..12. Absent-vs-null presence
 * must be preserved by the binder — see Risks in
 * {@code docs/modules/settings.md}.
 */
public record SettingsPatchRequest(
        String name,
        String industry,
        String companySize,
        String about,
        String logoText,
        String brandColor,
        List<Integer> weeklyOffDays,
        String timezone,
        String taxDeclarationLockDayMonth,
        String leaveYearType,
        Integer leaveYearStartMonth,
        Boolean allowCrossYearLeave,
        StatutoryProfilePatchRequest statutory) {
}
