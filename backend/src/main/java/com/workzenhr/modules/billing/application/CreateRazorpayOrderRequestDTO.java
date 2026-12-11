package com.workzenhr.modules.billing.application;

import java.util.Map;

/**
 * Port of the {@code createOrder} input in {@code services/razorpay.server.ts}.
 * {@code notes} nullable = no notes.
 */
public record CreateRazorpayOrderRequestDTO(long amountPaise, String receipt, Map<String, String> notes) {
}
