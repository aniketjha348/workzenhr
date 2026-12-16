package com.workzenhr.modules.reports.application;

import java.util.Optional;

/**
 * Report names accepted by {@code GET /api/v1/tenant/reports/{report}} — port of
 * {@code REPORT_KEYS} ({@code validators/report.schema.ts}). Any other key is
 * rejected with "Unknown report." before query parsing/auth (TS gate order).
 */
public enum ReportKey {

    HEADCOUNT("headcount"),
    ATTENDANCE("attendance"),
    LEAVE("leave"),
    PAYROLL("payroll"),
    ATTRITION("attrition"),
    RECRUITMENT("recruitment");

    private final String key;

    ReportKey(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<ReportKey> fromKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        for (ReportKey value : values()) {
            if (value.key.equals(key)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
