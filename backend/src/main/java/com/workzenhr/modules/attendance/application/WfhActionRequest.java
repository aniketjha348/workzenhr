package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** PATCH payload: approve | reject (approver) or cancel (requester). */
public record WfhActionRequest(
        @NotBlank @Pattern(regexp = "approve|reject|cancel", message = "action must be approve, reject or cancel.")
                String action,
        @Size(max = 512) String note) {
}
