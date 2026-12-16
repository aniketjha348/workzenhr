package com.workzenhr.modules.auth.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.modules.auth.application.AuthService;
import com.workzenhr.modules.auth.application.ChangePasswordResponse;
import com.workzenhr.modules.auth.application.IssuedTokenHolder;
import com.workzenhr.modules.auth.application.LogoutResponse;
import com.workzenhr.modules.auth.application.PlatformSessionResponse;
import com.workzenhr.modules.auth.application.PlatformSessionUser;
import com.workzenhr.modules.auth.application.SessionPayloads;
import com.workzenhr.modules.auth.application.SessionService;
import com.workzenhr.modules.auth.application.TenantSessionResponse;
import com.workzenhr.modules.auth.application.TenantSessionUser;
import com.workzenhr.modules.auth.domain.SessionScope;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Standalone MockMvc checks for the session-cookie transport in
 * {@link AuthController}: mocked services simulate the application layer by
 * depositing the freshly minted raw token into {@link IssuedTokenHolder}
 * (exactly what {@code AuthServiceImpl.createSession} does), and the
 * controller must turn it into one host-only {@code Set-Cookie} header.
 */
class AuthControllerCookieTest {

    private AuthService authService;
    private SessionService sessionService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        sessionService = mock(SessionService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService, sessionService)).build();
        IssuedTokenHolder.clear();
    }

    @AfterEach
    void clearHolder() {
        IssuedTokenHolder.clear();
    }

    private static TenantSessionResponse tenantPayload() {
        return new TenantSessionResponse(
                "tenant",
                new TenantSessionUser("u1", "A", "a@corp.test", "EMPLOYEE", "ACTIVE", null, false),
                SessionPayloads.tenantInfo("t1"),
                List.of("ess:access"),
                List.of());
    }

    /** Simulates AuthServiceImpl: mint succeeds and deposits the raw token. */
    private void stubTenantLoginMinting() {
        when(authService.loginTenant(any(), any())).thenAnswer(invocation -> {
            IssuedTokenHolder.set("raw-token-123");
            return tenantPayload();
        });
    }

    private String setCookie(MvcResult result) {
        return result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
    }

    @Test
    void tenantLoginSetsHostOnlyHttpOnlyCookie() throws Exception {
        stubTenantLoginMinting();

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@corp.test\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String cookie = setCookie(result);
        assertTrue(cookie.startsWith("workzenhr_session=raw-token-123"), cookie);
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertTrue(cookie.contains("SameSite=Lax"), cookie);
        assertTrue(cookie.contains("Path=/"), cookie);
        assertTrue(cookie.contains("Max-Age=2592000"), "30 days in seconds: " + cookie);
        assertFalse(cookie.contains("Domain="), "host-only cookie must carry no Domain: " + cookie);
        assertTrue(IssuedTokenHolder.consume().isEmpty(), "holder must be consumed/cleared after login");
    }

    @Test
    void tenantLoginOverForwardedHttpsSetsSecureCookie() throws Exception {
        stubTenantLoginMinting();

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Forwarded-Proto", "https")
                        .content("{\"email\":\"a@corp.test\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String cookie = setCookie(result);
        assertTrue(cookie.contains("Secure"), "X-Forwarded-Proto=https must set Secure: " + cookie);
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertFalse(cookie.contains("Domain="), cookie);
    }

    @Test
    void platformLoginSetsSameHostOnlyCookie() throws Exception {
        when(authService.loginPlatform(any(), any())).thenAnswer(invocation -> {
            IssuedTokenHolder.set("platform-token-9");
            return new PlatformSessionResponse("platform",
                    new PlatformSessionUser("p1", "Operator", "op@workzenhr.test", "SUPPORT", false));
        });

        MvcResult result = mockMvc.perform(post("/api/v1/auth/platform-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"op@workzenhr.test\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String cookie = setCookie(result);
        assertTrue(cookie.startsWith("workzenhr_session=platform-token-9"), cookie);
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertTrue(cookie.contains("SameSite=Lax"), cookie);
        assertTrue(cookie.contains("Path=/"), cookie);
        assertFalse(cookie.contains("Domain="), cookie);
    }

    @Test
    void changePasswordWithoutMintedTokenSetsNoCookie() throws Exception {
        // changePassword revokes other sessions and keeps the current token
        // valid without minting a new one, so the service deposits nothing
        // and the controller must neither set nor clear the cookie.
        when(authService.changePassword(any())).thenReturn(new ChangePasswordResponse(true, "tenant"));

        MvcResult result = mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"oldPass123\",\"newPassword\":\"newPass456\"}"))
                .andExpect(status().isOk())
                .andReturn();

        assertNull(setCookie(result), "no Set-Cookie expected when no token was minted");
        assertTrue(IssuedTokenHolder.consume().isEmpty());
    }

    @Test
    void logoutClearsCookie() throws Exception {
        when(sessionService.logout(SessionScope.TENANT)).thenReturn(new LogoutResponse(true));

        MvcResult result = mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\":\"tenant\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String cookie = setCookie(result);
        assertTrue(cookie.startsWith("workzenhr_session="), cookie);
        assertTrue(cookie.contains("Max-Age=0"), "clearing cookie must expire immediately: " + cookie);
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertTrue(cookie.contains("SameSite=Lax"), cookie);
        assertTrue(cookie.contains("Path=/"), cookie);
        assertFalse(cookie.contains("Domain="), "host-only clearing cookie must carry no Domain: " + cookie);
        assertEquals(2, result.getResponse().getHeaders(HttpHeaders.SET_COOKIE).size(),
                "logout clears both the session cookie and the CSRF cookie");
        String csrf = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(header -> header.startsWith(CsrfSupport.COOKIE_NAME + "="))
                .findFirst()
                .orElseThrow();
        assertTrue(csrf.contains("Max-Age=0"), "clearing cookie must expire immediately: " + csrf);
        assertFalse(csrf.contains("HttpOnly"), "CSRF cookie must stay readable by same-origin JS: " + csrf);
    }
}
