package com.workzenhr.modules.billing.api;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.billing.application.RazorpayWebhookResult;
import com.workzenhr.modules.billing.application.RazorpayWebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Raw-body webhook surface: the body and signature header reach the service
 * untouched, invalid signatures map to 401, and no session is required.
 */
class RazorpayWebhookControllerTest {

    private static final String PATH = "/api/v1/billing/razorpay/webhook";
    private static final String BODY = "{\"event\":\"payment.captured\"}";

    private RazorpayWebhookService webhookService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        webhookService = mock(RazorpayWebhookService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new RazorpayWebhookController(webhookService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void forwardsTheRawBodyAndSignatureHeader() throws Exception {
        when(webhookService.handle(BODY, "sig-1"))
                .thenReturn(new RazorpayWebhookResult("payment.captured", "SETTLED"));

        mockMvc.perform(post(PATH)
                        .contentType("application/json")
                        .header("X-Razorpay-Signature", "sig-1")
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true))
                .andExpect(jsonPath("$.eventType").value("payment.captured"))
                .andExpect(jsonPath("$.outcome").value("SETTLED"));

        verify(webhookService).handle(BODY, "sig-1");
    }

    @Test
    void invalidSignatureMapsTo401() throws Exception {
        when(webhookService.handle(BODY, "bad"))
                .thenThrow(new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                        "Invalid webhook signature."));

        mockMvc.perform(post(PATH)
                        .contentType("application/json")
                        .header("X-Razorpay-Signature", "bad")
                        .content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.UNAUTHORIZED));
    }

    @Test
    void missingSignatureHeaderStillReachesTheVerifier() throws Exception {
        when(webhookService.handle(BODY, null))
                .thenReturn(new RazorpayWebhookResult(null, "IGNORED"));

        mockMvc.perform(post(PATH).contentType("application/json").content(BODY))
                .andExpect(status().isOk());

        verify(webhookService).handle(eq(BODY), eq(null));
        verify(webhookService, never()).handle(BODY, "sig-1");
    }
}
