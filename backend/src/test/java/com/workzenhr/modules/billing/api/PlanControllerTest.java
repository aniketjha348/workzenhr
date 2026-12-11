package com.workzenhr.modules.billing.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.billing.application.PlanCreateRequest;
import com.workzenhr.modules.billing.application.PlanListResponseDTO;
import com.workzenhr.modules.billing.application.PlanPatchRequest;
import com.workzenhr.modules.billing.application.PlanService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Role-rank gates for the platform plan catalog (audit H-1).
 *
 * <p>Mirrors the established pattern in {@code WebhookControllerTest} /
 * {@code PlatformActorResolverTest}: the real session identity is placed in
 * {@link SessionContextHolder} and the controller must enforce the minimum
 * platform role via {@code CurrentUserProvider.requirePlatformUser(minRole)}
 * (SUPPORT=1, OPERATIONS=2, SUPER_ADMIN=3) before any service call.
 * TS gates: list=SUPPORT, create=SUPER_ADMIN, patch=SUPER_ADMIN.
 */
class PlanControllerTest {

    private static final String BASE = "/api/v1/platform/plans";
    private static final String CREATE_BODY =
            "{\"key\":\"pro-plan\",\"name\":\"Pro\",\"perSeatMonthlyPaise\":1000}";
    private static final String PATCH_BODY = "{\"name\":\"Pro\"}";

    private PlanService planService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        planService = mock(PlanService.class);
        PlanController controller = new PlanController(planService, new CurrentUserProviderImpl());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
    }

    private static void signIn(String role) {
        SessionContextHolder.set(new CurrentUser("p1", null, "op@example.com", "Op", role,
                "ACTIVE", null, false, List.of(), SessionScope.PLATFORM), "s1");
    }

    @Test
    void supportCanListPlans() throws Exception {
        signIn("SUPPORT");
        when(planService.listPlans()).thenReturn(new PlanListResponseDTO(List.of(), 0, 1, 15));

        mockMvc.perform(get(BASE)).andExpect(status().isOk());

        verify(planService).listPlans();
    }

    @Test
    void supportCannotCreatePlan() throws Exception {
        signIn("SUPPORT");

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());

        verify(planService, never()).createPlan(any(PlanCreateRequest.class));
    }

    @Test
    void supportCannotPatchPlan() throws Exception {
        signIn("SUPPORT");

        mockMvc.perform(patch(BASE + "/plan-1").contentType(MediaType.APPLICATION_JSON)
                        .content(PATCH_BODY))
                .andExpect(status().isForbidden());

        verify(planService, never()).patchPlan(anyString(), any(PlanPatchRequest.class));
    }

    @Test
    void operationsCannotCreateOrPatchPlan() throws Exception {
        signIn("OPERATIONS");
        when(planService.createPlan(any(PlanCreateRequest.class))).thenReturn(null);
        when(planService.patchPlan(anyString(), any(PlanPatchRequest.class))).thenReturn(null);

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(BASE + "/plan-1").contentType(MediaType.APPLICATION_JSON)
                        .content(PATCH_BODY))
                .andExpect(status().isForbidden());

        verify(planService, never()).createPlan(any(PlanCreateRequest.class));
        verify(planService, never()).patchPlan(anyString(), any(PlanPatchRequest.class));
    }

    @Test
    void superAdminCanCreateAndPatchPlan() throws Exception {
        signIn("SUPER_ADMIN");
        when(planService.createPlan(any(PlanCreateRequest.class))).thenReturn(null);
        when(planService.patchPlan(anyString(), any(PlanPatchRequest.class))).thenReturn(null);

        mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isOk());
        mockMvc.perform(patch(BASE + "/plan-1").contentType(MediaType.APPLICATION_JSON)
                        .content(PATCH_BODY))
                .andExpect(status().isOk());

        verify(planService).createPlan(any(PlanCreateRequest.class));
        verify(planService).patchPlan(anyString(), any(PlanPatchRequest.class));
    }
}
