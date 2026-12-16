package com.workzenhr.modules.notifications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import java.util.Optional;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.notifications.application.MarkAllReadResult;
import com.workzenhr.modules.notifications.application.MarkReadResult;
import com.workzenhr.modules.notifications.application.NotificationListResult;
import com.workzenhr.modules.notifications.application.NotificationPreferenceResult;
import com.workzenhr.modules.notifications.application.NotificationService;
import com.workzenhr.modules.notifications.application.NotificationStreamService;
import com.workzenhr.modules.notifications.application.UpdateNotificationPreferencesRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Notification centre for the signed-in user. Tenant and user id come from the
 * authenticated session (master prompt §5.1/§8), so a caller can only read and
 * mutate their own notifications; the X-Tenant-Id / X-User-Id headers are gone.
 *
 * <p>Realtime: {@code GET /stream} opens a {@code text/event-stream} for the
 * signed-in user only (session-derived {@code (tenantId,userId)} like every
 * other route here) and pushes {@code notification} events after the producer
 * persisted the row. Per-user stream caps, a 10-minute lifetime and a 25s
 * heartbeat live in {@link NotificationStreamService}.
 *
 * <p>Maintenance parity (TS {@code assertNotMaintenance}): while the platform
 * maintenance flag is on, the mutating routes (mark-read, read-all, preference
 * update) are refused with the platform's maintenance message. Reads — the
 * inbox and the SSE stream — stay available so a signed-in user can still see
 * why the app is read-only. Wildcard ({@code *}) holders bypass, matching the
 * tenant-settings gate.
 */
@RestController
@RequestMapping("/api/v1/tenant/notifications")
@Validated
public class NotificationsController {

    private final NotificationService notificationService;
    private final NotificationStreamService streamService;
    private final CurrentUserProvider currentUserProvider;
    private final PlatformSettingsPort platformSettingsPort;

    public NotificationsController(NotificationService notificationService,
                                   NotificationStreamService streamService,
                                   CurrentUserProvider currentUserProvider,
                                   PlatformSettingsPort platformSettingsPort) {
        this.notificationService = notificationService;
        this.streamService = streamService;
        this.currentUserProvider = currentUserProvider;
        this.platformSettingsPort = platformSettingsPort;
    }

    /** GET ?limit= | ?page=&pageSize=&unreadOnly= — newest first + unread count. */
    @GetMapping
    public ApiResponse<NotificationListResult> listNotifications(
            @RequestParam(required = false) @Min(1) @Max(50) Integer limit,
            @RequestParam(required = false) @Min(1) Integer page,
            @RequestParam(required = false) @Min(1) @Max(100) Integer pageSize,
            @RequestParam(required = false) Boolean unreadOnly) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(notificationService.listNotifications(
                actor.tenantId(), actor.userId(), limit, page, pageSize, unreadOnly));
    }

    /** POST /{id}/read — mark one of the caller's own notifications as read. */
    @PostMapping("/{id}/read")
    public ApiResponse<MarkReadResult> markAsRead(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        requireNotInMaintenance(actor);
        return ApiResponse.ok(notificationService.markAsRead(actor.tenantId(), actor.userId(), id));
    }

    /** POST /read-all — mark all of the caller's unread notifications as read. */
    @PostMapping("/read-all")
    public ApiResponse<MarkAllReadResult> markAllAsRead() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        requireNotInMaintenance(actor);
        return ApiResponse.ok(notificationService.markAllAsRead(actor.tenantId(), actor.userId()));
    }

    /** GET /preferences — caller's per-kind prefs merged over all-enabled defaults. */
    @GetMapping("/preferences")
    public ApiResponse<NotificationPreferenceResult> getPreferences() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(notificationService.getPreferences(actor.tenantId(), actor.userId()));
    }

    /** PUT /preferences — merge {prefs} over stored prefs for the caller. */
    @PutMapping("/preferences")
    public ApiResponse<NotificationPreferenceResult> updatePreferences(
            @Valid @RequestBody UpdateNotificationPreferencesRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        requireNotInMaintenance(actor);
        return ApiResponse.ok(notificationService.updatePreferences(
                actor.tenantId(), actor.userId(), request));
    }

    /** TS {@code assertNotMaintenance}: mutating routes are refused while maintenance is on. */
    private void requireNotInMaintenance(CurrentUser actor) {
        boolean maintenance;
        String message;
        try {
            Optional<PlatformSettingsData> settings =
                    platformSettingsPort == null ? Optional.empty() : platformSettingsPort.currentSettings();
            PlatformSettingsData data = settings == null ? null : settings.orElse(null);
            maintenance = data != null && Boolean.TRUE.equals(data.maintenanceEnabled());
            message = data == null ? null : data.maintenanceMessage();
        } catch (RuntimeException e) {
            // Best-effort read: an unavailable settings source must not block users.
            return;
        }
        if (!maintenance) {
            return;
        }
        if (actor.permissions() != null && actor.permissions().contains("*")) {
            return;
        }
        throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                message != null && !message.isBlank()
                        ? message
                        : "Notifications are temporarily read-only during maintenance.");
    }

    /**
     * GET /stream — server-sent events for the caller only.
     *
     * <p>The identity is resolved from the session <em>before</em> the stream
     * opens (an unauthenticated caller gets the normal 401 envelope, never a
     * half-open stream), the emitter is registered under that user's
     * {@code (tenantId,userId)} key, and producers push only to those keys —
     * so tenant/user isolation holds exactly as it does for the inbox reads.
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return streamService.subscribe(actor.tenantId(), actor.userId());
    }
}
