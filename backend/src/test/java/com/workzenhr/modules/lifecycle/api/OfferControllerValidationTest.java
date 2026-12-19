package com.workzenhr.modules.lifecycle.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.OfferRegenerateRequestDto;
import com.workzenhr.modules.lifecycle.application.OfferResponseDto;
import com.workzenhr.modules.lifecycle.application.OfferSendRequestDto;
import com.workzenhr.modules.lifecycle.application.OfferService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Audit round 4: {@code OfferSendRequestDto} ({@code validityDays} 1..90) and
 * {@code OfferRegenerateRequestDto} (size / email / pattern / DecimalMin)
 * carry bean-validation constraints that were inert because the controller
 * parameters lacked {@code @Valid}. These tests pin the 400-before-service
 * behaviour and the valid-path delegation.
 */
class OfferControllerValidationTest {

    private static final String BASE = "/api/v1/tenant/lifecycle/offers";

    private OfferService offerService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        offerService = mock(OfferService.class);
        CurrentUserProvider provider = new CurrentUserProviderImpl();
        OfferController controller = new OfferController(offerService, provider);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        SessionContextHolder.set(new CurrentUser("u-1", "tenant-a", "hr@acme.test", "HR",
                "HR_ADMIN", "ACTIVE", "emp-1", false,
                List.of("lifecycle:manage"), SessionScope.TENANT), "s-1");
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
    }

    private static OfferResponseDto stubOffer() {
        return new OfferResponseDto(new com.workzenhr.modules.lifecycle.application.OfferDto(
                "offer-1", null, null, "Asha Rao", null, "Engineer", null, null, null,
                null, null, "MONTHLY", null, "INR", null, "DRAFT", "NOT_REQUESTED", null, null,
                null, null, null, null, null, "hr@acme.test", null, null));
    }

    @Test
    void sendOfferRejectsValidityDaysOutOfRange() throws Exception {
        mockMvc.perform(post(BASE + "/offer-1/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validityDays\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        mockMvc.perform(post(BASE + "/offer-1/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validityDays\": 91}"))
                .andExpect(status().isBadRequest());
        verify(offerService, never()).sendOffer(any(), any(), any());
    }

    @Test
    void sendOfferStillAcceptsEmptyBodyAndValidBody() throws Exception {
        org.mockito.Mockito.when(offerService.sendOffer(any(LifecycleActorContext.class),
                        org.mockito.ArgumentMatchers.eq("offer-1"),
                        org.mockito.ArgumentMatchers.any(OfferSendRequestDto.class)))
                .thenReturn(stubOffer());
        mockMvc.perform(post(BASE + "/offer-1/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validityDays\": 14}"))
                .andExpect(status().isOk());
        // required=false body: an absent body must not turn into a 400
        mockMvc.perform(post(BASE + "/offer-1/send")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    void regenerateOfferRejectsInvalidEmailAndPatterns() throws Exception {
        mockMvc.perform(post(BASE + "/offer-1/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\": \"not-an-email\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(BASE + "/offer-1/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payScheduleType\": \"WEEKLY\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(BASE + "/offer-1/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"joiningDate\": \"16-12-2026\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(BASE + "/offer-1/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payScheduleAmount\": -1}"))
                .andExpect(status().isBadRequest());
        verify(offerService, never()).regenerateOffer(any(), any(), any());
    }

    @Test
    void regenerateOfferAcceptsValidBody() throws Exception {
        org.mockito.Mockito.when(offerService.regenerateOffer(any(LifecycleActorContext.class),
                        org.mockito.ArgumentMatchers.eq("offer-1"),
                        org.mockito.ArgumentMatchers.any(OfferRegenerateRequestDto.class)))
                .thenReturn(stubOffer());
        mockMvc.perform(post(BASE + "/offer-1/regenerate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\": \"a@b.co\", \"payScheduleType\": \"MONTHLY\","
                                + " \"joiningDate\": \"2026-12-20\", \"payScheduleAmount\": 50000}"))
                .andExpect(status().isCreated());
    }
}
