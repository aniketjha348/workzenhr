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
import com.workzenhr.modules.billing.application.SnapshotListResponseDTO;
import com.workzenhr.modules.billing.application.SubscriptionListQueryDTO;
import com.workzenhr.modules.billing.application.SubscriptionListResponseDTO;
import com.workzenhr.modules.billing.application.SubscriptionPatchRequest;
import com.workzenhr.modules.billing.application.SubscriptionService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Role-rank gates for platform subscriptions (audit H-1).
 *
 * <p>Mirrors {@code WebhookControllerTest} / {@code PlatformActorResolverTest}:
 * real {@link CurrentUserProviderImpl}-backed session (via
 * {@link SessionContextHolder}) must be checked with
 * {@code requirePlatformUser(minRole)} before any service call.
 * TS gates: list/snapshots=SUPPORT, patch/renew/reprice=OPERATIONS.
 */
class SubscriptionControllerTest {

    private static final String BASE = "/api/v1/platform/subscriptions";
    private static final String PATCH_BODY = "{\"seats\":10}";

    private SubscriptionService subscriptionService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        subscriptionService = mock(SubscriptionService.class);
        SubscriptionController controller = new SubscriptionController(subscriptionService, new CurrentUserProviderImpl());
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
    void supportCanListSubscriptionsAndSnapshots() throws Exception {
        signIn("SUPPORT");
        when(subscriptionService.listSubscriptions(any(SubscriptionListQueryDTO.class)))
                .thenReturn(new SubscriptionListResponseDTO(List.of(), 0, 1, 15));
        when(subscriptionService.listSnapshots("sub-1"))
                .thenReturn(new SnapshotListResponseDTO(List.of()));

        mockMvc.perform(get(BASE)).andExpect(status().isOk());
        mockMvc.perform(get(BASE + "/sub-1/snapshots")).andExpect(status().isOk());

        verify(subscriptionService).listSubscriptions(any(SubscriptionListQueryDTO.class));
        verify(subscriptionService).listSnapshots("sub-1");
    }

    @Test
    void supportCannotPatchRenewOrRepriceSubscription() throws Exception {
        signIn("SUPPORT");

        mockMvc.perform(patch(BASE + "/sub-1").contentType(MediaType.APPLICATION_JSON)
                        .content(PATCH_BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(BASE + "/sub-1/renew")).andExpect(status().isForbidden());
        mockMvc.perform(post(BASE + "/sub-1/reprice")).andExpect(status().isForbidden());

        verify(subscriptionService, never())
                .patchSubscription(anyString(), any(SubscriptionPatchRequest.class));
        verify(subscriptionService, never()).renewSubscription(anyString());
        verify(subscriptionService, never()).repriceSubscription(anyString());
    }

    @Test
    void operationsCanPatchRenewAndRepriceSubscription() throws Exception {
        signIn("OPERATIONS");
        when(subscriptionService.patchSubscription(anyString(), any(SubscriptionPatchRequest.class)))
                .thenReturn(null);
        when(subscriptionService.renewSubscription("sub-1")).thenReturn(null);
        when(subscriptionService.repriceSubscription("sub-1")).thenReturn(null);

        mockMvc.perform(patch(BASE + "/sub-1").contentType(MediaType.APPLICATION_JSON)
                        .content(PATCH_BODY))
                .andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/sub-1/renew")).andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/sub-1/reprice")).andExpect(status().isOk());

        verify(subscriptionService).patchSubscription(anyString(), any(SubscriptionPatchRequest.class));
        verify(subscriptionService).renewSubscription("sub-1");
        verify(subscriptionService).repriceSubscription("sub-1");
    }

    @Test
    void superAdminCanPatchRenewAndRepriceSubscription() throws Exception {
        signIn("SUPER_ADMIN");
        when(subscriptionService.patchSubscription(anyString(), any(SubscriptionPatchRequest.class)))
                .thenReturn(null);
        when(subscriptionService.renewSubscription("sub-1")).thenReturn(null);
        when(subscriptionService.repriceSubscription("sub-1")).thenReturn(null);

        mockMvc.perform(patch(BASE + "/sub-1").contentType(MediaType.APPLICATION_JSON)
                        .content(PATCH_BODY))
                .andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/sub-1/renew")).andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/sub-1/reprice")).andExpect(status().isOk());

        verify(subscriptionService).patchSubscription(anyString(), any(SubscriptionPatchRequest.class));
        verify(subscriptionService).renewSubscription("sub-1");
        verify(subscriptionService).repriceSubscription("sub-1");
    }
}
