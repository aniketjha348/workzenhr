package com.workzenhr.modules.performance.application;

/** One overview cycle rollup row (see overview.service.server.ts). */
public record PerformanceCycleSummaryDTO(
        String cycleName,
        long total,
        long submitted,
        long acknowledged
) {
}
