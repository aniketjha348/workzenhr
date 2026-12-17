package com.workzenhr.modules.attendance.application;

/** Tenant Work From Home policy slice returned by the policy endpoints. */
public record WfhPolicyDTO(
        boolean enabled,
        int maxDaysPerRequest,
        int maxDaysPerMonth,
        int minNoticeDays,
        boolean allowHalfDay,
        boolean requireReason) {
}
