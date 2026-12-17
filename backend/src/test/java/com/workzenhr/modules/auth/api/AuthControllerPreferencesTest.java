package com.workzenhr.modules.auth.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.modules.auth.application.AuthService;
import com.workzenhr.modules.auth.application.SessionService;
import com.workzenhr.modules.auth.application.UserPreferencesResponse;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** HTTP contract for the per-user account preference endpoints (issue #49). */
class AuthControllerPreferencesTest {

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
    void getReturnsTheStoredPreferencesEnvelope() throws Exception {
        when(authService.getPreferences()).thenReturn(
                new UserPreferencesResponse(Map.of("theme", "dark")));

        mockMvc.perform(get("/api/v1/auth/preferences"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.preferences.theme").value("dark"));
    }

    @Test
    void putMergesTheRequestedPreferences() throws Exception {
        when(authService.updatePreferences(any())).thenReturn(
                new UserPreferencesResponse(Map.of("theme", "system")));

        mockMvc.perform(put("/api/v1/auth/preferences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferences\":{\"theme\":\"system\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.preferences.theme").value("system"));
    }
}
