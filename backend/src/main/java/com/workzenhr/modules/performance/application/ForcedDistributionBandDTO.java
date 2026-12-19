package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** One forced-distribution band: {@code percent} of participants at {@code rating}. */
public record ForcedDistributionBandDTO(
        @NotNull @DecimalMin("1") @DecimalMax("5") Double rating,
        @NotNull @Min(0) @Max(100) Integer percent
) {
}
