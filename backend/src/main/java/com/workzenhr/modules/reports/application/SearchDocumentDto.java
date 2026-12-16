package com.workzenhr.modules.reports.application;

/** One global-search document hit (max 4, visibility-filtered). */
public record SearchDocumentDto(String id, String name, String category) {
}
