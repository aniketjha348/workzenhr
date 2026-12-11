package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.TenantRole;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Tenant login candidate resolution extracted from {@link AuthServiceImpl}:
 * single-candidate password check, multi-tenant disambiguation by host slug
 * then password (fail-closed on zero/ambiguous matches), custom-role
 * permission resolution, and host-slug parsing.
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected dependencies and calls it inside its own transaction.
 */
final class TenantLoginResolver {

    private final PasswordHasher passwordHasher;
    private final TenantRoleRepository tenantRoleRepository;

    TenantLoginResolver(PasswordHasher passwordHasher, TenantRoleRepository tenantRoleRepository) {
        this.passwordHasher = passwordHasher;
        this.tenantRoleRepository = tenantRoleRepository;
    }

    TenantUser resolveTenantLoginUser(List<TenantUser> candidates, String password, String slug) {
        if (candidates.size() == 1) {
            TenantUser only = candidates.get(0);
            if (!passwordHasher.matches(password, only.getPasswordHash())) {
                throw invalidCredentials("Incorrect workspace, email or password.");
            }
            return only;
        }
        // Same email in several tenants: narrow by host slug when it equals a
        // candidate tenantId, then require exactly one password match.
        List<TenantUser> bySlug = new ArrayList<>();
        if (slug != null) {
            for (TenantUser candidate : candidates) {
                if (slug.equals(candidate.getTenantId())) {
                    bySlug.add(candidate);
                }
            }
        }
        List<TenantUser> pool = bySlug.size() == 1 ? bySlug : candidates;
        List<TenantUser> passwordMatches = new ArrayList<>();
        for (TenantUser candidate : pool) {
            if (passwordHasher.matches(password, candidate.getPasswordHash())) {
                passwordMatches.add(candidate);
            }
        }
        if (passwordMatches.size() != 1) {
            // No match, or ambiguous (same password in two tenants): fail
            // closed with the generic credential error.
            throw invalidCredentials("Incorrect workspace, email or password.");
        }
        return passwordMatches.get(0);
    }

    List<String> resolveTenantPermissions(TenantUser user) {
        if ("CUSTOM".equals(user.getRole()) && user.getCustomRoleId() != null) {
            Optional<TenantRole> role = tenantRoleRepository.findByIdAndTenantIdAndDeletedAtIsNull(
                    user.getCustomRoleId(), user.getTenantId());
            List<String> custom = role
                    .map(r -> TenantPermissions.parseStoredPermissions(r.getPermissions()))
                    .orElseGet(List::of);
            return TenantPermissions.resolve("CUSTOM", custom);
        }
        return TenantPermissions.resolve(user.getRole());
    }

    /**
     * First host label as slug ({@code acme.example.com} -&gt; {@code acme}),
     * or {@code null} for apex/localhost/IP-style hosts. Used only to narrow
     * multi-tenant email candidates; never trusted as tenant identity.
     */
    static String parseHostSlug(String host) {
        if (host == null || host.isBlank()) {
            return null;
        }
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        int port = normalized.indexOf(':');
        if (port >= 0) {
            normalized = normalized.substring(0, port);
        }
        if (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        String[] labels = normalized.split("\\.");
        if (labels.length < 2) {
            return null;
        }
        String first = labels[0];
        if (first.isEmpty() || "www".equals(first) || "admin".equals(first) || "api".equals(first)) {
            return null;
        }
        boolean allNumeric = true;
        for (String label : labels) {
            if (label.isEmpty() || !label.chars().allMatch(Character::isDigit)) {
                allNumeric = false;
                break;
            }
        }
        return allNumeric ? null : first;
    }

    private static BusinessException invalidCredentials(String message) {
        return new BusinessException(ErrorCodes.UNAUTHORIZED, 401, message);
    }
}
