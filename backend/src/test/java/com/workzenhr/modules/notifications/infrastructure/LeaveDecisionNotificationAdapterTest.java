package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.notifications.domain.Notification;
import com.workzenhr.modules.notifications.domain.NotificationPreference;
import com.workzenhr.platform.tenant.LeaveDecisionNotificationPort.LeaveDecisionNotice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaveDecisionNotificationAdapterTest {

    private NotificationRepository notificationRepository;
    private NotificationPreferenceRepository preferenceRepository;
    private TenantUserRepository tenantUserRepository;
    private LeaveDecisionNotificationAdapter adapter;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationRepository.class);
        preferenceRepository = mock(NotificationPreferenceRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        adapter = new LeaveDecisionNotificationAdapter(
                notificationRepository, preferenceRepository, tenantUserRepository);
    }

    private static TenantUser user(String tenantId, String userId, String employeeId) {
        TenantUser user = new TenantUser();
        user.setId(userId);
        user.setTenantId(tenantId);
        user.setEmployeeId(employeeId);
        return user;
    }

    private static LeaveDecisionNotice approved() {
        return new LeaveDecisionNotice("tenant-1", "emp-1", "req-1", "APPROVED",
                "2026-01-05", "2026-01-09", 5, "Enjoy");
    }

    @Test
    void savesLeaveNotificationForResolvedUserWhenKindEnabled() {
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(user("tenant-1", "user-9", "emp-1")));
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-9"))
                .thenReturn(Optional.of(new NotificationPreference("tenant-1", "user-9", "{\"LEAVE\":true}")));
        when(notificationRepository.save(any(Notification.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        adapter.notifyLeaveDecision(approved());

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        Notification saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("user-9", saved.getUserId());
        assertEquals("LEAVE", saved.getKind());
        assertEquals("Leave request approved", saved.getTitle());
        assertEquals("#/app/leave", saved.getLink());
        assertNull(saved.getReadAt());
    }

    @Test
    void savesWhenNoPreferenceRowExists() {
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(user("tenant-1", "user-9", "emp-1")));
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-9"))
                .thenReturn(Optional.empty());

        adapter.notifyLeaveDecision(approved());

        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void skipsWhenLeaveKindDisabled() {
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(user("tenant-1", "user-9", "emp-1")));
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-9"))
                .thenReturn(Optional.of(new NotificationPreference(
                        "tenant-1", "user-9", "{ \"LEAVE\" : false }")));

        adapter.notifyLeaveDecision(approved());

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void skipsWhenNoLoginLinked() {
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.empty());

        adapter.notifyLeaveDecision(approved());

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void skipsWhenUserBelongsToAnotherTenant() {
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.of(user("tenant-2", "user-9", "emp-1")));

        adapter.notifyLeaveDecision(approved());

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void skipsNullOrIncompleteNotice() {
        adapter.notifyLeaveDecision(null);
        adapter.notifyLeaveDecision(new LeaveDecisionNotice("tenant-1", null, "req-1", "REJECTED",
                null, null, null, null));

        verify(notificationRepository, never()).save(any(Notification.class));
    }
}
