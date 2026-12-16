package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import java.util.Locale;

/** Shared static value/state helpers formerly private statics in {@code TenantServiceImpl}. */
final class TenantServiceSupport {

    private TenantServiceSupport() {
    }

    static boolean isDeleted(Tenant tenant) {
        return "DELETED".equals(tenant.getStatus()) || tenant.getDeletedAt() != null;
    }

    static String searchPattern(String search) {
        String trimmed = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? "%" : "%" + trimmed + "%";
    }

    static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    static String normalizeSlug(String slug) {
        return slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
    }

    static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    static String trimmed(String value) {
        return value == null ? null : value.trim();
    }

    static BusinessException slugConflict(String slug) {
        return new BusinessException(ErrorCodes.CONFLICT, 409,
                "A workspace with slug \"" + slug + "\" already exists.");
    }
}
