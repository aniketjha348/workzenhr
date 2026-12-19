package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.TenantRole;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Custom-role administration and member-role assignment — port of the TS
 * {@code api/roles/route.ts}, {@code api/roles/[id]/route.ts} and
 * {@code services/member-role.service.server.ts}.
 *
 * <p>Rules preserved from TS (see {@link RoleService} javadoc):
 * <ul>
 *   <li>every write is scoped to the actor's server-derived tenant;</li>
 *   <li>requested permissions must exist in the shared permission catalog;</li>
 *   <li>grant ceiling — a non-OWNER can only grant permissions they hold
 *       themselves and can never grant {@code "*"};</li>
 *   <li>a non-OWNER cannot edit the custom role they are themselves
 *       assigned to (privilege self-escalation guard);</li>
 *   <li>a custom role cannot be deleted while members still use it (409);</li>
 *   <li>member-role changes are OWNER-only, cannot target the caller, and
 *       cannot demote the last remaining owner;</li>
 *   <li>every mutation writes a tenant audit row (append-only).</li>
 * </ul>
 *
 * <p>Names are unique per tenant, case-insensitively, among live custom roles
 * (TS partial unique index behaviour; enforced here because the schema keeps
 * no such index yet).
 */
@Service
public class RoleServiceImpl implements RoleService {

    /** Default roles and their labels — mirrors TS {@code TENANT_ROLES}. */
    private static final List<DefaultRole> DEFAULT_ROLES = List.of(
            new DefaultRole("OWNER", "Organization Owner"),
            new DefaultRole("HR_ADMIN", "HR Admin"),
            new DefaultRole("HR_MANAGER", "HR Manager"),
            new DefaultRole("DEPT_MANAGER", "Department Manager"),
            new DefaultRole("TEAM_LEAD", "Team Lead"),
            new DefaultRole("PAYROLL_ADMIN", "Payroll Administrator"),
            new DefaultRole("RECRUITER", "Recruiter"),
            new DefaultRole("EMPLOYEE", "Employee"));

    /**
     * Shared permission catalog — mirrors the frontend
     * {@code shared/permissions/permission-catalog.ts}. Granting an unknown
     * code would create a role that can never use it, so it is rejected.
     */
    private static final Set<String> PERMISSION_CATALOG = Set.of(
            "announcements:read", "announcements:write", "approvals:manage",
            "assets:manage", "assets:read",
            "attendance:approve_corrections", "attendance:approve_wfh",
            "attendance:manage_devices",
            "attendance:manage_holidays", "attendance:manage_shifts",
            "attendance:read_all", "attendance:request_wfh", "attendance:write_all", "audit:read",
            "documents:read_all", "documents:write",
            "employees:read", "employees:read_salary", "employees:write", "ess:access",
            "expenses:approve", "expenses:read_all", "expenses:request",
            "helpdesk:manage", "helpdesk:request",
            "leave:approve", "leave:manage_types", "leave:read_all", "leave:request",
            "letters:manage", "letters:request", "lifecycle:manage",
            TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS,
            "org:read", "org:write",
            "payroll:approve", "payroll:process", "payroll:read_all",
            "performance:manage_cycles", "performance:read_all", "performance:write",
            "polls:manage", "polls:vote",
            "surveys:manage", "surveys:respond",
            "recruitment:read", "recruitment:write", "reports:read",
            "roles:manage", "settings:manage");

    private static final Set<String> DEFAULT_ROLE_KEYS = DEFAULT_ROLES.stream()
            .map(DefaultRole::key)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final TenantRoleRepository tenantRoleRepository;
    private final TenantUserRepository tenantUserRepository;
    private final EmployeeDirectoryPort employeeDirectoryPort;
    private final TenantAuditPort tenantAuditPort;

    public RoleServiceImpl(TenantRoleRepository tenantRoleRepository,
                           TenantUserRepository tenantUserRepository,
                           EmployeeDirectoryPort employeeDirectoryPort,
                           TenantAuditPort tenantAuditPort) {
        this.tenantRoleRepository = tenantRoleRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.employeeDirectoryPort = employeeDirectoryPort;
        this.tenantAuditPort = tenantAuditPort;
    }

    // ------------------------------------------------------------------ reads

    @Override
    @Transactional(readOnly = true)
    public RolesResponse listRoles(CurrentUser actor) {
        String tenantId = requireTenant(actor);
        List<DefaultRoleResponse> defaults = DEFAULT_ROLES.stream()
                .map(role -> new DefaultRoleResponse(role.key(), role.label(),
                        TenantPermissions.resolve(role.key())))
                .toList();

        List<TenantRole> rows = tenantRoleRepository
                .findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        List<CustomRoleResponse> custom = rows.stream().map(this::toCustomRole).toList();
        Map<String, String> customNames = new LinkedHashMap<>();
        for (CustomRoleResponse role : custom) {
            customNames.put(role.id(), role.name());
        }

        List<TenantUser> users = tenantUserRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId);
        List<String> employeeIds = users.stream()
                .map(TenantUser::getEmployeeId)
                .filter(id -> id != null && !id.isBlank())
                .toList();
        Map<String, String> employeeNames = new LinkedHashMap<>();
        if (!employeeIds.isEmpty()) {
            employeeDirectoryPort.summariesById(tenantId, employeeIds)
                    .forEach((id, summary) -> employeeNames.put(id, summary.displayName()));
        }

        List<MemberResponse> members = users.stream()
                .map(user -> toMember(user, customNames, employeeNames))
                .toList();
        return new RolesResponse(defaults, custom, members);
    }

    // ----------------------------------------------------------------- writes

    @Override
    @Transactional
    public RoleResponse createRole(CurrentUser actor, CreateRoleRequest request) {
        String tenantId = requireTenant(actor);
        String name = requireName(request.name());
        List<String> permissions = validatePermissions(actor, request.permissions());
        String description = trimToNull(request.description());

        assertNameAvailable(tenantId, name, null);

        LocalDateTime now = LocalDateTime.now();
        TenantRole role = new TenantRole();
        role.setTenantId(tenantId);
        role.setName(name);
        role.setDescription(description);
        role.setPermissions(toJsonArray(permissions));
        role.setCreatedAt(now);
        role.setUpdatedAt(now);
        tenantRoleRepository.save(role);

        audit(actor, tenantId, "role.created", "TENANT_ROLE", role.getId(),
                "Created custom role \"" + name + "\"", permissions);
        return new RoleResponse(toCustomRole(role, permissions));
    }

    @Override
    @Transactional
    public RoleResponse updateRole(CurrentUser actor, String roleId, UpdateRoleRequest request) {
        String tenantId = requireTenant(actor);
        TenantRole role = tenantRoleRepository.findByIdAndTenantIdAndDeletedAtIsNull(roleId, tenantId)
                .orElseThrow(() -> notFound("Role not found."));

        boolean owner = isOwner(actor);
        if (!owner && "CUSTOM".equals(actor.role())
                && roleId.equals(actorCustomRoleId(actor, tenantId))) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You cannot edit the custom role assigned to your own account.");
        }

        // null = "no change" (UpdateRoleRequest convention).
        List<String> permissions = request.permissions() == null
                ? null
                : validatePermissions(actor, request.permissions());
        String name = request.name() == null ? null : requireName(request.name());
        if (name != null && !name.equalsIgnoreCase(role.getName())) {
            assertNameAvailable(tenantId, name, roleId);
            role.setName(name);
        }
        // The settings UI sends the whole body on save, so an absent/blank
        // description means "clear it" (audit §7b H4: PATCH null-clear must
        // not silently keep the old value).
        role.setDescription(trimToNull(request.description()));
        if (permissions != null) {
            role.setPermissions(toJsonArray(permissions));
        }
        role.setUpdatedAt(LocalDateTime.now());
        tenantRoleRepository.save(role);

        List<String> effective = TenantPermissions.parseStoredPermissions(role.getPermissions());
        audit(actor, tenantId, "role.updated", "TENANT_ROLE", role.getId(),
                "Updated custom role \"" + role.getName() + "\"", effective);
        return new RoleResponse(toCustomRole(role, effective));
    }

    @Override
    @Transactional
    public DeleteRoleResponse deleteRole(CurrentUser actor, String roleId) {
        String tenantId = requireTenant(actor);
        TenantRole role = tenantRoleRepository.findByIdAndTenantIdAndDeletedAtIsNull(roleId, tenantId)
                .orElseThrow(() -> notFound("Role not found."));

        long inUse = tenantUserRepository
                .countByTenantIdAndCustomRoleIdAndDeletedAtIsNull(tenantId, roleId);
        if (inUse > 0) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This role is still assigned to " + inUse
                            + (inUse == 1 ? " member" : " members")
                            + ". Move them to another role first.");
        }

        role.setDeletedAt(LocalDateTime.now());
        role.setUpdatedAt(LocalDateTime.now());
        tenantRoleRepository.save(role);

        audit(actor, tenantId, "role.deleted", "TENANT_ROLE", role.getId(),
                "Deleted custom role \"" + role.getName() + "\"", null);
        return new DeleteRoleResponse(true);
    }

    @Override
    @Transactional
    public MemberRoleChangeResponse changeMemberRole(CurrentUser actor, String userId,
                                                     MemberRoleChangeRequest request) {
        String tenantId = requireTenant(actor);
        if (!isOwner(actor)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Only the organization owner can change member roles.");
        }
        if (actor.userId() != null && actor.userId().equals(userId)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You cannot change your own role.");
        }

        TenantUser member = tenantUserRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(userId, tenantId)
                .orElseThrow(() -> notFound("Member not found."));

        String customRoleId = trimToNull(request.customRoleId());
        String role;
        if (customRoleId != null) {
            TenantRole custom = tenantRoleRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(customRoleId, tenantId)
                    .orElseThrow(() -> notFound("Custom role not found."));
            role = "CUSTOM";
            member.setCustomRoleId(custom.getId());
        } else {
            role = trimToNull(request.role());
            if (role == null) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Choose a role (or a custom role) before saving.");
            }
            if ("CUSTOM".equals(role)) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "A custom role must be selected by id.");
            }
            if (!DEFAULT_ROLE_KEYS.contains(role)) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Unknown role.");
            }
            member.setCustomRoleId(null);
        }

        // Last-owner guard: never demote the final active owner of a tenant.
        if ("OWNER".equals(member.getRole()) && !"OWNER".equals(role)) {
            long otherOwners = tenantUserRepository
                    .countByTenantIdAndRoleAndStatusNotAndIdNotAndDeletedAtIsNull(
                            tenantId, "OWNER", "DISABLED", member.getId());
            if (otherOwners == 0) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "This is the last owner of the workspace. Promote another owner first.");
            }
        }

        member.setRole(role);
        member.setUpdatedAt(LocalDateTime.now());
        tenantUserRepository.save(member);

        Map<String, String> customNames = new LinkedHashMap<>();
        if (member.getCustomRoleId() != null) {
            tenantRoleRepository.findByIdAndTenantIdAndDeletedAtIsNull(member.getCustomRoleId(), tenantId)
                    .ifPresent(custom -> customNames.put(custom.getId(), custom.getName()));
        }
        Map<String, String> employeeNames = new LinkedHashMap<>();
        if (member.getEmployeeId() != null && !member.getEmployeeId().isBlank()) {
            employeeDirectoryPort.summariesById(tenantId, List.of(member.getEmployeeId()))
                    .forEach((id, summary) -> employeeNames.put(id, summary.displayName()));
        }

        audit(actor, tenantId, "member.role_changed", "TENANT_USER", member.getId(),
                "Changed role of " + member.getEmail() + " to "
                        + ("CUSTOM".equals(role) ? customNames.get(member.getCustomRoleId()) : role),
                null);
        return new MemberRoleChangeResponse(toMember(member, customNames, employeeNames));
    }

    // ---------------------------------------------------------------- helpers

    private static String requireTenant(CurrentUser actor) {
        if (actor == null || actor.tenantId() == null || actor.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue.");
        }
        return actor.tenantId();
    }

    private static boolean isOwner(CurrentUser actor) {
        return "OWNER".equals(actor.role())
                || (actor.permissions() != null && actor.permissions().contains("*"));
    }

    /**
     * The caller's own custom-role id, read from their member row (the
     * session payload carries the resolved role code, not the custom id).
     * Returns {@code null} when the account is not custom-role based.
     */
    private String actorCustomRoleId(CurrentUser actor, String tenantId) {
        if (actor.userId() == null) {
            return null;
        }
        return tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull(actor.userId(), tenantId)
                .map(TenantUser::getCustomRoleId)
                .orElse(null);
    }

    private static String requireName(String raw) {
        String name = trimToNull(raw);
        if (name == null || name.length() < 2) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Role name needs at least 2 characters.");
        }
        if (name.length() > 40) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Role name cannot be longer than 40 characters.");
        }
        return name;
    }

    /**
     * Catalog validity + grant ceiling. Non-owners may only grant what they
     * hold; {@code "*"} is never grantable through a custom role.
     */
    private static List<String> validatePermissions(CurrentUser actor, List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Pick at least one permission for this role.");
        }
        Set<String> held = actor.permissions() == null
                ? Set.of()
                : new HashSet<>(actor.permissions());
        boolean owner = isOwner(actor);
        LinkedHashSet<String> validated = new LinkedHashSet<>();
        for (String raw : requested) {
            String permission = trimToNull(raw);
            if (permission == null) {
                continue;
            }
            if ("*".equals(permission)) {
                throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "The wildcard permission cannot be granted through a custom role.");
            }
            if (!PERMISSION_CATALOG.contains(permission)) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Unknown permission: " + permission);
            }
            if (!owner && !held.contains(permission)) {
                throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "You can only grant permissions you hold yourself.");
            }
            validated.add(permission);
        }
        if (validated.isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Pick at least one permission for this role.");
        }
        return List.copyOf(validated);
    }

    private void assertNameAvailable(String tenantId, String name, String exceptId) {
        boolean taken = tenantRoleRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId)
                .stream()
                .anyMatch(role -> role.getName() != null
                        && role.getName().trim().equalsIgnoreCase(name)
                        && (exceptId == null || !exceptId.equals(role.getId())));
        if (taken) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A role with this name already exists.");
        }
    }

    private CustomRoleResponse toCustomRole(TenantRole role) {
        return toCustomRole(role, TenantPermissions.parseStoredPermissions(role.getPermissions()));
    }

    private static CustomRoleResponse toCustomRole(TenantRole role, List<String> permissions) {
        return new CustomRoleResponse(role.getId(), role.getName(), role.getDescription(),
                List.copyOf(permissions));
    }

    private static MemberResponse toMember(TenantUser user, Map<String, String> customNames,
                                           Map<String, String> employeeNames) {
        String employeeId = user.getEmployeeId();
        String employeeName = employeeId == null ? null : employeeNames.get(employeeId);
        String customRoleName = user.getCustomRoleId() == null
                ? null
                : customNames.get(user.getCustomRoleId());
        return new MemberResponse(
                user.getId(),
                user.getEmail(),
                user.getRole(),
                user.getCustomRoleId(),
                customRoleName,
                user.getStatus(),
                format(user.getLastLoginAt()),
                employeeId,
                employeeName,
                format(user.getCreatedAt()));
    }

    private static String format(LocalDateTime value) {
        return value == null ? null : value.format(ISO);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Serialises permission codes to the stored JSON array text. Codes come
     * from the catalog (letters, digits, {@code _} and {@code :} only), so a
     * quote/escape cannot appear; the serializer still escapes defensively.
     */
    static String toJsonArray(List<String> values) {
        StringBuilder json = new StringBuilder(values.size() * 18 + 2).append('[');
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('"');
            for (char c : values.get(i).toCharArray()) {
                if (c == '"' || c == '\\') {
                    json.append('\\');
                }
                json.append(c);
            }
            json.append('"');
        }
        return json.append(']').toString();
    }

    /**
     * Audit row for a role mutation. {@code tenant_audit_log.metadata} is
     * {@code varchar(255)}, so the payload carries the permission count (the
     * grant list itself lives on the role row and the append-only audit table
     * must never overflow): a truncated JSON document would be unreadable.
     */
    private void audit(CurrentUser actor, String tenantId, String action, String entityType,
                       String entityId, String summary, List<String> permissions) {
        String metadata = permissions == null
                ? null
                : "{\"permissionCount\":" + permissions.size() + "}";
        tenantAuditPort.write(tenantId, actor.email(), actor.role(), action, entityType, entityId,
                summary.length() > 255 ? summary.substring(0, 255) : summary, metadata);
    }

    private static BusinessException notFound(String message) {
        return new BusinessException(ErrorCodes.NOT_FOUND, 404, message);
    }

    private record DefaultRole(String key, String label) {
    }
}
