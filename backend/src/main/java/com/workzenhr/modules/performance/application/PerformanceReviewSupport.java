package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;

/**
 * Shared helpers for {@code PerformanceReviewServiceImpl} (tenant guard,
 * permission check, paging/scope normalisation and coded
 * {@link BusinessException} factories), extracted verbatim. Stateless.
 */
final class PerformanceReviewSupport {

    private PerformanceReviewSupport() {
    }

    static String requireTenant(ReviewActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw validation("Tenant context is required.");
        }
        return ctx.tenantId();
    }

    static boolean hasPermission(ReviewActorContext ctx, String permission) {
        // TS hasPerm: a "*" grant satisfies every permission.
        return ctx != null && ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }

    static String normalizeScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return "mine";
        }
        String normalized = scope.trim();
        if (!"mine".equals(normalized) && !"pending".equals(normalized) && !"all".equals(normalized)) {
            throw validation("Unknown review scope: " + scope);
        }
        return normalized;
    }

    static int normalizePage(int page) {
        return page < 1 ? 1 : page;
    }

    static int normalizePageSize(int pageSize) {
        if (pageSize < 1) {
            return 50;
        }
        return Math.min(pageSize, 100);
    }

    static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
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
