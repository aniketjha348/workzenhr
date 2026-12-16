package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.modules.notifications.webhook.application.WebhookHttpTransport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Production {@link WebhookHttpTransport} on the JDK {@link HttpClient} (no new
 * dependencies): one POST per attempt, 5s connect timeout, 10s request timeout
 * (a hung receiver must not stall the delivery batch). The stored payload is
 * sent verbatim — it is exactly what the signature covers.
 */
@Component
public class HttpClientWebhookTransport implements WebhookHttpTransport {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient client;

    public HttpClientWebhookTransport() {
        this(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
    }

    HttpClientWebhookTransport(HttpClient client) {
        this.client = client;
    }

    @Override
    public Response post(Request request) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(request.url()))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("X-WorkZenHR-Event", request.eventType())
                .header("X-WorkZenHR-Delivery-Id", request.deliveryId())
                .POST(HttpRequest.BodyPublishers.ofString(
                        request.payload() == null ? "" : request.payload(), StandardCharsets.UTF_8));
        if (request.signature() != null && !request.signature().isBlank()) {
            builder.header("X-WorkZenHR-Signature", request.signature());
        }
        try {
            HttpResponse<Void> response = client.send(builder.build(), HttpResponse.BodyHandlers.discarding());
            return new Response(response.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("webhook POST interrupted", e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("webhook POST failed: " + e.getMessage(), e);
        }
    }
}
