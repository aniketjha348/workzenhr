package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.platform.tenant.PreboardingHirePort;
import com.workzenhr.platform.tenant.TenantSeatUsagePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Employees-owned adapter for {@link PreboardingHirePort}: turns a VERIFIED
 * preboarding submission (lifecycle-owned) into an {@code Employee} row (and
 * the HIRED history event), mirroring {@link CandidateHireAdapter} line for
 * line where the notices overlap.
 *
 * <p>Created through the repository directly rather than
 * {@code EmployeeServiceImpl#createEmployee} because that path requires an
 * {@code EmployeeActorContext} (with permissions) that the lifecycle
 * preboarding flow does not have; the field rules mirror the employee create
 * service: tenant-scoped code from {@code EMP-<n>} (max+1 over all tenant
 * codes, including soft-deleted ones, zero-padded to four digits),
 * lower-cased email, ACTIVE status, country from the notice (default
 * "India"), joiningDate from the notice (default today, server time).</p>
 *
 * <p>Sensitive fields (salary, bank account, PAN, UAN, ESI, PF, emergency
 * contacts) are copied verbatim (trimmed; PAN/IFSC upper-cased, last-4
 * columns derived) with no salary-permission gate: the port carries no actor
 * by design, and the caller ({@code PreboardingServiceImpl.convert}, gated by
 * {@code lifecycle:manage}) only converts HR-verified records with no OPEN
 * field reviews. This is the port contract ("map the sensitive fields ...
 * including their last-4 display columns"); downstream reads stay gated
 * behind {@code employees:read_salary} in the employee DTO mapping exactly as
 * for service-created employees. {@link CandidateHireAdapter} has no
 * sensitive fields to copy, so there is no contrary precedent.</p>
 *
 * <p>No login is created: neither the notice nor the preboarding record
 * carries a create-login flag, password or role, and
 * {@link CandidateHireAdapter} likewise creates the employee only. Inventing
 * a temporary password here would bypass the role-hierarchy and password
 * rules of the employee create path; provisioning a login for a converted
 * employee is a follow-up.</p>
 *
 * <p>Failures are reported as {@link Optional#empty()} rather than thrown:
 * blank tenant/first name, invalid email or a duplicate live email are
 * submissions this adapter cannot accept, and the lifecycle service turns
 * that into an honest 503 without changing the record status. The seat check
 * is the one exception, following {@link CandidateHireAdapter} and the
 * employee create path: a {@code SEAT_LIMIT} {@code BusinessException} from
 * the billing adapter propagates so the caller sees the real 403. The adapter
 * runs inside the caller's transaction, so any persisted rows roll back
 * together with a failed conversion.</p>
 */
@Component
@Transactional
public class PreboardingHireAdapter implements PreboardingHirePort {

    private static final Pattern EMAIL_RE = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern CODE_RE = Pattern.compile("^EMP-(\\d+)$");

    private final EmployeeRepository employeeRepository;
    private final EmployeeEventRepository eventRepository;
    private final TenantSeatUsagePort seatUsagePort;

    public PreboardingHireAdapter(EmployeeRepository employeeRepository,
                                  EmployeeEventRepository eventRepository) {
        this(employeeRepository, eventRepository, null);
    }

    /** Spring construction: seat checks run when the billing adapter is present. */
    @Autowired
    public PreboardingHireAdapter(EmployeeRepository employeeRepository,
                                  EmployeeEventRepository eventRepository,
                                  TenantSeatUsagePort seatUsagePort) {
        this.employeeRepository = employeeRepository;
        this.eventRepository = eventRepository;
        this.seatUsagePort = seatUsagePort;
    }

    @Override
    public Optional<String> hireFromPreboarding(PreboardingHireNotice notice) {
        if (notice == null || isBlank(notice.tenantId()) || isBlank(notice.firstName())) {
            return Optional.empty();
        }
        String tenantId = notice.tenantId().trim();
        String firstName = notice.firstName().trim();
        String lastName = isBlank(notice.lastName()) ? "-" : notice.lastName().trim();
        String email = normalizeEmail(notice.email());
        if (email != null && !EMAIL_RE.matcher(email).matches()) {
            return Optional.empty();
        }
        if (email != null && employeeRepository.existsByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(tenantId, email)) {
            return Optional.empty();
        }
        String employeeCode = nextFreeEmployeeCode(tenantId);

        if (seatUsagePort != null) {
            seatUsagePort.assertSeatAvailableInTx(tenantId, 1);
        }

        Instant now = Instant.now();
        String country = blankToNull(notice.country());
        String employmentType = blankToNull(notice.employmentType());
        String joiningDate = blankToNull(notice.joiningDate());
        Employee employee = new Employee();
        employee.setTenantId(tenantId);
        employee.setEmployeeCode(employeeCode);
        employee.setFirstName(firstName);
        employee.setLastName(lastName);
        employee.setEmail(email);
        employee.setPhone(blankToNull(notice.phone()));
        employee.setDateOfBirth(blankToNull(notice.dateOfBirth()));
        employee.setGender(blankToNull(notice.gender()));
        employee.setAddress(blankToNull(notice.address()));
        employee.setCity(blankToNull(notice.city()));
        employee.setState(blankToNull(notice.state()));
        employee.setCountry(country != null ? country : "India");
        employee.setPincode(blankToNull(notice.pincode()));
        employee.setDepartmentId(blankToNull(notice.departmentId()));
        employee.setDesignationId(blankToNull(notice.designationId()));
        employee.setManagerId(blankToNull(notice.managerId()));
        employee.setLocationId(blankToNull(notice.locationId()));
        // previousEmploymentId stays null: a preboarding conversion is a first
        // hire, never a rehire episode.
        employee.setEmploymentType(employmentType != null ? employmentType : "FULL_TIME");
        employee.setEmploymentStatus("ACTIVE");
        employee.setJoiningDate(joiningDate != null ? joiningDate
                : com.workzenhr.platform.tenant.TenantDates.today(tenantId).toString());
        employee.setSalaryMonthly(notice.salaryMonthly());
        employee.setEmergencyContactName(blankToNull(notice.emergencyContactName()));
        employee.setEmergencyContactPhone(blankToNull(notice.emergencyContactPhone()));
        employee.setBankName(blankToNull(notice.bankName()));
        employee.setBankAccountNumber(blankToNull(notice.bankAccountNumber()));
        employee.setIfscCode(upperOrNull(notice.ifscCode()));
        employee.setBankAccountLast4(last4(blankToNull(notice.bankAccountNumber())));
        employee.setPan(upperOrNull(notice.pan()));
        employee.setPanLast4(last4(upperOrNull(notice.pan())));
        employee.setUan(blankToNull(notice.uan()));
        employee.setEsiNumber(blankToNull(notice.esiNumber()));
        employee.setPfNumber(blankToNull(notice.pfNumber()));
        employee.setCreatedAt(now);
        employee.setUpdatedAt(now);

        Employee saved = employeeRepository.save(employee);
        if (saved == null || saved.getId() == null) {
            return Optional.empty();
        }

        EmployeeEvent event = new EmployeeEvent();
        event.setTenantId(tenantId);
        event.setEmployeeId(saved.getId());
        event.setType("HIRED");
        event.setDetail(convertedDetail(notice.candidateRef()));
        event.setCreatedAt(now);
        eventRepository.save(event);

        return Optional.of(saved.getId());
    }

    /**
     * Max {@code EMP-<n>} over every tenant code (soft-deleted included) + 1,
     * advancing past any code that already exists - the same convention as
     * {@code EmployeeMappingSupport#nextEmployeeCode} and
     * {@link CandidateHireAdapter}, kept local because that helper is
     * package-private to the application package.
     */
    private String nextFreeEmployeeCode(String tenantId) {
        List<String> existing = employeeRepository.findAllEmployeeCodesByTenantId(tenantId);
        long max = 0;
        if (existing != null) {
            for (String code : existing) {
                Long n = codeNumber(code);
                if (n != null) {
                    max = Math.max(max, n);
                }
            }
        }
        String candidate = formatCode(max + 1);
        while (employeeRepository.existsByTenantIdAndEmployeeCode(tenantId, candidate)) {
            candidate = formatCode(++max + 1);
        }
        return candidate;
    }

    private static Long codeNumber(String code) {
        if (code == null) {
            return null;
        }
        var matcher = CODE_RE.matcher(code.trim());
        return matcher.matches() ? Long.parseLong(matcher.group(1)) : null;
    }

    private static String formatCode(long number) {
        return "EMP-" + String.format("%04d", number);
    }

    private static String convertedDetail(String candidateRef) {
        return isBlank(candidateRef)
                ? "Converted from a verified preboarding record."
                : "Converted from verified preboarding record " + candidateRef.trim() + ".";
    }

    private static String normalizeEmail(String email) {
        return isBlank(email) ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static String upperOrNull(String value) {
        String trimmed = blankToNull(value);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    /** Same rule as {@code EmployeeMappingSupport#last4}: short values pass through trimmed. */
    private static String last4(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= 4 ? trimmed : trimmed.substring(trimmed.length() - 4);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
