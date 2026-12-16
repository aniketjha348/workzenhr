package com.workzenhr.modules.notifications.application;

import com.workzenhr.modules.auth.domain.TenantRole;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.notifications.domain.Notification;
import com.workzenhr.modules.notifications.domain.NotificationPreference;
import com.workzenhr.modules.notifications.infrastructure.NotificationPreferenceRepository;
import com.workzenhr.modules.notifications.infrastructure.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationDeliveryServiceImplTest {

    private NotificationRepository notificationRepository;
    private NotificationPreferenceRepository preferenceRepository;
    private TenantUserRepository tenantUserRepository;
    private TenantRoleRepository tenantRoleRepository;
    private NotificationStreamService streamService;
    private NotificationDeliveryServiceImpl service;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationRepository.class);
        preferenceRepository = mock(NotificationPreferenceRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        tenantRoleRepository = mock(TenantRoleRepository.class);
        streamService = mock(NotificationStreamService.class);
        service = new NotificationDeliveryServiceImpl(
                notificationRepository, preferenceRepository, tenantUserRepository,
                tenantRoleRepository, streamService);
        when(notificationRepository.save(any(Notification.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private static TenantUser user(String tenantId, String userId, String employeeId) {
        TenantUser user = new TenantUser();
        user.setId(userId);
        user.setTenantId(tenantId);
        user.setEmployeeId(employeeId);
        user.setStatus("ACTIVE");
        return user;
    }

    private NotifyEmployeeUserRequest request(String kind, String link, String excludeUserId) {
        return new NotifyEmployeeUserRequest(
                "tenant-1", "emp-1", "Leave approved", "Enjoy your time off",
                kind, link, excludeUserId);
    }

    private void stubEmployeeUser(TenantUser userToReturn) {
        when(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull("emp-1"))
                .thenReturn(Optional.ofNullable(userToReturn));
    }

    private static NotifyPermissionHoldersRequest holdersRequest(String excludeUserId) {
        return new NotifyPermissionHoldersRequest(
                "tenant-1", "leave:approve", "Leave requested", "Please review",
                "LEAVE", "/leave/42", excludeUserId);
    }

    private void stubTenantUsers(TenantUser... users) {
        when(tenantUserRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("tenant-1"))
                .thenReturn(List.of(users));
    }

    // ---- employee-user path -------------------------------------------------

    @Test
    void notifyEmployeeUserCreatesRowForResolvedUserWithTsDefaults() {
        stubEmployeeUser(user("tenant-1", "user-9", "emp-1"));
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-9"))
                .thenReturn(Optional.of(new NotificationPreference("tenant-1", "user-9", "{}")));

        service.notifyEmployeeUser(request(null, null, "actor-1"));

        verify(tenantUserRepository).findByEmployeeIdAndDeletedAtIsNull("emp-1");
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        Notification saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("user-9", saved.getUserId());
        assertEquals("Leave approved", saved.getTitle());
        assertEquals("Enjoy your time off", saved.getBody());
        assertEquals("SYSTEM", saved.getKind());
        assertEquals("#/app/ess", saved.getLink());
        assertNull(saved.getReadAt());
        assertNotNull(saved.getCreatedAt());
        // persist-then-push: the row is written first, then the push happens.
        verify(streamService).publish(eq("tenant-1"), eq("user-9"), any(NotificationDTO.class));
    }

    @Test
    void notifyEmployeeUserUsesExplicitKindAndLink() {
        stubEmployeeUser(user("tenant-1", "user-9", "emp-1"));
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-9"))
                .thenReturn(Optional.of(new NotificationPreference(
                        "tenant-1", "user-9", "{\"SYSTEM\":false}")));

        service.notifyEmployeeUser(request("LEAVE", "/leave/42", "actor-1"));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        assertEquals("LEAVE", captor.getValue().getKind());
        assertEquals("/leave/42", captor.getValue().getLink());
    }

    @Test
    void notifyEmployeeUserSkipsWhenKindMuted() {
        stubEmployeeUser(user("tenant-1", "user-9", "emp-1"));
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-9"))
                .thenReturn(Optional.of(new NotificationPreference(
                        "tenant-1", "user-9", "{ \"SYSTEM\" : false }")));

        service.notifyEmployeeUser(request(null, null, null));

        verify(notificationRepository, never()).save(any(Notification.class));
        verifyNoInteractions(streamService);
    }

    @Test
    void notifyEmployeeUserSkipsExcludedActor() {
        stubEmployeeUser(user("tenant-1", "user-9", "emp-1"));

        service.notifyEmployeeUser(request(null, null, "user-9"));

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void notifyEmployeeUserSkipsWhenNoLoginLinked() {
        stubEmployeeUser(null);

        service.notifyEmployeeUser(request(null, null, null));

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void notifyEmployeeUserSkipsWhenUserBelongsToAnotherTenant() {
        stubEmployeeUser(user("tenant-2", "user-9", "emp-1"));

        service.notifyEmployeeUser(request(null, null, null));

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void notifyEmployeeUserIgnoresIncompleteRequests() {
        service.notifyEmployeeUser(null);
        service.notifyEmployeeUser(new NotifyEmployeeUserRequest(" ", "emp-1", "t", "b", null, null, null));
        service.notifyEmployeeUser(new NotifyEmployeeUserRequest("tenant-1", "  ", "t", "b", null, null, null));

        verifyNoInteractions(tenantUserRepository);
    }

    // ---- permission-holder path --------------------------------------------

    @Test
    void notifyPermissionHoldersWritesOnlyToActiveHoldersOfThePermission() {
        TenantUser hrAdmin = user("tenant-1", "user-hr", null);
        hrAdmin.setRole("HR_ADMIN"); // holds leave:approve through the built-in table
        TenantUser employee = user("tenant-1", "user-emp", null);
        employee.setRole("EMPLOYEE"); // does not hold leave:approve
        TenantUser disabled = user("tenant-1", "user-off", null);
        disabled.setRole("HR_ADMIN");
        disabled.setStatus("DISABLED");
        stubTenantUsers(hrAdmin, employee, disabled);

        service.notifyPermissionHolders(holdersRequest("actor-1"));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals("user-hr", captor.getValue().getUserId());
        assertEquals("Leave requested", captor.getValue().getTitle());
        assertEquals("LEAVE", captor.getValue().getKind());
        assertEquals("/leave/42", captor.getValue().getLink());
        verify(streamService).publish(eq("tenant-1"), eq("user-hr"), any(NotificationDTO.class));
    }

    @Test
    void notifyPermissionHoldersGivesOwnerWildcardAndExcludesActor() {
        TenantUser owner = user("tenant-1", "user-owner", null);
        owner.setRole("OWNER");
        TenantUser hrAdmin = user("tenant-1", "user-hr", null);
        hrAdmin.setRole("HR_ADMIN");
        stubTenantUsers(owner, hrAdmin);

        service.notifyPermissionHolders(holdersRequest("user-owner"));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals("user-hr", captor.getValue().getUserId());
    }

    @Test
    void notifyPermissionHoldersHonoursCustomRoleGrants() {
        TenantUser custom = user("tenant-1", "user-custom", null);
        custom.setRole("CUSTOM");
        custom.setCustomRoleId("role-1");
        TenantUser customWithout = user("tenant-1", "user-custom-2", null);
        customWithout.setRole("CUSTOM");
        customWithout.setCustomRoleId("role-2");
        stubTenantUsers(custom, customWithout);

        TenantRole grantsApproval = new TenantRole();
        grantsApproval.setId("role-1");
        grantsApproval.setTenantId("tenant-1");
        grantsApproval.setPermissions("[\"leave:approve\"]");
        TenantRole unrelated = new TenantRole();
        unrelated.setId("role-2");
        unrelated.setTenantId("tenant-1");
        unrelated.setPermissions("[\"reports:read\"]");
        when(tenantRoleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-1", "tenant-1"))
                .thenReturn(Optional.of(grantsApproval));
        when(tenantRoleRepository.findByIdAndTenantIdAndDeletedAtIsNull("role-2", "tenant-1"))
                .thenReturn(Optional.of(unrelated));

        service.notifyPermissionHolders(holdersRequest(null));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals("user-custom", captor.getValue().getUserId());
        // one lookup per distinct custom role, never per user
        verify(tenantRoleRepository, times(1)).findByIdAndTenantIdAndDeletedAtIsNull("role-1", "tenant-1");
        verify(tenantRoleRepository, times(1)).findByIdAndTenantIdAndDeletedAtIsNull("role-2", "tenant-1");
    }

    @Test
    void notifyPermissionHoldersSkipsMutedRecipients() {
        TenantUser hrAdmin = user("tenant-1", "user-hr", null);
        hrAdmin.setRole("HR_ADMIN");
        TenantUser hrManager = user("tenant-1", "user-hrm", null);
        hrManager.setRole("HR_MANAGER");
        stubTenantUsers(hrAdmin, hrManager);
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-hr"))
                .thenReturn(Optional.of(new NotificationPreference(
                        "tenant-1", "user-hr", "{\"LEAVE\":false}")));
        when(preferenceRepository.findByTenantIdAndUserId("tenant-1", "user-hrm"))
                .thenReturn(Optional.empty());

        service.notifyPermissionHolders(holdersRequest(null));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals("user-hrm", captor.getValue().getUserId());
    }

    @Test
    void notifyPermissionHoldersNoOpsOnIncompleteRequests() {
        service.notifyPermissionHolders(null);
        service.notifyPermissionHolders(new NotifyPermissionHoldersRequest(
                null, "leave:approve", "t", "b", null, null, null));
        service.notifyPermissionHolders(new NotifyPermissionHoldersRequest(
                "tenant-1", " ", "t", "b", null, null, null));
        service.notifyPermissionHolders(new NotifyPermissionHoldersRequest(
                "tenant-1", "leave:approve", " ", "b", null, null, null));

        verify(tenantUserRepository, never())
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(anyString());
        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void notifyPermissionHoldersWithNoUsersWritesNothing() {
        when(tenantUserRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc("tenant-1"))
                .thenReturn(List.of());

        service.notifyPermissionHolders(holdersRequest(null));

        verify(notificationRepository, never()).save(any(Notification.class));
        verifyNoInteractions(streamService);
    }
}
