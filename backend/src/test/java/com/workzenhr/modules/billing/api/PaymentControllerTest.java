package com.workzenhr.modules.billing.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.billing.application.PaymentDetailDTO;
import com.workzenhr.modules.billing.application.PaymentListQueryDTO;
import com.workzenhr.modules.billing.application.PaymentListResponseDTO;
import com.workzenhr.modules.billing.application.PaymentService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Role-rank gates for platform payments (audit H-1).
 *
 * <p>Mirrors {@code WebhookControllerTest} / {@code PlatformActorResolverTest}:
 * real {@link CurrentUserProviderImpl}-backed session (via
 * {@link SessionContextHolder}) must be checked with
 * {@code requirePlatformUser(minRole)} before any service call.
 * TS gates: list/detail=SUPPORT, retry=OPERATIONS.
 */
class PaymentControllerTest {

    private static final String BASE = "/api/v1/platform/payments";

    private PaymentService paymentService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        paymentService = mock(PaymentService.class);
        PaymentController controller = new PaymentController(paymentService, new CurrentUserProviderImpl());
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
    void supportCanListAndReadPayment() throws Exception {
        signIn("SUPPORT");
        when(paymentService.listPayments(any(PaymentListQueryDTO.class)))
                .thenReturn(new PaymentListResponseDTO(List.of(), 0, 1, 15));
        when(paymentService.getPayment("pay-1"))
                .thenReturn(new PaymentDetailDTO(null, null, null, null));

        mockMvc.perform(get(BASE)).andExpect(status().isOk());
        mockMvc.perform(get(BASE + "/pay-1")).andExpect(status().isOk());

        verify(paymentService).listPayments(any(PaymentListQueryDTO.class));
        verify(paymentService).getPayment("pay-1");
    }

    @Test
    void supportCannotRetryPayment() throws Exception {
        signIn("SUPPORT");

        mockMvc.perform(post(BASE + "/pay-1/retry")).andExpect(status().isForbidden());

        verify(paymentService, never()).retryPayment(anyString());
    }

    @Test
    void operationsCanRetryPayment() throws Exception {
        signIn("OPERATIONS");
        when(paymentService.retryPayment("pay-1")).thenReturn(null);

        mockMvc.perform(post(BASE + "/pay-1/retry")).andExpect(status().isOk());

        verify(paymentService).retryPayment("pay-1");
    }

    @Test
    void superAdminCanRetryPayment() throws Exception {
        signIn("SUPER_ADMIN");
        when(paymentService.retryPayment("pay-1")).thenReturn(null);

        mockMvc.perform(post(BASE + "/pay-1/retry")).andExpect(status().isOk());

        verify(paymentService).retryPayment("pay-1");
    }
}
