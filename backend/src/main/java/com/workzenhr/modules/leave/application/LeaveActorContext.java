package com.workzenhr.modules.leave.application;

import java.util.List;

/**
 * Port of TS {@code LeaveActorContext} (services/leave-dto.server.ts):
 * caller context handed from the thin api handlers (tenant + actor
 * identity + permissions + tenant weekly-off days, IANA timezone and
 * leave-year policy threaded from the Tenant row). {@code employeeId}
 * is null when the account is not linked to an employee profile.
 * {@code weeklyOffDays} mirrors Tenant.weeklyOffDays (0=Sun..6=Sat);
 * normalize (ints 0-6, dedup, sort, Sunday fallback) happens in impl.
 */
public record LeaveActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String employeeId,
        List<String> permissions,
        List<Integer> weeklyOffDays,
        String timezone,
        String leaveYearType,
        Integer leaveYearStartMonth,
        Boolean allowCrossYearLeave) {
}
