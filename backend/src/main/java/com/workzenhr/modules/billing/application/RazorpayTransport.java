package com.workzenhr.modules.billing.application;

/**
 * Minimal HTTP port for the Razorpay REST client (implemented with
 * {@code java.net.http.HttpClient} in billing infrastructure). Keeps the
 * gateway client unit-testable without real network access.
 */
public interface RazorpayTransport {

    /** Transport-level response: HTTP status and raw body text. */
    record Response(int status, String body) {
    }

    /**
     * Sends one request to the gateway.
     *
     * @param method        HTTP method ({@code GET} or {@code POST})
     * @param url           absolute URL
     * @param authorization full {@code Authorization} header value (Basic …)
     * @param jsonBody      JSON request body for POST (ignored for GET)
     * @return status + body
     * @throws RuntimeException on network/timeout failures
     */
    Response send(String method, String url, String authorization, String jsonBody);
}
