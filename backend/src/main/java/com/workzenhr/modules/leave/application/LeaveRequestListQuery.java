package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of TS {@code LeaveRequestListQuerySchema}. Defaults applied by the
 * service: scope mine, page 1, pageSize 15 (max 100). {@code employeeId}
 * narrows a team/all list to one employee (Employee 360°; requires
 * {@code leave:read_all}, validated in {@code LeaveRequestListSupport}).
 */
public record LeaveRequestListQuery(
        @Pattern(regexp = "mine|team|all") String scope,
        @Pattern(regexp = "PENDING|APPROVED|REJECTED|CANCELLED") String status,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer pageSize,
        @Size(max = 64) String employeeId) {

    /** Pre-Employee-360 constructor (no per-employee narrowing). */
    public LeaveRequestListQuery(String scope, String status, Integer page, Integer pageSize) {
        this(scope, status, page, pageSize, null);
    }
}
