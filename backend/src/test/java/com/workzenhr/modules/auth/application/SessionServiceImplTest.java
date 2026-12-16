package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SessionServiceImplTest {

    private SessionRepository sessionRepository;
    private SessionServiceImpl service;

    @BeforeEach
    void setUp() {
        sessionRepository = mock(SessionRepository.class);
        service = new SessionServiceImpl(sessionRepository);
    }

    @AfterEach
    void clearHolder() {
        SessionContextHolder.clear();
    }

    private static CurrentUser tenantUser() {
        return new CurrentUser("u1", "t1", "a@b.com", "a", "EMPLOYEE", "ACTIVE",
                "e1", false, List.of("ess:access"), SessionScope.TENANT);
    }

    private static CurrentUser platformUser() {
        return new CurrentUser("p1", null, "op@b.com", "Op", "SUPPORT", "ACTIVE",
                null, false, List.of(), SessionScope.PLATFORM);
    }

    @Test
    void getMeWhenSignedOut() {
        MeResponse me = service.getMe();
        assertEquals("none", me.userType());
        assertNull(me.tenant());
        assertNull(me.platform());
    }

    @Test
    void getMeTenantAndPlatformPayloads() {
        SessionContextHolder.set(tenantUser(), "s1");
        MeResponse tenantMe = service.getMe();
        assertEquals("tenant", tenantMe.userType());
        assertEquals("u1", tenantMe.tenant().user().id());
        assertEquals("t1", tenantMe.tenant().tenant().id());
        assertEquals(List.of("ess:access"), tenantMe.tenant().permissions());
        assertNull(tenantMe.platform());

        SessionContextHolder.set(platformUser(), "s2");
        MeResponse platformMe = service.getMe();
        assertEquals("platform", platformMe.userType());
        assertEquals("p1", platformMe.platform().user().id());
        assertNull(platformMe.tenant());
    }

    @Test
    void logoutRevokesMatchingScopeAndClearsHolder() {
        Session session = new Session();
        session.setId("s1");
        when(sessionRepository.findById("s1")).thenReturn(Optional.of(session));
        SessionContextHolder.set(tenantUser(), "s1");

        LogoutResponse response = service.logout(SessionScope.TENANT);

        assertTrue(response.ok());
        assertNotNull(session.getRevokedAt());
        ArgumentCaptor<Session> captor = ArgumentCaptor.forClass(Session.class);
        verify(sessionRepository).save(captor.capture());
        assertEquals("s1", captor.getValue().getId());
        assertTrue(SessionContextHolder.currentUser().isEmpty());
    }

    @Test
    void logoutOtherScopeIsNoopAndKeepsHolder() {
        SessionContextHolder.set(tenantUser(), "s1");

        LogoutResponse response = service.logout(SessionScope.PLATFORM);

        assertTrue(response.ok());
        verify(sessionRepository, never()).save(any());
        assertTrue(SessionContextHolder.currentUser().isPresent());
    }

    @Test
    void logoutWhenSignedOutIsNoopOk() {
        assertTrue(service.logout(SessionScope.TENANT).ok());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void currentSessionIdRespectsScope() {
        SessionContextHolder.set(tenantUser(), "s1");
        assertEquals(Optional.of("s1"), service.currentSessionId(SessionScope.TENANT));
        assertTrue(service.currentSessionId(SessionScope.PLATFORM).isEmpty());
    }
}
