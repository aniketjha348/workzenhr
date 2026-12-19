package com.workzenhr.modules.documents.application;

/**
 * Category taxonomy entry (issue #116). Replaces free-text category entry in
 * the picker and carries the planned per-category retention window.
 * {@code retentionMonths} is informational for now: retention enforcement is
 * a later job (documented, not faked).
 */
public record DocumentCategoryDTO(
        String value,
        String label,
        int retentionMonths,
        boolean requiresExpiry,
        String description) {
}
