package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.PayrollPayGroup;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Resolves pay-group membership from the foundation ports available to
 * payroll (Wave S4: the payroll-profile port now also exposes
 * {@code employmentType}, making EMPLOYEE_TYPE resolvable). Criterion
 * semantics, exactly as implemented:
 *
 * <ul>
 *   <li><b>LOCATION</b> -- member when the employee's shift-context
 *       {@code locationId} equals the criterion value, OR the payroll
 *       profile's free-text {@code workLocation} equals it
 *       (case-insensitive), OR the profile's {@code state} equals it
 *       (case-insensitive). Resolvable from the W1 profile fields alone.</li>
 *   <li><b>DEPARTMENT</b> -- member when the shift-context
 *       {@code departmentId} equals the criterion value (exact id match).
 *       {@code EmployeeDirectoryPort} summaries carry no department id,
 *       so the shift-context port is the source; without that bean wired
 *       the criterion refuses loudly (400) instead of silently matching
 *       nobody.</li>
 *   <li><b>REPORTING_TAG</b> -- the criterion value is the reporting
 *       manager's employee id; members are that manager's direct reports
 *       ({@code EmployeeDirectoryPort.directReportIds}), intersected with
 *       the candidate (structure-bearing) employees. Without the bean
 *       wired the criterion refuses loudly (400).</li>
 *   <li><b>EMPLOYEE_TYPE</b> -- member when the payroll profile's
 *       {@code employmentType} equals the criterion value
 *       (case-insensitive, trimmed; the type is a free-text employee
 *       column, e.g. {@code FULL_TIME}/{@code CONTRACT}). Resolvable
 *       from the payroll-profile port alone ({@code memberEmployeeIds}
 *       already receives the profiles map, so {@code
 *       PayrollRunComputeAssembler.prepare()} needs no change). A
 *       candidate with no profile, or a null/blank employment type, is
 *       a non-member; a null profiles map refuses loudly (400) instead
 *       of silently matching nobody.</li>
 * </ul>
 *
 * <p>Absent/soft-deleted employees simply yield no shift context and are
 * non-members for id-based criteria (profile-text LOCATION can still
 * match). Port runtime failures propagate (fail-loudly, the punch-path
 * precedent) rather than being swallowed into a wrong payroll scope.
 */
@Component
public class PayGroupMembershipResolver {

    static final String LOCATION = "LOCATION";
    static final String DEPARTMENT = "DEPARTMENT";
    static final String EMPLOYEE_TYPE = "EMPLOYEE_TYPE";
    static final String REPORTING_TAG = "REPORTING_TAG";

    private final ObjectProvider<EmployeeShiftContextPort> shiftContextProvider;
    private final ObjectProvider<EmployeeDirectoryPort> directoryProvider;
    private final EmployeeShiftContextPort shiftContextPort;
    private final EmployeeDirectoryPort directoryPort;

    @org.springframework.beans.factory.annotation.Autowired
    public PayGroupMembershipResolver(ObjectProvider<EmployeeShiftContextPort> shiftContextProvider,
                                      ObjectProvider<EmployeeDirectoryPort> directoryProvider) {
        this.shiftContextProvider = shiftContextProvider;
        this.directoryProvider = directoryProvider;
        this.shiftContextPort = null;
        this.directoryPort = null;
    }

    /** Direct-port constructor (tests / legacy wiring); either port may be null. */
    public PayGroupMembershipResolver(EmployeeShiftContextPort shiftContextPort,
                                      EmployeeDirectoryPort directoryPort) {
        this.shiftContextProvider = null;
        this.directoryProvider = null;
        this.shiftContextPort = shiftContextPort;
        this.directoryPort = directoryPort;
    }

    /** Normalises a criterion type (trim + upper-case) or returns null when blank/unknown handled by caller. */
    static String normalizeType(String criteriaType) {
        String type = PayrollMapper.trimToNull(criteriaType);
        return type == null ? null : type.toUpperCase(Locale.ROOT);
    }

    /** The four stored criterion types (V19 CHECK mirror). */
    static boolean isKnownType(String normalizedType) {
        return LOCATION.equals(normalizedType) || DEPARTMENT.equals(normalizedType)
                || EMPLOYEE_TYPE.equals(normalizedType) || REPORTING_TAG.equals(normalizedType);
    }

    /**
     * Loudly refuses criterion types payroll cannot resolve. Called
     * before any pay-group write and again at run resolution. All four
     * V19 types are creatable/resolvable since Wave S4 (EMPLOYEE_TYPE
     * via the payroll-profile port's {@code employmentType}); unknown
     * types are still refused (400) here as a backstop to the service's
     * {@link #isKnownType} check -- never a silently empty/wrong scope.
     */
    static void requireCreatableType(String normalizedType) {
        if (!isKnownType(normalizedType)) {
            throw PayrollMapper.invalid("Pay group criteriaType must be one of "
                    + "LOCATION, DEPARTMENT, EMPLOYEE_TYPE, REPORTING_TAG.");
        }
    }

    /**
     * Member employee ids among {@code candidateIds} for {@code group}.
     * {@code profiles} supplies the payroll-profile fields for the
     * LOCATION text match and the EMPLOYEE_TYPE match (may be empty/null
     * in legacy wiring for LOCATION; null refuses loudly for
     * EMPLOYEE_TYPE).
     */
    Set<String> memberEmployeeIds(String tenant, PayrollPayGroup group, Collection<String> candidateIds,
                                  Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles) {
        String type = normalizeType(group.getCriteriaType());
        String value = PayrollMapper.trimToNull(group.getCriteriaValue());
        if (type == null || value == null) {
            throw PayrollMapper.invalid("Pay group " + group.getId() + " has no usable criterion.");
        }
        requireCreatableType(type);
        Set<String> candidates = candidateIds == null ? Set.of() : new LinkedHashSet<>(candidateIds);
        switch (type) {
            case LOCATION:
                return membersByLocation(tenant, value, candidates, profiles);
            case DEPARTMENT:
                return membersByDepartment(tenant, value, candidates);
            case REPORTING_TAG:
                return membersByReportingTag(tenant, value, candidates);
            case EMPLOYEE_TYPE:
                return membersByEmploymentType(value, candidates, profiles);
            default:
                throw PayrollMapper.invalid("Unknown pay group criterion type '" + group.getCriteriaType() + "'.");
        }
    }

    private Set<String> membersByLocation(String tenant, String value, Set<String> candidates,
                                          Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles) {
        EmployeeShiftContextPort port = shiftPort();
        Set<String> members = new LinkedHashSet<>();
        for (String employeeId : candidates) {
            boolean member = false;
            if (port != null) {
                Optional<EmployeeShiftContextPort.EmployeeShiftContext> ctx = port.fetch(tenant, employeeId);
                member = ctx.isPresent() && value.equals(ctx.get().locationId());
            }
            if (!member) {
                EmployeePayrollProfilePort.EmployeePayrollProfile profile =
                        profiles == null ? null : profiles.get(employeeId);
                member = profile != null && (value.equalsIgnoreCase(PayrollMapper.trimToNull(profile.workLocation() == null ? null : profile.workLocation()))
                        || value.equalsIgnoreCase(PayrollMapper.trimToNull(profile.state())));
            }
            if (member) {
                members.add(employeeId);
            }
        }
        return members;
    }

    /**
     * EMPLOYEE_TYPE (Wave S4): the criterion value is matched against the
     * profile's free-text {@code employmentType} (trimmed,
     * case-insensitive -- the column is free text, e.g. {@code contract}
     * matches {@code CONTRACT}). A candidate with no profile entry, or a
     * null/blank employment type (unknown -- e.g. profiles built via a
     * compatibility constructor), is a non-member. A null profiles map
     * means the caller is not wired to supply profiles at all, so the
     * criterion refuses loudly (400) instead of silently matching nobody.
     */
    private Set<String> membersByEmploymentType(String value, Set<String> candidates,
                                                Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles) {
        if (profiles == null) {
            throw PayrollMapper.invalid("Pay group criterion EMPLOYEE_TYPE is not resolvable in this wiring: "
                    + "employee payroll profiles are unavailable.");
        }
        Set<String> members = new LinkedHashSet<>();
        for (String employeeId : candidates) {
            EmployeePayrollProfilePort.EmployeePayrollProfile profile = profiles.get(employeeId);
            if (profile != null
                    && value.equalsIgnoreCase(PayrollMapper.trimToNull(profile.employmentType()))) {
                members.add(employeeId);
            }
        }
        return members;
    }

    private Set<String> membersByDepartment(String tenant, String value, Set<String> candidates) {
        EmployeeShiftContextPort port = shiftPort();
        if (port == null) {
            throw PayrollMapper.invalid("Pay group criterion DEPARTMENT is not resolvable in this wiring: "
                    + "EmployeeShiftContextPort is unavailable.");
        }
        Set<String> members = new LinkedHashSet<>();
        for (String employeeId : candidates) {
            Optional<EmployeeShiftContextPort.EmployeeShiftContext> ctx = port.fetch(tenant, employeeId);
            if (ctx.isPresent() && value.equals(ctx.get().departmentId())) {
                members.add(employeeId);
            }
        }
        return members;
    }

    private Set<String> membersByReportingTag(String tenant, String value, Set<String> candidates) {
        EmployeeDirectoryPort port = directoryPort();
        if (port == null) {
            throw PayrollMapper.invalid("Pay group criterion REPORTING_TAG is not resolvable in this wiring: "
                    + "EmployeeDirectoryPort is unavailable.");
        }
        java.util.List<String> reports = port.directReportIds(tenant, value);
        Set<String> members = new LinkedHashSet<>();
        if (reports != null) {
            for (String id : reports) {
                if (candidates.contains(id)) {
                    members.add(id);
                }
            }
        }
        return members;
    }

    private EmployeeShiftContextPort shiftPort() {
        if (shiftContextPort != null) {
            return shiftContextPort;
        }
        return shiftContextProvider == null ? null : shiftContextProvider.getIfAvailable();
    }

    private EmployeeDirectoryPort directoryPort() {
        if (directoryPort != null) {
            return directoryPort;
        }
        return directoryProvider == null ? null : directoryProvider.getIfAvailable();
    }
}
