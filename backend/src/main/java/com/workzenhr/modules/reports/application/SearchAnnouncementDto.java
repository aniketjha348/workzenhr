package com.workzenhr.modules.reports.application;

/** One global-search announcement hit (max 5, visibility-filtered). */
public record SearchAnnouncementDto(String id, String title, String priority) {
}
