package com.workzenhr.modules.employees.application;

/** Grade/band wire shape (V15 organization kind {@code grades}). */
public record GradeDTO(
        String id,
        String name,
        Integer level,
        String description) {
}
