package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Mirrors {@code HelpdeskActionSchema} (validators/helpdesk.schema.ts):
 * action assign|start|resolve|close|reopen. Per-action required fields
 * (assigneeEmail for assign, resolution for resolve) are enforced by the
 * service implementation, as in TS.
 */
public record HelpdeskActionRequest(
        @NotBlank @Pattern(regexp = "assign|start|resolve|close|reopen") String action,
        @Email @Size(max = 120) String assigneeEmail,
        @Size(min = 5, max = 1000) String resolution) {
}
