package com.workzenhr.modules.leave.application;

/**
 * Port of TS {@code WhosOutEntryDTO} (types.ts). No leave-module endpoint
 * serves it in TS (consumed by ESS/overview elsewhere); DTO kept for the
 * future cross-module contract. {@code returnsOn} is the endDate
 * (YYYY-MM-DD) of the approved request currently in effect.
 */
public record WhosOutEntryDTO(
        String employeeId,
        String name,
        String employeeCode,
        String leaveTypeName,
        String colorKey,
        String returnsOn) {
}
