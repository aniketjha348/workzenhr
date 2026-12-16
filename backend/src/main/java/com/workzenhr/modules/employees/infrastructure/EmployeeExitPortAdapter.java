package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.platform.tenant.EmployeeExitPort;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Employees-owned adapter for {@link EmployeeExitPort}: the exit lifecycle's
 * employee-side effects (status transitions, employee events, session
 * revocation) stay inside the module that owns {@code employee}, while the
 * lifecycle module keeps the exit rules. Every read is tenant-scoped and
 * ignores soft-deleted rows.
 */
@Component
@Transactional
public class EmployeeExitPortAdapter implements EmployeeExitPort {

    private static final String TENANT_SESSION = "TENANT";

    private final EmployeeRepository employeeRepository;
    private final EmployeeEventRepository eventRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final TenantUserRepository tenantUserRepository;
    private final SessionRepository sessionRepository;

    public EmployeeExitPortAdapter(EmployeeRepository employeeRepository,
                                   EmployeeEventRepository eventRepository,
                                   DepartmentRepository departmentRepository,
                                   DesignationRepository designationRepository,
                                   TenantUserRepository tenantUserRepository,
                                   SessionRepository sessionRepository) {
        this.employeeRepository = employeeRepository;
        this.eventRepository = eventRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.sessionRepository = sessionRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ExitEmployeeFacts> findEmployee(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(this::toFacts);
    }

    @Override
    public boolean markNoticePeriod(String tenantId, String employeeId, String lastWorkingDate) {
        Optional<Employee> found = live(tenantId, employeeId);
        if (found.isEmpty()) {
            return false;
        }
        Employee employee = found.get();
        employee.setEmploymentStatus("NOTICE_PERIOD");
        employee.setExitDate(lastWorkingDate);
        employee.setUpdatedAt(Instant.now());
        employeeRepository.save(employee);
        return true;
    }

    @Override
    public boolean restoreAfterCancel(String tenantId, String employeeId, String status) {
        Optional<Employee> found = live(tenantId, employeeId);
        if (found.isEmpty()) {
            return false;
        }
        Employee employee = found.get();
        employee.setEmploymentStatus(status == null || status.isBlank() ? "ACTIVE" : status);
        employee.setExitDate(null);
        employee.setUpdatedAt(Instant.now());
        employeeRepository.save(employee);
        return true;
    }

    @Override
    public boolean markExited(String tenantId, String employeeId, String lastWorkingDate) {
        Optional<Employee> found = live(tenantId, employeeId);
        if (found.isEmpty()) {
            return false;
        }
        Employee employee = found.get();
        employee.setEmploymentStatus("EXITED");
        employee.setExitDate(lastWorkingDate);
        employee.setUpdatedAt(Instant.now());
        employeeRepository.save(employee);
        // Same rule as the employee exit flow: the linked login must not keep
        // a live session after the employment ends.
        findLinkedLogin(tenantId, employeeId).ifPresent(login -> {
            login.setStatus("DISABLED");
            login.setUpdatedAt(LocalDateTime.now());
            tenantUserRepository.save(login);
            revokeTenantSessions(tenantId, login.getId());
        });
        return true;
    }

    @Override
    public void appendEvent(String tenantId, String employeeId, String type, String detail, String actorEmail) {
        if (tenantId == null || employeeId == null) {
            return;
        }
        EmployeeEvent event = new EmployeeEvent();
        event.setTenantId(tenantId);
        event.setEmployeeId(employeeId);
        event.setType(type);
        event.setDetail(detail);
        event.setActorEmail(actorEmail);
        event.setCreatedAt(Instant.now());
        eventRepository.save(event);
    }

    private Optional<Employee> live(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId);
    }

    private Optional<TenantUser> findLinkedLogin(String tenantId, String employeeId) {
        return tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull(employeeId)
                .filter(user -> tenantId != null && tenantId.equals(user.getTenantId()));
    }

    private void revokeTenantSessions(String tenantId, String userId) {
        List<Session> live = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull(TENANT_SESSION, userId);
        if (live == null || live.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        boolean changed = false;
        for (Session session : live) {
            if (session != null && (tenantId == null || tenantId.equals(session.getTenantId()))) {
                session.setRevokedAt(now);
                changed = true;
            }
        }
        if (changed) {
            sessionRepository.saveAll(live);
        }
    }

    private ExitEmployeeFacts toFacts(Employee employee) {
        String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
        String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
        String name = (first + " " + last).trim();
        String departmentName = null;
        if (employee.getDepartmentId() != null) {
            departmentName = departmentRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(employee.getDepartmentId(), employee.getTenantId())
                    .map(Department::getName)
                    .orElse(null);
        }
        String designationTitle = null;
        if (employee.getDesignationId() != null) {
            designationTitle = designationRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(employee.getDesignationId(), employee.getTenantId())
                    .map(Designation::getTitle)
                    .orElse(null);
        }
        return new ExitEmployeeFacts(
                employee.getId(), name, employee.getEmployeeCode(), employee.getEmploymentStatus(),
                employee.getProbationMonths(), employee.getConfirmedAt(), employee.getSalaryMonthly(),
                designationTitle, departmentName, employee.getJoiningDate());
    }
}
