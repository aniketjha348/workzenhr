package com.workzenhr.modules.employees.application;

/** Employee dependant/nominee row (V15 profile section). */
public record DependantDTO(
        String id,
        String employeeId,
        String name,
        String relation,
        String dateOfBirth,
        Boolean nominee,
        Integer nomineePct) {
}
