package com.workzenhr.modules.performance.application;

import com.workzenhr.modules.performance.domain.PerformanceReview;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.util.ArrayList;
import java.util.List;

/**
 * Review DTO mapping and display-name resolution, extracted verbatim from
 * {@code PerformanceReviewServiceImpl}. A null directory port yields null
 * names — never fabricated ones (the deferred employees-module join).
 * Timestamps render as ISO-8601 strings, matching the TS DTO wire shape.
 */
final class PerformanceReviewDtoMapper {

    private final EmployeeDirectoryPort directoryPort;

    PerformanceReviewDtoMapper(EmployeeDirectoryPort directoryPort) {
        this.directoryPort = directoryPort;
    }

    /** Tenant-aware: names via foundation directory port (Wave AE). */
    PerformanceReviewDTO toDTOWithNames(PerformanceReview r) {
        String empName = null; String empCode = null; String revName = null;
        if (directoryPort != null && r != null && r.getTenantId() != null) {
            List<String> ids = new ArrayList<>();
            if (r.getEmployeeId() != null) ids.add(r.getEmployeeId());
            if (r.getReviewerId() != null && !r.getReviewerId().equals(r.getEmployeeId())) ids.add(r.getReviewerId());
            var map = directoryPort.summariesById(r.getTenantId(), ids);
            var emp = r.getEmployeeId() == null ? null : map.get(r.getEmployeeId());
            var rev = r.getReviewerId() == null ? null : map.get(r.getReviewerId());
            if (emp != null) { empName = emp.displayName(); empCode = emp.employeeCode(); }
            if (rev != null) { revName = rev.displayName(); }
        }
        PerformanceReviewDTO base = toDTO(r);
        return new PerformanceReviewDTO(base.id(), base.employeeId(), empName, empCode,
                base.reviewerId(), revName, base.cycleName(), base.periodStart(), base.periodEnd(),
                base.status(), base.dueDate(), base.ratings(), base.overallRating(), base.strengths(),
                base.improvements(), base.employeeComment(), base.submittedAt(), base.acknowledgedAt());
    }

    static PerformanceReviewDTO toDTO(PerformanceReview r) {
        return new PerformanceReviewDTO(
                r.getId(),
                r.getEmployeeId(),
                null,
                null,
                r.getReviewerId(),
                null,
                r.getCycleName(),
                r.getPeriodStart(),
                r.getPeriodEnd(),
                r.getStatus(),
                r.getDueDate(),
                ReviewRatingsPayload.toRatingsDTO(r.getRatings()),
                r.getOverallRating(),
                r.getStrengths(),
                r.getImprovements(),
                r.getEmployeeComment(),
                r.getSubmittedAt() != null ? r.getSubmittedAt().toString() : null,
                r.getAcknowledgedAt() != null ? r.getAcknowledgedAt().toString() : null);
    }
}
