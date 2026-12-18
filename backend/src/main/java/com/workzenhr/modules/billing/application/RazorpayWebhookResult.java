package com.workzenhr.modules.billing.application;

/**
 * Outcome of one Razorpay webhook handling attempt, echoed to the gateway.
 * {@code eventType} is the parsed event name (null when unparseable) and
 * {@code outcome} is one of SETTLED, RECORDED, IGNORED (duplicates and
 * unknown events are IGNORED, never an error - the gateway must stop
 * retrying them).
 */
public record RazorpayWebhookResult(String eventType, String outcome) {
}
