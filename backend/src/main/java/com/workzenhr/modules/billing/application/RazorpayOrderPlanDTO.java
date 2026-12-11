package com.workzenhr.modules.billing.application;

/** Plan slice of the signup-order response: TS returns {@code plan: { key, name }}. */
public record RazorpayOrderPlanDTO(String key, String name) {
}
