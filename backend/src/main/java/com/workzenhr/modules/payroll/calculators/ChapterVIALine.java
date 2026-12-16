package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code ChapterVIALine} in {@code chapter-vi-a-caps.ts}.
 * {@code reason} is one of the TS literals "ok" | "capped" | "regime" |
 * "ineligible". {@code cap} is {@code null} where TS cap is
 * {@code Number.POSITIVE_INFINITY} (uncapped 80E, or an 80G ceiling with no
 * GTI estimate). {@code claimed}/{@code allowed} are paise-rounded (round2).
 */
public record ChapterVIALine(String section, BigDecimal claimed, BigDecimal allowed, BigDecimal cap, String reason) {
}
