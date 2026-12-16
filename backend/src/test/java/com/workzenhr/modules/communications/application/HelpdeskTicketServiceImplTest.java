package com.workzenhr.modules.communications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.communications.domain.HelpdeskTicket;
import com.workzenhr.modules.communications.infrastructure.HelpdeskTicketRepository;
import com.workzenhr.platform.tenant.PermissionNotification;
import com.workzenhr.platform.tenant.PermissionNotificationPort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * Helpdesk rules mirror TS: per-tenant code = highest existing + 1 inside
 * the create transaction, scope=all silently falls back to own tickets
 * without helpdesk:manage, tenant-scoped reads are 404 outside the tenant,
 * and the patch state machine keeps the TS guard order with 409 conflicts
 * for invalid transitions.
 */
@ExtendWith(MockitoExtension.class)
class HelpdeskTicketServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";

    @Mock
    private HelpdeskTicketRepository ticketRepository;

    @Mock
    private TenantUserRepository tenantUserRepository;

    @Mock
    private PermissionNotificationPort permissionNotificationPort;

    private HelpdeskTicketServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new HelpdeskTicketServiceImpl(ticketRepository, tenantUserRepository, permissionNotificationPort);
    }

    private HelpdeskActorContext managerCtx() {
        return new HelpdeskActorContext(
                TENANT, "mgr@example.com", "HR", "mgr-user", null, List.of("helpdesk:manage"));
    }

    private HelpdeskActorContext requesterCtx() {
        return new HelpdeskActorContext(
                TENANT, "emp@example.com", "EMPLOYEE", "emp-user", EMPLOYEE, List.of("helpdesk:request"));
    }

    private HelpdeskTicket ticket(String id, String status, String requesterEmployeeId) {
        HelpdeskTicket ticket = new HelpdeskTicket();
        ticket.setId(id);
        ticket.setTenantId(TENANT);
        ticket.setCode(7);
        ticket.setSubject("Laptop broken");
        ticket.setBody("It will not power on");
        ticket.setCategory("IT");
        ticket.setPriority("HIGH");
        ticket.setStatus(status);
        ticket.setRequesterEmployeeId(requesterEmployeeId);
        ticket.setCreatedAt(Instant.parse("2026-06-01T10:00:00Z"));
        ticket.setUpdatedAt(ticket.getCreatedAt());
        return ticket;
    }

    @Test
    void createAllocatesNextPerTenantCodeWithTsDefaults() {
        HelpdeskTicket last = ticket("ticket-40", "OPEN", EMPLOYEE);
        last.setCode(41);
        when(ticketRepository.findTopByTenantIdOrderByCodeDesc(TENANT)).thenReturn(Optional.of(last));
        when(ticketRepository.save(any())).thenAnswer(invocation -> {
            HelpdeskTicket saved = invocation.getArgument(0);
            saved.setId("ticket-42");
            return saved;
        });

        TicketResponse response = service.createHelpdeskTicket(
                requesterCtx(), new CreateHelpdeskTicketRequest(" Laptop broken ", " It will not power on ", null, null));

        assertThat(response.ticket().code()).isEqualTo(42);
        assertThat(response.ticket().status()).isEqualTo("OPEN");
        assertThat(response.ticket().category()).isEqualTo("GENERAL");
        assertThat(response.ticket().priority()).isEqualTo("NORMAL");
        assertThat(response.ticket().requesterEmployeeId()).isEqualTo(EMPLOYEE);
        ArgumentCaptor<HelpdeskTicket> captor = ArgumentCaptor.forClass(HelpdeskTicket.class);
        verify(ticketRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().getCode()).isEqualTo(42);
    }

    @Test
    void createWithoutEmployeeProfileIsRejected() {
        HelpdeskActorContext noProfile = new HelpdeskActorContext(
                TENANT, "x@example.com", "EMPLOYEE", "user-x", null, List.of("helpdesk:request"));

        assertThatThrownBy(() -> service.createHelpdeskTicket(
                        noProfile, new CreateHelpdeskTicketRequest("Help me please", "Details here", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("employee profile is required");
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void listAllScopeSilentlyFallsBackToOwnTicketsWithoutManagePermission() {
        HelpdeskTicket mine = ticket("ticket-1", "OPEN", EMPLOYEE);
        when(ticketRepository.findByTenantIdAndRequesterEmployeeIdOrderByCreatedAtDesc(
                        eq(TENANT), eq(EMPLOYEE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(mine), Pageable.ofSize(20), 1));
        when(ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatus(TENANT, EMPLOYEE, "OPEN"))
                .thenReturn(5L);
        when(ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatus(TENANT, EMPLOYEE, "IN_PROGRESS"))
                .thenReturn(2L);
        when(ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatusAndResolvedAtGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), eq("RESOLVED"), any(Instant.class)))
                .thenReturn(1L);
        when(ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatusAndAssigneeUserIdIsNull(
                        TENANT, EMPLOYEE, "OPEN"))
                .thenReturn(3L);

        TicketListResponse response =
                service.listHelpdeskTickets(requesterCtx(), "all", null, null, null);

        assertThat(response.total()).isEqualTo(1L);
        assertThat(response.rows()).hasSize(1);
        assertThat(response.stats().open()).isEqualTo(5L);
        assertThat(response.stats().inProgress()).isEqualTo(2L);
        assertThat(response.stats().resolvedThisMonth()).isEqualTo(1L);
        assertThat(response.stats().unassigned()).isEqualTo(3L);
        verify(ticketRepository, never()).findByTenantIdOrderByCreatedAtDesc(any(), any());
    }

    @Test
    void listWithoutManageOrRequestPermissionIsForbidden() {
        HelpdeskActorContext noPerms = new HelpdeskActorContext(
                TENANT, "x@example.com", "EMPLOYEE", "user-x", EMPLOYEE, List.of());

        assertThatThrownBy(() -> service.listHelpdeskTickets(noPerms, "mine", null, null, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("permission to view support tickets");
    }

    @Test
    void getTicketInAnotherTenantIsNotFound() {
        HelpdeskActorContext otherTenant = new HelpdeskActorContext(
                "tenant-2", "mgr@example.com", "HR", "mgr-user", null, List.of("helpdesk:manage"));
        when(ticketRepository.findByIdAndTenantId("ticket-1", "tenant-2")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getHelpdeskTicket(otherTenant, "ticket-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Support ticket not found");
    }

    @Test
    void getTicketByStrangerWithoutManagePermissionIsForbidden() {
        HelpdeskTicket ticket = ticket("ticket-1", "OPEN", EMPLOYEE);
        HelpdeskActorContext stranger = new HelpdeskActorContext(
                TENANT, "s@example.com", "EMPLOYEE", "user-s", "emp-2", List.of("helpdesk:request"));
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.getHelpdeskTicket(stranger, "ticket-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("permission to view this support ticket");
    }

    @Test
    void assignResolvesActiveTenantUserByLowercasedEmail() {
        HelpdeskTicket ticket = ticket("ticket-1", "OPEN", EMPLOYEE);
        TenantUser assignee = new TenantUser();
        assignee.setId("assignee-user");
        assignee.setEmail("worker@example.com");
        assignee.setStatus("ACTIVE");
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(TENANT, "worker@example.com"))
                .thenReturn(Optional.of(assignee));
        when(ticketRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = service.patchHelpdeskTicket(
                managerCtx(),
                "ticket-1",
                new HelpdeskActionRequest("assign", " Worker@Example.COM ", null));

        assertThat(response.ticket().assigneeEmail()).isEqualTo("worker@example.com");
        assertThat(response.ticket().status()).isEqualTo("OPEN");
        assertThat(ticket.getAssigneeUserId()).isEqualTo("assignee-user");
    }

    @Test
    void assignToUnknownEmailIsRejected() {
        HelpdeskTicket ticket = ticket("ticket-1", "OPEN", EMPLOYEE);
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(TENANT, "ghost@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.patchHelpdeskTicket(
                        managerCtx(),
                        "ticket-1",
                        new HelpdeskActionRequest("assign", "ghost@example.com", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("No active workspace member uses that email");
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void startOnResolvedTicketIsAnInvalidTransition() {
        HelpdeskTicket ticket = ticket("ticket-1", "RESOLVED", EMPLOYEE);
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.patchHelpdeskTicket(
                        managerCtx(), "ticket-1", new HelpdeskActionRequest("start", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Only open tickets can be started.");
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void resolveByAssigneeStampsStatusResolutionAndResolvedAt() {
        HelpdeskTicket ticket = ticket("ticket-1", "IN_PROGRESS", EMPLOYEE);
        ticket.setAssigneeUserId("assignee-user");
        HelpdeskActorContext assigneeCtx = new HelpdeskActorContext(
                TENANT, "worker@example.com", "EMPLOYEE", "assignee-user", "emp-9", List.of("helpdesk:request"));
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = service.patchHelpdeskTicket(
                assigneeCtx,
                "ticket-1",
                new HelpdeskActionRequest("resolve", null, " Replaced the charger "));

        assertThat(response.ticket().status()).isEqualTo("RESOLVED");
        assertThat(response.ticket().resolution()).isEqualTo("Replaced the charger");
        assertThat(response.ticket().resolvedAt()).isNotNull();
    }

    @Test
    void reopenByRequesterClearsResolutionFields() {
        HelpdeskTicket ticket = ticket("ticket-1", "RESOLVED", EMPLOYEE);
        ticket.setResolution("Done");
        ticket.setResolvedAt(Instant.parse("2026-06-05T10:00:00Z"));
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = service.patchHelpdeskTicket(
                requesterCtx(), "ticket-1", new HelpdeskActionRequest("reopen", null, null));

        assertThat(response.ticket().status()).isEqualTo("OPEN");
        assertThat(response.ticket().resolution()).isNull();
        assertThat(response.ticket().resolvedAt()).isNull();
        assertThat(response.ticket().closedAt()).isNull();
    }

    @Test
    void closeOnAlreadyClosedTicketIsAnInvalidTransition() {
        HelpdeskTicket ticket = ticket("ticket-1", "CLOSED", EMPLOYEE);
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.patchHelpdeskTicket(
                        managerCtx(), "ticket-1", new HelpdeskActionRequest("close", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already closed");
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void createNotifiesHelpdeskManagersExcludingTheRequester() {
        when(ticketRepository.findTopByTenantIdOrderByCodeDesc(TENANT)).thenReturn(Optional.empty());
        when(ticketRepository.save(any())).thenAnswer(inv -> {
            HelpdeskTicket saved = inv.getArgument(0);
            saved.setId("ticket-9");
            return saved;
        });

        service.createHelpdeskTicket(requesterCtx(),
                new CreateHelpdeskTicketRequest("Laptop broken", "No power", null, null));

        ArgumentCaptor<PermissionNotification> captor = ArgumentCaptor.forClass(PermissionNotification.class);
        verify(permissionNotificationPort).notifyPermissionHolders(captor.capture());
        assertThat(captor.getValue().tenantId()).isEqualTo(TENANT);
        assertThat(captor.getValue().permission()).isEqualTo("helpdesk:manage");
        assertThat(captor.getValue().title()).contains("#1");
        assertThat(captor.getValue().excludeUserId()).isEqualTo("emp-user");
    }

    // ---------------------------------------------------------------- confidentiality

    private static HelpdeskTicket confidential(HelpdeskTicket ticket) {
        ticket.setCategory("CONFIDENTIAL");
        return ticket;
    }

    private HelpdeskActorContext confidentialHolder() {
        return new HelpdeskActorContext(
                TENANT, "posh@example.com", "HR", "posh-user", null,
                List.of("helpdesk:manage", "helpdesk:confidential"));
    }

    @Test
    void genericManagerCannotReadAConfidentialTicket() {
        HelpdeskTicket ticket = confidential(ticket("ticket-1", "OPEN", "emp-9"));
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.getHelpdeskTicket(managerCtx(), "ticket-1"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.status()).isEqualTo(403));
    }

    @Test
    void confidentialHolderCanReadAConfidentialTicket() {
        HelpdeskTicket ticket = confidential(ticket("ticket-1", "OPEN", "emp-9"));
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));

        assertThat(service.getHelpdeskTicket(confidentialHolder(), "ticket-1").ticket().category())
                .isEqualTo("CONFIDENTIAL");
    }

    @Test
    void requesterCanAlwaysReadTheirOwnConfidentialTicket() {
        HelpdeskTicket ticket = confidential(ticket("ticket-1", "OPEN", EMPLOYEE));
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));

        assertThat(service.getHelpdeskTicket(requesterCtx(), "ticket-1").ticket().id()).isEqualTo("ticket-1");
    }

    @Test
    void genericManagerCannotActOnAConfidentialTicket() {
        HelpdeskTicket ticket = confidential(ticket("ticket-1", "OPEN", "emp-9"));
        when(ticketRepository.findByIdAndTenantId("ticket-1", TENANT)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.patchHelpdeskTicket(managerCtx(), "ticket-1",
                new HelpdeskActionRequest("start", null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.status()).isEqualTo(403));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void ordinaryQueueExcludesConfidentialRowsForAGenericManager() {
        HelpdeskTicket normal = ticket("ticket-1", "OPEN", EMPLOYEE);
        HelpdeskTicket secret = confidential(ticket("ticket-2", "OPEN", "emp-9"));
        when(ticketRepository.findByTenantIdOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(normal, secret)));
        when(ticketRepository.countByTenantIdAndCategory(TENANT, "CONFIDENTIAL")).thenReturn(1L);
        when(ticketRepository.countByTenantIdAndStatus(eq(TENANT), anyString())).thenReturn(1L);
        when(ticketRepository.countByTenantIdAndStatusAndResolvedAtGreaterThanEqual(
                eq(TENANT), anyString(), any())).thenReturn(0L);
        when(ticketRepository.countByTenantIdAndStatusAndAssigneeUserIdIsNull(eq(TENANT), anyString()))
                .thenReturn(0L);

        TicketListResponse response = service.listHelpdeskTickets(managerCtx(), "all", null, 1, 20);

        assertThat(response.rows()).extracting(TicketDTO::id).containsExactly("ticket-1");
        assertThat(response.total()).isEqualTo(1L);
    }

    @Test
    void listEnrichesRequesterNameAndCodeFromProfilePort() {
        HelpdeskTicket mine = ticket("ticket-1", "OPEN", EMPLOYEE);
        when(ticketRepository.findByTenantIdAndRequesterEmployeeIdOrderByCreatedAtDesc(
                        eq(TENANT), eq(EMPLOYEE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(mine), Pageable.ofSize(20), 1));
        when(ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatus(eq(TENANT), eq(EMPLOYEE), anyString()))
                .thenReturn(0L);
        when(ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatusAndResolvedAtGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), eq("RESOLVED"), any(Instant.class)))
                .thenReturn(0L);
        when(ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatusAndAssigneeUserIdIsNull(
                        eq(TENANT), eq(EMPLOYEE), anyString()))
                .thenReturn(0L);
        com.workzenhr.platform.tenant.EmployeeProfilePort profiles =
                org.mockito.Mockito.mock(com.workzenhr.platform.tenant.EmployeeProfilePort.class);
        when(profiles.profilesById(eq(TENANT), any())).thenReturn(java.util.Map.of(EMPLOYEE,
                new com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile(
                        EMPLOYEE, "Asha Rao", "E-101", null, null, null, null, null, null, null, "ACTIVE")));
        service.setEmployeeProfilePort(profiles);

        TicketListResponse response = service.listHelpdeskTickets(requesterCtx(), "mine", null, 1, 20);

        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).requesterName()).isEqualTo("Asha Rao");
        assertThat(response.rows().get(0).requesterCode()).isEqualTo("E-101");
    }
}
