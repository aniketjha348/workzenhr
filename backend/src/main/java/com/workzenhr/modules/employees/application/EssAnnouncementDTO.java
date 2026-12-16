package com.workzenhr.modules.employees.application;

/** Employees-local summary of the communications-owned AnnouncementDTO (ALL + own department). */
public record EssAnnouncementDTO(
        String id,
        String title,
        String body,
        String audience,
        String departmentId,
        String priority,
        String publishedBy,
        String publishedAt,
        String expiresAt) {
}
