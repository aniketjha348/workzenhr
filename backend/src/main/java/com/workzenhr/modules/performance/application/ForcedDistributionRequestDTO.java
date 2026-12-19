package com.workzenhr.modules.performance.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * Forced-distribution helper input (issue #113): the target rating mix.
 * Percentages must add up to 100 (tolerance ±1 for rounding).
 */
public record ForcedDistributionRequestDTO(
        @NotEmpty List<@Valid ForcedDistributionBandDTO> bands
) {
}
