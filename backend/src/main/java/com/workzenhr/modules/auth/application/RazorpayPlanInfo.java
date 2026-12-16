package com.workzenhr.modules.auth.application;

/**
 * Plan block of a Razorpay signup order — mirrors the TS
 * {@code plan: { key, name }} sub-object.
 */
public record RazorpayPlanInfo(
        String key,
        String name
) {
}
