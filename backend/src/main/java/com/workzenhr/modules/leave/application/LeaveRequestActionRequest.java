package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of TS {@code LeaveRequestActionSchema} (PATCH requests/[id]):
 * action approve | reject | cancel, optional note (max 400).
 */
public record LeaveRequestActionRequest(
        @NotBlank @Pattern(regexp = "approve|reject|cancel") String action,
        @Size(max = 400) String note) {
}
