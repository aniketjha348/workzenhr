package com.workzenhr.modules.auth.application;

import java.time.LocalDateTime;

/**
 * One live session/device of the signed-in caller. Never carries the token
 * hash; {@code current} marks the session serving this request.
 */
public record SessionDTO(
        String id,
        String userType,
        String role,
        String ip,
        String userAgent,
        LocalDateTime createdAt,
        LocalDateTime lastUsedAt,
        LocalDateTime expiresAt,
        boolean current) {
}
