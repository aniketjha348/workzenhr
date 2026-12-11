package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login provisioning for existing employees (Wave BK open item
 * "converted-employee login provisioning"): employees created without
 * {@code createLogin} (imports, candidate hires, preboarding conversions)
 * gain a TenantUser login here, in one transaction, without editing
 * {@link EmployeeServiceImpl}.
 *
 * <p>Guards mirror the employee-create login path in
 * {@code EmployeeServiceImpl#createInternal} exactly, reusing the extracted
 * {@link EmployeeLoginRules} helper (password strength, role resolution and
 * rank, TenantUser build — no duplication):
 * <ol>
 *   <li>tenant comes only from the actor context;</li>
 *   <li>the employee must exist live in that tenant (else the stable
 *       {@code NOT_FOUND} 404 — a foreign-tenant id never resolves);</li>
 *   <li>the employee must not already have a live login (stable
 *       {@code CONFLICT} 409, keyed on the globally-unique
 *       {@code TenantUser.employeeId});</li>
 *   <li>an email is required (same message as create), then password
 *       strength, role resolution/default and the rank guard run through
 *       {@code EmployeeLoginRules} (their message-only 400s are the create
 *       path's contract, kept verbatim);</li>
 *   <li>a live login with the same email in this tenant is a 409 (same
 *       message as create, stable code here).</li>
 * </ol>
 * The created row is ACTIVE with the password BCrypt-hashed by
 * {@link EmployeeLoginRules#newTenantUser}; the response carries no
 * password material.
 */
@Service
@Transactional
public class EmployeeLoginProvisioningService {

    private final EmployeeRepository employeeRepository;
    private final TenantUserRepository tenantUserRepository;
    private final PasswordHasher passwordHasher;

    public EmployeeLoginProvisioningService(EmployeeRepository employeeRepository,
                                            TenantUserRepository tenantUserRepository,
                                            PasswordHasher passwordHasher) {
        this.employeeRepository = employeeRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.passwordHasher = passwordHasher;
    }

    public EmployeeLoginProvisionResponse provisionLogin(EmployeeActorContext ctx, String employeeId,
                                                         EmployeeLoginProvisionRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Login details are required.");
        }
        if (tenantUserRepository == null || passwordHasher == null) {
            throw new BusinessException("Login creation is not available in this deployment.");
        }
        Employee employee = requireEmployeeInTenant(tenantId, employeeId);

        // Already-provisioned guard: employeeId is unique on tenant_user, and
        // findByEmployeeIdAndDeletedAtIsNull reads live rows only, so a
        // soft-deleted login does not block re-provisioning.
        if (tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull(employee.getId()).isPresent()) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "An employee login already exists for this employee.");
        }

        String email = EmployeeMappingSupport.normalizeEmail(employee.getEmail());
        if (email == null) {
            throw new BusinessException("An email address is required to create a login.");
        }
        EmployeeLoginRules.requireLoginPassword(request.password());
        String role = EmployeeLoginRules.resolveLoginRole(request.role());
        // TS canActOnRole: provision logins only for roles strictly below the
        // actor's (OWNER exempt) — same guard/message as employee create.
        EmployeeLoginRules.requireCanCreateLoginForRole(ctx, role);
        if (tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(tenantId, email).isPresent()) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A login with this email already exists in this workspace.");
        }

        TenantUser created = EmployeeLoginRules.newTenantUser(
                passwordHasher, tenantId, email, role, request.password(), employee.getId());
        TenantUser saved = tenantUserRepository.save(created);
        TenantUser result = saved != null ? saved : created;
        return new EmployeeLoginProvisionResponse(result.getId(), employee.getId(), email, role, result.getStatus());
    }

    private Employee requireEmployeeInTenant(String tenantId, String employeeId) {
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Employee not found.");
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Employee not found."));
    }
}
