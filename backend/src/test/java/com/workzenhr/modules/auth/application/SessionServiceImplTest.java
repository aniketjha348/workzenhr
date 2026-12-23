package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.Session;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Session/device management: list the caller's own live sessions, revoke one,
 * revoke the others. Another user's (or another domain's) session must be
 * unreachable, and revoking the current session clears the request identity.
 */
class SessionServiceImplTest {

    private static final String USER = "u1";
    private static final String TENANT = "t1";
    private static final String CURRENT = "s-current";
    private static final LocalDateTime NOW = LocalDateTime.parse("2026-12-23T10:00:00");

    private SessionRepository sessionRepository;
    private SessionServiceImpl service;

    @BeforeEach
    void setUp() {
        sessionRepository = mock(SessionRepository.class);
        service = new SessionServiceImpl(sessionRepository);
        SessionContextHolder.set(new CurrentUser(USER, TENANT, "owner@acme.test", "Owner",
                "OWNER", "ACTIVE", "e1", false, List.of("*"), SessionScope.TENANT), CURRENT);
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
    }

    private static Session session(String id, String userType, String userId,
                                   LocalDateTime lastUsedAt, LocalDateTime revokedAt) {
        Session session = new Session();
        session.setId(id);
        session.setUserType(userType);
        session.setUserId(userId);
        session.setTenantId(TENANT);
        session.setRole("OWNER");
        session.setIp("203.0.113.7");
        session.setUserAgent("Mozilla/5.0");
        session.setCreatedAt(NOW.minusDays(2));
        session.setLastUsedAt(lastUsedAt);
        session.setExpiresAt(NOW.plusDays(10));
        session.setRevokedAt(revokedAt);
        return session;
    }

    @Test
    void listsOnlyTheCallersLiveSessionsWithTheCurrentOneFirst() {
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", USER))
                .thenReturn(List.of(
                        session("s-old", "TENANT", USER, NOW.minusDays(1), null),
                        session(CURRENT, "TENANT", USER, NOW, null)));

        SessionListResponse response = service.listSessions(SessionScope.TENANT);

        assertEquals(2, response.total());
        assertEquals(CURRENT, response.rows().get(0).id());
        assertTrue(response.rows().get(0).current());
        assertFalse(response.rows().get(1).current());
    }

    @Test
    void expiredSessionsAreHidden() {
        Session expired = session("s-expired", "TENANT", USER, NOW.minusDays(1), null);
        expired.setExpiresAt(NOW.minusMinutes(1));
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", USER))
                .thenReturn(List.of(expired));

        assertEquals(0, service.listSessions(SessionScope.TENANT).total());
    }

    @Test
    void listingAnotherDomainsScopeIsForbidden() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listSessions(SessionScope.PLATFORM));
        assertEquals(403, ex.status());
    }

    @Test
    void revokesTheCallersOwnSession() {
        Session other = session("s-other", "TENANT", USER, NOW.minusHours(2), null);
        when(sessionRepository.findById("s-other")).thenReturn(Optional.of(other));

        RevokeSessionsResponse response = service.revokeSession(SessionScope.TENANT, "s-other");

        assertEquals(1, response.revoked());
        assertFalse(response.currentRevoked());
        assertNotNull(other.getRevokedAt());
        verify(sessionRepository).save(other);
    }

    @Test
    void cannotRevokeAnotherUsersOrAnotherDomainsSession() {
        when(sessionRepository.findById("s-x"))
                .thenReturn(Optional.of(session("s-x", "TENANT", "u2", NOW, null)));
        when(sessionRepository.findById("s-p"))
                .thenReturn(Optional.of(session("s-p", "PLATFORM", USER, NOW, null)));

        assertEquals(404, assertThrows(BusinessException.class,
                () -> service.revokeSession(SessionScope.TENANT, "s-x")).status());
        assertEquals(404, assertThrows(BusinessException.class,
                () -> service.revokeSession(SessionScope.TENANT, "s-p")).status());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void revokingTheCurrentSessionClearsTheContext() {
        when(sessionRepository.findById(CURRENT))
                .thenReturn(Optional.of(session(CURRENT, "TENANT", USER, NOW, null)));

        RevokeSessionsResponse response = service.revokeSession(SessionScope.TENANT, CURRENT);

        assertTrue(response.currentRevoked());
        assertTrue(SessionContextHolder.currentUser().isEmpty());
    }

    @Test
    void revokeOthersKeepsTheCurrentSession() {
        Session current = session(CURRENT, "TENANT", USER, NOW, null);
        Session other = session("s-2", "TENANT", USER, NOW.minusHours(1), null);
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", USER))
                .thenReturn(List.of(current, other));

        RevokeSessionsResponse response = service.revokeOtherSessions(SessionScope.TENANT);

        assertEquals(1, response.revoked());
        assertNull(current.getRevokedAt());
        assertNotNull(other.getRevokedAt());
    }
}
