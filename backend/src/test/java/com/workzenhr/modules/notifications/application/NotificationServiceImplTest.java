package com.workzenhr.modules.notifications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.notifications.domain.Notification;
import com.workzenhr.modules.notifications.domain.NotificationKind;
import com.workzenhr.modules.notifications.domain.NotificationPreference;
import com.workzenhr.modules.notifications.infrastructure.NotificationPreferenceRepository;
import com.workzenhr.modules.notifications.infrastructure.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationServiceImplTest {

    private NotificationRepository notificationRepository;
    private NotificationPreferenceRepository preferenceRepository;
    private NotificationServiceImpl service;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationRepository.class);
        preferenceRepository = mock(NotificationPreferenceRepository.class);
        service = new NotificationServiceImpl(notificationRepository, preferenceRepository);
    }

    private static Notification notification(String id, String userId) {
        Notification n = new Notification("tenant-1", userId, "Title " + id, "Body", "INFO", null);
        n.setId(id);
        return n;
    }

    @Test
    void listScopesToTenantAndUserAndUsesNonPaginatedShapeByDefault() {
        when(notificationRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("user-1"), any(Pageable.class)))
                .thenReturn(List.of(notification("n1", "user-1"), notification("n2", "user-1")));
        when(notificationRepository.countByTenantIdAndUserIdAndReadAtIsNull("tenant-1", "user-1"))
                .thenReturn(5L);

        NotificationListResult result = service.listNotifications(
                "tenant-1", "user-1", 12, null, null, null);

        assertEquals(2, result.rows().size());
        assertEquals("n1", result.rows().get(0).id());
        assertEquals(5L, result.unread());
        assertNull(result.total());
        assertNull(result.page());
        assertNull(result.pageSize());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(notificationRepository).findByTenantIdAndUserIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("user-1"), pageable.capture());
        assertEquals(0, pageable.getValue().getPageNumber());
        assertEquals(12, pageable.getValue().getPageSize());
        verify(notificationRepository).countByTenantIdAndUserIdAndReadAtIsNull("tenant-1", "user-1");
    }

    @Test
    void listUnreadOnlyPaginatedUsesUnreadRepoAndTotals() {
        when(notificationRepository.findByTenantIdAndUserIdAndReadAtIsNullOrderByCreatedAtDesc(
                eq("tenant-1"), eq("user-1"), any(Pageable.class)))
                .thenReturn(List.of(notification("n3", "user-1")));
        when(notificationRepository.countByTenantIdAndUserIdAndReadAtIsNull("tenant-1", "user-1"))
                .thenReturn(7L);

        NotificationListResult result = service.listNotifications(
                "tenant-1", "user-1", null, 2, 20, true);

        assertEquals(1, result.rows().size());
        assertEquals(7L, result.unread());
        assertEquals(7L, result.total());
        assertEquals(2, result.page());
        assertEquals(20, result.pageSize());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(notificationRepository).findByTenantIdAndUserIdAndReadAtIsNullOrderByCreatedAtDesc(
                eq("tenant-1"), eq("user-1"), pageable.capture());
        assertEquals(1, pageable.getValue().getPageNumber());
        assertEquals(20, pageable.getValue().getPageSize());
        verify(notificationRepository, never())
                .findByTenantIdAndUserIdOrderByCreatedAtDesc(any(), any(), any());
    }

    @Test
    void listClampsLimitAndPage() {
        when(notificationRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(
                any(), any(), any(Pageable.class))).thenReturn(List.of());
        when(notificationRepository.countByTenantIdAndUserIdAndReadAtIsNull(any(), any())).thenReturn(0L);
        when(notificationRepository.countByTenantIdAndUserId("tenant-1", "user-1")).thenReturn(100L);

        NotificationListResult result = service.listNotifications(
                "tenant-1", "user-1", 500, 0, null, null);

        assertEquals(1, result.page());
        assertEquals(50, result.pageSize());
        assertEquals(100L, result.total());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(notificationRepository).findByTenantIdAndUserIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("user-1"), pageable.capture());
        assertEquals(0, pageable.getValue().getPageNumber());
        assertEquals(50, pageable.getValue().getPageSize());
    }

    @Test
    void markReadOtherUsersNotificationIsNotFound() {
        when(notificationRepository.findByIdAndTenantIdAndUserId("n-other", "tenant-1", "user-1"))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.markAsRead("tenant-1", "user-1", "n-other"));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
        verify(notificationRepository, never()).markAsRead(any(), any(), any(), any());
    }

    @Test
    void markReadUnreadDelegatesBulkUpdateScoped() {
        when(notificationRepository.findByIdAndTenantIdAndUserId("n1", "tenant-1", "user-1"))
                .thenReturn(Optional.of(notification("n1", "user-1")));
        when(notificationRepository.markAsRead(eq("n1"), eq("tenant-1"), eq("user-1"), any(Instant.class)))
                .thenReturn(1);

        MarkReadResult result = service.markAsRead("tenant-1", "user-1", "n1");

        assertTrue(result.ok());
        verify(notificationRepository).markAsRead(eq("n1"), eq("tenant-1"), eq("user-1"), any(Instant.class));
    }

    @Test
    void markReadAlreadyReadIsIdempotent() {
        Notification read = notification("n1", "user-1");
        read.setReadAt(Instant.now());
        when(notificationRepository.findByIdAndTenantIdAndUserId("n1", "tenant-1", "user-1"))
                .thenReturn(Optional.of(read));

        MarkReadResult result = service.markAsRead("tenant-1", "user-1", "n1");

        assertTrue(result.ok());
        verify(notificationRepository, never()).markAsRead(any(), any(), any(), any());
    }

    @Test
    void markAllReadReturnsRepoCount() {
        when(notificationRepository.markAllAsRead(eq("tenant-1"), eq("user-1"), any(Instant.class)))
                .thenReturn(3);

        MarkAllReadResult result = service.markAllAsRead("tenant-1", "user-1");

        assertTrue(result.ok());
        assertEquals(3L, result.updated());
        verify(notificationRepository).markAllAsRead(eq("tenant-1"), eq("user-1"), any(Instant.class));
    }

    @Test
    void getPreferencesDefaultsAllEnabledWhenNoRow() {
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-1"))
                .thenReturn(Optional.empty());

        NotificationPreferenceResult result = service.getPreferences("tenant-1", "user-1");

        assertEquals(NotificationKind.allNames(), result.kinds());
        assertEquals(10, result.prefs().size());
        assertTrue(result.prefs().entrySet().stream()
                .filter(entry -> !NotificationServiceImpl.DAILY_DIGEST.equals(entry.getKey()))
                .allMatch(entry -> Boolean.TRUE.equals(entry.getValue())));
        assertEquals(Boolean.FALSE, result.prefs().get(NotificationServiceImpl.DAILY_DIGEST));
    }

    @Test
    void updatePreferencesStoresDailyDigestChoice() {
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-1"))
                .thenReturn(Optional.empty());
        when(preferenceRepository.save(any(NotificationPreference.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        NotificationPreferenceResult result = service.updatePreferences(
                "tenant-1", "user-1",
                new UpdateNotificationPreferencesRequest(
                        Map.of(NotificationServiceImpl.DAILY_DIGEST, true)));

        assertEquals(Boolean.TRUE, result.prefs().get(NotificationServiceImpl.DAILY_DIGEST));
        ArgumentCaptor<NotificationPreference> captor =
                ArgumentCaptor.forClass(NotificationPreference.class);
        verify(preferenceRepository).save(captor.capture());
        assertEquals("{\"DAILY_DIGEST\":true}", captor.getValue().getPrefs());
    }

    @Test
    void getPreferencesMergesStoredOverDefaults() {
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-1"))
                .thenReturn(Optional.of(new NotificationPreference(
                        "tenant-1", "user-1", "{\"LEAVE\":false,\"INFO\":true}")));

        NotificationPreferenceResult result = service.getPreferences("tenant-1", "user-1");

        assertEquals(Boolean.FALSE, result.prefs().get("LEAVE"));
        assertEquals(Boolean.TRUE, result.prefs().get("INFO"));
        assertEquals(Boolean.TRUE, result.prefs().get("PAYROLL"));
    }

    @Test
    void updatePreferencesCreatesRowWhenMissing() {
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-1"))
                .thenReturn(Optional.empty());
        when(preferenceRepository.save(any(NotificationPreference.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        NotificationPreferenceResult result = service.updatePreferences(
                "tenant-1", "user-1",
                new UpdateNotificationPreferencesRequest(Map.of("LEAVE", false)));

        ArgumentCaptor<NotificationPreference> captor =
                ArgumentCaptor.forClass(NotificationPreference.class);
        verify(preferenceRepository).save(captor.capture());
        NotificationPreference saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("user-1", saved.getUserId());
        assertEquals("{\"LEAVE\":false}", saved.getPrefs());
        assertEquals(Boolean.FALSE, result.prefs().get("LEAVE"));
        assertEquals(Boolean.TRUE, result.prefs().get("INFO"));
        assertEquals(NotificationKind.allNames(), result.kinds());
    }

    @Test
    void updatePreferencesMergesOverStoredRow() {
        NotificationPreference existing = new NotificationPreference(
                "tenant-1", "user-1", "{\"INFO\":false}");
        existing.setId("pref-1");
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-1"))
                .thenReturn(Optional.of(existing));
        when(preferenceRepository.save(any(NotificationPreference.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        NotificationPreferenceResult result = service.updatePreferences(
                "tenant-1", "user-1",
                new UpdateNotificationPreferencesRequest(Map.of("LEAVE", false)));

        verify(preferenceRepository).save(existing);
        assertEquals(Boolean.FALSE, result.prefs().get("INFO"));
        assertEquals(Boolean.FALSE, result.prefs().get("LEAVE"));
        assertEquals(Boolean.TRUE, result.prefs().get("PAYROLL"));
        assertTrue(existing.getPrefs().contains("\"INFO\":false"));
        assertTrue(existing.getPrefs().contains("\"LEAVE\":false"));
    }

    @Test
    void updatePreferencesRejectsUnknownKind() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.updatePreferences(
                "tenant-1", "user-1",
                new UpdateNotificationPreferencesRequest(Map.of("BOGUS", true))));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
        verify(preferenceRepository, never()).save(any(NotificationPreference.class));
    }

    @Test
    void updatePreferencesRejectsNullPrefs() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.updatePreferences(
                "tenant-1", "user-1", new UpdateNotificationPreferencesRequest(null)));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertFalse(ex.getMessage().isBlank());
        verify(preferenceRepository, never()).save(any(NotificationPreference.class));
    }
}
