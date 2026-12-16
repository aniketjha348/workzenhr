package com.workzenhr.modules.reports.application;

/** One global-search job-opening hit (max 4). */
public record SearchJobDto(String id, String title, String status) {
}
