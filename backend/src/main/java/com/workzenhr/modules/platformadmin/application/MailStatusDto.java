package com.workzenhr.modules.platformadmin.application;

import java.util.List;

/** Effective deployment mail-delivery status (read-only, no secrets). */
public record MailStatusDto(
        String adapter,
        boolean enabled,
        String fromAddress,
        String smtpHost,
        Integer smtpPort,
        List<MailAttemptDto> recentAttempts) {
}
