package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link SessionService} over {@link SessionContextHolder} + DB sessions.
 * {@code getMe} builds payloads from the identity the filter already
 * resolved for this request (ACTIVE/non-deleted were enforced there);
 * {@code logout} revokes only the named scope's session row and is a no-op
 * when signed out of that scope, per the interface contract.
 */
@Service
@Transactional
public class SessionServiceImpl implements SessionService {

    private final SessionRepository sessionRepository;
    private final TenantSessionInfoService tenantSessionInfoService;

    /** Test/back-compat constructor: session payloads fall back to the stub block. */
    public SessionServiceImpl(SessionRepository sessionRepository) {
        this(sessionRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SessionServiceImpl(SessionRepository sessionRepository,
                              TenantSessionInfoService tenantSessionInfoService) {
        this.sessionRepository = sessionRepository;
        this.tenantSessionInfoService = tenantSessionInfoService;
    }

    @Override
    @Transactional(readOnly = true)
    public MeResponse getMe() {
        Optional<CurrentUser> tenantUser = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == SessionScope.TENANT);
        Optional<CurrentUser> platformUser = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == SessionScope.PLATFORM);

        TenantSessionResponse tenant = tenantUser.map(this::tenantPayload).orElse(null);
        PlatformSessionResponse platform = platformUser.map(SessionServiceImpl::platformPayload).orElse(null);

        String userType = tenant != null ? "tenant" : (platform != null ? "platform" : "none");
        return new MeResponse(userType, tenant, platform);
    }

    @Override
    public LogoutResponse logout(SessionScope scope) {
        Optional<CurrentUser> current = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == scope);
        if (current.isPresent()) {
            SessionContextHolder.currentSessionId().ifPresent(sessionId ->
                    sessionRepository.findById(sessionId).ifPresent(session -> {
                        if (session.getRevokedAt() == null) {
                            session.setRevokedAt(LocalDateTime.now());
                            sessionRepository.save(session);
                        }
                    }));
            SessionContextHolder.clear();
        }
        return new LogoutResponse(true);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> currentSessionId(SessionScope scope) {
        Optional<CurrentUser> current = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == scope);
        return current.isPresent() ? SessionContextHolder.currentSessionId() : Optional.empty();
    }

    private TenantSessionResponse tenantPayload(CurrentUser user) {
        TenantSessionUser sessionUser = new TenantSessionUser(
                user.userId(), user.name(), user.email(), user.role(), user.status(),
                user.employeeId(), user.mustChangePassword(), user.emailVerified(),
                user.emailVerificationDelivered());
        List<String> permissions = user.permissions() == null ? List.of() : List.copyOf(user.permissions());
        TenantSessionInfo info = tenantSessionInfoService == null
                ? new TenantSessionInfo(SessionPayloads.tenantInfo(user.tenantId()), List.of())
                : tenantSessionInfoService.forTenant(user.tenantId());
        return new TenantSessionResponse(
                "tenant", sessionUser, info.info(), permissions, info.planModules());
    }

    private static PlatformSessionResponse platformPayload(CurrentUser user) {
        PlatformSessionUser sessionUser = new PlatformSessionUser(
                user.userId(), user.name(), user.email(), user.role(), user.mustChangePassword());
        return new PlatformSessionResponse("platform", sessionUser);
    }
}
