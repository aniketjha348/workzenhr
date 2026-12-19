package com.workzenhr.modules.employees.infrastructure;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeProfileChangeRequest;
import com.workzenhr.platform.tenant.EmployeeProfileApprovalSummaryPort;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Employees-owned adapter for {@link EmployeeProfileApprovalSummaryPort}:
 * turns one profile change request into an inbox title ("Asha Rao") and a
 * field summary ("Phone, Address") without the approvals module importing
 * this module.
 */
@Component
public class EmployeeProfileApprovalSummaryAdapter implements EmployeeProfileApprovalSummaryPort {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<LinkedHashMap<String, String>> CHANGES_TYPE = new TypeReference<>() { };

    private final EmployeeProfileChangeRequestRepository changeRequestRepository;
    private final EmployeeRepository employeeRepository;

    public EmployeeProfileApprovalSummaryAdapter(
            EmployeeProfileChangeRequestRepository changeRequestRepository,
            EmployeeRepository employeeRepository) {
        this.changeRequestRepository = changeRequestRepository;
        this.employeeRepository = employeeRepository;
    }

    @Override
    public Optional<EmployeeProfileApprovalSummary> summarize(String tenantId, String changeRequestId) {
        if (tenantId == null || changeRequestId == null) {
            return Optional.empty();
        }
        EmployeeProfileChangeRequest request = changeRequestRepository
                .findByIdAndTenantId(changeRequestId, tenantId).orElse(null);
        if (request == null) {
            return Optional.empty();
        }
        String employeeName = employeeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(request.getEmployeeId(), tenantId)
                .map(EmployeeProfileApprovalSummaryAdapter::fullName)
                .orElse(null);
        return Optional.of(new EmployeeProfileApprovalSummary(
                request.getEmployeeId(), employeeName, fieldSummary(request.getChangesJson())));
    }

    private static String fullName(Employee employee) {
        String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
        String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
        return (first + " " + last).trim();
    }

    /** JSON keys -> readable labels; unknown/corrupt content falls back to "Profile details". */
    private static String fieldSummary(String changesJson) {
        if (changesJson == null || changesJson.isBlank()) {
            return "Profile details";
        }
        try {
            Map<String, String> changes = MAPPER.readValue(changesJson, CHANGES_TYPE);
            if (changes == null || changes.isEmpty()) {
                return "Profile details";
            }
            return changes.keySet().stream().map(EmployeeProfileApprovalSummaryAdapter::label)
                    .collect(java.util.stream.Collectors.joining(", "));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            return "Profile details";
        }
    }

    private static String label(String key) {
        String spaced = key.replaceAll("([a-z0-9])([A-Z])", "$1 $2");
        return spaced.isEmpty() ? key : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
