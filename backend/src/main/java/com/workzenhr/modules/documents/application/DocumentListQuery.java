package com.workzenhr.modules.documents.application;

/**
 * Port of {@code DocumentListQuerySchema} (validators/document.schema.ts):
 * category max 64; search trimmed max 120; page &gt;= 1; pageSize 1..100;
 * {@code expiring} is the raw query string ("1" means expires soon).
 * {@code days} widens/narrows the expiring window (default 45, clamped
 * 1..365) so the UI chip and the filter can agree on 30 days.
 * All fields optional; null page/pageSize fall back to 1/24 in the service.
 */
public record DocumentListQuery(
        String category, String employeeId, String expiring, String search,
        Integer page, Integer pageSize, Integer days) {

    /** Legacy shape: default expiring window. */
    public DocumentListQuery(String category, String employeeId, String expiring, String search,
                             Integer page, Integer pageSize) {
        this(category, employeeId, expiring, search, page, pageSize, null);
    }
}
