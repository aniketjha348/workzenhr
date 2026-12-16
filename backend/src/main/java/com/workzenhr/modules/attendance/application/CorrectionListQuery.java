package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.CorrectionStatus;

/** Mirrors TS {@code CorrectionListQuerySchema}: optional status/page/pageSize. */
public record CorrectionListQuery(CorrectionStatus status, Integer page, Integer pageSize) {
}
