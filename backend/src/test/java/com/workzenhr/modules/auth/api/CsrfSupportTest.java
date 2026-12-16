package com.workzenhr.modules.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class CsrfSupportTest {

    @Test
    void cookieRequestWithoutHeaderIsAViolation() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/tenant/assets");
        request.setCookies(new Cookie(SessionCookieSupport.NAME, "session-token"),
                new Cookie(CsrfSupport.COOKIE_NAME, "csrf-1"));

        assertThat(CsrfSupport.cookieAuthenticated(request)).isTrue();
        assertThat(CsrfSupport.tokenMatches(request)).isFalse();
        assertThat(CsrfSupport.isUnsafeMethod(request.getMethod())).isTrue();
    }

    @Test
    void matchingHeaderPasses() {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/v1/tenant/assets/1");
        request.setCookies(new Cookie(SessionCookieSupport.NAME, "session-token"),
                new Cookie(CsrfSupport.COOKIE_NAME, "csrf-1"));
        request.addHeader(CsrfSupport.HEADER_NAME, "csrf-1");

        assertThat(CsrfSupport.tokenMatches(request)).isTrue();
    }

    @Test
    void mismatchedHeaderFails() {
        MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/v1/tenant/assets/1");
        request.setCookies(new Cookie(SessionCookieSupport.NAME, "session-token"),
                new Cookie(CsrfSupport.COOKIE_NAME, "csrf-1"));
        request.addHeader(CsrfSupport.HEADER_NAME, "csrf-2");

        assertThat(CsrfSupport.tokenMatches(request)).isFalse();
    }

    @Test
    void headerTokenTransportIsNotCookieAuthenticated() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/tenant/assets");
        request.setCookies(new Cookie(SessionCookieSupport.NAME, "session-token"));
        request.addHeader(AuthSessionFilter.TOKEN_HEADER, "header-token");

        assertThat(CsrfSupport.cookieAuthenticated(request)).isFalse();
    }

    @Test
    void safeMethodsAreNotCsrfChecked() {
        assertThat(CsrfSupport.isUnsafeMethod("GET")).isFalse();
        assertThat(CsrfSupport.isUnsafeMethod("HEAD")).isFalse();
        assertThat(CsrfSupport.isUnsafeMethod("post")).isTrue();
    }

    @Test
    void tokensAreRandomAndUrlSafe() {
        String first = CsrfSupport.newToken();
        String second = CsrfSupport.newToken();

        assertThat(first).isNotEqualTo(second).hasSize(43).doesNotContain("=", "+", "/");
    }
}
