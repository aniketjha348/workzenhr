package com.workzenhr.modules.billing.application;

/** Port of {@code RazorpayPayment} in {@code services/razorpay.server.ts} (amount in paise). */
public record RazorpayPaymentDTO(String id, String orderId, long amount, String currency, String status, boolean captured) {
}
