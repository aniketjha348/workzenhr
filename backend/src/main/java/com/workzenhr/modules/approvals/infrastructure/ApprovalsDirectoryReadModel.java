package com.workzenhr.modules.approvals.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Read-only directory for the data approvals borrows from other modules
 * (tenant users/roles, the employee manager chain, leave types, departments).
 *
 * <p>Deliberately SQL, not imports: the ArchUnit boundary forbids
 * {@code modules.approvals} from depending on {@code modules.auth},
 * {@code modules.employees} or {@code modules.leave}. Until those modules
 * publish scoped read contracts, this adapter reads only the columns the TS
 * repository read, and nothing here writes.
 */
@Component
public class ApprovalsDirectoryReadModel {

    /** Minimal identity projection: id, email, role (as TS {@code listApproverUsers}). */
    public record DirectoryUser(String id, String email, String role) {
    }

    private final JdbcTemplate jdbc;

    public ApprovalsDirectoryReadModel(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<DirectoryUser> activeUsers(String tenantId) {
        return jdbc.query("""
                select id, email, role from tenant_user
                 where tenant_id = ? and deleted_at is null and status = 'ACTIVE'
                 order by email""",
                (rs, i) -> new DirectoryUser(rs.getString(1), rs.getString(2), rs.getString(3)),
                tenantId);
    }

    public Optional<DirectoryUser> user(String tenantId, String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query("""
                select id, email, role from tenant_user
                 where tenant_id = ? and id = ? and deleted_at is null""",
                (rs, i) -> new DirectoryUser(rs.getString(1), rs.getString(2), rs.getString(3)),
                tenantId, userId).stream().findFirst();
    }

    public List<String> roleHolderIds(String tenantId, String role) {
        if (role == null || role.isBlank()) {
            return List.of();
        }
        return jdbc.queryForList("""
                select id from tenant_user
                 where tenant_id = ? and role = ? and deleted_at is null and status = 'ACTIVE'
                 order by email""", String.class, tenantId, role);
    }

    public Optional<DirectoryUser> firstRoleHolder(String tenantId, String role) {
        return roleHolderIds(tenantId, role).stream()
                .findFirst()
                .flatMap(id -> user(tenantId, id));
    }

    /**
     * Walks {@code employee.manager_id} upward {@code depth} times, returning the
     * managers found (nearest first). Stops at the first missing/exited link, as
     * the TS chain walk did.
     */
    public List<String> managerChain(String tenantId, String employeeId, int depth) {
        List<String> managers = new ArrayList<>();
        String current = employeeId;
        for (int i = 0; i < depth; i++) {
            String next = jdbc.query("""
                    select manager_id from employee
                     where tenant_id = ? and id = ? and deleted_at is null""",
                    rs -> rs.next() ? rs.getString(1) : null, tenantId, current);
            if (next == null || next.isBlank()) {
                break;
            }
            managers.add(next);
            current = next;
        }
        return managers;
    }

    public boolean leaveTypeExists(String tenantId, String leaveTypeId) {
        Integer count = jdbc.queryForObject("""
                select count(*) from leave_type where tenant_id = ? and id = ?""",
                Integer.class, tenantId, leaveTypeId);
        return count != null && count > 0;
    }

    public boolean departmentExists(String tenantId, String departmentId) {
        Integer count = jdbc.queryForObject("""
                select count(*) from department where tenant_id = ? and id = ?""",
                Integer.class, tenantId, departmentId);
        return count != null && count > 0;
    }
}
