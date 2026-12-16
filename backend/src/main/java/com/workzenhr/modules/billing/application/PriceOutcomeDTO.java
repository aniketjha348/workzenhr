package com.workzenhr.modules.billing.application;

/**
 * Port of {@code PriceOutcome} in {@code calculators/pricing-core.ts}.
 * When {@code ok} is false, {@code code} is {@code SEAT_LIMIT} or
 * {@code INVALID_CONFIG} and {@code message} explains why; numeric fields
 * are then 0.
 */
public record PriceOutcomeDTO(
        boolean ok,
        int amountPaise,
        int billableSeats,
        int effectivePerSeatPaise,
        String code,
        String message) {

    public static PriceOutcomeDTO success(int amountPaise, int billableSeats, int effectivePerSeatPaise) {
        return new PriceOutcomeDTO(true, amountPaise, billableSeats, effectivePerSeatPaise, null, null);
    }

    public static PriceOutcomeDTO failure(String code, String message) {
        return new PriceOutcomeDTO(false, 0, 0, 0, code, message);
    }
}
