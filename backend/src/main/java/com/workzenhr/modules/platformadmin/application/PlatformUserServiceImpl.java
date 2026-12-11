package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link PlatformUserService} implementation  -  port of
 * {@code platform-user.service.server.ts} over the auth-owned
 * {@code PlatformUser} rows (identity foundation).
 *
 * <p>Guards mirror TS: SUPER_ADMIN is never granted at invite time
 * (OPERATIONS|SUPPORT only, with a hashed one-time temp password and
 * {@code mustChangePassword}); self-disable/self-role-change are refused;
 * demoting or disabling the last active SUPER_ADMIN is refused via
 * {@code countByRoleAndStatusAndDeletedAtIsNullAndIdNot} (TS additionally
 * locks the super-admin rows FOR UPDATE inside a transaction  -  retained
 * here as the transactional method boundary; a DB-level lock is deferred
 * to the integrator); disabling revokes live platform sessions; reset is
 * refused for disabled accounts (never mint a credential that sits live
 * but unusable) and also revokes sessions.
 *
 * <p>Passwords are BCrypt-hashed through auth's {@link PasswordHasher}  - 
 * plaintext is never stored; temp passwords are returned exactly once.
 */
@Service
@Transactional(readOnly = true)
public class PlatformUserServiceImpl implements PlatformUserService {

    private static final List<String> INVITE_ROLES = List.of("OPERATIONS", "SUPPORT");
    private static final List<String> ALL_ROLES = List.of("SUPER_ADMIN", "OPERATIONS", "SUPPORT");
    private static final List<String> ALL_STATUSES = List.of("ACTIVE", "DISABLED");

    private final PlatformUserRepository platformUserRepository;
    private final PasswordHasher passwordHasher;
    private final SessionRepository sessionRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;

    public PlatformUserServiceImpl(PlatformUserRepository platformUserRepository,
                                   PasswordHasher passwordHasher,
                                   SessionRepository sessionRepository,
                                   PlatformAuditLogRepository platformAuditLogRepository) {
        this.platformUserRepository = platformUserRepository;
        this.passwordHasher = passwordHasher;
        this.sessionRepository = sessionRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
    }

    @Override
    public ListResponseDto<PlatformUserDto> listPlatformUsers() {
        List<PlatformUser> users = platformUserRepository.findAllByDeletedAtIsNullOrderByCreatedAtAsc();
        List<PlatformUserDto> rows = (users == null ? List.<PlatformUser>of() : users).stream()
                .map(PlatformUserServiceImpl::toDto).toList();
        // TS returns the un-paged list envelope: page/pageSize = row count.
        return new ListResponseDto<>(rows, rows.size(), 1, rows.size());
    }

    @Override
    @Transactional
    public CreatePlatformUserResponseDto createPlatformUser(PlatformActorContextDto actor,
                                                            CreatePlatformUserRequestDto body,
                                                            String ip) {
        String email = body.email() == null ? "" : body.email().trim().toLowerCase(Locale.ROOT);
        String role = body.role() == null ? "" : body.role().trim().toUpperCase(Locale.ROOT);
        if (!INVITE_ROLES.contains(role)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Role must be OPERATIONS or SUPPORT at invite time.");
        }
        if (platformUserRepository.existsByEmail(email)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A platform user with that email already exists.");
        }

        String tempPassword = TempPasswords.generate();
        LocalDateTime now = LocalDateTime.now();
        PlatformUser user = new PlatformUser();
        user.setName(body.name() == null ? null : body.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordHasher.hash(tempPassword));
        user.setMustChangePassword(true);
        user.setRole(role);
        user.setStatus("ACTIVE");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        PlatformUser saved = platformUserRepository.save(user);

        PlatformAuditLogs.write(platformAuditLogRepository, actor, "platform_user.created", "PLATFORM_USER",
                saved.getId(),
                "Platform user " + saved.getEmail() + " created with role " + saved.getRole()
                        + "; temp password issued.",
                PlatformAuditLogs.metadata(java.util.Map.of("role", saved.getRole())), ip);
        return new CreatePlatformUserResponseDto(toDto(saved), tempPassword);
    }

    @Override
    @Transactional
    public PlatformUserResponseDto updatePlatformUser(PlatformActorContextDto actor, String id,
                                                      UpdatePlatformUserRequestDto body, String ip) {
        PlatformUser user = findLiveOrThrow(id);
        if (body == null || (body.role() == null && body.status() == null)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "At least one of role or status must be provided.");
        }
        String newRole = body.role() == null ? null : body.role().trim().toUpperCase(Locale.ROOT);
        String newStatus = body.status() == null ? null : body.status().trim().toUpperCase(Locale.ROOT);
        if (newRole != null && !ALL_ROLES.contains(newRole)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Role must be SUPER_ADMIN, OPERATIONS or SUPPORT.");
        }
        if (newStatus != null && !ALL_STATUSES.contains(newStatus)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Status must be ACTIVE or DISABLED.");
        }

        if (actor != null && id.equals(actor.actorId())) {
            if ("DISABLED".equals(newStatus)) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "You cannot disable your own account.");
            }
            if (newRole != null && !newRole.equals(user.getRole())) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "You cannot change your own role.");
            }
        }

        boolean roleChanged = newRole != null && !newRole.equals(user.getRole());
        boolean statusChanged = newStatus != null && !newStatus.equals(user.getStatus());
        StringBuilder changes = new StringBuilder();
        if (roleChanged) {
            changes.append("role: ").append(user.getRole()).append(" -> ").append(newRole);
        }
        if (statusChanged) {
            if (changes.length() > 0) {
                changes.append(", ");
            }
            changes.append("status: ").append(user.getStatus()).append(" -> ").append(newStatus);
        }

        boolean stripsSuperAdmin = "SUPER_ADMIN".equals(user.getRole())
                && "ACTIVE".equals(user.getStatus())
                && ((newRole != null && !"SUPER_ADMIN".equals(newRole)) || "DISABLED".equals(newStatus));
        if ((roleChanged || statusChanged) && stripsSuperAdmin) {
            long otherSuperAdmins = platformUserRepository
                    .countByRoleAndStatusAndDeletedAtIsNullAndIdNot("SUPER_ADMIN", "ACTIVE", id);
            if (otherSuperAdmins == 0) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "This is the last active super admin  -  their role cannot be changed "
                                + "and the account cannot be disabled.");
            }
        }

        PlatformUser saved = user;
        if (roleChanged || statusChanged) {
            if (roleChanged) {
                user.setRole(newRole);
            }
            if (statusChanged) {
                user.setStatus(newStatus);
            }
            user.setUpdatedAt(LocalDateTime.now());
            saved = platformUserRepository.save(user);
        }

        // Disabling revokes live sessions immediately (mirrors reset-password).
        long revokedSessions = 0;
        if (statusChanged && "DISABLED".equals(newStatus)) {
            revokedSessions = revokePlatformSessions(id);
        }

        if (roleChanged || statusChanged) {
            PlatformAuditLogs.write(platformAuditLogRepository, actor, "platform_user.updated", "PLATFORM_USER", id,
                    "Platform user " + saved.getEmail() + " updated  -  " + changes
                            + (revokedSessions > 0 ? "; " + revokedSessions + " session(s) revoked" : "") + ".",
                    PlatformAuditLogs.metadata(java.util.Map.of("changes", changes.toString())), ip);
        }
        return new PlatformUserResponseDto(toDto(saved));
    }

    @Override
    @Transactional
    public TempPasswordDto resetPlatformUserPassword(PlatformActorContextDto actor, String id, String ip) {
        PlatformUser user = findLiveOrThrow(id);
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This account is disabled. Enable it before resetting its password.");
        }
        String tempPassword = TempPasswords.generate();
        user.setPasswordHash(passwordHasher.hash(tempPassword));
        user.setMustChangePassword(true);
        user.setUpdatedAt(LocalDateTime.now());
        platformUserRepository.save(user);
        long revoked = revokePlatformSessions(id);

        PlatformAuditLogs.write(platformAuditLogRepository, actor, "platform_user.password_reset", "PLATFORM_USER",
                user.getId(),
                "Password reset for platform user " + user.getEmail()
                        + (revoked > 0 ? "; " + revoked + " session(s) revoked" : "")
                        + "  -  temp password issued.",
                null, ip);
        return new TempPasswordDto(tempPassword);
    }

    private PlatformUser findLiveOrThrow(String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Platform user not found.");
        }
        return platformUserRepository.findFirstByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Platform user not found."));
    }

    private long revokePlatformSessions(String userId) {
        List<Session> sessions = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("PLATFORM", userId);
        if (sessions == null || sessions.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        sessions.forEach(session -> session.setRevokedAt(now));
        sessionRepository.saveAll(sessions);
        return sessions.size();
    }

    private static PlatformUserDto toDto(PlatformUser user) {
        return new PlatformUserDto(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getStatus(),
                PlatformAdminDtos.toInstant(user.getLastLoginAt()),
                PlatformAdminDtos.toInstant(user.getCreatedAt()));
    }
}
