package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;

/**
 * Shared actor/permission helpers for the issue #113 cycle engine services.
 * Same rules as the existing review/goal support: tenant from the session
 * context, {@code "*"} satisfies every permission.
 */
final class PerformanceAccess {

    static final String PERM_READ_ALL = "performance:read_all";
    static final String PERM_WRITE = "performance:write";
    static final String PERM_MANAGE_CYCLES = "performance:manage_cycles";

    private PerformanceAccess() {
    }

    static String requireTenant(ReviewActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw validation("Tenant context is required.");
        }
        return ctx.tenantId();
    }

    static boolean hasPermission(ReviewActorContext ctx, String permission) {
        return ctx != null && ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }

    static boolean canManage(ReviewActorContext ctx) {
        return hasPermission(ctx, PERM_MANAGE_CYCLES);
    }

    static boolean canReadAll(ReviewActorContext ctx) {
        return hasPermission(ctx, PERM_READ_ALL);
    }

    static boolean isMe(ReviewActorContext ctx, String employeeId) {
        return ctx != null && ctx.employeeId() != null && !ctx.employeeId().isBlank()
                && ctx.employeeId().equals(employeeId);
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static String requireText(String value, String message) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            throw validation(message);
        }
        return trimmed;
    }

    static double requireRating(Double rating, String message) {
        if (rating == null || rating < 1d || rating > 5d) {
            throw validation(message);
        }
        return rating;
    }

    static BusinessException notFound(String message) {
        return new BusinessException(ErrorCodes.NOT_FOUND, 404, message);
    }

    static BusinessException forbidden(String message) {
        return new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
    }

    static BusinessException conflict(String message) {
        return new BusinessException(ErrorCodes.CONFLICT, 409, message);
    }

    static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }
}
