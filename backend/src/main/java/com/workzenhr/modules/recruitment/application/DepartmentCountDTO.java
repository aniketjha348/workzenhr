package com.workzenhr.modules.recruitment.application;

/** One {@code {name, count}} entry of open jobs by department; {@code "Unassigned"} for a null department. */
public record DepartmentCountDTO(String name, long count) {}
