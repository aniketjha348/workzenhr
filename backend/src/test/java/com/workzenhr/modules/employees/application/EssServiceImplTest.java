package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link EssServiceImpl}. */
class EssServiceImplTest {

    private EmployeeRepository employeeRepository;
    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private EssServiceImpl service;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        service = new EssServiceImpl(employeeRepository, departmentRepository, designationRepository);
    }

    @Test
    void workspaceReaderFillsAttendanceRequestsPayslipsAnnouncementsAndHolidays() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "asha@example.com", "EMPLOYEE", "u-1", "emp-1", List.of());
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setDepartmentId("dept-1");
        e.setJoiningDate("2026-01-05");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.empty());
        service.setWorkspaceReader(new EssWorkspaceReader() {
            @Override
            public Optional<AttendanceRow> attendanceOn(String tenantId, String employeeId, String date) {
                return Optional.of(new AttendanceRow("att-1", employeeId, date, "2026-02-02T09:02:00",
                        null, 0, "PRESENT", 2, 0, null, "WEB"));
            }

            @Override
            public List<LeaveRow> recentLeaveRequests(String tenantId, String employeeId, int limit) {
                return List.of(new LeaveRow("lr-1", employeeId, "lt-1", "Casual", "emerald",
                        "2026-02-10", "2026-02-10", new java.math.BigDecimal("1"), "Family",
                        "PENDING", null, null, null, "2026-02-02T10:00:00Z"));
            }

            @Override
            public List<PayslipRow> recentPayslips(String tenantId, String employeeId, int limit) {
                return List.of(new PayslipRow("ps-1", "run-1", "PAID", 1, 2026, employeeId,
                        new java.math.BigDecimal("22"), new java.math.BigDecimal("22"),
                        java.math.BigDecimal.ZERO, new java.math.BigDecimal("50000"),
                        new java.math.BigDecimal("20000"), new java.math.BigDecimal("5000"),
                        java.math.BigDecimal.ZERO, new java.math.BigDecimal("75000"),
                        new java.math.BigDecimal("1800"), new java.math.BigDecimal("15000"),
                        new java.math.BigDecimal("12500"), new java.math.BigDecimal("1200"),
                        java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                        java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                        new java.math.BigDecimal("5000"), java.math.BigDecimal.ZERO,
                        java.math.BigDecimal.ZERO, new java.math.BigDecimal("6800"),
                        new java.math.BigDecimal("68200"), java.math.BigDecimal.ZERO,
                        java.math.BigDecimal.ZERO, "3"));
            }

            @Override
            public List<AnnouncementRow> activeAnnouncements(String tenantId, String departmentId,
                                                            String today, String nowIso, int limit) {
                assertEquals("dept-1", departmentId);
                return List.of(new AnnouncementRow("an-1", "Holiday notice", "Body", "ALL", null,
                        "NORMAL", "hr@acme.test", "2026-02-01T09:00:00Z", null));
            }

            @Override
            public List<HolidayRow> upcomingHolidays(String tenantId, String fromDate, int limit) {
                return List.of(new HolidayRow("h-1", "Holi", "2026-03-04", "PUBLIC"));
            }
        });

        EssResponse response = service.getEss(ctx);

        assertEquals("att-1", response.todayAttendance().id());
        assertEquals("Asha Rao", response.todayAttendance().employeeName());
        assertEquals(1, response.myRequests().size());
        assertEquals("Casual", response.myRequests().get(0).leaveTypeName());
        assertEquals("Asha Rao", response.myRequests().get(0).employeeName());
        assertEquals(1, response.payslips().size());
        assertEquals("PAID", response.payslips().get(0).runStatus());
        assertEquals(1, response.announcements().size());
        assertEquals(1, response.holidays().size());
        assertEquals("Holi", response.holidays().get(0).name());
    }

    @Test
    void fillsOnlyEmployeesOwnedProfileSection() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "asha@example.com", "EMPLOYEE", "u-1", "emp-1", List.of());
        Employee e = new Employee();
        e.setId("emp-1");
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-0001");
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setDepartmentId("dept-1");
        e.setDesignationId("desig-1");
        e.setJoiningDate("2026-01-05");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(e));

        Department dept = new Department();
        dept.setId("dept-1");
        dept.setName("Engineering");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.of(dept));
        Designation desig = new Designation();
        desig.setId("desig-1");
        desig.setTitle("SDE");
        when(designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("desig-1"), eq("tenant-1")))
                .thenReturn(Optional.of(desig));

        EssResponse response = service.getEss(ctx);

        assertEquals("emp-1", response.profile().employeeId());
        assertEquals("Asha Rao", response.profile().name());
        assertEquals("Engineering", response.profile().department());
        assertEquals("SDE", response.profile().designation());
        assertEquals("2026-01-05", response.profile().joiningDate());
        // Other-module sections stay null/empty per DTO design (never fabricated).
        assertNull(response.todayAttendance());
        assertTrue(response.balances().isEmpty());
        assertTrue(response.myRequests().isEmpty());
        assertTrue(response.payslips().isEmpty());
        assertTrue(response.announcements().isEmpty());
        assertTrue(response.holidays().isEmpty());
    }

    @Test
    void missingEmployeeIdInContextRejected() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "x@example.com", "EMPLOYEE", "u-1", null, List.of());
        assertThrows(BusinessException.class, () -> service.getEss(ctx));
    }

    @Test
    void unresolvedProfileReturnsNullProfileNotFabricatedSections() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "asha@example.com", "EMPLOYEE", "u-1", "gone", List.of());
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("gone"), eq("tenant-1")))
                .thenReturn(Optional.empty());

        EssResponse response = service.getEss(ctx);

        assertNull(response.profile());
        assertNull(response.todayAttendance());
        assertTrue(response.balances().isEmpty());
    }

    // ---------------------------------------------------------------- MSS team pulse

    @Test
    void teamPulseListsDirectReportsWithAttendanceLeaveAndPendingCounts() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "mgr@example.com", "MANAGER", "u-1", "mgr-emp",
                List.of("attendance:read_all"));
        Employee manager = employee("mgr-emp", "Mia", "Manager", "EMP-0001");
        Employee priya = employee("emp-2", "Priya", "Patel", "EMP-0002");
        Employee rahul = employee("emp-3", "Rahul", "Shah", "EMP-0003");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("mgr-emp"), eq("tenant-1")))
                .thenReturn(Optional.of(manager));
        when(employeeRepository.findByTenantIdAndManagerIdAndDeletedAtIsNull("tenant-1", "mgr-emp"))
                .thenReturn(List.of(priya, rahul));
        service.setWorkspaceReader(new EssWorkspaceReader() {
            @Override
            public Optional<AttendanceRow> attendanceOn(String tenantId, String employeeId, String date) {
                return Optional.empty();
            }

            @Override
            public List<LeaveRow> recentLeaveRequests(String tenantId, String employeeId, int limit) {
                return List.of();
            }

            @Override
            public List<PayslipRow> recentPayslips(String tenantId, String employeeId, int limit) {
                return List.of();
            }

            @Override
            public List<AnnouncementRow> activeAnnouncements(String tenantId, String departmentId,
                                                            String today, String nowIso, int limit) {
                return List.of();
            }

            @Override
            public List<HolidayRow> upcomingHolidays(String tenantId, String fromDate, int limit) {
                return List.of();
            }

            @Override
            public List<TeamMemberRow> teamMembers(String tenantId, String managerEmployeeId, String today) {
                assertEquals("mgr-emp", managerEmployeeId);
                return List.of(
                        new TeamMemberRow("emp-2", "Priya Patel", "EMP-0002", "SDE", "Engineering",
                                "ACTIVE", "PRESENT", null, 2),
                        new TeamMemberRow("emp-3", "Rahul Shah", "EMP-0003", "QA", "Engineering",
                                "ACTIVE", "ABSENT", "Casual Leave", 0));
            }
        });

        EssTeamResponse response = service.getTeam(ctx);

        assertTrue(response.attendanceVisible());
        assertEquals(2, response.members().size());
        assertEquals(1, response.present());
        assertEquals(1, response.absent());
        assertEquals(1, response.onLeave());
        assertEquals(2, response.pendingRequests());
        assertEquals("Casual Leave", response.members().get(1).onLeaveTypeName());
    }

    @Test
    void teamPulseHidesAttendanceWithoutTheReadAllPermissionAndFallsBackToRoster() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "mgr@example.com", "MANAGER", "u-1", "mgr-emp", List.of());
        Employee manager = employee("mgr-emp", "Mia", "Manager", "EMP-0001");
        Employee priya = employee("emp-2", "Priya", "Patel", "EMP-0002");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("mgr-emp"), eq("tenant-1")))
                .thenReturn(Optional.of(manager));
        when(employeeRepository.findByTenantIdAndManagerIdAndDeletedAtIsNull("tenant-1", "mgr-emp"))
                .thenReturn(List.of(priya));
        service.setWorkspaceReader(new EssWorkspaceReader() {
            @Override
            public Optional<AttendanceRow> attendanceOn(String tenantId, String employeeId, String date) {
                return Optional.empty();
            }

            @Override
            public List<LeaveRow> recentLeaveRequests(String tenantId, String employeeId, int limit) {
                return List.of();
            }

            @Override
            public List<PayslipRow> recentPayslips(String tenantId, String employeeId, int limit) {
                return List.of();
            }

            @Override
            public List<AnnouncementRow> activeAnnouncements(String tenantId, String departmentId,
                                                            String today, String nowIso, int limit) {
                return List.of();
            }

            @Override
            public List<HolidayRow> upcomingHolidays(String tenantId, String fromDate, int limit) {
                return List.of();
            }

            @Override
            public List<TeamMemberRow> teamMembers(String tenantId, String managerEmployeeId, String today) {
                return List.of(new TeamMemberRow("emp-2", "Priya Patel", "EMP-0002", "SDE",
                        "Engineering", "ACTIVE", "PRESENT", null, 1));
            }
        });

        EssTeamResponse response = service.getTeam(ctx);

        assertEquals(1, response.members().size());
        assertEquals("Priya Patel", response.members().get(0).name());
        assertNull(response.members().get(0).attendanceStatus());
        assertEquals(0, response.present());
        assertEquals(1, response.pendingRequests());
    }

    @Test
    void teamPulseIsEmptyForANonManager() {
        EmployeeActorContext ctx = new EmployeeActorContext(
                "tenant-1", "asha@example.com", "EMPLOYEE", "u-1", "emp-1", List.of());
        Employee employee = employee("emp-1", "Asha", "Rao", "EMP-0001");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(employeeRepository.findByTenantIdAndManagerIdAndDeletedAtIsNull("tenant-1", "emp-1"))
                .thenReturn(List.of());

        EssTeamResponse response = service.getTeam(ctx);

        assertTrue(response.members().isEmpty());
        assertEquals(0, response.pendingRequests());
    }

    private static Employee employee(String id, String first, String last, String code) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setTenantId("tenant-1");
        employee.setFirstName(first);
        employee.setLastName(last);
        employee.setEmployeeCode(code);
        employee.setEmploymentStatus("ACTIVE");
        return employee;
    }
}
