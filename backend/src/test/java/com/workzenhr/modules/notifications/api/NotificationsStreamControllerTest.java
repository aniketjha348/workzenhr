package com.workzenhr.modules.notifications.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.notifications.application.NotificationService;
import com.workzenhr.modules.notifications.application.NotificationStreamService;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The realtime surface contract: the stream is opened only after the session
 * resolves, it is a {@code text/event-stream}, and it is subscribed under the
 * session's own {@code (tenantId,userId)} — never a client-supplied identity.
 */
class NotificationsStreamControllerTest {

    private NotificationService notificationService;
    private NotificationStreamService streamService;
    private CurrentUserProvider currentUserProvider;
    private PlatformSettingsPort platformSettingsPort;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        notificationService = mock(NotificationService.class);
        streamService = mock(NotificationStreamService.class);
        currentUserProvider = mock(CurrentUserProvider.class);
        platformSettingsPort = mock(PlatformSettingsPort.class);
        when(platformSettingsPort.currentSettings()).thenReturn(java.util.Optional.empty());
        NotificationsController controller = new NotificationsController(
                notificationService, streamService, currentUserProvider, platformSettingsPort);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static CurrentUser user() {
        return new CurrentUser("user-1", "tenant-1", "hr@example.com", "HR", "HR_ADMIN",
                "ACTIVE", "emp-1", false, List.of("ess:access"), SessionScope.TENANT);
    }

    @Test
    void streamOpensForTheSessionUserAsEventStream() throws Exception {
        when(currentUserProvider.requireTenantUser()).thenReturn(user());
        when(streamService.subscribe("tenant-1", "user-1")).thenReturn(new SseEmitter());

        MvcResult result = mockMvc.perform(get("/api/v1/tenant/notifications/stream"))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andReturn();

        // The handler must return a stream, never the JSON envelope: MockMvc
        // does not flush SSE headers at initial dispatch, so the contract is
        // asserted through the async start plus an empty response body.
        assertTrue(result.getRequest().isAsyncStarted());
        assertTrue(!result.getResponse().getContentAsString().contains("success"));
        verify(streamService).subscribe("tenant-1", "user-1");
    }

    @Test
    void maintenanceBlocksMarkReadButNotTheInbox() throws Exception {
        when(currentUserProvider.requireTenantUser()).thenReturn(user());
        when(platformSettingsPort.currentSettings()).thenReturn(java.util.Optional.of(
                new PlatformSettingsData(java.util.Map.of(), true, "Planned maintenance until 04:00")));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/tenant/notifications/n-1/read"))
                .andExpect(status().isForbidden());
        verify(notificationService, never()).markAsRead(anyString(), anyString(), anyString());

        mockMvc.perform(get("/api/v1/tenant/notifications"))
                .andExpect(status().isOk());
        verify(notificationService).listNotifications(anyString(), anyString(), any(), any(), any(), any());
    }

    @Test
    void wildcardHolderBypassesMaintenance() throws Exception {
        CurrentUser owner = new CurrentUser("user-1", "tenant-1", "o@example.com", "Owner", "OWNER",
                "ACTIVE", "emp-1", false, List.of("*"), SessionScope.TENANT);
        when(currentUserProvider.requireTenantUser()).thenReturn(owner);
        when(platformSettingsPort.currentSettings()).thenReturn(java.util.Optional.of(
                new PlatformSettingsData(java.util.Map.of(), true, "maintenance")));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/tenant/notifications/read-all"))
                .andExpect(status().isOk());
        verify(notificationService).markAllAsRead("tenant-1", "user-1");
    }

    @Test
    void unauthenticatedStreamIs401AndNeverSubscribes() throws Exception {
        when(currentUserProvider.requireTenantUser())
                .thenThrow(new BusinessException("UNAUTHORIZED", 401, "Please sign in to continue."));

        mockMvc.perform(get("/api/v1/tenant/notifications/stream"))
                .andExpect(status().isUnauthorized());

        verify(streamService, never()).subscribe(anyString(), anyString());
    }
}
