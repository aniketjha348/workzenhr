package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Issue #49: per-user account preferences are allow-listed server-side, stored
 * on the caller's own tenant_user row and never leak unknown keys/values.
 */
class UserPreferencesServiceTest {

    private CurrentUserProvider currentUserProvider;
    private TenantUserRepository tenantUserRepository;
    private UserPreferencesService service;
    private TenantUser user;

    @BeforeEach
    void setUp() {
        currentUserProvider = mock(CurrentUserProvider.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        service = new UserPreferencesService(currentUserProvider, tenantUserRepository);
        user = new TenantUser();
        user.setId("u1");
        user.setTenantId("t1");
        user.setEmail("a@corp.test");
        when(currentUserProvider.requireTenantUser()).thenReturn(new CurrentUser(
                "u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null, false,
                List.of(), SessionScope.TENANT));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(user));
    }

    @Test
    void getReturnsOnlyAllowListedStoredValues() {
        user.setPreferences("{\"theme\":\"dark\",\"unknown\":\"x\",\"theme2\":\"light\"}");

        UserPreferencesResponse response = service.get();

        assertEquals(Map.of("theme", "dark"), response.preferences());
    }

    @Test
    void getDropsStoredValuesOutsideTheAllowList() {
        user.setPreferences("{\"theme\":\"neon\"}");

        assertEquals(Map.of(), service.get().preferences());
    }

    @Test
    void updateMergesAndPersists() {
        user.setPreferences("{\"theme\":\"light\"}");

        UserPreferencesResponse response = service.update(
                new UpdateUserPreferencesRequest(Map.of("theme", "dark")));

        assertEquals(Map.of("theme", "dark"), response.preferences());
        ArgumentCaptor<TenantUser> saved = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(saved.capture());
        assertEquals("{\"theme\":\"dark\"}", saved.getValue().getPreferences());
    }

    @Test
    void blankValueRemovesThePreference() {
        user.setPreferences("{\"theme\":\"dark\"}");

        UserPreferencesResponse response = service.update(
                new UpdateUserPreferencesRequest(Map.of("theme", " ")));

        assertEquals(Map.of(), response.preferences());
        assertEquals("{}", user.getPreferences());
    }

    @Test
    void unknownKeyIsRejectedWithoutSaving() {
        BusinessException thrown = assertThrows(BusinessException.class,
                () -> service.update(new UpdateUserPreferencesRequest(Map.of("fontSize", "huge"))));

        assertEquals(422, thrown.status());
        assertEquals("VALIDATION_FAILED", thrown.errorCode());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void unknownValueIsRejectedWithoutSaving() {
        BusinessException thrown = assertThrows(BusinessException.class,
                () -> service.update(new UpdateUserPreferencesRequest(Map.of("theme", "neon"))));

        assertEquals(422, thrown.status());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void nullPreferencesBodyIsRejected() {
        BusinessException thrown = assertThrows(BusinessException.class,
                () -> service.update(new UpdateUserPreferencesRequest(null)));

        assertEquals(400, thrown.status());
    }

    @Test
    void missingUserRowFailsClosedWith401() {
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.empty());

        BusinessException thrown = assertThrows(BusinessException.class, () -> service.get());

        assertEquals(401, thrown.status());
    }

    @Test
    void languagePreferenceIsAllowListed() {
        UserPreferencesResponse response = service.update(
                new UpdateUserPreferencesRequest(Map.of("language", "hi")));

        assertEquals(Map.of("language", "hi"), response.preferences());
        assertEquals("{\"language\":\"hi\"}", user.getPreferences());
        assertThrows(BusinessException.class,
                () -> service.update(new UpdateUserPreferencesRequest(Map.of("language", "fr"))));
    }

    @Test
    void parseStoredSkipsMalformedFragments() {
        Map<String, String> parsed = UserPreferencesService.parseStored(
                "not json {\"theme\":\"dark\", broken, \"language\":\"en\"}");

        assertEquals("dark", parsed.get("theme"));
        assertEquals("en", parsed.get("language"));
    }

    @Test
    void parseStoredHandlesEscapesAndEmptyInput() {
        assertFalse(UserPreferencesService.parseStored("{\"a\":\"b\\\"c\"}").isEmpty());
        assertEquals("b\"c", UserPreferencesService.parseStored("{\"a\":\"b\\\"c\"}").get("a"));
        assertEquals(Map.of(), UserPreferencesService.parseStored(null));
        assertNull(UserPreferencesService.parseStored("").get("theme"));
    }
}
