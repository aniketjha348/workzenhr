package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.platformadmin.application.DashboardService;
import com.workzenhr.modules.platformadmin.application.DashboardDto;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.workzenhr.common.api.GlobalExceptionHandler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlatformActorResolverTest {

    @AfterEach
    void clear() {
        SessionContextHolder.clear();
    }

    private static void signIn(String role, SessionScope scope) {
        SessionContextHolder.set(new CurrentUser("u-1", scope == SessionScope.TENANT ? "t-1" : null,
                "ops@workzenhr.example", "Ops", role, "ACTIVE", null, false, List.of(), scope), "s-1");
    }

    @Test
    void anonymousCallerIsRejectedWith401() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT));
        assertEquals(401, ex.status());
    }

    @Test
    void tenantSessionCannotReachThePlatformConsole() {
        signIn("OWNER", SessionScope.TENANT);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT));
        assertEquals(401, ex.status());
    }

    @Test
    void supportCannotPerformOperationsActions() {
        signIn("SUPPORT", SessionScope.PLATFORM);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS));
        assertEquals(403, ex.status());
        assertTrue(ex.getMessage().contains("OPERATIONS"));
    }

    @Test
    void supportMeetsSupportGateAndCarriesRealActor() {
        signIn("SUPPORT", SessionScope.PLATFORM);
        var actor = PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        assertEquals("u-1", actor.actorId());
        assertEquals("ops@workzenhr.example", actor.actorEmail());
        assertEquals("SUPPORT", actor.actorRole());
    }

    @Test
    void superAdminSatisfiesEveryGate() {
        signIn("SUPER_ADMIN", SessionScope.PLATFORM);
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN);
    }

    @Test
    void roleHierarchyIsOrdered() {
        assertTrue(PlatformActorResolver.roleSatisfies("SUPER_ADMIN", "SUPPORT"));
        assertTrue(PlatformActorResolver.roleSatisfies("OPERATIONS", "SUPPORT"));
        assertTrue(!PlatformActorResolver.roleSatisfies("SUPPORT", "SUPER_ADMIN"));
        assertTrue(!PlatformActorResolver.roleSatisfies(null, "SUPPORT"));
    }

    @Test
    void dashboardEndpointIsGatedAtTheHttpLayer() throws Exception {
        DashboardService service = mock(DashboardService.class);
        when(service.getDashboard()).thenReturn(new DashboardDto(
                null, null, null, null, null, null));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new PlatformDashboardController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        // No session at all: the old resolver silently acted as "system".
        mvc.perform(get("/api/v1/platform/dashboard")).andExpect(status().isUnauthorized());

        signIn("SUPPORT", SessionScope.PLATFORM);
        mvc.perform(get("/api/v1/platform/dashboard")).andExpect(status().isOk());
    }
}
