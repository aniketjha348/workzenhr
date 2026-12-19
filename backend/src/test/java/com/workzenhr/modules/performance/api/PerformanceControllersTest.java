package com.workzenhr.modules.performance.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.performance.application.GoalActorContext;
import com.workzenhr.modules.performance.application.GoalCreateRequestDTO;
import com.workzenhr.modules.performance.application.GoalDTO;
import com.workzenhr.modules.performance.application.GoalListQueryDTO;
import com.workzenhr.modules.performance.application.GoalService;
import com.workzenhr.modules.performance.application.OverviewActorContext;
import com.workzenhr.modules.performance.application.PerformanceOverviewDTO;
import com.workzenhr.modules.performance.application.PerformanceOverviewService;
import com.workzenhr.modules.performance.application.PerformanceReviewCreateRequestDTO;
import com.workzenhr.modules.performance.application.PerformanceReviewDTO;
import com.workzenhr.modules.performance.application.PerformanceReviewService;
import com.workzenhr.modules.performance.application.ReviewActorContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Wave X: performance controllers build actor contexts exclusively from the
 * authenticated tenant session (never headers/body), and review create is
 * gated on performance:manage_cycles before the service is called.
 */
class PerformanceControllersTest {

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("user-7", "tenant-3", "hr@acme.example.com", "HR", "HR_ADMIN",
                "ACTIVE", "emp-9", false, permissions, SessionScope.TENANT);
    }

    private static GoalDTO goal() {
        return new GoalDTO("g1", "emp-9", "Emp Nine", "Ship it", null, "revenue",
                100.0, 40.0, "INR", 40, "ACTIVE", "Q1 2026", "2026-03-31", null, 100, "INDIVIDUAL");
    }

    private static PerformanceReviewDTO review() {
        return new PerformanceReviewDTO("r1", "emp-9", "Emp Nine", "E009", "rev-1", "Rev One",
                "2026 Annual", "2026-01-01", "2026-12-31", "DRAFT", null, null, null,
                null, null, null, null, null);
    }

    @Test
    void goalListBuildsContextFromSession() {
        GoalService service = mock(GoalService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser()).thenReturn(user(List.of("performance:read")));
        when(service.listGoals(any(), any())).thenReturn(
                new com.workzenhr.modules.performance.application.GoalListResponseDTO(
                        List.of(goal()), 1, 1, 50));

        GoalController controller = new GoalController(service, provider);
        controller.listGoals("mine", null, 1, 50);

        ArgumentCaptor<GoalActorContext> captor = ArgumentCaptor.forClass(GoalActorContext.class);
        verify(service).listGoals(captor.capture(), any(GoalListQueryDTO.class));
        assertEquals("tenant-3", captor.getValue().tenantId());
        assertEquals("hr@acme.example.com", captor.getValue().actorEmail());
        assertEquals("emp-9", captor.getValue().employeeId());
        assertEquals(List.of("performance:read"), captor.getValue().permissions());
    }

    @Test
    void goalCreatePropagatesSessionFailure() {
        GoalService service = mock(GoalService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser()).thenThrow(
                new BusinessException("unauthenticated", 401, "Sign in required."));

        GoalController controller = new GoalController(service, provider);
        GoalCreateRequestDTO body = new GoalCreateRequestDTO(
                "emp-9", "Ship it", null, "revenue", 100.0, null, null, "Q1 2026", null, null, null, null);

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.createGoal(body));
        assertEquals(401, ex.status());
        verify(service, never()).createGoal(any(), any());
    }

    @Test
    void reviewCreateRequiresManageCyclesPermission() {
        PerformanceReviewService service = mock(PerformanceReviewService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("performance:manage_cycles")).thenReturn(user(List.of("*")));
        when(service.createReview(any(), any())).thenReturn(review());

        PerformanceReviewController controller = new PerformanceReviewController(service, provider);
        PerformanceReviewCreateRequestDTO body = new PerformanceReviewCreateRequestDTO(
                "emp-9", "rev-1", "2026 Annual", "2026-01-01", "2026-12-31", null);
        controller.createReview(body);

        ArgumentCaptor<ReviewActorContext> captor = ArgumentCaptor.forClass(ReviewActorContext.class);
        verify(service).createReview(captor.capture(), any(PerformanceReviewCreateRequestDTO.class));
        assertEquals("tenant-3", captor.getValue().tenantId());
        assertEquals("user-7", captor.getValue().actorUserId());
        assertEquals("emp-9", captor.getValue().employeeId());
    }

    @Test
    void reviewCreateDeniedByProviderNeverCallsService() {
        PerformanceReviewService service = mock(PerformanceReviewService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser("performance:manage_cycles")).thenThrow(
                new BusinessException("forbidden", 403, "Missing permission."));

        PerformanceReviewController controller = new PerformanceReviewController(service, provider);
        PerformanceReviewCreateRequestDTO body = new PerformanceReviewCreateRequestDTO(
                "emp-9", "rev-1", "2026 Annual", "2026-01-01", "2026-12-31", null);

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.createReview(body));
        assertEquals(403, ex.status());
        verify(service, never()).createReview(any(), any());
    }

    @Test
    void overviewBuildsContextFromSession() {
        PerformanceOverviewService service = mock(PerformanceOverviewService.class);
        CurrentUserProvider provider = mock(CurrentUserProvider.class);
        when(provider.requireTenantUser()).thenReturn(user(List.of("performance:read")));
        when(service.getPerformanceOverview(any())).thenReturn(
                new PerformanceOverviewDTO(List.of(), List.of(), List.of()));

        PerformanceOverviewController controller =
                new PerformanceOverviewController(service, provider);
        controller.getOverview();

        ArgumentCaptor<OverviewActorContext> captor = ArgumentCaptor.forClass(OverviewActorContext.class);
        verify(service).getPerformanceOverview(captor.capture());
        assertEquals("tenant-3", captor.getValue().tenantId());
        assertEquals("emp-9", captor.getValue().employeeId());
    }
}
