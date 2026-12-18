package com.workzenhr.modules.notifications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.application.TenantPermissions;
import com.workzenhr.modules.notifications.webhook.application.CreateWebhookSubscriptionRequest;
import com.workzenhr.modules.notifications.webhook.application.WebhookDeliveryHealth;
import com.workzenhr.modules.notifications.webhook.application.WebhookDeliveryView;
import com.workzenhr.modules.notifications.webhook.application.WebhookService;
import com.workzenhr.modules.notifications.webhook.application.WebhookSubscriptionCreated;
import com.workzenhr.modules.notifications.webhook.application.WebhookSubscriptionView;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Webhook subscription management for the signed-in tenant (Wave B6).
 * Tenant and actor come from the authenticated session via
 * {@link CurrentUserProvider} (never from the request), mirroring
 * {@link NotificationsController}'s session derivation;
 * {@code createdBy} is the session user id.
 *
 * <p><b>Permission decision (reads included):</b> every route — reads as
 * well as mutations — requires {@code notifications:manage_webhooks}.
 * {@code NotificationsController}'s reads need no named permission because
 * they serve only the caller's own inbox; this surface is tenant
 * integration configuration (receiver URLs, delivery errors), not
 * per-user data, so a signed-in EMPLOYEE must not list it. No separate
 * read permission exists in this slice: the one permission gates the whole
 * surface, exactly as {@code audit:read} gates the audit-log read and
 * {@code settings:manage} gates the settings mutation. OWNER's {@code "*"}
 * passes via {@code requireTenantUser(permission)}.
 *
 * <p><b>Secret:</b> the signing secret is returned exactly once, in the
 * create response ({@link WebhookSubscriptionCreated}); list/disable views
 * have no secret component. Foreign-tenant ids are indistinguishable from
 * missing ones (service-layer 404) on disable and deliveries.
 */
@RestController
@RequestMapping("/api/v1/tenant/notifications/webhooks")
@Validated
public class WebhookController {

    private final WebhookService webhookService;
    private final CurrentUserProvider currentUserProvider;

    public WebhookController(WebhookService webhookService,
                             CurrentUserProvider currentUserProvider) {
        this.webhookService = webhookService;
        this.currentUserProvider = currentUserProvider;
    }

    /** POST — create a subscription; the signing secret is returned ONCE here. */
    @PostMapping
    public ApiResponse<WebhookSubscriptionCreated> createSubscription(
            @RequestBody CreateWebhookSubscriptionRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(
                TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS);
        return ApiResponse.ok(webhookService.createSubscription(
                actor.tenantId(), actor.userId(), request));
    }

    /** GET — tenant-scoped list, newest first. Never includes signing secrets. */
    @GetMapping
    public ApiResponse<List<WebhookSubscriptionView>> listSubscriptions() {
        CurrentUser actor = currentUserProvider.requireTenantUser(
                TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS);
        return ApiResponse.ok(webhookService.listSubscriptions(actor.tenantId()));
    }

    /** POST /{id}/disable — idempotent; foreign-tenant ids are 404. */
    @PostMapping("/{id}/disable")
    public ApiResponse<WebhookSubscriptionView> disableSubscription(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(
                TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS);
        return ApiResponse.ok(webhookService.disableSubscription(actor.tenantId(), id));
    }

    /** GET /{id}/deliveries?limit= — recent deliveries, newest first (health only, no payloads). */
    @GetMapping("/{id}/deliveries")
    public ApiResponse<List<WebhookDeliveryView>> listDeliveries(
            @PathVariable String id,
            @RequestParam(required = false) @Min(1) @Max(200) Integer limit) {
        CurrentUser actor = currentUserProvider.requireTenantUser(
                TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS);
        return ApiResponse.ok(webhookService.listDeliveries(
                actor.tenantId(), id, limit == null ? 0 : limit));
    }

    /** GET /deliveries/health — per-state counts + oldest due row (backlog alerting). */
    @GetMapping("/deliveries/health")
    public ApiResponse<WebhookDeliveryHealth> deliveryHealth() {
        CurrentUser actor = currentUserProvider.requireTenantUser(
                TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS);
        return ApiResponse.ok(webhookService.health(actor.tenantId()));
    }

    /** POST /{id}/deliveries/{deliveryId}/retry — dead-letter recovery for one FAILED row. */
    @PostMapping("/{id}/deliveries/{deliveryId}/retry")
    public ApiResponse<WebhookDeliveryView> retryDelivery(
            @PathVariable String id, @PathVariable String deliveryId) {
        CurrentUser actor = currentUserProvider.requireTenantUser(
                TenantPermissions.NOTIFICATIONS_MANAGE_WEBHOOKS);
        return ApiResponse.ok(webhookService.retryDelivery(actor.tenantId(), id, deliveryId));
    }
}
