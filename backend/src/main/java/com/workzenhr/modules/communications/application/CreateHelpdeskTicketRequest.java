package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Mirrors {@code HelpdeskCreateSchema} (validators/helpdesk.schema.ts):
 * subject 3-140, body 5-2000, category GENERAL|PAYROLL|LEAVE|IT|HR_POLICY|FACILITIES,
 * priority LOW|NORMAL|HIGH.
 */
public record CreateHelpdeskTicketRequest(
        @NotBlank @Size(min = 3, max = 140) String subject,
        @NotBlank @Size(min = 5, max = 2000) String body,
        @Pattern(regexp = "GENERAL|PAYROLL|LEAVE|IT|HR_POLICY|FACILITIES|CONFIDENTIAL") String category,
        @Pattern(regexp = "LOW|NORMAL|HIGH") String priority) {
}
