package com.workzenhr.modules.reports.application;

/** One hired candidate of {@code RecruitmentReport.timeToHire} (min 1 day, TS formula). */
public record RecruitmentTimeToHireDto(String jobTitle, long days) {
}
