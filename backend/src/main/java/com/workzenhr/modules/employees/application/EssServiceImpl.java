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
    /** Optional cross-module ESS reader (SQL projections): attendance, leave requests, payslips, announcements, holidays. */
    private EssWorkspaceReader workspaceReader;

    @Autowired(required = false)
    public void setWorkspaceReader(EssWorkspaceReader workspaceReader) {
        this.workspaceReader = workspaceReader;
    }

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
                employee.getJoiningDate(),
                employee.getPhone(),
                employee.getDateOfBirth(),
                employee.getGender(),
                employee.getAddress(),
                employee.getCity(),
                employee.getState(),
                employee.getPincode(),
                employee.getEmergencyContactName(),
                employee.getEmergencyContactPhone());

        // Leave balances via foundation port (Wave BI cross-module wiring).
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

        // Cross-module workspace sections (attendance today, my requests,
        // payslips, announcements, holidays): tenant + employee scoped reads
        // through the workspace reader; empty only when the reader is absent
        // or the tenant has no rows.
        String today = java.time.LocalDate.now(businessZone(tenantId)).toString();
        String employeeName = profile == null ? null : profile.name();
        String employeeCode = profile == null ? null : profile.employeeCode();
        EssAttendanceDTO todayAttendance = null;
        List<EssLeaveRequestDTO> myRequests = List.of();
        List<EssPayslipDTO> payslips = List.of();
        List<EssAnnouncementDTO> announcements = List.of();
        List<EssHolidayDTO> holidays = List.of();
        if (workspaceReader != null) {
            String departmentId = employee.getDepartmentId();
            try {
                todayAttendance = workspaceReader
                        .attendanceOn(tenantId, ctx.employeeId(), today)
                        .map(a -> new EssAttendanceDTO(a.id(), a.employeeId(), employeeName, employeeCode,
                                a.date(), a.checkIn(), a.checkOut(), a.workedMinutes(), a.status(),
                                a.lateMinutes(), a.overtimeMinutes(), a.correctionStatus(), a.source()))
                        .orElse(null);
            } catch (RuntimeException ignored) {
                // Section degrades to empty; the workspace still loads.
            }
            try {
                myRequests = workspaceReader.recentLeaveRequests(tenantId, ctx.employeeId(), 5).stream()
                        .map(r -> new EssLeaveRequestDTO(r.id(), r.employeeId(), employeeName, employeeCode,
                                r.leaveTypeId(), r.leaveTypeName(), r.colorKey(), r.startDate(), r.endDate(),
                                r.days(), r.reason(), r.status(), r.reviewerEmail(), r.reviewNote(),
                                r.reviewedAt(), r.createdAt()))
                        .toList();
            } catch (RuntimeException ignored) {
                // Section degrades to empty.
            }
            try {
                payslips = workspaceReader.recentPayslips(tenantId, ctx.employeeId(), 6).stream()
                        .map(p -> new EssPayslipDTO(p.id(), p.payrollRunId(), p.runStatus(),
                                p.periodMonth(), p.periodYear(), p.employeeId(), employeeName, employeeCode,
                                p.workingDays(), p.paidDays(), p.lopDays(), p.basic(), p.hra(),
                                p.allowances(), p.variablePay(), p.gross(), p.pfEmployee(), p.pfWages(),
                                p.epsWages(), p.employerPf(), p.esiEmployee(), p.esiWages(),
                                p.employerEsi(), p.edli(), p.tds(), p.professionalTax(),
                                p.otherDeductions(), p.totalDeductions(), p.net(),
                                p.gratuityProvision(), p.statutoryBonus(), p.ruleVersion()))
                        .toList();
            } catch (RuntimeException ignored) {
                // Section degrades to empty.
            }
            try {
                announcements = workspaceReader
                        .activeAnnouncements(tenantId, departmentId, today,
                                java.time.Instant.now().toString(), 5)
                        .stream()
                        .map(a -> new EssAnnouncementDTO(a.id(), a.title(), a.body(), a.audience(),
                                a.departmentId(), a.priority(), a.publishedBy(), a.publishedAt(),
                                a.expiresAt()))
                        .toList();
            } catch (RuntimeException ignored) {
                // Section degrades to empty.
            }
            try {
                holidays = workspaceReader.upcomingHolidays(tenantId, today, 5).stream()
                        .map(h -> new EssHolidayDTO(h.id(), h.name(), h.date(), h.type()))
                        .toList();
            } catch (RuntimeException ignored) {
                // Section degrades to empty.
            }
        }
        return new EssResponse(todayAttendance, balances, myRequests, payslips, announcements, holidays, profile);
    }

    @Override
    public EssTeamResponse getTeam(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            throw new BusinessException("An employee profile is required to load the team pulse.");
        }
        Employee manager = employeeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(ctx.employeeId(), tenantId).orElse(null);
        if (manager == null) {
            return EssTeamResponse.empty();
        }
        List<Employee> reports = employeeRepository
                .findByTenantIdAndManagerIdAndDeletedAtIsNull(tenantId, manager.getId());
        if (reports == null || reports.isEmpty()) {
            return EssTeamResponse.empty();
        }
        String today = java.time.LocalDate.now(businessZone(tenantId)).toString();
        java.util.Map<String, EssWorkspaceReader.TeamMemberRow> rowsById = new java.util.LinkedHashMap<>();
        if (workspaceReader != null) {
            try {
                for (EssWorkspaceReader.TeamMemberRow row : workspaceReader.teamMembers(tenantId, manager.getId(), today)) {
                    if (row != null && row.employeeId() != null) {
                        rowsById.put(row.employeeId(), row);
                    }
                }
            } catch (RuntimeException ignored) {
                // Roster still renders from the employee rows; the pulse degrades.
            }
        }
        boolean attendanceVisible = ctx.hasPermission("attendance:read_all");
        List<EssTeamMemberDTO> members = new java.util.ArrayList<>();
        int present = 0;
        int absent = 0;
        int onLeave = 0;
        int pendingRequests = 0;
        for (Employee report : reports) {
            EssWorkspaceReader.TeamMemberRow row = rowsById.get(report.getId());
            String attendanceStatus = row == null || !attendanceVisible ? null : row.attendanceStatus();
            String onLeaveType = row == null ? null : row.onLeaveTypeName();
            int pending = row == null ? 0 : row.pendingLeaveCount();
            if (attendanceStatus != null) {
                if ("ABSENT".equals(attendanceStatus)) {
                    absent++;
                } else {
                    present++;
                }
            }
            if (onLeaveType != null && !onLeaveType.isBlank()) {
                onLeave++;
            }
            pendingRequests += pending;
            members.add(new EssTeamMemberDTO(
                    report.getId(),
                    row == null ? EmployeeMappingSupport.fullName(report) : row.name(),
                    row == null ? report.getEmployeeCode() : row.employeeCode(),
                    row == null ? null : row.designationTitle(),
                    row == null ? null : row.departmentName(),
                    row == null ? report.getEmploymentStatus() : row.employmentStatus(),
                    attendanceStatus,
                    onLeaveType,
                    pending));
        }
        return new EssTeamResponse(members, attendanceVisible, present, absent, onLeave, pendingRequests);
    }

    /** Tenant business zone from the request tenant context; Asia/Kolkata fallback. */
    private static java.time.ZoneId businessZone(String tenantId) {
        try {
            java.util.Optional<com.workzenhr.platform.tenant.TenantContext> bound =
                    com.workzenhr.platform.tenant.TenantContextHolder.get();
            if (bound.isPresent() && bound.get().timezone() != null) {
                return bound.get().timezone();
            }
        } catch (RuntimeException ignored) {
            // fall through to the tenant default
        }
        return java.time.ZoneId.of("Asia/Kolkata");
    }
}
