package com.workzenhr.modules.employees.application;

/** Mirror of TS {@code LocationDTO} (employees/types.ts); entity is OfficeLocation. */
public record LocationDTO(
        String id,
        String name,
        String city,
        String address,
        Boolean isHQ) {
}
