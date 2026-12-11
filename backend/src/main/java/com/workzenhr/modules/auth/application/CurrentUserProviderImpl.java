package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * {@link CurrentUserProvider} backed by {@link SessionContextHolder}
 * (populated by the auth session filter). Semantics ported from TS
 * {@code session-context.server.ts}: {@code require*} fail when
 * unauthenticated, when {@code mustChangePassword} is set, or when the
 * permission / minimum platform role is missing. Subscription, tenant
 * suspension and plan-module gates remain a billing/tenant-wave TODO (they
 * are not expressed on the interface).
 */
@Service
public class CurrentUserProviderImpl implements CurrentUserProvider {

    @Override
    public Optional<CurrentUser> currentTenantUser() {
        return SessionContextHolder.currentUser()
                .filter(user -> user.scope() == SessionScope.TENANT);
    }

    @Override
    public Optional<CurrentUser> currentPlatformUser() {
        return SessionContextHolder.currentUser()
                .filter(user -> user.scope() == SessionScope.PLATFORM);
    }

    @Override
    public CurrentUser requireTenantUser() {
        CurrentUser user = currentTenantUser()
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
        rejectMustChangePassword(user);
        return user;
    }

    @Override
    public CurrentUser requireTenantUser(String permission) {
        CurrentUser user = requireTenantUser();
        if (permission != null && !holdsPermission(user, permission)) {
            throw new BusinessException(
                    ErrorCodes.FORBIDDEN, 403, "You do not have permission to perform this action.");
        }
        return user;
    }

    @Override
    public CurrentUser requirePlatformUser() {
        CurrentUser user = currentPlatformUser()
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
        rejectMustChangePassword(user);
        return user;
    }

    @Override
    public CurrentUser requirePlatformUser(String minRole) {
        CurrentUser user = requirePlatformUser();
        int current = TenantPermissions.platformRoleRank(user.role());
        int required = TenantPermissions.platformRoleRank(minRole);
        if (current < required) {
            throw new BusinessException(
                    ErrorCodes.FORBIDDEN, 403, "Your platform role cannot perform this action.");
        }
        return user;
    }

    @Override
    public Optional<String> currentTenantId() {
        return currentTenantUser().map(CurrentUser::tenantId);
    }

    @Override
    public List<String> currentPermissions() {
        return currentTenantUser()
                .map(user -> user.permissions() == null ? List.<String>of() : List.copyOf(user.permissions()))
                .orElseGet(List::of);
    }

    @Override
    public boolean hasPermission(String permission) {
        if (permission == null) {
            return false;
        }
        return currentTenantUser().map(user -> holdsPermission(user, permission)).orElse(false);
    }

    @Override
    public String requireEmployeeId() {
        CurrentUser user = requireTenantUser();
        if (user.employeeId() == null || user.employeeId().isBlank()) {
            throw new BusinessException(
                    ErrorCodes.VALIDATION_FAILED, 400,
                    "Your account is not linked to an employee profile.");
        }
        return user.employeeId();
    }

    private static void rejectMustChangePassword(CurrentUser user) {
        if (user.mustChangePassword()) {
            throw new BusinessException(
                    ErrorCodes.FORBIDDEN, 403,
                    "Change your temporary password before continuing.");
        }
    }

    private static boolean holdsPermission(CurrentUser user, String permission) {
        List<String> permissions = user.permissions();
        return permissions != null
                && (permissions.contains("*") || permissions.contains(permission));
    }
}
