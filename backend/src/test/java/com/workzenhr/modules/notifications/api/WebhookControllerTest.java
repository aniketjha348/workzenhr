package com.workzenhr.modules.notifications.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.application.TenantPermissions;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.notifications.webhook.application.CreateWebhookSubscriptionRequest;
import com.workzenhr.modules.notifications.webhook.application.WebhookDeliveryHealth;
import com.workzenhr.modules.notifications.webhook.application.WebhookDeliveryView;
import com.workzenhr.modules.notifications.webhook.application.WebhookService;
import com.workzenhr.modules.notifications.webhook.application.WebhookSubscriptionCreated;
import com.workzenhr.modules.notifications.webhook.application.WebhookSubscriptionView;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Session-gated webhook management surface. The REAL
 * {@link CurrentUserProviderImpl} + {@link SessionContextHolder} are used
 * (not a stubbed provider), so these tests also prove the role wiring:
 * EMPLOYEE permissions come from {@code TenantPermissions.resolve} and
 * genuinely lack {@code notifications:manage_webhooks}, while HR_ADMIN /
 * HR_MANAGER hold it and OWNER passes through {@code "*"}.
 */
class WebhookControllerTest {

    private static final String BASE = "/api/v1/tenant/notifications/webhooks";
    private static final String SECRET = "one-time-signing-secret";

    private WebhookService webhookService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        webhookService = mock(WebhookService.class);
        WebhookController controller = new WebhookController(
                webhookService, new CurrentUserProviderImpl());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
    }

    private static CurrentUser sessionUser(String role) {
        return new CurrentUser("user-1", "tenant-1", "hr@example.com", "HR", role,
                "ACTIVE", "emp-1", false, TenantPermissions.resolve(role), SessionScope.TENANT);
    }

    private static WebhookSubscriptionView view(String id) {
        Instant now = Instant.parse("2026-12-10T10:00:00Z");
        return new WebhookSubscriptionView(id, "hooks", "leave.decided",
                "https://hooks.example.com/leave", true, "user-1", now, now);
    }

    @Test
    void hrRolesHoldManageWebhooksAndEmployeeDoesNot() {
        assertTrue(TenantPermissions.resolve("HR_ADMIN")
                .contains(TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS));
        assertTrue(TenantPermissions.resolve("HR_MANAGER")
                .contains(TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS));
        assertFalse(TenantPermissions.resolve("EMPLOYEE")
                .contains(TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS));
        assertEquals("notifications:manage_webhooks",
                TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS);
    }

    @Test
    void employeeGets403OnCreateAndServiceIsNeverCalled() throws Exception {
        SessionContextHolder.set(sessionUser("EMPLOYEE"), "sess-1");

        mockMvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"hooks\",\"eventType\":\"leave.decided\","
                                + "\"targetUrl\":\"https://hooks.example.com/leave\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.FORBIDDEN));

        verify(webhookService, never()).createSubscription(
                anyString(), anyString(), any(CreateWebhookSubscriptionRequest.class));
    }

    @Test
    void employeeGets403OnListReadsAreManageGatedToo() throws Exception {
        SessionContextHolder.set(sessionUser("EMPLOYEE"), "sess-1");

        mockMvc.perform(get(BASE)).andExpect(status().isForbidden());

        verify(webhookService, never()).listSubscriptions(anyString());
    }

    @Test
    void createReturnsSigningSecretExactlyOnceWithSessionTenantAndActor() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        when(webhookService.createSubscription(anyString(), anyString(),
                any(CreateWebhookSubscriptionRequest.class)))
                .thenReturn(new WebhookSubscriptionCreated(view("s1"), SECRET));

        mockMvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"hooks\",\"eventType\":\"leave.decided\","
                                + "\"targetUrl\":\"https://hooks.example.com/leave\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.signingSecret").value(SECRET))
                .andExpect(jsonPath("$.data.subscription.id").value("s1"))
                .andExpect(jsonPath("$.data.subscription.targetUrl")
                        .value("https://hooks.example.com/leave"))
                .andExpect(jsonPath("$.data.subscription.active").value(true));

        ArgumentCaptor<CreateWebhookSubscriptionRequest> captor =
                ArgumentCaptor.forClass(CreateWebhookSubscriptionRequest.class);
        verify(webhookService).createSubscription(
                org.mockito.ArgumentMatchers.eq("tenant-1"),
                org.mockito.ArgumentMatchers.eq("user-1"), captor.capture());
        assertEquals("leave.decided", captor.getValue().eventType());
        assertEquals("https://hooks.example.com/leave", captor.getValue().targetUrl());
        assertEquals("hooks", captor.getValue().name());
    }

    @Test
    void listNeverExposesTheSigningSecret() throws Exception {
        SessionContextHolder.set(sessionUser("HR_MANAGER"), "sess-1");
        when(webhookService.listSubscriptions("tenant-1")).thenReturn(List.of(view("s1")));

        String body = mockMvc.perform(get(BASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("s1"))
                .andExpect(jsonPath("$.data[0].eventType").value("leave.decided"))
                .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains(SECRET), "list must never carry the secret value");
        assertFalse(body.toLowerCase().contains("signingsecret"),
                "list view has no secret field at all");
    }

    @Test
    void disableForeignTenantSubscriptionIs404() throws Exception {
        SessionContextHolder.set(sessionUser("OWNER"), "sess-1");
        when(webhookService.disableSubscription("tenant-1", "s-other"))
                .thenThrow(new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Webhook subscription not found."));

        mockMvc.perform(post(BASE + "/s-other/disable"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.NOT_FOUND));

        verify(webhookService).disableSubscription("tenant-1", "s-other");
    }

    @Test
    void deliveriesListMapsHealthFieldsWithoutPayload() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        Instant deliveredAt = Instant.parse("2026-12-10T09:30:00Z");
        when(webhookService.listDeliveries("tenant-1", "s1", 10)).thenReturn(List.of(
                new WebhookDeliveryView("d1", "s1", "leave.decided", "FAILED", 5,
                        "HTTP 500 from webhook receiver", 500, deliveredAt, null,
                        null, deliveredAt),
                new WebhookDeliveryView("d2", "s1", "leave.decided", "SUCCEEDED", 1,
                        null, 200, deliveredAt, null, deliveredAt, deliveredAt)));

        mockMvc.perform(get(BASE + "/s1/deliveries").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("d1"))
                .andExpect(jsonPath("$.data[0].status").value("FAILED"))
                .andExpect(jsonPath("$.data[0].attemptCount").value(5))
                .andExpect(jsonPath("$.data[0].lastError")
                        .value("HTTP 500 from webhook receiver"))
                .andExpect(jsonPath("$.data[0].lastResponseStatus").value(500))
                .andExpect(jsonPath("$.data[1].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data[1].attemptCount").value(1))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("deliveredAt")));

        verify(webhookService).listDeliveries("tenant-1", "s1", 10);
    }

    @Test
    void deliveriesWithoutLimitPassesZeroForServiceDefault() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        when(webhookService.listDeliveries(anyString(), anyString(), anyInt()))
                .thenReturn(List.of());

        mockMvc.perform(get(BASE + "/s1/deliveries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", org.hamcrest.Matchers.hasSize(0)));

        verify(webhookService).listDeliveries("tenant-1", "s1", 0);
    }

    @Test
    void deliveryHealthIsManageGatedAndTenantScoped() throws Exception {
        SessionContextHolder.set(sessionUser("EMPLOYEE"), "sess-1");
        mockMvc.perform(get(BASE + "/deliveries/health")).andExpect(status().isForbidden());
        verify(webhookService, never()).health(anyString());

        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        Instant oldestDue = Instant.parse("2026-12-10T08:00:00Z");
        when(webhookService.health("tenant-1"))
                .thenReturn(new WebhookDeliveryHealth(3, 2, 7, 1, oldestDue));

        mockMvc.perform(get(BASE + "/deliveries/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pending").value(3))
                .andExpect(jsonPath("$.data.due").value(2))
                .andExpect(jsonPath("$.data.succeeded").value(7))
                .andExpect(jsonPath("$.data.failed").value(1))
                .andExpect(jsonPath("$.data.oldestDueCreatedAt").exists());
    }

    @Test
    void retryDeliveryUsesSessionTenantAndReturnsRequeuedView() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        Instant at = Instant.parse("2026-12-10T09:30:00Z");
        when(webhookService.retryDelivery("tenant-1", "s1", "d1")).thenReturn(
                new WebhookDeliveryView("d1", "s1", "leave.decided", "PENDING", 0,
                        "HTTP 500 from webhook receiver", 500, at, at, null, at));

        mockMvc.perform(post(BASE + "/s1/deliveries/d1/retry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.attemptCount").value(0));

        verify(webhookService).retryDelivery("tenant-1", "s1", "d1");
    }

    @Test
    void retryDeliveryEmployeeGets403AndServiceIsNeverCalled() throws Exception {
        SessionContextHolder.set(sessionUser("EMPLOYEE"), "sess-1");

        mockMvc.perform(post(BASE + "/s1/deliveries/d1/retry"))
                .andExpect(status().isForbidden());

        verify(webhookService, never()).retryDelivery(anyString(), anyString(), anyString());
    }

    @Test
    void retryDeliveryConflictMapsTo409() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        when(webhookService.retryDelivery("tenant-1", "s1", "d1"))
                .thenThrow(new BusinessException(ErrorCodes.CONFLICT, 409,
                        "Only terminally failed deliveries can be retried."));

        mockMvc.perform(post(BASE + "/s1/deliveries/d1/retry"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.CONFLICT));
    }
}
