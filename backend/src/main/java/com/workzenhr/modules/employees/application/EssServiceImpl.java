package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.EssLeaveBalanceData;
import com.workzenhr.platform.tenant.EssLeavePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Employee self-service workspace (TS ess/route.ts). Strictly self-scoped:
 * the profile is loaded by {@code ctx.employeeId()} only, never a
 * client-supplied id.
 *
 * <p>Only the employees-owned {@code profile} section is filled here.
 * Attendance, leave balances/requests, payslips, announcements and holidays
 * are owned by other modules (attendance/leave/payroll/communications) and
 * are returned as {@code null}/empty lists per the {@link EssResponse}
 * design until shared contracts exist - never fabricated. A session whose
 * employee profile no longer resolves returns {@code profile = null} with
 * empty sections, mirroring the TS deleted-profile branch; a missing
 * {@code ctx.employeeId()} altogether is rejected like TS requireEmployeeId.
 */
@Service
@Transactional(readOnly = true)
public class EssServiceImpl implements EssService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EssLeavePort essLeavePort;

    public EssServiceImpl(EmployeeRepository employeeRepository,
                          DepartmentRepository departmentRepository,
                          DesignationRepository designationRepository) {
        this(employeeRepository, departmentRepository, designationRepository, null);
    }

    @Autowired
    public EssServiceImpl(EmployeeRepository employeeRepository,
                          DepartmentRepository departmentRepository,
                          DesignationRepository designationRepository,
                          EssLeavePort essLeavePort) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.essLeavePort = essLeavePort;
    }

    @Override
    public EssResponse getEss(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            throw new BusinessException("An employee profile is required to load the self-service workspace.");
        }
        Employee employee = employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(ctx.employeeId(), tenantId).orElse(null);
        if (employee == null) {
            return new EssResponse(null, List.of(), List.of(), List.of(), List.of(), List.of(), null);
        }

        String departmentName = employee.getDepartmentId() == null ? null
                : departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(employee.getDepartmentId(), tenantId)
                        .map(Department::getName).orElse(null);
        String designationTitle = employee.getDesignationId() == null ? null
                : designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(employee.getDesignationId(), tenantId)
                        .map(Designation::getTitle).orElse(null);

        EssProfileDTO profile = new EssProfileDTO(
                employee.getId(),
                EmployeeMappingSupport.fullName(employee),
                employee.getEmployeeCode(),
                designationTitle,
                departmentName,
                employee.getJoiningDate());

        // Leave balances via foundation port (Wave BI cross-module wiring).
        // Attendance today, payslips, announcements, holidays stay null/empty
        // until their modules expose shared read contracts (see interface Javadoc).
        List<LeaveBalanceDTO> balances = List.of();
        if (essLeavePort != null && employee != null) {
            balances = essLeavePort.getLeaveBalances(tenantId, ctx.employeeId(), null).stream()
                    .map(b -> new LeaveBalanceDTO(
                            b.leaveTypeId(), b.leaveTypeName(), b.colorKey(), b.year(),
                            b.entitled(),
                            b.used() == null ? java.math.BigDecimal.ZERO : b.used(),
                            b.pending() == null ? java.math.BigDecimal.ZERO : b.pending(),
                            b.carriedForward(), b.available()))
                    .toList();
        }
        return new EssResponse(null, balances, List.of(), List.of(), List.of(), List.of(), profile);
    }
}
