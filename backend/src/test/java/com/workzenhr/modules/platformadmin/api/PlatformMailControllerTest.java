package com.workzenhr.modules.platformadmin.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.platformadmin.application.MailStatusDto;
import com.workzenhr.modules.platformadmin.application.MailStatusService;
import com.workzenhr.modules.platformadmin.application.MailTestEmailRequestDto;
import com.workzenhr.modules.platformadmin.application.MailTestResultDto;
import com.workzenhr.modules.platformadmin.application.PlatformActorContextDto;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Role gates for {@code /api/v1/platform/mail}: status=SUPPORT+, test-email=OPERATIONS+.
 * Mirrors {@code PaymentControllerTest}/{@code PlanControllerTest}.
 */
class PlatformMailControllerTest {

    private static final String BASE = "/api/v1/platform/mail";

    private MailStatusService mailStatusService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mailStatusService = mock(MailStatusService.class);
        PlatformMailController controller = new PlatformMailController(mailStatusService);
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
    void anonymousCallerCannotReadStatus() throws Exception {
        mockMvc.perform(get(BASE + "/status")).andExpect(status().isUnauthorized());

        verify(mailStatusService, never()).status();
    }

    @Test
    void supportCanReadMailStatus() throws Exception {
        signIn("SUPPORT");
        when(mailStatusService.status()).thenReturn(new MailStatusDto(
                "LOG_ONLY", false, null, null, null, List.of()));

        mockMvc.perform(get(BASE + "/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.adapter").value("LOG_ONLY"))
                .andExpect(jsonPath("$.data.enabled").value(false));

        verify(mailStatusService).status();
    }

    @Test
    void supportCannotSendTestEmail() throws Exception {
        signIn("SUPPORT");

        mockMvc.perform(post(BASE + "/test-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"to\":\"user@example.com\"}"))
                .andExpect(status().isForbidden());

        verify(mailStatusService, never()).sendTest(any(), any(), any());
    }

    @Test
    void operationsCanSendTestEmailAndGetsMailResultVerbatim() throws Exception {
        signIn("OPERATIONS");
        when(mailStatusService.sendTest(any(), any(), any()))
                .thenReturn(new MailTestResultDto("NOT_CONFIGURED", "mail is not configured"));

        mockMvc.perform(post(BASE + "/test-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"to\":\"user@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NOT_CONFIGURED"))
                .andExpect(jsonPath("$.data.detail").value("mail is not configured"));

        ArgumentCaptor<PlatformActorContextDto> actorCaptor =
                ArgumentCaptor.forClass(PlatformActorContextDto.class);
        ArgumentCaptor<MailTestEmailRequestDto> bodyCaptor =
                ArgumentCaptor.forClass(MailTestEmailRequestDto.class);
        verify(mailStatusService).sendTest(actorCaptor.capture(), bodyCaptor.capture(),
                eq("127.0.0.1"));
        assertEquals("p1", actorCaptor.getValue().actorId());
        assertEquals("op@example.com", actorCaptor.getValue().actorEmail());
        assertEquals("OPERATIONS", actorCaptor.getValue().actorRole());
        assertEquals("user@example.com", bodyCaptor.getValue().to());
    }

    @Test
    void invalidTestRecipientIsRejectedWith400AndServiceNotCalled() throws Exception {
        signIn("OPERATIONS");

        mockMvc.perform(post(BASE + "/test-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"to\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest());

        verify(mailStatusService, never()).sendTest(any(), any(), any());
    }
}
