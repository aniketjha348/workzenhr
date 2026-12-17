package com.workzenhr.modules.auth.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SecureSessionTokenFactory;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthSessionFilterTest {

    private SessionRepository sessionRepository;
    private TenantUserRepository tenantUserRepository;
    private PlatformUserRepository platformUserRepository;
    private final SecureSessionTokenFactory tokenFactory = new SecureSessionTokenFactory();
    private AuthSessionFilter filter;

    private final AtomicBoolean chainCalled = new AtomicBoolean();
    private final AtomicReference<Optional<CurrentUser>> seenDuringChain = new AtomicReference<>();

    private final FilterChain recordingChain = (request, response) -> {
        chainCalled.set(true);
        seenDuringChain.set(SessionContextHolder.currentUser());
    };

    @BeforeEach
    void setUp() {
        sessionRepository = mock(SessionRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        platformUserRepository = mock(PlatformUserRepository.class);
        TenantRoleRepository tenantRoleRepository = mock(TenantRoleRepository.class);
        filter = new AuthSessionFilter(sessionRepository, tenantUserRepository,
                platformUserRepository, tenantRoleRepository, tokenFactory);
        chainCalled.set(false);
        seenDuringChain.set(null);
    }

    @AfterEach
    void clearHolder() {
        SessionContextHolder.clear();
    }

    private Session liveSession(String token, String userType, String userId, String tenantId) {
        Session session = new Session();
        session.setId("sess-1");
        session.setUserType(userType);
        session.setUserId(userId);
        session.setTenantId(tenantId);
        session.setTokenHash(tokenFactory.hashToken(token));
        session.setExpiresAt(LocalDateTime.now().plusDays(7));
        when(sessionRepository.findByTokenHashAndRevokedAtIsNull(tokenFactory.hashToken(token)))
                .thenReturn(Optional.of(session));
        return session;
    }

    private static TenantUser activeTenantUser() {
        TenantUser user = new TenantUser();
        user.setId("u1");
        user.setTenantId("t1");
        user.setEmail("a@corp.test");
        user.setRole("EMPLOYEE");
        user.setStatus("ACTIVE");
        user.setMustChangePassword(false);
        return user;
    }

    @Test
    void noTokenContinuesUnauthenticated() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), recordingChain);
        assertTrue(chainCalled.get());
        assertTrue(seenDuringChain.get().isEmpty());
        assertTrue(SessionContextHolder.currentUser().isEmpty());
    }

    @Test
    void validBearerTenantSessionPopulatesAndClearsHolder() throws Exception {
        liveSession("tok-tenant", "TENANT", "u1", "t1");
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-tenant");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(chainCalled.get());
        CurrentUser seen = seenDuringChain.get().orElseThrow();
        assertEquals("u1", seen.userId());
        assertEquals("t1", seen.tenantId());
        assertTrue(seen.permissions().contains("ess:access"));
        assertTrue(seen.emailVerified(), "legacy null verification values remain compatible");
        assertTrue(SessionContextHolder.currentUser().isEmpty(), "holder must be cleared after chain");
    }

    @Test
    void unverifiedFlagIsPreservedFromTheTenantUserRow() throws Exception {
        liveSession("tok-unverified", "TENANT", "u1", "t1");
        TenantUser unverified = activeTenantUser();
        unverified.setEmailVerified(false);
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(unverified));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-unverified");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertFalse(seenDuringChain.get().orElseThrow().emailVerified());
    }

    @Test
    void xSessionTokenHeaderTakesPrecedenceOverBearer() throws Exception {
        liveSession("tok-header", "TENANT", "u1", "t1");
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Session-Token", "tok-header");
        request.addHeader("Authorization", "Bearer tok-other");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(seenDuringChain.get().isPresent());
    }

    @Test
    void validSessionCookieAuthenticates() throws Exception {
        liveSession("tok-cookie", "TENANT", "u1", "t1");
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("workzenhr_session", "tok-cookie"));
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(chainCalled.get());
        CurrentUser seen = seenDuringChain.get().orElseThrow();
        assertEquals("u1", seen.userId());
        assertEquals("t1", seen.tenantId());
        assertTrue(SessionContextHolder.currentUser().isEmpty(), "holder must be cleared after chain");
    }

    @Test
    void sessionCookieTakesPrecedenceOverBogusHeaders() throws Exception {
        liveSession("tok-cookie", "TENANT", "u1", "t1");
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("workzenhr_session", "tok-cookie"));
        request.addHeader("X-Session-Token", "tok-bogus");
        request.addHeader("Authorization", "Bearer tok-bogus-too");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        // Cookie wins: the bogus header/bearer tokens must never be consulted.
        CurrentUser seen = seenDuringChain.get().orElseThrow();
        assertEquals("u1", seen.userId());
    }

    @Test
    void emptySessionCookieIsIgnoredAndFallsBackToBearer() throws Exception {
        liveSession("tok-tenant", "TENANT", "u1", "t1");
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("workzenhr_session", ""));
        request.addHeader("Authorization", "Bearer tok-tenant");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(seenDuringChain.get().isPresent(), "empty cookie must fall through to Bearer");
    }

    @Test
    void unknownTokenContinuesUnauthenticated() throws Exception {
        when(sessionRepository.findByTokenHashAndRevokedAtIsNull(tokenFactory.hashToken("nope")))
                .thenReturn(Optional.empty());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer nope");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(chainCalled.get());
        assertTrue(seenDuringChain.get().isEmpty());
    }

    @Test
    void expiredSessionContinuesUnauthenticated() throws Exception {
        Session session = liveSession("tok-expired", "TENANT", "u1", "t1");
        session.setExpiresAt(LocalDateTime.now().minusMinutes(1));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-expired");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(chainCalled.get());
        assertTrue(seenDuringChain.get().isEmpty());
    }

    @Test
    void inactiveUserContinuesUnauthenticated() throws Exception {
        liveSession("tok-inactive", "TENANT", "u1", "t1");
        TenantUser disabled = activeTenantUser();
        disabled.setStatus("DISABLED");
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(disabled));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-inactive");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(chainCalled.get());
        assertTrue(seenDuringChain.get().isEmpty());
        assertFalse(seenDuringChain.get().isPresent());
    }

    @Test
    void validPlatformSessionResolvesPlatformScope() throws Exception {
        liveSession("tok-platform", "PLATFORM", "p1", null);
        PlatformUser platformUser = new PlatformUser();
        platformUser.setId("p1");
        platformUser.setName("Operator");
        platformUser.setEmail("op@workzenhr.test");
        platformUser.setRole("SUPPORT");
        platformUser.setStatus("ACTIVE");
        platformUser.setMustChangePassword(false);
        when(platformUserRepository.findFirstByIdAndDeletedAtIsNull("p1"))
                .thenReturn(Optional.of(platformUser));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-platform");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        CurrentUser seen = seenDuringChain.get().orElseThrow();
        assertEquals("p1", seen.userId());
        assertTrue(seen.permissions().isEmpty());
        assertTrue(SessionContextHolder.currentUser().isEmpty());
    }

    // -- idle timeout (#21) ---------------------------------------------------

    @Test
    void idleExpiredSessionIsRevokedAndUnauthenticated() throws Exception {
        Session session = liveSession("tok-idle", "TENANT", "u1", "t1");
        session.setLastUsedAt(LocalDateTime.now().minusHours(9));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-idle");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(chainCalled.get());
        assertTrue(seenDuringChain.get().isEmpty(), "idle session must not authenticate");
        assertNotNull(session.getRevokedAt(), "idle session must be revoked server-side");
        verify(sessionRepository).save(session);
    }

    @Test
    void legacySessionWithoutLastUsedAtFallsBackToCreatedAt() throws Exception {
        Session session = liveSession("tok-legacy", "TENANT", "u1", "t1");
        session.setCreatedAt(LocalDateTime.now().minusHours(9));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-legacy");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(seenDuringChain.get().isEmpty());
        assertNotNull(session.getRevokedAt());
    }

    @Test
    void activeSessionIsTouched() throws Exception {
        Session session = liveSession("tok-active", "TENANT", "u1", "t1");
        session.setLastUsedAt(LocalDateTime.now().minusMinutes(5));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-active");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(seenDuringChain.get().isPresent());
        assertTrue(session.getLastUsedAt().isAfter(LocalDateTime.now().minusMinutes(1)));
        verify(sessionRepository).save(session);
    }

    @Test
    void recentlyUsedSessionIsNotWrittenAgain() throws Exception {
        Session session = liveSession("tok-fresh", "TENANT", "u1", "t1");
        session.setLastUsedAt(LocalDateTime.now().minusSeconds(10));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(activeTenantUser()));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok-fresh");
        filter.doFilter(request, new MockHttpServletResponse(), recordingChain);

        assertTrue(seenDuringChain.get().isPresent());
        verify(sessionRepository, never()).save(any());
    }
}
