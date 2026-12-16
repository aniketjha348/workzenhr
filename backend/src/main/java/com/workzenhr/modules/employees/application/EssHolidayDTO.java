package com.workzenhr.modules.employees.application;

/** Employees-local summary of the attendance-owned HolidayDTO (next 4 upcoming). */
public record EssHolidayDTO(
        String id,
        String name,
        String date,
        String type) {
}
