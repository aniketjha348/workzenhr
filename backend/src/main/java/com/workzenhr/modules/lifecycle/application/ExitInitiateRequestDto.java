package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code ExitInitiateSchema} in {@code validators/exit.schema.ts}.
 * noticeDate / lastWorkingDate are YYYY-MM-DD strings, as in Prisma.
 * V14: {@code flowId} optionally selects the active {@code ExitFlowConfig}
 * for the type (its clearance steps seed the checklist instead of the
 * generic EXIT templates); when omitted, the single active flow for the
 * type is auto-resolved if one exists.
 */
public record ExitInitiateRequestDto(
        @NotBlank @Size(min = 1, max = 64) String employeeId,
        @NotBlank @Pattern(regexp = "RESIGNATION|TERMINATION|DECEASED|RETIREMENT|CONTRACT_END") String type,
        @NotBlank @Size(min = 3, max = 500) String reason,
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String noticeDate,
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String lastWorkingDate,
        @Size(max = 1000) String notes,
        @Size(max = 64) String flowId) {

    /** Legacy arity (pre-V14). */
    public ExitInitiateRequestDto(String employeeId, String type, String reason, String noticeDate,
                                  String lastWorkingDate, String notes) {
        this(employeeId, type, reason, noticeDate, lastWorkingDate, notes, null);
    }
}
