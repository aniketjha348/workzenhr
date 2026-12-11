package com.workzenhr.modules.billing.application;

/** Port of the {@code effectiveSeatLimit} input in {@code calculators/subscription-policy.ts}. */
public record EffectiveSeatLimitInputDTO(Integer seats, Integer planMaxEmployees, Integer snapshotMaxSeats) {
}
