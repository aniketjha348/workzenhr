package com.workzenhr.modules.recruitment.application;

import java.util.List;

/**
 * List payload shape returned by the TS services ({@code {rows,total,page,pageSize}}), wrapped by
 * controllers in {@code ApiResponse}. Generic because jobs/candidates/interviews share the shape.
 */
public record PagedResponse<T>(List<T> rows, long total, int page, int pageSize) {}
