package com.workzenhr.modules.leave.application;

import java.math.BigDecimal;

/**
 * Port of TS {@code CarryForwardChainRow} (calculators/leave-balance.ts):
 * one prior-year balance row for the multi-year carry-forward chain.
 * {@code carriedForward} is the STORED value (legacy base case; app
 * writes always 0). used/carriedForward fractional since V16.
 */
public record CarryForwardChainRow(
        Integer year,
        BigDecimal entitled,
        BigDecimal used,
        BigDecimal carriedForward) {
}
