package com.workzenhr.modules.notifications.webhook.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.notifications.webhook.domain.DeliveryStatus;
import com.workzenhr.modules.notifications.webhook.domain.WebhookDelivery;
import com.workzenhr.modules.notifications.webhook.domain.WebhookSubscription;
import com.workzenhr.modules.notifications.webhook.infrastructure.WebhookDeliveryClaimer;
import com.workzenhr.modules.notifications.webhook.infrastructure.WebhookDeliveryRepository;
import com.workzenhr.modules.notifications.webhook.infrastructure.WebhookSubscriptionRepository;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Webhook outbox — subscriptions, enqueue, and bounded synchronous delivery.
 *
 * <p><b>Delivery scheduling decision (JobQueuePort inspected, not reused
 * per-delivery):</b> {@code platform.worker.JobQueuePort} envelopes carry only
 * (jobName, trigger, tenantId, attempts) — there is no payload slot for a
 * delivery id, so a queued job could not identify which outbox row to attempt
 * without re-scanning the table anyway. The durable state already lives in
 * {@code webhook_delivery} (survives restarts, tenant-scoped, auditable), so
 * this service exposes a synchronous {@link #deliverPending} pass and registers
 * a {@code WorkerJobPort} handler bean (infrastructure) that daily-ops, the
 * queue consumer and the frequent {@code WebhookDeliveryScheduler} can all
 * trigger by job name. The queue's retry/DLQ machinery is deliberately NOT
 * layered on top: the outbox row IS the retry state (attempt count + backoff +
 * terminal FAILED), and double bookkeeping would fight over the same attempts.
 * Each row is claimed atomically before its HTTP call
 * ({@code WebhookDeliveryClaimer}), so even overlapping runs or several nodes
 * deliver a row at most once per lease.
 *
 * <p><b>HTTP surface:</b> subscription management is an admin/integration
 * surface, exposed by {@code notifications.api.WebhookController} gated on
 * {@code notifications:manage_webhooks} (granted to HR_ADMIN/HR_MANAGER;
 * OWNER's {@code "*"} also passes). Producers in other modules emit through
 * the foundation {@code WebhookOutboxPort}, whose adapter delegates here.
 *
 * <p><b>URL rule:</b> absolute http/https URIs with a host. Plain http is
 * accepted ONLY for loopback hosts ({@code localhost}, {@code 127.0.0.1},
 * {@code ::1}) so local receivers work in dev; every non-loopback target must
 * be https, because payloads (and the HMAC header) would otherwise cross the
 * network in cleartext. Https targets must additionally resolve ONLY to
 * public addresses — loopback, site-local (private), link-local, any-local
 * and multicast resolutions are rejected (SSRF H-4), and an unresolvable
 * host fails closed. The same check is re-run at delivery time against the
 * stored URL before any POST. Residual DNS-rebinding risk remains: the JDK
 * {@code HttpClient} re-resolves the hostname when connecting and cannot pin
 * the validated IP while preserving hostname TLS verification, so
 * re-validation narrows but cannot eliminate a racing resolver returning a
 * different address for the actual POST.
 *
 * <p><b>Transactions:</b> {@link #deliverPending} runs its bounded batch in one
 * transaction (including the HTTP calls; the batch limit bounds connection
 * hold time); the per-row claim commits in its own transaction first, so a
 * concurrent worker never re-reads a row this pass owns. Claim-per-row
 * transactions are also the documented hardening if batches grow.
 */
@Service
@Transactional(readOnly = true)
public class WebhookServiceImpl implements WebhookService {

    /** Hard cap on HTTP delivery attempts per row, then terminal FAILED. */
    static final int MAX_ATTEMPTS = 5;

    /** Default/ceiling batch size for one {@code deliverPending} pass. */
    static final int DEFAULT_BATCH = 50;
    static final int MAX_BATCH = 200;

    /** Default/ceiling page size for one {@code listDeliveries} read. */
    static final int DEFAULT_DELIVERY_LIST = 50;
    static final int MAX_DELIVERY_LIST = 200;

    /** URL column width in V12; longer targets are rejected, never truncated. */
    static final int MAX_TARGET_URL_LENGTH = 1024;

    /** Dotted event names, e.g. {@code leave.requested}, {@code payroll.run.paid}. */
    private static final Pattern EVENT_TYPE_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9_\\-.]*$");
    private static final int MAX_EVENT_TYPE_LENGTH = 128;
    private static final int MAX_LAST_ERROR_LENGTH = 1000;

    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "::1");

    private final WebhookSubscriptionRepository subscriptionRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookHttpTransport transport;
    private final WebhookDeliveryClaimer deliveryClaimer; // null = legacy single-worker mode
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public WebhookServiceImpl(WebhookSubscriptionRepository subscriptionRepository,
                              WebhookDeliveryRepository deliveryRepository,
                              WebhookHttpTransport transport,
                              WebhookDeliveryClaimer deliveryClaimer) {
        this(subscriptionRepository, deliveryRepository, transport, deliveryClaimer, Clock.systemUTC());
    }

    /** Legacy test/embedding constructor: no cross-worker claim (single-worker mode). */
    public WebhookServiceImpl(WebhookSubscriptionRepository subscriptionRepository,
                              WebhookDeliveryRepository deliveryRepository,
                              WebhookHttpTransport transport,
                              Clock clock) {
        this(subscriptionRepository, deliveryRepository, transport, null, clock);
    }

    /** Test/embedding constructor with an explicit clock and claimer. */
    public WebhookServiceImpl(WebhookSubscriptionRepository subscriptionRepository,
                              WebhookDeliveryRepository deliveryRepository,
                              WebhookHttpTransport transport,
                              WebhookDeliveryClaimer deliveryClaimer,
                              Clock clock) {
        this.subscriptionRepository = subscriptionRepository;
        this.deliveryRepository = deliveryRepository;
        this.transport = transport;
        this.deliveryClaimer = deliveryClaimer;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    @Transactional
    public WebhookSubscriptionCreated createSubscription(
            String tenantId, String createdBy, CreateWebhookSubscriptionRequest request) {
        requireTenant(tenantId);
        if (createdBy == null || createdBy.isBlank()) {
            throw validation("createdBy is required.");
        }
        if (request == null) {
            throw validation("subscription request is required.");
        }
        String eventType = validateEventType(request.eventType());
        String targetUrl = validateTargetUrl(request.targetUrl());
        String name = request.name() == null || request.name().isBlank()
                ? null
                : request.name().trim();

        String secret = generateSecret();
        WebhookSubscription saved = subscriptionRepository.save(new WebhookSubscription(
                tenantId, name, eventType, targetUrl, secret, createdBy.trim()));
        // The plaintext secret leaves the server exactly here, exactly once.
        return new WebhookSubscriptionCreated(toView(saved), secret);
    }

    @Override
    public List<WebhookSubscriptionView> listSubscriptions(String tenantId) {
        requireTenant(tenantId);
        List<WebhookSubscription> rows = subscriptionRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(WebhookServiceImpl::toView).toList();
    }

    @Override
    @Transactional
    public WebhookSubscriptionView disableSubscription(String tenantId, String subscriptionId) {
        requireTenant(tenantId);
        if (subscriptionId == null || subscriptionId.isBlank()) {
            throw validation("subscriptionId is required.");
        }
        WebhookSubscription subscription = subscriptionRepository
                .findByIdAndTenantId(subscriptionId, tenantId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.NOT_FOUND, 404, "Webhook subscription not found."));
        if (subscription.isActive()) {
            subscription.setActive(false);
            subscriptionRepository.save(subscription);
        }
        return toView(subscription);
    }

    @Override
    public List<WebhookDeliveryView> listDeliveries(String tenantId, String subscriptionId, int limit) {
        requireTenant(tenantId);
        if (subscriptionId == null || subscriptionId.isBlank()) {
            throw validation("subscriptionId is required.");
        }
        // Tenant-scoped existence check first: a foreign subscription id is a
        // 404 (indistinguishable from missing), never an empty delivery list.
        subscriptionRepository.findByIdAndTenantId(subscriptionId, tenantId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.NOT_FOUND, 404, "Webhook subscription not found."));
        int bounded = limit <= 0
                ? DEFAULT_DELIVERY_LIST
                : Math.min(limit, MAX_DELIVERY_LIST);
        List<WebhookDelivery> rows = deliveryRepository
                .findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(
                        tenantId, subscriptionId, PageRequest.of(0, bounded));
        if (rows == null) {
            return List.of();
        }
        return rows.stream()
                .filter(row -> row != null && tenantId.equals(row.getTenantId()))
                .map(WebhookServiceImpl::toDeliveryView)
                .toList();
    }

    @Override
    @Transactional
    public int enqueue(String tenantId, String eventType, String payload) {
        requireTenant(tenantId);
        String type = validateEventType(eventType);
        if (payload == null || payload.isBlank()) {
            throw validation("payload is required.");
        }
        List<WebhookSubscription> targets =
                subscriptionRepository.findByTenantIdAndEventTypeAndActiveTrue(tenantId, type);
        if (targets == null || targets.isEmpty()) {
            return 0;
        }
        int created = 0;
        for (WebhookSubscription subscription : targets) {
            if (subscription == null || !tenantId.equals(subscription.getTenantId())) {
                continue;
            }
            deliveryRepository.save(new WebhookDelivery(
                    tenantId, subscription.getId(), type, payload));
            created++;
        }
        return created;
    }

    @Override
    @Transactional
    public WebhookDeliverResult deliverPending(String tenantId, int limit) {
        requireTenant(tenantId);
        int bounded = limit <= 0
                ? DEFAULT_BATCH
                : Math.min(limit, MAX_BATCH);
        Instant now = Instant.now(clock);
        List<WebhookDelivery> due = deliveryRepository.findDue(
                tenantId, DeliveryStatus.PENDING, now, PageRequest.of(0, bounded));
        if (due == null || due.isEmpty()) {
            return new WebhookDeliverResult(0, 0, 0, 0);
        }

        int attempted = 0;
        int succeeded = 0;
        int retryScheduled = 0;
        int failed = 0;
        for (WebhookDelivery delivery : due) {
            if (delivery == null) {
                continue;
            }
            // Defence in depth beyond RLS: the worker runs at platform scope and
            // fans out per tenant, so never act on another tenant's row even if
            // a query somehow returned one.
            if (!tenantId.equals(delivery.getTenantId())) {
                continue;
            }
            // Atomic claim before any HTTP: overlapping runs or another node
            // skip this row instead of double-delivering it. Legacy mode
            // (claimer null, unit tests only) keeps the old single-worker path.
            if (deliveryClaimer != null && !deliveryClaimer.claim(tenantId, delivery.getId(), now)) {
                continue;
            }
            attempted++;

            if (delivery.getAttemptCount() >= MAX_ATTEMPTS) {
                // Budget already spent (e.g. cap lowered after enqueue): fail
                // terminally without spending another HTTP call.
                delivery.setStatus(DeliveryStatus.FAILED);
                delivery.setLastError(truncate("attempt budget exhausted"));
                delivery.setNextAttemptAt(null);
                deliveryRepository.save(delivery);
                failed++;
                continue;
            }

            WebhookSubscription subscription = subscriptionRepository
                    .findByIdAndTenantId(delivery.getSubscriptionId(), tenantId)
                    .orElse(null);
            if (subscription == null || !subscription.isActive()) {
                delivery.setAttemptCount(delivery.getAttemptCount() + 1);
                delivery.setLastAttemptAt(now);
                delivery.setStatus(DeliveryStatus.FAILED);
                delivery.setLastError(truncate("subscription inactive or missing at delivery time"));
                delivery.setNextAttemptAt(null);
                deliveryRepository.save(delivery);
                failed++;
                continue;
            }

            String signature = WebhookSigner.hmacSha256Hex(
                    subscription.getSigningSecret(), delivery.getPayload());
            delivery.setAttemptCount(delivery.getAttemptCount() + 1);
            delivery.setLastAttemptAt(now);
            try {
                // SSRF re-validation at delivery time (H-4): re-run the full
                // target check (parse + resolve + public-address check) on
                // the stored URL before posting, rather than trusting
                // create-time validation alone — a name rebound to a
                // private/loopback/link-local address since creation is
                // never POSTed. On failure the BusinessException lands in
                // the catch below, so the attempt is recorded exactly like
                // a transport failure (applyFailure: lastError, backoff
                // retry, terminal FAILED once the budget is spent) and no
                // HTTP call is made. Residual DNS-rebinding risk: the JDK
                // HttpClient re-resolves when connecting and cannot pin the
                // validated IP while preserving hostname TLS verification.
                validateTargetUrl(subscription.getTargetUrl());
                WebhookHttpTransport.Response response = transport.post(new WebhookHttpTransport.Request(
                        subscription.getTargetUrl(), delivery.getEventType(),
                        delivery.getId(), delivery.getPayload(), signature));
                int statusCode = response == null ? 0 : response.statusCode();
                if (statusCode != 0) {
                    delivery.setLastResponseStatus(statusCode);
                }
                if (statusCode >= 200 && statusCode < 300) {
                    delivery.setStatus(DeliveryStatus.SUCCEEDED);
                    delivery.setDeliveredAt(now);
                    delivery.setNextAttemptAt(null);
                    delivery.setLastError(null);
                    succeeded++;
                } else {
                    applyFailure(delivery, now, "HTTP " + statusCode + " from webhook receiver");
                    if (delivery.getStatus() == DeliveryStatus.FAILED) {
                        failed++;
                    } else {
                        retryScheduled++;
                    }
                }
            } catch (RuntimeException ex) {
                applyFailure(delivery, now,
                        ex.getClass().getSimpleName() + ": " + String.valueOf(ex.getMessage()));
                if (delivery.getStatus() == DeliveryStatus.FAILED) {
                    failed++;
                } else {
                    retryScheduled++;
                }
            }
            deliveryRepository.save(delivery);
        }
        return new WebhookDeliverResult(attempted, succeeded, retryScheduled, failed);
    }

    @Override
    @Transactional
    public WebhookDeliveryView retryDelivery(String tenantId, String subscriptionId, String deliveryId) {
        requireTenant(tenantId);
        if (subscriptionId == null || subscriptionId.isBlank()) {
            throw validation("subscriptionId is required.");
        }
        if (deliveryId == null || deliveryId.isBlank()) {
            throw validation("deliveryId is required.");
        }
        WebhookSubscription subscription = subscriptionRepository
                .findByIdAndTenantId(subscriptionId, tenantId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.NOT_FOUND, 404, "Webhook subscription not found."));
        WebhookDelivery delivery = deliveryRepository.findByIdAndTenantId(deliveryId, tenantId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.NOT_FOUND, 404, "Webhook delivery not found."));
        if (!subscriptionId.equals(delivery.getSubscriptionId())) {
            // A delivery id from another subscription of the same tenant is
            // indistinguishable from a missing one.
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Webhook delivery not found.");
        }
        if (!subscription.isActive()) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Webhook subscription is not active; enable it before retrying deliveries.");
        }
        if (delivery.getStatus() != DeliveryStatus.FAILED) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only terminally failed deliveries can be retried.");
        }
        // Dead-letter recovery: fresh attempt budget, immediately due. The
        // previous error / response status / attempt time stay as evidence
        // until the next attempt overwrites them.
        delivery.setStatus(DeliveryStatus.PENDING);
        delivery.setAttemptCount(0);
        delivery.setNextAttemptAt(Instant.now(clock));
        delivery.setDeliveredAt(null);
        deliveryRepository.save(delivery);
        return toDeliveryView(delivery);
    }

    @Override
    public WebhookDeliveryHealth health(String tenantId) {
        requireTenant(tenantId);
        Instant now = Instant.now(clock);
        return new WebhookDeliveryHealth(
                deliveryRepository.countByTenantIdAndStatus(tenantId, DeliveryStatus.PENDING),
                deliveryRepository.countDue(tenantId, DeliveryStatus.PENDING, now),
                deliveryRepository.countByTenantIdAndStatus(tenantId, DeliveryStatus.SUCCEEDED),
                deliveryRepository.countByTenantIdAndStatus(tenantId, DeliveryStatus.FAILED),
                deliveryRepository.oldestDueCreatedAt(tenantId, DeliveryStatus.PENDING, now));
    }

    /**
     * Records one failed attempt: terminal FAILED once the attempt budget is
     * spent, otherwise PENDING with an exponential backoff
     * (2m, 4m, 8m, 16m for attempts 1–4 under the default cap of 5).
     */
    private void applyFailure(WebhookDelivery delivery, Instant now, String error) {
        delivery.setLastError(truncate(error));
        if (delivery.getAttemptCount() >= MAX_ATTEMPTS) {
            delivery.setStatus(DeliveryStatus.FAILED);
            delivery.setNextAttemptAt(null);
        } else {
            delivery.setStatus(DeliveryStatus.PENDING);
            long backoffMinutes = 1L << Math.max(1, delivery.getAttemptCount());
            delivery.setNextAttemptAt(now.plus(Duration.ofMinutes(backoffMinutes)));
        }
    }

    /**
     * URL rule: absolute http/https with a host; http only on loopback;
     * https only to public addresses (payloads must not cross the network in
     * cleartext, and the receiver must not be a loopback/private/link-local/
     * internal host reachable from this server — SSRF H-4). An https host
     * that cannot be resolved fails closed. IP-literal hosts resolve without
     * DNS traffic via {@link InetAddress#getAllByName}.
     */
    static String validateTargetUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw validation("targetUrl is required.");
        }
        String url = rawUrl.trim();
        if (url.length() > MAX_TARGET_URL_LENGTH) {
            throw validation("targetUrl exceeds " + MAX_TARGET_URL_LENGTH + " characters.");
        }
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw validation("targetUrl is not a valid URI.");
        }
        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw validation("targetUrl must use https (http is allowed only for localhost).");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw validation("targetUrl must contain a host.");
        }
        if ("http".equals(scheme)) {
            if (!LOOPBACK_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
                throw validation("targetUrl must use https (http is allowed only for localhost).");
            }
            return url;
        }
        // https branch: loopback hostnames are rejected outright, then every
        // resolved address must be public (checked by the seam below).
        if (LOOPBACK_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
            throw validation("targetUrl must use a public https host "
                    + "(loopback, private, link-local and multicast targets are not allowed).");
        }
        InetAddress[] resolved;
        try {
            resolved = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw validation("targetUrl host cannot be resolved: " + host);
        }
        assertPublicTargetAddresses(resolved);
        return url;
    }

    /**
     * Testable seam: rejects when {@code addresses} is null/empty (fail
     * closed — nothing resolved, nothing public) or when ANY address is
     * loopback, site-local (private), link-local, any-local, or multicast.
     * The JDK predicates miss two non-public ranges, checked additionally
     * by explicit byte prefixes in {@link #hasNonPublicBytePrefix}: IPv6
     * unique-local {@code fc00::/7} and IPv4 shared/CGNAT
     * {@code 100.64.0.0/10} (fix round 1, I-1). Package-private static so
     * unit tests can inject fake resolutions without depending on DNS.
     */
    static void assertPublicTargetAddresses(InetAddress[] addresses) {
        if (addresses == null || addresses.length == 0) {
            throw validation("targetUrl host cannot be resolved to a public address.");
        }
        for (InetAddress address : addresses) {
            if (address == null
                    || address.isLoopbackAddress()
                    || address.isSiteLocalAddress()
                    || address.isLinkLocalAddress()
                    || address.isAnyLocalAddress()
                    || address.isMulticastAddress()
                    || hasNonPublicBytePrefix(address)) {
                throw validation("targetUrl must resolve only to public addresses "
                        + "(loopback, private, link-local, any-local, multicast, "
                        + "IPv6 unique-local and shared/CGNAT targets are not allowed).");
            }
        }
    }

    /**
     * Explicit deny prefixes the JDK {@code InetAddress} predicates miss:
     * IPv6 unique-local {@code fc00::/7} (RFC 4193 — first byte with the low
     * bit masked off is {@code 0xFC}) and IPv4 shared/CGNAT
     * {@code 100.64.0.0/10} (RFC 6598 — first octet 100, second octet's top
     * two bits {@code 01}). Handles the 4-byte Inet4 form, the 16-byte
     * Inet6 form, and the IPv4-mapped IPv6 form ({@code ::ffff:a.b.c.d}):
     * for the mapped form the embedded last four bytes are re-checked
     * against the IPv4 predicates plus CGNAT, because the predicates ran
     * on the Inet6 shape miss them (e.g. raw {@code ::ffff:10.0.0.1} reports
     * every predicate false). {@code getByName} normalizes mapped literals
     * to Inet4 on this JDK, but the raw Inet6 shape is still caught
     * defensively. Any other address length simply has no prefix match.
     */
    private static boolean hasNonPublicBytePrefix(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (bytes == null) {
            return false;
        }
        if (bytes.length == 4) {
            return isCgnat(bytes, 0);
        }
        if (bytes.length == 16) {
            if ((bytes[0] & 0xFE) == 0xFC) {
                return true;
            }
            if (isIpv4Mapped(bytes)) {
                byte[] embeddedBytes = {bytes[12], bytes[13], bytes[14], bytes[15]};
                InetAddress embedded;
                try {
                    embedded = InetAddress.getByAddress(embeddedBytes);
                } catch (UnknownHostException e) {
                    return true;
                }
                return embedded.isLoopbackAddress()
                        || embedded.isSiteLocalAddress()
                        || embedded.isLinkLocalAddress()
                        || embedded.isAnyLocalAddress()
                        || embedded.isMulticastAddress()
                        || isCgnat(bytes, 12);
            }
        }
        return false;
    }

    /** IPv4-mapped IPv6 prefix {@code ::ffff:}: ten zero bytes, then {@code ff ff}. */
    private static boolean isIpv4Mapped(byte[] bytes) {
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return bytes[10] == (byte) 0xFF && bytes[11] == (byte) 0xFF;
    }

    /** RFC 6598 shared address space {@code 100.64.0.0/10} at {@code offset}. */
    private static boolean isCgnat(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) == 100 && (bytes[offset + 1] & 0xC0) == 0x40;
    }

    static String validateEventType(String rawEventType) {
        if (rawEventType == null || rawEventType.isBlank()) {
            throw validation("eventType is required.");
        }
        String eventType = rawEventType.trim();
        if (eventType.length() > MAX_EVENT_TYPE_LENGTH
                || !EVENT_TYPE_PATTERN.matcher(eventType).matches()) {
            throw validation("eventType must match [a-zA-Z][a-zA-Z0-9_\\-.]* and be at most "
                    + MAX_EVENT_TYPE_LENGTH + " characters (e.g. leave.requested).");
        }
        return eventType;
    }

    private String generateSecret() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static WebhookSubscriptionView toView(WebhookSubscription s) {
        return new WebhookSubscriptionView(
                s.getId(), s.getName(), s.getEventType(), s.getTargetUrl(),
                s.isActive(), s.getCreatedBy(), s.getCreatedAt(), s.getUpdatedAt());
    }

    private static WebhookDeliveryView toDeliveryView(WebhookDelivery d) {
        return new WebhookDeliveryView(
                d.getId(), d.getSubscriptionId(), d.getEventType(),
                d.getStatus() == null ? null : d.getStatus().name(),
                d.getAttemptCount(), d.getLastError(), d.getLastResponseStatus(),
                d.getLastAttemptAt(), d.getNextAttemptAt(), d.getDeliveredAt(), d.getCreatedAt());
    }

    private static void requireTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw validation("tenantId is required.");
        }
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_LAST_ERROR_LENGTH
                ? value
                : value.substring(0, MAX_LAST_ERROR_LENGTH);
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }
}
