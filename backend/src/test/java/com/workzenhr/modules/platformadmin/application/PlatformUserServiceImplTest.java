package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.infrastructure.BcryptPasswordHasher;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PlatformUserServiceImplTest {

    private PlatformUserRepository platformUserRepository;
    private SessionRepository sessionRepository;
    private PlatformAuditLogRepository auditRepository;
    private BcryptPasswordHasher passwordHasher;
    private PlatformUserServiceImpl service;

    private static final PlatformActorContextDto SUPER_ADMIN =
            new PlatformActorContextDto("sa-1", "sa@workzenhr.example", "SUPER_ADMIN");

    @BeforeEach
    void setUp() {
        platformUserRepository = mock(PlatformUserRepository.class);
        sessionRepository = mock(SessionRepository.class);
        auditRepository = mock(PlatformAuditLogRepository.class);
        passwordHasher = new BcryptPasswordHasher();
        service = new PlatformUserServiceImpl(platformUserRepository, passwordHasher,
                sessionRepository, auditRepository);
        when(platformUserRepository.save(any(PlatformUser.class))).thenAnswer(inv -> {
            PlatformUser user = inv.getArgument(0);
            if (user.getId() == null) {
                user.setId("p-new");
            }
            return user;
        });
    }

    private static PlatformUser platformUser(String id, String role, String status) {
        PlatformUser user = new PlatformUser();
        user.setId(id);
        user.setName("User " + id);
        user.setEmail(id + "@workzenhr.example");
        user.setPasswordHash("$2a$12$existing");
        user.setRole(role);
        user.setStatus(status);
        user.setMustChangePassword(false);
        user.setCreatedAt(LocalDateTime.parse("2026-01-01T00:00:00"));
        user.setUpdatedAt(LocalDateTime.parse("2026-01-01T00:00:00"));
        return user;
    }

    @Test
    void createHashesTempPasswordNeverStoresPlaintext() {
        CreatePlatformUserResponseDto response = service.createPlatformUser(
                SUPER_ADMIN,
                new CreatePlatformUserRequestDto("New Operator", "New@Workzenhr.Example", "OPERATIONS"),
                "203.0.113.7");

        ArgumentCaptor<PlatformUser> captor = ArgumentCaptor.forClass(PlatformUser.class);
        verify(platformUserRepository).save(captor.capture());
        PlatformUser saved = captor.getValue();
        assertTrue(saved.getPasswordHash().startsWith("$2"),
                "stored password must be a BCrypt hash, got: " + saved.getPasswordHash());
        assertNotEquals(response.tempPassword(), saved.getPasswordHash());
        assertTrue(passwordHasher.matches(response.tempPassword(), saved.getPasswordHash()),
                "returned temp password must verify against the stored hash");
        assertEquals(Boolean.TRUE, saved.getMustChangePassword());
        assertEquals("ACTIVE", saved.getStatus());
        assertEquals("OPERATIONS", saved.getRole());
        assertEquals("new@workzenhr.example", saved.getEmail());
        assertNotNull(response.tempPassword());
        assertTrue(response.tempPassword().length() >= 12);
    }

    @Test
    void createDuplicateEmailIsRejected() {
        when(platformUserRepository.existsByEmail("dup@workzenhr.example")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createPlatformUser(
                SUPER_ADMIN,
                new CreatePlatformUserRequestDto("Dup", "dup@workzenhr.example", "SUPPORT"), null));

        assertEquals(409, ex.status());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void createSuperAdminAtInviteIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createPlatformUser(
                SUPER_ADMIN,
                new CreatePlatformUserRequestDto("Root", "root@workzenhr.example", "SUPER_ADMIN"), null));

        assertEquals(400, ex.status());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void demotingLastSuperAdminIsBlocked() {
        PlatformUser target = platformUser("target", "SUPER_ADMIN", "ACTIVE");
        when(platformUserRepository.findFirstByIdAndDeletedAtIsNull("target")).thenReturn(Optional.of(target));
        when(platformUserRepository.countByRoleAndStatusAndDeletedAtIsNullAndIdNot(
                "SUPER_ADMIN", "ACTIVE", "target")).thenReturn(0L);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updatePlatformUser(
                SUPER_ADMIN, "target", new UpdatePlatformUserRequestDto("OPERATIONS", null), null));

        assertEquals(409, ex.status());
        assertEquals("CONFLICT", ex.errorCode());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void disablingLastSuperAdminIsBlocked() {
        PlatformUser target = platformUser("target", "SUPER_ADMIN", "ACTIVE");
        when(platformUserRepository.findFirstByIdAndDeletedAtIsNull("target")).thenReturn(Optional.of(target));
        when(platformUserRepository.countByRoleAndStatusAndDeletedAtIsNullAndIdNot(
                "SUPER_ADMIN", "ACTIVE", "target")).thenReturn(0L);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updatePlatformUser(
                SUPER_ADMIN, "target", new UpdatePlatformUserRequestDto(null, "DISABLED"), null));

        assertEquals(409, ex.status());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void demotingSuperAdminAllowedWhenAnotherExists() {
        PlatformUser target = platformUser("target", "SUPER_ADMIN", "ACTIVE");
        when(platformUserRepository.findFirstByIdAndDeletedAtIsNull("target")).thenReturn(Optional.of(target));
        when(platformUserRepository.countByRoleAndStatusAndDeletedAtIsNullAndIdNot(
                "SUPER_ADMIN", "ACTIVE", "target")).thenReturn(1L);

        PlatformUserResponseDto response = service.updatePlatformUser(
                SUPER_ADMIN, "target", new UpdatePlatformUserRequestDto("OPERATIONS", null), null);

        assertEquals("OPERATIONS", response.user().role());
        verify(platformUserRepository).save(any(PlatformUser.class));
    }

    @Test
    void selfRoleChangeIsBlocked() {
        PlatformUser self = platformUser("sa-1", "SUPER_ADMIN", "ACTIVE");
        when(platformUserRepository.findFirstByIdAndDeletedAtIsNull("sa-1")).thenReturn(Optional.of(self));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updatePlatformUser(
                SUPER_ADMIN, "sa-1", new UpdatePlatformUserRequestDto("SUPPORT", null), null));

        assertEquals(400, ex.status());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void resetPasswordOnDisabledAccountIsRejected() {
        PlatformUser disabled = platformUser("target", "SUPPORT", "DISABLED");
        when(platformUserRepository.findFirstByIdAndDeletedAtIsNull("target")).thenReturn(Optional.of(disabled));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resetPlatformUserPassword(SUPER_ADMIN, "target", null));

        assertEquals(409, ex.status());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void resetPasswordHashesNewTempAndForcesChange() {
        PlatformUser active = platformUser("target", "SUPPORT", "ACTIVE");
        when(platformUserRepository.findFirstByIdAndDeletedAtIsNull("target")).thenReturn(Optional.of(active));

        TempPasswordDto response = service.resetPlatformUserPassword(SUPER_ADMIN, "target", null);

        assertTrue(active.getPasswordHash().startsWith("$2"));
        assertTrue(passwordHasher.matches(response.tempPassword(), active.getPasswordHash()));
        assertEquals(Boolean.TRUE, active.getMustChangePassword());
        verify(platformUserRepository).save(active);
    }
}
