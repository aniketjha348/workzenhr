package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/** Port of {@code ChapterVIAResult} in {@code chapter-vi-a-caps.ts}. */
public record ChapterVIAResult(BigDecimal allowed, List<ChapterVIALine> lines) {

    public ChapterVIAResult {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
