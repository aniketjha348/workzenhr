package com.workzenhr.modules.billing.application;

/** Port of the {@code legacyPlanFields} result in {@code services/plan-config.server.ts}. */
public record LegacyPlanFieldsDTO(int priceMonthly, int priceYearly, int maxEmployees) {
}
