package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.performance.domain.PerformanceReview;
import com.workzenhr.modules.performance.infrastructure.PerformanceReviewRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PERF-01: supplied employee/reviewer ids are re-validated through the
 * tenant-scoped directory on review create (invalid, deleted, inactive,
 * stale and cross-tenant ids are rejected).
 */
class PerformanceReviewServiceImplTest {

    private PerformanceReviewRepository repository;
    private EmployeeDirectoryPort directory;

    @BeforeEach
    void setUp() {
        repository = mock(PerformanceReviewRepository.class);
        directory = mock(EmployeeDirectoryPort.class);
        when(directory.summariesById(eq("tenant-1"), any())).thenReturn(Map.of());
        when(repository.save(any(PerformanceReview.class))).thenAnswer(inv -> {
            PerformanceReview review = inv.getArgument(0);
            if (review.getId() == null) {
                review.setId("review-1");
            }
            return review;
        });
    }

    private static ReviewActorContext hr() {
        return new ReviewActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "u-hr", "emp-hr",
                List.of("performance:manage_cycles"));
    }

    private static PerformanceReviewCreateRequestDTO body(String employeeId, String reviewerId) {
        return new PerformanceReviewCreateRequestDTO(employeeId, reviewerId, "H1 2026",
                "2026-01-01", "2026-06-30", null);
    }

    private PerformanceReviewServiceImpl service() {
        return new PerformanceReviewServiceImpl(repository, directory);
    }

    @Test
    void createRejectsEmployeeOutsideTheTenantDirectory() {
        when(directory.isLiveEmployee("tenant-1", "emp-ghost")).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service().createReview(hr(), body("emp-ghost", null)));

        assertEquals("EMPLOYEE_NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
        verify(repository, never()).save(any());
    }

    @Test
    void createRejectsInactiveOrExitedReviewer() {
        when(directory.isLiveEmployee("tenant-1", "emp-1")).thenReturn(true);
        when(directory.isActiveEmployee("tenant-1", "rev-exited")).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service().createReview(hr(), body("emp-1", "rev-exited")));

        assertEquals("REVIEWER_NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
        verify(repository, never()).save(any());
    }

    @Test
    void createAcceptsLiveEmployeeAndActiveReviewer() {
        when(directory.isLiveEmployee("tenant-1", "emp-1")).thenReturn(true);
        when(directory.isActiveEmployee("tenant-1", "rev-1")).thenReturn(true);
        when(repository.findByTenantIdAndEmployeeIdAndCycleName("tenant-1", "emp-1", "H1 2026"))
                .thenReturn(Optional.empty());

        PerformanceReviewDTO dto = service().createReview(hr(), body("emp-1", "rev-1"));

        assertEquals("emp-1", dto.employeeId());
        assertEquals("rev-1", dto.reviewerId());
        assertEquals("IN_PROGRESS", dto.status());
    }

    @Test
    void createAllowsReviewerlessReviewWhenEmployeeIsLive() {
        when(directory.isLiveEmployee("tenant-1", "emp-1")).thenReturn(true);
        when(repository.findByTenantIdAndEmployeeIdAndCycleName("tenant-1", "emp-1", "H1 2026"))
                .thenReturn(Optional.empty());

        PerformanceReviewDTO dto = service().createReview(hr(), body("emp-1", null));

        assertEquals("emp-1", dto.employeeId());
        assertEquals(null, dto.reviewerId());
    }
}
