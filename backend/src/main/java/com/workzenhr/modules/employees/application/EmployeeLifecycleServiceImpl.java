package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.TenantSeatUsagePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Employee lifecycle (TS employee-lifecycle + employee-restore-reset).
 *
 * <p>Allowed-transition table (from the TS status endpoint, whose actions are
 * {@code activate|deactivate|exit|reinstate} over employment statuses
 * PROBATION|ACTIVE|NOTICE_PERIOD|EXITED):
 * <ul>
 *   <li>{@code activate} -&gt; ACTIVE from any status; from EXITED also clears exitDate.</li>
 *   <li>{@code exit} -&gt; EXITED from any non-EXITED status; requires a real exitDate;
 *       exit from EXITED is rejected (would overwrite the original exit date).</li>
 *   <li>{@code reinstate} -&gt; ACTIVE, only from EXITED; from any other status rejected.</li>
 *   <li>{@code deactivate} -&gt; login-only in TS: employment status is unchanged, the
 *       linked login is set DISABLED and its sessions revoked (rejected for EXITED).</li>
 * </ul>
 * Auth-owned login side effects are applied through the auth module's existing
 * repository beans, inside this service's transaction: exit/delete set the
 * linked {@code TenantUser.status} to DISABLED and revoke its TENANT sessions;
 * reinstate/activate-from-EXITED/restore set the login back to ACTIVE. Only a
 * login whose {@code tenantId} matches the employee's tenant is ever touched
 * (cross-tenant guard); an employee with no linked login is an auth no-op.
 * Rank guards (TS {@code canActOnRole}): the actor may only act on a login whose
 * role rank is strictly below its own, and an OWNER login can only be acted on
 * by another OWNER (OWNER is otherwise exempt). Billing seat gates remain TODO(billing).
 * {@code resetEmployeePassword} generates a temporary password, stores only its
 * hash (via the auth {@link PasswordHasher}), flags {@code mustChangePassword},
 * revokes existing sessions and returns the plaintext once to show the admin.
 */
@Service
@Transactional
public class EmployeeLifecycleServiceImpl implements EmployeeLifecycleService {

    /** TenantUser.status value the auth module treats as inactive (only ACTIVE may authenticate). */
    private static final String LOGIN_DISABLED = "DISABLED";
    private static final String LOGIN_ACTIVE = "ACTIVE";
    private static final String TENANT_SESSION = "TENANT";
    private static final java.security.SecureRandom PASSWORD_RANDOM = new java.security.SecureRandom();

    private final EmployeeRepository employeeRepository;
    private final EmployeeEventRepository eventRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final TenantUserRepository tenantUserRepository;
    private final SessionRepository sessionRepository;
    private final PasswordHasher passwordHasher;
    /** Optional billing hook: restore of a non-EXITED record re-consumes a seat. */
    private final TenantSeatUsagePort seatUsagePort;

    /** Legacy/unit-test constructor: no seat-enforcement port. */
    public EmployeeLifecycleServiceImpl(EmployeeRepository employeeRepository,
                                        EmployeeEventRepository eventRepository,
                                        DepartmentRepository departmentRepository,
                                        DesignationRepository designationRepository,
                                        TenantUserRepository tenantUserRepository,
                                        SessionRepository sessionRepository,
                                        PasswordHasher passwordHasher) {
        this(employeeRepository, eventRepository, departmentRepository, designationRepository,
                tenantUserRepository, sessionRepository, passwordHasher, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public EmployeeLifecycleServiceImpl(EmployeeRepository employeeRepository,
                                        EmployeeEventRepository eventRepository,
                                        DepartmentRepository departmentRepository,
                                        DesignationRepository designationRepository,
                                        TenantUserRepository tenantUserRepository,
                                        SessionRepository sessionRepository,
                                        PasswordHasher passwordHasher,
                                        TenantSeatUsagePort seatUsagePort) {
        this.employeeRepository = employeeRepository;
        this.eventRepository = eventRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.sessionRepository = sessionRepository;
        this.passwordHasher = passwordHasher;
        this.seatUsagePort = seatUsagePort;
    }

    @Override
    public EmployeeDTO updateEmployeeStatus(EmployeeActorContext ctx, String id, EmployeeStatusActionRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null || request.action() == null || request.action().isBlank()) {
            throw new BusinessException("A status action is required.");
        }
        Employee employee = requireEmployee(tenantId, id);
        if (ctx.employeeId() != null && ctx.employeeId().equals(employee.getId())) {
            throw new BusinessException("You cannot change your own employment status here.");
        }
        requireCanActOn(tenantId, employee.getId(), ctx.actorRole());

        String action = request.action().trim().toLowerCase();
        String from = employee.getEmploymentStatus();
        String eventDetail;
        switch (action) {
            case "activate" -> {
                employee.setEmploymentStatus("ACTIVE");
                if ("EXITED".equals(from)) {
                    employee.setExitDate(null);
                }
                eventDetail = "Employment status changed from " + from + " to ACTIVE.";
            }
            case "deactivate" -> {
                // Login-only in TS: employment status is intentionally unchanged;
                // the linked login is disabled and its sessions revoked below.
                if ("EXITED".equals(from)) {
                    throw new BusinessException("This employee has exited. Deactivation does not apply.");
                }
                eventDetail = "Login deactivated; employment status unchanged (" + from + ").";
            }
            case "exit" -> {
                if ("EXITED".equals(from)) {
                    throw new BusinessException("This employee has already exited.");
                }
                if (request.exitDate() == null || request.exitDate().isBlank()) {
                    throw new BusinessException("An exit date is required to record an exit.");
                }
                EmployeeMappingSupport.requireRealDateIfPresent(request.exitDate(), "Exit date");
                employee.setEmploymentStatus("EXITED");
                employee.setExitDate(request.exitDate());
                eventDetail = "Exited the organization on " + request.exitDate() + ".";
            }
            case "reinstate" -> {
                if (!"EXITED".equals(from)) {
                    throw new BusinessException("Only an exited employee can be reinstated.");
                }
                employee.setEmploymentStatus("ACTIVE");
                employee.setExitDate(null);
                eventDetail = "Reinstated - employment status " + from + " -> ACTIVE, exit date cleared.";
            }
            default -> throw new BusinessException("Unknown status action \"" + request.action() + "\".");
        }

        employee.setUpdatedAt(Instant.now());
        Employee saved = employeeRepository.save(employee);
        Employee result = saved != null ? saved : employee;
        // Auth-owned login side effects (same transaction): exit disables the
        // linked login and revokes its sessions; reinstate/activate-from-EXITED
        // re-enables it. Employees-owned state above is authoritative here.
        switch (action) {
            case "exit", "deactivate" -> disableLoginAndRevokeSessions(tenantId, result.getId());
            case "activate", "reinstate" -> enableLogin(tenantId, result.getId());
            default -> {
                // unknown action is rejected above; nothing else reaches here.
            }
        }
        eventRepository.save(EmployeeMappingSupport.newEvent(tenantId, result.getId(),
                "exit".equals(action) ? "EXIT" : "STATUS_CHANGE", eventDetail, ctx.actorEmail()));
        return toDTO(tenantId, ctx, result);
    }

    @Override
    public EmployeeDTO deleteEmployee(EmployeeActorContext ctx, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = requireEmployee(tenantId, id);
        if (ctx.employeeId() != null && ctx.employeeId().equals(employee.getId())) {
            throw new BusinessException("You cannot delete your own employee record here.");
        }
        // Rank/OWNER guard (TS canActOnRole): a non-OWNER can never delete the
        // employee record of a login at or above its own rank, so an OWNER
        // cannot be soft-deleted by an HR admin and two peers cannot delete
        // each other. Targets without a login have no role to outrank.
        requireCanActOn(tenantId, employee.getId(), ctx.actorRole());
        // Snapshot the login status so restore can reinstate it exactly, then
        // disable the linked login and revoke its sessions (as TS delete does).
        Optional<TenantUser> login = findLinkedLogin(tenantId, employee.getId());
        employee.setLoginStatusBeforeDelete(login.map(TenantUser::getStatus).orElse(null));
        Instant now = Instant.now();
        employee.setDeletedAt(now);
        employee.setUpdatedAt(now);
        Employee saved = employeeRepository.save(employee);
        Employee result = saved != null ? saved : employee;
        login.ifPresent(user -> {
            user.setStatus(LOGIN_DISABLED);
            user.setUpdatedAt(LocalDateTime.now());
            tenantUserRepository.save(user);
            revokeTenantSessions(tenantId, user.getId());
        });
        eventRepository.save(EmployeeMappingSupport.newEvent(tenantId, result.getId(), "STATUS_CHANGE",
                "Employee record soft-deleted (hidden from directory and pickers; restorable).", ctx.actorEmail()));
        return toDTO(tenantId, ctx, result);
    }

    @Override
    public EmployeeDTO restoreEmployee(EmployeeActorContext ctx, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = employeeRepository.findByIdAndTenantIdAndDeletedAtIsNotNull(id, tenantId)
                .orElseThrow(() -> {
                    // Mirror TS: a live record is NOT_DELETED, an unknown id is NOT_FOUND.
                    if (id != null && employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId).isPresent()) {
                        return new BusinessException("This employee record is not deleted.");
                    }
                    return new BusinessException("Employee not found.");
                });
        if (ctx.employeeId() != null && ctx.employeeId().equals(employee.getId())) {
            throw new BusinessException("You cannot restore your own employee record here.");
        }
        // Same rank/OWNER guard as delete and status change: restoring a record
        // hands its login back its previous status, so it is an act-on-target
        // decision and must respect the hierarchy.
        requireCanActOn(tenantId, employee.getId(), ctx.actorRole());
        // A restore puts a seat-consuming employee back on the books; EXITED
        // records never counted as a seat, so they are exempt (TS seat model).
        if (seatUsagePort != null && !"EXITED".equals(employee.getEmploymentStatus())) {
            seatUsagePort.assertSeatAvailableInTx(tenantId, 1);
        }
        // Reinstate the exact pre-delete login status (snapshot taken by
        // deleteEmployee); when it was null (never snapshotted) fall back to ACTIVE.
        String previousLoginStatus = employee.getLoginStatusBeforeDelete();
        restoreLogin(tenantId, employee.getId(),
                previousLoginStatus == null ? LOGIN_ACTIVE : previousLoginStatus);
        employee.setDeletedAt(null);
        employee.setLoginStatusBeforeDelete(null);
        employee.setUpdatedAt(Instant.now());
        Employee saved = employeeRepository.save(employee);
        Employee result = saved != null ? saved : employee;
        eventRepository.save(EmployeeMappingSupport.newEvent(tenantId, result.getId(), "STATUS_CHANGE",
                "Employee record restored from soft delete.", ctx.actorEmail()));
        return toDTO(tenantId, ctx, result);
    }

    @Override
    public PasswordResetResponse resetEmployeePassword(EmployeeActorContext ctx, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (ctx.employeeId() != null && ctx.employeeId().equals(id)) {
            throw new BusinessException("You cannot reset your own password from here.");
        }
        Employee employee = requireEmployee(tenantId, id);
        if ("EXITED".equals(employee.getEmploymentStatus())) {
            throw new BusinessException("This employee has exited. Reinstate them before resetting their password.");
        }
        Optional<TenantUser> loginOpt = findLinkedLogin(tenantId, employee.getId());
        if (loginOpt.isEmpty()) {
            throw new BusinessException("This employee has no login account to reset.");
        }
        TenantUser login = loginOpt.get();
        requireCanActOnRole(ctx.actorRole(), login.getRole());

        String tempPassword = generateTemporaryPassword();
        login.setPasswordHash(passwordHasher.hash(tempPassword));
        login.setMustChangePassword(true);
        // A reset does not un-disable an account that was deliberately disabled.
        // Only a live login keeps authenticating (with the new temp password).
        if (LOGIN_ACTIVE.equals(login.getStatus())) {
            login.setStatus(LOGIN_ACTIVE);
        }
        login.setFailedLoginCount(0);
        login.setLockedUntil(null);
        login.setUpdatedAt(LocalDateTime.now());
        tenantUserRepository.save(login);
        revokeTenantSessions(tenantId, login.getId());

        eventRepository.save(EmployeeMappingSupport.newEvent(tenantId, employee.getId(), "PASSWORD_RESET",
                "Temporary password issued; existing sessions revoked.", ctx.actorEmail()));
        return new PasswordResetResponse(tempPassword);
    }

    /**
     * 14-char random temporary password (A-Z minus look-alikes, a-z, 2-9).
     * Guarantees at least one letter and one digit so it satisfies the same
     * strength rule the create-login/signup paths enforce.
     */
    private static String generateTemporaryPassword() {
        final String letters = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz";
        final String digits = "23456789";
        char[] out = new char[14];
        for (int i = 0; i < out.length; i++) {
            out[i] = letters.charAt(PASSWORD_RANDOM.nextInt(letters.length()));
        }
        out[0] = letters.charAt(PASSWORD_RANDOM.nextInt(letters.length()));
        out[1] = digits.charAt(PASSWORD_RANDOM.nextInt(digits.length()));
        // Fisher-Yates shuffle so the guaranteed letter/digit positions are not fixed.
        for (int i = out.length - 1; i > 0; i--) {
            int j = PASSWORD_RANDOM.nextInt(i + 1);
            char tmp = out[i];
            out[i] = out[j];
            out[j] = tmp;
        }
        return new String(out);
    }

    /**
     * Exit: disable the linked login (status DISABLED - only ACTIVE may
     * authenticate) and revoke every live tenant session of that login.
     * No linked login is an auth no-op.
     */
    private void disableLoginAndRevokeSessions(String tenantId, String employeeId) {
        Optional<TenantUser> login = findLinkedLogin(tenantId, employeeId);
        if (login.isEmpty()) {
            return;
        }
        TenantUser user = login.get();
        if (!LOGIN_DISABLED.equals(user.getStatus())) {
            user.setStatus(LOGIN_DISABLED);
            user.setUpdatedAt(LocalDateTime.now());
            tenantUserRepository.save(user);
        }
        revokeTenantSessions(tenantId, user.getId());
    }

    /** Reinstate/activate-from-EXITED: re-enable the linked login (ACTIVE). */
    private void enableLogin(String tenantId, String employeeId) {
        restoreLogin(tenantId, employeeId, LOGIN_ACTIVE);
    }

    /** Restore: put the linked login back to {@code status}. Null/blank status is skipped. */
    private void restoreLogin(String tenantId, String employeeId, String status) {
        if (status == null || status.isBlank()) {
            return;
        }
        findLinkedLogin(tenantId, employeeId).ifPresent(user -> {
            if (!status.equals(user.getStatus())) {
                user.setStatus(status);
                user.setUpdatedAt(LocalDateTime.now());
                tenantUserRepository.save(user);
            }
        });
    }

    /**
     * TS {@code canActOnRole} for an employee target: resolves the target's
     * linked login role and applies the rank rule. A target with no login (or
     * a foreign-tenant login) has no role to outrank, so it is allowed — the
     * employees-owned guards (self-change, EXITED) still apply.
     */
    private void requireCanActOn(String tenantId, String employeeId, String actorRole) {
        findLinkedLogin(tenantId, employeeId)
                .ifPresent(target -> requireCanActOnRole(actorRole, target.getRole()));
    }

    /**
     * Rank rule (TS {@code ROLE_RANK} + OWNER protection): an OWNER may act on
     * anything; a non-OWNER may only act on a login of strictly lower rank, and
     * never on an OWNER login.
     */
    private static void requireCanActOnRole(String actorRole, String targetRole) {
        int actorRank = loginRoleRank(actorRole);
        if (actorRank == Integer.MAX_VALUE) {
            return; // OWNER is exempt.
        }
        if (loginRoleRank(targetRole) >= actorRank) {
            throw new BusinessException("FORBIDDEN", 403,
                    "You cannot act on a login with a role equal to or above your own.");
        }
    }

    /** TS {@code ROLE_RANK} (same table as login creation in EmployeeServiceImpl). */
    private static int loginRoleRank(String role) {
        if (role == null) {
            return 0;
        }
        return switch (role) {
            case "OWNER" -> Integer.MAX_VALUE;
            case "HR_ADMIN" -> 6;
            case "PAYROLL_ADMIN" -> 5;
            case "HR_MANAGER" -> 4;
            case "DEPT_MANAGER" -> 3;
            case "TEAM_LEAD", "RECRUITER", "CUSTOM" -> 2;
            case "EMPLOYEE" -> 1;
            default -> 0;
        };
    }

    /**
     * The employee's linked login, restricted to this tenant. The repository
     * lookup is by {@code employeeId} only, so the tenant check is enforced
     * here: a login whose {@code tenantId} differs is never returned.
     */
    private Optional<TenantUser> findLinkedLogin(String tenantId, String employeeId) {
        if (employeeId == null || employeeId.isBlank()) {
            return Optional.empty();
        }
        return tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull(employeeId)
                .filter(user -> tenantId != null && tenantId.equals(user.getTenantId()));
    }

    /** Revoke all live TENANT sessions of one login (the session row also carries tenantId). */
    private void revokeTenantSessions(String tenantId, String userId) {
        List<Session> live = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull(TENANT_SESSION, userId);
        if (live == null || live.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        boolean changed = false;
        for (Session session : live) {
            if (tenantId != null && tenantId.equals(session.getTenantId())) {
                session.setRevokedAt(now);
                changed = true;
            }
        }
        if (changed) {
            sessionRepository.saveAll(live);
        }
    }

    private Employee requireEmployee(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Employee not found.");
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Employee not found."));
    }

    private EmployeeDTO toDTO(String tenantId, EmployeeActorContext ctx, Employee e) {
        Map<String, String> deptNames = new HashMap<>();
        if (e.getDepartmentId() != null) {
            departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(e.getDepartmentId(), tenantId)
                    .ifPresent(d -> deptNames.put(d.getId(), d.getName()));
        }
        Map<String, String> desigTitles = new HashMap<>();
        if (e.getDesignationId() != null) {
            designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(e.getDesignationId(), tenantId)
                    .ifPresent(d -> desigTitles.put(d.getId(), d.getTitle()));
        }
        String managerName = null;
        if (e.getManagerId() != null) {
            managerName = employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(e.getManagerId(), tenantId)
                    .map(EmployeeMappingSupport::fullName).orElse(null);
        }
        return EmployeeMappingSupport.toDTO(e, EmployeeMappingSupport.hasSalaryPermission(ctx),
                e.getDepartmentId() == null ? null : deptNames.get(e.getDepartmentId()),
                e.getDesignationId() == null ? null : desigTitles.get(e.getDesignationId()),
                managerName, null);
    }
}
