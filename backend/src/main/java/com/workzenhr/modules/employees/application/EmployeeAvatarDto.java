package com.workzenhr.modules.employees.application;

/** Metadata describing an employee's stored profile photo. */
public record EmployeeAvatarDto(
        boolean hasAvatar,
        String contentType,
        String updatedAt,
        String url) {
}
