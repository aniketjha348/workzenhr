package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/** One recorded {@link com.workzenhr.platform.tenant.MailPort} attempt for the console. */
public record MailAttemptDto(
        Instant at,
        String status,
        String category,
        String to,
        String subject,
        String detail) {
}
