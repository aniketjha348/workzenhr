package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/**
 * Port of TS {@code LeaveRequestListQuerySchema}. Defaults applied by the
 * service: scope mine, page 1, pageSize 15 (max 100).
 */
public record LeaveRequestListQuery(
        @Pattern(regexp = "mine|team|all") String scope,
        @Pattern(regexp = "PENDING|APPROVED|REJECTED|CANCELLED") String status,
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer pageSize) {
}
