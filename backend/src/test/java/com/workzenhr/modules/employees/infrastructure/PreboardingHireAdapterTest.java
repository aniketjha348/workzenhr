package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.platform.tenant.PreboardingHirePort;
import com.workzenhr.platform.tenant.TenantSeatUsagePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * PreboardingHirePort adapter: mirrors {@code CandidateHireAdapter} semantics
 * (there is no dedicated CandidateHireAdapterTest; style follows
 * {@code EmployeeExitPortAdapterTest}).
 */
class PreboardingHireAdapterTest {

    private EmployeeRepository employeeRepository;
    private EmployeeEventRepository eventRepository;
    private TenantSeatUsagePort seatUsagePort;
    private PreboardingHireAdapter adapter;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        eventRepository = mock(EmployeeEventRepository.class);
        seatUsagePort = mock(TenantSeatUsagePort.class);
        adapter = new PreboardingHireAdapter(employeeRepository, eventRepository, seatUsagePort);
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> {
            Employee e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId("emp-new");
            }
            return e;
        });
        when(eventRepository.save(any(EmployeeEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(employeeRepository.findAllEmployeeCodesByTenantId("tenant-1"))
                .thenReturn(List.of("EMP-0001", "EMP-0007", "EMP-XYZ"));
    }

    private static PreboardingHirePort.PreboardingHireNotice fullNotice() {
        return new PreboardingHirePort.PreboardingHireNotice(
                " tenant-1 ", "cand-ref-9", " Asha ", " Rao ", " Asha.Rao@Example.COM ", " 98765 43210 ",
                "1995-04-12", "FEMALE", "12 MG Road", "Bengaluru", "Karnataka", "India", "560001",
                "Meena Rao", "9812345678", "dept-1", "desig-1", "emp-mgr-1", "loc-1",
                "FULL_TIME", "2026-08-03", new BigDecimal("75000.00"), "HDFC Bank",
                "50100234567890", "sbin0123456", "abcde1234f", "123456789012", "ESI-42", "PF-77");
    }

    private static PreboardingHirePort.PreboardingHireNotice minimalNotice() {
        return new PreboardingHirePort.PreboardingHireNotice(
                "tenant-1", null, "Asha", " ", "asha@example.com", null,
                null, null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null,
                null, null, null, null, null, null);
    }

    @Test
    void hireMapsEveryFieldSequencesCodeAndAssertsSeat() {
        Optional<String> result = adapter.hireFromPreboarding(fullNotice());

        assertEquals(Optional.of("emp-new"), result);
        verify(seatUsagePort).assertSeatAvailableInTx("tenant-1", 1);

        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).save(captor.capture());
        Employee e = captor.getValue();
        assertEquals("tenant-1", e.getTenantId());
        assertEquals("EMP-0008", e.getEmployeeCode());
        assertEquals("Asha", e.getFirstName());
        assertEquals("Rao", e.getLastName());
        assertEquals("asha.rao@example.com", e.getEmail());
        assertEquals("98765 43210", e.getPhone());
        assertEquals("1995-04-12", e.getDateOfBirth());
        assertEquals("FEMALE", e.getGender());
        assertEquals("12 MG Road", e.getAddress());
        assertEquals("Bengaluru", e.getCity());
        assertEquals("Karnataka", e.getState());
        assertEquals("India", e.getCountry());
        assertEquals("560001", e.getPincode());
        assertEquals("Meena Rao", e.getEmergencyContactName());
        assertEquals("9812345678", e.getEmergencyContactPhone());
        assertEquals("dept-1", e.getDepartmentId());
        assertEquals("desig-1", e.getDesignationId());
        assertEquals("emp-mgr-1", e.getManagerId());
        assertEquals("loc-1", e.getLocationId());
        assertEquals("FULL_TIME", e.getEmploymentType());
        assertEquals("ACTIVE", e.getEmploymentStatus());
        assertEquals("2026-08-03", e.getJoiningDate());
        assertEquals(new BigDecimal("75000.00"), e.getSalaryMonthly());
        assertEquals("HDFC Bank", e.getBankName());
        assertEquals("50100234567890", e.getBankAccountNumber());
        assertEquals("7890", e.getBankAccountLast4());
        assertEquals("SBIN0123456", e.getIfscCode());
        assertEquals("ABCDE1234F", e.getPan());
        assertEquals("234F", e.getPanLast4());
        assertEquals("123456789012", e.getUan());
        assertEquals("ESI-42", e.getEsiNumber());
        assertEquals("PF-77", e.getPfNumber());
        assertNull(e.getPreviousEmploymentId());
        assertEquals(Boolean.TRUE, e.getEpsEligible());
        assertEquals(Boolean.FALSE, e.getPfExempt());
        assertTrue(e.getCreatedAt() != null);
        assertEquals(e.getCreatedAt(), e.getUpdatedAt());

        ArgumentCaptor<EmployeeEvent> event = ArgumentCaptor.forClass(EmployeeEvent.class);
        verify(eventRepository).save(event.capture());
        assertEquals("tenant-1", event.getValue().getTenantId());
        assertEquals("emp-new", event.getValue().getEmployeeId());
        assertEquals("HIRED", event.getValue().getType());
        assertEquals("Converted from verified preboarding record cand-ref-9.",
                event.getValue().getDetail());
    }

    @Test
    void hireDefaultsBlankOptionalFieldsAndWorksWithoutSeatPort() {
        PreboardingHireAdapter noSeatPort = new PreboardingHireAdapter(employeeRepository, eventRepository);

        Optional<String> result = noSeatPort.hireFromPreboarding(minimalNotice());

        assertEquals(Optional.of("emp-new"), result);
        ArgumentCaptor<Employee> captor = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).save(captor.capture());
        Employee e = captor.getValue();
        assertEquals("-", e.getLastName());
        assertEquals("India", e.getCountry());
        assertEquals("FULL_TIME", e.getEmploymentType());
        assertEquals(LocalDate.now().toString(), e.getJoiningDate());
        assertNull(e.getPhone());
        assertNull(e.getSalaryMonthly());
        assertNull(e.getBankAccountNumber());
        assertNull(e.getBankAccountLast4());
        assertNull(e.getPan());
        assertNull(e.getPanLast4());
        assertNull(e.getDepartmentId());
        assertNull(e.getManagerId());
    }

    @Test
    void seatLimitPropagatesAndNothingIsSaved() {
        doThrow(new BusinessException("SEAT_LIMIT", 403, "Seat limit reached."))
                .when(seatUsagePort).assertSeatAvailableInTx(eq("tenant-1"), eq(1));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> adapter.hireFromPreboarding(fullNotice()));

        assertEquals("SEAT_LIMIT", ex.errorCode());
        assertEquals(403, ex.status());
        verify(employeeRepository, never()).save(any());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void nullNoticeDeclinesWithoutTouchingRepositoriesOrSeatPort() {
        assertTrue(adapter.hireFromPreboarding(null).isEmpty());
        verifyNoInteractions(seatUsagePort);
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void blankTenantOrFirstNameDeclines() {
        PreboardingHirePort.PreboardingHireNotice blankTenant = new PreboardingHirePort.PreboardingHireNotice(
                " ", "ref", "Asha", "Rao", "asha@example.com", null,
                null, null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null,
                null, null, null, null, null, null);
        PreboardingHirePort.PreboardingHireNotice blankFirst = new PreboardingHirePort.PreboardingHireNotice(
                "tenant-1", "ref", "  ", "Rao", "asha@example.com", null,
                null, null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null,
                null, null, null, null, null, null);

        assertTrue(adapter.hireFromPreboarding(blankTenant).isEmpty());
        assertTrue(adapter.hireFromPreboarding(blankFirst).isEmpty());
        verify(employeeRepository, never()).save(any());
        verifyNoInteractions(seatUsagePort);
    }

    @Test
    void invalidEmailDeclines() {
        PreboardingHirePort.PreboardingHireNotice badEmail = new PreboardingHirePort.PreboardingHireNotice(
                "tenant-1", "ref", "Asha", "Rao", "not-an-email", null,
                null, null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null,
                null, null, null, null, null, null);

        assertTrue(adapter.hireFromPreboarding(badEmail).isEmpty());
        verify(employeeRepository, never()).save(any());
        verifyNoInteractions(seatUsagePort);
    }

    @Test
    void duplicateLiveEmailDeclinesBeforeSeatCheck() {
        when(employeeRepository.existsByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(
                "tenant-1", "asha.rao@example.com")).thenReturn(true);

        assertTrue(adapter.hireFromPreboarding(fullNotice()).isEmpty());
        verify(employeeRepository, never()).save(any());
        verifyNoInteractions(seatUsagePort);
    }

    @Test
    void saveWithoutIdDeclinesAndWritesNoEvent() {
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        assertTrue(adapter.hireFromPreboarding(fullNotice()).isEmpty());
        verify(eventRepository, never()).save(any());
    }
}
