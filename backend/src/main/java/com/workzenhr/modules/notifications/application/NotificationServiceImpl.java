package com.workzenhr.modules.notifications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.notifications.domain.Notification;
import com.workzenhr.modules.notifications.domain.NotificationKind;
import com.workzenhr.modules.notifications.domain.NotificationPreference;
import com.workzenhr.modules.notifications.infrastructure.NotificationPreferenceRepository;
import com.workzenhr.modules.notifications.infrastructure.NotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Self-scoped inbox + preferences — port of the TS routes under
 * {@code modules/notifications/api/notifications/}.
 * <p>
 * {@code tenantId}/{@code userId} arrive as explicit parameters (the
 * controller currently derives them from interim headers; the TS session
 * context wiring is a foundation concern) and every query is scoped by both.
 * Another user's notification id is reported as NOT_FOUND (404), exactly like
 * the TS {@code [id]/read} route. List shape duality, pagination clamps and
 * preference defaults mirror the TS routes verbatim — see
 * {@code docs/modules/notifications.md}.
 * <p>
 * Deferred (not faked here): email delivery (no mail sender in-tree) and the
 * TS maintenance-mode guard. Realtime push lives in
 * {@link NotificationStreamService} and is produced by
 * {@link NotificationDeliveryServiceImpl}.
 */
@Service
@Transactional(readOnly = true)
public class NotificationServiceImpl implements NotificationService {

    /**
     * Per-user daily digest preference (issue #117). Stored in the same prefs
     * map as kind toggles; the summary mail worker is not shipped yet, so this
     * only records the choice for when email delivery exists.
     */
    public static final String DAILY_DIGEST = "DAILY_DIGEST";

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;

    public NotificationServiceImpl(NotificationRepository notificationRepository,
                                   NotificationPreferenceRepository preferenceRepository) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
    }

    @Override
    public NotificationListResult listNotifications(String tenantId, String userId,
                                                    Integer limit, Integer page, Integer pageSize,
                                                    Boolean unreadOnly) {
        // TS rule: paginated iff page or unreadOnly is present.
        boolean paginated = page != null || unreadOnly != null;
        boolean unreadFilter = Boolean.TRUE.equals(unreadOnly);

        int effectivePage = paginated ? clamp(page, 1, Integer.MAX_VALUE, 1) : 1;
        int effectivePageSize;
        if (pageSize != null) {
            effectivePageSize = clamp(pageSize, 1, 100, 15);
        } else if (limit != null) {
            effectivePageSize = clamp(limit, 1, 50, 15);
        } else {
            effectivePageSize = 15;
        }

        Pageable pageable = PageRequest.of(effectivePage - 1, effectivePageSize);
        List<Notification> found = unreadFilter
                ? notificationRepository.findByTenantIdAndUserIdAndReadAtIsNullOrderByCreatedAtDesc(
                        tenantId, userId, pageable)
                : notificationRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(
                        tenantId, userId, pageable);
        List<NotificationDTO> rows = (found == null ? List.<Notification>of() : found)
                .stream().map(NotificationServiceImpl::toDto).toList();

        long unread = notificationRepository.countByTenantIdAndUserIdAndReadAtIsNull(tenantId, userId);
        if (!paginated) {
            return new NotificationListResult(rows, unread, null, null, null);
        }
        long total = unreadFilter
                ? unread
                : notificationRepository.countByTenantIdAndUserId(tenantId, userId);
        return new NotificationListResult(rows, unread, total, effectivePage, effectivePageSize);
    }

    @Override
    @Transactional
    public MarkReadResult markAsRead(String tenantId, String userId, String notificationId) {
        Notification notification = notificationRepository
                .findByIdAndTenantIdAndUserId(notificationId, tenantId, userId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.NOT_FOUND, 404, "Notification not found."));
        if (notification.getReadAt() == null) {
            notificationRepository.markAsRead(notificationId, tenantId, userId, Instant.now());
        }
        return new MarkReadResult(true);
    }

    @Override
    @Transactional
    public MarkAllReadResult markAllAsRead(String tenantId, String userId) {
        int updated = notificationRepository.markAllAsRead(tenantId, userId, Instant.now());
        return new MarkAllReadResult(true, updated);
    }

    @Override
    public NotificationPreferenceResult getPreferences(String tenantId, String userId) {
        Map<String, Boolean> stored = preferenceRepository
                .findByTenantIdAndUserId(tenantId, userId)
                .map(row -> knownOnly(NotificationPreferenceJson.parseStored(row.getPrefs())))
                .orElseGet(LinkedHashMap::new);
        return new NotificationPreferenceResult(withDefaults(stored), NotificationKind.allNames());
    }

    @Override
    @Transactional
    public NotificationPreferenceResult updatePreferences(String tenantId, String userId,
                                                          UpdateNotificationPreferencesRequest request) {
        if (request == null || request.prefs() == null) {
            throw new BusinessException(
                    ErrorCodes.VALIDATION_FAILED, 400, "prefs are required.");
        }
        for (Map.Entry<String, Boolean> entry : request.prefs().entrySet()) {
            if (!isKnownPreference(entry.getKey())) {
                throw new BusinessException(
                        ErrorCodes.VALIDATION_FAILED, 400,
                        "Unknown notification kind: " + entry.getKey());
            }
            if (entry.getValue() == null) {
                throw new BusinessException(
                        ErrorCodes.VALIDATION_FAILED, 400,
                        "Preference value for kind " + entry.getKey() + " is required.");
            }
        }

        NotificationPreference existing = preferenceRepository
                .findByTenantIdAndUserId(tenantId, userId).orElse(null);
        Map<String, Boolean> merged = existing == null
                ? new LinkedHashMap<>()
                : knownOnly(NotificationPreferenceJson.parseStored(existing.getPrefs()));
        merged.putAll(request.prefs());

        String prefsJson = NotificationPreferenceJson.toJson(merged);
        if (existing != null) {
            existing.setPrefs(prefsJson);
            preferenceRepository.save(existing);
        } else {
            preferenceRepository.save(new NotificationPreference(tenantId, userId, prefsJson));
        }
        return new NotificationPreferenceResult(withDefaults(merged), NotificationKind.allNames());
    }

    private static NotificationDTO toDto(Notification n) {
        return new NotificationDTO(
                n.getId(), n.getTitle(), n.getBody(), n.getKind(), n.getLink(),
                n.getReadAt(), n.getCreatedAt());
    }

    private static int clamp(Integer value, int min, int max, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static Map<String, Boolean> withDefaults(Map<String, Boolean> stored) {
        Map<String, Boolean> prefs = new LinkedHashMap<>();
        for (NotificationKind kind : NotificationKind.values()) {
            prefs.put(kind.name(), Boolean.TRUE);
        }
        prefs.put(DAILY_DIGEST, Boolean.FALSE);
        prefs.putAll(stored);
        return prefs;
    }

    private static Map<String, Boolean> knownOnly(Map<String, Boolean> parsed) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (Map.Entry<String, Boolean> entry : parsed.entrySet()) {
            if (isKnownPreference(entry.getKey())) {
                out.put(entry.getKey(), entry.getValue());
            }
        }
        return out;
    }

    private static boolean isKnownPreference(String key) {
        return NotificationKind.isKnown(key) || DAILY_DIGEST.equals(key);
    }
}
