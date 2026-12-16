package com.workzenhr.modules.billing.application;

/** Port of {@code RazorpayOrder} in {@code services/razorpay.server.ts} (amount in paise). */
public record RazorpayOrderDTO(String id, long amount, String currency, String status, String receipt) {
}
