package com.workzenhr.modules.reports.application;

/** One row of {@code RecruitmentReport.sources} (null source buckets as "unspecified"). */
public record RecruitmentSourceDto(String source, long count) {
}
