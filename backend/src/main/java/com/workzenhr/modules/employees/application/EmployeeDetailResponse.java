package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * GET /employees/[id] payload (employee-detail-types.ts EmployeeDetailDTO).
 * Cross-module sections (salaryStructures=payroll, documents=documents,
 * balances=leave) are employees-local summary DTOs mirroring those modules'
 * wire shapes — replace with shared contracts when they exist (see MODULE.md).
 *
 * <p>{@code customFields} (round 2, additive): the employee's active custom
 * fields in the same shape as the custom-fields values GET, sensitive values
 * masked per the detail caller's salary gate. It is {@code null} (not empty)
 * when the detail assembler is not wired with the custom-field service
 * (legacy constructions), so "not loaded" stays distinguishable from
 * "loaded, employee has no custom fields" (empty list).
 */
public record EmployeeDetailResponse(
        EmployeeDTO employee,
        EmployeeDepartmentRefDTO department,
        EmployeeDesignationRefDTO designation,
        EmployeeManagerRefDTO manager,
        List<EmployeeSalaryStructureDTO> salaryStructures,
        List<EmployeeEventDTO> events,
        List<EmployeeDocumentDTO> documents,
        List<LeaveBalanceDTO> balances,
        List<CustomFieldValueDTO> customFields) {

    public EmployeeDetailResponse {
        salaryStructures = salaryStructures == null ? List.of() : List.copyOf(salaryStructures);
        events = events == null ? List.of() : List.copyOf(events);
        documents = documents == null ? List.of() : List.copyOf(documents);
        balances = balances == null ? List.of() : List.copyOf(balances);
        // Null preserved on purpose (see class Javadoc): null = unwired.
        customFields = customFields == null ? null : List.copyOf(customFields);
    }

    /** Pre-round-2 shape: {@code customFields} defaults to null (unwired). */
    public EmployeeDetailResponse(EmployeeDTO employee,
                                  EmployeeDepartmentRefDTO department,
                                  EmployeeDesignationRefDTO designation,
                                  EmployeeManagerRefDTO manager,
                                  List<EmployeeSalaryStructureDTO> salaryStructures,
                                  List<EmployeeEventDTO> events,
                                  List<EmployeeDocumentDTO> documents,
                                  List<LeaveBalanceDTO> balances) {
        this(employee, department, designation, manager, salaryStructures, events, documents, balances, null);
    }
}
