package com.workzenhr.modules.auth.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.modules.auth.application.AuthService;
import com.workzenhr.modules.auth.application.ForgotPasswordResponse;
import com.workzenhr.modules.auth.application.ResetPasswordResponse;
import com.workzenhr.modules.auth.application.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** HTTP contract for the self-service password reset endpoints (issue #32). */
class AuthControllerPasswordResetTest {

    private AuthService authService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        SessionService sessionService = mock(SessionService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuthController(authService, sessionService))
                .build();
    }

    @Test
    void forgotPasswordAlwaysAnswers202WithNeutralBody() throws Exception {
        when(authService.forgotPassword(any(), any())).thenReturn(
                new ForgotPasswordResponse(true, "If an account exists for that email, we've sent instructions."));

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@corp.test\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accepted").value(true))
                .andExpect(jsonPath("$.data.message").value(
                        "If an account exists for that email, we've sent instructions."));
    }

    @Test
    void resetPasswordReturnsSuccessEnvelope() throws Exception {
        when(authService.resetPassword(any(), any())).thenReturn(
                new ResetPasswordResponse(true, "Your password has been reset. Sign in with your new password."));

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"raw-token\",\"newPassword\":\"newPass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.reset").value(true));
    }
}
