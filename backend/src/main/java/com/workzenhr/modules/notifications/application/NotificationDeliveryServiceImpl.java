package com.workzenhr.modules.notifications.application;

import com.workzenhr.modules.auth.application.TenantPermissions;
import com.workzenhr.modules.auth.domain.TenantRole;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.notifications.domain.Notification;
import com.workzenhr.modules.notifications.infrastructure.NotificationPreferenceRepository;
import com.workzenhr.modules.notifications.infrastructure.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tier-1 producer delivery — inline (synchronous) port of the TS job processor
 * ({@code notification-jobs.server.ts#processNotificationJob}).
 *
 * <p>Both producer paths are implemented; the TS ordering contract is kept:
 * <b>persist first, then push</b>. The realtime push is registered as an
 * after-commit {@link TransactionSynchronization}, so a browser can never
 * receive an event for a row that the transaction later rolls back, and any
 * push failure is swallowed (a best-effort push must never break the
 * triggering API response).
 *
 * <p><b>Employee-user path:</b> {@link NotifyEmployeeUserRequest} carries
 * {@code employeeId}, not a user id. The linked TenantUser is resolved
 * through the auth foundation repository
 * ({@code findByEmployeeIdAndDeletedAtIsNull}; {@code employeeId} is unique in
 * auth) and the row's tenant is verified against the request tenant. No login,
 * wrong tenant, the excluded actor, or a preference-muted kind is a silent
 * no-op, mirroring TS.
 *
 * <p><b>Permission-holder path:</b> {@link NotifyPermissionHoldersRequest}
 * carries a {@code permission} string. Holders are every ACTIVE, live
 * TenantUser of the tenant whose effective permission set (built-in role
 * table via {@link TenantPermissions#resolve(String, List)}, custom-role
 * grants parsed from {@code TenantRole.permissions}) contains the permission
 * or {@code "*"}. Muted kinds and the excluded actor are filtered per
 * recipient. The holder set is resolved in one tenant-scoped read plus one
 * cached lookup per distinct custom role — no per-user N+1 query storm.
 */
@Service
@Transactional
public class NotificationDeliveryServiceImpl implements NotificationDeliveryService {

    private static final String DEFAULT_EMPLOYEE_KIND = "SYSTEM";
    private static final String DEFAULT_PERMISSION_KIND = "SYSTEM";
    private static final String DEFAULT_LINK = "#/app/ess";
    private static final String LOGIN_ACTIVE = "ACTIVE";
    private static final String WILDCARD = "*";

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final TenantUserRepository tenantUserRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final NotificationStreamService streamService;

    public NotificationDeliveryServiceImpl(NotificationRepository notificationRepository,
                                           NotificationPreferenceRepository preferenceRepository,
                                           TenantUserRepository tenantUserRepository,
                                           TenantRoleRepository tenantRoleRepository,
                                           NotificationStreamService streamService) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.tenantRoleRepository = tenantRoleRepository;
        this.streamService = streamService;
    }

    @Override
    public void notifyPermissionHolders(NotifyPermissionHoldersRequest request) {
        if (request == null
                || isBlank(request.tenantId())
                || isBlank(request.permission())
                || isBlank(request.title())) {
            return;
        }
        List<TenantUser> users = tenantUserRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(request.tenantId());
        if (users == null || users.isEmpty()) {
            return;
        }
        String kind = isBlank(request.kind()) ? DEFAULT_PERMISSION_KIND : request.kind();
        String link = request.link() == null ? DEFAULT_LINK : request.link();
        Map<String, List<String>> customRoleGrants = new HashMap<>();
        for (TenantUser user : users) {
            if (user == null || isBlank(user.getId()) || user.getId().equals(request.excludeUserId())) {
                continue;
            }
            if (!LOGIN_ACTIVE.equals(user.getStatus())) {
                continue;
            }
            List<String> effective = TenantPermissions.resolve(
                    user.getRole(), customGrants(request.tenantId(), user, customRoleGrants));
            if (!holds(effective, request.permission())) {
                continue;
            }
            deliver(request.tenantId(), user.getId(), request.title(), request.body(), kind, link);
        }
    }

    @Override
    public void notifyEmployeeUser(NotifyEmployeeUserRequest request) {
        if (request == null
                || isBlank(request.tenantId())
                || isBlank(request.employeeId())) {
            return;
        }
        TenantUser user = tenantUserRepository
                .findByEmployeeIdAndDeletedAtIsNull(request.employeeId())
                .orElse(null);
        if (user == null || !request.tenantId().equals(user.getTenantId())) {
            return;
        }
        String userId = user.getId();
        if (userId == null || userId.equals(request.excludeUserId())) {
            return;
        }
        String kind = isBlank(request.kind()) ? DEFAULT_EMPLOYEE_KIND : request.kind();
        String link = request.link() == null ? DEFAULT_LINK : request.link();
        deliver(request.tenantId(), userId, request.title(), request.body(), kind, link);
    }

    /** Preference gate, persist, then after-commit push (never throws to the producer). */
    private void deliver(String tenantId, String userId, String title, String body,
                         String kind, String link) {
        boolean muted = preferenceRepository.findByTenantIdAndUserId(tenantId, userId)
                .map(row -> NotificationPreferenceJson.isMuted(row.getPrefs(), kind))
                .orElse(false);
        if (muted) {
            return;
        }
        Notification saved = notificationRepository.save(
                new Notification(tenantId, userId, title, body, kind, link));
        if (saved == null) {
            return;
        }
        NotificationDTO dto = new NotificationDTO(
                saved.getId(), saved.getTitle(), saved.getBody(), saved.getKind(), saved.getLink(),
                saved.getReadAt(), saved.getCreatedAt());
        afterCommit(() -> streamService.publish(tenantId, userId, dto));
    }

    /**
     * Runs the push only once the surrounding transaction committed; falls back
     * to an immediate (still guarded) push when no transaction is active.
     */
    private static void afterCommit(Runnable push) {
        Runnable guarded = () -> {
            try {
                push.run();
            } catch (RuntimeException ignored) {
                // best-effort realtime; the inbox query remains the source of truth
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    guarded.run();
                }
            });
        } else {
            guarded.run();
        }
    }

    /** Custom-role grants for one user, cached per distinct custom role id. */
    private List<String> customGrants(String tenantId, TenantUser user,
                                      Map<String, List<String>> cache) {
        String customRoleId = user.getCustomRoleId();
        if (isBlank(customRoleId)) {
            return List.of();
        }
        return cache.computeIfAbsent(customRoleId, id -> tenantRoleRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .map(TenantRole::getPermissions)
                .map(TenantPermissions::parseStoredPermissions)
                .orElse(List.of()));
    }

    private static boolean holds(List<String> effective, String permission) {
        if (effective == null || effective.isEmpty()) {
            return false;
        }
        return effective.contains(WILDCARD) || effective.contains(permission);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
