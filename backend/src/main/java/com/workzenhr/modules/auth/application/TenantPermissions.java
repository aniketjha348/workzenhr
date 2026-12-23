package com.workzenhr.modules.auth.application;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Tenant/platform permission resolution ported from TS
 * {@code shared/permissions/{tenant-roles,platform-roles}.ts}. Pure data —
 * no module imports. Unknown tenant roles degrade to the EMPLOYEE set, as
 * in TS; OWNER (and SUPER_ADMIN in the TS helper) hold {@code "*"}.
 */
public final class TenantPermissions {

    /** Webhook subscription/delivery management (notifications module). */
    public static final String NOTIFICATIONS_MANAGE_WEBHOOKS = "notifications:manage_webhooks";

    /** Tenant billing surface: plan, seats, cycle, cancellation and invoices (OWNER by wildcard in v1). */
    public static final String BILLING_MANAGE = "billing:manage";

    private static final List<String> EMPLOYEE = List.of(
            "ess:access", "leave:request", "attendance:request_wfh", "announcements:read",
            "expenses:request", "letters:request", "helpdesk:request", "polls:vote", "surveys:respond");

    private static final List<String> HR_CORE = List.of(
            "employees:read", "employees:write", "org:read", "attendance:read_all",
            "leave:read_all", "leave:request", "attendance:request_wfh", "announcements:read",
            "ess:access");

    private static final Map<String, List<String>> ROLE_PERMISSIONS = Map.ofEntries(
            Map.entry("OWNER", List.of("*")),
            Map.entry("HR_ADMIN", concat(HR_CORE, List.of(
                    "employees:read_salary", "lifecycle:manage", "org:write",
                    "attendance:write_all", "attendance:manage_shifts", "attendance:manage_holidays",
                    "attendance:manage_devices",
                    "attendance:approve_corrections", "attendance:approve_wfh",
                    "leave:approve", "leave:manage_types",
                    "payroll:read_all", "payroll:process", "payroll:approve",
                    "expenses:approve", "expenses:read_all", "recruitment:read", "recruitment:write",
                    "performance:read_all", "performance:write", "performance:manage_cycles",
                    "announcements:write", "documents:read_all", "documents:write",
                    "assets:read", "assets:manage", "letters:manage", "helpdesk:manage",
                    "helpdesk:request", "polls:manage", "polls:vote", "surveys:manage",
                    "surveys:respond", "reports:read",
                    "approvals:manage", "settings:manage", "audit:read",
                    NOTIFICATIONS_MANAGE_WEBHOOKS))),
            Map.entry("HR_MANAGER", concat(HR_CORE, List.of(
                    "lifecycle:manage", "attendance:write_all", "attendance:manage_devices",
                    "attendance:approve_corrections", "attendance:approve_wfh",
                    "leave:approve", "recruitment:read", "recruitment:write",
                    "performance:read_all", "performance:write", "expenses:approve",
                    "expenses:read_all", "announcements:write", "documents:read_all",
                    "documents:write", "assets:read", "assets:manage", "letters:manage",
                    "helpdesk:manage", "helpdesk:request", "polls:manage", "polls:vote",
                    "surveys:manage", "surveys:respond",
                    "reports:read", "approvals:manage", "settings:manage",
                    NOTIFICATIONS_MANAGE_WEBHOOKS))),
            // Builder-check resolution 11: HR_MANAGER-equivalent operations,
            // no settings management and no payroll approval, plus payroll
            // read and reports. Pinned explicitly instead of degrading to
            // EMPLOYEE.
            Map.entry("HR_EXECUTIVE", concat(HR_CORE, List.of(
                    "lifecycle:manage", "attendance:write_all", "attendance:manage_devices",
                    "attendance:approve_corrections", "attendance:approve_wfh",
                    "leave:approve", "recruitment:read", "recruitment:write",
                    "performance:read_all", "performance:write", "expenses:approve",
                    "expenses:read_all", "announcements:write", "documents:read_all",
                    "documents:write", "assets:read", "assets:manage", "letters:manage",
                    "helpdesk:manage", "helpdesk:request", "polls:manage", "polls:vote",
                    "surveys:manage", "surveys:respond", "reports:read", "payroll:read_all",
                    "approvals:manage", NOTIFICATIONS_MANAGE_WEBHOOKS))),
            Map.entry("DEPT_MANAGER", List.of(
                    "employees:read", "org:read", "attendance:read_all", "leave:read_all",
                    "attendance:approve_wfh", "leave:approve", "leave:request",
                    "attendance:request_wfh", "performance:read_all", "performance:write",
                    "recruitment:read", "expenses:request", "expenses:approve", "announcements:read",
                    "documents:read_all", "assets:read", "letters:request", "helpdesk:request",
                    "polls:vote", "surveys:respond", "reports:read", "ess:access")),
            Map.entry("TEAM_LEAD", List.of(
                    "employees:read", "org:read", "attendance:read_all", "leave:read_all",
                    "attendance:approve_wfh", "leave:approve", "leave:request",
                    "attendance:request_wfh", "performance:write", "expenses:request",
                    "announcements:read", "documents:read_all", "assets:read", "letters:request",
                    "helpdesk:request", "polls:vote", "surveys:respond", "ess:access")),
            Map.entry("PAYROLL_ADMIN", List.of(
                    "employees:read", "employees:read_salary", "org:read", "attendance:read_all",
                    "payroll:read_all", "payroll:process", "payroll:approve", "expenses:approve",
                    "expenses:read_all", "documents:read_all", "reports:read", "announcements:read",
                    "helpdesk:request", "polls:vote", "surveys:respond", "ess:access")),
            Map.entry("RECRUITER", List.of(
                    "employees:read", "org:read", "recruitment:read", "recruitment:write",
                    "announcements:read", "documents:read_all", "leave:request", "expenses:request",
                    "letters:request", "helpdesk:request", "polls:vote", "surveys:respond", "ess:access")),
            Map.entry("EMPLOYEE", EMPLOYEE));

    private TenantPermissions() {
    }

    private static List<String> concat(List<String> base, List<String> extra) {
        List<String> all = new ArrayList<>(base);
        all.addAll(extra);
        return List.copyOf(all);
    }

    /**
     * Resolves effective tenant permissions for a role code. For
     * {@code CUSTOM}, {@code customPermissions} are the already-parsed stored
     * grants: base self-service permissions plus extras minus {@code "*"}
     * (wildcards cannot be granted through custom roles, as in TS).
     */
    public static List<String> resolve(String role, List<String> customPermissions) {
        if ("OWNER".equals(role) || "SUPER_ADMIN".equals(role)) {
            return List.of("*");
        }
        if ("CUSTOM".equals(role)) {
            LinkedHashSet<String> resolved = new LinkedHashSet<>();
            resolved.add("ess:access");
            resolved.add("announcements:read");
            if (customPermissions != null) {
                for (String permission : customPermissions) {
                    if (permission == null) {
                        continue;
                    }
                    String trimmed = permission.trim();
                    if (!trimmed.isEmpty() && !"*".equals(trimmed)) {
                        resolved.add(trimmed);
                    }
                }
            }
            return List.copyOf(resolved);
        }
        List<String> known = role == null ? null : ROLE_PERMISSIONS.get(role);
        return known != null ? known : EMPLOYEE;
    }

    /** Convenience overload without custom-role grants. */
    public static List<String> resolve(String role) {
        return resolve(role, null);
    }

    /**
     * Minimal parser for the stored {@code TenantRole.permissions} JSON text
     * (array of strings). Deliberately dependency-free (no Jackson import in
     * this module's boundary): extracts string literals in order, ignores
     * non-string elements, dedupes. Null/blank/non-array/malformed text
     * degrades to an empty list, mirroring TS {@code parseJsonSafe} handling
     * in session resolution (never throws).
     */
    public static List<String> parseStoredPermissions(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String trimmed = text.trim();
        if (!trimmed.startsWith("[")) {
            return List.of();
        }
        LinkedHashSet<String> values = new LinkedHashSet<>();
        int i = 0;
        int length = trimmed.length();
        while (i < length) {
            char c = trimmed.charAt(i);
            if (c == ']') {
                break;
            }
            if (c != '"') {
                i++;
                continue;
            }
            // String literal: collect until the closing unescaped quote.
            StringBuilder value = new StringBuilder();
            i++; // opening quote
            boolean closed = false;
            while (i < length) {
                char ch = trimmed.charAt(i);
                if (ch == '"') {
                    closed = true;
                    i++;
                    break;
                }
                if (ch == '\\') {
                    if (i + 1 >= length) {
                        return List.of();
                    }
                    char esc = trimmed.charAt(i + 1);
                    switch (esc) {
                        case 'n' -> value.append('\n');
                        case 't' -> value.append('\t');
                        case 'r' -> value.append('\r');
                        case 'b' -> value.append('\b');
                        case 'f' -> value.append('\f');
                        case 'u' -> {
                            if (i + 5 >= length) {
                                return List.of();
                            }
                            try {
                                value.append((char) Integer.parseInt(trimmed.substring(i + 2, i + 6), 16));
                            } catch (NumberFormatException e) {
                                return List.of();
                            }
                            i += 4;
                        }
                        default -> value.append(esc);
                    }
                    i += 2;
                    continue;
                }
                value.append(ch);
                i++;
            }
            if (!closed) {
                return List.of();
            }
            values.add(value.toString());
        }
        return List.copyOf(values);
    }

    /** Platform role hierarchy rank (TS {@code PLATFORM_ROLE_RANK}); unknown = 0. */
    public static int platformRoleRank(String role) {
        if (role == null) {
            return 0;
        }
        return switch (role) {
            case "SUPER_ADMIN" -> 3;
            case "OPERATIONS" -> 2;
            case "SUPPORT" -> 1;
            default -> 0;
        };
    }
}
