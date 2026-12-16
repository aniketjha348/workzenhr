package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.platform.tenant.CandidateHirePort;
import com.workzenhr.platform.tenant.TenantSeatUsagePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Employees-owned adapter for {@link CandidateHirePort}: turns a hired
 * candidate into an {@code Employee} row (and the HIRED history event).
 *
 * <p>Created through the repository directly rather than
 * {@code EmployeeServiceImpl#createEmployee} because that path requires an
 * {@code EmployeeActorContext} (with permissions) that recruitment does not
 * have; the field rules below mirror the employee create service:
 * tenant-scoped code from {@code EMP-<n>} (max+1 over all tenant codes,
 * including soft-deleted ones, zero-padded to four digits), lower-cased
 * email, ACTIVE / FULL_TIME, country "India", joiningDate = hire date
 * (today, server time).</p>
 *
 * <p>Failures are reported as {@link Optional#empty()} rather than thrown:
 * invalid name/email or a duplicate live email are candidates the employees
 * adapter cannot accept, and the recruitment service turns that into an
 * honest 503 without changing the candidate stage. The adapter runs inside
 * the caller's transaction, so any persisted rows roll back together with a
 * failed candidate patch.</p>
 */
@Component
@Transactional
public class CandidateHireAdapter implements CandidateHirePort {

    private static final Pattern EMAIL_RE = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern CODE_RE = Pattern.compile("^EMP-(\\d+)$");

    private final EmployeeRepository employeeRepository;
    private final EmployeeEventRepository eventRepository;
    private final TenantSeatUsagePort seatUsagePort;

    public CandidateHireAdapter(EmployeeRepository employeeRepository,
                                EmployeeEventRepository eventRepository) {
        this(employeeRepository, eventRepository, null);
    }

    /** Spring construction: seat checks run when the billing adapter is present. */
    @Autowired
    public CandidateHireAdapter(EmployeeRepository employeeRepository,
                                EmployeeEventRepository eventRepository,
                                TenantSeatUsagePort seatUsagePort) {
        this.employeeRepository = employeeRepository;
        this.eventRepository = eventRepository;
        this.seatUsagePort = seatUsagePort;
    }

    @Override
    public Optional<String> hireCandidate(CandidateHireNotice notice) {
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
        Employee employee = new Employee();
        employee.setTenantId(tenantId);
        employee.setEmployeeCode(employeeCode);
        employee.setFirstName(firstName);
        employee.setLastName(lastName);
        employee.setEmail(email);
        employee.setPhone(nullToBlank(notice.phone()));
        employee.setCountry("India");
        employee.setEmploymentStatus("ACTIVE");
        employee.setEmploymentType("FULL_TIME");
        employee.setJoiningDate(com.workzenhr.platform.tenant.TenantDates.today(tenantId).toString());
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
        event.setDetail(hiredDetail(notice.jobTitle()));
        event.setCreatedAt(now);
        eventRepository.save(event);

        return Optional.of(saved.getId());
    }

    /**
     * Max {@code EMP-<n>} over every tenant code (soft-deleted included) + 1,
     * advancing past any code that already exists — the same convention as
     * {@code EmployeeMappingSupport#nextEmployeeCode}, kept local because that
     * helper is package-private to the application package.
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

    private static String hiredDetail(String jobTitle) {
        return isBlank(jobTitle)
                ? "Hired from recruitment."
                : "Hired from recruitment for " + jobTitle.trim() + ".";
    }

    private static String normalizeEmail(String email) {
        return isBlank(email) ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String nullToBlank(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
