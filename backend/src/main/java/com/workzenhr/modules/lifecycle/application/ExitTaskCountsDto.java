package com.workzenhr.modules.lifecycle.application;

/** Port of the optional {@code taskCounts} object on {@code ExitRecordDTO} in types.ts. */
public record ExitTaskCountsDto(Integer total, Integer done) {
}
