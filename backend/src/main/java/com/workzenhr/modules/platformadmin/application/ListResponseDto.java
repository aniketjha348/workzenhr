package com.workzenhr.modules.platformadmin.application;

import java.util.List;

/** Shared list envelope used by TS list services: {@code { rows, total, page, pageSize }}. */
public record ListResponseDto<T>(
        List<T> rows,
        long total,
        int page,
        int pageSize) {
}
